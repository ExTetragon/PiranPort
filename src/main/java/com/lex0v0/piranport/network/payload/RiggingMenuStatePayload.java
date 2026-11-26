package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 舰装界面下行控制态载荷：同步核心世代号、页签、策略锁掩码与轻量摘要，绝不携带 64 格大核心 NBT。
public record RiggingMenuStatePayload(
        int containerId,
        int coreRevision,
        boolean awaitingCoreAck,
        byte activeTab,
        boolean canReplaceOrExtractCore,
        byte regionWritableMask,
        boolean canDrainFuel,
        PlayerRiggingSummary.SelfSummary summary) implements CustomPacketPayload {
    public static final Type<RiggingMenuStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_menu_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingMenuStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingMenuStatePayload decode(RegistryFriendlyByteBuf buf) {
            int containerId = buf.readVarInt();
            int coreRevision = buf.readVarInt();
            boolean awaitingAck = buf.readBoolean();
            byte activeTab = buf.readByte();
            boolean canModifyCore = buf.readBoolean();
            byte regionMask = buf.readByte();
            boolean canDrain = buf.readBoolean();
            var summary = RiggingSelfSyncPayload.STREAM_CODEC.decode(buf).summary();
            return new RiggingMenuStatePayload(containerId, coreRevision, awaitingAck, activeTab,
                    canModifyCore, regionMask, canDrain, summary);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingMenuStatePayload payload) {
            buf.writeVarInt(payload.containerId);
            buf.writeVarInt(payload.coreRevision);
            buf.writeBoolean(payload.awaitingCoreAck);
            buf.writeByte(payload.activeTab);
            buf.writeBoolean(payload.canReplaceOrExtractCore);
            buf.writeByte(payload.regionWritableMask);
            buf.writeBoolean(payload.canDrainFuel);
            RiggingSelfSyncPayload.STREAM_CODEC.encode(buf, new RiggingSelfSyncPayload(payload.summary));
        }
    };

    @Override
    public Type<RiggingMenuStatePayload> type() {
        return TYPE;
    }
}
