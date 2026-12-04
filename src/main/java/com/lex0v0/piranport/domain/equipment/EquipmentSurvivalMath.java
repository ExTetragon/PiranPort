package com.lex0v0.piranport.domain.equipment;

import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.ship.ShipType;

// 装备生存闭环纯领域数学与常量表：集中管理抗冲击公式、被动叠加曲线、航速硬顶、快修/损管参数与维修计价。
public final class EquipmentSurvivalMath {
    // 抗冲击减伤层常量（方案 A：EHP = 1 + P/20，硬封顶 50%，保底 >= 1.0F）。
    public static final double NAVAL_MITIGATION_HALF_POINT = 20.0;
    public static final double NAVAL_MITIGATION_CAP = 0.50;
    public static final float NAVAL_MITIGATION_MIN_DAMAGE = 1.0F;

    // 先进型动力系统参数与水面航速硬上限。
    public static final double PROPULSION_SPEED_BONUS = 1.2;
    public static final double WATER_CRUISE_SPEED_CAP_BPS = 13.0;
    public static final double WATER_SPRINT_SPEED_CAP_BPS = 16.5;
    public static final double PROPULSION_CRUISE_BLOCKS_PER_WEAR = 150.0;
    public static final double PROPULSION_SPRINT_BLOCKS_PER_WEAR = 75.0;

    // 雷达与声呐边际递减曲线参数。
    public static final double RADAR_MAX_LOCK_RANGE = 128.0;
    public static final double RADAR_RANGE_STEP = 48.0;
    public static final double RADAR_CONVERGE_STEP = 2.0;
    public static final double RADAR_SECONDARY_RANGE_STEP = 6.0;
    public static final double SONAR_BASE_UNDERWATER_RANGE = 40.0;
    public static final double SONAR_RANGE_STEP = 16.0;
    public static final double SONAR_MAX_UNDERWATER_RANGE = 64.0;
    public static final int SENSOR_TRACKING_TICKS_PER_WEAR = 400;

    // 快修与损管核心常量。
    public static final float QUICK_REPAIR_HEAL = 8.0F;
    public static final int QUICK_REPAIR_FOOD = 2;
    public static final float QUICK_REPAIR_SATURATION = 4.0F;
    public static final float DAMAGE_CONTROL_INSTANT_RATIO = 0.50F;
    public static final float DAMAGE_CONTROL_REGEN_RATIO = 0.50F;
    public static final int DAMAGE_CONTROL_REGEN_DURATION_TICKS = 200;
    public static final int DAMAGE_CONTROL_REGEN_INTERVAL_TICKS = 5;
    public static final int DAMAGE_CONTROL_SHIELD_TICKS = 10;
    public static final int DAMAGE_CONTROL_FIRE_RESIST_TICKS = 300;
    public static final long DAMAGE_CONTROL_COOLDOWN_TICKS = 1200L;

    // 0.2.13 变身 10s 截断血量存返恢复与战斗态补油判定窗口常量。
    public static final int TRANSFORM_REGEN_DURATION_TICKS = 200;
    public static final int TRANSFORM_REGEN_INTERVAL_TICKS = 5;
    public static final long COMBAT_HURT_WINDOW_TICKS = 200L;

    // 开发工厂维修计价常量。
    public static final int DEFAULT_RECIPE_FUEL = 200;
    public static final int DEFAULT_RECIPE_STEEL_INGOTS = 2;
    public static final int DEFAULT_RECIPE_ALUMINUM_INGOTS = 1;
    public static final double REPAIR_COST_RATIO = 0.50;
    public static final int MIN_REPAIR_FUEL_MB = 50;
    public static final int MIN_DISCOUNTED_REPAIR_FUEL_MB = 35;
    public static final int MAX_ENGINEERING_NODE_LEVEL = 3;

    public record RepairCost(int fuelMb, int steelNuggets, int aluminumNuggets) {
        public static final RepairCost ZERO = new RepairCost(0, 0, 0);

        public RepairCost {
            fuelMb = Math.max(0, fuelMb);
            steelNuggets = Math.max(0, steelNuggets);
            aluminumNuggets = Math.max(0, aluminumNuggets);
        }

