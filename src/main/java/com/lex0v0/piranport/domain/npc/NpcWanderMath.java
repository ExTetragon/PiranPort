package com.lex0v0.piranport.domain.npc;

// 纯领域港区独立 NPC 游荡边界与软/硬回返数学（零 Level/Entity 依赖，供实体 AI、锚点对账与单测共用）。
public final class NpcWanderMath {
    public static final int UNLINKED_RADIUS = HarborInfrastructureMath.DEFAULT_RADIUS;
    public static final int HARD_RECALL_MARGIN = 8;
    public static final int OUT_OF_BOUNDS_STUCK_TICKS = 300;
    public static final int RECALL_PAUSE_TICKS = 120;
    public static final int INTERACT_GRACE_TICKS = 100;
    public static final int MAX_STEP_HORIZONTAL = 10;
    public static final int MAX_STEP_VERTICAL = 4;
    public static final double STROLL_SPEED_MODIFIER = 0.90D;
    public static final double RETURN_SPEED_MODIFIER = 1.05D;
    private static final int RETURN_INSET_BLOCKS = 2;

    private NpcWanderMath() {}

    public record WanderBounds(int centerX, int centerY, int centerZ, int radius, boolean linkedToHarbor) {
        public WanderBounds {
            radius = Math.max(1, radius);
        }

        public static WanderBounds unlinked(int anchorX, int anchorY, int anchorZ) {
            return new WanderBounds(anchorX, anchorY, anchorZ, UNLINKED_RADIUS, false);
        }

        public static WanderBounds linked(int admiraltyX, int admiraltyY, int admiraltyZ, int activeRadius) {
            return new WanderBounds(admiraltyX, admiraltyY, admiraltyZ, Math.max(1, activeRadius), true);
        }

        public boolean containsBlock(int x, int y, int z) {
            return HarborInfrastructureMath.isWithinBounds(centerX, centerY, centerZ, x, y, z, radius);
        }

        // 与港区线框渲染口径一致：单格占据 [coord, coord + 1.0)，等价于 floor 后的整数块落在切比雪夫立方体内。
        public boolean containsPoint(double x, double y, double z) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                return false;
            }
            return containsBlock(floorBlock(x), floorBlock(y), floorBlock(z));
        }

        public int overflowBlocks(int x, int y, int z) {
            long ox = Math.max(0L, Math.abs((long) x - centerX) - radius);
            long oy = Math.max(0L, Math.abs((long) y - centerY) - radius);
            long oz = Math.max(0L, Math.abs((long) z - centerZ) - radius);
            long max = Math.max(ox, Math.max(oy, oz));
            return max >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) max;
        }

        public int overflowBlocks(double x, double y, double z) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                return Integer.MAX_VALUE;
            }
            return overflowBlocks(floorBlock(x), floorBlock(y), floorBlock(z));
        }

        public boolean exceedsHardRecallMargin(double x, double y, double z) {
            return overflowBlocks(x, y, z) > HARD_RECALL_MARGIN;
        }

        public int clampBlockX(int x) {
            return clampAxis(x, centerX, radius);
        }

        public int clampBlockY(int y) {
            return clampAxis(y, centerY, radius);
        }

        public int clampBlockZ(int z) {
            return clampAxis(z, centerZ, radius);
        }

        // 计算从越界坐标向合法区域内推进的单步中继格，避免跨度过大导致 A* 寻路失败或在边界线上来回抖动。
        public int[] stepTowardBounds(int fromX, int fromY, int fromZ, int maxHorizontalStep) {
            int hStep = Math.max(1, maxHorizontalStep);
            int targetX = insetTargetAxis(fromX, centerX, radius);
            int targetY = insetTargetAxis(fromY, centerY, radius);
            int targetZ = insetTargetAxis(fromZ, centerZ, radius);

            int nextX = advanceAxis(fromX, targetX, hStep);
            int nextY = advanceAxis(fromY, targetY, MAX_STEP_VERTICAL);
            int nextZ = advanceAxis(fromZ, targetZ, hStep);
            return new int[] {nextX, nextY, nextZ};
        }
    }

    public static boolean shouldHardRecall(
            WanderBounds bounds, double x, double y, double z, int outOfBoundsTicks) {
        if (bounds == null) {
            return false;
        }
        if (bounds.exceedsHardRecallMargin(x, y, z)) {
            return true;
        }
        return !bounds.containsPoint(x, y, z) && outOfBoundsTicks >= OUT_OF_BOUNDS_STUCK_TICKS;
    }

    private static int floorBlock(double v) {
        return (int) Math.floor(v);
    }

    private static int clampAxis(int value, int center, int radius) {
        long min = (long) center - radius;
        long max = (long) center + radius;
        long clamped = Math.max(min, Math.min(max, value));
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, clamped));
    }

    private static int insetTargetAxis(int from, int center, int radius) {
        long min = (long) center - radius;
        long max = (long) center + radius;
        int inset = Math.min(RETURN_INSET_BLOCKS, radius);
        if (from < min) {
            return (int) Math.min(center, min + inset);
        }
        if (from > max) {
            return (int) Math.max(center, max - inset);
        }
        return from;
    }

    private static int advanceAxis(int from, int target, int maxDelta) {
        long diff = (long) target - from;
        if (Math.abs(diff) <= maxDelta) {
            return target;
        }
        return diff > 0 ? from + maxDelta : from - maxDelta;
    }
}
