package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.ObservationSource;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSubmarineEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy;
import com.lex0v0.piranport.registry.ModAttachments;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 玩家瞬态火控锁定状态：存累积有效锁定 tick 与位置差分速度，区分物理视线遮挡与转头偏离视界。
public final class FireControlLockState {
    public static final int GRACE_TICKS = 60;
    public static final int MAX_ACCUMULATED_TICKS = 200;
    public static final double MAINTAIN_CONE_DEG = 35.0;
    private static final double TELEPORT_THRESHOLD_SQR = 16.0;
    private static final double VELOCITY_EMA_ALPHA = 0.40;

    private @Nullable UUID targetUuid;
    private int targetEntityId = -1;
    private int accumulatedLockTicks;
    private float lockProgressAccumulator;
    private int graceTicksRemaining;
    private LockStatus status = LockStatus.TRACKING;
    private ObservationSource observationSource = ObservationSource.SELF;
    private @Nullable ResourceKey<Level> lastDimension;
    private @Nullable Vec3 lastSamplePos;
    private Vec3 smoothedVelocity = Vec3.ZERO;

    public @Nullable UUID targetUuid() { return targetUuid; }
    public int targetEntityId() { return targetEntityId; }
    public int accumulatedLockTicks() { return accumulatedLockTicks; }
    public LockStatus status() { return status; }
    public ObservationSource observationSource() { return observationSource; }
    public boolean lineOfSightValid() { return hasLock() && status == LockStatus.TRACKING; }
    public Vec3 smoothedVelocity() { return smoothedVelocity; }
    public boolean hasLock() { return targetUuid != null && targetEntityId >= 0; }

    public void clear() {
        targetUuid = null;
        targetEntityId = -1;
        accumulatedLockTicks = 0;
        lockProgressAccumulator = 0.0F;
        graceTicksRemaining = 0;
        status = LockStatus.TRACKING;
        observationSource = ObservationSource.SELF;
        lastDimension = null;
        lastSamplePos = null;
        smoothedVelocity = Vec3.ZERO;
    }

    // 锁定目标：同目标宽限期重捕保留全额进度，切换新目标折半继承累积进度。
    public void lockTarget(Entity target) {
        lockTarget(target, ObservationSource.SELF);
    }

    public void lockTarget(Entity target, ObservationSource source) {
        if (target == null || !target.isAlive()) {
            clear();
            return;
        }
        boolean same = targetUuid != null && targetUuid.equals(target.getUUID());
        if (!same) {
            accumulatedLockTicks = accumulatedLockTicks / 2;
            lockProgressAccumulator = 0.0F;
            lastSamplePos = target.position();
            smoothedVelocity = Vec3.ZERO;
        }
        targetUuid = target.getUUID();
        targetEntityId = target.getId();
        graceTicksRemaining = GRACE_TICKS;
        status = LockStatus.TRACKING;
        observationSource = source == null ? ObservationSource.SELF : source;
        lastDimension = target.level().dimension();
    }

    @Nullable Entity currentTarget(ServerPlayer shooter) {
        if (!hasLock()) return null;
        Entity target = shooter.serverLevel().getEntity(targetUuid);
        if (!NavalFactionPolicy.isMainGunTargetType(target) || NavalCombatDamage.isFriendlyOrImmune(target, shooter)
                || target.level().dimension() != shooter.level().dimension()) return null;
        if (!(target instanceof LivingEntity)) {
            PlayerRiggingData data = shooter.getData(ModAttachments.PLAYER_RIGGING);
            if (!PlayerRiggingCombatController.isMainGunSelected(data)
                    || !NavalFactionPolicy.canManualLock(target, shooter, data.isWeaponsFreeMode())) return null;
        }
        return target;
    }

