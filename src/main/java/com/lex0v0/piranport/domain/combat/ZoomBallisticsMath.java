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
        double c = Math.clamp(Double.isFinite(t) ? t : 0.0, 0.0, 1.0);
        double inv = 1.0 - c;
        return 1.0 - inv * inv * inv;
    }

    public static double advanceZoomProgress(double currentProgress, boolean holdingZoom, double dtSeconds) {
        double clamped = Math.clamp(Double.isFinite(currentProgress) ? currentProgress : 0.0, 0.0, 1.0);
        if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0) return clamped;
        if (holdingZoom) {
            return Math.min(1.0, clamped + dtSeconds / ZOOM_ENTER_SECONDS);
        }
        return Math.max(0.0, clamped - dtSeconds / ZOOM_EXIT_SECONDS);
    }

    // 按住放大期间跨水面切档时（如 3 雷达 4.5x 潜入 0 声呐水域 1.5x）平滑过渡目标档位，杜绝单帧跳档。
    public static double glideTargetMultiplier(double currentTarget, double desiredTarget, double dtSeconds) {
        double cur = Double.isFinite(currentTarget) ? Math.max(1.0, currentTarget) : 1.5;
        double des = Double.isFinite(desiredTarget) ? Math.max(1.0, desiredTarget) : 1.5;
        if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0 || Math.abs(des - cur) < 1.0E-4) {
            return des;
        }
        double alpha = 1.0 - Math.exp(-dtSeconds / (TIER_GLIDE_SECONDS * 0.35));
        double next = cur + (des - cur) * Math.clamp(alpha, 0.0, 1.0);
        return Math.abs(des - next) < 1.0E-3 ? des : next;
    }

    public static double interpolatedMultiplier(double progress, double targetMultiplier) {
        double target = Double.isFinite(targetMultiplier) ? Math.max(1.0, targetMultiplier) : 1.0;
        return 1.0 + (target - 1.0) * easeOutCubic(progress);
    }

    // 在既有 FOV（含水面航速/冲刺修正）上按正切视场角叠乘缩窄，杜绝硬覆写导致的跳变。
    public static double zoomedFovDeg(double baseFovDeg, double multiplier) {
        if (!Double.isFinite(baseFovDeg) || baseFovDeg <= MIN_ZOOM_FOV_DEG) {
            return Math.max(MIN_ZOOM_FOV_DEG, Double.isFinite(baseFovDeg) ? baseFovDeg : 70.0);
        }
        if (!Double.isFinite(multiplier) || multiplier <= 1.0001) {
            return baseFovDeg;
        }
        double halfRad = Math.toRadians(Math.min(170.0, baseFovDeg) * 0.5);
        double targetHalfRad = Math.atan(Math.tan(halfRad) / multiplier);
        return Math.clamp(Math.toDegrees(targetHalfRad * 2.0), MIN_ZOOM_FOV_DEG, baseFovDeg);
    }

    // 反解原版 MouseHandler.turnPlayer 的三次方公式 d2 = 0.6s + 0.2, d4 = d2^3 * 8，使屏幕角速度恒定。
    public static double scaledSensitivity(double originalSensitivity, double currentMultiplier) {
        if (!Double.isFinite(originalSensitivity)) return 0.5;
        if (!Double.isFinite(currentMultiplier) || currentMultiplier <= 1.0001) {
            return originalSensitivity;
        }
        double d2 = originalSensitivity * 0.6 + 0.2;
        double k = 1.0 / currentMultiplier;
        double d2New = Math.max(MIN_SENSITIVITY_D2, d2 * Math.cbrt(k));
        return (d2New - 0.2) / 0.6;
    }

    // 精确 2D 网格 DDA（Amanatides-Woo）：覆盖原版 BlockGetter.traverseBlocks 两端 ±1.0E-7 外扩范围，访问经过的每一个 16×16 区块（含端点恰在区块线与斜穿角点），绝不漏查邻块。
    public static boolean allTraversedChunksMatch(double x0, double z0, double x1, double z1, BiPredicate<Integer, Integer> chunkReady) {
        if (!Double.isFinite(x0) || !Double.isFinite(z0) || !Double.isFinite(x1) || !Double.isFinite(z1) || chunkReady == null) {
            return false;
        }
        double rawDx = x1 - x0;
        double rawDz = z1 - z0;
        // 原版 traverseBlocks 从 from - 1e-7*(to-from) 遍历至 to + 1e-7*(to-from)；此处按 1e-5 外扩保证严格覆盖原版起点/终点邻块。
        double sx0 = x0 - rawDx * 1.0E-5;
        double sz0 = z0 - rawDz * 1.0E-5;
        double sx1 = x1 + rawDx * 1.0E-5;
        double sz1 = z1 + rawDz * 1.0E-5;

        int cx = Math.floorDiv((int) Math.floor(sx0), 16);
        int cz = Math.floorDiv((int) Math.floor(sz0), 16);
        int endCx = Math.floorDiv((int) Math.floor(sx1), 16);
        int endCz = Math.floorDiv((int) Math.floor(sz1), 16);
        if (!chunkReady.test(cx, cz)) return false;
        if (cx == endCx && cz == endCz) return true;

        double dx = sx1 - sx0;
        double dz = sz1 - sz0;
        int stepX = dx > 0.0 ? 1 : (dx < 0.0 ? -1 : 0);
        int stepZ = dz > 0.0 ? 1 : (dz < 0.0 ? -1 : 0);

        double nextBoundaryX = stepX > 0 ? (cx + 1) * 16.0 : cx * 16.0;
        double nextBoundaryZ = stepZ > 0 ? (cz + 1) * 16.0 : cz * 16.0;
        double tMaxX = stepX != 0 ? (nextBoundaryX - sx0) / dx : Double.POSITIVE_INFINITY;
        double tMaxZ = stepZ != 0 ? (nextBoundaryZ - sz0) / dz : Double.POSITIVE_INFINITY;
        double tDeltaX = stepX != 0 ? Math.abs(16.0 / dx) : Double.POSITIVE_INFINITY;
        double tDeltaZ = stepZ != 0 ? Math.abs(16.0 / dz) : Double.POSITIVE_INFINITY;

        int maxSteps = Math.abs(endCx - cx) + Math.abs(endCz - cz) + 4;
        for (int i = 0; i < maxSteps && (cx != endCx || cz != endCz); i++) {
            double diff = tMaxX - tMaxZ;
            if (Math.abs(diff) <= 1.0E-9) {
                // 恰好穿过区块角点：两邻角区块均需就绪，防止原版逐格 clip 越角拉载。
                int nextCx = cx + stepX;
                int nextCz = cz + stepZ;
                if (!chunkReady.test(nextCx, cz) || !chunkReady.test(cx, nextCz) || !chunkReady.test(nextCx, nextCz)) {
                    return false;
                }
                cx = nextCx;
                cz = nextCz;
                tMaxX += tDeltaX;
                tMaxZ += tDeltaZ;
            } else if (diff < 0.0) {
                cx += stepX;
                tMaxX += tDeltaX;
                if (!chunkReady.test(cx, cz)) return false;
            } else {
                cz += stepZ;
                tMaxZ += tDeltaZ;
                if (!chunkReady.test(cx, cz)) return false;
            }
        }
        return chunkReady.test(endCx, endCz);
    }

    // 沿 2D 区块网格截断射线到首个未加载区块边界前的最大有效 t ∈ [0, 1]，供客户端光学测距使用。
    public static double maxLoadedSegmentFraction(double x0, double z0, double x1, double z1, BiPredicate<Integer, Integer> chunkReady) {
        if (!Double.isFinite(x0) || !Double.isFinite(z0) || !Double.isFinite(x1) || !Double.isFinite(z1) || chunkReady == null) {
            return 0.0;
        }
        int cx = Math.floorDiv((int) Math.floor(x0), 16);
        int cz = Math.floorDiv((int) Math.floor(z0), 16);
        int endCx = Math.floorDiv((int) Math.floor(x1), 16);
        int endCz = Math.floorDiv((int) Math.floor(z1), 16);
        if (!chunkReady.test(cx, cz)) return 0.0;
        if (cx == endCx && cz == endCz) return 1.0;

        double dx = x1 - x0;
        double dz = z1 - z0;
        int stepX = dx > 0.0 ? 1 : (dx < 0.0 ? -1 : 0);
        int stepZ = dz > 0.0 ? 1 : (dz < 0.0 ? -1 : 0);

        double nextBoundaryX = stepX > 0 ? (cx + 1) * 16.0 : cx * 16.0;
        double nextBoundaryZ = stepZ > 0 ? (cz + 1) * 16.0 : cz * 16.0;
        double tMaxX = stepX != 0 ? (nextBoundaryX - x0) / dx : Double.POSITIVE_INFINITY;
        double tMaxZ = stepZ != 0 ? (nextBoundaryZ - z0) / dz : Double.POSITIVE_INFINITY;
        double tDeltaX = stepX != 0 ? Math.abs(16.0 / dx) : Double.POSITIVE_INFINITY;
        double tDeltaZ = stepZ != 0 ? Math.abs(16.0 / dz) : Double.POSITIVE_INFINITY;

        int maxSteps = Math.abs(endCx - cx) + Math.abs(endCz - cz) + 4;
        for (int i = 0; i < maxSteps && (cx != endCx || cz != endCz); i++) {
            double nextT = Math.min(tMaxX, tMaxZ);
            if (nextT >= 1.0) break;
            double diff = tMaxX - tMaxZ;
            if (Math.abs(diff) <= 1.0E-9) {
                int nextCx = cx + stepX;
                int nextCz = cz + stepZ;
                if (!chunkReady.test(nextCx, cz) || !chunkReady.test(cx, nextCz) || !chunkReady.test(nextCx, nextCz)) {
                    return Math.max(0.0, nextT - 1.0E-4);
                }
                cx = nextCx;
                cz = nextCz;
                tMaxX += tDeltaX;
                tMaxZ += tDeltaZ;
            } else if (diff < 0.0) {
                cx += stepX;
                if (!chunkReady.test(cx, cz)) return Math.max(0.0, tMaxX - 1.0E-4);
                tMaxX += tDeltaX;
            } else {
                cz += stepZ;
                if (!chunkReady.test(cx, cz)) return Math.max(0.0, tMaxZ - 1.0E-4);
                tMaxZ += tDeltaZ;
            }
        }
        return chunkReady.test(endCx, endCz) ? 1.0 : 0.0;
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
