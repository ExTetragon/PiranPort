package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 舰装界面上行操作载荷：承载切页、换核确认、虚拟核心槽装卸与油箱容器转移。
public record RiggingMenuActionPayload(int containerId, byte action, int slotId, int revision, boolean flag)
        implements CustomPacketPayload {
    public static final byte ACTION_SET_TAB = 0;
    public static final byte ACTION_ACK_CORE_REVISION = 1;
    public static final byte ACTION_CORE_SWAP_CARRIED = 2;
    public static final byte ACTION_CORE_EQUIP_MENU_SLOT = 3;
    public static final byte ACTION_CORE_EXTRACT = 4;
    public static final byte ACTION_FUEL_TRANSFER = 5;
    public static final byte ACTION_SET_TRANSFORM = 6;
    public static final byte ACTION_TOGGLE_MISSILE_GUARD = 7;

    public static final Type<RiggingMenuActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_menu_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingMenuActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingMenuActionPayload decode(RegistryFriendlyByteBuf buf) {
            return new RiggingMenuActionPayload(buf.readVarInt(), buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingMenuActionPayload payload) {
            buf.writeVarInt(payload.containerId);
            buf.writeByte(payload.action);
            buf.writeVarInt(payload.slotId);
            buf.writeVarInt(payload.revision);
            buf.writeBoolean(payload.flag);
        }
    };

    public static RiggingMenuActionPayload setTab(int containerId, byte tab) {
        return new RiggingMenuActionPayload(containerId, ACTION_SET_TAB, tab, 0, false);
    }

    public static RiggingMenuActionPayload ackCoreRevision(int containerId, int revision) {
        return new RiggingMenuActionPayload(containerId, ACTION_ACK_CORE_REVISION, 0, revision, false);
    }

    public static RiggingMenuActionPayload swapCoreWithCarried(int containerId, int expectedRevision) {
        return new RiggingMenuActionPayload(containerId, ACTION_CORE_SWAP_CARRIED, 0, expectedRevision, false);
    }

    public static RiggingMenuActionPayload equipCoreFromMenuSlot(int containerId, int menuSlotId, int expectedRevision) {
        return new RiggingMenuActionPayload(containerId, ACTION_CORE_EQUIP_MENU_SLOT, menuSlotId, expectedRevision, false);
    }

    public static RiggingMenuActionPayload extractCore(int containerId, int expectedRevision) {
        return new RiggingMenuActionPayload(containerId, ACTION_CORE_EXTRACT, 0, expectedRevision, false);
    }

    public static RiggingMenuActionPayload fuelTransfer(int containerId, boolean inject, int expectedRevision) {
        return new RiggingMenuActionPayload(containerId, ACTION_FUEL_TRANSFER, 0, expectedRevision, inject);
    }

    public static RiggingMenuActionPayload setTransform(int containerId, boolean wantTransformed, int expectedRevision) {
        return new RiggingMenuActionPayload(containerId, ACTION_SET_TRANSFORM, 0, expectedRevision, wantTransformed);
    }

    public static RiggingMenuActionPayload toggleMissileGuard(int containerId, int expectedRevision) {
        return new RiggingMenuActionPayload(containerId, ACTION_TOGGLE_MISSILE_GUARD, 0, expectedRevision, false);
    }

    @Override
    public Type<RiggingMenuActionPayload> type() {
        return TYPE;
    }
}
