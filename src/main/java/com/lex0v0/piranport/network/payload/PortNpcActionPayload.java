package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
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
        SELECT_CANTEEN_SLOT,
        TROPHY_FULL_REFIT,
        CANTEEN_BUY_POINTS_TROPHY,
        ACADEMY_MERIT_BOOST,
        ACTIVATE_FLAGSHIP_BLESSING,
        TOGGLE_HARBOR_CHUNK_LOADING
    }

    public static final ResourceLocation NONE_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "none");

    public static final Type<PortNpcActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_npc_action"));

    public static final StreamCodec<FriendlyByteBuf, PortNpcActionPayload> STREAM_CODEC =
            RecordStreamCodec.ofFriendly(PortNpcActionPayload.class, 0, 128);

    public PortNpcActionPayload(int containerId, ActionType action, ResourceLocation entryId) {
        this(containerId, action, entryId, 1);
    }

    public PortNpcActionPayload {
        if (action == null) throw new IllegalArgumentException("Missing port NPC action");
        entryId = entryId == null ? NONE_ID : entryId;
        amount = Math.max(1, Math.min(64, amount));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
