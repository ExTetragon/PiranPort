package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath;
import com.lex0v0.piranport.domain.combat.NavalTerrainMath;
import com.lex0v0.piranport.domain.combat.NavalTerrainMath.Weapon;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

// 舰炮单炮座逻辑炮弹：空气中恒重力零阻力，与 BallisticFcsSolver 逐 tick 离散步进完全一致。
public final class NavalShellEntity extends AbstractNavalProjectile {
    private static final int MAX_LIFETIME_TICKS = 140;
    private static final int MAX_UNDERWATER_TICKS = 16;
    private static final int AA_ARM_TICKS = 3;
    private static final Vec3 FALLBACK_DIR = new Vec3(0.0, 0.0, 1.0);

    private static final EntityDataAccessor<Byte> DATA_SHELL_TYPE =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_GRAVITY =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_VISUAL_SCALE =
            SynchedEntityData.defineId(NavalShellEntity.class, EntityDataSerializers.FLOAT);

    private float baseDamage = 10.0F;
    private float turretReferenceDamage = 10.0F;
    private boolean heavyApCaliber;
    private float heSplashRadius = 2.2F;
    private float apArmorIgnore = 0.30F;
    private float aaProximityRadius = 2.8F;
    private boolean crossingTheTHeVuln;
    private boolean secondaryAutoFire;
    private Weapon heWeapon = Weapon.MAIN_HE;
    private @Nullable ApSalvo.Path apPath;
    private boolean canInterceptMissiles = true;
    private int underwaterTicks;
    private boolean waterSplashPlayed;

    // 客户端高速插值缓存，避免服务端同步导致曳光炮弹抖动。
    private int clientLerpSteps;
    private double clientLerpX;
    private double clientLerpY;
    private double clientLerpZ;

    public NavalShellEntity(EntityType<? extends NavalShellEntity> type, Level level) {
        super(type, level);
    }

    public void joinApSalvo(ApSalvo salvo) {
        this.apPath = salvo.new Path();
    }

    public void markSurfaceSecondary() {
        this.heWeapon = Weapon.SURFACE_SECONDARY;
    }

    public void applyCrossingTheTBonus() {
        float bonus = (float) Math.clamp(CoreTacticRuntime.tacticEffect(
                CoreTacticMath.CROSSING_THE_T, "ap_ignore_bonus", CoreTacticMath.CROSSING_THE_T_AP_IGNORE_BONUS), 0.0, 0.95);
        this.apArmorIgnore = Math.min(CoreTacticMath.CROSSING_THE_T_AP_IGNORE_CAP,
                Math.clamp(this.apArmorIgnore, 0.0F, 1.0F) + bonus);
        this.crossingTheTHeVuln = true;
    }

    public float baseDamage() { return baseDamage; }
    public float turretReferenceDamage() { return turretReferenceDamage; }
    public float armorReferenceScale() { return NavalSalvoAndArmorMath.armorReferenceScale(turretReferenceDamage, baseDamage); }
    public float apArmorIgnore() { return apArmorIgnore; }
    public boolean isCrossingTheTHeVulnerability() { return crossingTheTHeVuln; }
    public float aaProximityRadius() { return aaProximityRadius; }
    public boolean canInterceptMissiles() { return canInterceptMissiles; }
    public void setCanInterceptMissiles(boolean value) { this.canInterceptMissiles = value; }
    public ShellType shellType() { return ShellType.fromOrdinal(entityData.get(DATA_SHELL_TYPE)); }
    public void setShellType(ShellType type) { entityData.set(DATA_SHELL_TYPE, (byte) (type != null ? type.ordinal() : 0)); }
    public float gravityValue() { return entityData.get(DATA_GRAVITY); }
    public void setGravityValue(float gravity) { entityData.set(DATA_GRAVITY, Math.max(0.0F, gravity)); }
    public float visualScale() { return entityData.get(DATA_VISUAL_SCALE); }
    public void setVisualScale(float scale) { entityData.set(DATA_VISUAL_SCALE, Math.clamp(scale, 0.4F, 2.0F)); }

