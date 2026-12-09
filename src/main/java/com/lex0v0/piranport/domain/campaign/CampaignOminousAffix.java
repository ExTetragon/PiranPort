package com.lex0v0.piranport.domain.campaign;

import java.util.Locale;

// 战报高难词缀及其显示键。
public enum CampaignOminousAffix {
    NIGHT_TORPEDO,
    BIG_GUNS,
    AIR_PRESSURE,
    SILENT_WOLFPACK,
    ABYSSAL_OFFENSIVE,
    SUPPLY_INTERDICTION,
    MISSILE_SCREEN;

    public static CampaignOminousAffix parse(String value) {
        return valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    public String titleKey() {
        return "campaign.piranport.affix." + name().toLowerCase(Locale.ROOT);
    }
}
