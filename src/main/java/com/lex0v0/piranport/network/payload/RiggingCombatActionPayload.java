package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端上行战斗操作意图载荷：所有冷却、弹药、限位、锁定与伤害均由服务端权威裁定。
public record RiggingCombatActionPayload(byte action) implements CustomPacketPayload {
    public static final byte ACTION_FIRE = 0;
    public static final byte ACTION_STEP_SLOT_NEXT = 1;
    public static final byte ACTION_STEP_SLOT_PREV = 2;
    public static final byte ACTION_CYCLE_SHELL = 3;
    public static final byte ACTION_TOGGLE_FIRE_MODE = 4;
    public static final byte ACTION_TOGGLE_LOCK = 5;
    public static final byte ACTION_TOGGLE_SENTRY = 6;

    public static final Type<RiggingCombatActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_combat_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingCombatActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingCombatActionPayload decode(RegistryFriendlyByteBuf buf) {
            return new RiggingCombatActionPayload(buf.readByte());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingCombatActionPayload payload) {
            buf.writeByte(payload.action);
        }
    };

    public static RiggingCombatActionPayload fire() { return new RiggingCombatActionPayload(ACTION_FIRE); }
    public static RiggingCombatActionPayload stepSlotNext() { return new RiggingCombatActionPayload(ACTION_STEP_SLOT_NEXT); }
    public static RiggingCombatActionPayload stepSlotPrev() { return new RiggingCombatActionPayload(ACTION_STEP_SLOT_PREV); }
    public static RiggingCombatActionPayload cycleShell() { return new RiggingCombatActionPayload(ACTION_CYCLE_SHELL); }
    public static RiggingCombatActionPayload toggleFireMode() { return new RiggingCombatActionPayload(ACTION_TOGGLE_FIRE_MODE); }
    public static RiggingCombatActionPayload toggleLock() { return new RiggingCombatActionPayload(ACTION_TOGGLE_LOCK); }
    public static RiggingCombatActionPayload toggleSentry() { return new RiggingCombatActionPayload(ACTION_TOGGLE_SENTRY); }

    @Override
    public Type<RiggingCombatActionPayload> type() {
        return TYPE;
    }
}
