
package com.lex0v0.piranport.rigging.npc;

import com.lex0v0.piranport.domain.npc.CanteenMath;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

// 港区已绑定餐厅的只读摘要，加载状态仅用于运行时同步。
public record CanteenSlotSnapshot(BlockPos pos, String activeCuisineId, int activeCuisineXp, int supplyPoints,
                                 boolean loaded) {
    public static final StreamCodec<FriendlyByteBuf, CanteenSlotSnapshot> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CanteenSlotSnapshot::pos,
            ByteBufCodecs.STRING_UTF8, CanteenSlotSnapshot::activeCuisineId,
            ByteBufCodecs.VAR_INT, CanteenSlotSnapshot::activeCuisineXp,
            ByteBufCodecs.VAR_INT, CanteenSlotSnapshot::supplyPoints,
            ByteBufCodecs.BOOL, CanteenSlotSnapshot::loaded,
            CanteenSlotSnapshot::new);

    public CanteenSlotSnapshot {
        pos = pos.immutable();
        if (activeCuisineId == null || activeCuisineId.isEmpty()) activeCuisineId = CanteenMath.DEFAULT_CUISINE_ID;
        activeCuisineXp = Math.max(0, activeCuisineXp);
        supplyPoints = Math.max(0, supplyPoints);
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Pos", pos.asLong());
        tag.putString("ActiveCuisineId", activeCuisineId);
        tag.putInt("ActiveCuisineXp", activeCuisineXp);
        tag.putInt("SupplyPoints", supplyPoints);
        return tag;
    }

    public static CanteenSlotSnapshot fromTag(CompoundTag tag) {
        return new CanteenSlotSnapshot(BlockPos.of(tag.getLong("Pos")), tag.getString("ActiveCuisineId"),
                tag.getInt("ActiveCuisineXp"), tag.getInt("SupplyPoints"), false);
    }

    public CanteenSlotSnapshot withLoaded(boolean loaded) {
        return new CanteenSlotSnapshot(pos, activeCuisineId, activeCuisineXp, supplyPoints, loaded);
    }

    public CanteenSlotSnapshot withStats(String cuisineId, int xp, int points) {
        return new CanteenSlotSnapshot(pos, cuisineId, xp, points, loaded);
    }
}
