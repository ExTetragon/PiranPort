package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 舰娘变身、射控与潜艇六向潜航输入显式上行载荷：防同 tick 重复按键导致状态意外翻转。
public record RiggingTransformActionPayload(byte action, byte param) implements CustomPacketPayload {
    public static final byte ACTION_ENTER_TRANSFORM = 0;
    public static final byte ACTION_EXIT_TRANSFORM = 1;
    public static final byte ACTION_ENTER_FIRE_CONTROL = 2;
    public static final byte ACTION_EXIT_FIRE_CONTROL = 3;
    public static final byte ACTION_SURFACE_SPRINT_ON = 4;
    public static final byte ACTION_SURFACE_SPRINT_OFF = 5;
    public static final byte ACTION_SUBMARINE_INPUT = 6;
    public static final byte ACTION_TRANSFORM_AND_FIRE_CONTROL = 7;

    public RiggingTransformActionPayload(byte action) {
        this(action, (byte) 0);
    }

    public static final Type<RiggingTransformActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_transform_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingTransformActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingTransformActionPayload decode(RegistryFriendlyByteBuf buf) {
            return new RiggingTransformActionPayload(buf.readByte(), buf.readByte());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingTransformActionPayload payload) {
            buf.writeByte(payload.action);
            buf.writeByte(payload.param);
        }
    };

    public static RiggingTransformActionPayload enterTransform() {
        return new RiggingTransformActionPayload(ACTION_ENTER_TRANSFORM, (byte) 0);
    }

    public static RiggingTransformActionPayload exitTransform() {
        return new RiggingTransformActionPayload(ACTION_EXIT_TRANSFORM, (byte) 0);
    }

    public static RiggingTransformActionPayload enterFireControl() {
        return new RiggingTransformActionPayload(ACTION_ENTER_FIRE_CONTROL, (byte) 0);
    }

    public static RiggingTransformActionPayload exitFireControl() {
        return new RiggingTransformActionPayload(ACTION_EXIT_FIRE_CONTROL, (byte) 0);
    }

    public static RiggingTransformActionPayload surfaceSprint(boolean active) {
        return new RiggingTransformActionPayload(active ? ACTION_SURFACE_SPRINT_ON : ACTION_SURFACE_SPRINT_OFF, (byte) 0);
    }

    public static RiggingTransformActionPayload submarineInput(byte mask) {
        return new RiggingTransformActionPayload(ACTION_SUBMARINE_INPUT, mask);
    }

    public static RiggingTransformActionPayload transformAndFireControl() {
        return new RiggingTransformActionPayload(ACTION_TRANSFORM_AND_FIRE_CONTROL, (byte) 0);
    }

    @Override
    public Type<RiggingTransformActionPayload> type() {
        return TYPE;
    }
}
