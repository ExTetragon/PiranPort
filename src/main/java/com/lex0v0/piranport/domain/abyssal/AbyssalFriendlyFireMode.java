package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海友伤裁决模式：支持按配置/船只/武器/环境四级继承与覆写。
public enum AbyssalFriendlyFireMode {
    INHERIT,
    NEVER,
    SPLASH_ONLY,
    FULL;

    public boolean isConcrete() {
        return this != INHERIT;
    }

    public static @Nullable AbyssalFriendlyFireMode tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalFriendlyFireMode mode : values()) {
            if (mode.name().equals(norm)) return mode;
        }
        return null;
    }
}
