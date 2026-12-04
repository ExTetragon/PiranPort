package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// 舰炮单炮座逻辑炮弹：空气中恒重力零阻力，与 BallisticFcsSolver 逐 tick 离散步进完全一致。
public final class NavalShellEntity extends Projectile {
    private static final int MAX_LIFETIME_TICKS = 140;
    private static final int MAX_UNDERWATER_TICKS = 16;
    private static final int AA_ARM_TICKS = 3;

    private static final EntityDataAccessor<Byte> DATA_SHELL_TYPE =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_GRAVITY =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_VISUAL_SCALE =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_HOSTILE =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.BOOLEAN);

    private float baseDamage = 10.0F;
    private float heSplashRadius = 2.2F;
    private float apArmorIgnore = 0.30F;
    private float aaProximityRadius = 2.8F;
    private boolean crossingTheTHeVuln = false;

    public void applyCrossingTheTBonus() {
        float bonus = (float) Math.clamp(com.lex0v0.piranport.rigging.CoreTacticRuntime.tacticEffect(
                com.lex0v0.piranport.domain.rigging.CoreTacticMath.CROSSING_THE_T,
                "ap_ignore_bonus", com.lex0v0.piranport.domain.rigging.CoreTacticMath.CROSSING_THE_T_AP_IGNORE_BONUS), 0.0, 0.95);
        this.apArmorIgnore = Math.min(com.lex0v0.piranport.domain.rigging.CoreTacticMath.CROSSING_THE_T_AP_IGNORE_CAP,
                Math.clamp(this.apArmorIgnore, 0.0F, 1.0F) + bonus);
        this.crossingTheTHeVuln = true;
    }

    public float apArmorIgnore() {
        return apArmorIgnore;
    }

    public boolean isCrossingTheTHeVulnerability() {
        return crossingTheTHeVuln;
    }
    private boolean secondaryAutoFire;
    private boolean weaponsFree;
    private boolean allowTerrainDestruction = true;

    public float aaProximityRadius() {
        return aaProximityRadius;
    }

    public void setWeaponsFree(boolean weaponsFree) {
        this.weaponsFree = weaponsFree;
    }

    public boolean isWeaponsFree() {
        return weaponsFree;
    }
    private int underwaterTicks;
    private boolean waterSplashPlayed;
    private boolean detonated;

    // 客户端高速插值缓存，避免服务端同步导致曳光炮弹抖动。
    private int clientLerpSteps;
    private double clientLerpX;
    private double clientLerpY;
    private double clientLerpZ;

    public NavalShellEntity(EntityType<? extends NavalShellEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public static NavalShellEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                          WeaponCombatSpec spec, ShellType shellType) {
        NavalShellEntity shell = new NavalShellEntity(ModEntityTypes.NAVAL_SHELL.get(), level);
        shell.setOwner(shooter);
        shell.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        shell.setDeltaMovement(launchDir.normalize().scale(spec.muzzleSpeed()));
        shell.setShellType(shellType);
        shell.setGravityValue(spec.gravity());
        shell.setVisualScale(spec.barrels() >= 3 ? 1.15F : spec.isSecondary() ? 0.65F : 0.90F);
        shell.baseDamage = spec.baseDamage();
        shell.heSplashRadius = spec.heSplashRadius();
        shell.apArmorIgnore = spec.apArmorIgnore();
        double aaRadiusBonus = shooter instanceof net.minecraft.world.entity.player.Player p
                ? com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.bonusesFor(p).effectValue("aa_proximity_radius")
                : 0.0;
        float aaRadius = (float) (spec.aaProximityRadius() * (1.0 + Math.max(0.0, aaRadiusBonus)));
        if (shooter instanceof net.minecraft.server.level.ServerPlayer sp
                && com.lex0v0.piranport.rigging.PlayerRiggingRules.hasData(sp)
                && com.lex0v0.piranport.rigging.CoreTacticRuntime.isAaBarrageActive(
                        sp, sp.getData(com.lex0v0.piranport.registry.ModAttachments.PLAYER_RIGGING))) {
            aaRadius *= (float) Math.clamp(com.lex0v0.piranport.rigging.CoreTacticRuntime.tacticEffect(
                    com.lex0v0.piranport.domain.rigging.CoreTacticMath.AA_BARRAGE,
                    "aa_prox_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.AA_BARRAGE_PROX_RADIUS_MULT), 0.5, 3.0);
        }
        shell.aaProximityRadius = aaRadius;
        shell.secondaryAutoFire = spec.isSecondary();
        shell.weaponsFree = !spec.isSecondary() && shooter instanceof net.minecraft.world.entity.player.Player p
                && com.lex0v0.piranport.rigging.PlayerRiggingRules.isWeaponsFreeMode(p);
        shell.setHostile(false);
        shell.allowTerrainDestruction = true;
        shell.updateRotation();
        return shell;
    }

    // 深海敌舰专用炮弹工厂：自带敌方标识与硬编码永不破块（不依赖 owner 仍在线）。
    public static NavalShellEntity createHostile(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                 float speed, float gravity, float baseDamage, float splashRadius) {
        NavalShellEntity shell = new NavalShellEntity(ModEntityTypes.NAVAL_SHELL.get(), level);
        shell.setOwner(shooter);
        shell.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        shell.setDeltaMovement(launchDir.normalize().scale(speed));
        shell.setShellType(ShellType.HE);
        shell.setGravityValue(gravity);
        shell.setVisualScale(1.15F);
        shell.setHostile(true);
        shell.allowTerrainDestruction = false;
        shell.baseDamage = Math.max(0.0F, baseDamage);
        shell.heSplashRadius = Math.max(0.5F, splashRadius);
        shell.apArmorIgnore = 0.0F;
        shell.aaProximityRadius = 0.5F;
        shell.secondaryAutoFire = false;
        shell.updateRotation();
        return shell;
    }

    public boolean isHostile() {
        return entityData.get(DATA_HOSTILE);
    }

    public void setHostile(boolean hostile) {
        entityData.set(DATA_HOSTILE, hostile);
        if (hostile) {
            this.allowTerrainDestruction = false;
        }
    }

    public ShellType shellType() {
        return ShellType.fromOrdinal(entityData.get(DATA_SHELL_TYPE));
    }

    public void setShellType(ShellType type) {
        entityData.set(DATA_SHELL_TYPE, (byte) (type != null ? type.ordinal() : 0));
    }

    public float gravityValue() {
        return entityData.get(DATA_GRAVITY);
    }

    public void setGravityValue(float gravity) {
        entityData.set(DATA_GRAVITY, Math.max(0.0F, gravity));
    }

    public float visualScale() {
        return entityData.get(DATA_VISUAL_SCALE);
    }

    public void setVisualScale(float scale) {
        entityData.set(DATA_VISUAL_SCALE, Math.clamp(scale, 0.4F, 2.0F));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_SHELL_TYPE, (byte) 0);
        builder.define(DATA_GRAVITY, 0.035F);
        builder.define(DATA_VISUAL_SCALE, 1.0F);
        builder.define(DATA_HOSTILE, false);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (level().isClientSide) {
            this.clientLerpSteps = Math.max(1, steps + 1);
            this.clientLerpX = x;
            this.clientLerpY = y;
            this.clientLerpZ = z;
            return;
        }
        super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target) || NavalCombatDamage.isFriendlyOrImmune(target, getOwner(), isHostile())) {
            return false;
        }
        if (NavalFactionPolicy.isExemptFromProjectileOrProximity(target, getOwner(), isHostile(), weaponsFree)) {
            return false;
        }
        return !secondaryAutoFire || !NavalCombatDamage.isProtectedFromSecondaryFire(target, getOwner());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (tickCount > MAX_LIFETIME_TICKS || detonated)) {
            discard();
            return;
        }

        if (level().isClientSide) {
            if (clientLerpSteps > 0) {
                double f = 1.0 / clientLerpSteps;
                setPos(getX() + (clientLerpX - getX()) * f,
                        getY() + (clientLerpY - getY()) * f,
                        getZ() + (clientLerpZ - getZ()) * f);
                clientLerpSteps--;
            } else {
                Vec3 vel = getDeltaMovement();
                setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
                if (!isNoGravity()) {
                    setDeltaMovement(vel.x, vel.y - gravityValue(), vel.z);
                }
            }
            spawnClientTrail();
            updateRotation();
            return;
        }

        if (!NavalCombatDamage.isSegmentLoaded(level(), position(), position().add(getDeltaMovement()))) {
            discard();
            return;
        }
        HitResult hit = NavalCombatDamage.traceImpact(this, this::canHitEntity);
        // AA 防空弹沿本 tick 飞行线段连续检测近炸引信，且不穿透实心方块起爆。
        if (shellType() == ShellType.AA && tickCount >= AA_ARM_TICKS && checkAaProximityFuze(hit)) {
            return;
        }
        if (hit.getType() != HitResult.Type.MISS
                && !net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
            onHit(hit);
            if (isRemoved() || detonated) return;
        }

        Vec3 vel = getDeltaMovement();
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
        if (isInWater()) {
            if (!waterSplashPlayed) {
                waterSplashPlayed = true;
                spawnWaterSplash(position());
            }
            underwaterTicks++;
            setDeltaMovement(vel.scale(0.84).add(0.0, -gravityValue() * 0.5, 0.0));
            if (underwaterTicks >= MAX_UNDERWATER_TICKS) {
                if (shellType() == ShellType.HE) {
                    detonateHe(position(), null);
                } else {
                    discard();
                }
                return;
            }
        } else if (!isNoGravity()) {
            // 与 BallisticFcsSolver.simulateDiscretePosition 严格一致的离散推进。
            setDeltaMovement(vel.x, vel.y - gravityValue(), vel.z);
        }
        updateRotation();
    }

    private boolean checkAaProximityFuze(HitResult moveHit) {
        double radius = aaProximityRadius;
        if (radius <= 0.2) return false;
        Vec3 pos = position();
        Vec3 vel = getDeltaMovement();
        double velLenSqr = vel.lengthSqr();
        if (velLenSqr < 1.0E-4) return false;

        double maxT = moveHit.getType() == HitResult.Type.MISS
                ? 1.0
                : Math.clamp(moveHit.getLocation().subtract(pos).dot(vel) / velLenSqr, 0.0, 1.0);
        Vec3 end = pos.add(vel.scale(maxT));
        AABB box = new AABB(pos, end).inflate(radius);
        List<Entity> candidates = level().getEntities(this, box,
                e -> ((e instanceof LivingEntity
                        && !NavalCombatDamage.isFriendlyOrImmune(e, getOwner(), isHostile())
                        && !NavalFactionPolicy.isExemptFromProjectileOrProximity(e, getOwner(), isHostile(), weaponsFree)
                        && (!secondaryAutoFire || !NavalCombatDamage.isProtectedFromSecondaryFire(e, getOwner())))
                        || (e instanceof NavalAircraftEntity plane && !plane.isTerminated() && plane.isHostileTo(getOwner()))));
        Vec3 bestDetonation = null;
        double bestT = Double.MAX_VALUE;
        for (Entity candidate : candidates) {
            Vec3 center = candidate.getBoundingBox().getCenter();
            double t = Math.clamp(center.subtract(pos).dot(vel) / velLenSqr, 0.0, maxT);
            Vec3 closest = pos.add(vel.scale(t));
            if (NavalCombatDamage.distanceToHitbox(candidate, closest) <= radius
                    && t < bestT
                    && hasClearBlastLine(closest, candidate)) {
                bestT = t;
                bestDetonation = closest;
            }
        }
        if (bestDetonation != null) {
            detonateAa(bestDetonation);
            return true;
        }
        return false;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide || detonated) return;
        Vec3 impact = result.getLocation();
        Entity target = result.getEntity();
        switch (shellType()) {
            case HE -> detonateHe(impact, target);
            case AP -> hitAp(impact, target);
            case AA -> detonateAa(impact);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide || detonated) return;
        Vec3 impact = result.getLocation();
        switch (shellType()) {
            case HE -> detonateHe(impact, null);
            case AA -> detonateAa(impact);
            case AP -> {
                detonated = true;
                if (level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 8, 0.2, 0.2, 0.2, 0.12);
                    sl.playSound(null, impact.x, impact.y, impact.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.55F, 1.35F);
                }
                discard();
            }
        }
    }

    private void detonateHe(Vec3 impact, Entity directTarget) {
        if (detonated) return;
        detonated = true;
        boolean hostile = isHostile();
        float dmg = baseDamage * ShellType.HE.damageMultiplier();
        LivingEntity igniteTarget = !hostile && directTarget instanceof LivingEntity living ? living : null;
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), impact, heSplashRadius, dmg,
                ModDamageTypes.NAVAL_EXPLOSION, false, 1.0F, false, dmg, e -> true, igniteTarget, hostile, weaponsFree);
        if (allowTerrainDestruction && !hostile) {
            NavalCombatDamage.triggerOptionalTerrainExplosion(level(), this, getOwner(), impact, heSplashRadius,
                    isInWater() || NavalCombatDamage.isWaterAt(level(), impact));
        }
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.EXPLOSION, impact.x, impact.y, impact.z, 1, 0.0, 0.0, 0.0, 0.0);
            sl.sendParticles(ParticleTypes.FLAME, impact.x, impact.y, impact.z, 10, 0.35, 0.35, 0.35, 0.08);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, impact.x, impact.y, impact.z, 8, 0.4, 0.4, 0.4, 0.04);
            sl.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.4F, 1.05F);
        }
        discard();
    }

    private void hitAp(Vec3 impact, Entity target) {
        if (detonated) return;
        detonated = true;
        float dmg = baseDamage * ShellType.AP.damageMultiplier();
        NavalCombatDamage.hurtWithArmorPenetration(level(), this, getOwner(), target, dmg, apArmorIgnore);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 12, 0.25, 0.25, 0.25, 0.15);
            sl.sendParticles(ParticleTypes.FLAME, impact.x, impact.y, impact.z, 4, 0.15, 0.15, 0.15, 0.05);
            sl.playSound(null, impact.x, impact.y, impact.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.85F, 1.4F);
        }
        discard();
    }

    private void detonateAa(Vec3 impact) {
        if (detonated) return;
        detonated = true;
        float groundDmg = baseDamage * ShellType.AA.damageMultiplier();
        float aerialRatio = ShellType.AA_AERIAL_MULTIPLIER / ShellType.AA.damageMultiplier();
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), impact, aaProximityRadius, groundDmg,
                ModDamageTypes.NAVAL_EXPLOSION, true, aerialRatio, false, groundDmg,
                target -> (!secondaryAutoFire || !NavalCombatDamage.isProtectedFromSecondaryFire(target, getOwner()))
                        && hasClearBlastLine(impact, target),
                null, isHostile(), weaponsFree);
        // 对防空近炸球内的敌方在空舰载机执行统一原子终局受击。
        AABB airBox = new AABB(
                impact.x - aaProximityRadius, impact.y - aaProximityRadius, impact.z - aaProximityRadius,
                impact.x + aaProximityRadius, impact.y + aaProximityRadius, impact.z + aaProximityRadius);
        float airDmg = baseDamage * ShellType.AA_AERIAL_MULTIPLIER;
        for (NavalAircraftEntity plane : level().getEntitiesOfClass(NavalAircraftEntity.class, airBox,
                p -> !p.isTerminated() && p.isHostileTo(getOwner()))) {
            if (NavalCombatDamage.distanceToHitbox(plane, impact) <= aaProximityRadius
                    && hasClearBlastLine(impact, plane)) {
                plane.hurtAircraft(getOwner(), airDmg, isHostile());
            }
        }
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.POOF, impact.x, impact.y, impact.z, 12, 0.45, 0.45, 0.45, 0.04);
            sl.sendParticles(ParticleTypes.FIREWORK, impact.x, impact.y, impact.z, 10, 0.35, 0.35, 0.35, 0.08);
            sl.playSound(null, impact.x, impact.y, impact.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1.2F, 1.25F);
        }
        discard();
    }

    private boolean hasClearBlastLine(Vec3 origin, Entity target) {
        return NavalCombatDamage.hasClearBlastLine(level(), this, origin, target);
    }

    private void spawnWaterSplash(Vec3 pos) {
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SPLASH, pos.x, pos.y + 0.2, pos.z, 18, 0.4, 0.6, 0.4, 0.2);
            sl.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.9F, 1.1F);
        }
    }

    private void spawnClientTrail() {
        if (tickCount % 2 != 0) return;
        Vec3 pos = position();
        if (isHostile()) {
            level().addParticle(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
            level().addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0.0, 0.02, 0.0);
            return;
        }
        level().addParticle(shellType() == ShellType.AA ? ParticleTypes.CLOUD : ParticleTypes.SMOKE,
                pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
        if (shellType() != ShellType.AA) {
            level().addParticle(ParticleTypes.SMALL_FLAME, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
        }
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}
}
