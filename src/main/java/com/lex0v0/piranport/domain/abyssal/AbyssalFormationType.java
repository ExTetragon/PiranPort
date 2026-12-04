package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 深海编队五大经典阵型枚举（纯领域，零 MC 实体依赖）。
public enum AbyssalFormationType {
    LINE_AHEAD("line_ahead"),
    DOUBLE_LINE("double_line"),
    DIAMOND("diamond"),
    ECHELON("echelon"),
    LINE_ABREAST("line_abreast");

    private final String serializedName;

    AbyssalFormationType(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public String translationKey() {
        return "piranport.abyssal.formation." + serializedName;
    }

    public static @Nullable AbyssalFormationType tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalFormationType type : values()) {
            if (type.name().equals(norm) || type.serializedName.equalsIgnoreCase(raw.trim())) {
                return type;
            }
        }
        return null;
    }
}
