package com.lex0v0.piranport.domain.npc;

import static com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath.MAX_ENGINEERING_NODE_LEVEL;
import static com.lex0v0.piranport.domain.npc.EngineeringBranch.*;

import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipSize;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 科技树图校验、升级门槛及运行态无关的增益结算。
public final class EngineeringTechMath {
    public static final ResourceLocation PHYSICAL_CONDITIONING = id("physical_conditioning");
    public static final ResourceLocation CBRN_DAMAGE_CONTROL = id("cbrn_damage_control");
    public static final ResourceLocation COMPOSITE_IMPACT_RIG = id("composite_impact_rig");
    public static final ResourceLocation AMPHIBIOUS_ASSAULT = id("amphibious_assault");
    public static final ResourceLocation PRODUCTION_SCHEDULING = id("production_scheduling");
    public static final ResourceLocation PRECISION_MAINTENANCE = id("precision_maintenance");
    public static final ResourceLocation COMBAT_SPOILS = id("combat_spoils");
    public static final ResourceLocation FIELD_SUPPLY_AND_MINING = id("field_supply_and_mining");
    public static final String EFFECT_COMBAT_TROPHY_BONUS = "combat_trophy_bonus";
    public static final String EFFECT_COMBAT_TICKET_BONUS = "combat_ticket_bonus";
    public static final String EFFECT_COMBAT_MERIT_BONUS = "combat_merit_bonus";
    public static final ResourceLocation SMALL_PROPULSION_TUNING = id("small_propulsion_tuning");
    public static final ResourceLocation SUBMARINE_BALLAST = id("submarine_ballast");
    public static final ResourceLocation ASW_TORPEDO_CALIBRATION = id("asw_torpedo_calibration");
    public static final ResourceLocation EVASIVE_DAMAGE_CONTROL = id("evasive_damage_control");
    public static final ResourceLocation MEDIUM_BALANCED_DRIVE = id("medium_balanced_drive");
    public static final ResourceLocation FIRE_CONTROL_STABILIZER = id("fire_control_stabilizer");
    public static final ResourceLocation WIDE_AREA_SENSORS = id("wide_area_sensors");
    public static final ResourceLocation AA_FLEET_COORDINATION = id("aa_fleet_coordination");
    public static final ResourceLocation HEAVY_BOILER_BOOST = id("heavy_boiler_boost");
    public static final ResourceLocation REINFORCED_BULKHEAD = id("reinforced_bulkhead");
    public static final ResourceLocation HEAVY_SALVO_DIRECTOR = id("heavy_salvo_director");
    public static final ResourceLocation FLIGHT_DECK_LAUNCH = id("flight_deck_launch");

