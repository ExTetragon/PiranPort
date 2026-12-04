package com.lex0v0.piranport.domain.combat;

import java.util.function.BiPredicate;

// 射控右键固定档位 FOV 放大、零 Mixin 三次方灵敏度反解、ease-out 平滑曲线、精确区块网格遍历与贴边箭头投影纯数学工具。
public final class ZoomBallisticsMath {
    public static final double ZOOM_ENTER_SECONDS = 0.18;
    public static final double ZOOM_EXIT_SECONDS = 0.12;
    public static final double TIER_GLIDE_SECONDS = 0.16;
    public static final double MIN_ZOOM_FOV_DEG = 5.0;
    public static final double MIN_SENSITIVITY_D2 = 0.05;

    public record EdgeClampResult(double x, double y, double angleRad) {}

    private ZoomBallisticsMath() {}

    // 固定档位倍率（水上仅计雷达、水下仅计声呐，不混加）：0->1.5x, 1->2.5x, 2->3.5x, >=3->4.5x。
    public static double zoomMultiplier(int operationalSensorCount) {
        int clamped = Math.max(0, Math.min(3, operationalSensorCount));
        return switch (clamped) {
            case 0 -> 1.5;
            case 1 -> 2.5;
            case 2 -> 3.5;
            default -> 4.5;
        };
    }

    public static double easeOutCubic(double t) {
        double inv = 1.0 - Math.clamp(t, 0.0, 1.0);
        return 1.0 - inv * inv * inv;
    }

    public static double advanceZoomProgress(double currentProgress, boolean holdingZoom, double dtSeconds) {
        double clamped = Math.clamp(currentProgress, 0.0, 1.0);
        if (dtSeconds <= 0.0) return clamped;
        return holdingZoom
                ? Math.min(1.0, clamped + dtSeconds / ZOOM_ENTER_SECONDS)
                : Math.max(0.0, clamped - dtSeconds / ZOOM_EXIT_SECONDS);
    }

    // 按住放大期间跨水面切档时（如 3 雷达 4.5x 潜入 0 声呐水域 1.5x）平滑过渡目标档位，杜绝单帧跳档。
    public static double glideTargetMultiplier(double currentTarget, double desiredTarget, double dtSeconds) {
        double cur = Math.max(1.0, currentTarget);
        double des = Math.max(1.0, desiredTarget);
        if (dtSeconds <= 0.0 || Math.abs(des - cur) < 1.0E-4) return des;
        double alpha = Math.clamp(1.0 - Math.exp(-dtSeconds / (TIER_GLIDE_SECONDS * 0.35)), 0.0, 1.0);
        double next = cur + (des - cur) * alpha;
        return Math.abs(des - next) < 1.0E-3 ? des : next;
    }

    public static double interpolatedMultiplier(double progress, double targetMultiplier) {
        return 1.0 + (Math.max(1.0, targetMultiplier) - 1.0) * easeOutCubic(progress);
    }

    // 在既有 FOV（含水面航速/冲刺修正）上按正切视场角叠乘缩窄，杜绝硬覆写导致的跳变。
    public static double zoomedFovDeg(double baseFovDeg, double multiplier) {
        if (baseFovDeg <= MIN_ZOOM_FOV_DEG) return MIN_ZOOM_FOV_DEG;
        if (multiplier <= 1.0001) return baseFovDeg;
        double halfRad = Math.toRadians(Math.min(170.0, baseFovDeg) * 0.5);
        return Math.clamp(Math.toDegrees(Math.atan(Math.tan(halfRad) / multiplier) * 2.0), MIN_ZOOM_FOV_DEG, baseFovDeg);
    }

    // 反解原版 MouseHandler.turnPlayer 的三次方公式 d2 = 0.6s + 0.2, d4 = d2^3 * 8，使屏幕角速度恒定。
    public static double scaledSensitivity(double originalSensitivity, double currentMultiplier) {
        if (currentMultiplier <= 1.0001) return originalSensitivity;
        double d2New = Math.max(MIN_SENSITIVITY_D2, (originalSensitivity * 0.6 + 0.2) * Math.cbrt(1.0 / currentMultiplier));
        return (d2New - 0.2) / 0.6;
    }

