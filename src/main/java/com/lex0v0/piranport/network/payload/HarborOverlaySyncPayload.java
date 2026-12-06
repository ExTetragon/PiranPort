package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import java.util.ArrayList;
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

    public record NodeEntry(int nodeId, BlockPos pos, byte status) {}
    public record FlowEdge(BlockPos fromPos, BlockPos toPos, byte colorKind) {}

    public static final Type<HarborOverlaySyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "harbor_overlay_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HarborOverlaySyncPayload> STREAM_CODEC =
            StreamCodec.of(HarborOverlaySyncPayload::encode, HarborOverlaySyncPayload::decode);

    public HarborOverlaySyncPayload {
        admiraltyPos = admiraltyPos.immutable();
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    private static void encode(RegistryFriendlyByteBuf buf, HarborOverlaySyncPayload p) {
        buf.writeUUID(p.harborId);
        buf.writeBlockPos(p.admiraltyPos);
        buf.writeVarInt(p.activeRadius);
        int nn = Math.min(p.nodes.size(), MAX_NODES);
        buf.writeVarInt(nn);
        for (int i = 0; i < nn; i++) {
            NodeEntry n = p.nodes.get(i);
            buf.writeVarInt(n.nodeId());
            buf.writeBlockPos(n.pos());
            buf.writeByte(n.status());
        }
        int ne = Math.min(p.edges.size(), MAX_EDGES);
        buf.writeVarInt(ne);
        for (int i = 0; i < ne; i++) {
            FlowEdge e = p.edges.get(i);
            buf.writeBlockPos(e.fromPos());
            buf.writeBlockPos(e.toPos());
            buf.writeByte(e.colorKind());
        }
    }

    private static HarborOverlaySyncPayload decode(RegistryFriendlyByteBuf buf) {
        UUID harborId = buf.readUUID();
        BlockPos admPos = buf.readBlockPos();
        int radius = Math.clamp(buf.readVarInt(), 1, 64);
        int nn = buf.readVarInt();
        if (nn < 0 || nn > MAX_NODES) throw new IllegalArgumentException("Invalid overlay nodes: " + nn);
        List<NodeEntry> nodes = new ArrayList<>(nn);
        for (int i = 0; i < nn; i++) {
            nodes.add(new NodeEntry(buf.readVarInt(), buf.readBlockPos(), buf.readByte()));
        }
        int ne = buf.readVarInt();
        if (ne < 0 || ne > MAX_EDGES) throw new IllegalArgumentException("Invalid overlay edges: " + ne);
        List<FlowEdge> edges = new ArrayList<>(ne);
        for (int i = 0; i < ne; i++) {
            edges.add(new FlowEdge(buf.readBlockPos(), buf.readBlockPos(), buf.readByte()));
        }
        return new HarborOverlaySyncPayload(harborId, admPos, radius, nodes, edges);
    }
}
