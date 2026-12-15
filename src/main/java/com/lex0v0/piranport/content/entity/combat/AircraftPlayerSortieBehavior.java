package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.DeckLandingPose;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.rigging.MuzzleResolver;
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

// 玩家舰载机出击行为状态机：护航/CAP/扫射、俯冲投弹、鱼雷机进近、盘旋复飞与侦察哨位。
final class AircraftPlayerSortieBehavior {
    private AircraftPlayerSortieBehavior() {}

    static void tickPlayerAircraft(NavalAircraftEntity plane, ServerLevel sl) {
        if (plane.ownerUuid == null) {
            plane.terminateOnce(NavalAircraftEntity.TerminationCause.OWNER_INVALID);
            return;
        }
        Entity ownerEnt = sl.getEntity(plane.ownerUuid);
        if (!(ownerEnt instanceof ServerPlayer owner) || !owner.isAlive() || owner.isSpectator()
                || !PlayerRiggingRules.isTransformed(owner)) {
            plane.terminateOnce(NavalAircraftEntity.TerminationCause.OWNER_INVALID);
            return;
        }
        PlayerRiggingData data = owner.getData(ModAttachments.PLAYER_RIGGING);
        UUID registered = data.activeSortieEntityUuid(plane.sourceSlot);
        if (registered == null || !registered.equals(plane.getUUID())) {
            plane.discard();
            return;
        }

        AircraftCombatSpec spec = AircraftCombatCatalog.find(plane.equipmentId).orElse(AircraftCombatCatalog.PHANTOM_FG1);
        plane.updateOwnerVelocity(owner.position());

        // 耗油结算：仅 ATTACK 俯冲按 6 mB/t，REGROUP/巡航/RTB 严格按 4 mB/t；低于动态返航保留油量自动 RTB。
        AircraftFlightState state = plane.flightState();
        int baseDrain = state == AircraftFlightState.ATTACK
                ? AircraftCombatSpec.COMBAT_FUEL_MB_PER_TICK : AircraftCombatSpec.CRUISE_FUEL_MB_PER_TICK;
        double engFuelBonus = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier
                .bonusesFor(owner).effectValue("aircraft_fuel");
        double drainMult = Math.max(0.25, 1.0 + engFuelBonus);
        int rtbReserveMb = AircraftSortieStateMath.dynamicRtbFuelReserveMb(
                plane.position().distanceTo(owner.position()), spec.cruiseSpeedBlocksPerTick());
        if (!owner.isCreative()) {
            if (state != AircraftFlightState.RTB) {
                plane.fuelDrainRemainder += baseDrain * drainMult;
                int drain = (int) Math.floor(plane.fuelDrainRemainder);
                plane.fuelDrainRemainder -= drain;
                if (drain > 0) {
                    plane.fuelMb = Math.max(0, plane.fuelMb - drain);
                    plane.syncedData().set(NavalAircraftEntity.DATA_FUEL_MB, plane.fuelMb);
                }
                if (plane.fuelMb <= 0) {
                    plane.terminateOnce(NavalAircraftEntity.TerminationCause.OUT_OF_FUEL);
                    return;
                }
                if (plane.fuelMb < AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB
                        || (state != AircraftFlightState.ATTACK && plane.pendingRippleDrops <= 0 && plane.fuelMb <= rtbReserveMb)) {
                    plane.commandRtb();
                    state = AircraftFlightState.RTB;
                }
            } else if (plane.fuelMb > 1) {
                plane.fuelDrainRemainder += AircraftCombatSpec.CRUISE_FUEL_MB_PER_TICK * drainMult;
                int rtbDrain = (int) Math.floor(plane.fuelDrainRemainder);
                plane.fuelDrainRemainder -= rtbDrain;
                if (rtbDrain > 0) {
                    plane.fuelMb = Math.max(1, plane.fuelMb - rtbDrain);
                    plane.syncedData().set(NavalAircraftEntity.DATA_FUEL_MB, plane.fuelMb);
                }
            }
        }

        // 预留手动操控分支（0.2.12 默认走 AUTONOMOUS）。
        if (plane.controlMode() == AircraftControlMode.MANUAL_PILOT && plane.pendingManualInput != null && state != AircraftFlightState.RTB) {
            Vec3 desired = plane.pendingManualInput.lengthSqr() > 1.0E-6
                    ? plane.pendingManualInput.normalize().scale(spec.cruiseSpeedBlocksPerTick())
                    : Vec3.ZERO;
            plane.moveWithWingSpanGuard(sl, owner.position(), desired, spec.maxOperatingRadius());
            plane.setYRot(plane.manualYawDeg);
            plane.setXRot(plane.manualPitchDeg);
            PlayerRiggingAircraftController.syncAircraftProgress(owner, plane);
            return;
        }

        if (state == AircraftFlightState.RTB) {
            tickPlayerRtb(plane, sl, owner, data, spec);
        } else {
            switch (spec.role()) {
                case FIGHTER -> tickPlayerFighter(plane, sl, owner, spec);
                case BOMBER -> tickPlayerBomber(plane, sl, owner, spec);
                case TORPEDO_BOMBER -> tickPlayerTorpedoBomber(plane, sl, owner, spec);
                case RECONNAISSANCE -> tickPlayerRecon(plane, sl, owner, spec);
            }
        }

        if (!plane.isTerminated()) {
            PlayerRiggingAircraftController.syncAircraftProgress(owner, plane);
        }
    }

