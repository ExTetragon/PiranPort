package com.lex0v0.piranport.domain.combat;

// 火控锁定瞬态跟踪状态：区分正常跟踪、物理视线遮挡与玩家转头偏离视界。
public enum LockStatus {
    TRACKING("hud.piranport.combat.locked"),
    OCCLUDED("hud.piranport.combat.lock_occluded"),
    OFF_ANGLE("hud.piranport.combat.lock_off_angle");

    private final String translationKey;

    LockStatus(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public static LockStatus fromOrdinal(int ordinal) {
        LockStatus[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : TRACKING;
    }
}
