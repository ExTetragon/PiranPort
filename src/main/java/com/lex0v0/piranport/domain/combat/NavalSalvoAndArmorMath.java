package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.ship.ShipSize;
import org.jetbrains.annotations.Nullable;

// 0.5.2 战斗核心纯领域数学：多联物理齐射拆伤与非线性护甲保底、40% 切弹快速退膛换弹、物理航弹提前量、舰型抗击退、重型 AP 过穿与高血线防瞬杀保底。
public final class NavalSalvoAndArmorMath {
    // 0.5.2-A 多联物理交汇齐射
    public static final float MULTI_BARREL_TURRET_SIGMA_MULT = 0.85F;
    public static final float MULTI_BARREL_INNER_SIGMA_DEG = 0.14F;
    public static final double BARREL_LATERAL_SPACING = 0.14;
    public static final float MULTI_BARREL_DAMAGE_COMPENSATION = 1.05F;

    // 0.5.2-B 切弹快速退膛换弹
    public static final float AMMO_SWITCH_RELOAD_RATIO = 0.40F;

    // 0.5.2-C 物理航弹提前量
    public static final int MAX_ESTIMATED_BOMB_FALL_TICKS = 80;

    // 0.5.2-D 舰型抗击退、重型 AP 过穿与高血线防瞬杀保底
    public static final double KNOCKBACK_RESIST_LARGE = 0.8;
    public static final double KNOCKBACK_RESIST_MEDIUM = 0.6;
    public static final double KNOCKBACK_RESIST_SMALL = 0.4;
    public static final float PLAYER_HEAVY_AP_REF_DAMAGE = 28.0F;
    public static final float HOSTILE_HEAVY_AP_REF_DAMAGE = 20.0F;
    public static final float HOSTILE_HEAVY_AP_SCALED_MIN_DAMAGE = 16.0F;
    public static final float HOSTILE_HEAVY_AP_VISUAL_SCALE = 1.28F;
    public static final float OVERPEN_ARMOR_THRESHOLD = 12.0F;
    public static final double OVERPEN_CHANCE = 0.75;
    public static final float OVERPEN_DAMAGE_MULTIPLIER = 0.25F;
    public static final float LETHAL_GUARD_HIGH_HP_RATIO = 0.70F;
    public static final float LETHAL_GUARD_SURVIVE_HP_RATIO = 0.15F;
    public static final int LETHAL_GUARD_SHIELD_TICKS = 10;

    // 多舰重叠防空池化衰减底数（默认 0.65；0.5.5 AIR_PRESSURE 词缀预留 0.72）。
    public static final double DEFAULT_POOLED_AA_DECAY = 0.65;
    public static final double AIR_PRESSURE_POOLED_AA_DECAY = 0.72;

    public record SwitchReloadPlan(long endTick, int durationTicks, boolean quickSwapApplied) {}

    public record LethalGuardResult(boolean triggered, float clampedDamage, float survivingHealth) {
        public static final LethalGuardResult NOT_TRIGGERED = new LethalGuardResult(false, 0.0F, 0.0F);
    }

    private NavalSalvoAndArmorMath() {}

    public static float perBarrelBaseDamage(float turretBaseDamage, int barrels) {
        if (!Float.isFinite(turretBaseDamage) || turretBaseDamage <= 0.0F) return 0.0F;
        if (barrels <= 1) return turretBaseDamage;
        return (turretBaseDamage * MULTI_BARREL_DAMAGE_COMPENSATION) / barrels;
    }

    public static float armorReferenceScale(float turretReferenceDamage, float shellBaseDamage) {
        if (!Float.isFinite(turretReferenceDamage) || !Float.isFinite(shellBaseDamage)
                || turretReferenceDamage <= 0.0F || shellBaseDamage <= 0.0F) {
            return 1.0F;
        }
        return Math.max(1.0F, turretReferenceDamage / shellBaseDamage);
    }

