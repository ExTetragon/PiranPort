package com.lex0v0.piranport.domain.campaign;

import java.util.Locale;

// 海域战役核心胜利模式（三模式铁三角：歼灭 / 破交拦截 / 斩首突袭）。
public enum CampaignObjectiveMode {
    ANNIHILATION,
    CONVOY_INTERCEPT,
    FLAGSHIP_DECAPITATION;

    public static CampaignObjectiveMode parse(String value) {
        if (value == null || value.isBlank()) {
            return ANNIHILATION;
        }
        return valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    public String titleKey() {
        return "campaign.piranport.mode." + name().toLowerCase(Locale.ROOT);
    }
}
