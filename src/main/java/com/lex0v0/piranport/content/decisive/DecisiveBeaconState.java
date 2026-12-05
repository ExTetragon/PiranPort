package com.lex0v0.piranport.content.decisive;

import net.minecraft.util.StringRepresentable;

// 决战主岛中枢信标四态：待机彻底静音 / 首克作战 / 档案满配复战 / 已攻克静音。
public enum DecisiveBeaconState implements StringRepresentable {
    IDLE("idle", 10),
    ACTIVE("active", 15),
    ACTIVE_REMATCH("active_rematch", 15),
    CONQUERED("conquered", 12);

    private final String serializedName;
    private final int lightLevel;

    DecisiveBeaconState(String serializedName, int lightLevel) {
        this.serializedName = serializedName;
        this.lightLevel = lightLevel;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    public int lightLevel() {
        return lightLevel;
    }

    public boolean isActive() {
        return this == ACTIVE || this == ACTIVE_REMATCH;
    }
}
