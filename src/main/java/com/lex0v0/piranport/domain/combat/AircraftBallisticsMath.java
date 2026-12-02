package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import java.util.function.BiPredicate;

// 舰载机纯领域数学模块：视觉僚机分段、血量载荷分档、返航/击落耐久清算、16.5 b/s 速度前馈与半翼展扫掠区块门禁。
public final class AircraftBallisticsMath {
    public static final double WINGSPAN_HALF_RADIUS = 1.0;
    public static final double ESCORT_LEAD_DISTANCE = 8.0;
    public static final double ESCORT_STANDBY_OFFSET = 20.0;
    public static final int ESCORT_STANDBY_MAX_TICKS = 240;
    public static final double STRAFE_MAX_LOCK_RANGE = 96.0;
    public static final double RECON_DEFAULT_SKY_STATION_RANGE = 72.0;
    public static final double RECON_RELAY_MAX_RANGE = 128.0;
    public static final double RECON_ALTITUDE_ABOVE_WATER = 16.0;
    public static final long COMBAT_DISCONNECT_PENALTY_TICKS = 200L;
    public static final double RTB_DAMAGE_DURABILITY_RATIO = 0.25;
    public static final double MAX_SORTIE_DURABILITY_RATIO = 0.30;
    public static final double RTB_LANDING_RADIUS = 4.2;

    // 原型深海轻母任务机冻结参数。
    public static final float ABYSSAL_STRIKE_HP = 18.0F;
    public static final float ABYSSAL_STRIKE_SPEED = 1.15F;
    public static final float ABYSSAL_STRIKE_BOMB_DAMAGE = 10.0F;
    public static final int ABYSSAL_STRIKE_BOMB_COUNT = 2;
    public static final float ABYSSAL_STRIKE_SPLASH_RADIUS = 1.8F;
    public static final float ABYSSAL_ESCORT_HP = 20.0F;
    public static final float ABYSSAL_ESCORT_SPEED = 1.45F;
    public static final int ABYSSAL_ESCORT_PATROL_TICKS = 240;

    private AircraftBallisticsMath() {}

    // 按剩余战斗血量分段渲染 1–3 架视觉僚机。
    public static int visualWingmenCount(AircraftRole role, float remainingHp, float maxHp) {
        if (remainingHp <= 0.0F || maxHp <= 0.0F) return 0;
        if (role == AircraftRole.RECONNAISSANCE) return 1;
        if (role == AircraftRole.TORPEDO_BOMBER) {
            if (remainingHp > maxHp * (2.0F / 3.0F)) return 3;
            if (remainingHp > maxHp * (1.0F / 3.0F)) return 2;
            return 1;
        }
        // FIGHTER / BOMBER (24 HP)：>16 -> 3，>8 -> 2，<=8 -> 1。
        float step = maxHp / 3.0F;
        if (remainingHp > step * 2.0F) return 3;
        if (remainingHp > step) return 2;
        return 1;
    }

    // 按当前血量档计算单波最大可投放载荷上限（B-25 3 档：>16->3, >8->2, <=8->1；Tu-91 2 档：>=11->2, <11->1）。
    public static int payloadCapForHealth(AircraftRole role, float remainingHp, float maxHp) {
        if (remainingHp <= 0.0F) return 0;
        return switch (role) {
            case BOMBER -> remainingHp > 16.0F ? 3 : (remainingHp > 8.0F ? 2 : 1);
            case TORPEDO_BOMBER -> remainingHp >= 11.0F ? 2 : 1;
            case FIGHTER -> 2;
            case RECONNAISSANCE -> 0;
        };
    }

    public static int actualDropCount(AircraftRole role, int remainingAmmo, float remainingHp, float maxHp) {
        if (remainingAmmo <= 0 || remainingHp <= 0.0F) return 0;
        return Math.min(remainingAmmo, payloadCapForHealth(role, remainingHp, maxHp));
    }

    // 正常 RTB 着舰或非战斗安全回收耐久扣减：无伤扣 1 点；有伤按 ceil((maxHp - remHp)/maxHp * 0.25 * maxDurability) 且封顶 30%。
    public static int computeRtbDurabilityLoss(float remainingHp, float maxHp, int maxDurability) {
        if (maxDurability <= 0) return 0;
        if (maxHp <= 0.0F) return 1;
        float clampedRem = Math.clamp(remainingHp, 0.0F, maxHp);
        float lost = maxHp - clampedRem;
        if (lost <= 1.0E-4F) {
            return 1;
        }
        int cap = computeShotDownDurabilityLoss(maxDurability);
        int raw = (int) Math.ceil((lost / maxHp) * RTB_DAMAGE_DURABILITY_RATIO * maxDurability);
        return Math.clamp(Math.max(1, raw), 1, Math.max(1, cap));
    }

    // 被击落 / 油尽迫降 / 战斗 10s 内异常离场惩罚：扣除装备最大耐久 30%（1561 -> 468 点）。
    public static int computeShotDownDurabilityLoss(int maxDurability) {
        if (maxDurability <= 0) return 0;
        return Math.max(1, (int) Math.floor(maxDurability * MAX_SORTIE_DURABILITY_RATIO));
    }

    // 槽位返航整备冷却（100t；不适配软惩罚 135t）。
    public static int computeTurnaroundTicks(int baseTicks, boolean unfit) {
        int base = Math.max(1, baseTicks);
        return unfit ? (int) Math.round(base * RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER) : base;
    }

    // 16.5 b/s 高速母舰前馈目标点预测（单位：格/tick），避免 CAP/RTB 永远被全速航母甩在身后。
    public static double[] predictCarrierInterceptPoint(
            double planeX, double planeY, double planeZ,
            double carrierX, double carrierY, double carrierZ,
            double carrierVx, double carrierVy, double carrierVz,
            double planeSpeedBpt, double maxLeadTicks) {
        double dx = carrierX - planeX;
        double dy = carrierY - planeY;
        double dz = carrierZ - planeZ;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double speed = Math.max(0.2, planeSpeedBpt);
        double leadTicks = Math.min(Math.max(0.0, maxLeadTicks), dist / speed);
        return new double[] {
                carrierX + carrierVx * leadTicks,
                carrierY + carrierVy * leadTicks,
                carrierZ + carrierVz * leadTicks
        };
    }

    // 带 1.0 格半翼展半径的扫掠线段区块加载检查（绝不触发未加载区块强载）。
    public static boolean allWingSpanChunksMatch(
            double x0, double z0, double x1, double z1,
            double halfWingspan, BiPredicate<Integer, Integer> chunkLoaded) {
        double margin = Math.max(0.0, halfWingspan);
        int minCx = ((int) Math.floor(Math.min(x0, x1) - margin)) >> 4;
        int maxCx = ((int) Math.floor(Math.max(x0, x1) + margin)) >> 4;
        int minCz = ((int) Math.floor(Math.min(z0, z1) - margin)) >> 4;
        int maxCz = ((int) Math.floor(Math.max(z0, z1) + margin)) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!chunkLoaded.test(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }
}
