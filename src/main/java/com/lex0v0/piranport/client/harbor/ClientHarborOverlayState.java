package com.lex0v0.piranport.client.harbor;

import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

// 客户端纯内存港区动态半径领域线框与按需无线物流叠加层预览状态（退图/切维/远离 >96 格自动清空）。
public final class ClientHarborOverlayState {
    private static @Nullable BlockPos admiraltyPos;
    private static int radius = HarborInfrastructureMath.DEFAULT_RADIUS;
    private static boolean visible;
    private static List<HarborOverlaySyncPayload.NodeEntry> nodes = List.of();
    private static List<HarborOverlaySyncPayload.FlowEdge> edges = List.of();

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

    public static List<HarborOverlaySyncPayload.NodeEntry> nodes() {
        return nodes;
    }

    public static List<HarborOverlaySyncPayload.FlowEdge> edges() {
        return edges;
    }

    public static void applyLogisticsOverlay(HarborOverlaySyncPayload payload) {
        if (payload == null) return;
        admiraltyPos = payload.admiraltyPos().immutable();
        radius = Math.max(HarborInfrastructureMath.DEFAULT_RADIUS, payload.activeRadius());
        nodes = payload.nodes();
        edges = payload.edges();
        visible = true;
    }

    public static void clear() {
        admiraltyPos = null;
        radius = HarborInfrastructureMath.DEFAULT_RADIUS;
        visible = false;
        nodes = List.of();
        edges = List.of();
    }
}
