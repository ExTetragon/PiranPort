package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端 → 服务端：港务界面动作（战利品兑换 / 委托领奖或提交 / 传召驻员 / 工程局升级），按容器会话 ID 绑定当前打开的锚点菜单。
public record PortNpcActionPayload(
        int containerId,
        ActionType action,
        ResourceLocation entryId) implements CustomPacketPayload {

    public enum ActionType {
        BUY_OFFER,
        CLAIM_COMMISSION,
        SUMMON_NPC,
        UPGRADE_ENGINEERING_NODE
    }

    public static final Type<PortNpcActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_npc_action"));

    public static final StreamCodec<FriendlyByteBuf, PortNpcActionPayload> STREAM_CODEC =
            StreamCodec.of(PortNpcActionPayload::encode, PortNpcActionPayload::decode);

    private static void encode(FriendlyByteBuf buf, PortNpcActionPayload p) {
        buf.writeVarInt(p.containerId);
        buf.writeEnum(p.action);
        buf.writeResourceLocation(p.entryId == null ? ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "none") : p.entryId);
    }

    private static PortNpcActionPayload decode(FriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        ActionType action = buf.readEnum(ActionType.class);
        ResourceLocation id = buf.readResourceLocation();
        return new PortNpcActionPayload(containerId, action, id);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
