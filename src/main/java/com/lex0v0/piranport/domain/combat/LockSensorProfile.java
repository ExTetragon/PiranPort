package com.lex0v0.piranport.domain.combat;

// 火控传感器档案：0.2.5 使用默认光学测距，模块 6 雷达与声呐通过此契约零重构扩展锁距与收敛速度。
public record LockSensorProfile(
        double maxLockRange,
        float convergeSpeedMultiplier,
        boolean canTrackUnderwater) {

    public static final LockSensorProfile OPTICAL_DEFAULT = new LockSensorProfile(64.0, 1.0F, false);

    public LockSensorProfile {
        maxLockRange = Math.max(8.0, maxLockRange);
        convergeSpeedMultiplier = Math.max(0.1F, convergeSpeedMultiplier);
    }

    public int effectiveConvergeTicks(int baseConvergeTicks) {
        if (baseConvergeTicks <= 0) return 0;
        return Math.max(1, Math.round(baseConvergeTicks / convergeSpeedMultiplier));
    }
}
