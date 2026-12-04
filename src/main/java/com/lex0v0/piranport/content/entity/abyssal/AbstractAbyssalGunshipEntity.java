package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海炮舰共用基类（驱逐 / 轻巡 / 重巡 / 战巡 / 战列）：统一 6 槽武器运行时、8 种战术倾向机动、LivingEntity 泛化索敌/反击与数据驱动声呐反潜。
public abstract class AbstractAbyssalGunshipEntity extends AbstractAbyssalShipEntity {
    private static final double HOME_PATROL_MAX_RADIUS = 38.0;

    protected final AbyssalWeaponRuntime weaponRuntime;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;
    private @Nullable LivingEntity combatTarget;
    private int stealthDropGraceTicks;
    private @Nullable Vec3 lastTargetPos;
    private Vec3 targetVelocity = Vec3.ZERO;

    protected AbstractAbyssalGunshipEntity(EntityType<? extends PathfinderMob> type, Level level,
                                           ResourceLocation defaultSpecId, AbyssalShipSpec fallbackSpec, int xpReward) {
        super(type, level, defaultSpecId, fallbackSpec, xpReward);
        this.weaponRuntime = new AbyssalWeaponRuntime(initialFireCooldown(), initialTorpedoCooldown());
    }

    protected static AttributeSupplier.Builder createGunshipAttributes(AbyssalShipSpec spec, double knockbackRes) {
        return createShipAttributes(spec, knockbackRes);
    }

    protected int initialFireCooldown() {
        return 25;
    }

    protected int initialTorpedoCooldown() {
        return 75;
    }

    protected double leadFactor() {
        return 0.42;
    }

    protected float dispersionDeg() {
        return 2.0F;
    }

    protected float turretTurnStep() {
        return 16.0F;
    }

    protected float headTurnStep() {
        return 20.0F;
    }

    protected float pitchTurnStep() {
        return 14.0F;
    }

    protected int strafeFlipDuration() {
        return 24;
    }

    protected String fireLogAction() {
        return "light_gunship_fire";
    }