    // 用整座标定基伤算出原版非线性护甲减伤保留比例后再乘回单发伤害，避免拆伤打重甲额外掉伤 18%–29%。
    public static float scaledAfterArmorDamage(float preArmor, float referencePreArmor, float referenceAfterAbsorb) {
        if (!Float.isFinite(preArmor) || preArmor <= 0.0F) return 0.0F;
        float denom = Float.isFinite(referencePreArmor) && referencePreArmor > preArmor ? referencePreArmor : preArmor;
        if (!Float.isFinite(referenceAfterAbsorb) || referenceAfterAbsorb <= 0.0F) return 0.0F;
        float keepRatio = Math.clamp(referenceAfterAbsorb / denom, 0.0F, 1.0F);
        return Math.clamp(preArmor * keepRatio, 0.0F, preArmor);
    }

    public static double barrelLateralOffset(int barrelIndex, int barrelCount) {
        if (barrelCount <= 1) return 0.0;
        return (barrelIndex - (barrelCount - 1) * 0.5) * BARREL_LATERAL_SPACING;
    }

    // 多发 HE 破块节流：仅中心/首枚主弹允许破坏地形方块。
    public static int primaryTerrainShellIndex(int barrelCount) {
        return barrelCount <= 1 ? 0 : (barrelCount - 1) / 2;
    }

    public static SwitchReloadPlan computeAmmoSwitchReload(long now, long warmupEnd,
                                                           long currentReloadEnd, int currentReloadDuration,
                                                           int fullReloadTicks, boolean awaitingAmmoReload) {
        int safeFull = Math.max(1, fullReloadTicks);
        int targetDur = awaitingAmmoReload
                ? safeFull
                : Math.max(1, Math.round(safeFull * AMMO_SWITCH_RELOAD_RATIO));
        long start = Math.max(now, warmupEnd);
        long candidateEnd = start + targetDur;
        if (currentReloadEnd > candidateEnd) {
            return new SwitchReloadPlan(currentReloadEnd, Math.max(targetDur, currentReloadDuration), false);
        }
        return new SwitchReloadPlan(candidateEnd, targetDur, !awaitingAmmoReload);
    }

    // 与 AerialBombEntity.tick 离散步进对齐的自由落体预计着弹 tick 数。
    public static int estimateBombFallTicks(double releaseY, double targetY, double initialVy, float gravity) {
        if (!Double.isFinite(releaseY) || !Double.isFinite(targetY) || !Double.isFinite(initialVy)
                || !Float.isFinite(gravity) || gravity <= 1.0E-5F) {
            return 1;
        }
        double y = releaseY;
        double vy = initialVy;
        for (int t = 1; t <= MAX_ESTIMATED_BOMB_FALL_TICKS; t++) {
            y += vy;
            if (y <= targetY) {
                return t;
            }
            vy -= gravity;
        }
        return MAX_ESTIMATED_BOMB_FALL_TICKS;
    }

    public static double bombReleaseLeadDistance(double horizontalSpeed, int fallTicks) {
        if (!Double.isFinite(horizontalSpeed) || horizontalSpeed <= 0.0 || fallTicks <= 0) {
            return 0.0;
        }
        return horizontalSpeed * fallTicks;
    }

    public static double knockbackResistanceFor(@Nullable ShipSize size) {
        if (size == null) return 0.0;
        return switch (size) {
            case LARGE -> KNOCKBACK_RESIST_LARGE;
            case MEDIUM -> KNOCKBACK_RESIST_MEDIUM;
            case SMALL -> KNOCKBACK_RESIST_SMALL;
        };
    }

    public static boolean isHeavyApShell(boolean hostile, float turretReferenceDamage, float visualScale) {
        return isHeavyApShell(hostile, null, turretReferenceDamage, visualScale);
    }