    public static NavalShellEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                          WeaponCombatSpec spec, ShellType shellType) {
        return createSalvoBarrel(level, shooter, muzzlePos, launchDir, spec, shellType,
                spec.baseDamage(), spec.baseDamage(), true);
    }

    // 0.5.2-A 多联物理交汇齐射单管工厂：携带整座标定基伤 turretReferenceDamage（防非线性护甲掉伤）与主弹破块开关。
    public static NavalShellEntity createSalvoBarrel(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                     WeaponCombatSpec spec, ShellType shellType,
                                                     float shellBaseDamage, float turretReferenceDamage,
                                                     boolean allowTerrainDestruction) {
        NavalShellEntity shell = new NavalShellEntity(ModEntityTypes.NAVAL_SHELL.get(), level);
        shell.initLaunch(shooter, muzzlePos, launchDir, FALLBACK_DIR, spec.muzzleSpeed(), false);
        shell.setShellType(shellType);
        shell.setGravityValue(spec.gravity());
        float scale = spec.barrels() >= 3 ? 1.10F : spec.isSecondary() ? 0.65F : 0.90F;
        shell.setVisualScale(scale);
        shell.baseDamage = Math.max(0.0F, shellBaseDamage);
        shell.turretReferenceDamage = Math.max(shell.baseDamage, turretReferenceDamage);
        GunClass gunClass = EquipmentDefinitions.find(spec.equipmentId())
                .flatMap(EquipmentDefinition::gunClass)
                .orElse(null);
        shell.heavyApCaliber = !spec.isSecondary()
                && NavalSalvoAndArmorMath.isHeavyApShell(false, gunClass, shell.turretReferenceDamage, scale);
        shell.heSplashRadius = spec.heSplashRadius();
        shell.apArmorIgnore = spec.apArmorIgnore();
        double aaRadiusBonus = shooter instanceof Player p
                ? EngineeringAttributeApplier.bonusesFor(p).effectValue("aa_proximity_radius") : 0.0;
        double safeAaBonus = Double.isFinite(aaRadiusBonus) ? Math.clamp(aaRadiusBonus, 0.0, 10.0) : 0.0;
        float aaRadius = (float) (spec.aaProximityRadius() * (1.0 + safeAaBonus));
        if (shooter instanceof ServerPlayer sp && PlayerRiggingRules.hasData(sp)
                && CoreTacticRuntime.isAaBarrageActive(sp, sp.getData(ModAttachments.PLAYER_RIGGING))) {
            aaRadius *= (float) Math.clamp(CoreTacticRuntime.tacticEffect(
                    CoreTacticMath.AA_BARRAGE, "aa_prox_mult", CoreTacticMath.AA_BARRAGE_PROX_RADIUS_MULT), 0.5, 3.0);
        }
        shell.aaProximityRadius = Float.isFinite(aaRadius) ? Math.clamp(aaRadius, 0.0F, 64.0F) : 0.0F;
        shell.secondaryAutoFire = spec.isSecondary();
        shell.canInterceptMissiles = spec.canInterceptMissiles();
        shell.initPlayerWeaponsFree(shooter, !spec.isSecondary());
        shell.allowTerrainDestruction = !spec.isSecondary() && shellType != ShellType.AA && allowTerrainDestruction;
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
        shell.initLaunch(shooter, muzzlePos, launchDir, FALLBACK_DIR, speed, true);
        ShellType resolvedType = shellType == null ? ShellType.HE : shellType;
        shell.setShellType(resolvedType);
        shell.setGravityValue(gravity);
        shell.setVisualScale(visualScale);
        shell.allowTerrainDestruction = resolvedType != ShellType.AA && allowTerrainDestruction;
        shell.baseDamage = Math.max(0.0F, baseDamage);
        shell.turretReferenceDamage = shell.baseDamage;
        shell.heavyApCaliber = NavalSalvoAndArmorMath.isHeavyApShell(true, shell.turretReferenceDamage, visualScale);
        shell.heSplashRadius = Math.max(0.5F, splashRadius);
        shell.apArmorIgnore = Math.clamp(apArmorIgnore, 0.0F, 0.85F);
        shell.aaProximityRadius = Math.max(0.5F, aaProximityRadius);
        shell.secondaryAutoFire = false;
        shell.initFriendlyFire(shooter, ffSpec);
        shell.updateRotation();
        return shell;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SHELL_TYPE, (byte) 0);
        builder.define(DATA_GRAVITY, 0.035F);
        builder.define(DATA_VISUAL_SCALE, 1.0F);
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
        return canHitStandardEntity(target) && isAllowedBySecondaryGuard(target);
    }

    private boolean isAllowedBySecondaryGuard(Entity target) {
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
                double f = 1.0 / clientLerpSteps--;
                setPos(getX() + (clientLerpX - getX()) * f,
                        getY() + (clientLerpY - getY()) * f,
                        getZ() + (clientLerpZ - getZ()) * f);
            } else {
                Vec3 vel = getDeltaMovement();
                setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
                if (!isNoGravity()) setDeltaMovement(vel.x, vel.y - gravityValue(), vel.z);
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
        if (shellType() == ShellType.AA && tickCount >= AA_ARM_TICKS && checkAaProximityFuze(hit)) {
            return;
        }
        if (shellType() == ShellType.AP && level() instanceof ServerLevel sl) {
            if (resolveApSegment(sl, hit)) return;
        } else if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            onHit(hit);
            if (isRemoved() || detonated) return;
        }

        Vec3 vel = getDeltaMovement();
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
        if (isInWater()) {
            if (!waterSplashPlayed) {
                waterSplashPlayed = true;
                if (level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.2, getZ(), 18, 0.4, 0.6, 0.4, 0.2);
                    sl.playSound(null, getX(), getY(), getZ(), ModSounds.SHELL_SPLASH_WATER.get(),
                            isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS, 0.85F, 1.0F);
                }
            }
            setDeltaMovement(vel.scale(0.84).add(0.0, -gravityValue() * 0.5, 0.0));
            if (++underwaterTicks >= MAX_UNDERWATER_TICKS) {
                switch (shellType()) {
                    case HE -> detonateHe(null);
                    case AA -> detonateAa(position());
                    case AP -> discard();
                }
                return;
            }
        } else if (!isNoGravity()) {
            // 与 BallisticFcsSolver.simulateDiscretePosition 严格一致的离散推进。
            setDeltaMovement(vel.x, vel.y - gravityValue(), vel.z);
        }
        updateRotation();
    }

    /** 同一 tick 内只用剩余线段重查，贯穿不额外推进位置、重力或寿命。 */
    private boolean resolveApSegment(ServerLevel level, HitResult first) {
        Vec3 start = position();
        Vec3 end = start.add(getDeltaMovement());
        HitResult hit = first;
        for (int pass = 0; pass <= NavalTerrainMath.MAX_AP_BLOCKS; pass++) {
            Vec3 point = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
            if (apPath != null && !apPath.crossHoles(level, start, point)) {
                discard();
                return true;
            }
            if (hit.getType() == HitResult.Type.MISS) return false;
            BlockState before = hit instanceof BlockHitResult block ? level.getBlockState(block.getBlockPos()) : null;
            if (EventHooks.onProjectileImpact(this, hit) || isRemoved()) {
                discard();
                return true;
            }
            if (!(hit instanceof BlockHitResult block) || !allowTerrainDestruction || !Config.SHELL_TERRAIN_DESTRUCTION.get()) {
                onHit(hit);
                return true;
            }
            if (apPath == null) joinApSalvo(new ApSalvo(turretReferenceDamage));
            if (!apPath.penetrate(level, this, block, before)) {
                onHit(hit);
                return true;
            }
            if (!apPath.canContinue()) {
                discard();
                return true;
            }
            if (point.distanceToSqr(end) < 1.0E-14) return false;
            if (start.distanceToSqr(point) < 1.0E-14) break;
            start = point;
            if (!NavalCombatDamage.isSegmentLoaded(level, start, end)) break;
            hit = NavalCombatDamage.traceImpactSegment(this, start, end.subtract(start), this::canHitEntity);
        }
        discard();
        return true;
    }

    private boolean checkAaProximityFuze(HitResult moveHit) {
        double radius = aaProximityRadius;
        Vec3 pos = position(), vel = getDeltaMovement();
        double velLenSqr = vel.lengthSqr();
        if (radius <= 0.2 || velLenSqr < 1.0E-4) return false;

        double maxT = moveHit.getType() == HitResult.Type.MISS
                ? 1.0 : Math.clamp(moveHit.getLocation().subtract(pos).dot(vel) / velLenSqr, 0.0, 1.0);
        Vec3 end = pos.add(vel.scale(maxT));
        Entity observer = getOwner() != null ? getOwner() : this;
        List<Entity> candidates = level().getEntities(this, new AABB(pos, end).inflate(radius),
                e -> (e instanceof LivingEntity && !NavalCombatDamage.isFriendlyOrImmune(this, e, getOwner(), isHostile(), true)
                        && !NavalFactionPolicy.isExemptFromWeaponHit(e, getOwner(), isHostile(), weaponsFree)
                        && isAllowedBySecondaryGuard(e))
                        || (e instanceof NavalAircraftEntity plane && !plane.isTerminated() && isValidAaAircraftTarget(plane, false))
                        || (canInterceptMissiles && e instanceof NavalMissileEntity missile && !missile.isTerminated() && missile.isAntiShip()
                        && NavalCombatDamage.isMissileHostileTo(missile, observer)));
        Vec3 bestDetonation = null;
        double bestT = Double.MAX_VALUE;
        for (Entity candidate : candidates) {
            double t = Math.clamp(candidate.getBoundingBox().getCenter().subtract(pos).dot(vel) / velLenSqr, 0.0, maxT);
            Vec3 closest = pos.add(vel.scale(t));
            if (t < bestT && NavalCombatDamage.distanceToHitbox(candidate, closest) <= radius
                    && NavalCombatDamage.hasClearBlastLine(level(), this, closest, candidate)) {
                bestT = t;
                bestDetonation = closest;
            }
        }
        if (bestDetonation == null) return false;
        detonateAa(bestDetonation);
        return true;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide || detonated) return;
        // HE/AA 的溅射只结算生物。主炮直击水晶另走非爆炸伤害，保留原版自爆与龙战回调；AP 已走直击。
        if (result.getEntity() instanceof EndCrystal crystal && shellType() != ShellType.AP
                && !secondaryAutoFire && !isHostile() && getOwner() instanceof Player player) {
            NavalCombatDamage.hurtWithArmorPenetration(level(), this, player, crystal,
                    baseDamage * shellType().damageMultiplier(), 0.0F, false, 1.0F, RiggingHitFeedbackPayload.HIT_NORMAL);
        }
        switch (shellType()) {
            case HE -> detonateHe(result);
            case AP -> hitAp(result.getLocation(), result.getEntity());
            case AA -> detonateAa(result.getLocation());
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide || detonated) return;
        Vec3 impact = result.getLocation();
        switch (shellType()) {
            case HE -> detonateHe(result);
            case AA -> detonateAa(impact);
            case AP -> {
                detonated = true;
                if (level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 8, 0.2, 0.2, 0.2, 0.12);
                    sl.playSound(null, impact.x, impact.y, impact.z, ModSounds.SHELL_RICOCHET.get(),
                            isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS, 0.65F, 1.05F);
                }
                discard();
            }
        }
    }

    private void detonateHe(@Nullable HitResult hit) {
        if (!claimDetonation()) return;
        Vec3 impact = hit == null ? position() : hit.getLocation();
        Entity directTarget = hit instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
        boolean hostile = isHostile();
        float dmg = baseDamage * ShellType.HE.damageMultiplier();
        LivingEntity igniteTarget = null;
        float igniteSeconds = 0.0F;
        if (directTarget instanceof LivingEntity living) {
            if (!hostile) {
                igniteTarget = living;
                igniteSeconds = 3.0F;
            } else if (Config.isHostileHeIgnitionEnabled()
                    && getOwner() instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity abyssal) {
                var tier = abyssal.activeSpec().tier();
                float chance = com.lex0v0.piranport.domain.combat.NavalArmorClass.hostileHeIgniteChance(tier);
                if (chance > 0.0F && random.nextFloat() < chance) {
                    igniteTarget = living;
                    igniteSeconds = com.lex0v0.piranport.domain.combat.NavalArmorClass.hostileHeIgniteSeconds(tier);
                }
            }
        }
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), impact, heSplashRadius, dmg,
                ModDamageTypes.NAVAL_EXPLOSION, false, 1.0F, false, dmg, e -> true,
                igniteTarget, igniteSeconds, hostile, weaponsFree);
        if (hit != null && !isInWater()) {
            NavalCombatDamage.triggerBlockExplosion(this, getOwner(), hit, heWeapon, turretReferenceDamage);
        }
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.EXPLOSION, impact.x, impact.y, impact.z, 1, 0.0, 0.0, 0.0, 0.0);
            sl.sendParticles(ParticleTypes.FLAME, impact.x, impact.y, impact.z, 10, 0.35, 0.35, 0.35, 0.08);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, impact.x, impact.y, impact.z, 8, 0.4, 0.4, 0.4, 0.04);
            sl.playSound(null, impact.x, impact.y, impact.z,
                    turretReferenceDamage >= 22.0F ? ModSounds.SHELL_IMPACT_ARMOR_HEAVY.get() : ModSounds.SHELL_IMPACT_ARMOR.get(),
                    hostile ? SoundSource.HOSTILE : SoundSource.PLAYERS,
                    allowTerrainDestruction ? 1.15F : 0.72F, 1.0F);
        }
        discard();
    }

    private void hitAp(Vec3 impact, Entity target) {
        if (!claimDetonation()) return;
        float dmg = baseDamage * ShellType.AP.damageMultiplier();
        if (apPath != null) dmg *= apPath.damageScale();
        boolean lightSmallNaval = NavalCombatDamage.isLightSmallNavalTarget(target);
        float targetArmor = NavalCombatDamage.navalOverpenArmor(target);
        boolean overpen = NavalSalvoAndArmorMath.shouldOverpenetrate(
                heavyApCaliber, lightSmallNaval, targetArmor, random.nextDouble());
        if (overpen) {
            dmg *= NavalSalvoAndArmorMath.OVERPEN_DAMAGE_MULTIPLIER;
        }
        byte feedbackKind = overpen ? RiggingHitFeedbackPayload.HIT_OVERPENETRATION : RiggingHitFeedbackPayload.HIT_AP_PENETRATION;
        NavalCombatDamage.hurtWithArmorPenetration(level(), this, getOwner(), target, dmg, apArmorIgnore,
                isHostile(), armorReferenceScale(), feedbackKind);
        if (level() instanceof ServerLevel sl) {
            SoundSource source = isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS;
            if (overpen) {
                sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 8, 0.2, 0.2, 0.2, 0.18);
                sl.sendParticles(ParticleTypes.POOF, impact.x, impact.y, impact.z, 3, 0.15, 0.15, 0.15, 0.04);
                sl.playSound(null, impact.x, impact.y, impact.z, ModSounds.SHELL_RICOCHET.get(), source, 0.90F, 1.12F);
            } else {
                sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 12, 0.25, 0.25, 0.25, 0.15);
                sl.sendParticles(isHostile() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                        impact.x, impact.y, impact.z, 4, 0.15, 0.15, 0.15, 0.05);
                sl.playSound(null, impact.x, impact.y, impact.z,
                        heavyApCaliber ? ModSounds.SHELL_IMPACT_ARMOR_HEAVY.get() : ModSounds.SHELL_IMPACT_ARMOR.get(),
                        source, 0.95F, 1.0F);
            }
        }
        discard();
    }

    private void detonateAa(Vec3 impact) {
        if (!claimDetonation()) return;
        float groundDmg = baseDamage * ShellType.AA.damageMultiplier();
        float aerialRatio = ShellType.AA_AERIAL_MULTIPLIER / ShellType.AA.damageMultiplier();
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), impact, aaProximityRadius, groundDmg,
                ModDamageTypes.NAVAL_EXPLOSION, true, aerialRatio, false, groundDmg,
                target -> isAllowedBySecondaryGuard(target) && NavalCombatDamage.hasClearBlastLine(level(), this, impact, target),
                null, isHostile(), weaponsFree);

        AABB airBox = AABB.ofSize(impact, aaProximityRadius * 2.0, aaProximityRadius * 2.0, aaProximityRadius * 2.0);
        float airDmg = baseDamage * ShellType.AA_AERIAL_MULTIPLIER;
        for (NavalAircraftEntity plane : level().getEntitiesOfClass(NavalAircraftEntity.class, airBox,
                p -> !p.isTerminated() && isValidAaAircraftTarget(p, true))) {
            if (NavalCombatDamage.distanceToHitbox(plane, impact) <= aaProximityRadius
                    && NavalCombatDamage.hasClearBlastLine(level(), this, impact, plane)) {
                plane.hurtAircraft(this, getOwner(), airDmg, isHostile());
            }
        }
        if (canInterceptMissiles) {
            Entity observer = getOwner() != null ? getOwner() : this;
            for (NavalMissileEntity missile : level().getEntitiesOfClass(NavalMissileEntity.class, airBox,
                    m -> !m.isTerminated() && m.isAntiShip() && NavalCombatDamage.isMissileHostileTo(m, observer))) {
                if (NavalCombatDamage.distanceToHitbox(missile, impact) <= aaProximityRadius
                        && NavalCombatDamage.hasClearBlastLine(level(), this, impact, missile)
                        && missile.terminateOnce(NavalMissileEntity.TerminationCause.INTERCEPTED)
                        && level() instanceof ServerLevel sl) {
                    if (!isHostile() && observer instanceof ServerPlayer sp) {
                        ModAdvancements.grant(sp, ModAdvancements.AIR_DEFENSE_ACE);
                    }
                    Vec3 mp = missile.position();
                    sl.sendParticles(ParticleTypes.FLASH, mp.x, mp.y, mp.z, 1, 0.0, 0.0, 0.0, 0.0);
                    sl.sendParticles(ParticleTypes.EXPLOSION, mp.x, mp.y, mp.z, 2, 0.2, 0.2, 0.2, 0.02);
                }
            }
        }
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.POOF, impact.x, impact.y, impact.z, 12, 0.45, 0.45, 0.45, 0.04);
            sl.sendParticles(ParticleTypes.FIREWORK, impact.x, impact.y, impact.z, 10, 0.35, 0.35, 0.35, 0.08);
            sl.playSound(null, impact.x, impact.y, impact.z, ModSounds.AA_FIRE.get(),
                    isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS, 0.95F, 1.05F);
        }
        discard();
    }

    private boolean isValidAaAircraftTarget(NavalAircraftEntity plane, boolean allowFriendlyFire) {
        if (!isHostile()) return plane.isHostileTo(getOwner());
        if (!plane.isHostile()) return true;
        if (!allowFriendlyFire) return false;
        var ff = NavalCombatDamage.evaluateFriendlyFire(level(), this, getOwner(), plane, true, false);
        return ff != null && ff.allowDamage();
    }

    private void spawnClientTrail() {
        if (tickCount % 2 != 0) return;
        Vec3 pos = position();
        ShellType type = shellType();
        if (isHostile()) {
            var primary = type == ShellType.AP ? ParticleTypes.SOUL_FIRE_FLAME
                    : type == ShellType.AA ? ParticleTypes.CLOUD : ParticleTypes.FLAME;
            double smokeVy = type == ShellType.AP ? 0.015 : type == ShellType.AA ? 0.01 : 0.02;
            level().addParticle(primary, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
            level().addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0.0, smokeVy, 0.0);
            return;
        }
        level().addParticle(type == ShellType.AA ? ParticleTypes.CLOUD : ParticleTypes.SMOKE,
                pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
        if (type != ShellType.AA) {
            level().addParticle(ParticleTypes.SMALL_FLAME, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
        }
    }
}
