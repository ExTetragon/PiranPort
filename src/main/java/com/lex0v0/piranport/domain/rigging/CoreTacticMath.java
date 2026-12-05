package com.lex0v0.piranport.domain.rigging;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 单核熟练度成长、10 门舰R机制错位核心战术与学院消费的纯领域公式收口（零游戏运行时/客户端依赖，支持 JUnit 5 全覆盖）。
public final class CoreTacticMath {
    public static final int PROFICIENCY_MAX = 200;
    public static final int PROFICIENCY_ELITE_THRESHOLD = 100;
    public static final int PROFICIENCY_ACE_THRESHOLD = 200;
    public static final int PROFICIENCY_MILLI_UNIT = 1000;
    public static final double HIGH_TIER_GAIN_SCALE = 0.65;

    public static final int TRAINING_MAX = 1000;
    public static final int XP_BOOST_COST = 80;
    public static final int XP_BOOST_GAIN = 250;
    public static final int FULL_GRADUATE_XP = 320;

    public static final int DRILL_XP_COST = 120;
    public static final int DRILL_FUEL_MB = 500;
    public static final int DRILL_AMMO_COUNT = 8;
    public static final int DRILL_PROFICIENCY_GAIN = 10;
    public static final int DRILL_TRAINING_GAIN = 100;

    public static final double SAILING_STEP_BLOCKS = 200.0;
    public static final int SAILING_PROFICIENCY_MILLI = 1000;
    public static final int SAILING_TRAINING_GAIN = 35;

    public static final double FUEL_FLOOR_MULTIPLIER = 0.60;

    // 10 门核心战术权威 ID
    public static final ResourceLocation LAND_NAVIGATION = id("land_navigation");
    public static final ResourceLocation ASSAULT_FORMATION = id("assault_formation");
    public static final ResourceLocation CROSSING_THE_T = id("crossing_the_t");
    public static final ResourceLocation HIGH_ANGLE_EVASION = id("high_angle_evasion");
    public static final ResourceLocation TORPEDO_AMBUSH = id("torpedo_ambush");
    public static final ResourceLocation AIR_SUPREMACY = id("air_supremacy");
    public static final ResourceLocation AA_BARRAGE = id("aa_barrage");
    public static final ResourceLocation AMMO_READINESS = id("ammo_readiness");
    public static final ResourceLocation UNSINKABLE_LEGEND = id("unsinkable_legend");
    public static final ResourceLocation LIGHT_EQUIPMENT = id("light_equipment");

    // 10 门机制错位战术核心参数常数
    public static final float SPRINT_MAIN_GUN_DISPERSION_PENALTY = 1.25F;
    public static final float ASSAULT_FORMATION_DAMAGE_MULT = 0.75F;

    public static final double CROSSING_THE_T_MIN_RANGE = 36.0;
    public static final double CROSSING_THE_T_MIN_STRAFE_SPEED = 0.08;
    public static final float CROSSING_THE_T_AP_IGNORE_BONUS = 0.15F;
    public static final float CROSSING_THE_T_AP_IGNORE_CAP = 0.95F;
    public static final int CROSSING_THE_T_VULN_TICKS = 80;
    public static final float CROSSING_THE_T_VULN_DAMAGE_MULT = 1.12F;

    public static final int HIGH_ANGLE_EVASION_COOLDOWN_TICKS = 300;
    public static final int HIGH_ANGLE_EVASION_DURATION_TICKS = 60;
    public static final double HIGH_ANGLE_EVASION_SPEED_MULT = 1.28;
    public static final float HIGH_ANGLE_EVASION_QUICK_REPAIR_MISSING_RATIO = 0.30F;

    public static final float TORPEDO_AMBUSH_DAMAGE_MULT = 1.25F;
    public static final double TORPEDO_AMBUSH_FLOODING_MULT = 1.35;
    public static final int TORPEDO_AMBUSH_SUB_REVEAL_TICKS = 40;

