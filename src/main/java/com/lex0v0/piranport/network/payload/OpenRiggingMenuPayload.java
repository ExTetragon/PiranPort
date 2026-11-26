package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端快捷键请求打开当前玩家舰装界面，携带会话内上次使用的页签序号。
public record OpenRiggingMenuPayload(byte preferredTab) implements CustomPacketPayload {
    public static final Type<OpenRiggingMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "open_rigging_menu"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenRiggingMenuPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OpenRiggingMenuPayload decode(RegistryFriendlyByteBuf buf) {
            return new OpenRiggingMenuPayload(buf.readByte());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, OpenRiggingMenuPayload payload) {
            buf.writeByte(payload.preferredTab);
        }
    };

    @Override
    public Type<OpenRiggingMenuPayload> type() {
        return TYPE;
    }
}