    static void tickPlayerRtb(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner,
                              PlayerRiggingData data, AircraftCombatSpec spec) {
        ResourceLocation shipId = data.activeCoreShipId();
        ShipDefinition ship = shipId != null ? ShipDefinitions.byId(shipId) : null;
        DeckLandingPose landing = MuzzleResolver.resolveAircraftLanding(owner, ship, plane.sourceSlot, 1.0F);
        Vec3 prevPos = plane.position();
        double carrierSpeed = plane.smoothedOwnerVel.length();
        if (landing.hasReachedTouchdown(prevPos, prevPos, carrierSpeed)) {
            plane.terminateOnce(NavalAircraftEntity.TerminationCause.RTB_LANDED);
            return;
        }
        boolean onFinal = landing.isOnFinalApproach(prevPos);
        float rtbSpeed = (onFinal && carrierSpeed <= DeckLandingPose.HIGH_SPEED_CARRIER_THRESHOLD)
                ? spec.cruiseSpeedBlocksPerTick()
                : spec.boostSpeedBlocksPerTick();
        Vec3 dest = landing.resolveSteerTarget(prevPos, plane.smoothedOwnerVel, rtbSpeed, 30.0);
        plane.steerAndMove(sl, owner.position(), dest, rtbSpeed, spec.maxOperatingRadius() + 24.0, true);
        if (landing.hasReachedTouchdown(prevPos, plane.position(), carrierSpeed)) {
            plane.terminateOnce(NavalAircraftEntity.TerminationCause.RTB_LANDED);
        }
    }

