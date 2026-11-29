package com.lex0v0.piranport.domain.combat;

// 纯领域潜艇潜航、水下隐匿、进水消退与通用反潜声呐契约：零 MC 实体与客户端依赖。
public final class UnderwaterStealthPolicy {
    public static final double STEALTH_MIN_EYE_DEPTH = 2.0;
    public static final double STEALTH_DETECTION_MULTIPLIER = 0.30;
    public static final long FIRE_REVEAL_DURATION_TICKS = 80L;
    public static final int DEFAULT_MAX_DIVE_SECONDS = 120;
    public static final int SURFACE_RECHARGE_PER_TICK = 4;
    public static final double FLOODING_SPEED_MULTIPLIER = 0.75;
    public static final long FLOODING_QUICK_REPAIR_MIN_ELAPSED_TICKS = 120L;

    // 通用反潜声呐能力契约：统一服务玩家声呐、PVP 与未来具备水下高索敌能力的深海敌怪。
    @FunctionalInterface
    public interface SonarDetectionCapability {
        boolean canDetectSubmergedStealth();
    }

    private UnderwaterStealthPolicy() {}

    // 判定目标当前是否处于有效水下隐匿态（非潜艇、未变身、潜深不足 2 格或处于发雷破隐 4s 窗口内均不隐匿）。
    public static boolean isStealthActive(boolean isSubmarine, boolean transformed,
                                          double eyeDepthBelowSurface, long now, long stealthBrokenEndTick) {
        if (!isSubmarine || !transformed) return false;
        if (!Double.isFinite(eyeDepthBelowSurface) || eyeDepthBelowSurface < STEALTH_MIN_EYE_DEPTH) return false;
        return stealthBrokenEndTick <= now;
    }

    // 计算对目标的有效新发现距离：拥有有效声呐能力的探测者完全无视潜艇水下隐匿缩距。
    public static double effectiveDetectionRange(double baseRange, boolean targetStealthed, boolean detectorHasSonar) {
        if (!Double.isFinite(baseRange) || baseRange <= 0.0) return 0.0;
        if (detectorHasSonar || !targetStealthed) return baseRange;
        return baseRange * STEALTH_DETECTION_MULTIPLIER;
    }

    // 统一水下声呐探测能力校验：服务玩家声呐被动扫描、火控锁定与未来反潜敌怪。
    public static boolean canDetectUnderwaterTarget(SonarDetectionCapability capability, double distSqr, double sonarRange) {
        if (capability == null || !capability.canDetectSubmergedStealth()) return false;
        if (!Double.isFinite(sonarRange) || sonarRange <= 0.0 || !Double.isFinite(distSqr)) return false;
        return distSqr <= sonarRange * sonarRange;
    }

    // 推进独立潜航值：眼部没水每 tick -1（创造模式不扣），眼部露出水面每 tick +4（4 倍回充），严格钳位至 [0, maxTicks]。
    public static int advanceDiveTicks(int currentTicks, int maxTicks, boolean eyeInWater, boolean creative) {
        int cap = Math.max(20, maxTicks);
        int clamped = Math.clamp(currentTicks, 0, cap);
        if (eyeInWater) {
            return creative ? clamped : Math.max(0, clamped - 1);
        }
        return Math.min(cap, clamped + SURFACE_RECHARGE_PER_TICK);
    }

    // 计算进水每 tick 额外扣除的加速消退量：正常水中 +0（1x）、退变身 +1（2x）、上岸 +2（3x），同时触发取 3x 不叠乘。
    public static int extraFloodingDecayPerTick(boolean transformed, boolean inWater) {
        if (!inWater) return 2;
        if (!transformed) return 1;
        return 0;
    }

    // 判定吃快修时是否满足清除进水的门槛：开启立即清除开关则立刻可清，否则须至少进水 min(6s, 总时长) 后方可清除。
    public static boolean canQuickRepairClearFlooding(long now, long appliedTick,
                                                      int configuredDurationTicks, boolean allowImmediate) {
        if (allowImmediate) return true;
        if (appliedTick <= 0L || now < appliedTick) return false;
        long requiredElapsed = Math.min(FLOODING_QUICK_REPAIR_MIN_ELAPSED_TICKS, Math.max(20L, configuredDurationTicks));
        return (now - appliedTick) >= requiredElapsed;
    }
}
