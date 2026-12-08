package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 服务端向射手下发的瞬时命中确认反馈载荷：驱动准星 Hitmarker 与分层命中音效（普通/AP穿甲/击沉）。
public record RiggingHitFeedbackPayload(byte hitKind, float damage) implements CustomPacketPayload {
    public static final byte HIT_NORMAL = 0;
    public static final byte HIT_AP_PENETRATION = 1;
    public static final byte HIT_KILL = 2;
    public static final byte HIT_OVERPENETRATION = 3;

    public static final Type<RiggingHitFeedbackPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_hit_feedback"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingHitFeedbackPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingHitFeedbackPayload decode(RegistryFriendlyByteBuf buf) {
            byte kind = buf.readByte();
            float dmg = buf.readFloat();
            return new RiggingHitFeedbackPayload(kind, Float.isFinite(dmg) ? Math.max(0.0F, dmg) : 0.0F);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingHitFeedbackPayload payload) {
            buf.writeByte(payload.hitKind);
            buf.writeFloat(payload.damage);
        }
    };

    @Override
    public Type<RiggingHitFeedbackPayload> type() {
        return TYPE;
    }
}
