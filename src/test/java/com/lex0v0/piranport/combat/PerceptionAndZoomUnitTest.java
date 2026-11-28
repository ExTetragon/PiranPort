package com.lex0v0.piranport.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// 0.2.9 纯领域数学与共享策略单测（SP01 / SP08）：覆盖固定档位倍率、正切 FOV、三次方灵敏度反解、DDA 区块遍历、跨水滑档与多分辨率贴边 clamp。
final class PerceptionAndZoomUnitTest {
    @Test
    void fixedZoomTierCurveCapsAtFourPointFive() {
        assertEquals(1.5, ZoomBallisticsMath.zoomMultiplier(-1), 1.0E-9);
        assertEquals(1.5, ZoomBallisticsMath.zoomMultiplier(0), 1.0E-9);
        assertEquals(2.5, ZoomBallisticsMath.zoomMultiplier(1), 1.0E-9);
        assertEquals(3.5, ZoomBallisticsMath.zoomMultiplier(2), 1.0E-9);
        assertEquals(4.5, ZoomBallisticsMath.zoomMultiplier(3), 1.0E-9);
        assertEquals(4.5, ZoomBallisticsMath.zoomMultiplier(6), 1.0E-9);
    }

    @Test
    void tangentFovStackingPreservesAngularScaleAndRespectsBounds() {
        double base = 70.0;
        double fov25 = ZoomBallisticsMath.zoomedFovDeg(base, 2.5);
        double ratio = Math.tan(Math.toRadians(base * 0.5)) / Math.tan(Math.toRadians(fov25 * 0.5));
        assertEquals(2.5, ratio, 1.0E-6);

        double sprintBase = 84.0;
        double sprintZoomed = ZoomBallisticsMath.zoomedFovDeg(sprintBase, 2.5);
        assertTrue(sprintZoomed > fov25 && sprintZoomed < sprintBase);

        assertEquals(ZoomBallisticsMath.MIN_ZOOM_FOV_DEG, ZoomBallisticsMath.zoomedFovDeg(70.0, 999.0), 1.0E-6);
        assertEquals(70.0, ZoomBallisticsMath.zoomedFovDeg(70.0, 1.0), 1.0E-6);
    }

    @Test
    void cubicSensitivityInverseMatchesVanillaTurnFactorAndClampsLowSensitivityFloor() {
        double origSens = 0.5;
        double mult = 3.5;
        double scaled = ZoomBallisticsMath.scaledSensitivity(origSens, mult);
        double d2Orig = origSens * 0.6 + 0.2;
        double d2New = scaled * 0.6 + 0.2;
        double turnRatio = (d2New * d2New * d2New) / (d2Orig * d2Orig * d2Orig);
        assertEquals(1.0 / mult, turnRatio, 1.0E-6);

        double veryLow = ZoomBallisticsMath.scaledSensitivity(0.0, 4.5);
        double d2Floor = veryLow * 0.6 + 0.2;
        assertTrue(d2Floor >= ZoomBallisticsMath.MIN_SENSITIVITY_D2 - 1.0E-9);
        assertEquals(0.2 * Math.cbrt(1.0 / 4.5), d2Floor, 1.0E-6);
    }

    @Test
    void smoothZoomEasingAdvancesReboundsMidwayAndHandlesLowFpsAndTierGlide() {
        double p = ZoomBallisticsMath.advanceZoomProgress(0.0, true, 0.09);
        assertEquals(0.5, p, 1.0E-6);
        assertEquals(0.875, ZoomBallisticsMath.easeOutCubic(p), 1.0E-6);
        assertEquals(0.0, ZoomBallisticsMath.advanceZoomProgress(p, false, 0.06), 1.0E-6);

        // 5 FPS（dt=0.2s）一帧即可按真实经过时间完成 0.18s 过渡。
        assertEquals(1.0, ZoomBallisticsMath.advanceZoomProgress(0.0, true, 0.2), 1.0E-6);

        // 满倍率按住跨水面（4.5x -> 1.5x）单帧 16ms 不会跳档，连续多帧后收敛到 1.5x。
        double mid = ZoomBallisticsMath.glideTargetMultiplier(4.5, 1.5, 0.016);
        assertTrue(mid < 4.5 && mid > 2.5, "16ms 单帧不应直接跳档，actual=" + mid);
        double cur = 4.5;
        for (int i = 0; i < 40; i++) {
            cur = ZoomBallisticsMath.glideTargetMultiplier(cur, 1.5, 0.016);
        }
        assertEquals(1.5, cur, 1.0E-3);
    }

