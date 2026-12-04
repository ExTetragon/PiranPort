package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端 → 服务端：港务界面动作（战利品兑换 / 委托领奖或提交 / 传召驻员），携带实例 UUID 与目录修订号防并发误成交。
public record PortNpcActionPayload(
        BlockPos anchorPos,
        UUID expectedInstanceUuid,
        long expectedCatalogRevision,
        ActionType action,
        ResourceLocation entryId) implements CustomPacketPayload {

    public enum ActionType {
        BUY_OFFER,
        CLAIM_COMMISSION,
        SUMMON_NPC
    }

    public static final Type<PortNpcActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_npc_action"));

    public static final StreamCodec<FriendlyByteBuf, PortNpcActionPayload> STREAM_CODEC =
            StreamCodec.of(PortNpcActionPayload::encode, PortNpcActionPayload::decode);

    private static void encode(FriendlyByteBuf buf, PortNpcActionPayload p) {
        buf.writeBlockPos(p.anchorPos);
        UUIDUtil.STREAM_CODEC.encode(buf, p.expectedInstanceUuid == null ? new UUID(0L, 0L) : p.expectedInstanceUuid);
        buf.writeVarLong(p.expectedCatalogRevision);
        buf.writeEnum(p.action);
        buf.writeResourceLocation(p.entryId == null ? ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "none") : p.entryId);
    }

    private static PortNpcActionPayload decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        UUID uuid = UUIDUtil.STREAM_CODEC.decode(buf);
        long rev = buf.readVarLong();
        ActionType action = buf.readEnum(ActionType.class);
        ResourceLocation id = buf.readResourceLocation();
        return new PortNpcActionPayload(pos, uuid, rev, action, id);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
