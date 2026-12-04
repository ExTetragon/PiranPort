package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海主炮弹种调度策略。
public enum AbyssalAmmoPolicy {
    HE_ONLY,
    AP_ONLY,
    ADAPTIVE_HE_AP;

    public static @Nullable AbyssalAmmoPolicy tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalAmmoPolicy p : values()) {
            if (p.name().equals(norm)) return p;
        }
        return null;
    }
}
