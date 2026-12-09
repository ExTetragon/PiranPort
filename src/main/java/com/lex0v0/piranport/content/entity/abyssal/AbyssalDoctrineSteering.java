package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalDoctrineArchetype;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationGeometry;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipDoctrine;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海舰船 8 种战术倾向 + Phase 3 轻量向量编队合成求解器（阵位引力 + 战术倾向 + 同队防堆叠分离，零寻路、零强载）。
public final class AbyssalDoctrineSteering {
    public record SteeringResult(double vx, double vz, boolean flipStrafe) {
        public static final SteeringResult STOP = new SteeringResult(0.0, 0.0, false);
    }

    private AbyssalDoctrineSteering() {}

    public static SteeringResult computeSurfaceDrive(
            AbstractAbyssalShipEntity ship,
            LivingEntity target,
            AbyssalShipSpec spec,
            AbyssalWeaponRuntime runtime,
            boolean strafeRight) {
        return computeSurfaceDrive(ship, target, spec, runtime, strafeRight, null);
    }

    public static SteeringResult computeSurfaceDrive(
            AbstractAbyssalShipEntity ship,
            LivingEntity target,
            AbyssalShipSpec spec,
            AbyssalWeaponRuntime runtime,
            boolean strafeRight,
            @Nullable AbyssalFleetSquad squad) {
        double dx = target.getX() - ship.getX();
        double dz = target.getZ() - ship.getZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 0.5) return SteeringResult.STOP;

        double rx = dx / dist;
        double rz = dz / dist;
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;

        AbyssalShipDoctrine doc = spec.doctrine();
        AbyssalDoctrineArchetype arch = doc.archetype();
        double minR = doc.minEngageRange();
        double maxR = doc.maxEngageRange();
        double speed = spec.cruiseSpeed();
        double formationWeightScale = 1.0;

        double tangentWeight;
        double radialWeight;
        switch (arch) {
            case TORPEDO_DASH -> {
                if (runtime.postTorpedoEvadeTicks() > 0) {
                    tangentWeight = 0.85;
                    radialWeight = -0.68;
                    formationWeightScale = 0.18;
                } else if (spec.weapons().torpedoTube() != null && runtime.torpedoCooldownTicks() <= 45) {
                    double dashTarget = Math.max(8.0, minR + 2.0);
                    tangentWeight = 0.55;
                    radialWeight = dist > dashTarget ? 0.95 : -0.35;
                    speed *= 1.08;
                    formationWeightScale = 0.22;
                } else {
                    tangentWeight = 0.80;
                    radialWeight = dist > maxR ? 0.85 : dist < minR ? -0.75 : 0.0;
                }
            }
            case AA_ASW_SCREEN -> {
                var asw = spec.weapons().aswSuite();
                boolean sonarTargetUnderwater = target.isInWater() || target.isUnderWater();
                if (asw != null && asw.hasDepthCharge() && sonarTargetUnderwater) {
                    double desiredAswDist = Math.max(6.0, asw.depthChargeRange() * 0.65);
                    tangentWeight = 0.55;
                    radialWeight = dist > desiredAswDist ? 0.90 : dist < 5.0 ? -0.50 : 0.15;
                    if (squad != null && AbyssalFormationGeometry.behaviorProfile(squad.formation()).aggressiveSonarSpread()) {
                        formationWeightScale = 0.25;
                    }
                } else {
                    tangentWeight = 0.82;
                    radialWeight = dist > maxR ? 0.80 : dist < minR ? -0.70 : 0.0;
                }
            }
            case FLANK_KITE -> {
                tangentWeight = 0.95;
                radialWeight = dist > maxR ? 0.65 : dist < minR + 3.0 ? -0.82 : -0.10;
            }
            case LONG_RANGE_ANCHOR -> {
                tangentWeight = 0.65;
                radialWeight = dist > maxR ? 0.72 : dist < minR ? -0.85 : 0.0;
                if (ship.isChargingSalvo()) {
                    speed *= 0.55;
                }
            }
            case STANDOFF_CARRIER -> {
                tangentWeight = 0.50;
                radialWeight = dist < minR ? -0.90 : dist > maxR ? 0.85 : 0.0;
            }
            default -> {
                tangentWeight = 0.82;
                radialWeight = dist > maxR ? 0.85 : dist < minR ? -0.75 : 0.0;
            }
        }