    // 每 tick 由服务端推进：按位置差分采样目标速度，区分方块/生物遮挡（OCCLUDED）与视角偏离（OFF_ANGLE）。
    public boolean tickServer(ServerPlayer shooter, LockSensorProfile sensor) {
        if (!hasLock()) return false;
        Entity target = currentTarget(shooter);
        if (target == null) {
            clear();
            return true;
        }

        boolean underwater = target.isUnderWater();
        boolean subRevealed = target instanceof AbyssalSubmarineEntity sub && !sub.isSubmergedStealthed();
        if (underwater && !subRevealed && !sensor.canDetectSubmergedStealth()) {
            return applySuspendedTick(LockStatus.OCCLUDED);
        }
        Vec3 shooterEye = shooter.getEyePosition();
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double distSqr = shooterEye.distanceToSqr(targetCenter);
        boolean selfVisible = false;
        boolean relayVisible = false;
        if (underwater) {
            if (!isTargetWithinSelfSensorRange(target, true, sensor, distSqr, false, 0, 0)) {
                clear();
                return true;
            }
            selfVisible = hasClearLineOfSight(shooter, shooterEye, targetCenter, target);
        } else {
            boolean withinSelfRange = isTargetWithinSelfSensorRange(target, false, sensor, distSqr, false, 0, 0);
            if (withinSelfRange && hasClearLineOfSight(shooter, shooterEye, targetCenter, target)) {
                selfVisible = true;
            } else if (target instanceof LivingEntity living
                    && distSqr <= AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE) {
                relayVisible = SensorContactTracker.isReconRelayTargetVisible(shooter, living);
            }
            if (!selfVisible && !relayVisible) {
                if (observationSource == ObservationSource.RECON_RELAY) {
                    // 彩云中继断链同 tick 零宽限：不继承 3 秒重捕坐标，立即清锁。
                    clear();
                    return true;
                }
                if (!withinSelfRange) {
                    clear();
                    return true;
                }
                updateTargetVelocity(target);
                return applySuspendedTick(LockStatus.OCCLUDED);
            }
        }

        // 用服务端真实位置差分平滑目标速度，规避 ServerPlayer.getDeltaMovement() 服务端恒为 0 的问题。
        updateTargetVelocity(target);

        if (underwater && !selfVisible) {
            return applySuspendedTick(LockStatus.OCCLUDED);
        }

        ObservationSource nextSource = selfVisible ? ObservationSource.SELF : ObservationSource.RECON_RELAY;
        boolean sourceChanged = observationSource != nextSource;
        observationSource = nextSource;

        Vec3 look = shooter.getLookAngle();
        Vec3 toTarget = targetCenter.subtract(shooterEye);
        boolean withinCone = nextSource == ObservationSource.RECON_RELAY
                || BallisticFcsSolver.angularDistanceDeg(look, toTarget) <= MAINTAIN_CONE_DEG;
        if (!withinCone) {
            return applySuspendedTick(LockStatus.OFF_ANGLE);
        }

        boolean changed = status != LockStatus.TRACKING || sourceChanged;
        status = LockStatus.TRACKING;
        graceTicksRemaining = GRACE_TICKS;
        if (accumulatedLockTicks < MAX_ACCUMULATED_TICKS) {
            float rate = (target instanceof AbstractAbyssalShipEntity ship
                    && ship.isNightTorpedoConcealedFrom(shooterEye, shooter.level().getGameTime()))
                    ? 0.85F : 1.0F;
            lockProgressAccumulator += rate;
            if (lockProgressAccumulator >= 1.0F) {
                int gain = (int) lockProgressAccumulator;
                lockProgressAccumulator -= gain;
                accumulatedLockTicks = Math.min(MAX_ACCUMULATED_TICKS, accumulatedLockTicks + gain);
                changed = true;
            }
        }
        targetEntityId = target.getId();
        return changed;
    }

    // 变身态临时退出射控时保留 3s（60t）锁定宽限冻结：不涨锁定、不耗传感器，超时或目标失效/切维立即清锁。
    public boolean tickFireControlGrace(ServerPlayer shooter) {
        if (!hasLock()) return false;
        if (currentTarget(shooter) == null) {
            clear();
            return true;
        }
        return applySuspendedTick(LockStatus.OFF_ANGLE);
    }

    private boolean applySuspendedTick(LockStatus reason) {
        boolean changed = status != reason;
        status = reason;
        graceTicksRemaining--;
        if (graceTicksRemaining <= 0) {
            clear();
            return true;
        }
        return changed;
    }

