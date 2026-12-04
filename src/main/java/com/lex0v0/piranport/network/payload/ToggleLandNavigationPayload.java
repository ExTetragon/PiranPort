package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端 → 服务端：Tab 战术轮盘一键开关「旱地行舟」（服务端校验当前核心已装配 land_navigation 后即时切换并同步）。
public record ToggleLandNavigationPayload() implements CustomPacketPayload {
    public static final ToggleLandNavigationPayload INSTANCE = new ToggleLandNavigationPayload();

    public static final Type<ToggleLandNavigationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "toggle_land_navigation"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ToggleLandNavigationPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<ToggleLandNavigationPayload> type() {
        return TYPE;
    }
}
