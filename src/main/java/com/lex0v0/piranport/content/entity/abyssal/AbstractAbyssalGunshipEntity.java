package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import net.minecraft.world.entity.Entity;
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
    public static final float SHARED_BOARD_EXTRA_DISPERSION_DEG = 2.2F;

    protected record GunshipProfile(int initialFireCooldown, int initialTorpedoCooldown,
                                      float turretTurnStep, float headTurnStep, float pitchTurnStep,
                                      int strafeFlipDuration, String fireLogAction,
                                      double muzzleSideOffset, double muzzleForwardOffset, double muzzleYOffset) {
        static final GunshipProfile DEFAULT = new GunshipProfile(
                25, 75, 16.0F, 20.0F, 14.0F, 24, "light_gunship_fire", 0.58, 0.55, 1.32);

        GunshipProfile withTorpedoCooldown(int cooldown) {
            return new GunshipProfile(initialFireCooldown, cooldown, turretTurnStep, headTurnStep,
                    pitchTurnStep, strafeFlipDuration, fireLogAction, muzzleSideOffset, muzzleForwardOffset, muzzleYOffset);
        }
    }

    private final GunshipProfile profile;
    protected final AbyssalWeaponRuntime weaponRuntime;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;
    private @Nullable LivingEntity combatTarget;
    private int stealthDropGraceTicks;
    private @Nullable Vec3 lastTargetPos;
    private Vec3 targetVelocity = Vec3.ZERO;

    protected AbstractAbyssalGunshipEntity(EntityType<? extends PathfinderMob> type, Level level,
                                           ResourceLocation defaultSpecId, AbyssalShipSpec fallbackSpec, int xpReward) {
        this(type, level, defaultSpecId, fallbackSpec, xpReward, GunshipProfile.DEFAULT);
    }

    protected AbstractAbyssalGunshipEntity(EntityType<? extends PathfinderMob> type, Level level,
                                           ResourceLocation defaultSpecId, AbyssalShipSpec fallbackSpec,
                                           int xpReward, GunshipProfile profile) {
        super(type, level, defaultSpecId, fallbackSpec, xpReward);
        this.profile = profile;
        this.weaponRuntime = new AbyssalWeaponRuntime(profile.initialFireCooldown(), profile.initialTorpedoCooldown());
    }

    protected static AttributeSupplier.Builder createGunshipAttributes(AbyssalShipSpec spec, double knockbackRes) {
        return createShipAttributes(spec, knockbackRes);
    }

    public AbyssalWeaponRuntime weaponRuntime() {
        return weaponRuntime;
    }

    @Override
    protected void onSquadShaken() {
        weaponRuntime.onSquadShaken(this);
    }

    @Override
    public boolean receiveSquadLogisticsBoost(float cooldownTrimRatio) {
        return weaponRuntime.applyLogisticsCooldownTrim(cooldownTrimRatio);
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
        if (!isAlive() || isNoAi() || isCampaignDisengaging()) {
            resetCombatCycle();
            if (!isCampaignDisengaging()) clearSurfaceDrive();
            return;
        }
        syncSpecIfCatalogChanged();
        weaponRuntime.tickPassiveCooldowns(sl);

        AbyssalShipSpec spec = activeSpec();
        AbyssalFleetSquad squad = activeSquad(sl);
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
        boolean directVisualTarget = target != null
                && (target == candidate || isValidCombatTarget(sl, target, spec.sightRange(), true, false, null, false, hasSonar));
        if (directVisualTarget) {
            reportDirectContactToSquad(sl, target);
            trackAndManeuver(target, spec, squad);
            weaponRuntime.tickMainBattery(sl, this, target, targetVelocity, spec, this::computeMuzzlePosition, profile.fireLogAction(), 0.0F, squad);
            weaponRuntime.tickCloseDefenseSecondary(sl, this, target, spec.weapons().secondaryAa(), position().add(0.0, 1.32, 0.0));
            weaponRuntime.tickTorpedoTube(sl, this, target, targetVelocity, spec.weapons().torpedoTube(), false, position().add(0.0, 0.25, 0.0));
            weaponRuntime.tickDepthCharge(sl, this, target, targetVelocity, spec.weapons().aswSuite());
            weaponRuntime.tickAntiShipMissile(sl, this, target, spec.weapons().missilePod());
            onCombatTick(target, spec);
            return;
        }

        // 无直接单舰目标：查询编队共享态势板（严格遵守沙盒掩体红线：仅真实无遮挡视线且 <=1.25x 视距才允许附加 +2.2° 散布远射；无视线仅绕位预瞄绝不穿墙）。
        if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            double relayRange = spec.sightRange() * squad.sharedContactRangeMultiplier();
            AbyssalFleetSquad.SharedContact shared = squad.findNearestContact(sl.getGameTime(), position(), relayRange, false);
            if (shared != null) {
                Entity sharedEnt = sl.getEntity(shared.targetUuid());
                LivingEntity sharedLiving = sharedEnt instanceof LivingEntity le ? le : null;
                boolean canRelayFire = sharedLiving != null
                        && isValidCombatTarget(sl, sharedLiving, relayRange, true, true, getEyePosition(), false, true, false);
                if (canRelayFire) {
                    trackAndManeuver(sharedLiving, spec, squad);
                    weaponRuntime.tickMainBattery(sl, this, sharedLiving, targetVelocity, spec,
                            this::computeMuzzlePosition, profile.fireLogAction(), SHARED_BOARD_EXTRA_DISPERSION_DEG, squad);
                    if (shared.submerged()) {
                        weaponRuntime.tickDepthCharge(sl, this, sharedLiving, targetVelocity, spec.weapons().aswSuite());
                    }
                    return;
                }
                // 掩体阻挡或超距无直视线：严禁开火，仅面向最后已知方位预瞄并尝试机动绕位寻找射界。
                resetCombatCycle();
                combatTarget = null;
                aimTurretTowardPoint(shared.lastKnownPos().add(0.0, 1.0, 0.0));
                if (isSurfaceFloating()) {
                    if (!driveCampaignReturnIfFar(spec)) {
                        driveSharedContactFlank(sl, shared.lastKnownPos(), spec, squad);
                    }
                }
                return;
            }
        }

        resetCombatCycle();
        combatTarget = null;
        if (isSurfaceFloating()) {
            if (driveCampaignReturnIfFar(spec)) {
                return;
            }
            if (squad != null && squad.state() == AbyssalSquadState.ACTIVE && !getUUID().equals(squad.activeFlagshipUuid())) {
                AbyssalDoctrineSteering.SteeringResult idle = AbyssalDoctrineSteering.computeIdleSquadDrive(sl, this, squad, spec, false);
                applySteeringResult(idle);
            } else if (homeAnchor != null) {
                driveIdleHomeBehavior(spec);
            } else {
                clearSurfaceDrive();
            }
        } else {
            clearSurfaceDrive();
        }
    }

    private void trackAndManeuver(LivingEntity target, AbyssalShipSpec spec, @Nullable AbyssalFleetSquad squad) {
        if (target != combatTarget) {
            resetCombatCycle();
            combatTarget = target;
        }
        updateTargetVelocity(target);
        updateTurretFacing(target);
        if (isSurfaceFloating() && !driveCampaignReturnIfFar(spec)) {
            driveDoctrineManeuver(target, spec, squad);
        }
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

    private void aimTurretTowardPoint(Vec3 aim) {
        double dx = aim.x - getX();
        double dy = aim.y - getEyeY();
        double dz = aim.z - getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(0.1, horiz)));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), targetYaw, profile.turretTurnStep()));
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), targetYaw, profile.headTurnStep()));
        setXRot(Mth.clamp(Mth.approachDegrees(getXRot(), targetPitch, profile.pitchTurnStep()), -35.0F, 35.0F));
    }

    private void updateTurretFacing(LivingEntity target) {
        Vec3 aim = weaponRuntime.lockedAimPoint() != null
                ? weaponRuntime.lockedAimPoint()
                : target.getBoundingBox().getCenter();
        aimTurretTowardPoint(aim);
    }

    private void driveSharedContactFlank(ServerLevel sl, Vec3 contactPos, AbyssalShipSpec spec, AbyssalFleetSquad squad) {
        if (strafeFlipCooldown > 0) strafeFlipCooldown--;
        double dx = contactPos.x - getX();
        double dz = contactPos.z - getZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 1.0) {
            applySteeringResult(AbyssalDoctrineSteering.computeIdleSquadDrive(sl, this, squad, spec, false));
            return;
        }
        double rx = dx / dist;
        double rz = dz / dist;
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;
        double dirX = rx * 0.55 + tx * 0.85;
        double dirZ = rz * 0.55 + tz * 0.85;
        double len = Math.hypot(dirX, dirZ);
        AbyssalDoctrineSteering.SteeringResult res = AbyssalDoctrineSteering.blendWithSquad(
                sl, this, squad, dirX / len, dirZ / len, spec.cruiseSpeed() * 0.85, 0.85, false);
        applySteeringResult(res);
    }

    private void driveDoctrineManeuver(LivingEntity target, AbyssalShipSpec spec, @Nullable AbyssalFleetSquad squad) {
        if (strafeFlipCooldown > 0) strafeFlipCooldown--;
        AbyssalDoctrineSteering.SteeringResult res =
                AbyssalDoctrineSteering.computeSurfaceDrive(this, target, spec, weaponRuntime, strafeRight, squad);
        applySteeringResult(res);
    }

    private void applySteeringResult(AbyssalDoctrineSteering.SteeringResult res) {
        if (res.flipStrafe() && strafeFlipCooldown <= 0) {
            strafeRight = !strafeRight;
            strafeFlipCooldown = profile.strafeFlipDuration();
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
        double sideX = -Mth.cos(bodyRad) * profile.muzzleSideOffset() * sideSign;
        double sideZ = -Mth.sin(bodyRad) * profile.muzzleSideOffset() * sideSign;
        float turretRad = turretYawDeg() * Mth.DEG_TO_RAD;
        return new Vec3(
                getX() + sideX - Mth.sin(turretRad) * profile.muzzleForwardOffset(),
                getY() + profile.muzzleYOffset(),
                getZ() + sideZ + Mth.cos(turretRad) * profile.muzzleForwardOffset());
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
