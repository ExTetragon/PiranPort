package com.lex0v0.piranport.domain.campaign;

import java.util.Locale;

// 战役所属维度。
public enum CampaignDimensionScope {
    OVERWORLD,
    ABYSSAL_WILL;

    public static CampaignDimensionScope parse(String value) {
        return valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
