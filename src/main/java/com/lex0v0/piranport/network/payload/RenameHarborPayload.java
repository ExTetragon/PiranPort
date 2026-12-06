package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端 → 服务端：修改当前打开提督府的港区自定义名称（按 Unicode 码点裁剪至 ≤24，空串恢复默认）。
public record RenameHarborPayload(int containerId, String name) implements CustomPacketPayload {
    public static final Type<RenameHarborPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rename_harbor"));

    public static final StreamCodec<FriendlyByteBuf, RenameHarborPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        buf.writeVarInt(p.containerId);
                        buf.writeUtf(p.name, 128);
                    },
                    buf -> new RenameHarborPayload(buf.readVarInt(), buf.readUtf(128)));

    public RenameHarborPayload {
        name = HarborInfrastructureMath.sanitizeHarborName(name);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