    public static final List<EngineeringNodeDefinition> BUILTIN_NODES = List.of(
            node(PHYSICAL_CONDITIONING, GENERAL_READINESS, 0, List.of(), Map.of(
                    "max_health", List.of(2.0, 4.0, 6.0),
                    "movement_speed", List.of(0.03, 0.06, 0.09))),
            node(CBRN_DAMAGE_CONTROL, GENERAL_READINESS, 1, List.of(PHYSICAL_CONDITIONING), Map.of(
                    "burning_time", List.of(-0.12, -0.24, -0.36),
                    "explosion_knockback_resistance", List.of(0.15, 0.3, 0.45),
                    "explosion_damage", List.of(-0.05, -0.1, -0.15))),
            node(COMPOSITE_IMPACT_RIG, GENERAL_READINESS, 2, List.of(PHYSICAL_CONDITIONING), Map.of(
                    "armor_toughness", List.of(1.0, 2.0, 3.0),
                    "knockback_resistance", List.of(0.1, 0.2, 0.3))),
            node(AMPHIBIOUS_ASSAULT, GENERAL_READINESS, 3, List.of(CBRN_DAMAGE_CONTROL, COMPOSITE_IMPACT_RIG), Map.of(
                    "oxygen_bonus", List.of(1.5, 3.0, 4.5),
                    "water_movement_efficiency", List.of(0.25, 0.5, 0.75),
                    "safe_fall_distance", List.of(1.5, 3.0, 4.5))),
            node(PRODUCTION_SCHEDULING, PORT_LOGISTICS, 0, List.of(), Map.of(
                    "production_ticks", List.of(-0.1, -0.2, -0.3))),
            node(PRECISION_MAINTENANCE, PORT_LOGISTICS, 1, List.of(PRODUCTION_SCHEDULING), Map.of(
                    "repair_cost", List.of(-0.1, -0.2, -0.3))),
            node(COMBAT_SPOILS, PORT_LOGISTICS, 2, List.of(PRODUCTION_SCHEDULING), Map.of(
                    EFFECT_COMBAT_TROPHY_BONUS, List.of(0.15, 0.30, 0.40),
                    EFFECT_COMBAT_TICKET_BONUS, List.of(0.15, 0.30, 0.40),
                    EFFECT_COMBAT_MERIT_BONUS, List.of(0.15, 0.30, 0.40))),
            node(FIELD_SUPPLY_AND_MINING, PORT_LOGISTICS, 3, List.of(PRECISION_MAINTENANCE, COMBAT_SPOILS), Map.of(
                    "block_break_speed", List.of(0.06, 0.12, 0.18),
                    "submerged_mining_speed", List.of(0.25, 0.5, 0.75),
                    "food_saturation", List.of(1.0, 2.0, 3.0),
                    "food_effect_duration", List.of(0.15, 0.3, 0.45),
                    "general_fuel", List.of(-0.04, -0.08, -0.12))),
            node(SMALL_PROPULSION_TUNING, SMALL_SHIP, 0, List.of(), Map.of(
                    "water_speed", List.of(0.04, 0.08, 0.12),
                    "ship_fuel", List.of(-0.05, -0.1, -0.15))),
            node(SUBMARINE_BALLAST, SMALL_SHIP, 1, List.of(SMALL_PROPULSION_TUNING), Map.of(
                    "submerged_seconds", List.of(15.0, 30.0, 45.0),
                    "submerged_recharge", List.of(0.15, 0.3, 0.45))),
            node(ASW_TORPEDO_CALIBRATION, SMALL_SHIP, 2, List.of(SMALL_PROPULSION_TUNING), Map.of(
                    "asw_reload", List.of(-0.05, -0.1, -0.15),
                    "asw_dispersion", List.of(-0.06, -0.12, -0.18))),
            node(EVASIVE_DAMAGE_CONTROL, SMALL_SHIP, 3, List.of(SUBMARINE_BALLAST, ASW_TORPEDO_CALIBRATION), Map.of(
                    "transformed_health", List.of(2.0, 4.0, 6.0),
                    "quick_repair_cooldown", List.of(-0.06, -0.12, -0.18),
                    "flooding_decay", List.of(0.1, 0.2, 0.3))),
            node(MEDIUM_BALANCED_DRIVE, MEDIUM_SHIP, 0, List.of(), Map.of(
                    "water_speed", List.of(0.03, 0.06, 0.09),
                    "ship_fuel", List.of(-0.05, -0.1, -0.15))),
            node(FIRE_CONTROL_STABILIZER, MEDIUM_SHIP, 1, List.of(MEDIUM_BALANCED_DRIVE), Map.of(
                    "fire_control_convergence", List.of(0.08, 0.16, 0.24),
                    "main_gun_convergence", List.of(0.08, 0.16, 0.24))),
            node(WIDE_AREA_SENSORS, MEDIUM_SHIP, 2, List.of(MEDIUM_BALANCED_DRIVE), Map.of(
                    "sensor_range", List.of(0.06, 0.12, 0.18))),
            node(AA_FLEET_COORDINATION, MEDIUM_SHIP, 3, List.of(FIRE_CONTROL_STABILIZER, WIDE_AREA_SENSORS), Map.of(
                    "secondary_reload", List.of(-0.06, -0.12, -0.18),
                    "aa_proximity_radius", List.of(0.06, 0.12, 0.18),
                    "transformed_health", List.of(3.0, 6.0, 9.0))),
            node(HEAVY_BOILER_BOOST, LARGE_SHIP, 0, List.of(), Map.of(
                    "ship_fuel", List.of(-0.06, -0.12, -0.18),
                    "water_speed", List.of(0.02, 0.04, 0.06))),
            node(REINFORCED_BULKHEAD, LARGE_SHIP, 1, List.of(HEAVY_BOILER_BOOST), Map.of(
                    "transformed_health", List.of(4.0, 8.0, 12.0),
                    "anti_shock", List.of(0.03, 0.06, 0.09))),
            node(HEAVY_SALVO_DIRECTOR, LARGE_SHIP, 2, List.of(HEAVY_BOILER_BOOST), Map.of(
                    "heavy_gun_dispersion", List.of(-0.06, -0.12, -0.18),
                    "heavy_gun_reload", List.of(-0.04, -0.08, -0.12))),
            node(FLIGHT_DECK_LAUNCH, LARGE_SHIP, 3, List.of(REINFORCED_BULKHEAD, HEAVY_SALVO_DIRECTOR), Map.of(
                    "aircraft_ready_cooldown", List.of(-0.08, -0.16, -0.24),
                    "aircraft_fuel", List.of(-0.06, -0.12, -0.18),
                    "quick_repair_cooldown", List.of(-0.05, -0.1, -0.15))));