    public static final float AIR_SUPREMACY_FIRST_PASS_AA_MULT = 0.65F;
    public static final double AIR_SUPREMACY_TURNAROUND_MULT = 0.70;

    public static final double AA_BARRAGE_SECONDARY_RELOAD_MULT = 0.50;
    public static final float AA_BARRAGE_PROX_RADIUS_MULT = 1.25F;
    public static final double AA_BARRAGE_MK10_REFUND_RATIO = 0.30;
    public static final double AA_BARRAGE_AIRCRAFT_ALERT_RANGE = 64.0;

    public static final int AMMO_READINESS_COOLDOWN_TICKS = 120;
    public static final double AMMO_READINESS_RELOAD_REFUND_RATIO = 0.35;
    public static final double AMMO_READINESS_FREE_SHOT_CHANCE = 0.25;

    public static final float UNSINKABLE_HP_RATIO_THRESHOLD = 0.35F;
    public static final double UNSINKABLE_RELOAD_MULT = 0.80;
    public static final double UNSINKABLE_ANTI_SHOCK_CAP = 0.60;
    public static final double DEFAULT_ANTI_SHOCK_CAP = 0.50;

    public static final double LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT = 1.18;
    public static final float LIGHT_EQUIPMENT_UNFIT_DISPERSION_MULT = 1.25F;
    public static final double LIGHT_EQUIPMENT_OUT_OF_COMBAT_FUEL_MULT = 0.88;

    private static final List<CoreTacticDefinition.ItemCost> UTILITY_ENROLL_COSTS = List.of(
            new CoreTacticDefinition.ItemCost(id("steel_ingot"), 4),
            new CoreTacticDefinition.ItemCost(id("aluminum_ingot"), 2),
            new CoreTacticDefinition.ItemCost(ResourceLocation.withDefaultNamespace("book"), 1));

    private static final List<CoreTacticDefinition.ItemCost> COMBAT_ENROLL_COSTS = List.of(
            new CoreTacticDefinition.ItemCost(id("naval_trophy"), 4),
            new CoreTacticDefinition.ItemCost(ResourceLocation.withDefaultNamespace("book"), 1));

    public static final List<CoreTacticDefinition> BUILTIN_TACTICS = List.of(
            builtin(LAND_NAVIGATION, CoreTacticDefinition.Category.NAVIGATION, 1, UTILITY_ENROLL_COSTS,
                    Map.of("land_navigation", 1.0)),
            builtin(ASSAULT_FORMATION, CoreTacticDefinition.Category.COMBAT, 2, COMBAT_ENROLL_COSTS,
                    Map.of("sprint_damage_mult", 0.75, "exempt_sprint_dispersion", 1.0)),
            builtin(CROSSING_THE_T, CoreTacticDefinition.Category.COMBAT, 3, COMBAT_ENROLL_COSTS,
                    Map.of("min_range", 36.0, "ap_ignore_bonus", 0.15, "he_vuln_mult", 1.12)),
            builtin(HIGH_ANGLE_EVASION, CoreTacticDefinition.Category.SURVIVAL, 4, COMBAT_ENROLL_COSTS,
                    Map.of("speed_mult", 1.28, "duration_ticks", 60.0, "cooldown_ticks", 300.0,
                            "quick_repair_missing_ratio", 0.30)),
            builtin(TORPEDO_AMBUSH, CoreTacticDefinition.Category.COMBAT, 5, COMBAT_ENROLL_COSTS,
                    Map.of("damage_mult", 1.25, "flooding_mult", 1.35, "sub_reveal_ticks", 40.0)),
            builtin(AIR_SUPREMACY, CoreTacticDefinition.Category.COMBAT, 6, COMBAT_ENROLL_COSTS,
                    Map.of("aa_damage_mult", 0.65, "turnaround_mult", 0.70)),
            builtin(AA_BARRAGE, CoreTacticDefinition.Category.COMBAT, 7, COMBAT_ENROLL_COSTS,
                    Map.of("secondary_reload_mult", 0.50, "aa_prox_mult", 1.25, "mk10_refund_ratio", 0.30)),
            builtin(AMMO_READINESS, CoreTacticDefinition.Category.COMBAT, 8, COMBAT_ENROLL_COSTS,
                    Map.of("reload_refund_ratio", 0.35, "free_shot_chance", 0.25, "cooldown_ticks", 120.0)),
            builtin(UNSINKABLE_LEGEND, CoreTacticDefinition.Category.SURVIVAL, 9, COMBAT_ENROLL_COSTS,
                    Map.of("hp_threshold", 0.35, "reload_mult", 0.80, "anti_shock_cap", 0.60)),
            builtin(LIGHT_EQUIPMENT, CoreTacticDefinition.Category.FIT, 10, UTILITY_ENROLL_COSTS,
                    Map.of("unfit_reload_mult", 1.18, "unfit_dispersion_mult", 1.25, "cruise_fuel_mult", 0.88))
    );

