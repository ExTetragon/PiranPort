package com.lex0v0.piranport.domain.campaign;

// M5 极简昼夜与雨天联动纯数学规则：绝不禁飞、绝不叠重型负状态，深海意志固定暮色不叠加扣减。
public final class SeaEnvironmentMath {
    public static final long TICKS_PER_DAY = 24_000L;
    public static final long OVERWORLD_NIGHT_START_TICK = 13_000L;
    public static final long OVERWORLD_NIGHT_END_TICK = 23_000L;
    public static final double NIGHT_NO_RADAR_DETECTION_MULT = 0.85;
    public static final double RAIN_FLAMMABLE_DURATION_MULT = 0.70;

    private SeaEnvironmentMath() {}

    public static boolean isOverworldNight(boolean abyssalDimension, long dayTime) {
        if (abyssalDimension) {
            return false;
        }
        long mod = Math.floorMod(dayTime, TICKS_PER_DAY);
        return mod >= OVERWORLD_NIGHT_START_TICK && mod < OVERWORLD_NIGHT_END_TICK;
    }

    public static double surfaceDetectionMultiplier(
            boolean enabled, boolean abyssalDimension, long dayTime, boolean hasRadarOrSonar) {
        if (!enabled || hasRadarOrSonar) {
            return 1.0;
        }
        return isOverworldNight(abyssalDimension, dayTime) ? NIGHT_NO_RADAR_DETECTION_MULT : 1.0;
    }

    public static boolean shouldHalveTorpedoBubbles(boolean enabled, boolean abyssalDimension, long dayTime) {
        return enabled && isOverworldNight(abyssalDimension, dayTime);
    }

    public static int adjustFlammableDurationTicks(
            int baseTicks, boolean enabled, boolean abyssalDimension, boolean rainingOrThundering) {
        int clampedBase = Math.max(1, baseTicks);
        if (!enabled || abyssalDimension || !rainingOrThundering) {
            return clampedBase;
        }
        return Math.max(1, (int) Math.round(clampedBase * RAIN_FLAMMABLE_DURATION_MULT));
    }
}
