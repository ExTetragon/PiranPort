package com.lex0v0.piranport.domain.npc;

// 全生物四级敌我识别（IFF）态势分类，独立于具体实体类以便多模组扩展。
public enum FactionDisposition {
    HOSTILE,
    NEUTRAL,
    FRIENDLY,
    PASSIVE;

    public static FactionDisposition fromOrdinal(int ordinal) {
        FactionDisposition[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : NEUTRAL;
    }

    public boolean isHostile() {
        return this == HOSTILE;
    }

    public boolean isFriendly() {
        return this == FRIENDLY;
    }
}