        public RepairCost add(RepairCost other) {
            if (other == null) return this;
            return new RepairCost(
                    fuelMb + other.fuelMb,
                    steelNuggets + other.steelNuggets,
                    aluminumNuggets + other.aluminumNuggets);
        }

        public boolean isZero() {
            return fuelMb == 0 && steelNuggets == 0 && aluminumNuggets == 0;
        }
    }

    private EquipmentSurvivalMath() {}

    public static double armorToughnessBonus(ArmorClass armorClass) {
        if (armorClass == null) return 0.0;
        return switch (armorClass) {
            case SMALL -> 1.0;
            case MEDIUM -> 2.0;
            case LARGE -> 4.0;
        };
    }

    public static double armorImpactPoints(ArmorClass armorClass) {
        if (armorClass == null) return 0.0;
        return switch (armorClass) {
            case SMALL -> 2.0;
            case MEDIUM -> 4.0;
            case LARGE -> 6.0;
        };
    }

    public static double armorToughnessBonus(EquipmentDefinition definition) {
        return definition == null ? 0.0 : definition.armorClass().map(EquipmentSurvivalMath::armorToughnessBonus).orElse(0.0);
    }

    public static double armorImpactPoints(EquipmentDefinition definition) {
        return definition == null ? 0.0 : definition.armorClass().map(EquipmentSurvivalMath::armorImpactPoints).orElse(0.0);
    }

    // 抗冲击减伤率：P_eff = P * (1 - armorIgnore)，双曲饱和并硬封顶 50%。
    public static double navalMitigation(double armorPoints, float armorIgnore) {
        if (armorPoints <= 0.0) return 0.0;
        double effectivePoints = armorPoints * (1.0 - Math.clamp(armorIgnore, 0.0F, 1.0F));
        return effectivePoints <= 0.0 ? 0.0 : Math.min(NAVAL_MITIGATION_CAP, effectivePoints / (effectivePoints + NAVAL_MITIGATION_HALF_POINT));
    }

    // 应用舰装抗冲击减伤：所有非零伤害保底不低于 min(原伤, 1.0F)。
    public static float applyNavalMitigation(float incomingDamage, double armorPoints, float armorIgnore) {
        if (incomingDamage <= 0.0F) return incomingDamage;
        double mitigation = navalMitigation(armorPoints, armorIgnore);
        if (mitigation <= 0.0) return incomingDamage;
        return Math.max(Math.min(incomingDamage, NAVAL_MITIGATION_MIN_DAMAGE), (float) (incomingDamage * (1.0 - mitigation)));
    }

    // 快修自动触发血量阈值：缺血 >= 8 或血量 <= 50% 取高者，且必须实际缺血。
    public static boolean shouldAutoQuickRepair(float currentHealth, float maxHealth) {
        if (currentHealth <= 0.0F || maxHealth <= 0.0F || currentHealth >= maxHealth) return false;
        return currentHealth <= Math.max(maxHealth - QUICK_REPAIR_HEAL, maxHealth * 0.5F);
    }

    // 变身 10s 整备恢复预算：首次/满血退变身/重生（savedTruncatedBonus < 0）享受完整上限增量，否则严格以截断值封顶，杜绝切态刷血。
    public static float computeTransformRegenBudget(float maxHealthIncrement, float savedTruncatedBonus) {
        if (maxHealthIncrement <= 0.0F) return 0.0F;
        if (savedTruncatedBonus < 0.0F) return maxHealthIncrement;
        return Math.min(maxHealthIncrement, savedTruncatedBonus);
    }

    // 水面巡航与冲刺速率（含硬上限与超重倍率）。
    public static double cappedWaterSpeed(double rawBaseSpeed, double gearMultiplier, double overweightSpeedMultiplier) {
        if (rawBaseSpeed <= 0.0 || gearMultiplier <= 0.0) return 0.0;
        double geared = Math.min(WATER_SPRINT_SPEED_CAP_BPS, Math.min(WATER_CRUISE_SPEED_CAP_BPS, rawBaseSpeed) * gearMultiplier);
        return Math.max(0.0, geared * Math.clamp(overweightSpeedMultiplier, 0.1, 1.0));
    }

