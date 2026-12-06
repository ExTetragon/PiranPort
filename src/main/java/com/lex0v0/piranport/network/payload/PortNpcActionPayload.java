package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端 → 服务端：全港区通用动作包（含 amount 字段单包支撑批量食材入库/批量点菜），严格绑定当前打开容器会话 ID。
public record PortNpcActionPayload(
        int containerId,
        ActionType action,
        ResourceLocation entryId,
        int amount) implements CustomPacketPayload {

    public enum ActionType {
        BUY_OFFER,
        CLAIM_COMMISSION,
        SUMMON_NPC,
        UPGRADE_ENGINEERING_NODE,
        SWITCH_FACILITY,
        SET_SECRETARY,
        CLEAR_SECRETARY,
        UNLOCK_BRIEFING,
        SELECT_CUISINE,
        CANTEEN_DEPOSIT_INGREDIENT,
        CANTEEN_ORDER_DISH,
        ACADEMY_START_TRAINING,
        ACADEMY_XP_BOOST,
        ACADEMY_TOGGLE_EQUIP,
        ACADEMY_DRILL,
        UPGRADE_HARBOR,
        ADJUST_HARBOR_RADIUS,
        DEREGISTER_HARBOR,
        SELECT_CANTEEN_SLOT
    }

    public static final ResourceLocation NONE_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "none");

    public static final Type<PortNpcActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_npc_action"));

    public static final StreamCodec<FriendlyByteBuf, PortNpcActionPayload> STREAM_CODEC =
            StreamCodec.of(PortNpcActionPayload::encode, PortNpcActionPayload::decode);

    public PortNpcActionPayload(int containerId, ActionType action, ResourceLocation entryId) {
        this(containerId, action, entryId, 1);
    }

    public PortNpcActionPayload {
        entryId = entryId == null ? NONE_ID : entryId;
        amount = Math.max(1, Math.min(64, amount));
    }

    private static void encode(FriendlyByteBuf buf, PortNpcActionPayload p) {
        buf.writeVarInt(p.containerId);
        buf.writeEnum(p.action);
        buf.writeResourceLocation(p.entryId == null ? NONE_ID : p.entryId);
        buf.writeVarInt(p.amount);
    }

    private static PortNpcActionPayload decode(FriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        ActionType action = buf.readEnum(ActionType.class);
        ResourceLocation id = buf.readResourceLocation();
        int amount = Math.max(1, Math.min(64, buf.readVarInt()));
        return new PortNpcActionPayload(containerId, action, id, amount);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
