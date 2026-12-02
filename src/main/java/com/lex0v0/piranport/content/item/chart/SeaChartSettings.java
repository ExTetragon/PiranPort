package com.lex0v0.piranport.content.item.chart;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

// 0.3.3 纯手持海图定位仪配置组件：记录当前缩放半径（512 / 1024 / 2048 格）与朝向模式（北向上 / 航向向上）。
public record SeaChartSettings(int scaleBlocks, boolean headingUp) {
    public static final int SCALE_512 = 512;
    public static final int SCALE_1024 = 1024;
    public static final int SCALE_2048 = 2048;

    public static final SeaChartSettings DEFAULT = new SeaChartSettings(SCALE_1024, false);

    public SeaChartSettings {
        scaleBlocks = normalizeScale(scaleBlocks);
    }

    public static int normalizeScale(int raw) {
        if (raw <= 768) return SCALE_512;
        if (raw <= 1536) return SCALE_1024;
        return SCALE_2048;
    }

    public SeaChartSettings nextScale() {
        int next = switch (scaleBlocks) {
            case SCALE_512 -> SCALE_1024;
            case SCALE_1024 -> SCALE_2048;
            default -> SCALE_512;
        };
        return new SeaChartSettings(next, headingUp);
    }

    public SeaChartSettings toggleHeadingUp() {
        return new SeaChartSettings(scaleBlocks, !headingUp);
    }

    public static final Codec<SeaChartSettings> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.INT.optionalFieldOf("scale_blocks", SCALE_1024).forGetter(SeaChartSettings::scaleBlocks),
            Codec.BOOL.optionalFieldOf("heading_up", false).forGetter(SeaChartSettings::headingUp)
    ).apply(inst, SeaChartSettings::new));

    public static final StreamCodec<ByteBuf, SeaChartSettings> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SeaChartSettings::scaleBlocks,
            ByteBufCodecs.BOOL, SeaChartSettings::headingUp,
            SeaChartSettings::new
    );
}
