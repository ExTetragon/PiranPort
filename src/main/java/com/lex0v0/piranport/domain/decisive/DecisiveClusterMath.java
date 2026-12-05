package com.lex0v0.piranport.domain.decisive;

import com.lex0v0.piranport.domain.world.StructureDensityMath;
import com.lex0v0.piranport.domain.world.StructureDensityMath.EffectiveGrid;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

// 主岛网格换算与伴生副岛坐标。
public final class DecisiveClusterMath {
    public static final int DEFAULT_MAIN_SPACING = 76;
    public static final int DEFAULT_MAIN_SEPARATION = 36;
    public static final int DEFAULT_MAIN_SALT = 914728301;
    public static final int DEFAULT_RING_MIN_CHUNKS = 8;
    public static final int DEFAULT_RING_MAX_CHUNKS = 11;
    public static final double MIN_DENSITY = 0.25;
    public static final double MAX_DENSITY = 2.0;
    public static final double MIN_PAIRWISE_ANGLE_DEG = 90.0;
    /** 决战主岛四防波堤炮台基座距主岛中轴偏移。 */
    public static final int MAIN_TURRET_RING_OFFSET = 27;
    /** 海域共鸣核心相对 5×5 浮台甲板的悬空净空格数（1 格）。 */
    public static final int SEA_CAMPAIGN_CORE_HOVER_GAP = 1;
    /** 深渊共鸣核心相对 11×11 决战主岛广场甲板的悬空净空格数（2 格）。 */
    public static final int MAIN_CORE_HOVER_GAP = 2;

    private static final double MAX_ANGLE_JITTER_DEG = 8.0;
    private static final double ROUNDING_MARGIN = Math.sqrt(0.5);
    private static final List<String> COMPASS_DIRECTIONS = List.of("n", "ne", "e", "se", "s", "sw", "w", "nw");

    public record SubIslandAnchor(DecisiveSubNodeType nodeType, int chunkX, int chunkZ, long clusterKey) {}

    private DecisiveClusterMath() {}

    public static long packClusterKey(int mainChunkX, int mainChunkZ) {
        return (mainChunkX & 0xFFFFFFFFL) | ((long) mainChunkZ << 32);
    }

    /** 由悬空深渊共鸣核心 Y 反推防波堤炮台基座顶面 Y（恒锁 seaLevel + 2，与核心离地净空彻底解耦）。 */
    public static int turretMountYFromCoreY(int coreY) {
        return coreY - MAIN_CORE_HOVER_GAP + 1;
    }

    public static int unpackMainChunkX(long clusterKey) {
        return (int) clusterKey;
    }

    public static int unpackMainChunkZ(long clusterKey) {
        return (int) (clusterKey >>> 32);
    }

    public static EffectiveGrid effectiveMainGrid(int baseSpacing, int baseSeparation, double density) {
        double effectiveDensity = StructureDensityMath.isDensityEnabled(density)
                ? Math.clamp(density, MIN_DENSITY, MAX_DENSITY) : 0.0;
        return StructureDensityMath.computeEffectiveGrid(baseSpacing, baseSeparation, effectiveDensity);
    }

    public static List<SubIslandAnchor> computeSubIslandChunks(long worldSeed, int mainChunkX, int mainChunkZ,
                                                               int ringMinChunks, int ringMaxChunks) {
        if (ringMinChunks < 1 || ringMaxChunks < ringMinChunks) {
            throw new IllegalArgumentException("Invalid decisive sub-island ring");
        }
        long clusterKey = packClusterKey(mainChunkX, mainChunkZ);
        var random = new SplittableRandom(worldSeed ^ Long.rotateLeft(clusterKey, 17));
        double rotationDeg = random.nextDouble(360.0);

        // 为坐标取整预留半格对角线，窄环则从半径中点取样。
        double margin = Math.min(ROUNDING_MARGIN, (ringMaxChunks - ringMinChunks) / 2.0);
        double innerRadius = ringMinChunks + margin;
        double radialSpan = ringMaxChunks - margin - innerRadius;
        var nodes = DecisiveSubNodeType.values();
        int[] offsetX = new int[nodes.length];
        int[] offsetZ = new int[nodes.length];
        boolean validLayout = true;
        for (int i = 0; i < nodes.length; i++) {
            double angle = Math.toRadians(rotationDeg + nodes[i].baseAngleDeg()
                    + random.nextDouble(-MAX_ANGLE_JITTER_DEG, MAX_ANGLE_JITTER_DEG));
            double radius = innerRadius + random.nextDouble() * radialSpan;
            offsetX[i] = (int) Math.round(Math.cos(angle) * radius);
            offsetZ[i] = (int) Math.round(Math.sin(angle) * radius);
            double roundedRadius = Math.hypot(offsetX[i], offsetZ[i]);
            validLayout &= roundedRadius >= ringMinChunks && roundedRadius <= ringMaxChunks;
            for (int j = 0; j < i; j++) {
                long dotProduct = (long) offsetX[i] * offsetX[j] + (long) offsetZ[i] * offsetZ[j];
                validLayout &= dotProduct <= 0;
            }
        }
        if (!validLayout) {
            // 窄环取整失效时使用三个正交轴向落点。
            int[] axisX = {ringMinChunks, 0, -ringMinChunks, 0};
            int[] axisZ = {0, ringMinChunks, 0, -ringMinChunks};
            int firstAxis = (int) Math.round(rotationDeg / 90.0);
            for (int i = 0; i < nodes.length; i++) {
                int axis = (firstAxis + i) % axisX.length;
                offsetX[i] = axisX[axis];
                offsetZ[i] = axisZ[axis];
            }
        }
        var anchors = new ArrayList<SubIslandAnchor>(nodes.length);
        for (int i = 0; i < nodes.length; i++) {
            anchors.add(new SubIslandAnchor(nodes[i], mainChunkX + offsetX[i], mainChunkZ + offsetZ[i], clusterKey));
        }
        return List.copyOf(anchors);
    }

    public static Optional<SubIslandAnchor> matchSubIsland(long worldSeed, int mainChunkX, int mainChunkZ,
                                                          int candidateChunkX, int candidateChunkZ,
                                                          int ringMinChunks, int ringMaxChunks) {
        for (var anchor : computeSubIslandChunks(worldSeed, mainChunkX, mainChunkZ, ringMinChunks, ringMaxChunks)) {
            if (anchor.chunkX() == candidateChunkX && anchor.chunkZ() == candidateChunkZ) {
                return Optional.of(anchor);
            }
        }
        return Optional.empty();
    }

    public static String compassKey(int dxBlocks, int dzBlocks) {
        double bearing = Math.toDegrees(Math.atan2(dxBlocks, 0.0 - dzBlocks));
        int sector = Math.floorMod((int) Math.round(bearing / 45.0), COMPASS_DIRECTIONS.size());
        return "compass.piranport." + COMPASS_DIRECTIONS.get(sector);
    }

    public static double horizontalDistanceBlocks(int dxBlocks, int dzBlocks) {
        return Math.hypot(dxBlocks, dzBlocks);
    }
}
