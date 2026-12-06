package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

// 提督终端绑定的主世界提督府持久身份组件（以 harborId 为主键防串港，附缓存坐标与名称）。
public record AdmiraltyLink(
        ResourceKey<Level> dimension,
        UUID harborId,
        BlockPos lastKnownPos,
        String cachedName) {

    public static final Codec<AdmiraltyLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(AdmiraltyLink::dimension),
            UUIDUtil.CODEC.fieldOf("harbor_id").forGetter(AdmiraltyLink::harborId),
            BlockPos.CODEC.fieldOf("last_known_pos").forGetter(AdmiraltyLink::lastKnownPos),
            Codec.STRING.optionalFieldOf("cached_name", "").forGetter(AdmiraltyLink::cachedName)
    ).apply(instance, AdmiraltyLink::new));

    public static final StreamCodec<FriendlyByteBuf, AdmiraltyLink> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), AdmiraltyLink::dimension,
            UUIDUtil.STREAM_CODEC, AdmiraltyLink::harborId,
            BlockPos.STREAM_CODEC, AdmiraltyLink::lastKnownPos,
            ByteBufCodecs.STRING_UTF8, AdmiraltyLink::cachedName,
            AdmiraltyLink::new);

    public AdmiraltyLink {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(harborId, "harborId");
        lastKnownPos = Objects.requireNonNull(lastKnownPos, "lastKnownPos").immutable();
        cachedName = HarborInfrastructureMath.sanitizeHarborName(cachedName);
    }

    public BlockPos pos() {
        return lastKnownPos;
    }

    public AdmiraltyLink withRefreshed(BlockPos pos, String name) {
        String safeName = HarborInfrastructureMath.sanitizeHarborName(name);
        if (lastKnownPos.equals(pos) && cachedName.equals(safeName)) {
            return this;
        }
        return new AdmiraltyLink(dimension, harborId, pos, safeName);
    }
}
