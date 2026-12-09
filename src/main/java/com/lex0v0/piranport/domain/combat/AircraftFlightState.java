package com.lex0v0.piranport.domain.combat;

// 舰载机实时飞行状态枚举（供服务端状态机与客户端 HUD 读条共享）。
public enum AircraftFlightState {
    IDLE("hud.piranport.aircraft.state.idle"),
    PATROL("hud.piranport.aircraft.state.patrol"),
    ESCORT("hud.piranport.aircraft.state.escort"),
    APPROACH("hud.piranport.aircraft.state.approach"),
    ATTACK("hud.piranport.aircraft.state.attack"),
    RTB("hud.piranport.aircraft.state.rtb"),
    REGROUP("hud.piranport.aircraft.state.regroup");

    private final String translationKey;

    AircraftFlightState(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public boolean isAirborne() {
        return this != IDLE;
    }

    public static AircraftFlightState fromOrdinal(int ordinal) {
        AircraftFlightState[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : IDLE;
    }
}
