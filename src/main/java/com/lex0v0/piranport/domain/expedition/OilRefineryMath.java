package com.lex0v0.piranport.domain.expedition;

// 精炼釜的整批转化和燃油液位信号。
public final class OilRefineryMath {
    public static final int CRUDE_TANK_CAPACITY = 16_000;
    public static final int FUEL_TANK_CAPACITY = 16_000;
    public static final int TICKS_PER_CYCLE = 10;
    public static final int CRUDE_PER_CYCLE_MB = 100;
    public static final int FUEL_PER_CYCLE_MB = 90;

    private OilRefineryMath() {}

    public static boolean canProcessCycle(int crudeMb, int fuelMb) {
        return crudeMb >= CRUDE_PER_CYCLE_MB && fuelMb >= 0
                && fuelMb <= FUEL_TANK_CAPACITY - FUEL_PER_CYCLE_MB;
    }

    public static int comparatorOutput(int fuelMb) {
        if (fuelMb <= 0) return 0;
        return Math.clamp(1 + 14L * fuelMb / FUEL_TANK_CAPACITY, 1, 15);
    }
}
