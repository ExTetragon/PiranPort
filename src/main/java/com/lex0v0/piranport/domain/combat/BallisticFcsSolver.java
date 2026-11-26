package com.lex0v0.piranport.domain.combat;

import java.util.Random;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// 双端同源离散恒重力无阻力低伸弹道火控解算器：与弹体每 tick (pos += vel; vel.y -= g) 更新严格一致。
public final class BallisticFcsSolver {
    public static final double MAX_LEAD_TICKS = 24.0;
    private static final double SIGMA_CLAMP = 2.5;
    private static final int LEAD_ITERATIONS = 3;
    private static final int NEWTON_STEPS = 5;

    public enum HitTier {
        HIGH("high"),
        MEDIUM("medium"),
        LOW("low");

        private final String keySuffix;

        HitTier(String keySuffix) { this.keySuffix = keySuffix; }
        public String translationKey() { return "hud.piranport.combat.hit." + keySuffix; }
    }

    public record SolveResult(
            boolean solvable,
            Vec3 launchDirection,
            Vec3 aimPoint,
            double flightTicks) {
        public static final SolveResult UNSOLVABLE = new SolveResult(false, new Vec3(0.0, 0.0, 1.0), Vec3.ZERO, 0.0);
    }

    private BallisticFcsSolver() {}

    // 针对移动目标求离散低伸拦截解：先迭代估计飞行时间与提前量，再按离散恒重力公式反解发射方向。
    public static SolveResult solveLowArcLead(Vec3 origin, Vec3 targetPos, Vec3 targetVelPerTick,
                                              double speed, double gravity) {
        if (origin == null || targetPos == null || !Double.isFinite(speed) || speed <= 1.0E-4) {
            return SolveResult.UNSOLVABLE;
        }
        Vec3 vel = targetVelPerTick == null ? Vec3.ZERO : targetVelPerTick;
        Vec3 aim = targetPos;
        SolveResult best = SolveResult.UNSOLVABLE;
        double estTicks = Math.min(MAX_LEAD_TICKS, origin.distanceTo(targetPos) / speed);

        for (int i = 0; i < LEAD_ITERATIONS; i++) {
            double clampedLead = Math.clamp(estTicks, 0.0, MAX_LEAD_TICKS);
            aim = targetPos.add(vel.scale(clampedLead));
            SolveResult current = solveLowArcStatic(origin, aim, speed, gravity);
            if (!current.solvable()) {
                // 提前点略超射程时回退校验静态当前点，避免边界轻微抖动导致频繁失解。
                return i == 0 ? SolveResult.UNSOLVABLE : best;
            }
            best = current;
            estTicks = current.flightTicks();
        }
        return best;
    }

    // 精确求解离散运动 p_y(t) = p0.y + t*vy - 0.5*g*t*(t-1) 的低伸发射方向。
    public static SolveResult solveLowArcStatic(Vec3 origin, Vec3 target, double speed, double gravity) {
        Vec3 delta = target.subtract(origin);
        double dist = delta.length();
        if (dist <= 1.0E-4) {
            return new SolveResult(true, new Vec3(0.0, 0.0, 1.0), target, 0.0);
        }
        if (gravity <= 1.0E-7) {
            return new SolveResult(true, delta.scale(1.0 / dist), target, dist / speed);
        }

        double dx = delta.x;
        double dy = delta.y;
        double dz = delta.z;
        double horizSqr = dx * dx + dz * dz;
        double vSqr = speed * speed;

        // 连续抛体解析解提供低伸根初值：0.25*g^2*t^4 + (g*dy - v^2)*t^2 + (R^2 + dy^2) = 0。
        double a = 0.25 * gravity * gravity;
        double b = gravity * dy - vSqr;
        double c = horizSqr + dy * dy;
        double disc = b * b - 4.0 * a * c;
        if (disc < 0.0) {
            return SolveResult.UNSOLVABLE;
        }
        double tSqr = (-b - Math.sqrt(disc)) / (2.0 * a);
        if (tSqr <= 1.0E-6) {
            return SolveResult.UNSOLVABLE;
        }
        double t = Math.sqrt(tSqr);

        // 牛顿迭代精修至离散步进方程 (R/t)^2 + (dy/t + 0.5*g*(t-1))^2 = v^2。
        for (int step = 0; step < NEWTON_STEPS; step++) {
            double invT = 1.0 / t;
            double invT2 = invT * invT;
            double vy = dy * invT + 0.5 * gravity * (t - 1.0);
            double f = horizSqr * invT2 + vy * vy - vSqr;
            if (Math.abs(f) < 1.0E-9) break;
            double dvy = -dy * invT2 + 0.5 * gravity;
            double df = -2.0 * horizSqr * invT2 * invT + 2.0 * vy * dvy;
            if (Math.abs(df) < 1.0E-9) break;
            double next = t - f / df;
            if (!Double.isFinite(next) || next <= 0.1) break;
            t = next;
        }

        double vx = dx / t;
        double vz = dz / t;
        double vy = dy / t + 0.5 * gravity * (t - 1.0);
        Vec3 launchVel = new Vec3(vx, vy, vz);
        double len = launchVel.length();
        if (len <= 1.0E-6 || !Double.isFinite(len)) {
            return SolveResult.UNSOLVABLE;
        }
        return new SolveResult(true, launchVel.scale(1.0 / len), target, t);
    }

