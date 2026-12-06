
package com.lex0v0.piranport.content.item.harbor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

// 餐厅搬迁时随物品携带的独立菜系经验与储备点。
public record CanteenStorageData(String activeCuisineId, Map<String, Integer> cuisineXp, int supplyPoints) {
    public static final Codec<CanteenStorageData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("active_cuisine_id").forGetter(CanteenStorageData::activeCuisineId),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("cuisine_xp").forGetter(CanteenStorageData::cuisineXp),
            Codec.INT.fieldOf("supply_points").forGetter(CanteenStorageData::supplyPoints)
    ).apply(instance, CanteenStorageData::new));

    public static final StreamCodec<FriendlyByteBuf, CanteenStorageData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, CanteenStorageData::activeCuisineId,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
            CanteenStorageData::cuisineXp,
            ByteBufCodecs.VAR_INT, CanteenStorageData::supplyPoints,
            CanteenStorageData::new);

    public CanteenStorageData {
        Map<String, Integer> positiveXp = new HashMap<>(cuisineXp);
        positiveXp.values().removeIf(xp -> xp <= 0);
        cuisineXp = Map.copyOf(positiveXp);
        supplyPoints = Math.max(0, supplyPoints);
    }
}
