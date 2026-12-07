package com.lex0v0.piranport.client.render.model;

import net.minecraft.core.Direction;

// 连接材质（CTM）纯数学与掩码查表层：零 MC 渲染状态依赖，便于 JUnit 5 无游戏全量单测。
public final class ConnectedTextureMath {
    public enum Mode {
        /** 1D 轴向柱连：64×16（4×1 个 16×16 切片：[0]孤立 / [1]顶帽 / [2]通身 / [3]底础） */
        VERTICAL_1D,
        /** 2D 四象限 47 全连通：64×32（4×2 紧凑 5 态法：[0]孤立 / [1]横连 / [2]竖连 / [3]全连中心 / [4]内转角） */
        COMPACT_47,
        /** 2×2 世界坐标大纹理平铺：32×32（2×2 个 16×16 格，纹素密度恒锁 16 px/格） */
        REPEAT_2X2
    }

    // 8 邻接位掩码（面向方块外部朝向观看时的 UV 平面：U 向右、V 向下）
    public static final int BIT_UP = 1;
    public static final int BIT_DOWN = 1 << 1;
    public static final int BIT_LEFT = 1 << 2;
    public static final int BIT_RIGHT = 1 << 3;
    public static final int BIT_UP_LEFT = 1 << 4;
    public static final int BIT_UP_RIGHT = 1 << 5;
    public static final int BIT_DOWN_LEFT = 1 << 6;
    public static final int BIT_DOWN_RIGHT = 1 << 7;

    // 四象限编号（0=左上 TL, 1=右上 TR, 2=左下 BL, 3=右下 BR）
    public static final int QUAD_TL = 0;
    public static final int QUAD_TR = 1;
    public static final int QUAD_BL = 2;
    public static final int QUAD_BR = 3;

    // COMPACT_47 五态切片编号（位于 64×32 的 4×2 网格中）
    public static final int CELL_ISOLATED = 0;
    public static final int CELL_HORIZONTAL = 1;
    public static final int CELL_VERTICAL = 2;
    public static final int CELL_CENTER = 3;
    public static final int CELL_INNER_CORNER = 4;

    // VERTICAL_1D 四态切片编号（位于 64×16 的 4×1 网格中）
    public static final int PILLAR_ISOLATED = 0;
    public static final int PILLAR_CAP_TOP = 1;
    public static final int PILLAR_MIDDLE = 2;
    public static final int PILLAR_CAP_BOTTOM = 3;

    // 47 种规范化 2D 连通形态的紧凑索引查表（用于扁平 List<BakedQuad>[6 * 47] 缓存，零装箱/零 ConcurrentHashMap）。
    public static final int COMPACT_47_STATE_COUNT = 47;
    private static final int[] COMPACT_47_INDEX = new int[256];

    static {
        int[] canonicalToIdx = new int[256];
        java.util.Arrays.fill(canonicalToIdx, -1);
        int next = 0;
        for (int mask = 0; mask < 256; mask++) {
            int canon = canonicalizeCompactMask(mask);
            int idx = canonicalToIdx[canon];
            if (idx < 0) {
                idx = next++;
                canonicalToIdx[canon] = idx;
            }
            COMPACT_47_INDEX[mask] = idx;
        }
        if (next != COMPACT_47_STATE_COUNT) {
            throw new IllegalStateException("Expected 47 canonical CTM masks, got " + next);
        }
    }

    private ConnectedTextureMath() {}

    /** 屏蔽未同时满足双相邻正交连通的冗余对角位，将任意 8-bit 掩码规范化为 47 种合法形态之一。 */
    public static int canonicalizeCompactMask(int faceMask) {
        int m = faceMask & 0x0F;
        if ((m & (BIT_UP | BIT_LEFT)) == (BIT_UP | BIT_LEFT) && (faceMask & BIT_UP_LEFT) != 0) m |= BIT_UP_LEFT;
        if ((m & (BIT_UP | BIT_RIGHT)) == (BIT_UP | BIT_RIGHT) && (faceMask & BIT_UP_RIGHT) != 0) m |= BIT_UP_RIGHT;
        if ((m & (BIT_DOWN | BIT_LEFT)) == (BIT_DOWN | BIT_LEFT) && (faceMask & BIT_DOWN_LEFT) != 0) m |= BIT_DOWN_LEFT;
        if ((m & (BIT_DOWN | BIT_RIGHT)) == (BIT_DOWN | BIT_RIGHT) && (faceMask & BIT_DOWN_RIGHT) != 0) m |= BIT_DOWN_RIGHT;
        return m;
    }

    /** 将任意 8-bit 掩码映射到紧凑索引 0..46（O(1) 数组查表）。 */
    public static int compactMaskToIndex(int faceMask) {
        return COMPACT_47_INDEX[faceMask & 0xFF];
    }

