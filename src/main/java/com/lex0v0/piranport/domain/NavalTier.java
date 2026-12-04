package com.lex0v0.piranport.domain;

import java.util.Optional;
import org.jetbrains.annotations.Nullable;

// 舰船与装备共用的星级、显示色及数据标识。
public enum NavalTier {
    COMMON_1("t0_1", 1, 0xE6E6E6),
    UNCOMMON_2("t0_2", 2, 0x6BE07B),
    T1("t1", 3, 0x55B8FF),
    T2("t2", 4, 0xC57BFF),
    T3("t3", 5, 0xFFAA00),
    T4("t4", 6, 0xFF66B2);

    private final String id;
    private final int stars;
    private final int colorRgb;

    NavalTier(String id, int stars, int colorRgb) {
        this.id = id;
        this.stars = stars;
        this.colorRgb = colorRgb;
    }

    public String id() { return id; }
    public int stars() { return stars; }
    public int colorRgb() { return colorRgb; }
    public String translationKey() { return "tier.piranport." + id; }
    public String starString() { return "★".repeat(stars); }

    public static Optional<NavalTier> tryParse(@Nullable String raw) {
        if (raw == null) return Optional.empty();
        String key = raw.trim();
        for (NavalTier tier : values()) {
            if (tier.id.equalsIgnoreCase(key) || tier.name().equalsIgnoreCase(key)) return Optional.of(tier);
        }
        return Optional.empty();
    }

    public static NavalTier parse(@Nullable String raw) {
        return tryParse(raw).orElse(T1);
    }
}
