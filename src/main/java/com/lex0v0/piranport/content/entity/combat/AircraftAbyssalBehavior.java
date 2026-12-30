package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalFireControl;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFireControl.Slot;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalDecisiveBossEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalMountPoints;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.combat.DeckLandingPose;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.rigging.PlayerRiggingAircraftController;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftControlMode;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftSortieStateMath;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalLightCarrierEntity;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 统一舰载机逻辑实体（覆盖玩家四型舰载机与原型深海轻母任务机）：不落盘、原子终局、半翼展区块防护、高速母舰前馈与视角/操控接口预留。

// 深海母舰任务机 AI 模块：敌方战斗机护航截击与攻击机俯冲投弹。
final class AircraftAbyssalBehavior {
    private AircraftAbyssalBehavior() {}

    static void tickAbyssalAircraft(NavalAircraftEntity plane, ServerLevel sl) {
        if (sl.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL || plane.ownerUuid == null) {
            plane.terminateOnce(NavalAircraftEntity.TerminationCause.OWNER_INVALID);
            return;
        }
        Entity carrierEnt = sl.getEntity(plane.ownerUuid);
        if (!(carrierEnt instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier)
                || !(carrier instanceof com.lex0v0.piranport.content.entity.abyssal.AbyssalCarrierHost)
                || !carrier.isAlive() || carrier.isNoAi()) {
            plane.terminateOnce(NavalAircraftEntity.TerminationCause.OWNER_INVALID);
            return;
        }
        plane.updateOwnerVelocity(carrier.position());
        plane.abyssalPatrolRemainingTicks--;
        if (plane.abyssalPatrolRemainingTicks <= 0) {
            plane.commandRtb();
        }
        if (plane.isReturningToBase()) {
            DeckLandingPose landing;
            if (carrier instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity carrierShip) {
                AbyssalShipSpec spec = carrierShip.activeSpec();
                int deckSlot = plane.sourceSlot >= 0 ? plane.sourceSlot : 0;
                landing = AbyssalMountPoints.resolveAircraftLanding(
                        carrier.position(), carrier.yBodyRot,
                        spec.visual().renderScale(), spec.hullClass(), spec.id(), deckSlot);
            } else {
                landing = DeckLandingPose.fromDeckPoint(
                        carrier.position().add(0.0, 2.2, 0.0), carrier.yBodyRot,
                        DeckLandingPose.DEFAULT_TOUCHDOWN_BACK_OFFSET,
                        DeckLandingPose.DEFAULT_APPROACH_DISTANCE,
                        DeckLandingPose.DEFAULT_ABYSSAL_GLIDE_PITCH_DEG);
            }
            Vec3 prevPos = plane.position();
            double carrierSpeed = plane.smoothedOwnerVel.length();
            if (landing.hasReachedTouchdown(prevPos, prevPos, carrierSpeed)) {
                plane.terminateOnce(NavalAircraftEntity.TerminationCause.RTB_LANDED);
                return;
            }
            boolean onFinal = landing.isOnFinalApproach(prevPos);
            float rtbSpeed = (onFinal && carrierSpeed <= DeckLandingPose.HIGH_SPEED_CARRIER_THRESHOLD)
                    ? Math.max(1.15F, plane.abyssalSpeed)
                    : 1.45F;
            Vec3 dest = landing.resolveSteerTarget(prevPos, plane.smoothedOwnerVel, rtbSpeed, 24.0);
            plane.steerAndMove(sl, carrier.position(), dest, rtbSpeed, 128.0, true);
            if (landing.hasReachedTouchdown(prevPos, plane.position(), carrierSpeed)) {
                plane.terminateOnce(NavalAircraftEntity.TerminationCause.RTB_LANDED);
            }
            return;
        }

        AircraftRole currentRole = plane.role();
        if (currentRole == AircraftRole.FIGHTER) {
            // 深海护航机：优先拦截附近玩家飞机，否则在母舰上方警戒盘旋。
            Entity enemyPlane = findAbyssalEscortTarget(plane, sl, carrier, 44.0);
            if (enemyPlane != null) {
                plane.setFlightState(AircraftFlightState.ATTACK);
                plane.steerAndMove(sl, carrier.position(), enemyPlane.getBoundingBox().getCenter(),
                        plane.abyssalSpeed, 96.0, false);
                var fire = plane.fighterFire(carrier instanceof AbyssalDecisiveBossEntity);
                fire.contact(sl, Slot.FIGHTER);
                if (plane.position().distanceTo(enemyPlane.getBoundingBox().getCenter()) <= 9.0 && plane.airCombatCooldownTicks <= 0
                        && fire.ready(sl, Slot.FIGHTER, enemyPlane, 0, 1, 0, Math.max(1.0F, plane.abyssalDamage),
                                Math.min(plane.abyssalPatrolRemainingTicks - 1,
                                        AbyssalFireControl.interceptDeadline(plane, enemyPlane, 9.0, 0)))) {
                    fire.resolve(Slot.FIGHTER, true);
                    plane.airCombatCooldownTicks = 30;
                    if (enemyPlane instanceof NavalAircraftEntity p) {
                        p.hurtAircraft(plane, carrier, Math.max(1.0F, plane.abyssalDamage), true);
                    }
                    sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(), com.lex0v0.piranport.registry.ModSounds.AA_FIRE.get(), SoundSource.HOSTILE, 0.65F, 1.28F);
                }
                return;
            }
            plane.setFlightState(AircraftFlightState.PATROL);
            plane.orbitAngleRad = (plane.orbitAngleRad + 0.075F) % Mth.TWO_PI;
            double gx = carrier.getX() + Math.cos(plane.orbitAngleRad) * 14.0;
            double gz = carrier.getZ() + Math.sin(plane.orbitAngleRad) * 14.0;
            double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, gx, gz, carrier.getY(), 12.0);
            plane.steerAndMove(sl, carrier.position(), new Vec3(gx, gy, gz), plane.abyssalSpeed, 96.0, false);
            return;
        }

        if (currentRole == AircraftRole.RECONNAISSANCE) {
            // 深海前出侦察机：高空 16 格巡弋目标/前出海域，仅对具真实空对地无遮挡视线且未隐匿脱距的目标上报至所属编队态势板。
            plane.setFlightState(AircraftFlightState.PATROL);
            Entity target = plane.targetUuid != null ? sl.getEntity(plane.targetUuid) : null;
            if (plane.tickCount % 10 == 0 && carrier instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity carrierShip) {
                var squad = carrierShip.activeSquad(sl);
                if (squad != null && squad.state() == com.lex0v0.piranport.domain.abyssal.AbyssalSquadState.ACTIVE) {
                    boolean reportedTracked = false;
                    if (target instanceof LivingEntity livingTarget && livingTarget.isAlive()
                            && !livingTarget.isSpectator()
                            && !(livingTarget instanceof ServerPlayer spCheck && spCheck.isCreative())) {
                        boolean stealthed = livingTarget instanceof ServerPlayer sp
                                && com.lex0v0.piranport.rigging.RiggingTransformRules.isSubmarineStealthed(sp);
                        double maxDetect = stealthed ? 18.0 : 64.0;
                        if (plane.distanceToSqr(livingTarget) <= maxDetect * maxDetect
                                && NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), livingTarget.getEyePosition())) {
                            boolean sub = livingTarget.isUnderWater() || stealthed;
                            squad.reportContact(plane.getUUID(), livingTarget, sub, sl.getGameTime());
                            plane.lastKnownTargetPos = livingTarget.position();
                            reportedTracked = true;
                        } else {
                            plane.targetUuid = null;
                            target = null;
                        }
                    }
                    if (!reportedTracked) {
                        for (ServerPlayer sp : sl.players()) {
                            if (!sp.isAlive() || sp.isCreative() || sp.isSpectator()) continue;
                            boolean stealthed = com.lex0v0.piranport.rigging.RiggingTransformRules.isSubmarineStealthed(sp);
                            double maxRange = stealthed ? 18.0 : 48.0;
                            if (plane.distanceToSqr(sp) <= maxRange * maxRange
                                    && NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), sp.getEyePosition())) {
                                squad.reportContact(plane.getUUID(), sp, sp.isUnderWater() || stealthed, sl.getGameTime());
                                plane.targetUuid = sp.getUUID();
                                plane.lastKnownTargetPos = sp.position();
                                target = sp;
                                break;
                            }
                        }
                    }
                }
            }
            Vec3 anchor = target != null && target.isAlive()
                    ? carrier.position().lerp(target.position(), 0.65)
                    : (plane.lastKnownTargetPos != null ? plane.lastKnownTargetPos : carrier.position());
            plane.orbitAngleRad = (plane.orbitAngleRad + 0.055F) % Mth.TWO_PI;
            double gx = anchor.x + Math.cos(plane.orbitAngleRad) * 16.0;
            double gz = anchor.z + Math.sin(plane.orbitAngleRad) * 16.0;
            double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, gx, gz, carrier.getY(), 16.0);
            plane.steerAndMove(sl, carrier.position(), new Vec3(gx, gy, gz), plane.abyssalSpeed, 112.0, false);
            return;
        }

        // 深海攻击机/鱼雷机：越顶脱离段完毕后平滑掉头返航。
        if (plane.breakawayTicks > 0) {
            plane.tickBreakawaySegment(sl, carrier.position(), Math.max(1.25F, plane.abyssalSpeed * 1.15F), 112.0);
            return;
        }

        Entity target = plane.targetUuid != null ? sl.getEntity(plane.targetUuid) : null;
        if (target == null || !target.isAlive() || target.isSpectator()
                || (target instanceof ServerPlayer sp && sp.isCreative())) {
            plane.commandRtb();
            return;
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        plane.updateAbyssalMission(sl, target);

        if (currentRole == AircraftRole.TORPEDO_BOMBER) {
            if (plane.pendingRippleDrops > 0) {
                plane.setFlightState(AircraftFlightState.ATTACK);
                Vec3 fwd = NavalAircraftEntity.directionFromAngles(plane.headingYawDeg, 0.0F);
                plane.steerAndMove(sl, carrier.position(), plane.position().add(fwd.scale(14.0)), plane.abyssalSpeed, 112.0, false);
                if (plane.rippleCooldownTicks > 0) { plane.rippleCooldownTicks--; return; }
                Vec3 aimHoriz = new Vec3(targetCenter.x - plane.getX(), 0.0, targetCenter.z - plane.getZ());
                Vec3 baseDir = aimHoriz.lengthSqr() > 1.0E-4
                        ? new Vec3(aimHoriz.normalize().x, -0.35, aimHoriz.normalize().z).normalize()
                        : new Vec3(0.0, -0.35, 1.0).normalize();
                double spreadDeg = plane.currentPassTotalDrops <= 1 ? 0.0
                        : ((plane.rippleDroppedSoFar - (plane.currentPassTotalDrops - 1) * 0.5) * 6.0);
                AbyssalFriendlyFireSpec ffSpec = new AbyssalFriendlyFireSpec(plane.friendlyFireMode, plane.friendlyFireDamageMultiplier);
                Vec3 dropPos = plane.position().add(plane.wingLateralRightVec().scale(
                        AircraftSortieStateMath.wingmanLateralOffset(plane.rippleDroppedSoFar))).add(0.0, -0.6, 0.0);
                NavalTorpedoEntity torp = NavalTorpedoEntity.createHostile(
                        sl, carrier, dropPos, baseDir.yRot((float) Math.toRadians(spreadDeg)),
                        Math.max(4.0F, plane.abyssalDamage), 0.78F, false, false, null,
                        95, 1.0, ffSpec, plane.allowTerrainDestruction && AircraftSortieStateMath.isPrimaryTerrainBomb(plane.rippleDroppedSoFar));
                torp.markAirDrop(plane.currentPassTotalDrops);
                plane.resolveDrop(sl.addFreshEntity(torp));
                if (plane.rippleDroppedSoFar == 0) {
                    sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(),
                            com.lex0v0.piranport.registry.ModSounds.TORPEDO_LAUNCH.get(), SoundSource.HOSTILE, 0.9F, 0.95F);
                }
                plane.rippleDroppedSoFar++;
                plane.pendingRippleDrops--;
                plane.rippleCooldownTicks = 3;
                if (plane.pendingRippleDrops <= 0) {
                    plane.completedPasses = 1;
                    plane.attackDropExecuted = true;
                    plane.startBreakaway(10, 22.0F, plane.getY() + 4.5);
                }
                return;
            }
            // 深海鱼雷机（强制 maxPasses=1）：低空 4.5 格抵近目标 4t 错峰空投敌方直航雷后拉起返航。
            double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, targetCenter.x, targetCenter.z, targetCenter.y, 4.5);
            plane.setFlightState(AircraftFlightState.APPROACH);
            plane.steerAndMove(sl, carrier.position(), new Vec3(targetCenter.x, gy, targetCenter.z),
                    plane.abyssalSpeed, 112.0, false);
            double horizDist = Math.hypot(plane.getX() - targetCenter.x, plane.getZ() - targetCenter.z);
            if (plane.tickCount >= 8 && horizDist <= 16.0 && !plane.attackDropExecuted) {
                plane.currentPassTotalDrops = Math.max(1, plane.abyssalPayloadCount);
                plane.pendingRippleDrops = plane.currentPassTotalDrops;
                plane.rippleDroppedSoFar = 0;
                plane.rippleCooldownTicks = 0;
                plane.setFlightState(AircraftFlightState.ATTACK);
            }
            return;
        }

        if (plane.pendingRippleDrops > 0) {
            plane.setFlightState(AircraftFlightState.ATTACK);
            Vec3 fwd = NavalAircraftEntity.directionFromAngles(plane.headingYawDeg, 0.0F);
            plane.steerAndMove(sl, carrier.position(), plane.position().add(fwd.scale(14.0)), plane.abyssalSpeed, 112.0, false);
            if (plane.rippleCooldownTicks > 0) { plane.rippleCooldownTicks--; return; }
            AbyssalFriendlyFireSpec ffSpec = new AbyssalFriendlyFireSpec(plane.friendlyFireMode, plane.friendlyFireDamageMultiplier);
            double ox = (plane.randomSource().nextDouble() * 2.0 - 1.0) * 1.1;
            double oz = (plane.randomSource().nextDouble() * 2.0 - 1.0) * 1.1;
            Vec3 predicted = plane.resolveBombGroundImpact(sl, targetCenter.add(ox, 0.0, oz), plane.getY());
            boolean overWater = NavalCombatDamage.isWaterAt(sl, predicted);
            Vec3 releasePos = plane.position().add(plane.wingLateralRightVec().scale(
                    AircraftSortieStateMath.wingmanLateralOffset(plane.rippleDroppedSoFar))).add(0.0, -0.45, 0.0);
            Vec3 bombVel = NavalAircraftEntity.computeBombReleaseVelocity(releasePos, predicted, Math.max(0.85, plane.abyssalSpeed));
            AerialBombEntity bomb = AerialBombEntity.createHostile(
                    sl, carrier, releasePos, bombVel,
                    Math.max(1.0F, plane.abyssalDamage), Math.max(1.0F, plane.abyssalSplashRadius),
                    AircraftSortieStateMath.salvoArmorReferenceScale(plane.currentPassTotalDrops),
                    ffSpec, plane.allowTerrainDestruction && AircraftSortieStateMath.isPrimaryTerrainBomb(plane.rippleDroppedSoFar),
                    predicted, overWater);
            plane.resolveDrop(sl.addFreshEntity(bomb));
            if (plane.rippleDroppedSoFar == 0) {
                sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(),
                        com.lex0v0.piranport.registry.ModSounds.BOMB_DIVE.get(), SoundSource.HOSTILE, 0.90F, 0.95F);
            }
            plane.rippleDroppedSoFar++;
            plane.pendingRippleDrops--;
            plane.rippleCooldownTicks = 2;
            if (plane.pendingRippleDrops <= 0) {
                plane.completedPasses = 1;
                plane.attackDropExecuted = true;
                plane.startBreakaway(10, 20.0F, plane.getY() + 2.5);
            }
            return;
        }
        // 深海轰炸机（强制 maxPasses=1）：3t 错峰抛投物理航空炸弹，随后越顶脱离返航。
        double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, targetCenter.x, targetCenter.z, targetCenter.y, 10.0);
        plane.setFlightState(AircraftFlightState.APPROACH);
        plane.steerAndMove(sl, carrier.position(), new Vec3(targetCenter.x, gy, targetCenter.z),
                plane.abyssalSpeed, 112.0, false);
        double abHorizDist = Math.hypot(plane.getX() - targetCenter.x, plane.getZ() - targetCenter.z);
        int abFallTicks = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.estimateBombFallTicks(
                plane.getY() - 0.45, targetCenter.y, AerialBombEntity.INITIAL_DROP_VY, AerialBombEntity.DEFAULT_GRAVITY);
        double abLead = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.bombReleaseLeadDistance(
                plane.abyssalSpeed * 0.48, abFallTicks);
        double abReleaseRadius = Math.max(5.5, Math.min(14.0, abLead + 1.5));
        Vec3 abVel = plane.getDeltaMovement();
        double abVelH = Math.hypot(abVel.x, abVel.z);
        boolean abInbound = abHorizDist <= 5.5 || (abVelH > 1.0E-4
                && ((targetCenter.x - plane.getX()) * abVel.x + (targetCenter.z - plane.getZ()) * abVel.z) / (abHorizDist * abVelH) > 0.35);
        if (plane.tickCount >= 8 && abHorizDist <= abReleaseRadius && abInbound && !plane.attackDropExecuted) {
            plane.currentPassTotalDrops = Math.max(1, plane.abyssalPayloadCount);
            plane.pendingRippleDrops = plane.currentPassTotalDrops;
            plane.rippleDroppedSoFar = 0;
            plane.rippleCooldownTicks = 0;
            plane.setFlightState(AircraftFlightState.ATTACK);
        }
    }


    static @Nullable Entity findAbyssalEscortTarget(NavalAircraftEntity plane, ServerLevel sl, com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier, double radius) {
        if (plane.cachedAirTargetUuid != null) {
            Entity cached = sl.getEntity(plane.cachedAirTargetUuid);
            if (cached instanceof NavalAircraftEntity candidate && !candidate.isTerminated() && !candidate.isHostile()
                    && plane.distanceToSqr(plane) <= radius * radius) {
                if (plane.airScanCooldown > 0) {
                    plane.airScanCooldown--;
                    return plane;
                }
            } else {
                plane.cachedAirTargetUuid = null;
            }
        }
        if (plane.airScanCooldown > 0) {
            plane.airScanCooldown--;
            return null;
        }
        NavalAircraftEntity best = null;
        if (ActiveAirspaceIndex.hasAircraft(sl)) {
            AABB box = plane.getBoundingBox().inflate(radius);
            List<NavalAircraftEntity> candidates = ActiveAirspaceIndex.collectAircraft(sl, box,
                    candidate -> !candidate.isTerminated() && !candidate.isHostile());
            double bestD2 = Double.MAX_VALUE;
            for (NavalAircraftEntity cand : candidates) {
                double d2 = plane.distanceToSqr(cand);
                if (d2 < bestD2 && NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), cand.position())) {
                    bestD2 = d2;
                    best = cand;
                }
            }
        }
        plane.cachedAirTargetUuid = best != null ? best.getUUID() : null;
        plane.airScanCooldown = 3;
        return best;
    }

}
