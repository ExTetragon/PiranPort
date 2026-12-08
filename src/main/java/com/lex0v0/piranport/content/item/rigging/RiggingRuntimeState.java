package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.mojang.serialization.Codec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

// CL18：绑定至单枚舰装核心的持久化运行状态（潜艇独立潜航预算、末次更新刻、退变身截断血量存返）。
public record RiggingRuntimeState(
        int diveTicksRemaining,
        long diveLastUpdateTick,
        float savedTruncatedHealthBonus) {
    public static final int UNINITIALIZED_DIVE_TICKS = -1;
    public static final float UNSET_TRUNCATED_BONUS = -1.0F;
    public static final RiggingRuntimeState DEFAULT =
            new RiggingRuntimeState(UNINITIALIZED_DIVE_TICKS, 0L, UNSET_TRUNCATED_BONUS);

    public static final Codec<RiggingRuntimeState> CODEC = RecordCodec.builder(RiggingRuntimeState.class)
            .defaultValue("diveTicksRemaining", UNINITIALIZED_DIVE_TICKS)
            .defaultValue("diveLastUpdateTick", 0L)
            .defaultValue("savedTruncatedHealthBonus", UNSET_TRUNCATED_BONUS)
            .build();

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingRuntimeState> STREAM_CODEC =
            RecordStreamCodec.of(RiggingRuntimeState.class);

    public RiggingRuntimeState {
        diveTicksRemaining = diveTicksRemaining < 0 ? UNINITIALIZED_DIVE_TICKS : diveTicksRemaining;
        diveLastUpdateTick = Math.max(0L, diveLastUpdateTick);
        savedTruncatedHealthBonus = Float.isFinite(savedTruncatedHealthBonus) && savedTruncatedHealthBonus >= 0.0F
                ? savedTruncatedHealthBonus : UNSET_TRUNCATED_BONUS;
    }

    public boolean isDefault() {
        return diveTicksRemaining == UNINITIALIZED_DIVE_TICKS
                && diveLastUpdateTick == 0L
                && savedTruncatedHealthBonus < 0.0F;
    }

    public RiggingRuntimeState withDiveTicksRemaining(int ticks) {
        return new RiggingRuntimeState(ticks, diveLastUpdateTick, savedTruncatedHealthBonus);
    }

    public RiggingRuntimeState withDiveLastUpdateTick(long tick) {
        return new RiggingRuntimeState(diveTicksRemaining, tick, savedTruncatedHealthBonus);
    }

    public RiggingRuntimeState withDiveState(int ticks, long tick) {
        return new RiggingRuntimeState(ticks, tick, savedTruncatedHealthBonus);
    }

    public RiggingRuntimeState withSavedTruncatedHealthBonus(float bonus) {
        return new RiggingRuntimeState(diveTicksRemaining, diveLastUpdateTick, bonus);
    }
}
