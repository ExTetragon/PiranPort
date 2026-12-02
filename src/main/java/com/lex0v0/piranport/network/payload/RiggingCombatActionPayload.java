package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 客户端上行战斗操作意图载荷：所有冷却、弹药、限位、锁定与伤害均由服务端权威裁定，开火附带预期槽位校验。
public record RiggingCombatActionPayload(byte action, int expectedSlot) implements CustomPacketPayload {
    public static final byte ACTION_FIRE = 0;
    public static final byte ACTION_STEP_SLOT_NEXT = 1;
    public static final byte ACTION_STEP_SLOT_PREV = 2;
    public static final byte ACTION_CYCLE_SHELL = 3;
    public static final byte ACTION_TOGGLE_FIRE_MODE = 4;
    public static final byte ACTION_TOGGLE_LOCK = 5;
    public static final byte ACTION_TOGGLE_SENTRY = 6;
    public static final byte ACTION_FIRE_HOLD = 7;
    public static final byte ACTION_FIRE_FREE = 8;
    public static final byte ACTION_FIRE_FREE_HOLD = 9;
    public static final byte ACTION_TOGGLE_FC_SECONDARY = 10;
    public static final byte ACTION_TOGGLE_MISSILE_GUARD = 11;
    public static final byte ACTION_RECALL_AIRCRAFT = 12;
    public static final byte ACTION_RECALL_ALL_AIRCRAFT = 13;
    public static final byte ACTION_SELECT_SLOT_BASE = 16;
    public static final byte ACTION_SET_SHELL_BASE = 24;
    public static final byte ACTION_SET_TORPEDO_BASE = 32;
    public static final byte ACTION_SET_FIRE_MODE_BASE = 40;
    public static final byte ACTION_SET_FIGHTER_MODE_BASE = 48;

    public RiggingCombatActionPayload(byte action) {
        this(action, -1);
    }

    public static final Type<RiggingCombatActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_combat_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingCombatActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingCombatActionPayload decode(RegistryFriendlyByteBuf buf) {
            return new RiggingCombatActionPayload(buf.readByte(), buf.readVarInt());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingCombatActionPayload payload) {
            buf.writeByte(payload.action);
            buf.writeVarInt(payload.expectedSlot);
        }
    };

    public static RiggingCombatActionPayload fire() { return new RiggingCombatActionPayload(ACTION_FIRE); }
    public static RiggingCombatActionPayload fire(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_FIRE, expectedSlot); }
    public static RiggingCombatActionPayload fireHold() { return new RiggingCombatActionPayload(ACTION_FIRE_HOLD); }
    public static RiggingCombatActionPayload fireHold(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_FIRE_HOLD, expectedSlot); }
    public static RiggingCombatActionPayload fireFree() { return new RiggingCombatActionPayload(ACTION_FIRE_FREE); }
    public static RiggingCombatActionPayload fireFree(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_FIRE_FREE, expectedSlot); }
    public static RiggingCombatActionPayload fireFreeHold() { return new RiggingCombatActionPayload(ACTION_FIRE_FREE_HOLD); }
    public static RiggingCombatActionPayload fireFreeHold(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_FIRE_FREE_HOLD, expectedSlot); }
    public static RiggingCombatActionPayload stepSlotNext() { return new RiggingCombatActionPayload(ACTION_STEP_SLOT_NEXT); }
    public static RiggingCombatActionPayload stepSlotPrev() { return new RiggingCombatActionPayload(ACTION_STEP_SLOT_PREV); }
    public static RiggingCombatActionPayload cycleShell() { return new RiggingCombatActionPayload(ACTION_CYCLE_SHELL); }
    public static RiggingCombatActionPayload cycleShell(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_CYCLE_SHELL, expectedSlot); }
    public static RiggingCombatActionPayload toggleFireMode() { return new RiggingCombatActionPayload(ACTION_TOGGLE_FIRE_MODE); }
    public static RiggingCombatActionPayload toggleFireMode(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_TOGGLE_FIRE_MODE, expectedSlot); }
    public static RiggingCombatActionPayload toggleLock() { return new RiggingCombatActionPayload(ACTION_TOGGLE_LOCK); }
    public static RiggingCombatActionPayload toggleSentry() { return new RiggingCombatActionPayload(ACTION_TOGGLE_SENTRY); }
    public static RiggingCombatActionPayload toggleFireControlSecondary() { return new RiggingCombatActionPayload(ACTION_TOGGLE_FC_SECONDARY); }
    public static RiggingCombatActionPayload toggleMissileGuard() { return new RiggingCombatActionPayload(ACTION_TOGGLE_MISSILE_GUARD); }
    public static RiggingCombatActionPayload recallAircraft(int expectedSlot) { return new RiggingCombatActionPayload(ACTION_RECALL_AIRCRAFT, expectedSlot); }
    public static RiggingCombatActionPayload recallAllAircraft() { return new RiggingCombatActionPayload(ACTION_RECALL_ALL_AIRCRAFT); }
    public static RiggingCombatActionPayload selectSlot(int slot) {
        int clamped = Math.clamp(slot, 0, 5);
        return new RiggingCombatActionPayload((byte) (ACTION_SELECT_SLOT_BASE + clamped));
    }
    public static RiggingCombatActionPayload setShell(int expectedSlot, int ordinal) {
        return new RiggingCombatActionPayload((byte) (ACTION_SET_SHELL_BASE + Math.clamp(ordinal, 0, 7)), expectedSlot);
    }
    public static RiggingCombatActionPayload setTorpedo(int expectedSlot, int ordinal) {
        return new RiggingCombatActionPayload((byte) (ACTION_SET_TORPEDO_BASE + Math.clamp(ordinal, 0, 7)), expectedSlot);
    }
    public static RiggingCombatActionPayload setFireMode(int expectedSlot, int ordinal) {
        return new RiggingCombatActionPayload((byte) (ACTION_SET_FIRE_MODE_BASE + Math.clamp(ordinal, 0, 7)), expectedSlot);
    }
    public static RiggingCombatActionPayload setFighterMode(int expectedSlot, int ordinal) {
        return new RiggingCombatActionPayload((byte) (ACTION_SET_FIGHTER_MODE_BASE + Math.clamp(ordinal, 0, 7)), expectedSlot);
    }

    @Override
    public Type<RiggingCombatActionPayload> type() {
        return TYPE;
    }
}