    public record KillProgression(int proficiencyMilli, int trainingGain) {
        public static final KillProgression ZERO = new KillProgression(0, 0);
        public boolean isNonZero() { return proficiencyMilli > 0 || trainingGain > 0; }
    }

    public record ProficiencyAdvance(int newProficiency, int newRemainder, int gainedWholePoints) {}

    private CoreTacticMath() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    private static CoreTacticDefinition builtin(
            ResourceLocation id, CoreTacticDefinition.Category cat, int sortOrder,
            List<CoreTacticDefinition.ItemCost> costs, Map<String, Double> effects) {
        String base = "tactic.piranport." + id.getPath();
        return new CoreTacticDefinition(id, cat, base, base + ".summary", base + ".trigger", base + ".desc",
                sortOrder, costs, effects);
    }

    public static int slotLimitForProficiency(int proficiency) {
        int p = Math.clamp(proficiency, 0, PROFICIENCY_MAX);
        if (p >= PROFICIENCY_ACE_THRESHOLD) return 3;
        if (p >= PROFICIENCY_ELITE_THRESHOLD) return 2;
        return 1;
    }

    public static int proficiencyTier(int proficiency) {
        int p = Math.clamp(proficiency, 0, PROFICIENCY_MAX);
        if (p >= PROFICIENCY_ACE_THRESHOLD) return 2;
        if (p >= PROFICIENCY_ELITE_THRESHOLD) return 1;
        return 0;
    }

    public static double proficiencyReloadMultiplier(int proficiency) {
        int p = Math.clamp(proficiency, 0, PROFICIENCY_MAX);
        if (p >= PROFICIENCY_ACE_THRESHOLD) return 0.90;
        if (p >= PROFICIENCY_ELITE_THRESHOLD) return 0.95;
        return 1.00;
    }

    public static double proficiencyFuelMultiplier(int proficiency) {
        int p = Math.clamp(proficiency, 0, PROFICIENCY_MAX);
        if (p >= PROFICIENCY_ACE_THRESHOLD) return 0.90;
        if (p >= PROFICIENCY_ELITE_THRESHOLD) return 0.95;
        return 1.00;
    }

    public static int applyProficiencyGainScaling(int currentProficiency, int baseMilli) {
        if (baseMilli <= 0 || currentProficiency >= PROFICIENCY_MAX) return 0;
        if (currentProficiency >= PROFICIENCY_ELITE_THRESHOLD) {
            return Math.max(1, (int) Math.round(baseMilli * HIGH_TIER_GAIN_SCALE));
        }
        return baseMilli;
    }

    public static ProficiencyAdvance advanceProficiency(int currentProficiency, int currentRemainder, int baseMilli, boolean applyHighTierScaling) {
        int prof = Math.clamp(currentProficiency, 0, PROFICIENCY_MAX);
        int rem = Math.clamp(currentRemainder, 0, PROFICIENCY_MILLI_UNIT - 1);
        if (prof >= PROFICIENCY_MAX || baseMilli <= 0) {
            return new ProficiencyAdvance(prof, prof >= PROFICIENCY_MAX ? 0 : rem, 0);
        }
        int delta = applyHighTierScaling ? applyProficiencyGainScaling(prof, baseMilli) : baseMilli;
        int total = rem + delta;
        int addWhole = total / PROFICIENCY_MILLI_UNIT;
        int nextRem = total % PROFICIENCY_MILLI_UNIT;
        int nextProf = Math.min(PROFICIENCY_MAX, prof + addWhole);
        if (nextProf >= PROFICIENCY_MAX) {
            nextRem = 0;
        }
        return new ProficiencyAdvance(nextProf, nextRem, nextProf - prof);
    }

