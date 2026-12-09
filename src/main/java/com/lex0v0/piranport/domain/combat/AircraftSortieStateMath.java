package com.lex0v0.piranport.domain.combat;

// 舰载机档位 2 纯领域出击状态数学（零 MC 实体依赖，供实体状态机与 PITest 变异测试复用）。
public final class AircraftSortieStateMath {
    public static final double WINGMAN_LATERAL_STEP = 1.1;
    public static final double RTB_FUEL_SAFETY_MARGIN = 1.15;
    public static final int DEFAULT_REGROUP_ORBIT_TICKS = 45;
    public static final float DEFAULT_REGROUP_AA_HIT_MULTIPLIER = 0.40F;
    public static final double DEFAULT_AUTO_RETARGET_RADIUS = 32.0;

    private AircraftSortieStateMath() {}

    // 离散存活架数：remainingHp <= 0 -> 0，否则 min(maxWingmen, ceil(remainingHp / perPlaneHp))。
    public static int alivePlanes(float remainingHp, float perPlaneHp, int maxWingmen) {
        if (maxWingmen <= 0 || !Float.isFinite(remainingHp) || remainingHp <= 0.0F) return 0;
        if (!Float.isFinite(perPlaneHp) || perPlaneHp <= 0.0F) return 1;
        int alive = (int) Math.ceil((double) remainingHp / (double) perPlaneHp);
        return Math.clamp(alive, 1, maxWingmen);
    }

    // 检测单次受击是否发生掉架（返回本次坠毁架数 0..maxWingmen，驱动拖烟坠毁粒子）。
    public static int planesLostOnDamage(float beforeHp, float afterHp, float perPlaneHp, int maxWingmen) {
        int before = alivePlanes(beforeHp, perPlaneHp, maxWingmen);
        int after = alivePlanes(afterHp, perPlaneHp, maxWingmen);
        return Math.max(0, before - after);
    }

    // 按存活架数比例计算单轮最大投弹量：min(dropPerPass, ceil(dropPerPass * alive / maxWingmen))。
    public static int payloadCapForPass(AircraftRole role, int dropPerPass, int alivePlanes, int maxWingmen) {
        if (role == null || role == AircraftRole.RECONNAISSANCE || dropPerPass <= 0 || alivePlanes <= 0 || maxWingmen <= 0) {
            return 0;
        }
        int clampedAlive = Math.min(alivePlanes, maxWingmen);
        if (role == AircraftRole.FIGHTER) {
            return dropPerPass;
        }
        int scaled = (int) Math.ceil((double) dropPerPass * clampedAlive / (double) maxWingmen);
        return Math.clamp(scaled, 1, dropPerPass);
    }

    // 本轮实际投弹量：min(remainingAmmo, payloadCapForPass(...))。
    public static int actualPassDropCount(AircraftRole role, int remainingAmmo, int dropPerPass,
                                          int alivePlanes, int maxWingmen) {
        if (remainingAmmo <= 0) return 0;
        return Math.min(remainingAmmo, payloadCapForPass(role, dropPerPass, alivePlanes, maxWingmen));
    }

    // 错峰连投翼位横向偏移：0 -> 0.0, 1 -> -1.1m, 2 -> +1.1m, 3 -> -2.2m, 4 -> +2.2m。
    public static double wingmanLateralOffset(int dropIndex) {
        if (dropIndex <= 0) return 0.0;
        int rank = (dropIndex + 1) / 2;
        return (dropIndex % 2 == 1 ? -1.0 : 1.0) * rank * WINGMAN_LATERAL_STEP;
    }

    // 主弹破块节流：仅第 0 枚中心主弹允许破坏地形方块。
    public static boolean isPrimaryTerrainBomb(int dropIndex) {
        return dropIndex == 0;
    }

    // 整轮护甲参考倍率：dropCount <= 1 -> 1.0F，否则 (float) dropCount。
    public static float salvoArmorReferenceScale(int dropCount) {
        return dropCount <= 1 ? 1.0F : (float) dropCount;
    }

    // 动态返航保留油量：max(RTB_FUEL_THRESHOLD_MB, ceil(distToCarrier / cruiseSpeedBpt * CRUISE_FUEL_MB_PER_TICK * 1.15))。
    public static int dynamicRtbFuelReserveMb(double distToCarrier, float cruiseSpeedBpt) {
        if (!Double.isFinite(distToCarrier) || distToCarrier <= 0.0
                || !Float.isFinite(cruiseSpeedBpt) || cruiseSpeedBpt <= 1.0E-4F) {
            return AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB;
        }
        double ticksHome = distToCarrier / cruiseSpeedBpt;
        int needed = (int) Math.ceil(ticksHome * AircraftCombatSpec.CRUISE_FUEL_MB_PER_TICK * RTB_FUEL_SAFETY_MARGIN);
        return Math.max(AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB, needed);
    }

    // 是否应继续复飞进入 REGROUP（而非直接 RTB）。
    public static boolean shouldEnterRegroup(int completedPasses, int maxPasses, int remainingAmmo,
                                             int minAmmoForNextPass, int remainingFuelMb, int rtbReserveMb) {
        if (maxPasses <= 1 || completedPasses >= maxPasses) return false;
        int requiredAmmo = Math.max(1, minAmmoForNextPass);
        if (remainingAmmo < requiredAmmo) return false;
        int safeReserve = Math.max(AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB, rtbReserveMb);
        return remainingFuelMb > safeReserve;
    }

    // 当前飞行态防空伤害/命中折算倍率（仅 REGROUP 乘 regroupAaHitMultiplier，默认 0.40F）。
    public static float aaExposureMultiplier(AircraftFlightState state, float regroupAaHitMultiplier) {
        if (state != AircraftFlightState.REGROUP) return 1.0F;
        if (!Float.isFinite(regroupAaHitMultiplier)) return DEFAULT_REGROUP_AA_HIT_MULTIPLIER;
        return Math.clamp(regroupAaHitMultiplier, 0.10F, 1.0F);
    }

    public static int defaultRippleIntervalTicks(AircraftRole role) {
        if (role == null) return 0;
        return switch (role) {
            case BOMBER -> 3;
            case TORPEDO_BOMBER -> 4;
            case FIGHTER -> 2;
            case RECONNAISSANCE -> 0;
        };
    }

    public static int defaultStrafeBurstCount(AircraftRole role) {
        return role == AircraftRole.FIGHTER ? 3 : 1;
    }
}
