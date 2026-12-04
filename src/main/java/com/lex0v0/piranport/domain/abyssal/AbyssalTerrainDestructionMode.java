package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 单武器级地形破坏策略：INHERIT 严格承袭公共配置与 mobGriefing，NEVER 强制永不破块。
public enum AbyssalTerrainDestructionMode {
    INHERIT,
    NEVER;

    public boolean allowsConfigTerrainDestruction() {
        return this == INHERIT;
    }

    public static @Nullable AbyssalTerrainDestructionMode tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalTerrainDestructionMode mode : values()) {
            if (mode.name().equals(norm)) return mode;
        }
        return null;
    }
}
