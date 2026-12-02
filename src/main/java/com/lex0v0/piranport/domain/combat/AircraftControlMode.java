package com.lex0v0.piranport.domain.combat;

// 舰载机控制模式：0.2.12 默认 AUTONOMOUS，为后续彩云视角切换与手动操控移动预留契约。
public enum AircraftControlMode {
    AUTONOMOUS,
    MANUAL_PILOT;

    public static AircraftControlMode fromOrdinal(int ordinal) {
        AircraftControlMode[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : AUTONOMOUS;
    }
}
