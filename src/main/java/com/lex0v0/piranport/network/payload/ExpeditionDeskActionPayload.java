package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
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
        TRANSFER_FUEL,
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
            RecordStreamCodec.of(ExpeditionDeskActionPayload.class, 0, 128);

    public ExpeditionDeskActionPayload {
        if (action == null) throw new IllegalArgumentException("Missing expedition desk action");
        routeId = routeId == null ? NONE_ROUTE : routeId;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
