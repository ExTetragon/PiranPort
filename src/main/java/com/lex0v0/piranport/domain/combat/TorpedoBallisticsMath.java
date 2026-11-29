package com.lex0v0.piranport.domain.combat;

// 鱼雷纯领域数学与参数常量：极窄 3 雷扇面偏角、受限声自导转向与 120° 累计上限、现实水下破甲比例，零实体/客户端依赖。
public final class TorpedoBallisticsMath {
    public static final float FAN_STEP_DEG = 1.5F;
    public static final double ARMING_DISTANCE = 8.0;
    public static final double PROXIMITY_FUSE_RADIUS = 0.9;
    public static final double MAX_TURN_RATE_DEG_PER_TICK = 5.0;
    public static final double MAX_CUMULATIVE_TURN_DEG = 120.0;
    public static final double GUIDED_SEARCH_HALF_ANGLE_DEG = 20.0;
    public static final double GUIDED_SEARCH_RANGE = 36.0;
    public static final double SURFACE_CRUISE_SUBMERSION = 0.45;
    public static final float TORPEDO_ARMOR_IGNORE = 0.50F;
    public static final float TORPEDO_NAVAL_ARMOR_IGNORE = 0.50F;
    public static final float WATER_SPLASH_RADIUS = 2.4F;
    public static final float WATER_SPLASH_MAX_RATIO = 0.45F;
    public static final int MAX_AIR_FLIGHT_TICKS = 40;

    public record Vec3d(double x, double y, double z) {}

    public record TurnStep(double nextX, double nextY, double nextZ, double turnedDeg, boolean budgetExhausted) {}

    private TorpedoBallisticsMath() {}

    // 计算对称扇面水平偏角（度）：单发 [0]、3 枚极窄扇 [-1.5, 0, +1.5]，奇数压中线杜绝正瞄漏靶。
    public static float[] fanYawOffsetsDeg(int count) {
        int n = Math.max(1, count);
        float[] offsets = new float[n];
        if (n == 1) {
            offsets[0] = 0.0F;
            return offsets;
        }
        float center = (n - 1) * 0.5F;
        for (int i = 0; i < n; i++) {
            offsets[i] = (i - center) * FAN_STEP_DEG;
        }
        return offsets;
    }

    // 仅绕世界 Y 轴旋转方向向量（保留原始俯仰角），用于生成 3 枚极窄扇出膛方向。
    public static Vec3d rotateYaw(double x, double y, double z, double deltaYawDeg) {
        double rad = Math.toRadians(deltaYawDeg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double rx = x * cos - z * sin;
        double rz = x * sin + z * cos;
        double len = Math.sqrt(rx * rx + y * y + rz * rz);
        if (len < 1.0E-9) return new Vec3d(0.0, 0.0, 1.0);
        return new Vec3d(rx / len, y / len, rz / len);
    }

    // 检查目标是否在鱼雷当前水平前向窄锥内（用于无锁声自导搜捕）。
    public static boolean isWithinForwardCone(double dirX, double dirZ, double toTargetX, double toTargetZ, double maxHalfAngleDeg) {
        double dirLen = Math.hypot(dirX, dirZ);
        double tgtLen = Math.hypot(toTargetX, toTargetZ);
        if (dirLen < 1.0E-7 || tgtLen < 1.0E-7) return false;
        double dot = (dirX * toTargetX + dirZ * toTargetZ) / (dirLen * tgtLen);
        double clamped = Math.clamp(dot, -1.0, 1.0);
        return Math.toDegrees(Math.acos(clamped)) <= Math.max(0.0, maxHalfAngleDeg);
    }

    // 三维受限球面转向：单 tick 最多偏转 maxTurnDeg 且受剩余累计转向预算约束，耗尽后永久转直航防回旋咬己。
    public static TurnStep steerTowards(double curX, double curY, double curZ,
                                        double desX, double desY, double desZ,
                                        double maxTurnDeg, double remainingBudgetDeg) {
        double curLen = Math.sqrt(curX * curX + curY * curY + curZ * curZ);
        double desLen = Math.sqrt(desX * desX + desY * desY + desZ * desZ);
        if (curLen < 1.0E-9) {
            return new TurnStep(0.0, 0.0, 1.0, 0.0, remainingBudgetDeg <= 1.0E-6);
        }
        double ux = curX / curLen;
        double uy = curY / curLen;
        double uz = curZ / curLen;
        if (remainingBudgetDeg <= 1.0E-6 || desLen < 1.0E-9 || maxTurnDeg <= 0.0) {
            return new TurnStep(ux, uy, uz, 0.0, remainingBudgetDeg <= 1.0E-6);
        }
        double tx = desX / desLen;
        double ty = desY / desLen;
        double tz = desZ / desLen;

        double dot = Math.clamp(ux * tx + uy * ty + uz * tz, -1.0, 1.0);
        double angleRad = Math.acos(dot);
        double angleDeg = Math.toDegrees(angleRad);
        if (angleDeg <= 1.0E-4) {
            return new TurnStep(ux, uy, uz, 0.0, false);
        }

        double allowedDeg = Math.min(maxTurnDeg, remainingBudgetDeg);
        if (angleDeg <= allowedDeg) {
            boolean exhausted = (remainingBudgetDeg - angleDeg) <= 1.0E-6;
            return new TurnStep(tx, ty, tz, angleDeg, exhausted);
        }

        // 用正交基做精确大圆弧插值（SLERP），避免 180° 反向时奇异。
        double projX = tx - ux * dot;
        double projY = ty - uy * dot;
        double projZ = tz - uz * dot;
        double projLen = Math.sqrt(projX * projX + projY * projY + projZ * projZ);
        double ox;
        double oy;
        double oz;
        if (projLen < 1.0E-7) {
            // 几乎完全反向（180°）：沿水平面右向选稳定正交轴转向。
            double horiz = Math.hypot(ux, uz);
            if (horiz > 1.0E-6) {
                ox = -uz / horiz;
                oy = 0.0;
                oz = ux / horiz;
            } else {
                ox = 1.0;
                oy = 0.0;
                oz = 0.0;
            }
        } else {
            ox = projX / projLen;
            oy = projY / projLen;
            oz = projZ / projLen;
        }
        double stepRad = Math.toRadians(allowedDeg);
        double cos = Math.cos(stepRad);
        double sin = Math.sin(stepRad);
        double nx = ux * cos + ox * sin;
        double ny = uy * cos + oy * sin;
        double nz = uz * cos + oz * sin;
        double nLen = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nLen > 1.0E-9) {
            nx /= nLen;
            ny /= nLen;
            nz /= nLen;
        }
        boolean exhausted = (remainingBudgetDeg - allowedDeg) <= 1.0E-6;
        return new TurnStep(nx, ny, nz, allowedDeg, exhausted);
    }
}
