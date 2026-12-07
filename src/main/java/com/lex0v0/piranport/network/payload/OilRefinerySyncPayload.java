package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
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
            RecordStreamCodec.of(OilRefinerySyncPayload.class, MAX_NODES, 32);

    public OilRefinerySyncPayload {
        if (pos == null) throw new IllegalArgumentException("Missing oil refinery pos");
        pos = pos.immutable();
        fluidNodes = fluidNodes == null ? List.of() : List.copyOf(fluidNodes);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
