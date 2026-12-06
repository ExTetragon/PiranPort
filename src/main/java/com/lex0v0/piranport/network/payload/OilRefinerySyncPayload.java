package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record OilRefinerySyncPayload(
        BlockPos pos,
        int crudeMb,
        int fuelMb,
        int progress,
        boolean harborOnline,
        int overflowNodeId,
        List<NodeSummary> fluidNodes) implements CustomPacketPayload {

    private static final int MAX_NODES = 64;

    public static final Type<OilRefinerySyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "oil_refinery_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OilRefinerySyncPayload> STREAM_CODEC =
            StreamCodec.of(OilRefinerySyncPayload::encode, OilRefinerySyncPayload::decode);

    public OilRefinerySyncPayload {
        pos = pos.immutable();
        fluidNodes = fluidNodes == null ? List.of() : List.copyOf(fluidNodes);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    private static void encode(RegistryFriendlyByteBuf buf, OilRefinerySyncPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.crudeMb);
        buf.writeVarInt(p.fuelMb);
        buf.writeVarInt(p.progress);
        buf.writeBoolean(p.harborOnline);
        buf.writeVarInt(p.overflowNodeId);
        buf.writeVarInt(p.fluidNodes.size());
        for (NodeSummary n : p.fluidNodes) {
            buf.writeVarInt(n.nodeId());
            buf.writeUtf(n.label(), 32);
            buf.writeByte(n.kindOrdinal());
            buf.writeByte(n.status());
        }
    }

    private static OilRefinerySyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int crude = buf.readVarInt();
        int fuel = buf.readVarInt();
        int prog = buf.readVarInt();
        boolean online = buf.readBoolean();
        int overflow = buf.readVarInt();
        int nn = buf.readVarInt();
        if (nn < 0 || nn > MAX_NODES) throw new IllegalArgumentException("Invalid fluid nodes: " + nn);
        List<NodeSummary> list = new ArrayList<>(nn);
        for (int i = 0; i < nn; i++) {
            list.add(new NodeSummary(buf.readVarInt(), buf.readUtf(32), buf.readByte(), buf.readByte()));
        }
        return new OilRefinerySyncPayload(pos, crude, fuel, prog, online, overflow, list);
    }
}