    public static int computeInstantGraduateXp(int currentProgress) {
        int rem = Math.clamp(TRAINING_MAX - Math.clamp(currentProgress, 0, TRAINING_MAX), 0, TRAINING_MAX);
        if (rem <= 0) return 0;
        return (int) Math.ceil(rem * (double) FULL_GRADUATE_XP / (double) TRAINING_MAX);
    }

    public static double combinedFuelMultiplier(double engineeringFuelMult, int proficiency, boolean lightEquipOutOfCombatCruise) {
        double eng = Double.isFinite(engineeringFuelMult) && engineeringFuelMult > 0.0 ? engineeringFuelMult : 1.0;
        double raw = eng * proficiencyFuelMultiplier(proficiency)
                * (lightEquipOutOfCombatCruise ? LIGHT_EQUIPMENT_OUT_OF_COMBAT_FUEL_MULT : 1.0);
        return Math.max(FUEL_FLOOR_MULTIPLIER, raw);
    }

    public static RiggingFitEvaluator.OverweightLevel adjustedOverweight(
            RiggingFitEvaluator.OverweightLevel base, boolean lightEquipmentActive, boolean unsinkableActive) {
        RiggingFitEvaluator.OverweightLevel lv = base == null ? RiggingFitEvaluator.OverweightLevel.NONE : base;
        if (lightEquipmentActive) {
            lv = switch (lv) {
                case HEAVY -> RiggingFitEvaluator.OverweightLevel.LIGHT;
                case LIGHT, NONE -> RiggingFitEvaluator.OverweightLevel.NONE;
            };
        }
        if (unsinkableActive && lv == RiggingFitEvaluator.OverweightLevel.LIGHT) {
            lv = RiggingFitEvaluator.OverweightLevel.NONE;
        }
        return lv;
    }

    public static double unfitReloadMultiplier(boolean lightEquipmentActive) {
        return lightEquipmentActive ? LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT : RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER;
    }

    public static float unfitDispersionMultiplier(boolean lightEquipmentActive) {
        return lightEquipmentActive ? LIGHT_EQUIPMENT_UNFIT_DISPERSION_MULT : RiggingFitEvaluator.UNFIT_DISPERSION_MULTIPLIER;
    }

    public static float sprintMainGunDispersionMultiplier(boolean sprinting, boolean assaultFormationActive) {
        return (sprinting && !assaultFormationActive) ? SPRINT_MAIN_GUN_DISPERSION_PENALTY : 1.0F;
    }

    public static float assaultFormationDamageMultiplier(boolean assaultFormationActive, boolean sprinting) {
        return (assaultFormationActive && sprinting) ? ASSAULT_FORMATION_DAMAGE_MULT : 1.0F;
    }

    public static boolean isCrossingTheTTriggered(double targetDistanceBlocks, double lateralSpeedBlocksPerTick) {
        if (Double.isFinite(targetDistanceBlocks) && targetDistanceBlocks >= CROSSING_THE_T_MIN_RANGE) {
            return true;
        }
        return Double.isFinite(lateralSpeedBlocksPerTick) && Math.abs(lateralSpeedBlocksPerTick) >= CROSSING_THE_T_MIN_STRAFE_SPEED;
    }

    public static float crossingTheTApArmorIgnore(float baseArmorIgnore, boolean triggered) {
        float base = Float.isFinite(baseArmorIgnore) ? Math.clamp(baseArmorIgnore, 0.0F, 1.0F) : 0.0F;
        return triggered ? Math.min(CROSSING_THE_T_AP_IGNORE_CAP, base + CROSSING_THE_T_AP_IGNORE_BONUS) : base;
    }

