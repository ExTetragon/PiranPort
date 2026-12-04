package com.lex0v0.piranport.content.item.harbor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

// 提督终端绑定的主世界提督府坐标组件（不可变值对象）。
public record AdmiraltyLink(ResourceKey<Level> dimension, BlockPos pos) {
    public static final Codec<AdmiraltyLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(AdmiraltyLink::dimension),
            BlockPos.CODEC.fieldOf("pos").forGetter(AdmiraltyLink::pos)
    ).apply(instance, AdmiraltyLink::new));

    public static final StreamCodec<FriendlyByteBuf, AdmiraltyLink> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), AdmiraltyLink::dimension,
            BlockPos.STREAM_CODEC, AdmiraltyLink::pos,
            AdmiraltyLink::new);

    public AdmiraltyLink {
        Objects.requireNonNull(dimension, "dimension");
        pos = Objects.requireNonNull(pos, "pos").immutable();
    }
}
