package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海防空副炮弹幕形态。
public enum AbyssalAaMode {
    NONE,
    AA_SHELL,
    FLAK_BURST;

    public static @Nullable AbyssalAaMode tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalAaMode m : values()) {
            if (m.name().equals(norm)) return m;
        }
        return null;
    }
}
