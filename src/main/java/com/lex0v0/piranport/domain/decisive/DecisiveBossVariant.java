package com.lex0v0.piranport.domain.decisive;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 三位深海决战 Boss（帕奇娜 / 信浓 / 艾莉卡）的纯领域变体元数据：1:1:1 确定性海岛簇分配、航图标识与配色。
public enum DecisiveBossVariant {
    PACHINA(
            ResourceLocation.fromNamespaceAndPath("piranport", "boss_pachina"),
            "abyssal.piranport.boss_pachina",
            "message.piranport.decisive.variant.pachina",
            (byte) 9,
            0xFFFF2A55,
            0xFFD62839
    ),
    SHINANO(
            ResourceLocation.fromNamespaceAndPath("piranport", "boss_shinano"),
            "abyssal.piranport.boss_shinano",
            "message.piranport.decisive.variant.shinano",
            (byte) 11,
            0xFF2EC4B6,
            0xFF2EC4B6
    ),
    ERIKA(
            ResourceLocation.fromNamespaceAndPath("piranport", "boss_erika"),
            "abyssal.piranport.boss_erika",
            "message.piranport.decisive.variant.erika",
            (byte) 12,
            0xFF7B2CBF,
            0xFF7B2CBF
    );

    private final ResourceLocation specId;
    private final String titleKey;
    private final String variantNameKey;
    private final byte chartKind;
    private final int beamColorArgb;
    private final int iconTintArgb;

    DecisiveBossVariant(ResourceLocation specId, String titleKey, String variantNameKey,
                        byte chartKind, int beamColorArgb, int iconTintArgb) {
        this.specId = specId;
        this.titleKey = titleKey;
        this.variantNameKey = variantNameKey;
        this.chartKind = chartKind;
        this.beamColorArgb = beamColorArgb;
        this.iconTintArgb = iconTintArgb;
    }

    public ResourceLocation specId() {
        return specId;
    }

    public String titleKey() {
        return titleKey;
    }

    public String variantNameKey() {
        return variantNameKey;
    }

    public byte chartKind() {
        return chartKind;
    }

    public int beamColorArgb() {
        return beamColorArgb;
    }

    public int iconTintArgb() {
        return iconTintArgb;
    }

    public static DecisiveBossVariant forCluster(long worldSeed, long clusterKey) {
        long h = worldSeed ^ Long.rotateLeft(clusterKey, 23);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h = h ^ (h >>> 31);
        int idx = Math.floorMod(h, values().length);
        return values()[idx];
    }

    public static DecisiveBossVariant fromName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return PACHINA;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (DecisiveBossVariant v : values()) {
            if (v.name().equals(norm)) {
                return v;
            }
        }
        return PACHINA;
    }

    public static @Nullable DecisiveBossVariant fromNullableName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (DecisiveBossVariant v : values()) {
            if (v.name().equals(norm)) {
                return v;
            }
        }
        return null;
    }

    public static DecisiveBossVariant bySpecId(@Nullable ResourceLocation specId) {
        if (specId != null) {
            for (DecisiveBossVariant v : values()) {
                if (v.specId.equals(specId)) {
                    return v;
                }
            }
        }
        return PACHINA;
    }

    public static @Nullable DecisiveBossVariant byChartKind(byte kind) {
        for (DecisiveBossVariant v : values()) {
            if (v.chartKind == kind) {
                return v;
            }
        }
        return null;
    }
}
