package com.lex0v0.piranport.domain.combat;

// 鬼怪战斗机槽位级战术模式（C 键循环，默认 CAP，换装备重置为 CAP）。
public enum AircraftTacticalMode {
    CAP("hud.piranport.aircraft.mode.cap", "CAP"),
    ESCORT("hud.piranport.aircraft.mode.escort", "ESC"),
    STRAFE("hud.piranport.aircraft.mode.strafe", "STR");

    private final String translationKey;
    private final String shortLabel;

    AircraftTacticalMode(String translationKey, String shortLabel) {
        this.translationKey = translationKey;
        this.shortLabel = shortLabel;
    }

    public String translationKey() {
        return translationKey;
    }

    public String shortLabel() {
        return shortLabel;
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
