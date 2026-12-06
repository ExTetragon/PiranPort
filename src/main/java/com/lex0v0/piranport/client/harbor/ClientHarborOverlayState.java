package com.lex0v0.piranport.client.harbor;

import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

// 客户端纯内存港区动态半径领域线框预览状态（零服务端开销，退图/切维/远离 >96 格自动清空）。
public final class ClientHarborOverlayState {
    private static @Nullable BlockPos admiraltyPos;
    private static int radius = HarborInfrastructureMath.DEFAULT_RADIUS;
    private static boolean visible;

    private ClientHarborOverlayState() {}

    public static @Nullable BlockPos admiraltyPos() {
        return admiraltyPos;
    }

    public static int radius() {
        return radius;
    }

    public static boolean isVisibleFor(@Nullable BlockPos pos) {
        return visible && pos != null && pos.equals(admiraltyPos);
    }

    public static boolean isVisible() {
        return visible && admiraltyPos != null;
    }

    public static void toggle(BlockPos pos) {
        toggle(pos, HarborInfrastructureMath.DEFAULT_RADIUS);
    }

    public static void toggle(BlockPos pos, int activeRadius) {
        if (pos == null) return;
        if (visible && pos.equals(admiraltyPos)) {
            visible = false;
        } else {
            admiraltyPos = pos.immutable();
            radius = Math.max(HarborInfrastructureMath.DEFAULT_RADIUS, activeRadius);
            visible = true;
        }
    }

    public static void updateRadiusIfVisible(@Nullable BlockPos pos, int activeRadius) {
        if (isVisibleFor(pos)) {
            radius = Math.max(HarborInfrastructureMath.DEFAULT_RADIUS, activeRadius);
        }
    }

    public static void clear() {
        admiraltyPos = null;
        radius = HarborInfrastructureMath.DEFAULT_RADIUS;
        visible = false;
    }
}
