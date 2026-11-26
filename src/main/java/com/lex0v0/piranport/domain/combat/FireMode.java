package com.lex0v0.piranport.domain.combat;

// 舰炮发射模式：支持齐射（同通道全发）、轮射（逐门自动步进）与单射（仅发射当前选中槽）。
public enum FireMode {
    SALVO("salvo"),
    RIPPLE("ripple"),
    SINGLE("single");

    private final String keySuffix;

    FireMode(String keySuffix) {
        this.keySuffix = keySuffix;
    }

    public String translationKey() { return "hud.piranport.combat.mode." + keySuffix; }

    public FireMode toggle() {
        return switch (this) {
            case SALVO -> RIPPLE;
            case RIPPLE -> SINGLE;
            case SINGLE -> SALVO;
        };
    }

    public static FireMode fromOrdinal(int ordinal) {
        FireMode[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : SALVO;
    }
}
