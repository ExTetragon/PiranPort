package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 遗迹据点定位枚举（供动态加权编队成员解析复用，避免 domain 反向依赖 content）。
public enum AbyssalGarrisonSite {
    SUPPLY_STATION,
    OUTPOST,
    BASE;

    public static @Nullable AbyssalGarrisonSite tryParse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AbyssalGarrisonSite site : values()) {
            if (site.name().equals(norm)) {
                return site;
            }
        }
        return null;
    }
}
