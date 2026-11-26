package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.ship.ShipSize;

// 舰娘三档航行与耗油状态：陆地及水面静止归待机，水面主动航行归巡航，水面疾跑归冲刺。
public enum CruiseGear {
    IDLE(1.0),
    CRUISE(1.0),
    SPRINT(1.3);

    private final double speedMultiplier;

    CruiseGear(double speedMultiplier) {
        this.speedMultiplier = speedMultiplier;
    }

    public double speedMultiplier() {
        return speedMultiplier;
    }

    public int fuelPerSecond(ShipSize size) {
        if (size == null) return 0;
        return switch (size) {
            case LARGE -> switch (this) {
                case IDLE -> Config.LARGE_IDLE_FUEL_PER_SECOND.get();
                case CRUISE -> Config.LARGE_CRUISE_FUEL_PER_SECOND.get();
                case SPRINT -> Config.LARGE_SPRINT_FUEL_PER_SECOND.get();
            };
            case MEDIUM -> switch (this) {
                case IDLE -> Config.MEDIUM_IDLE_FUEL_PER_SECOND.get();
                case CRUISE -> Config.MEDIUM_CRUISE_FUEL_PER_SECOND.get();
                case SPRINT -> Config.MEDIUM_SPRINT_FUEL_PER_SECOND.get();
            };
            case SMALL -> switch (this) {
                case IDLE -> Config.SMALL_IDLE_FUEL_PER_SECOND.get();
                case CRUISE -> Config.SMALL_CRUISE_FUEL_PER_SECOND.get();
                case SPRINT -> Config.SMALL_SPRINT_FUEL_PER_SECOND.get();
            };
        };
    }

    public static CruiseGear fromOrdinal(int ordinal) {
        var values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : IDLE;
    }
}