    // 玩家侧优先以 GunClass == LARGE 判定重型 AP，避免 T3 283mm 重巡主炮误判过穿；无 gunClass 时回退基伤阈值。
    public static boolean isHeavyApShell(boolean hostile, @Nullable GunClass gunClass,
                                         float turretReferenceDamage, float visualScale) {
        if (!Float.isFinite(turretReferenceDamage) || turretReferenceDamage <= 0.0F) return false;
        if (!hostile) {
            return gunClass != null ? gunClass == GunClass.LARGE : turretReferenceDamage >= PLAYER_HEAVY_AP_REF_DAMAGE;
        }
        return turretReferenceDamage >= HOSTILE_HEAVY_AP_REF_DAMAGE
                || (turretReferenceDamage >= HOSTILE_HEAVY_AP_SCALED_MIN_DAMAGE
                && Float.isFinite(visualScale) && visualScale >= HOSTILE_HEAVY_AP_VISUAL_SCALE);
    }

    // 多舰重叠防空池化衰减：按对同一机群的副炮 AA DPS 降序排位 rankIndex (0, 1, 2...) 乘以 decay^rankIndex。
    public static double pooledAaDamageFactor(int rankIndex) {
        return pooledAaDamageFactor(rankIndex, DEFAULT_POOLED_AA_DECAY);
    }

    public static double pooledAaDamageFactor(int rankIndex, double decay) {
        if (rankIndex <= 0) return 1.0;
        if (!Double.isFinite(decay) || decay <= 0.0) return 0.0;
        double safeDecay = Math.min(1.0, decay);
        return Math.pow(safeDecay, rankIndex);
    }

    public static boolean isLightSmallAbyssalHull(@Nullable AbyssalHullClass hullClass) {
        return hullClass == AbyssalHullClass.DESTROYER
                || hullClass == AbyssalHullClass.SUBMARINE
                || hullClass == AbyssalHullClass.SUPPLY_SHIP;
    }

    // 严格仅限海战轻甲小船（排除一切原版生物），护甲 < 12 时 75% 概率过穿降至 25% 伤害。
    public static boolean shouldOverpenetrate(boolean heavyAp, boolean navalLightSmallTarget,
                                              float targetArmor, double rollUnit) {
        if (!heavyAp || !navalLightSmallTarget) return false;
        if (!Float.isFinite(targetArmor) || targetArmor >= OVERPEN_ARMOR_THRESHOLD) return false;
        if (!Double.isFinite(rollUnit)) return false;
        return rollUnit >= 0.0 && rollUnit < OVERPEN_CHANCE;
    }

    // 变身态高血线（>= 70% MaxHP）一次性防瞬杀保底：钳制至保留 max(1.0, 15% MaxHP)，先于自动损管触发。
    public static LethalGuardResult evaluateHighHpLethalProtection(float currentHealth, float maxHealth,
                                                                   float postMitigationDamage,
                                                                   boolean transformed,
                                                                   boolean bypassesInvulnerability) {
        if (!transformed || bypassesInvulnerability) return LethalGuardResult.NOT_TRIGGERED;
        if (!Float.isFinite(currentHealth) || !Float.isFinite(maxHealth) || !Float.isFinite(postMitigationDamage)
                || maxHealth <= 1.0F || currentHealth <= 0.0F || postMitigationDamage <= 0.0F) {
            return LethalGuardResult.NOT_TRIGGERED;
        }
        if (currentHealth < maxHealth * LETHAL_GUARD_HIGH_HP_RATIO) {
            return LethalGuardResult.NOT_TRIGGERED;
        }
        if (currentHealth - postMitigationDamage > 0.0F) {
            return LethalGuardResult.NOT_TRIGGERED;
        }
        float survive = Math.min(currentHealth, Math.max(1.0F, maxHealth * LETHAL_GUARD_SURVIVE_HP_RATIO));
        float clamped = Math.max(0.0F, currentHealth - survive);
        return new LethalGuardResult(true, clamped, survive);
    }
}
