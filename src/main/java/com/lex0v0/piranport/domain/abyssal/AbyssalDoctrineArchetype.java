package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海舰船 8 种战术交战倾向，驱动机动节奏、距离偏好与接战风格分化。
public enum AbyssalDoctrineArchetype {
    TORPEDO_DASH,
    AA_ASW_SCREEN,
    BROADSIDE_LINE,
    FLANK_KITE,
    LONG_RANGE_ANCHOR,
    STANDOFF_CARRIER,
    SUB_AMBUSH_DIVE,
    EVASIVE_SUPPORT;

    public static AbyssalDoctrineArchetype defaultForHull(AbyssalHullClass hullClass) {
        if (hullClass == null) return BROADSIDE_LINE;
        return switch (hullClass) {
            case DESTROYER -> TORPEDO_DASH;
            case LIGHT_CRUISER -> AA_ASW_SCREEN;
            case HEAVY_CRUISER -> BROADSIDE_LINE;
            case BATTLECRUISER -> FLANK_KITE;
            case BATTLESHIP, FORTRESS_TURRET, DECISIVE_BOSS -> LONG_RANGE_ANCHOR;
            case LIGHT_CARRIER, CARRIER -> STANDOFF_CARRIER;
            case SUBMARINE -> SUB_AMBUSH_DIVE;
            case SUPPLY_SHIP, TARGET_DUMMY -> EVASIVE_SUPPORT;
        };
    }

    public static @Nullable AbyssalDoctrineArchetype tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalDoctrineArchetype a : values()) {
            if (a.name().equals(norm)) return a;
        }
        return null;
    }
}