    public AbyssalWeaponRuntime weaponRuntime() {
        return weaponRuntime;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isSurfaceFloating() && getDeltaMovement().horizontalDistanceSqr() > 0.002 && tickCount % 4 == 0) {
                level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.06, getZ(), 0.0, 0.06, 0.0);
            }
            if (isChargingSalvo() && tickCount % 2 == 0) {
                Vec3 left = computeMuzzlePosition(false);
                Vec3 right = computeMuzzlePosition(true);
                level().addParticle(ParticleTypes.FLAME, left.x, left.y, left.z, 0.0, 0.04, 0.0);
                level().addParticle(ParticleTypes.FLAME, right.x, right.y, right.z, 0.0, 0.04, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (!isAlive() || isNoAi()) {
            resetCombatCycle();
            clearSurfaceDrive();
            return;
        }
        syncSpecIfCatalogChanged();
        weaponRuntime.tickPassiveCooldowns(sl);

        AbyssalShipSpec spec = activeSpec();
        // 防空副炮与防空导弹独立警戒空域，无需等待水面主目标进入视线。
        Vec3 aaOrigin = position().add(0.0, 1.55, 0.0);
        weaponRuntime.tickAntiAirMissile(sl, this, spec.weapons().missilePod(), aaOrigin);
        weaponRuntime.tickAntiAirSecondary(sl, this, spec.weapons().secondaryAa(), aaOrigin);

        boolean hasSonar = canDetectSubmergedStealth();
        LivingEntity previous = getTarget();
        boolean keepPrevious = previous != null
                && isValidCombatTarget(sl, previous, spec.sightRange(), true, false, null, false, hasSonar, false);
        if (keepPrevious && previous instanceof ServerPlayer sp
                && RiggingTransformRules.isSubmarineStealthed(sp)) {
            double maxStealthDetect = effectiveStealthDetectionRange(spec.sightRange(), hasSonar);
            if (distanceToSqr(sp) > maxStealthDetect * maxStealthDetect) {
                stealthDropGraceTicks++;
                if (stealthDropGraceTicks >= RE_STEALTH_DROP_GRACE_TICKS) {
                    keepPrevious = false;
                    stealthDropGraceTicks = 0;
                }
            } else {
                stealthDropGraceTicks = 0;
            }
        } else {
            stealthDropGraceTicks = 0;
        }

        LivingEntity candidate;
        if (keepPrevious) {
            LivingEntity closerAttacker = findCloserRetaliationTarget(
                    sl, previous, spec.sightRange(), true, false, null, false, hasSonar);
            candidate = closerAttacker != null ? closerAttacker : previous;
        } else {
            candidate = findBestCombatTarget(sl, spec.sightRange(), true, false, null, false, hasSonar);
        }
        if (candidate != previous) {
            setTarget(candidate);
        }
        LivingEntity target = getTarget();
        if (target == null || (target != candidate && !isValidCombatTarget(sl, target, spec.sightRange(), true, false, null, false, hasSonar))) {
            resetCombatCycle();
            if (isSurfaceFloating() && homeAnchor != null) {
                driveIdleHomeBehavior(spec);
            } else {
                clearSurfaceDrive();
            }
            return;
        }
        if (target != combatTarget) {
            resetCombatCycle();
            combatTarget = target;
        }

        updateTargetVelocity(target);
        updateTurretFacing(target);
        if (isSurfaceFloating()) {
            driveDoctrineManeuver(target, spec);
        }

        weaponRuntime.tickMainBattery(sl, this, target, targetVelocity, spec, this::computeMuzzlePosition, fireLogAction());
        weaponRuntime.tickCloseDefenseSecondary(sl, this, target, spec.weapons().secondaryAa(), position().add(0.0, 1.32, 0.0));
        weaponRuntime.tickTorpedoTube(sl, this, target, targetVelocity, spec.weapons().torpedoTube(), false, position().add(0.0, 0.25, 0.0));
        weaponRuntime.tickDepthCharge(sl, this, target, targetVelocity, spec.weapons().aswSuite());
        weaponRuntime.tickAntiShipMissile(sl, this, target, spec.weapons().missilePod());
        onCombatTick(target, spec);
    }

    protected void onCombatTick(LivingEntity target, AbyssalShipSpec spec) {
        // 子类可选自定义钩子（常规炮雷/防空/深弹/导弹均已统一由 weaponRuntime 调度）。
    }

    protected void driveIdleHomeBehavior(AbyssalShipSpec spec) {
        if (homeAnchor == null) {
            clearSurfaceDrive();
            return;
        }
        double dx = (homeAnchor.getX() + 0.5) - getX();
        double dz = (homeAnchor.getZ() + 0.5) - getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 1.0) {
            clearSurfaceDrive();
            return;
        }
        double rx = dx / dist;
        double rz = dz / dist;
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;
        double radial = dist > HOME_PATROL_MAX_RADIUS ? 0.75 : dist < 16.0 ? -0.55 : 0.0;
        double dirX = tx * 0.7 + rx * radial;
        double dirZ = tz * 0.7 + rz * radial;
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) {
            clearSurfaceDrive();
            return;
        }
        double nx = dirX / len;
        double nz = dirZ / len;
        if (!hasClearSurfaceAhead(nx, nz, 2.4)) {
            strafeRight = !strafeRight;
            clearSurfaceDrive();
            return;
        }
        setSurfaceDrive(nx * spec.cruiseSpeed() * 0.45, nz * spec.cruiseSpeed() * 0.45);
    }

    private void updateTargetVelocity(LivingEntity target) {
        Vec3 pos = target.position();
        if (lastTargetPos == null || pos.distanceToSqr(lastTargetPos) > 16.0) {
            lastTargetPos = pos;
            targetVelocity = Vec3.ZERO;
            return;
        }
        Vec3 delta = pos.subtract(lastTargetPos);
        lastTargetPos = pos;
        targetVelocity = targetVelocity.scale(0.6).add(delta.scale(0.4));
    }

    private void updateTurretFacing(LivingEntity target) {
        Vec3 aim = weaponRuntime.lockedAimPoint() != null
                ? weaponRuntime.lockedAimPoint()
                : target.getBoundingBox().getCenter();
        double dx = aim.x - getX();
        double dy = aim.y - getEyeY();
        double dz = aim.z - getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(0.1, horiz)));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), targetYaw, turretTurnStep()));
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), targetYaw, headTurnStep()));
        setXRot(Mth.clamp(Mth.approachDegrees(getXRot(), targetPitch, pitchTurnStep()), -35.0F, 35.0F));
    }

    private void driveDoctrineManeuver(LivingEntity target, AbyssalShipSpec spec) {
        if (strafeFlipCooldown > 0) strafeFlipCooldown--;
        AbyssalDoctrineSteering.SteeringResult res =
                AbyssalDoctrineSteering.computeSurfaceDrive(this, target, spec, weaponRuntime, strafeRight);
        if (res.flipStrafe() && strafeFlipCooldown <= 0) {
            strafeRight = !strafeRight;
            strafeFlipCooldown = strafeFlipDuration();
        }
        if (Math.abs(res.vx()) > 1.0E-5 || Math.abs(res.vz()) > 1.0E-5) {
            setSurfaceDrive(res.vx(), res.vz());
        } else {
            clearSurfaceDrive();
        }
    }

    public Vec3 computeMuzzlePosition(boolean rightSide) {
        float bodyRad = yBodyRot * Mth.DEG_TO_RAD;
        float sideSign = rightSide ? 1.0F : -1.0F;
        double sideX = -Mth.cos(bodyRad) * 0.58 * sideSign;
        double sideZ = -Mth.sin(bodyRad) * 0.58 * sideSign;
        float turretRad = turretYawDeg() * Mth.DEG_TO_RAD;
        return new Vec3(
                getX() + sideX - Mth.sin(turretRad) * 0.55,
                getY() + 1.32,
                getZ() + sideZ + Mth.cos(turretRad) * 0.55);
    }

    private void resetCombatCycle() {
        weaponRuntime.resetCombatCycles(this);
        combatTarget = null;
        stealthDropGraceTicks = 0;
        lastTargetPos = null;
        targetVelocity = Vec3.ZERO;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        weaponRuntime.saveAdditional(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        weaponRuntime.loadAdditional(tag);
    }
}
