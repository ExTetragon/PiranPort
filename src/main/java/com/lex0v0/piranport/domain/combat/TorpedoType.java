package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;

// 鱼雷发射器可切换弹种：与直航鱼雷、制导鱼雷固定物品定义一一对应。
public enum TorpedoType {
    STRAIGHT(AmmunitionType.STRAIGHT_RUNNING_TORPEDO, "straight"),
    GUIDED(AmmunitionType.GUIDED_TORPEDO, "guided");

    private final AmmunitionType ammunitionType;
    private final String keySuffix;

    TorpedoType(AmmunitionType ammunitionType, String keySuffix) {
        this.ammunitionType = ammunitionType;
        this.keySuffix = keySuffix;
    }

    public AmmunitionType ammunitionType() { return ammunitionType; }
    public String translationKey() { return "hud.piranport.combat.torpedo." + keySuffix; }
    public boolean isGuided() { return this == GUIDED; }

    public TorpedoType toggle() {
        return this == STRAIGHT ? GUIDED : STRAIGHT;
    }

    public static TorpedoType fromOrdinal(int ordinal) {
        TorpedoType[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : STRAIGHT;
    }
}
