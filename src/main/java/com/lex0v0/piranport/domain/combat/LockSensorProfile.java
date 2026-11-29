package com.lex0v0.piranport.domain.combat;

// 火控传感器档案：整合光学基准、雷达边际递减锁距/收敛/副炮半径与声呐水下锁敌契约。
public record LockSensorProfile(
        double maxLockRange,
        float convergeSpeedMultiplier,
        boolean canTrackUnderwater,
        double maxUnderwaterLockRange,
        double secondaryRange) implements UnderwaterStealthPolicy.SonarDetectionCapability {

    public static final double OPTICAL_MAX_LOCK_RANGE = 48.0;
    public static final double OPTICAL_SECONDARY_RANGE = 20.0;
    public static final LockSensorProfile OPTICAL_DEFAULT =
            new LockSensorProfile(OPTICAL_MAX_LOCK_RANGE, 1.0F, false, 0.0, OPTICAL_SECONDARY_RANGE);

    public LockSensorProfile(double maxLockRange, float convergeSpeedMultiplier, boolean canTrackUnderwater) {
        this(maxLockRange, convergeSpeedMultiplier, canTrackUnderwater,
                canTrackUnderwater ? Math.min(64.0, maxLockRange) : 0.0, OPTICAL_SECONDARY_RANGE);
    }

    public LockSensorProfile {
        maxLockRange = Math.max(8.0, maxLockRange);
        convergeSpeedMultiplier = Math.max(0.1F, convergeSpeedMultiplier);
        maxUnderwaterLockRange = canTrackUnderwater ? Math.max(8.0, maxUnderwaterLockRange) : 0.0;
        secondaryRange = Math.max(8.0, secondaryRange);
    }

    @Override
    public boolean canDetectSubmergedStealth() {
        return canTrackUnderwater && maxUnderwaterLockRange > 0.0;
    }

    public double effectiveRange(boolean targetUnderwater) {
        if (targetUnderwater) {
            return canTrackUnderwater ? maxUnderwaterLockRange : 0.0;
        }
        return maxLockRange;
    }

    public int effectiveConvergeTicks(int baseConvergeTicks) {
        if (baseConvergeTicks <= 0) return 0;
        return Math.max(1, Math.round(baseConvergeTicks / convergeSpeedMultiplier));
    }
}