    // 边际递减等比有效件数 E(n) = 2 - 2^(1-n)（0->0, 1->1.0, 2->1.5, 3->1.75, 4->1.875）。
    public static double diminishingEffectiveCount(int count) {
        if (count <= 0) return 0.0;
        return 2.0 - Math.pow(0.5, count - 1);
    }

    public static double radarMaxLockRange(int radarCount) {
        double e = diminishingEffectiveCount(radarCount);
        return Math.min(RADAR_MAX_LOCK_RANGE, LockSensorProfile.OPTICAL_MAX_LOCK_RANGE + RADAR_RANGE_STEP * e);
    }

    public static float radarConvergeMultiplier(int radarCount) {
        return (float) (1.0 + RADAR_CONVERGE_STEP * diminishingEffectiveCount(radarCount));
    }

    public static double radarSecondaryRange(int radarCount) {
        return LockSensorProfile.OPTICAL_SECONDARY_RANGE + RADAR_SECONDARY_RANGE_STEP * diminishingEffectiveCount(radarCount);
    }

    public static double sonarUnderwaterRange(int sonarCount) {
        if (sonarCount <= 0) return 0.0;
        double e = diminishingEffectiveCount(sonarCount);
        return Math.min(SONAR_MAX_UNDERWATER_RANGE, SONAR_BASE_UNDERWATER_RANGE + SONAR_RANGE_STEP * (e - 1.0));
    }

    public static LockSensorProfile sensorProfile(int radarCount, int sonarCount) {
        int r = Math.max(0, radarCount);
        int s = Math.max(0, sonarCount);
        if (r == 0 && s == 0) return LockSensorProfile.OPTICAL_DEFAULT;
        return new LockSensorProfile(
                radarMaxLockRange(r),
                radarConvergeMultiplier(r),
                s > 0,
                sonarUnderwaterRange(s),
                radarSecondaryRange(r));
    }

    // 单件装备维修费用（精确到钢粒/铝粒与 mB 燃油，1 锭 = 9 粒）。
    public static RepairCost computeRepairCost(int damage, int maxDamage, int recipeFuel,
                                               int recipeSteelIngots, int recipeAluminumIngots) {
        return computeRepairCost(damage, maxDamage, recipeFuel, recipeSteelIngots, recipeAluminumIngots, 0);
    }

    public static RepairCost computeRepairCost(int damage, int maxDamage, int recipeFuel,
                                               int recipeSteelIngots, int recipeAluminumIngots,
                                               int precisionMaintenanceLevel) {
        int level = Math.clamp(precisionMaintenanceLevel, 0, MAX_ENGINEERING_NODE_LEVEL);
        return computeRepairCostWithDelta(damage, maxDamage, recipeFuel, recipeSteelIngots, recipeAluminumIngots,
                -0.10 * level);
    }

    public static RepairCost computeRepairCostWithDelta(int damage, int maxDamage, int recipeFuel,
                                                        int recipeSteelIngots, int recipeAluminumIngots,
                                                        double repairCostDelta) {
        if (damage <= 0 || maxDamage <= 0) return RepairCost.ZERO;
        double discount = Math.clamp(1.0 + repairCostDelta, 0.10, 10.0);
        int minFuel = Math.max(MIN_DISCOUNTED_REPAIR_FUEL_MB, (int) Math.ceil(MIN_REPAIR_FUEL_MB * discount));
        double ratio = Math.min(1.0, (double) damage / maxDamage);
        int fuel = recipeFuel > 0
                ? Math.max(minFuel, (int) Math.ceil(recipeFuel * ratio * REPAIR_COST_RATIO * discount))
                : 0;
        int steel = recipeSteelIngots > 0
                ? Math.max(1, (int) Math.ceil(recipeSteelIngots * 9.0 * ratio * REPAIR_COST_RATIO * discount))
                : 0;
        int aluminum = recipeAluminumIngots > 0
                ? Math.max(1, (int) Math.ceil(recipeAluminumIngots * 9.0 * ratio * REPAIR_COST_RATIO * discount))
                : 0;
        return new RepairCost(fuel, steel, aluminum);
    }

