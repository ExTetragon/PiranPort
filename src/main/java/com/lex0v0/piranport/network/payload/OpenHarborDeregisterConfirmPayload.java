package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 服务端 → 客户端：请求客户端弹出原版轻量 ConfirmScreen 确认注销指定提督府（不与落块耦合）。
public record OpenHarborDeregisterConfirmPayload(
        UUID harborId,
        String harborName,
        int ownedCount,
        int maxAllowed,
        int boundContainers,
        boolean fromRemoteMenu) implements CustomPacketPayload {

    public static final Type<OpenHarborDeregisterConfirmPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "open_harbor_deregister_confirm"));

    public static final StreamCodec<FriendlyByteBuf, OpenHarborDeregisterConfirmPayload> STREAM_CODEC =
            StreamCodec.of(OpenHarborDeregisterConfirmPayload::encode, OpenHarborDeregisterConfirmPayload::decode);

    public OpenHarborDeregisterConfirmPayload {
        harborName = harborName == null ? "" : harborName;
        ownedCount = Math.max(0, ownedCount);
        maxAllowed = Math.max(0, maxAllowed);
        boundContainers = Math.max(0, boundContainers);
    }

    private static void encode(FriendlyByteBuf buf, OpenHarborDeregisterConfirmPayload p) {
        UUIDUtil.STREAM_CODEC.encode(buf, p.harborId);
        buf.writeUtf(p.harborName, 128);
        buf.writeVarInt(p.ownedCount);
        buf.writeVarInt(p.maxAllowed);
        buf.writeVarInt(p.boundContainers);
        buf.writeBoolean(p.fromRemoteMenu);
    }

    private static OpenHarborDeregisterConfirmPayload decode(FriendlyByteBuf buf) {
        return new OpenHarborDeregisterConfirmPayload(
                UUIDUtil.STREAM_CODEC.decode(buf),
                buf.readUtf(128),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
