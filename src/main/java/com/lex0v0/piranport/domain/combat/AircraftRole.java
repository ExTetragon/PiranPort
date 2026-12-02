package com.lex0v0.piranport.domain.combat;

// 舰载机作战职能分类（纯领域枚举，供玩家四型机与深海任务机复用）。
public enum AircraftRole {
    FIGHTER,
    BOMBER,
    TORPEDO_BOMBER,
    RECONNAISSANCE;

    public boolean isAttackWave() {
        return this == BOMBER || this == TORPEDO_BOMBER;
    }

    public boolean isContinuousPatrol() {
        return this == FIGHTER || this == RECONNAISSANCE;
    }

    public static AircraftRole fromOrdinal(int ordinal) {
        AircraftRole[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : FIGHTER;
    }
}