    // 共用 2D 区块网格 DDA：返回首个未加载区块前的有效比例 t ∈ [0, 1]（全部就绪返 1.0）；expandMargin 覆盖原版 traverseBlocks 端点微扩。
    private static double traceLoadedFraction(double x0, double z0, double x1, double z1,
                                              boolean expandMargin, BiPredicate<Integer, Integer> chunkReady) {
        if (chunkReady == null) return 0.0;
        double rawDx = x1 - x0;
        double rawDz = z1 - z0;
        double sx0 = expandMargin ? x0 - rawDx * 1.0E-5 : x0;
        double sz0 = expandMargin ? z0 - rawDz * 1.0E-5 : z0;
        double sx1 = expandMargin ? x1 + rawDx * 1.0E-5 : x1;
        double sz1 = expandMargin ? z1 + rawDz * 1.0E-5 : z1;

        int cx = Math.floorDiv((int) Math.floor(sx0), 16);
        int cz = Math.floorDiv((int) Math.floor(sz0), 16);
        int endCx = Math.floorDiv((int) Math.floor(sx1), 16);
        int endCz = Math.floorDiv((int) Math.floor(sz1), 16);
        if (!chunkReady.test(cx, cz)) return 0.0;
        if (cx == endCx && cz == endCz) return 1.0;

        double dx = sx1 - sx0;
        double dz = sz1 - sz0;
        int stepX = dx > 0.0 ? 1 : (dx < 0.0 ? -1 : 0);
        int stepZ = dz > 0.0 ? 1 : (dz < 0.0 ? -1 : 0);
        double tMaxX = stepX != 0 ? ((stepX > 0 ? (cx + 1) * 16.0 : cx * 16.0) - sx0) / dx : Double.POSITIVE_INFINITY;
        double tMaxZ = stepZ != 0 ? ((stepZ > 0 ? (cz + 1) * 16.0 : cz * 16.0) - sz0) / dz : Double.POSITIVE_INFINITY;
        double tDeltaX = stepX != 0 ? Math.abs(16.0 / dx) : Double.POSITIVE_INFINITY;
        double tDeltaZ = stepZ != 0 ? Math.abs(16.0 / dz) : Double.POSITIVE_INFINITY;

        int maxSteps = Math.abs(endCx - cx) + Math.abs(endCz - cz) + 4;
        for (int i = 0; i < maxSteps && (cx != endCx || cz != endCz); i++) {
            double nextT = Math.min(tMaxX, tMaxZ);
            if (!expandMargin && nextT >= 1.0) break;
            double diff = tMaxX - tMaxZ;
            if (Math.abs(diff) <= 1.0E-9) {
                int nextCx = cx + stepX;
                int nextCz = cz + stepZ;
                if (!chunkReady.test(nextCx, cz) || !chunkReady.test(cx, nextCz) || !chunkReady.test(nextCx, nextCz)) {
                    return expandMargin ? -1.0 : Math.max(0.0, nextT - 1.0E-4);
                }
                cx = nextCx;
                cz = nextCz;
                tMaxX += tDeltaX;
                tMaxZ += tDeltaZ;
            } else if (diff < 0.0) {
                cx += stepX;
                if (!chunkReady.test(cx, cz)) return expandMargin ? -1.0 : Math.max(0.0, tMaxX - 1.0E-4);
                tMaxX += tDeltaX;
            } else {
                cz += stepZ;
                if (!chunkReady.test(cx, cz)) return expandMargin ? -1.0 : Math.max(0.0, tMaxZ - 1.0E-4);
                tMaxZ += tDeltaZ;
            }
        }
        return chunkReady.test(endCx, endCz) ? 1.0 : (expandMargin ? -1.0 : 0.0);
    }

    public static boolean allTraversedChunksMatch(double x0, double z0, double x1, double z1, BiPredicate<Integer, Integer> chunkReady) {
        return traceLoadedFraction(x0, z0, x1, z1, true, chunkReady) >= 1.0;
    }

    public static double maxLoadedSegmentFraction(double x0, double z0, double x1, double z1, BiPredicate<Integer, Integer> chunkReady) {
        return Math.max(0.0, traceLoadedFraction(x0, z0, x1, z1, false, chunkReady));
    }

    // 将任意屏幕平面方向向量规范化投射至安全矩形边距上，确保多分辨率与超宽屏均落于可见安全区。
    public static EdgeClampResult clampToScreenEdge(
            double dirX, double dirY,
            int guiWidth, int guiHeight,
            double leftMargin, double rightMargin, double topMargin, double bottomMargin) {
        double cx = guiWidth * 0.5;
        double cy = guiHeight * 0.5;
        double minX = Math.min(cx, Math.max(0.0, leftMargin));
        double maxX = Math.max(cx, guiWidth - Math.max(0.0, rightMargin));
        double minY = Math.min(cy, Math.max(0.0, topMargin));
        double maxY = Math.max(cy, guiHeight - Math.max(0.0, bottomMargin));

        double dx = Double.isFinite(dirX) ? dirX : 0.0;
        double dy = Double.isFinite(dirY) ? dirY : -1.0;
        if (dx * dx + dy * dy < 1.0E-8) {
            dx = 0.0;
            dy = -1.0;
        }
        double halfW = Math.max(1.0, Math.min(cx - minX, maxX - cx));
        double halfH = Math.max(1.0, Math.min(cy - minY, maxY - cy));
        double tx = Math.abs(dx) > 1.0E-6 ? (dx > 0.0 ? (maxX - cx) / dx : (minX - cx) / dx) : Double.POSITIVE_INFINITY;
        double ty = Math.abs(dy) > 1.0E-6 ? (dy > 0.0 ? (maxY - cy) / dy : (minY - cy) / dy) : Double.POSITIVE_INFINITY;
        double t = Math.min(tx, ty);
        if (!Double.isFinite(t) || t <= 0.0) {
            t = Math.min(halfW, halfH);
        }
        double x = Math.clamp(cx + dx * t, minX, maxX);
        double y = Math.clamp(cy + dy * t, minY, maxY);
        return new EdgeClampResult(x, y, Math.atan2(dy, dx));
    }
}