    // 在发射单位方向上施加双轴截断正态角散布（±2.5σ），直接决定炮弹物理落点。
    public static Vec3 applyAngularDispersion(Vec3 direction, float sigmaDeg, Random random) {
        Vec3 forward = direction.lengthSqr() > 1.0E-8 ? direction.normalize() : new Vec3(0.0, 0.0, 1.0);
        if (sigmaDeg <= 1.0E-4F || random == null) {
            return forward;
        }
        double sigmaRad = Math.toRadians(sigmaDeg);
        double yawOffset = Math.clamp(random.nextGaussian(), -SIGMA_CLAMP, SIGMA_CLAMP) * sigmaRad;
        double pitchOffset = Math.clamp(random.nextGaussian(), -SIGMA_CLAMP, SIGMA_CLAMP) * sigmaRad;

        Vec3 upRef = Math.abs(forward.y) > 0.98 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 right = forward.cross(upRef).normalize();
        Vec3 up = right.cross(forward).normalize();
        return forward.add(right.scale(Math.tan(yawOffset)))
                .add(up.scale(Math.tan(pitchOffset)))
                .normalize();
    }

    // 预估命中档位（高/中/低）：计入目标半宽与 HE 溅射容差，为 HUD 提供直观可读反馈而非假百分比。
    public static HitTier estimateHitTier(double distance, float sigmaDeg, float splashRadius, boolean highExplosive) {
        if (distance <= 2.0) return HitTier.HIGH;
        double spreadRadius = Math.max(0.01, distance * Math.tan(Math.toRadians(Math.max(0.05F, sigmaDeg))));
        double effectiveTargetHalf = highExplosive ? (0.35 + splashRadius * 0.45) : 0.40;
        double ratio = effectiveTargetHalf / spreadRadius;
        if (ratio >= 1.10) return HitTier.HIGH;
        if (ratio >= 0.55) return HitTier.MEDIUM;
        return HitTier.LOW;
    }

    // 离散一步校验工具：与 NavalShellEntity 每 tick 推进完全一致，供解算校验与单元测试复用。
    public static Vec3 simulateDiscretePosition(Vec3 origin, Vec3 launchDir, double speed, double gravity, int ticks) {
        Vec3 pos = origin;
        Vec3 vel = launchDir.normalize().scale(speed);
        for (int i = 0; i < ticks; i++) {
            pos = pos.add(vel);
            vel = new Vec3(vel.x, vel.y - gravity, vel.z);
        }
        return pos;
    }

    public static double angularDistanceDeg(Vec3 a, Vec3 b) {
        double dot = Mth.clamp(a.normalize().dot(b.normalize()), -1.0, 1.0);
        return Math.toDegrees(Math.acos(dot));
    }
}
