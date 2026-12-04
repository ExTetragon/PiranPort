package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海具体型号阶位梯度：映射白/红/金/紫涂装色带、雷达接触框边色与熟练度经验倍率。
public enum AbyssalTier {
    TIER_1(0xD0FF6644, 1.00),
    TIER_2(0xE8FF4555, 1.25),
    TIER_3(0xF0FFD54F, 1.60),
    TIER_4(0xF0D278FF, 2.00),
    ELITE(0xF5FFB74D, 2.50),
    BOSS(0xFFFF2A5F, 4.00);

    private final int radarBracketColor;
    private final double rewardMultiplier;

    AbyssalTier(int radarBracketColor, double rewardMultiplier) {
        this.radarBracketColor = radarBracketColor;
        this.rewardMultiplier = rewardMultiplier;
    }

    public int radarBracketColor() {
        return radarBracketColor;
    }

    public double rewardMultiplier() {
        return rewardMultiplier;
    }

    public boolean showsBossBar() {
        return this == BOSS;
    }

    public boolean isAtLeast(AbyssalTier required) {
        return required == null || this.ordinal() >= required.ordinal();
    }

    public static @Nullable AbyssalTier fromByte(byte ordinal) {
        AbyssalTier[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : null;
    }

    public static @Nullable AbyssalTier tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "1", "I", "T1", "TIER_1" -> TIER_1;
            case "2", "II", "T2", "TIER_2" -> TIER_2;
            case "3", "III", "T3", "TIER_3" -> TIER_3;
            case "4", "IV", "T4", "TIER_4" -> TIER_4;
            case "ELITE", "FLAGSHIP" -> ELITE;
            case "BOSS" -> BOSS;
            default -> null;
        };
    }
}