    /** 返回指定方块面在原版默认 UV 投影下的 +U（向右）世界方向。 */
    public static Direction rightAxis(Direction face) {
        return switch (face) {
            case NORTH -> Direction.WEST;
            case SOUTH -> Direction.EAST;
            case WEST -> Direction.SOUTH;
            case EAST -> Direction.NORTH;
            case UP, DOWN -> Direction.EAST;
        };
    }

    /** 返回指定方块面在原版默认 UV 投影下的 +V（向下）世界方向。 */
    public static Direction downAxis(Direction face) {
        return switch (face) {
            case UP -> Direction.SOUTH;
            case DOWN -> Direction.NORTH;
            case NORTH, SOUTH, WEST, EAST -> Direction.DOWN;
        };
    }

    /** 将某面 8 个平面邻接布尔值打包为 8-bit 掩码。 */
    public static int packFaceMask(
            boolean up, boolean down, boolean left, boolean right,
            boolean upLeft, boolean upRight, boolean downLeft, boolean downRight) {
        int mask = 0;
        if (up) mask |= BIT_UP;
        if (down) mask |= BIT_DOWN;
        if (left) mask |= BIT_LEFT;
        if (right) mask |= BIT_RIGHT;
        if (upLeft) mask |= BIT_UP_LEFT;
        if (upRight) mask |= BIT_UP_RIGHT;
        if (downLeft) mask |= BIT_DOWN_LEFT;
        if (downRight) mask |= BIT_DOWN_RIGHT;
        return mask;
    }

    /** 将 6 个面的 8-bit 数据打包进单个 64-bit long（每面占 8 bit，零数组分配）。 */
    public static long setFaceBits(long packed, Direction face, int bits8) {
        int shift = face.get3DDataValue() * 8;
        long clearMask = ~(0xFFL << shift);
        return (packed & clearMask) | ((bits8 & 0xFFL) << shift);
    }

    /** 从 64-bit 打包值中取出指定面的 8-bit 数据。 */
    public static int getFaceBits(long packed, Direction face) {
        return (int) ((packed >>> (face.get3DDataValue() * 8)) & 0xFFL);
    }

    /**
     * COMPACT_47 四象限查表：根据当前象限对应的水平、竖直与对角连通状态选择 0..4 切片。
     * 5 态 × 4 象限可完备拼出全部 47 种 2D 连通形态。
     */
    public static int selectCompactCell(int faceMask, int quadrant) {
        boolean horiz;
        boolean vert;
        boolean diag;
        switch (quadrant) {
            case QUAD_TL -> {
                horiz = (faceMask & BIT_LEFT) != 0;
                vert = (faceMask & BIT_UP) != 0;
                diag = (faceMask & BIT_UP_LEFT) != 0;
            }
            case QUAD_TR -> {
                horiz = (faceMask & BIT_RIGHT) != 0;
                vert = (faceMask & BIT_UP) != 0;
                diag = (faceMask & BIT_UP_RIGHT) != 0;
            }
            case QUAD_BL -> {
                horiz = (faceMask & BIT_LEFT) != 0;
                vert = (faceMask & BIT_DOWN) != 0;
                diag = (faceMask & BIT_DOWN_LEFT) != 0;
            }
            case QUAD_BR -> {
                horiz = (faceMask & BIT_RIGHT) != 0;
                vert = (faceMask & BIT_DOWN) != 0;
                diag = (faceMask & BIT_DOWN_RIGHT) != 0;
            }
            default -> throw new IllegalArgumentException("Invalid quadrant: " + quadrant);
        }
        if (horiz && vert) {
            return diag ? CELL_CENTER : CELL_INNER_CORNER;
        }
        if (horiz) {
            return CELL_HORIZONTAL;
        }
        if (vert) {
            return CELL_VERTICAL;
        }
        return CELL_ISOLATED;
    }

    /**
     * VERTICAL_1D 柱连查表：沿柱体旋转轴正向（+axis 端）与负向（-axis 端）邻接判定 0..3 切片。
     */
    public static int selectVertical1DCell(boolean connectPositiveEnd, boolean connectNegativeEnd) {
        if (connectPositiveEnd && connectNegativeEnd) {
            return PILLAR_MIDDLE;
        }
        if (connectNegativeEnd) {
            return PILLAR_CAP_TOP;
        }
        if (connectPositiveEnd) {
            return PILLAR_CAP_BOTTOM;
        }
        return PILLAR_ISOLATED;
    }

    /**
     * REPEAT_2X2 世界坐标分块索引（使用 Math.floorMod 保证负坐标连续不跳变）：
     * 返回 0..3，其中 bit0 = tileU (0..1)，bit1 = tileV (0..1)。
     */
    public static int selectRepeat2x2Cell(Direction face, int x, int y, int z) {
        Direction r = rightAxis(face);
        Direction d = downAxis(face);
        int uCoord = x * r.getStepX() + y * r.getStepY() + z * r.getStepZ();
        int vCoord = x * d.getStepX() + y * d.getStepY() + z * d.getStepZ();
        int tileU = Math.floorMod(uCoord, 2);
        int tileV = Math.floorMod(vCoord, 2);
        return (tileV << 1) | tileU;
    }
}
