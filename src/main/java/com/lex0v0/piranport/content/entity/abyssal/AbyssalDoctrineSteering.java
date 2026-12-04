package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalDoctrineArchetype;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipDoctrine;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import net.minecraft.world.entity.LivingEntity;

// 深海舰船 8 种战术倾向的水面/潜航向量机动求解器（零寻路、复用实体前探避障与防强载门禁）。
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

        double tangentWeight;
        double radialWeight;
        switch (arch) {
            case TORPEDO_DASH -> {
                if (runtime.postTorpedoEvadeTicks() > 0) {
                    // 刚齐射完鱼雷：短暂外摆拉开并横向闪避回弹。
                    tangentWeight = 0.85;
                    radialWeight = -0.68;
                } else if (spec.weapons().torpedoTube() != null && runtime.torpedoCooldownTicks() <= 45) {
                    // 雷管即将就绪：高速锯齿突进至雷击发射带。
                    double dashTarget = Math.max(8.0, minR + 2.0);
                    tangentWeight = 0.55;
                    radialWeight = dist > dashTarget ? 0.95 : -0.35;
                    speed *= 1.08;
                } else {
                    tangentWeight = 0.80;
                    radialWeight = dist > maxR ? 0.85 : dist < minR ? -0.75 : 0.0;
                }
            }
            case AA_ASW_SCREEN -> {
                // 若装备反潜深弹且目标在水下，主动逼近至深弹投掷半径内压制潜艇。
                var asw = spec.weapons().aswSuite();
                if (asw != null && asw.hasDepthCharge() && (target.isInWater() || target.isUnderWater())) {
                    double desiredAswDist = Math.max(6.0, asw.depthChargeRange() * 0.65);
                    tangentWeight = 0.55;
                    radialWeight = dist > desiredAswDist ? 0.90 : dist < 5.0 ? -0.50 : 0.15;
                } else {
                    tangentWeight = 0.82;
                    radialWeight = dist > maxR ? 0.80 : dist < minR ? -0.70 : 0.0;
                }
            }
            case FLANK_KITE -> {
                // 高速大半径侧翼包抄，维持中远距风筝。
                tangentWeight = 0.95;
                radialWeight = dist > maxR ? 0.65 : dist < minR + 3.0 ? -0.82 : -0.10;
            }
            case LONG_RANGE_ANCHOR -> {
                // 战列稳态远距阵地战：蓄力齐射期间降速稳炮，贴脸时稳步后退。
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
                // BROADSIDE_LINE 与通用回退。
                tangentWeight = 0.82;
                radialWeight = dist > maxR ? 0.85 : dist < minR ? -0.75 : 0.0;
            }
        }

        double dirX = tx * tangentWeight + rx * radialWeight;
        double dirZ = tz * tangentWeight + rz * radialWeight;
        double len = Math.hypot(dirX, dirZ);
        if (len < 1.0E-4) return SteeringResult.STOP;

        double nx = dirX / len;
        double nz = dirZ / len;
        if (!ship.hasClearSurfaceAhead(nx, nz, 2.2)) {
            if (ship.hasClearSurfaceAhead(-nx, -nz, 2.2)) {
                return new SteeringResult(-nx * speed, -nz * speed, true);
            }
            return new SteeringResult(0.0, 0.0, true);
        }
        return new SteeringResult(nx * speed, nz * speed, false);
    }
}
