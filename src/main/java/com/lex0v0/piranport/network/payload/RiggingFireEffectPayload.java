package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 服务端下行开火视听广播：驱动客户端对应槽位后坐力动画与多管炮焰粒子。
public record RiggingFireEffectPayload(
        int shooterEntityId,
        int slotIndex,
        int barrels,
        double muzzleX,
        double muzzleY,
        double muzzleZ,
        boolean depthCharge) implements CustomPacketPayload {

    public static final Type<RiggingFireEffectPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_fire_effect"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingFireEffectPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingFireEffectPayload decode(RegistryFriendlyByteBuf buf) {
            return new RiggingFireEffectPayload(
                    buf.readVarInt(),
                    buf.readByte(),
                    buf.readByte(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingFireEffectPayload payload) {
            buf.writeVarInt(payload.shooterEntityId);
            buf.writeByte(payload.slotIndex);
            buf.writeByte(payload.barrels);
            buf.writeDouble(payload.muzzleX);
            buf.writeDouble(payload.muzzleY);
            buf.writeDouble(payload.muzzleZ);
            buf.writeBoolean(payload.depthCharge);
        }
    };

    @Override
    public Type<RiggingFireEffectPayload> type() {
        return TYPE;
    }
}
