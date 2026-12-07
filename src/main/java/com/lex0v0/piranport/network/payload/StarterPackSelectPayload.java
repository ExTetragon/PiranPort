package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;

// 客户端 → 服务端：初始舰礼包选舰确认载荷。
public record StarterPackSelectPayload(InteractionHand hand, String optionId) implements CustomPacketPayload {
    public static final Type<StarterPackSelectPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "starter_pack_select"));

    public static final StreamCodec<FriendlyByteBuf, StarterPackSelectPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeEnum(p.hand == null ? InteractionHand.MAIN_HAND : p.hand);
                buf.writeUtf(p.optionId == null ? "" : p.optionId, 64);
            },
            buf -> new StarterPackSelectPayload(
                    RecordStreamCodec.readBoundedEnum(buf, InteractionHand.class),
                    buf.readUtf(64)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
