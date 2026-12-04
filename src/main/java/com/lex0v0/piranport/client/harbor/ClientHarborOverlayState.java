package com.lex0v0.piranport.client.harbor;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

// 客户端纯内存港区 25×25×25 领域线框预览状态（零服务端开销、零网络包，退图/切维自动清空）。
public final class ClientHarborOverlayState {
    private static @Nullable BlockPos admiraltyPos;
    private static boolean visible;

    private ClientHarborOverlayState() {}

    public static @Nullable BlockPos admiraltyPos() {
        return admiraltyPos;
    }

    public static boolean isVisibleFor(@Nullable BlockPos pos) {
        return visible && pos != null && pos.equals(admiraltyPos);
    }

    public static boolean isVisible() {
        return visible && admiraltyPos != null;
    }

    public static void toggle(BlockPos pos) {
        if (pos == null) return;
        if (visible && pos.equals(admiraltyPos)) {
            visible = false;
        } else {
            admiraltyPos = pos.immutable();
            visible = true;
        }
    }

    public static void clear() {
        admiraltyPos = null;
        visible = false;
    }
}
