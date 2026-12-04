package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海编队内单舰角色定位。
public enum AbyssalFormationRole {
    FLAGSHIP,
    VANGUARD,
    SCREEN,
    MAIN_LINE,
    CARRIER,
    SUPPORT,
    SUB_FLANK;

    public boolean isCoreProtected() {
        return this == FLAGSHIP || this == CARRIER || this == SUPPORT;
    }

    public boolean isEscort() {
        return this == SCREEN || this == VANGUARD;
    }

    public static @Nullable AbyssalFormationRole tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalFormationRole role : values()) {
            if (role.name().equals(norm)) {
                return role;
            }
        }
        return null;
    }
}