    public record SalvageMetalYield(int steelNuggets, int aluminumNuggets) {
        public static final SalvageMetalYield ZERO = new SalvageMetalYield(0, 0);

        public SalvageMetalYield add(SalvageMetalYield other) {
            return new SalvageMetalYield(steelNuggets + other.steelNuggets, aluminumNuggets + other.aluminumNuggets);
        }

        public boolean isZero() {
            return steelNuggets == 0 && aluminumNuggets == 0;
        }
    }

    public static SalvageMetalYield computeSalvageMetal(int damage, int maxDamage,
            int recipeSteelIngots, int recipeAluminumIngots, int dismantlingLevel) {
        return computeSalvageMetalWithBonus(damage, maxDamage, recipeSteelIngots, recipeAluminumIngots,
                0.10 * Math.clamp(dismantlingLevel, 0, MAX_ENGINEERING_NODE_LEVEL));
    }

    public static SalvageMetalYield computeSalvageMetalWithBonus(int damage, int maxDamage,
            int recipeSteelIngots, int recipeAluminumIngots, double salvageMetalBonus) {
        double remaining = maxDamage <= 0 ? 0.0 : (double) (maxDamage - Math.clamp(damage, 0, maxDamage)) / maxDamage;
        double factor = Math.max(0.0, (0.10 + 0.14 * remaining) * Math.max(0.0, 1.0 + salvageMetalBonus));
        int steel = recipeSteelIngots > 0 ? (int) Math.floor(recipeSteelIngots * 9.0 * factor) : 0;
        int aluminum = recipeAluminumIngots > 0 ? (int) Math.floor(recipeAluminumIngots * 9.0 * factor) : 0;
        return new SalvageMetalYield(steel, aluminum);
    }

    public record BlueprintDropSpec(int guaranteedCount, double bonusChance) {
        public double expectedCount() {
            return guaranteedCount + bonusChance;
        }

        public int roll(double randomUnit) {
            return guaranteedCount + (randomUnit >= 0.0 && randomUnit < bonusChance ? 1 : 0);
        }
    }

    public static BlueprintDropSpec salvageBlueprintSpec(NavalTier tier, int dismantlingLevel) {
        int level = Math.clamp(dismantlingLevel, 0, MAX_ENGINEERING_NODE_LEVEL);
        double bonus = switch (tier) {
            case T2 -> 0.10 * level;
            case T3 -> level == 3 ? 0.50 : 0.15 * level;
            case T4 -> 0.20 * level;
            default -> 0.0;
        };
        return salvageBlueprintSpecWithBonus(tier, bonus);
    }

    public static BlueprintDropSpec salvageBlueprintSpecWithBonus(NavalTier tier, double tierBonus) {
        if (tier == null || tier == NavalTier.COMMON_1 || tier == NavalTier.UNCOMMON_2 || tier == NavalTier.T1) {
            return new BlueprintDropSpec(0, 0.0);
        }
        double baseExpected = switch (tier) {
            case T2 -> 0.30;
            case T3 -> 0.65;
            case T4 -> 2.00;
            default -> 0.0;
        };
        double bonus = Double.isFinite(tierBonus) ? Math.max(0.0, tierBonus) : 0.0;
        long bps = Math.round((baseExpected + bonus) * 10000.0);
        int guaranteed = (int) (bps / 10000L);
        double frac = (bps % 10000L) / 10000.0;
        return new BlueprintDropSpec(guaranteed, frac);
    }

    public static double expectedSalvageBlueprints(NavalTier tier, int dismantlingLevel) {
        return salvageBlueprintSpec(tier, dismantlingLevel).expectedCount();
    }

    public static int rollSalvageBlueprints(NavalTier tier, int dismantlingLevel, double randomUnit) {
        return salvageBlueprintSpec(tier, dismantlingLevel).roll(randomUnit);
    }
}
