package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import java.util.UUID;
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
            RecordStreamCodec.ofFriendly(OpenHarborDeregisterConfirmPayload.class, 0, 128);

    public OpenHarborDeregisterConfirmPayload {
        if (harborId == null) throw new IllegalArgumentException("Missing harborId");
        harborName = harborName == null ? "" : harborName;
        ownedCount = Math.max(0, ownedCount);
        maxAllowed = Math.max(0, maxAllowed);
        boundContainers = Math.max(0, boundContainers);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