    static void tickPlayerFighter(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (plane.remainingAmmo < spec.ammoPerEngagement()) {
            plane.commandRtb();
            return;
        }
        AircraftTacticalMode mode = plane.tacticalMode();
        if (mode == AircraftTacticalMode.STRAFE) {
            tickFighterStrafe(plane, sl, owner, spec);
            return;
        }

        // 先检测敌方在空飞行目标（绝不拦截导弹、绝不打未显式锁定的演习空靶）。
        Entity airEnemy = findCapAirTarget(plane, sl, owner, 44.0);
        if (airEnemy != null) {
            plane.setFlightState(AircraftFlightState.ATTACK);
            Vec3 goal = airEnemy.getBoundingBox().getCenter().add(0.0, 1.0, 0.0);
            plane.steerAndMove(sl, owner.position(), goal, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (plane.position().distanceTo(airEnemy.getBoundingBox().getCenter()) <= 10.5 && plane.airCombatCooldownTicks <= 0) {
                executeFighterAirBurst(plane, sl, owner, airEnemy, spec);
            }
            return;
        }

        if (mode == AircraftTacticalMode.ESCORT) {
            NavalAircraftEntity wave = resolveEscortWave(plane, sl, owner);
            if (wave != null) {
                plane.setFlightState(AircraftFlightState.ESCORT);
                plane.escortStandbyTicks = 0;
                Vec3 waveDir = wave.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4
                        ? new Vec3(wave.getDeltaMovement().x, 0.0, wave.getDeltaMovement().z).normalize()
                        : owner.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
                Vec3 escortPos = wave.position().add(waveDir.scale(AircraftBallisticsMath.ESCORT_LEAD_DISTANCE))
                        .add(0.0, 3.0, 0.0);
                plane.steerAndMove(sl, owner.position(), escortPos, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
                return;
            }
            // 无攻击波时在母舰前上方 20 格盘旋等候 240t；超时自动转 CAP。
            plane.escortStandbyTicks++;
            if (plane.escortStandbyTicks > AircraftBallisticsMath.ESCORT_STANDBY_MAX_TICKS) {
                plane.syncedData().set(NavalAircraftEntity.DATA_TACTICAL_MODE, (byte) AircraftTacticalMode.CAP.ordinal());
                plane.setFlightState(AircraftFlightState.PATROL);
            } else {
                plane.setFlightState(AircraftFlightState.ESCORT);
                Vec3 lookFlat = new Vec3(owner.getLookAngle().x, 0.0, owner.getLookAngle().z);
                if (lookFlat.lengthSqr() < 1.0E-4) lookFlat = new Vec3(0.0, 0.0, 1.0);
                else lookFlat = lookFlat.normalize();
                plane.orbitAngleRad = (plane.orbitAngleRad + 0.09F) % Mth.TWO_PI;
                Vec3 center = owner.position().add(plane.smoothedOwnerVel.scale(8.0))
                        .add(lookFlat.scale(AircraftBallisticsMath.ESCORT_STANDBY_OFFSET));
                double patrolY = NavalAircraftEntity.resolveSafeCruiseY(sl, center.x, center.z, owner.getY(), spec.cruiseAltitudeAboveWater());
                Vec3 desired = new Vec3(center.x + Math.cos(plane.orbitAngleRad) * 6.0, patrolY, center.z + Math.sin(plane.orbitAngleRad) * 6.0);
                plane.steerAndMove(sl, owner.position(), desired, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
                return;
            }
        }

        // CAP 自主防空伞：绑定「母舰实时坐标 + 速度前馈」，高速航母冲刺时不掉队。
        plane.setFlightState(AircraftFlightState.PATROL);
        plane.orbitAngleRad = (plane.orbitAngleRad + 0.075F) % Mth.TWO_PI;
        double[] lead = AircraftBallisticsMath.predictCarrierInterceptPoint(
                plane.getX(), plane.getY(), plane.getZ(),
                owner.getX(), owner.getY(), owner.getZ(),
                plane.smoothedOwnerVel.x, 0.0, plane.smoothedOwnerVel.z,
                spec.boostSpeedBlocksPerTick(), 24.0);
        double patrolRadius = 14.0;
        double gx = lead[0] + Math.cos(plane.orbitAngleRad) * patrolRadius;
        double gz = lead[2] + Math.sin(plane.orbitAngleRad) * patrolRadius;
        double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, gx, gz, owner.getY(), spec.cruiseAltitudeAboveWater());
        double distToCarrier = plane.position().distanceTo(owner.position());
        float speed = distToCarrier > 24.0 ? spec.boostSpeedBlocksPerTick() : spec.cruiseSpeedBlocksPerTick();
        plane.steerAndMove(sl, owner.position(), new Vec3(gx, gy, gz), speed, spec.maxOperatingRadius(), false);
    }

    static void tickFighterStrafe(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (plane.pendingRippleDrops > 0) {
            Entity t = plane.targetUuid != null ? sl.getEntity(plane.targetUuid) : null;
            plane.setFlightState(AircraftFlightState.ATTACK);
            Vec3 forward = NavalAircraftEntity.directionFromAngles(plane.headingYawDeg, 0.0F);
            plane.steerAndMove(sl, owner.position(), plane.position().add(forward.scale(14.0)),
                    spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (plane.rippleCooldownTicks > 0) {
                plane.rippleCooldownTicks--;
                return;
            }
            if (t != null && t.isAlive() && !t.isSpectator()
                    && NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), t.getBoundingBox().getCenter())) {
                float segDmg = spec.primaryBaseDamage() / Math.max(1, plane.currentPassTotalDrops);
                if (plane.unfitPenalty && plane.randomSource().nextFloat() < 0.25F) segDmg *= 0.85F;
                float refScale = AircraftSortieStateMath.salvoArmorReferenceScale(plane.currentPassTotalDrops);
                if (t instanceof NavalAircraftEntity enemyPlane) {
                    enemyPlane.hurtAircraft(owner, segDmg, false);
                } else {
                    NavalCombatDamage.hurtWithAircraftDirect(sl, plane, owner, t, segDmg, refScale, false);
                }
                sl.sendParticles(ParticleTypes.CRIT, t.getX(), t.getY() + 0.8, t.getZ(), 5, 0.3, 0.3, 0.3, 0.14);
                sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(), com.lex0v0.piranport.registry.ModSounds.AA_FIRE.get(), SoundSource.PLAYERS, 0.68F, 1.32F);
            }
            plane.pendingRippleDrops--;
            plane.rippleDroppedSoFar++;
            plane.rippleCooldownTicks = Math.max(0, spec.rippleIntervalTicks() - 1);
            if (plane.pendingRippleDrops <= 0) {
                plane.completedPasses++;
                int reserve = AircraftSortieStateMath.dynamicRtbFuelReserveMb(
                        plane.position().distanceTo(owner.position()), spec.cruiseSpeedBlocksPerTick());
                if (AircraftSortieStateMath.shouldEnterRegroup(plane.completedPasses, spec.maxPasses(),
                        plane.remainingAmmo, Math.max(1, spec.ammoPerEngagement()), plane.fuelMb, reserve)
                        && resolveOrRetargetPlayerTarget(plane, sl, owner, spec, false) != null) {
                    enterRegroupOrbit(plane, spec.regroupOrbitTicks());
                } else {
                    revertFighterAfterStrafe(plane, spec);
                }
            }
            return;
        }
        if (plane.regroupTicksRemaining > 0) {
            if (!tickRegroupOrbit(plane, sl, owner, spec, 18.0, false)) {
                revertFighterAfterStrafe(plane, spec);
            }
            return;
        }
        Entity target = resolveOrRetargetPlayerTarget(plane, sl, owner, spec, false);
        if (target == null || target.isUnderWater()
                || owner.position().distanceTo(target.position()) > AircraftBallisticsMath.STRAFE_MAX_LOCK_RANGE
                || !NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), target.getBoundingBox().getCenter())) {
            revertFighterAfterStrafe(plane, spec);
            return;
        }
        plane.setFlightState(AircraftFlightState.ATTACK);
        Vec3 diveGoal = target.getBoundingBox().getCenter().add(0.0, 3.5, 0.0);
        plane.steerAndMove(sl, owner.position(), diveGoal, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);

        if (plane.position().distanceTo(diveGoal) <= 9.0) {
            if (plane.remainingAmmo >= spec.ammoPerEngagement()
                    && NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), target.getBoundingBox().getCenter())) {
                plane.remainingAmmo = Math.max(0, plane.remainingAmmo - spec.ammoPerEngagement());
                plane.syncedData().set(NavalAircraftEntity.DATA_AMMO_COUNT, plane.remainingAmmo);
                plane.currentPassTotalDrops = Math.max(1, spec.strafeBurstCount());
                plane.pendingRippleDrops = plane.currentPassTotalDrops;
                plane.rippleDroppedSoFar = 0;
                plane.rippleCooldownTicks = 0;
                return;
            }
            revertFighterAfterStrafe(plane, spec);
        }
    }

    static void revertFighterAfterStrafe(NavalAircraftEntity plane, AircraftCombatSpec spec) {
        plane.targetUuid = null;
        plane.completedPasses = 0;
        plane.pendingRippleDrops = 0;
        plane.regroupTicksRemaining = 0;
        plane.syncedData().set(NavalAircraftEntity.DATA_TACTICAL_MODE, (byte) AircraftTacticalMode.CAP.ordinal());
        if (plane.remainingAmmo < spec.ammoPerEngagement() || plane.fuelMb < AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB) {
            plane.commandRtb();
        } else {
            plane.setFlightState(AircraftFlightState.PATROL);
        }
    }

    static void executeFighterAirBurst(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, Entity airEnemy, AircraftCombatSpec spec) {
        if (plane.remainingAmmo < spec.ammoPerEngagement()) {
            plane.commandRtb();
            return;
        }
        plane.remainingAmmo = Math.max(0, plane.remainingAmmo - spec.ammoPerEngagement());
        plane.syncedData().set(NavalAircraftEntity.DATA_AMMO_COUNT, plane.remainingAmmo);
        plane.airCombatCooldownTicks = Math.max(10, spec.airCombatIntervalTicks());
        float dmg = spec.secondaryBaseDamage();
        if (airEnemy instanceof NavalAircraftEntity enemyPlane) {
            enemyPlane.hurtAircraft(owner, dmg, false);
        } else {
            NavalCombatDamage.hurtWithAircraftDirect(sl, plane, owner, airEnemy, dmg, false);
        }
        sl.sendParticles(ParticleTypes.CRIT, airEnemy.getX(), airEnemy.getY() + 0.5, airEnemy.getZ(), 8, 0.3, 0.3, 0.3, 0.12);
        sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(), com.lex0v0.piranport.registry.ModSounds.AA_FIRE.get(), SoundSource.PLAYERS, 0.72F, 1.45F);
        if (plane.remainingAmmo < spec.ammoPerEngagement()) {
            plane.commandRtb();
        }
    }

    static void tickPlayerBomber(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (plane.breakawayTicks > 0) {
            plane.tickBreakawaySegment(sl, owner.position(), spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius());
            return;
        }
        boolean allowUnderwater = spec.aswDamageMultiplier() > 1.001F;
        if (plane.pendingRippleDrops > 0) {
            plane.setFlightState(AircraftFlightState.ATTACK);
            Vec3 forward = NavalAircraftEntity.directionFromAngles(plane.headingYawDeg, 0.0F);
            plane.steerAndMove(sl, owner.position(), plane.position().add(forward.scale(14.0)),
                    spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (plane.rippleCooldownTicks > 0) {
                plane.rippleCooldownTicks--;
                return;
            }
            if (plane.remainingAmmo > 0) {
                Entity cur = plane.targetUuid != null ? sl.getEntity(plane.targetUuid) : null;
                Vec3 anchor = (cur != null && cur.isAlive()) ? cur.getBoundingBox().getCenter()
                        : (plane.lastKnownTargetPos != null ? plane.lastKnownTargetPos : plane.position().add(forward.scale(6.0)));
                double scatterBase = 0.8 * plane.dispersionMultiplier;
                double ox = (plane.randomSource().nextDouble() * 2.0 - 1.0) * scatterBase;
                double oz = (plane.randomSource().nextDouble() * 2.0 - 1.0) * scatterBase;
                Vec3 predicted = plane.resolveBombGroundImpact(sl, anchor.add(ox, 0.0, oz), plane.getY());
                boolean overWater = NavalCombatDamage.isWaterAt(sl, predicted);
                Vec3 right = plane.wingLateralRightVec();
                Vec3 releasePos = plane.position().add(right.scale(AircraftSortieStateMath.wingmanLateralOffset(plane.rippleDroppedSoFar)))
                        .add(0.0, -0.45, 0.0);
                Vec3 bombVel = NavalAircraftEntity.computeBombReleaseVelocity(releasePos, predicted, Math.max(0.85, spec.cruiseSpeedBlocksPerTick()));
                AerialBombEntity bomb = AerialBombEntity.createPlayer(
                        sl, owner, releasePos, bombVel,
                        spec.primaryBaseDamage(), spec.splashRadius(),
                        AircraftSortieStateMath.salvoArmorReferenceScale(plane.currentPassTotalDrops),
                        spec.aswDamageMultiplier(),
                        AircraftSortieStateMath.isPrimaryTerrainBomb(plane.rippleDroppedSoFar),
                        plane.targetUuid, predicted, overWater);
                sl.addFreshEntity(bomb);
                plane.remainingAmmo = Math.max(0, plane.remainingAmmo - 1);
                plane.syncedData().set(NavalAircraftEntity.DATA_AMMO_COUNT, plane.remainingAmmo);
                if (plane.rippleDroppedSoFar == 0) {
                    sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(),
                            com.lex0v0.piranport.registry.ModSounds.BOMB_DIVE.get(), SoundSource.PLAYERS, 0.88F, 1.0F);
                    plane.firstStrikePassCompleted = true;
                }
            }
            plane.rippleDroppedSoFar++;
            plane.pendingRippleDrops--;
            plane.rippleCooldownTicks = Math.max(0, spec.rippleIntervalTicks() - 1);
            if (plane.pendingRippleDrops <= 0 || plane.remainingAmmo <= 0) {
                plane.pendingRippleDrops = 0;
                finishPlayerAttackPass(plane, sl, owner, spec, allowUnderwater, 18.0F, plane.getY() + 2.5);
            }
            return;
        }
        if (plane.regroupTicksRemaining > 0) {
            if (!tickRegroupOrbit(plane, sl, owner, spec, 18.0, allowUnderwater)) {
                plane.commandRtb();
            }
            return;
        }
        if (plane.attackDropExecuted || plane.remainingAmmo <= 0 || plane.completedPasses >= spec.maxPasses()) {
            plane.commandRtb();
            return;
        }
        Entity target = resolveOrRetargetPlayerTarget(plane, sl, owner, spec, allowUnderwater);
        if (target == null) {
            plane.commandRtb();
            return;
        }
        // 目标存活：若可见则刷新有效坐标，若进掩体遮挡则沿用最后有效位置空投。
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), targetCenter)) {
            plane.lastKnownTargetPos = targetCenter;
        }
        Vec3 dropAnchor = plane.lastKnownTargetPos != null ? plane.lastKnownTargetPos : targetCenter;
        double cruiseY = NavalAircraftEntity.resolveSafeCruiseY(sl, dropAnchor.x, dropAnchor.z, dropAnchor.y, spec.cruiseAltitudeAboveWater());
        plane.approachTicks++;

        // 近距目标先绕飞侧向拉平切入点建立平飞航线，防止斜向上草率投弹或 2-tick 闪灭。
        Vec3 steerGoal = new Vec3(dropAnchor.x, cruiseY, dropAnchor.z);
        double horizDist = Math.hypot(plane.getX() - dropAnchor.x, plane.getZ() - dropAnchor.z);
        if (!plane.setupEntryCompleted) {
            if (plane.setupEntryPoint == null && plane.approachTicks == 1 && horizDist < 20.0 && Math.abs(plane.getY() - cruiseY) > 2.2) {
                plane.setupEntryPoint = computeLateralSetupPoint(dropAnchor, owner.position(), 22.0, cruiseY, (plane.sourceSlot & 1) == 0);
            }
            if (plane.setupEntryPoint != null) {
                double entryDist = Math.hypot(plane.getX() - plane.setupEntryPoint.x, plane.getZ() - plane.setupEntryPoint.z);
                if (entryDist <= 7.0 || plane.approachTicks >= 22 || Math.abs(plane.getY() - cruiseY) <= 1.8 && horizDist >= 12.0) {
                    plane.setupEntryCompleted = true;
                    plane.setupEntryPoint = null;
                } else {
                    steerGoal = plane.setupEntryPoint;
                }
            } else {
                plane.setupEntryCompleted = true;
            }
        }

        plane.setFlightState(AircraftFlightState.APPROACH);
        plane.steerAndMove(sl, owner.position(), steerGoal, spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);

        horizDist = Math.hypot(plane.getX() - dropAnchor.x, plane.getZ() - dropAnchor.z);
        double releaseY = plane.getY() - 0.45;
        int estFallTicks = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.estimateBombFallTicks(
                releaseY, dropAnchor.y, AerialBombEntity.INITIAL_DROP_VY, AerialBombEntity.DEFAULT_GRAVITY);
        double leadDist = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.bombReleaseLeadDistance(
                spec.cruiseSpeedBlocksPerTick() * 0.48, estFallTicks);
        double releaseRadius = Math.max(5.5, Math.min(14.0, leadDist + 1.5));
        Vec3 curVel = plane.getDeltaMovement();
        double velHoriz = Math.hypot(curVel.x, curVel.z);
        boolean headingInbound = horizDist <= 5.5 || (velHoriz > 1.0E-4
                && ((dropAnchor.x - plane.getX()) * curVel.x + (dropAnchor.z - plane.getZ()) * curVel.z) / (horizDist * velHoriz) > 0.35);
        boolean altitudeReady = Math.abs(plane.getY() - cruiseY) <= 2.4 && plane.tickCount >= 8;
        if (plane.setupEntryCompleted && horizDist <= releaseRadius && headingInbound && (altitudeReady || plane.approachTicks >= 45)) {
            int alive = AircraftSortieStateMath.alivePlanes(plane.battleHp, plane.perPlaneHp, plane.maxWingmenCount);
            int dropCount = AircraftSortieStateMath.actualPassDropCount(
                    plane.role(), plane.remainingAmmo, spec.dropPerPass(), alive, spec.maxVisualWingmen());
            if (dropCount > 0) {
                plane.currentPassTotalDrops = dropCount;
                plane.pendingRippleDrops = dropCount;
                plane.rippleDroppedSoFar = 0;
                plane.rippleCooldownTicks = 0;
                plane.setFlightState(AircraftFlightState.ATTACK);
            } else {
                plane.attackDropExecuted = true;
                plane.startBreakaway(11, (plane.sourceSlot & 1) == 0 ? 18.0F : -18.0F, cruiseY + 2.5);
            }
        }
    }

    static void tickPlayerTorpedoBomber(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (plane.breakawayTicks > 0) {
            plane.tickBreakawaySegment(sl, owner.position(), spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius());
            return;
        }
        if (plane.pendingRippleDrops > 0) {
            plane.setFlightState(AircraftFlightState.ATTACK);
            Vec3 forward = NavalAircraftEntity.directionFromAngles(plane.headingYawDeg, 0.0F);
            plane.steerAndMove(sl, owner.position(), plane.position().add(forward.scale(14.0)),
                    spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (plane.rippleCooldownTicks > 0) {
                plane.rippleCooldownTicks--;
                return;
            }
            if (plane.remainingAmmo > 0) {
                Entity cur = plane.targetUuid != null ? sl.getEntity(plane.targetUuid) : null;
                Vec3 aimTarget = (cur != null && cur.isAlive()) ? cur.getBoundingBox().getCenter()
                        : (plane.lastKnownTargetPos != null ? plane.lastKnownTargetPos : plane.position().add(forward.scale(14.0)));
                Vec3 toTarget = aimTarget.subtract(plane.position());
                Vec3 baseDir = new Vec3(toTarget.x, -0.28, toTarget.z).normalize();
                double yawSpreadDeg = 3.0 * plane.dispersionMultiplier;
                double fanDeg = plane.currentPassTotalDrops <= 1 ? 0.0
                        : ((plane.rippleDroppedSoFar - (plane.currentPassTotalDrops - 1) * 0.5) * yawSpreadDeg * 1.4);
                double rad = Math.toRadians(fanDeg);
                double cos = Math.cos(rad);
                double sin = Math.sin(rad);
                Vec3 dir = new Vec3(baseDir.x * cos - baseDir.z * sin, baseDir.y, baseDir.x * sin + baseDir.z * cos).normalize();
                WeaponCombatSpec torpSpec = WeaponCombatCatalog.find(spec.equipmentId()).orElse(null);
                float ignore = torpSpec != null && torpSpec.apArmorIgnore() > 0.0F
                        ? torpSpec.apArmorIgnore() : TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
                Vec3 right = plane.wingLateralRightVec();
                Vec3 dropPos = plane.position().add(right.scale(AircraftSortieStateMath.wingmanLateralOffset(plane.rippleDroppedSoFar)))
                        .add(0.0, -0.5, 0.0);
                NavalTorpedoEntity torpedo = NavalTorpedoEntity.createAirDropped(
                        sl, owner, dropPos, dir, torpSpec, spec.primaryBaseDamage(),
                        ignore, AircraftSortieStateMath.salvoArmorReferenceScale(plane.currentPassTotalDrops),
                        AircraftSortieStateMath.isPrimaryTerrainBomb(plane.rippleDroppedSoFar), plane.targetUuid);
                sl.addFreshEntity(torpedo);
                plane.remainingAmmo = Math.max(0, plane.remainingAmmo - 1);
                plane.syncedData().set(NavalAircraftEntity.DATA_AMMO_COUNT, plane.remainingAmmo);
                if (plane.rippleDroppedSoFar == 0) {
                    sl.playSound(null, plane.getX(), plane.getY(), plane.getZ(),
                            com.lex0v0.piranport.registry.ModSounds.TORPEDO_LAUNCH.get(), SoundSource.PLAYERS, 0.88F, 1.05F);
                    plane.firstStrikePassCompleted = true;
                }
            }
            plane.rippleDroppedSoFar++;
            plane.pendingRippleDrops--;
            plane.rippleCooldownTicks = Math.max(0, spec.rippleIntervalTicks() - 1);
            if (plane.pendingRippleDrops <= 0 || plane.remainingAmmo <= 0) {
                plane.pendingRippleDrops = 0;
                finishPlayerAttackPass(plane, sl, owner, spec, false, 24.0F, plane.getY() + 4.5);
            }
            return;
        }
        if (plane.regroupTicksRemaining > 0) {
            if (!tickRegroupOrbit(plane, sl, owner, spec, 24.0, false)) {
                plane.commandRtb();
            }
            return;
        }
        if (plane.attackDropExecuted || plane.remainingAmmo <= 0 || plane.completedPasses >= spec.maxPasses()) {
            plane.commandRtb();
            return;
        }
        Entity target = resolveOrRetargetPlayerTarget(plane, sl, owner, spec, false);
        if (target == null) {
            plane.commandRtb();
            return;
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), targetCenter)) {
            plane.lastKnownTargetPos = targetCenter;
        }
        Vec3 aimTarget = plane.lastKnownTargetPos != null ? plane.lastKnownTargetPos : targetCenter;
        Vec3 fromTarget = plane.position().subtract(aimTarget);
        Vec3 horizFrom = new Vec3(fromTarget.x, 0.0, fromTarget.z);
        if (horizFrom.lengthSqr() < 1.0E-4) {
            horizFrom = owner.position().subtract(aimTarget).multiply(1.0, 0.0, 1.0);
        }
        Vec3 approachDir = horizFrom.lengthSqr() > 1.0E-4 ? horizFrom.normalize() : new Vec3(0.0, 0.0, 1.0);
        Vec3 releaseStandOff = aimTarget.add(approachDir.scale(15.0));
        double skimY = NavalAircraftEntity.resolveSafeCruiseY(sl, releaseStandOff.x, releaseStandOff.z, aimTarget.y, spec.cruiseAltitudeAboveWater());
        Vec3 steerGoal = new Vec3(releaseStandOff.x, skimY, releaseStandOff.z);
        plane.approachTicks++;

        double distToTarget = Math.hypot(plane.getX() - aimTarget.x, plane.getZ() - aimTarget.z);
        if (!plane.setupEntryCompleted) {
            if (plane.setupEntryPoint == null && plane.approachTicks == 1 && distToTarget < 22.0) {
                plane.setupEntryPoint = computeLateralSetupPoint(aimTarget, owner.position(), 26.0, skimY, (plane.sourceSlot & 1) == 0);
            }
            if (plane.setupEntryPoint != null) {
                double entryDist = Math.hypot(plane.getX() - plane.setupEntryPoint.x, plane.getZ() - plane.setupEntryPoint.z);
                if (entryDist <= 7.5 || plane.approachTicks >= 24) {
                    plane.setupEntryCompleted = true;
                    plane.setupEntryPoint = null;
                } else {
                    steerGoal = plane.setupEntryPoint;
                }
            } else {
                plane.setupEntryCompleted = true;
            }
        }

        plane.setFlightState(AircraftFlightState.APPROACH);
        plane.steerAndMove(sl, owner.position(), steerGoal, spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);

        distToTarget = Math.hypot(plane.getX() - aimTarget.x, plane.getZ() - aimTarget.z);
        float yawToTarget = (float) (Mth.atan2(-(aimTarget.x - plane.getX()), aimTarget.z - plane.getZ()) * Mth.RAD_TO_DEG);
        float headingErr = Math.abs(Mth.wrapDegrees(yawToTarget - plane.headingYawDeg));
        boolean linedUp = plane.tickCount >= 8 && Math.abs(plane.getY() - skimY) <= 2.2 && headingErr <= 42.0F;
        if (plane.setupEntryCompleted && distToTarget <= 21.0 && (linedUp || plane.approachTicks >= 45)) {
            int alive = AircraftSortieStateMath.alivePlanes(plane.battleHp, plane.perPlaneHp, plane.maxWingmenCount);
            int dropCount = AircraftSortieStateMath.actualPassDropCount(
                    plane.role(), plane.remainingAmmo, spec.dropPerPass(), alive, spec.maxVisualWingmen());
            if (dropCount > 0) {
                plane.currentPassTotalDrops = dropCount;
                plane.pendingRippleDrops = dropCount;
                plane.rippleDroppedSoFar = 0;
                plane.rippleCooldownTicks = 0;
                plane.setFlightState(AircraftFlightState.ATTACK);
            } else {
                plane.attackDropExecuted = true;
                plane.startBreakaway(11, (plane.sourceSlot & 1) == 0 ? 24.0F : -24.0F, skimY + 4.5);
            }
        }
    }

    static void finishPlayerAttackPass(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec,
                                        boolean allowUnderwater, float breakawayYawAbs, double climbY) {
        plane.completedPasses++;
        int reserve = AircraftSortieStateMath.dynamicRtbFuelReserveMb(
                plane.position().distanceTo(owner.position()), spec.cruiseSpeedBlocksPerTick());
        boolean canRegroup = AircraftSortieStateMath.shouldEnterRegroup(
                plane.completedPasses, spec.maxPasses(), plane.remainingAmmo, 1, plane.fuelMb, reserve)
                && resolveOrRetargetPlayerTarget(plane, sl, owner, spec, allowUnderwater) != null;
        if (canRegroup) {
            enterRegroupOrbit(plane, spec.regroupOrbitTicks());
        } else {
            plane.attackDropExecuted = true;
            plane.startBreakaway(11, (plane.sourceSlot & 1) == 0 ? breakawayYawAbs : -breakawayYawAbs, climbY);
        }
    }

    static void enterRegroupOrbit(NavalAircraftEntity plane, int orbitTicks) {
        plane.regroupTicksRemaining = Math.max(10, orbitTicks);
        plane.setFlightState(AircraftFlightState.REGROUP);
    }

    static boolean tickRegroupOrbit(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec,
                                     double orbitRadius, boolean allowUnderwater) {
        Entity target = resolveOrRetargetPlayerTarget(plane, sl, owner, spec, allowUnderwater);
        if (target == null) return false;
        Vec3 anchor = target.getBoundingBox().getCenter();
        plane.lastKnownTargetPos = anchor;
        plane.setFlightState(AircraftFlightState.REGROUP);
        plane.orbitAngleRad = (plane.orbitAngleRad + ((plane.sourceSlot & 1) == 0 ? 0.11F : -0.11F)) % Mth.TWO_PI;
        double gx = anchor.x + Math.cos(plane.orbitAngleRad) * orbitRadius;
        double gz = anchor.z + Math.sin(plane.orbitAngleRad) * orbitRadius;
        double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, gx, gz, anchor.y, spec.cruiseAltitudeAboveWater() + 1.5);
        plane.steerAndMove(sl, owner.position(), new Vec3(gx, gy, gz),
                spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
        plane.regroupTicksRemaining--;
        if (plane.regroupTicksRemaining <= 0) {
            plane.approachTicks = 0;
            plane.setupEntryCompleted = true;
            plane.setFlightState(AircraftFlightState.APPROACH);
        }
        return true;
    }

    // 目标存活则沿用；死亡/失格时在 min(autoRetargetRadius, 32m) 已加载区块内自动转火最近合法敌方（绝不惹未仇恨中立生物）。
    static @Nullable Entity resolveOrRetargetPlayerTarget(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner,
                                                           AircraftCombatSpec spec, boolean allowUnderwater) {
        Entity current = plane.targetUuid != null ? sl.getEntity(plane.targetUuid) : null;
        if (current != null && current.isAlive() && !current.isSpectator()
                && current.level().dimension() == sl.dimension()
                && !NavalCombatDamage.isFriendlyOrImmune(current, owner)
                && (allowUnderwater || !current.isUnderWater())) {
            return current;
        }
        double radius = Math.min(spec.autoRetargetRadius(), AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS);
        if (radius <= 0.5) return null;
        Vec3 center = plane.lastKnownTargetPos != null ? plane.lastKnownTargetPos : plane.position();
        if (!NavalCombatDamage.isChunkLoaded(sl, center.x, center.z)) return null;
        boolean weaponsFree = PlayerRiggingRules.isWeaponsFreeMode(owner);
        AABB box = AABB.ofSize(center, radius * 2.0, radius, radius * 2.0);
        Entity best = null;
        double bestDistSqr = radius * radius;
        for (Entity cand : sl.getEntities(plane, box, e ->
                NavalCombatDamage.isValidCombatAirTarget(e, owner, null,
                        NavalCombatDamage.AirTargetContext.SY1_SURFACE_LOCK, weaponsFree)
                        && (allowUnderwater || !e.isUnderWater()))) {
            if (!NavalCombatDamage.isChunkLoaded(sl, cand.getX(), cand.getZ())) continue;
            double d2 = cand.position().distanceToSqr(center);
            if (d2 < bestDistSqr && cand.position().distanceTo(owner.position()) <= spec.maxOperatingRadius()) {
                bestDistSqr = d2;
                best = cand;
            }
        }
        if (best != null) {
            plane.targetUuid = best.getUUID();
            plane.lastKnownTargetPos = best.getBoundingBox().getCenter();
            return best;
        }
        return null;
    }

    private static Vec3 computeLateralSetupPoint(Vec3 targetPos, Vec3 carrierPos, double radius, double altitudeY, boolean rightSide) {
        Vec3 dir = new Vec3(targetPos.x - carrierPos.x, 0.0, targetPos.z - carrierPos.z);
        if (dir.lengthSqr() < 1.0E-4) dir = new Vec3(0.0, 0.0, 1.0);
        else dir = dir.normalize();
        Vec3 side = rightSide ? new Vec3(-dir.z, 0.0, dir.x) : new Vec3(dir.z, 0.0, -dir.x);
        // 落在目标侧后方约 45° 位置，迫使机群先爬升/拉平并拐入正对目标的平飞进近航线。
        Vec3 offset = side.scale(radius * 0.80).add(dir.scale(-radius * 0.55));
        return new Vec3(targetPos.x + offset.x, altitudeY, targetPos.z + offset.z);
    }

    static void tickPlayerRecon(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        plane.setFlightState(AircraftFlightState.PATROL);
        Vec3 anchor;
        if (plane.targetUuid != null) {
            Entity t = sl.getEntity(plane.targetUuid);
            if (t != null && t.isAlive() && t.level().dimension() == sl.dimension()) {
                anchor = t.position();
            } else {
                plane.targetUuid = null;
                anchor = plane.reconStationPos != null ? plane.reconStationPos : owner.position();
            }
        } else if (plane.reconStationPos != null) {
            anchor = plane.reconStationPos;
        } else {
            anchor = owner.position().add(plane.smoothedOwnerVel.scale(8.0));
        }

        // 限制彩云哨位不超过最大离舰半径 128 格。
        Vec3 offset = anchor.subtract(owner.position());
        double horizDist = Math.hypot(offset.x, offset.z);
        if (horizDist > spec.maxOperatingRadius() - 4.0) {
            double scale = (spec.maxOperatingRadius() - 4.0) / horizDist;
            anchor = new Vec3(owner.getX() + offset.x * scale, anchor.y, owner.getZ() + offset.z * scale);
        }

        plane.orbitAngleRad = (plane.orbitAngleRad + 0.055F) % Mth.TWO_PI;
        double gx = anchor.x + Math.cos(plane.orbitAngleRad) * 9.0;
        double gz = anchor.z + Math.sin(plane.orbitAngleRad) * 9.0;
        double gy = NavalAircraftEntity.resolveSafeCruiseY(sl, gx, gz, owner.getY(), spec.cruiseAltitudeAboveWater());
        plane.steerAndMove(sl, owner.position(), new Vec3(gx, gy, gz), spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
    }


    static @Nullable NavalAircraftEntity resolveEscortWave(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner) {
        if (plane.escortingWaveUuid != null) {
            Entity existing = sl.getEntity(plane.escortingWaveUuid);
            if (existing instanceof NavalAircraftEntity wave && !wave.isTerminated() && !wave.isReturningToBase()
                    && !wave.isHostile() && owner.getUUID().equals(wave.ownerUuid()) && wave.role().isAttackWave()) {
                return wave;
            }
            plane.escortingWaveUuid = null;
        }
        PlayerRiggingData data = owner.getData(ModAttachments.PLAYER_RIGGING);
        NavalAircraftEntity newest = null;
        int newestAge = Integer.MAX_VALUE;
        for (int slot = 0; slot < PlayerRiggingData.WEAPON_WARMUP_SLOTS; slot++) {
            UUID id = data.activeSortieEntityUuid(slot);
            if (id == null || id.equals(plane.getUUID())) continue;
            Entity ent = sl.getEntity(id);
            if (ent instanceof NavalAircraftEntity wave && !wave.isTerminated() && !wave.isReturningToBase()
                    && wave.role().isAttackWave()) {
                if (wave.tickCount < newestAge) {
                    newestAge = wave.tickCount;
                    newest = wave;
                }
            }
        }
        if (newest != null) {
            plane.escortingWaveUuid = newest.getUUID();
        }
        return newest;
    }

    static @Nullable Entity findCapAirTarget(NavalAircraftEntity plane, ServerLevel sl, ServerPlayer owner, double radius) {
        if (plane.cachedAirTargetUuid != null) {
            Entity cached = sl.getEntity(plane.cachedAirTargetUuid);
            if (cached != null
                    && plane.distanceToSqr(cached) <= radius * radius
                    && NavalCombatDamage.isValidCombatAirTarget(cached, owner, null, NavalCombatDamage.AirTargetContext.CAP_INTERCEPT)) {
                if (plane.airScanCooldown > 0) {
                    plane.airScanCooldown--;
                    return cached;
                }
            } else {
                plane.cachedAirTargetUuid = null;
            }
        }
        if (plane.airScanCooldown > 0) {
            plane.airScanCooldown--;
            return null;
        }
        AABB box = plane.getBoundingBox().inflate(radius);
        List<Entity> candidates = sl.getEntities(plane, box, e ->
                NavalCombatDamage.isValidCombatAirTarget(e, owner, null, NavalCombatDamage.AirTargetContext.CAP_INTERCEPT));
        Entity best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (Entity cand : candidates) {
            double d2 = plane.distanceToSqr(cand);
            if (d2 < bestDistSqr && NavalCombatDamage.hasClearBlockLine(sl, plane, plane.position(), cand.getBoundingBox().getCenter())) {
                bestDistSqr = d2;
                best = cand;
            }
        }
        plane.cachedAirTargetUuid = best != null ? best.getUUID() : null;
        plane.airScanCooldown = 3;
        return best;
    }

}