    private EngineeringTechMath() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    private static EngineeringNodeDefinition node(ResourceLocation id, EngineeringBranch branch, int slot,
            List<ResourceLocation> prerequisites, Map<String, List<Double>> effects) {
        String key = "engineering.piranport.node." + id.getPath();
        return new EngineeringNodeDefinition(id, branch, slot, key, key + ".desc",
                MAX_ENGINEERING_NODE_LEVEL, List.of(2, 3, 5), prerequisites, slot == 3 ? 4 : 0, effects);
    }

    public static int branchTotalLevel(EngineeringBranch branch, Map<ResourceLocation, Integer> levels,
            Collection<EngineeringNodeDefinition> catalog) {
        return catalog.stream().filter(node -> node.branch() == branch)
                .mapToInt(node -> levelOf(node, levels)).sum();
    }

    public static boolean canUpgrade(EngineeringNodeDefinition node, Map<ResourceLocation, Integer> levels,
            Collection<EngineeringNodeDefinition> catalog) {
        if (!catalog.contains(node) || upgradeCost(node, levelOf(node, levels)) <= 0
                || branchTotalLevel(node.branch(), levels, catalog) < node.minBranchTotalLevel()) {
            return false;
        }
        return node.prerequisiteNodes().stream().allMatch(prerequisite -> catalog.stream()
                .anyMatch(candidate -> candidate.id().equals(prerequisite) && levelOf(candidate, levels) > 0));
    }

    public static int upgradeCost(EngineeringNodeDefinition node, int currentLevel) {
        return node.costForNextLevel(currentLevel);
    }

    private static int levelOf(EngineeringNodeDefinition node, Map<ResourceLocation, Integer> levels) {
        return Math.clamp(levels.getOrDefault(node.id(), 0), 0, node.maxLevel());
    }

    public static List<String> validateDag(Collection<EngineeringNodeDefinition> catalog) {
        List<String> errors = new ArrayList<>();
        Map<ResourceLocation, EngineeringNodeDefinition> nodes = new LinkedHashMap<>();
        for (var node : catalog) {
            if (nodes.putIfAbsent(node.id(), node) != null) errors.add("Duplicate node: " + node.id());
            if (node.levelCosts().size() != node.maxLevel() || node.levelCosts().stream().anyMatch(cost -> cost <= 0)) {
                errors.add("Invalid level costs: " + node.id());
            }
        }
        for (var node : nodes.values()) {
            for (var prerequisite : node.prerequisiteNodes()) {
                if (!nodes.containsKey(prerequisite)) errors.add("Missing prerequisite for " + node.id() + ": " + prerequisite);
            }
        }
        if (!errors.isEmpty()) return List.copyOf(errors);

        // 分别验证前置环和分支门槛，避免把必须先解锁自身的累计等级视为可达。
        if (reachableNodes(nodes.values(), false).size() < nodes.size()) {
            return List.of("Cycle in engineering prerequisites");
        }
        var reachable = reachableNodes(nodes.values(), true);
        for (var node : nodes.values()) {
            if (!reachable.containsKey(node.id())) errors.add("Unreachable branch threshold or prerequisite: " + node.id());
        }
        return List.copyOf(errors);
    }

