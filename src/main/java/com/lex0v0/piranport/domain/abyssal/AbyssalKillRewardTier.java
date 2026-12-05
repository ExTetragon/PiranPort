package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海击杀熟练度与战术研修基础奖励档位（与 AbyssalTier 倍率乘算，不再按 EntityType 写死）。
public enum AbyssalKillRewardTier {
    NONE(0, 0),
    LIGHT(2000, 100),
    MEDIUM(3500, 160),
    HEAVY(5500, 240),
    ELITE(7500, 320),
    BOSS(12000, 500);

    private final int baseProficiencyMilli;
    private final int baseTrainingGain;

    AbyssalKillRewardTier(int baseProficiencyMilli, int baseTrainingGain) {
        this.baseProficiencyMilli = baseProficiencyMilli;
        this.baseTrainingGain = baseTrainingGain;
    }

    public int baseProficiencyMilli() {
        return baseProficiencyMilli;
    }

    public int baseTrainingGain() {
        return baseTrainingGain;
    }

    public static AbyssalKillRewardTier defaultForHull(AbyssalHullClass hullClass) {
        if (hullClass == null) return LIGHT;
        return switch (hullClass) {
            case TARGET_DUMMY -> NONE;
            case DESTROYER, LIGHT_CRUISER, SUBMARINE, SUPPLY_SHIP -> LIGHT;
            case HEAVY_CRUISER, LIGHT_CARRIER, BATTLECRUISER, FORTRESS_TURRET -> MEDIUM;
            case BATTLESHIP, CARRIER -> HEAVY;
            case DECISIVE_BOSS -> BOSS;
        };
    }

    public static @Nullable AbyssalKillRewardTier tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
