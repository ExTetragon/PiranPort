package com.lex0v0.piranport.domain.guide;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 《港区指南》六大章节稳定标识与顺序契约（全章节无锁开放，仅作导航、默认跳转与进度统计索引）。
public enum GuideChapterId {
    GETTING_STARTED("getting_started"),
    SEA_AIR_COMBAT("sea_air_combat"),
    MILITARY_INDUSTRY("military_industry"),
    HARBOR_LOGISTICS("harbor_logistics"),
    OCEAN_EXPLORATION("ocean_exploration"),
    SEA_CAMPAIGNS("sea_campaigns");

    private final String id;

    GuideChapterId(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String titleKey() {
        return "guide.piranport.chapter." + id + ".title";
    }

    public String navTitleKey() {
        return "guide.piranport.chapter." + id + ".nav";
    }

    public @Nullable GuideChapterId previous() {
        int idx = ordinal();
        return idx > 0 ? values()[idx - 1] : null;
    }

    public @Nullable GuideChapterId next() {
        int idx = ordinal();
        return idx + 1 < values().length ? values()[idx + 1] : null;
    }

    public static @Nullable GuideChapterId byId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (GuideChapterId value : values()) {
            if (value.id.equals(norm)) {
                return value;
            }
        }
        return null;
    }
}