    @Test
    void exactChunkDdaDetectsDiagonalCornerCrossingAndTruncatesBeforeUnloadedChunk() {
        // 仅加载 (0,0) 与 (1,1)，不加载 (1,0)：射线 (15.75, 15.25) -> (16.75, 16.25) 实际穿过 (1,0)，必须被判不可通。
        Set<Long> loaded = Set.of(pack(0, 0), pack(1, 1));
        assertFalse(ZoomBallisticsMath.allTraversedChunksMatch(
                15.75, 15.25, 16.75, 16.25, (cx, cz) -> loaded.contains(pack(cx, cz))));

        // 恰好斜穿区块角点 (15.5, 15.5) -> (16.5, 16.5) 时，必须同时检查 (1,0) 与 (0,1)。
        Set<Long> onlyOneCorner = Set.of(pack(0, 0), pack(1, 1), pack(1, 0));
        assertFalse(ZoomBallisticsMath.allTraversedChunksMatch(
                15.5, 15.5, 16.5, 16.5, (cx, cz) -> onlyOneCorner.contains(pack(cx, cz))));

        // 起点或终点恰在区块线上时，原版 BlockGetter.traverseBlocks 会向两端外扩进入邻块；预检必须覆盖该邻块。
        Set<Long> onlyOneZero = Set.of(pack(1, 0));
        assertFalse(ZoomBallisticsMath.allTraversedChunksMatch(
                16.0, 8.0, 20.0, 8.0, (cx, cz) -> onlyOneZero.contains(pack(cx, cz))));
        assertFalse(ZoomBallisticsMath.allTraversedChunksMatch(
                20.0, 8.0, 16.0, 8.0, (cx, cz) -> onlyOneZero.contains(pack(cx, cz))));
        Set<Long> zeroAndOne = Set.of(pack(0, 0), pack(1, 0));
        assertTrue(ZoomBallisticsMath.allTraversedChunksMatch(
                16.0, 8.0, 20.0, 8.0, (cx, cz) -> zeroAndOne.contains(pack(cx, cz))));

        Set<Long> allFour = Set.of(pack(0, 0), pack(1, 1), pack(1, 0), pack(0, 1));
        assertTrue(ZoomBallisticsMath.allTraversedChunksMatch(
                15.5, 15.5, 16.5, 16.5, (cx, cz) -> allFour.contains(pack(cx, cz))));

        // 截断射线到首个未加载区块边界（x=16 处，(8 -> 24) 恰好一半 t=0.5）。
        Set<Long> onlyZero = Set.of(pack(0, 0));
        double frac = ZoomBallisticsMath.maxLoadedSegmentFraction(
                8.0, 8.0, 24.0, 8.0, (cx, cz) -> onlyZero.contains(pack(cx, cz)));
        assertTrue(frac > 0.49 && frac < 0.501, "应截断在 x=16 边界前，actual=" + frac);
    }

    @Test
    void screenEdgeClampRespectsSafeMarginsAcrossResolutionsAndUltrawide() {
        int[][] resolutions = {{480, 270}, {854, 480}, {1920, 540}};
        double[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {2.5, -0.4}, {-0.3, 4.0}, {0, 0}};
        for (int[] res : resolutions) {
            int w = res[0], h = res[1];
            for (double[] dir : dirs) {
                var r = ZoomBallisticsMath.clampToScreenEdge(dir[0], dir[1], w, h, 18, 18, 32, 36);
                assertTrue(r.x() >= 18.0 - 1.0E-6 && r.x() <= w - 18.0 + 1.0E-6, "x out of bounds: " + r);
                assertTrue(r.y() >= 32.0 - 1.0E-6 && r.y() <= h - 36.0 + 1.0E-6, "y out of bounds: " + r);
                assertTrue(Double.isFinite(r.angleRad()));
            }
        }
    }

    @Test
    void selfOnlyVisibilityPolicyIsolatesContactsPerPlayer() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(SensorContactVisibilityPolicy.SELF_ONLY.canObserveContact(a, a, 42));
        assertFalse(SensorContactVisibilityPolicy.SELF_ONLY.canObserveContact(b, a, 42));
        assertFalse(SensorContactVisibilityPolicy.SELF_ONLY.canObserveContact(null, a, 42));
    }

    private static long pack(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xffffffffL);
    }
}
