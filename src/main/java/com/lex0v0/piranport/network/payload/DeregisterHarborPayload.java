package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端 → 服务端：用户在 ConfirmScreen 点击确认后，按 harborId 独立注销本人名下的旧提督府。
public record DeregisterHarborPayload(UUID harborId) implements CustomPacketPayload {
    public static final Type<DeregisterHarborPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "deregister_harbor"));

    public static final StreamCodec<FriendlyByteBuf, DeregisterHarborPayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, DeregisterHarborPayload::harborId, DeregisterHarborPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