    public static boolean isUnsinkableActive(float currentHp, float maxHp, boolean damageControlRegenActive) {
        if (damageControlRegenActive) return true;
        return Float.isFinite(currentHp) && Float.isFinite(maxHp) && maxHp > 0.0F
                && currentHp < maxHp * UNSINKABLE_HP_RATIO_THRESHOLD;
    }

    public static double antiShockMitigationCap(boolean unsinkableActive) {
        return unsinkableActive ? UNSINKABLE_ANTI_SHOCK_CAP : DEFAULT_ANTI_SHOCK_CAP;
    }

    public static double unsinkableReloadMultiplier(boolean unsinkableActive, boolean isMainGunOrTorpedo) {
        return (unsinkableActive && isMainGunOrTorpedo) ? UNSINKABLE_RELOAD_MULT : 1.0;
    }

    public static long refundRemainingCooldownTicks(long now, long endTick, double refundRatio) {
        if (endTick <= now || refundRatio <= 0.0) return endTick;
        long remaining = endTick - now;
        long refund = Math.max(1L, Math.round(remaining * Math.clamp(refundRatio, 0.0, 1.0)));
        return Math.max(now, endTick - refund);
    }

    public static KillProgression killRewardsForAbyssal(
            com.lex0v0.piranport.domain.abyssal.AbyssalKillRewardTier rewardTier,
            com.lex0v0.piranport.domain.abyssal.AbyssalTier tier) {
        if (rewardTier == null || rewardTier == com.lex0v0.piranport.domain.abyssal.AbyssalKillRewardTier.NONE) {
            return KillProgression.ZERO;
        }
        double mult = tier == null ? 1.0 : tier.rewardMultiplier();
        int prof = Math.max(0, (int) Math.round(rewardTier.baseProficiencyMilli() * mult));
        int train = Math.max(0, (int) Math.round(rewardTier.baseTrainingGain() * mult));
        return new KillProgression(prof, train);
    }

    public static KillProgression killRewardsForEntity(@Nullable ResourceLocation entityTypeId, boolean isVanillaEnemy) {
        if (entityTypeId != null && "piranport".equals(entityTypeId.getNamespace())) {
            switch (entityTypeId.getPath()) {
                case "abyssal_decisive_boss" -> {
                    return new KillProgression(12000, 500);
                }
                case "abyssal_battleship", "abyssal_carrier" -> {
                    return new KillProgression(5500, 240);
                }
                case "abyssal_cruiser", "abyssal_light_carrier", "abyssal_battlecruiser", "abyssal_fortress_turret" -> {
                    return new KillProgression(3500, 160);
                }
                case "abyssal_destroyer", "abyssal_light_cruiser", "abyssal_submarine", "abyssal_supply_ship" -> {
                    return new KillProgression(2000, 100);
                }
                default -> {}
            }
        }
        return isVanillaEnemy ? new KillProgression(400, 25) : KillProgression.ZERO;
    }

    // 解析当前实际生效的核心战术集合：受当前熟练度槽位上限约束，且热重载移除目录条目时安全休眠不删档。
    public static List<ResourceLocation> effectiveActiveTactics(
            List<ResourceLocation> equippedTactics,
            int proficiency,
            Predicate<ResourceLocation> catalogContains) {
        if (equippedTactics == null || equippedTactics.isEmpty()) return List.of();
        int limit = slotLimitForProficiency(proficiency);
        Set<ResourceLocation> seen = new LinkedHashSet<>();
        List<ResourceLocation> active = new ArrayList<>(Math.min(limit, equippedTactics.size()));
        for (ResourceLocation id : equippedTactics) {
            if (id == null || !seen.add(id)) continue;
            if (active.size() >= limit) break;
            if (catalogContains == null || catalogContains.test(id)) {
                active.add(id);
            }
        }
        return List.copyOf(active);
    }
}
