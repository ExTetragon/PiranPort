package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 纯领域深海舰种骨架枚举（零 MC 实体依赖）：与实际物理承载 EntityType 一一映射。
public enum AbyssalHullClass {
    TARGET_DUMMY,
    DESTROYER,
    LIGHT_CRUISER,
    HEAVY_CRUISER,
    BATTLECRUISER,
    BATTLESHIP,
    LIGHT_CARRIER,
    CARRIER,
    SUBMARINE,
    SUPPLY_SHIP,
    FORTRESS_TURRET,
    DECISIVE_BOSS;

    public static @Nullable AbyssalHullClass tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if ("CRUISER".equals(norm)) return HEAVY_CRUISER;
        try {
            return valueOf(norm);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static AbyssalHullClass fromLegacySpecId(@Nullable String specId) {
        if (specId == null) return HEAVY_CRUISER;
        return switch (specId) {
            case "naval_target_dummy" -> TARGET_DUMMY;
            case "abyssal_destroyer" -> DESTROYER;
            case "abyssal_light_cruiser" -> LIGHT_CRUISER;
            case "abyssal_cruiser" -> HEAVY_CRUISER;
            case "abyssal_battlecruiser" -> BATTLECRUISER;
            case "abyssal_battleship" -> BATTLESHIP;
            case "abyssal_light_carrier" -> LIGHT_CARRIER;
            case "abyssal_carrier" -> CARRIER;
            case "abyssal_submarine" -> SUBMARINE;
            case "abyssal_supply_ship" -> SUPPLY_SHIP;
            case "abyssal_fortress_turret" -> FORTRESS_TURRET;
            case "boss_pachina", "abyssal_decisive_boss" -> DECISIVE_BOSS;
            default -> HEAVY_CRUISER;
        };
    }
}
