package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalSubmarineEntity;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy;
import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.ObservationSource;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 火控锁定、空域/副炮选敌、机械限位与视线/净空校验辅助：从 PlayerRiggingCombatController 拆出，严守零区块强载与 R9 阵营策略。
final class FcsLockResolver {
    private static final double SECONDARY_MAX_UNDERWATER_DEPTH = 4.0;

    record LockCandidate(Entity entity, ObservationSource source) {}
    record SecondaryTargetHit(Entity target, Vec3 aimPoint) {}
    record LockedTarget(Entity target, Vec3 center, LockSensorProfile sensor) {}

    private FcsLockResolver() {}

    // 发射时按实际武器通道复核。切槽或错峰齐射时，深弹与鱼雷不能沿用主炮的水晶锁。
    static @Nullable LockedTarget resolveLockedTarget(ServerPlayer player, PlayerRiggingData data,
                                                      boolean allowFcsLock, CombatWeaponChannel channel) {
        if (!allowFcsLock || !data.lockState().lineOfSightValid()) return null;
        Entity locked = data.lockState().currentTarget(player);
        if (locked == null || (channel != CombatWeaponChannel.MAIN_GUN && !(locked instanceof LivingEntity))) return null;
        LockSensorProfile sensor = PlayerRiggingCombatController.sensorProfile(player);
        boolean underwater = locked.isUnderWater();
        boolean sonarOk = channel == CombatWeaponChannel.TORPEDO ? sensor.canDetectSubmergedStealth() : sensor.canTrackUnderwater();
        if (underwater && !sonarOk) return null;
        Vec3 center = locked.getBoundingBox().getCenter();
        double maxRange = sensor.effectiveRange(underwater);
        if (maxRange <= 0.0 || player.getEyePosition().distanceToSqr(center) > maxRange * maxRange
                || !FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), center, locked)) {
            return null;
        }
        return new LockedTarget(locked, center, sensor);
    }

    // 返回指定槽位在目标方向上的炮座解算姿态；若舰装未配置该槽位机械限位则返回 null。
    static @Nullable MuzzleResolver.MuzzlePose resolveTraversePose(ServerPlayer player, ShipDefinition ship, int slot, Vec3 dir) {
        var slotOpt = RiggingMountLayout.slotFor(ship, slot);
        if (slotOpt.isEmpty()) return null;
        return MuzzleResolver.resolveFromValues(player.position(), player.yBodyRot, player.isCrouching(), dir, slotOpt.get());
    }

    static @Nullable Entity resolveMk10Target(ServerPlayer player, PlayerRiggingData data,
                                              double maxRange, boolean allowFcsLock) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        if (allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
            Entity locked = level.getEntity(data.lockState().targetUuid());
            if (locked != null && locked.level().dimension() == level.dimension()
                    && eye.distanceToSqr(locked.getBoundingBox().getCenter()) <= maxRange * maxRange
                    && NavalCombatDamage.isValidCombatAirTarget(locked, player, locked.getUUID(),
                            NavalCombatDamage.AirTargetContext.MK10_MANUAL, data.isWeaponsFreeMode())
                    && hasAirTargetLineOfSight(player, locked)) {
                return locked;
            }
        }
        List<Entity> candidates = level.getEntities(player, player.getBoundingBox().inflate(maxRange), e ->
                NavalCombatDamage.isValidCombatAirTarget(e, player, null, NavalCombatDamage.AirTargetContext.MK10_MANUAL));
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        Vec3 look = player.getLookAngle();
        for (Entity cand : candidates) {
            Vec3 center = cand.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (distSqr > maxRange * maxRange || !hasAirTargetLineOfSight(player, cand)) continue;
            double score;
            if (cand instanceof NavalMissileEntity missile) {
                var assessment = MissileBallisticsMath.assessThreat(
                        missile.position(), missile.getDeltaMovement(), missile.remainingTicks(),
                        player.getUUID().equals(missile.targetUuid()),
                        player.getBoundingBox(), player.getDeltaMovement(), maxRange);
                score = assessment.autoInterceptQualified()
                        ? -1_000_000.0 + assessment.predictedImpactTicks()
                        : -100_000.0 + distSqr;
            } else {
                double angleDeg = BallisticFcsSolver.angularDistanceDeg(look, center.subtract(eye));
                score = distSqr * (1.0 + angleDeg / 180.0);
            }
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        return best;
    }

    static boolean hasAirTargetLineOfSight(ServerPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 center = target.getBoundingBox().getCenter();
        if (target instanceof LivingEntity living) {
            return FireControlLockState.hasClearLineOfSight(player, eye, center, living);
        }
        return NavalCombatDamage.hasClearBlockLine(player.serverLevel(), player, eye, center);
    }

    static boolean isMissileMuzzleWet(ServerLevel level, MuzzleResolver.MissileLaunchPose pose) {
        Vec3 origin = pose.launchOrigin();
        Vec3 step = origin.add(pose.launchDirection().scale(MissileBallisticsMath.MUZZLE_WET_CHECK_STEP));
        return NavalCombatDamage.isWaterAt(level, origin) || NavalCombatDamage.isWaterAt(level, step);
    }

    static boolean isMissileClearanceBlocked(ServerPlayer player, Vec3 origin, Vec3 dir) {
        ServerLevel level = player.serverLevel();
        Vec3 end = origin.add(dir.scale(MissileBallisticsMath.LAUNCH_CLEARANCE_LENGTH));
        if (!NavalCombatDamage.isSegmentLoaded(level, origin, end)) return true;
        double radius = MissileBallisticsMath.LAUNCH_CLEARANCE_RADIUS;
        for (var shape : level.getBlockCollisions(player, new AABB(origin, end).inflate(radius))) {
            for (AABB box : shape.toAabbs()) {
                if (MissileBallisticsMath.segmentToAabbDistance(origin, end, box) <= radius) return true;
            }
        }
        return false;
    }

    static @Nullable SecondaryTargetHit findSecondaryTarget(ServerPlayer player, double secondaryRange) {
        return findSecondaryTarget(player, secondaryRange, true);
    }

    static @Nullable SecondaryTargetHit findSecondaryTarget(ServerPlayer player, double secondaryRange,
                                                            boolean allowMissiles) {
        double range = Math.max(PlayerRiggingCombatController.SECONDARY_RANGE, secondaryRange);
        Vec3 eye = player.getEyePosition();
        List<Entity> candidates = player.level().getEntities(player, player.getBoundingBox().inflate(range), entity -> {
            if (entity instanceof NavalMissileEntity missile) {
                return allowMissiles && !missile.isTerminated() && missile.isAntiShip()
                        && NavalCombatDamage.isMissileHostileTo(missile, player);
            }
            if (entity instanceof NavalAircraftEntity plane) return !plane.isTerminated() && plane.isHostileTo(player);
            return entity instanceof LivingEntity living && isValidSecondaryHostile(player, living);
        });
        Entity best = null;
        Vec3 bestAim = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity cand : candidates) {
            double distSqr = eye.distanceToSqr(cand.getBoundingBox().getCenter());
            if (distSqr > range * range) continue;
            double score;
            if (cand instanceof NavalMissileEntity) {
                score = distSqr * 0.125;
            } else {
                boolean aerial = cand instanceof NavalAircraftEntity || cand.getType().is(ModDamageTypes.AERIAL_TARGETS);
                score = aerial ? distSqr * 0.25 : distSqr;
            }
            if (score >= bestScore) continue;
            Vec3 aimPoint = findSecondaryAimPoint(player, eye, cand);
            if (aimPoint != null) {
                bestScore = score;
                best = cand;
                bestAim = aimPoint;
            }
        }
        return best != null ? new SecondaryTargetHit(best, bestAim) : null;
    }

    // 副炮自动近防三点纯方块视线采样（质心/眼部/上身）。
    private static @Nullable Vec3 findSecondaryAimPoint(ServerPlayer player, Vec3 eye, Entity cand) {
        AABB box = cand.getBoundingBox();
        Vec3 center = box.getCenter();
        ServerLevel level = player.serverLevel();
        if (!SensorContactTracker.isSegmentChunksLoaded(level, eye, center)) return null;
        if (NavalCombatDamage.hasClearBlockLine(level, player, eye, center)) return center;
        Vec3 head = cand.getEyePosition();
        if (NavalCombatDamage.hasClearBlockLine(level, player, eye, head)) return head;
        Vec3 upper = new Vec3(center.x, box.minY + (box.maxY - box.minY) * 0.72, center.z);
        return NavalCombatDamage.hasClearBlockLine(level, player, eye, upper) ? upper : null;
    }

    private static boolean isValidSecondaryHostile(ServerPlayer player, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()) return false;
        if (entity instanceof AbyssalSubmarineEntity sub && sub.isSubmergedStealthed()) return false;
        if (entity.isEyeInFluid(FluidTags.WATER)) {
            boolean targeting = entity instanceof Mob mob && NavalCombatDamage.isMobTargeting(mob, player);
            if (!targeting && !isWithinShallowWater(entity, SECONDARY_MAX_UNDERWATER_DEPTH)) return false;
        }
        return !NavalCombatDamage.isFriendlyOrImmune(entity, player) && NavalFactionPolicy.canAutoTarget(entity, player);
    }

    private static boolean isWithinShallowWater(LivingEntity entity, double maxDepth) {
        int bx = Mth.floor(entity.getX()), bz = Mth.floor(entity.getZ()), startY = Mth.floor(entity.getEyeY());
        int maxSteps = Math.max(1, (int) Math.ceil(maxDepth));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= maxSteps; dy++) {
            cursor.set(bx, startY + dy, bz);
            if (!entity.level().getFluidState(cursor).is(FluidTags.WATER)) return true;
        }
        return false;
    }

    static @Nullable LockCandidate findLockCandidateWithSource(ServerPlayer player, LockSensorProfile sensor, boolean mainGun) {
        boolean weaponsFree = PlayerRiggingRules.isWeaponsFreeMode(player);
        boolean hasRecon = !SensorContactTracker.findActiveReconPlanes(player).isEmpty();
        double maxRange = Math.max(sensor.maxLockRange(), sensor.maxUnderwaterLockRange());
        if (hasRecon) maxRange = Math.max(maxRange, AircraftBallisticsMath.RECON_RELAY_MAX_RANGE);
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        List<Entity> entities = player.level().getEntities(player, player.getBoundingBox().inflate(maxRange),
                e -> (mainGun || e instanceof LivingEntity) && NavalFactionPolicy.canManualLock(e, player, weaponsFree));
        Entity best = null;
        ObservationSource bestSource = ObservationSource.SELF;
        double bestAngle = PlayerRiggingCombatController.LOCK_ACQUIRE_CONE_DEG;
        double bestDistSqr = Double.MAX_VALUE;
        for (Entity entity : entities) {
            boolean underwater = entity.isUnderWater();
            Vec3 center = entity.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (distSqr < 0.25) continue;
            double angle = BallisticFcsSolver.angularDistanceDeg(look, center.subtract(eye));
            if (angle > PlayerRiggingCombatController.LOCK_ACQUIRE_CONE_DEG) continue;

            ObservationSource candidateSource = null;
            if (FireControlLockState.isTargetWithinSelfSensorRange(entity, underwater, sensor, distSqr, false, 0, 0)
                    && FireControlLockState.hasClearLineOfSight(player, eye, center, entity)) {
                candidateSource = ObservationSource.SELF;
            } else if (entity instanceof LivingEntity living && !underwater && hasRecon
                    && distSqr <= AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE
                    && SensorContactTracker.isReconRelayTargetVisible(player, living)) {
                candidateSource = ObservationSource.RECON_RELAY;
            }
            if (candidateSource != null
                    && (angle < bestAngle - 0.15 || (Math.abs(angle - bestAngle) <= 0.15 && distSqr < bestDistSqr))) {
                bestAngle = angle;
                bestDistSqr = distSqr;
                best = entity;
                bestSource = candidateSource;
            }
        }
        return best == null ? null : new LockCandidate(best, bestSource);
    }

    static Vec3 resolveFreeAimPoint(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 rawEnd = eye.add(player.getLookAngle().scale(PlayerRiggingCombatController.FREE_AIM_CONVERGENCE_RANGE));
        var chunkSource = player.serverLevel().getChunkSource();
        double loadedFrac = ZoomBallisticsMath.maxLoadedSegmentFraction(
                eye.x, eye.z, rawEnd.x, rawEnd.z, (cx, cz) -> chunkSource.getChunkNow(cx, cz) != null);
        double safeFrac = Math.max(0.0, loadedFrac - 0.01);
        if (loadedFrac <= 1.0E-4 || safeFrac <= 1.0E-4) return eye;
        Vec3 end = eye.lerp(rawEnd, safeFrac);
        HitResult blockHit = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 targetEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                player.level(), player, eye, targetEnd, new AABB(eye, targetEnd).inflate(1.0),
                e -> NavalFactionPolicy.isMainGunTargetType(e) && !NavalCombatDamage.isFriendlyOrImmune(e, player));
        if (entityHit != null && entityHit.getEntity() instanceof EndCrystal crystal) {
            return crystal.getBoundingBox().getCenter();
        }
        return entityHit != null ? entityHit.getLocation() : targetEnd;
    }

    // 分两段粗检低伸轨迹（炮口->中点、中点->目标质心）是否撞墙或洞穴天花板。
    static boolean isLowArcBlocked(ServerPlayer player, Vec3 muzzle, Vec3 targetCenter, Vec3 dir,
                                   double speed, double gravity, double flightTicks) {
        int midTick = Math.max(1, (int) Math.round(flightTicks * 0.5));
        Vec3 midPoint = BallisticFcsSolver.simulateDiscretePosition(muzzle, dir, speed, gravity, midTick);
        HitResult firstHalf = player.level().clip(new ClipContext(
                muzzle, midPoint, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (firstHalf.getType() == HitResult.Type.BLOCK) return true;
        return player.level().clip(new ClipContext(
                midPoint, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.BLOCK;
    }
}
