package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 港区无线物流按需单播叠加层：同步已绑定外部容器状态与轻量流向连线（零常驻全服广播）。
public record HarborOverlaySyncPayload(
        UUID harborId,
        BlockPos admiraltyPos,
        int activeRadius,
        List<NodeEntry> nodes,
        List<FlowEdge> edges) implements CustomPacketPayload {

    public static final byte STATUS_OK = 0;
    public static final byte STATUS_OFFLINE = 1;
    public static final byte STATUS_OOR = 2;

    public static final byte COLOR_CRUDE = 0;
    public static final byte COLOR_FUEL = 1;
    public static final byte COLOR_ITEM = 2;
    public static final byte COLOR_OVERRIDE = 3;

    private static final int MAX_NODES = 64;
    private static final int MAX_EDGES = 256;

    public record NodeEntry(int nodeId, BlockPos pos, byte status) {
        public NodeEntry {
            if (pos == null) throw new IllegalArgumentException("Missing overlay node pos");
            pos = pos.immutable();
        }
    }

    public record FlowEdge(BlockPos fromPos, BlockPos toPos, byte colorKind) {
        public FlowEdge {
            if (fromPos == null || toPos == null) throw new IllegalArgumentException("Missing overlay edge pos");
            fromPos = fromPos.immutable();
            toPos = toPos.immutable();
        }
    }

    public static final Type<HarborOverlaySyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "harbor_overlay_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HarborOverlaySyncPayload> STREAM_CODEC =
            RecordStreamCodec.of(HarborOverlaySyncPayload.class, MAX_EDGES, 32).map(
                    p -> {
                        if (p.nodes.size() > MAX_NODES) {
                            throw new IllegalArgumentException("Invalid overlay nodes: " + p.nodes.size());
                        }
                        return p;
                    },
                    p -> p.nodes.size() <= MAX_NODES && p.edges.size() <= MAX_EDGES ? p
                            : new HarborOverlaySyncPayload(p.harborId, p.admiraltyPos, p.activeRadius,
                                    p.nodes.size() > MAX_NODES ? p.nodes.subList(0, MAX_NODES) : p.nodes,
                                    p.edges.size() > MAX_EDGES ? p.edges.subList(0, MAX_EDGES) : p.edges));

    public HarborOverlaySyncPayload {
        if (harborId == null || admiraltyPos == null) {
            throw new IllegalArgumentException("Missing harbor overlay header");
        }
        admiraltyPos = admiraltyPos.immutable();
        activeRadius = Math.clamp(activeRadius, 1, 64);
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