    private void updateTargetVelocity(Entity target) {
        Vec3 currentPos = target.position();
        ResourceKey<Level> dim = target.level().dimension();
        if (lastSamplePos == null || lastDimension != dim) {
            lastSamplePos = currentPos;
            lastDimension = dim;
            smoothedVelocity = Vec3.ZERO;
            return;
        }
        Vec3 delta = currentPos.subtract(lastSamplePos);
        lastSamplePos = currentPos;
        if (delta.lengthSqr() > TELEPORT_THRESHOLD_SQR) {
            smoothedVelocity = Vec3.ZERO;
            return;
        }
        smoothedVelocity = smoothedVelocity.scale(1.0 - VELOCITY_EMA_ALPHA).add(delta.scale(VELOCITY_EMA_ALPHA));
    }

    // 同时检查实心方块与途中其他存活生物碰撞箱，排除射手、目标本人及与目标同乘骑的实体；途经未加载区块直接判不可见且不触发补加载。
    public static boolean hasClearLineOfSight(ServerPlayer shooter, Vec3 start, Vec3 end, @Nullable Entity target) {
        if (!SensorContactTracker.isSegmentChunksLoaded(shooter.serverLevel(), start, end)) {
            return false;
        }
        HitResult clip = shooter.level().clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
        if (clip.getType() != HitResult.Type.MISS) {
            return false;
        }
        Entity targetRoot = target != null ? target.getRootVehicle() : null;
        AABB sweep = new AABB(start, end).inflate(0.25);
        // 保留单 tick 精确遮挡语义（满足即刻 OCCLUDED 契约），同时改用 maxResults=1 命中即停并避免分配全表。
        List<LivingEntity> firstBlocker = new java.util.ArrayList<>(1);
        shooter.level().getEntities(
                net.minecraft.world.level.entity.EntityTypeTest.forClass(LivingEntity.class),
                sweep,
                e -> e.isAlive()
                        && !e.isSpectator()
                        && e != shooter
                        && e != target
                        && (targetRoot == null || e.getRootVehicle() != targetRoot)
                        && e.getBoundingBox().clip(start, end).isPresent(),
                firstBlocker,
                1);
        return firstBlocker.isEmpty();
    }

    // 统一敌方潜艇水下隐匿/发雷破隐（80t）与普通水下目标的自身传感器量程判定。
    public static boolean isTargetWithinSelfSensorRange(Entity target, boolean treatAsUnderwater,
                                                        LockSensorProfile sensor, double distSqr,
                                                        boolean requirePassiveCounts, int radars, int sonars) {
        boolean hasSonar = sensor.canDetectSubmergedStealth() && (!requirePassiveCounts || sonars > 0);
        boolean hasSurface = !requirePassiveCounts || radars > 0;
        double surfaceRange = requirePassiveCounts ? sensor.maxLockRange() : sensor.effectiveRange(false);
        if (target instanceof AbyssalSubmarineEntity sub) {
            if (sub.isSubmergedStealthed()) {
                if (hasSonar) {
                    return UnderwaterStealthPolicy.canDetectUnderwaterTarget(sensor, distSqr, sensor.maxUnderwaterLockRange());
                }
                if (sub.isUnderWater() || !hasSurface || surfaceRange <= 0.0) {
                    return false;
                }
                double stealthRange = UnderwaterStealthPolicy.effectiveDetectionRange(surfaceRange, true, false);
                return distSqr <= stealthRange * stealthRange;
            }
            double revealedRange = hasSurface ? surfaceRange : 0.0;
            if (hasSonar) {
                revealedRange = Math.max(revealedRange, sensor.maxUnderwaterLockRange());
            }
            return revealedRange > 0.0 && distSqr <= revealedRange * revealedRange;
        }
        if (treatAsUnderwater) {
            return hasSonar && UnderwaterStealthPolicy.canDetectUnderwaterTarget(sensor, distSqr, sensor.maxUnderwaterLockRange());
        }
        return hasSurface && surfaceRange > 0.0 && distSqr <= surfaceRange * surfaceRange;
    }
}