    private static Map<ResourceLocation, Integer> reachableNodes(Collection<EngineeringNodeDefinition> nodes,
            boolean checkThresholds) {
        Map<ResourceLocation, Integer> reachable = new HashMap<>();
        var branchLevels = new EnumMap<EngineeringBranch, Integer>(EngineeringBranch.class);
        int previousSize;
        do {
            previousSize = reachable.size();
            for (var node : nodes) {
                if (reachable.containsKey(node.id()) || !node.prerequisiteNodes().stream().allMatch(reachable::containsKey)
                        || (checkThresholds && branchLevels.getOrDefault(node.branch(), 0) < node.minBranchTotalLevel())) {
                    continue;
                }
                reachable.put(node.id(), node.maxLevel());
                branchLevels.merge(node.branch(), node.maxLevel(), Integer::sum);
            }
        } while (reachable.size() > previousSize);
        return reachable;
    }

    public static int applyProductionSpeedup(int baseTicks, int schedulingLevel) {
        return applyProductionSpeedupDelta(baseTicks, -0.10 * clampLevel(schedulingLevel));
    }

    public static int applyProductionSpeedupDelta(int baseTicks, double productionTicksDelta) {
        if (baseTicks <= 0) return baseTicks;
        int scaledTicks = (int) Math.round(baseTicks * Math.clamp(1.0 + productionTicksDelta, 0.10, 10.0));
        return baseTicks >= 20 ? Math.max(20, scaledTicks) : Math.max(1, scaledTicks);
    }

    public static double combinedFuelMultiplier(int generalFuelLevel, int shipFuelLevel, double shipFuelStepPerLevel) {
        return Math.max(0.60, (1.0 - 0.04 * clampLevel(generalFuelLevel))
                * (1.0 - shipFuelStepPerLevel * clampLevel(shipFuelLevel)));
    }

    public static double effectiveAntiShockMitigation(double baseArmorPoints, float armorIgnore, int reinforcedBulkheadLevel) {
        return effectiveAntiShockMitigationBonus(baseArmorPoints, armorIgnore, 0.03 * clampLevel(reinforcedBulkheadLevel));
    }

    public static double effectiveAntiShockMitigationBonus(double baseArmorPoints, float armorIgnore, double antiShockBonus) {
        return effectiveAntiShockMitigationBonus(baseArmorPoints, armorIgnore, antiShockBonus, EquipmentSurvivalMath.NAVAL_MITIGATION_CAP);
    }

    public static double effectiveAntiShockMitigationBonus(double baseArmorPoints, float armorIgnore,
                                                           double antiShockBonus, double mitigationCap) {
        double pen = Math.clamp(armorIgnore, 0.0F, 1.0F);
        double cap = Double.isFinite(mitigationCap) ? Math.clamp(mitigationCap, 0.0, 0.90) : EquipmentSurvivalMath.NAVAL_MITIGATION_CAP;
        double rawArmor = 0.0;
        if (baseArmorPoints > 0.0) {
            double effectivePoints = baseArmorPoints * (1.0 - pen);
            if (effectivePoints > 0.0) {
                rawArmor = effectivePoints / (effectivePoints + EquipmentSurvivalMath.NAVAL_MITIGATION_HALF_POINT);
            }
        }
        return Math.min(cap, rawArmor + Math.max(0.0, antiShockBonus) * (1.0 - pen));
    }

    public static float applyNavalMitigationWithBulkhead(float incomingDamage, double armorPoints,
            float armorIgnore, int reinforcedBulkheadLevel) {
        return applyNavalMitigationWithAntiShock(incomingDamage, armorPoints, armorIgnore,
                0.03 * clampLevel(reinforcedBulkheadLevel));
    }

