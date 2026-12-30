package com.lex0v0.piranport.domain.combat;

// 鬼怪战斗机槽位级战术模式（C 键循环，默认 CAP，换装备重置为 CAP）。
public enum AircraftTacticalMode {
    CAP("hud.piranport.aircraft.mode.cap"),
    ESCORT("hud.piranport.aircraft.mode.escort"),
    STRAFE("hud.piranport.aircraft.mode.strafe");

    private final String translationKey;

    AircraftTacticalMode(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public AircraftTacticalMode next() {
        AircraftTacticalMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static AircraftTacticalMode fromOrdinal(int ordinal) {
        AircraftTacticalMode[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : CAP;
    }
}