        // 梯形阵：外侧先锋与主力拉大包抄夹角形成交叉火力。
        if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            double flankBias = AbyssalFormationGeometry.behaviorProfile(squad.formation()).flankBias();
            if (flankBias > 0.0 && (ship.formationRole() == AbyssalFormationRole.VANGUARD
                    || ship.formationRole() == AbyssalFormationRole.MAIN_LINE)) {
                tangentWeight += flankBias;
            }
        }

        double dirX = tx * tangentWeight + rx * radialWeight;
        double dirZ = tz * tangentWeight + rz * radialWeight;
        double len = Math.hypot(dirX, dirZ);
        double docX = len > 1.0E-4 ? dirX / len : 0.0;
        double docZ = len > 1.0E-4 ? dirZ / len : 0.0;

        if (ship.level() instanceof ServerLevel sl && squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            return blendWithSquad(sl, ship, squad, docX, docZ, speed, formationWeightScale, false);
        }
        return finalizeWithClearance(ship, docX, docZ, speed, false);
    }

    // 无直接目标时的编队集结/伴随巡航（非旗舰向槽位平滑收敛 + 同队防堆叠）。
    public static SteeringResult computeIdleSquadDrive(
            ServerLevel sl,
            AbstractAbyssalShipEntity ship,
            AbyssalFleetSquad squad,
            AbyssalShipSpec spec,
            boolean submergedNav) {
        if (squad.state() != AbyssalSquadState.ACTIVE) return SteeringResult.STOP;
        if (ship.getUUID().equals(squad.activeFlagshipUuid())) return SteeringResult.STOP;
        Vec3 slot = squad.targetSlotFor(ship.getUUID());
        if (slot == null) return SteeringResult.STOP;
        double dx = slot.x - ship.getX();
        double dz = slot.z - ship.getZ();
        double dist = Math.hypot(dx, dz);
        double pull = AbyssalFormationGeometry.slotPullFactor(dist);
        AbyssalFormationGeometry.Offset2D sep = squad.computeSeparationVector(sl, ship);
        if (pull <= 1.0E-4 && sep.length() <= 1.0E-4) {
            return SteeringResult.STOP;
        }
        double sx = dist > 1.0E-4 ? (dx / dist) * pull * 0.85 : 0.0;
        double sz = dist > 1.0E-4 ? (dz / dist) * pull * 0.85 : 0.0;
        double combX = sx + sep.x() * 1.15;
        double combZ = sz + sep.z() * 1.15;
        double len = Math.hypot(combX, combZ);
        if (len < 1.0E-4) return SteeringResult.STOP;
        double idleSpeed = spec.cruiseSpeed() * (dist > 10.0 ? 0.85 : 0.58);
        return finalizeWithClearance(ship, combX / len, combZ / len, idleSpeed, submergedNav);
    }

    // 统一三向量合成入口：w_form * v_slot + w_doc * v_doctrine + w_sep * v_separation。
    public static SteeringResult blendWithSquad(
            ServerLevel sl,
            AbstractAbyssalShipEntity ship,
            @Nullable AbyssalFleetSquad squad,
            double docDirX,
            double docDirZ,
            double speed,
            double formationWeightScale,
            boolean submergedNav) {
        if (squad == null || squad.state() != AbyssalSquadState.ACTIVE) {
            return finalizeWithClearance(ship, docDirX, docDirZ, speed, submergedNav);
        }

        double wForm = 0.0;
        double slotDirX = 0.0;
        double slotDirZ = 0.0;
        boolean isFlagship = ship.getUUID().equals(squad.activeFlagshipUuid());
        if (!isFlagship && formationWeightScale > 0.01) {
            Vec3 slot = squad.targetSlotFor(ship.getUUID());
            if (slot != null) {
                double sdx = slot.x - ship.getX();
                double sdz = slot.z - ship.getZ();
                double sDist = Math.hypot(sdx, sdz);
                double pull = AbyssalFormationGeometry.slotPullFactor(sDist);
                if (pull > 1.0E-4 && sDist > 1.0E-4) {
                    slotDirX = sdx / sDist;
                    slotDirZ = sdz / sDist;
                    if (squad.isInterceptingEscort(ship.getUUID())) {
                        // 轮型/复纵护卫卡位阶段：高优先级切入核心与威胁连线。
                        wForm = 0.78 * pull;
                    } else {
                        double baseW = AbyssalFormationGeometry.behaviorProfile(squad.formation()).baseFormationWeight();
                        wForm = baseW * Math.clamp(formationWeightScale, 0.0, 1.5) * pull;
                    }
                }
            }
        }

        double wDoc = Math.max(0.22, 1.0 - wForm);
        AbyssalFormationGeometry.Offset2D sep = squad.computeSeparationVector(sl, ship);
        double wSep = 1.15;

        double combX = slotDirX * wForm + docDirX * wDoc + sep.x() * wSep;
        double combZ = slotDirZ * wForm + docDirZ * wDoc + sep.z() * wSep;
        double len = Math.hypot(combX, combZ);
        if (len < 1.0E-4) return SteeringResult.STOP;
        return finalizeWithClearance(ship, combX / len, combZ / len, speed, submergedNav);
    }

    private static SteeringResult finalizeWithClearance(
            AbstractAbyssalShipEntity ship, double nx, double nz, double speed, boolean submergedNav) {
        double len = Math.hypot(nx, nz);
        if (len < 1.0E-4) return SteeringResult.STOP;
        double ux = nx / len;
        double uz = nz / len;
        if (ship.level() instanceof ServerLevel sl) {
            NavalWaterNavigationSupport.ClearanceResult res = NavalWaterNavigationSupport.steerWithThreeWayClearance(
                    sl, ship.position(), ux, uz, submergedNav, ship.navAvoidanceState());
            if (res.blocked()) {
                return new SteeringResult(0.0, 0.0, res.flipStrafe());
            }
            return new SteeringResult(res.dirX() * speed, res.dirZ() * speed, res.flipStrafe());
        }
        if (hasClearAhead(ship, ux, uz, submergedNav)) {
            return new SteeringResult(ux * speed, uz * speed, false);
        }
        if (hasClearAhead(ship, -uz, ux, submergedNav)) {
            return new SteeringResult(-uz * speed, ux * speed, true);
        }
        if (hasClearAhead(ship, uz, -ux, submergedNav)) {
            return new SteeringResult(uz * speed, -ux * speed, true);
        }
        return new SteeringResult(0.0, 0.0, true);
    }

    private static boolean hasClearAhead(AbstractAbyssalShipEntity ship, double nx, double nz, boolean submergedNav) {
        return submergedNav ? ship.hasClearSubmergedAhead(nx, nz, 2.2) : ship.hasClearSurfaceAhead(nx, nz, 2.2);
    }
}
