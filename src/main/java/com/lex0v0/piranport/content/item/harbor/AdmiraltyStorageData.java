
package com.lex0v0.piranport.content.item.harbor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

// 提督府搬迁时随物品携带的港区身份与基建状态。
public record AdmiraltyStorageData(UUID harborId, int harborLevel, int activeRadius,
                                   Optional<ResourceLocation> secretaryShipId) {
    public static final Codec<AdmiraltyStorageData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("harbor_id").forGetter(AdmiraltyStorageData::harborId),
            Codec.INT.fieldOf("harbor_level").forGetter(AdmiraltyStorageData::harborLevel),
            Codec.INT.fieldOf("active_radius").forGetter(AdmiraltyStorageData::activeRadius),
            ResourceLocation.CODEC.optionalFieldOf("secretary_ship_id").forGetter(AdmiraltyStorageData::secretaryShipId)
    ).apply(instance, AdmiraltyStorageData::new));

    public static final StreamCodec<FriendlyByteBuf, AdmiraltyStorageData> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, AdmiraltyStorageData::harborId,
            ByteBufCodecs.VAR_INT, AdmiraltyStorageData::harborLevel,
            ByteBufCodecs.VAR_INT, AdmiraltyStorageData::activeRadius,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), AdmiraltyStorageData::secretaryShipId,
            AdmiraltyStorageData::new);
}