    public static float applyNavalMitigationWithAntiShock(float incomingDamage, double armorPoints,
            float armorIgnore, double antiShockBonus) {
        return applyNavalMitigationWithAntiShock(incomingDamage, armorPoints, armorIgnore,
                antiShockBonus, EquipmentSurvivalMath.NAVAL_MITIGATION_CAP);
    }

    public static float applyNavalMitigationWithAntiShock(float incomingDamage, double armorPoints,
            float armorIgnore, double antiShockBonus, double mitigationCap) {
        if (incomingDamage <= 0.0F) return incomingDamage;
        double mitigation = effectiveAntiShockMitigationBonus(armorPoints, armorIgnore, antiShockBonus, mitigationCap);
        return Math.max(Math.min(incomingDamage, 1.0F), (float) (incomingDamage * (1.0 - mitigation)));
    }

    // 按在线参与者加算总增幅结算战斗货币产出（整数保底 + 小数部分概率 +1），消除浮点尾数噪点并饱和至 Integer.MAX_VALUE。
    public static int applyExpectedBonus(int baseAmount, double totalBonus, double rollUnit) {
        if (baseAmount <= 0 || !Double.isFinite(totalBonus) || totalBonus <= 0.0) {
            return Math.max(0, baseAmount);
        }
        double scaled = baseAmount * (1.0 + totalBonus);
        if (!Double.isFinite(scaled) || scaled >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        long scaledBps = Math.round(scaled * 10000.0);
        long guaranteed = scaledBps / 10000L;
        double frac = (scaledBps % 10000L) / 10000.0;
        boolean extra = Double.isFinite(rollUnit) && rollUnit >= 0.0 && rollUnit < frac;
        return (int) Math.min(Integer.MAX_VALUE, guaranteed + (extra ? 1L : 0L));
    }

    private static int clampLevel(int level) {
        return Math.clamp(level, 0, MAX_ENGINEERING_NODE_LEVEL);
    }

    // 效果为有符号增量，比例使用小数。未激活节点和效果按零读取。
    public record EngineeringBonuses(Map<ResourceLocation, Integer> activeLevels, Map<String, Double> effects) {
        public static final EngineeringBonuses EMPTY = new EngineeringBonuses(Map.of(), Map.of());

        public EngineeringBonuses {
            activeLevels = Map.copyOf(activeLevels);
            effects = Map.copyOf(effects);
        }

        public int level(ResourceLocation id) {
            return activeLevels.getOrDefault(id, 0);
        }

        public double effectValue(String effectKey) {
            return effects.getOrDefault(effectKey, 0.0);
        }

        public double fuelMultiplier() {
            return Math.max(0.60, (1.0 + effectValue("general_fuel")) * (1.0 + effectValue("ship_fuel")));
        }
    }

    public static EngineeringBonuses evaluate(Map<ResourceLocation, Integer> levels,
            @Nullable ShipSize activeTransformedShipSize) {
        return evaluate(levels, activeTransformedShipSize, BUILTIN_NODES);
    }

    public static EngineeringBonuses evaluate(Map<ResourceLocation, Integer> levels,
            @Nullable ShipSize activeTransformedShipSize, @Nullable Collection<EngineeringNodeDefinition> catalog) {
        if (catalog == null || catalog.isEmpty() || levels == null || levels.isEmpty()) {
            return EngineeringBonuses.EMPTY;
        }
        var activeLevels = new HashMap<ResourceLocation, Integer>();
        var effects = new HashMap<String, Double>();
        for (var node : catalog) {
            ShipSize target = node.branch().targetShipSize();
            if (target != null && target != activeTransformedShipSize) continue;
            int level = levelOf(node, levels);
            if (level == 0) continue;
            activeLevels.put(node.id(), level);
            for (String key : node.effects().keySet()) {
                if (activeTransformedShipSize == null && key.equals("general_fuel")) continue;
                effects.merge(key, node.effectValue(key, level), Double::sum);
            }
        }
        return new EngineeringBonuses(activeLevels, effects);
    }
}
