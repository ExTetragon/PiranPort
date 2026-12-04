package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海友伤裁决模式：支持按配置/船只/武器/环境四级继承与覆写。
public enum AbyssalFriendlyFireMode {
    INHERIT((byte) 0),
    NEVER((byte) 1),
    SPLASH_ONLY((byte) 2),
    FULL((byte) 3);

    private final byte wireId;

    AbyssalFriendlyFireMode(byte wireId) {
        this.wireId = wireId;
    }

    public byte wireId() {
        return wireId;
    }

    public boolean isConcrete() {
        return this != INHERIT;
    }

    public static AbyssalFriendlyFireMode fromWireId(byte id) {
        for (AbyssalFriendlyFireMode mode : values()) {
            if (mode.wireId == id) return mode;
        }
        return INHERIT;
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
