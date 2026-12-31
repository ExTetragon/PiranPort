package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 只提交当前窗口的目标，不接受客户端提供的库存、费用、位置或数量。
public record MachineFillPayload(int containerId, ResourceLocation target) implements CustomPacketPayload {
    public static final Type<MachineFillPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "machine_fill"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MachineFillPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MachineFillPayload::containerId,
            ResourceLocation.STREAM_CODEC, MachineFillPayload::target, MachineFillPayload::new);

    @Override public Type<MachineFillPayload> type() { return TYPE; }
}
