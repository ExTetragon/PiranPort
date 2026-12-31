package com.lex0v0.piranport.domain.expedition;

import java.util.random.RandomGenerator;

// 港区精炼的工期、额外产出与比较器信号。
public final class PortRefineryMath {
    public static final int FUEL_TANK_CAPACITY = 8_000;
    public static final int INPUT_SLOTS = 12;
    public static final int OUTPUT_SLOTS = 12;
    public static final int MAX_OVERRIDE_RULES = 6;
    public static final int UNPACK_OUTPUT_SLOTS = 4;
    public static final int UNPACK_TICKS = 10;
    public static final int UNPACK_FUEL_MB = 0;
    public static final int MAX_PROFICIENCY = 200;

    private PortRefineryMath() {}

    public static double speedMultiplier(int proficiency, boolean hasDutyCore) {
        return hasDutyCore ? 1.0 + 0.50 * proficiencyProgress(proficiency) : 1.0;
    }

    public static int effectiveTicks(int baseTicks, int proficiency, boolean hasDutyCore) {
        return Math.max(1, (int) Math.round(Math.max(1, baseTicks) / speedMultiplier(proficiency, hasDutyCore)));
    }

    public static double bonusRatio(int proficiency, boolean hasDutyCore) {
        return hasDutyCore ? 0.15 + 0.35 * proficiencyProgress(proficiency) : 0.0;
    }

    public record BonusYieldRoll(int extraNuggets, int extraIngots) {}

    public static BonusYieldRoll rollBonusYield(boolean allowBonusYield, boolean hasDutyCore, int proficiency,
                                                boolean hasNuggetTarget, RandomGenerator rng) {
        if (!allowBonusYield || !hasDutyCore) return new BonusYieldRoll(0, 0);
        double ratio = bonusRatio(proficiency, true);
        if (hasNuggetTarget) {
            double exact = ratio * 9.0;
            int base = (int) Math.floor(exact);
            double fraction = exact - base;
            return new BonusYieldRoll(base + (rng.nextDouble() < fraction ? 1 : 0), 0);
        }
        return new BonusYieldRoll(0, rng.nextDouble() < ratio ? 1 : 0);
    }

    public static int comparatorOutput(long currentItems, long maxItems) {
        if (currentItems <= 0 || maxItems <= 0) return 0;
        return Math.clamp(1 + 14L * currentItems / maxItems, 1, 15);
    }

    private static double proficiencyProgress(int proficiency) {
        return Math.clamp(proficiency, 0, MAX_PROFICIENCY) / (double) MAX_PROFICIENCY;
    }
}
