
package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

// 提督府挖下搬运时随物品携带的基建状态与港史统计（不携带旧 harborId，重新放下时分配新港区 ID）。
public record AdmiraltyStorageData(
        int harborLevel,
        int activeRadius,
        Optional<ResourceLocation> secretaryShipId,
        long totalExpeditionsCompleted,
        long totalFuelRefinedMb) {

    public AdmiraltyStorageData(int harborLevel, int activeRadius, Optional<ResourceLocation> secretaryShipId) {
        this(harborLevel, activeRadius, secretaryShipId, 0L, 0L);
    }

    public AdmiraltyStorageData {
        harborLevel = HarborInfrastructureMath.clampLevel(harborLevel);
        activeRadius = HarborInfrastructureMath.clampActiveRadius(harborLevel, activeRadius);
        secretaryShipId = secretaryShipId == null ? Optional.empty() : secretaryShipId;
        totalExpeditionsCompleted = Math.max(0L, totalExpeditionsCompleted);
        totalFuelRefinedMb = Math.max(0L, totalFuelRefinedMb);
    }

    public static final Codec<AdmiraltyStorageData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("harbor_level").forGetter(AdmiraltyStorageData::harborLevel),
            Codec.INT.fieldOf("active_radius").forGetter(AdmiraltyStorageData::activeRadius),
            ResourceLocation.CODEC.optionalFieldOf("secretary_ship_id").forGetter(AdmiraltyStorageData::secretaryShipId),
            Codec.LONG.optionalFieldOf("total_expeditions_completed", 0L).forGetter(AdmiraltyStorageData::totalExpeditionsCompleted),
            Codec.LONG.optionalFieldOf("total_fuel_refined_mb", 0L).forGetter(AdmiraltyStorageData::totalFuelRefinedMb)
    ).apply(instance, AdmiraltyStorageData::new));

    public static final StreamCodec<FriendlyByteBuf, AdmiraltyStorageData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AdmiraltyStorageData::harborLevel,
            ByteBufCodecs.VAR_INT, AdmiraltyStorageData::activeRadius,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), AdmiraltyStorageData::secretaryShipId,
            ByteBufCodecs.VAR_LONG, AdmiraltyStorageData::totalExpeditionsCompleted,
            ByteBufCodecs.VAR_LONG, AdmiraltyStorageData::totalFuelRefinedMb,
            AdmiraltyStorageData::new);
}
