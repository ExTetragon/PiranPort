package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.List;
import org.jetbrains.annotations.Nullable;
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
public final class NavalShellEntity extends Projectile implements AbyssalProjectileContext {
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
    private AbyssalFriendlyFireMode friendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float friendlyFireDamageMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;

    @Override
    public AbyssalFriendlyFireMode friendlyFireMode() {
        return friendlyFireMode;
    }

    @Override
    public float friendlyFireDamageMultiplier() {
        return friendlyFireDamageMultiplier;
    }

    public void setAllowTerrainDestruction(boolean allow) {
        this.allowTerrainDestruction = allow;
    }

    public boolean allowsTerrainDestruction() {
        return allowTerrainDestruction;
    }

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

    // 深海敌舰专用炮弹工厂（兼容旧签名，默认 HE、承袭配置破块开关与四级友伤策略）。
    public static NavalShellEntity createHostile(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                 float speed, float gravity, float baseDamage, float splashRadius) {
        return createHostile(level, shooter, muzzlePos, launchDir, ShellType.HE,
                speed, gravity, baseDamage, splashRadius, 0.0F, 0.5F, 1.15F,
                AbyssalFriendlyFireSpec.INHERIT, true);
    }

    // 深海敌舰完整炮弹工厂：支持 HE / AP / AA 弹种、分级穿甲、AA 近炸半径、友伤快照与统一地形破坏开关。
    public static NavalShellEntity createHostile(Level level, @Nullable LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                 ShellType shellType, float speed, float gravity, float baseDamage,
                                                 float splashRadius, float apArmorIgnore, float aaProximityRadius,
                                                 float visualScale, @Nullable AbyssalFriendlyFireSpec ffSpec,
                                                 boolean allowTerrainDestruction) {
        NavalShellEntity shell = new NavalShellEntity(ModEntityTypes.NAVAL_SHELL.get(), level);
        if (shooter != null) {
            shell.setOwner(shooter);
        }
        shell.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        Vec3 norm = launchDir.lengthSqr() > 1.0E-9 ? launchDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        shell.setDeltaMovement(norm.scale(speed));
        ShellType resolvedType = shellType == null ? ShellType.HE : shellType;
        shell.setShellType(resolvedType);
        shell.setGravityValue(gravity);
        shell.setVisualScale(visualScale);
        shell.setHostile(true);
        shell.allowTerrainDestruction = resolvedType != ShellType.AA && allowTerrainDestruction;
        shell.baseDamage = Math.max(0.0F, baseDamage);
        shell.heSplashRadius = Math.max(0.5F, splashRadius);
        shell.apArmorIgnore = Math.clamp(apArmorIgnore, 0.0F, 0.85F);
        shell.aaProximityRadius = Math.max(0.5F, aaProximityRadius);
        shell.secondaryAutoFire = false;
        AbyssalFriendlyFireSpec snapshot = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(shooter, ffSpec);
        shell.friendlyFireMode = snapshot.mode();
        shell.friendlyFireDamageMultiplier = snapshot.damageMultiplier();
        shell.updateRotation();
        return shell;
    }

    public boolean isHostile() {
        return entityData.get(DATA_HOSTILE);
    }

    public void setHostile(boolean hostile) {
        entityData.set(DATA_HOSTILE, hostile);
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
        if (!super.canHitEntity(target) || NavalCombatDamage.isFriendlyOrImmune(this, target, getOwner(), isHostile(), true)) {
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
                } else if (shellType() == ShellType.AA) {
                    detonateAa(position());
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
                        && !NavalCombatDamage.isFriendlyOrImmune(this, e, getOwner(), isHostile(), true)
                        && !NavalFactionPolicy.isExemptFromProjectileOrProximity(e, getOwner(), isHostile(), weaponsFree)
                        && (!secondaryAutoFire || !NavalCombatDamage.isProtectedFromSecondaryFire(e, getOwner())))
                        || (e instanceof NavalAircraftEntity plane && !plane.isTerminated() && isValidAaAircraftTarget(plane))
                        || (e instanceof NavalMissileEntity missile && !missile.isTerminated() && missile.isAntiShip()
                        && NavalCombatDamage.isMissileHostileTo(missile, getOwner() != null ? getOwner() : this))));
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
        if (allowTerrainDestruction) {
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
        NavalCombatDamage.hurtWithArmorPenetration(level(), this, getOwner(), target, dmg, apArmorIgnore, isHostile());
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 12, 0.25, 0.25, 0.25, 0.15);
            sl.sendParticles(isHostile() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                    impact.x, impact.y, impact.z, 4, 0.15, 0.15, 0.15, 0.05);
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
                p -> !p.isTerminated() && isValidAaAircraftSplashTarget(p))) {
            if (NavalCombatDamage.distanceToHitbox(plane, impact) <= aaProximityRadius
                    && hasClearBlastLine(impact, plane)) {
                plane.hurtAircraft(this, getOwner(), airDmg, isHostile());
            }
        }
        // 对防空近炸球内的敌方来袭反舰导弹执行原子拦截（永不破块）。
        Entity observer = getOwner() != null ? getOwner() : this;
        for (NavalMissileEntity missile : level().getEntitiesOfClass(NavalMissileEntity.class, airBox,
                m -> !m.isTerminated() && m.isAntiShip() && NavalCombatDamage.isMissileHostileTo(m, observer))) {
            if (NavalCombatDamage.distanceToHitbox(missile, impact) <= aaProximityRadius
                    && hasClearBlastLine(impact, missile)) {
                if (missile.terminateOnce(NavalMissileEntity.TerminationCause.INTERCEPTED)
                        && level() instanceof ServerLevel sl) {
                    Vec3 mp = missile.position();
                    sl.sendParticles(ParticleTypes.FLASH, mp.x, mp.y, mp.z, 1, 0.0, 0.0, 0.0, 0.0);
                    sl.sendParticles(ParticleTypes.EXPLOSION, mp.x, mp.y, mp.z, 2, 0.2, 0.2, 0.2, 0.02);
                }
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

    private boolean isValidAaAircraftTarget(NavalAircraftEntity plane) {
        if (isHostile()) {
            return !plane.isHostile();
        }
        return plane.isHostileTo(getOwner());
    }

    private boolean isValidAaAircraftSplashTarget(NavalAircraftEntity plane) {
        if (isHostile()) {
            if (!plane.isHostile()) return true;
            var ff = NavalCombatDamage.evaluateFriendlyFire(level(), this, getOwner(), plane, true, false);
            return ff != null && ff.allowDamage();
        }
        return plane.isHostileTo(getOwner());
    }

    private void spawnClientTrail() {
        if (tickCount % 2 != 0) return;
        Vec3 pos = position();
        if (isHostile()) {
            switch (shellType()) {
                case AP -> {
                    level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
                    level().addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0.0, 0.015, 0.0);
                }
                case AA -> {
                    level().addParticle(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
                    level().addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0.0, 0.01, 0.0);
                }
                case HE -> {
                    level().addParticle(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
                    level().addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0.0, 0.02, 0.0);
                }
            }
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
