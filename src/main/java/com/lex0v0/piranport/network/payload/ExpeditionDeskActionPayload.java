package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ExpeditionDeskActionPayload(
        int containerId,
        Action action,
        int index,
        int value,
        ResourceLocation routeId) implements CustomPacketPayload {

    public enum Action {
        SELECT_ROUTE,
        LAUNCH,
        RECALL,
        CLAIM,
        TOGGLE_REPEAT,
        SET_WATERMARK,
        SET_ROUTE_TARGET,
        SET_OIL_OVERFLOW,
        SET_PORT_REFINERY_ROUTE,
        SET_PORT_REFINERY_OVERRIDE_SPEC,
        SET_PORT_REFINERY_OVERRIDE_TARGET,
        CLEAR_PORT_REFINERY_OVERRIDE
    }

    public static final ResourceLocation NONE_ROUTE =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "1_1");

    public static final Type<ExpeditionDeskActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "expedition_desk_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExpeditionDeskActionPayload> STREAM_CODEC =
            StreamCodec.of(ExpeditionDeskActionPayload::encode, ExpeditionDeskActionPayload::decode);

    public ExpeditionDeskActionPayload {
        routeId = routeId == null ? NONE_ROUTE : routeId;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    private static void encode(RegistryFriendlyByteBuf buf, ExpeditionDeskActionPayload p) {
        buf.writeVarInt(p.containerId);
        buf.writeEnum(p.action);
        buf.writeVarInt(p.index);
        buf.writeVarInt(p.value);
        buf.writeResourceLocation(p.routeId);
    }

    private static ExpeditionDeskActionPayload decode(RegistryFriendlyByteBuf buf) {
        return new ExpeditionDeskActionPayload(
                buf.readVarInt(),
                buf.readEnum(Action.class),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readResourceLocation());
    }
}
