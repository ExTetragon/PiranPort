package com.lex0v0.piranport.domain.npc;

import java.util.Set;
import net.minecraft.resources.ResourceLocation;

// 港区餐厅营业等级、点单校验与资源隔离红线数学（纯领域无 MC 运行时状态依赖）。
public final class CanteenMath {
    public static final String DEFAULT_CUISINE_ID = "chinese";
    public static final int LV2_XP_THRESHOLD = 30;
    public static final int LV3_XP_THRESHOLD = 90;
    public static final int MAX_DEPOSIT_BATCH = 64;
    public static final int MAX_ORDER_BATCH = 16;

    // 显式允许作为特色原料进入餐厅菜单的非食用项（仅皇家海军咸牛肉，可与碗合成装盘）。
    public static final ResourceLocation ROYAL_NAVAL_SALTED_BEEF_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "royal_naval_salted_beef");

    // 严禁进入餐厅食材投料或菜品产出的军事/经济敏感物品集合。
    private static final Set<String> FORBIDDEN_MILITARY_PATHS = Set.of(
            "steel_ingot", "steel_nugget", "steel_block",
            "aluminum_ingot", "aluminum_nugget", "aluminum_block",
            "bauxite", "bauxite_ore", "bauxite_block", "saltpeter", "saltpeter_block",
            "copper_nugget", "crude_oil_bucket", "fuel_oil_bucket", "fuel_barrel",
            "high_explosive_shell", "armor_piercing_shell", "anti_aircraft_shell", "depth_charge",
            "straight_running_torpedo", "guided_torpedo", "anti_ship_missile", "anti_aircraft_missile",
            "ship_blueprint", "equipment_blueprint", "outfitting_blueprint",
            "rigging_core", "naval_trophy", "abyssal_resonance_core", "chaotic_will_shard",
            "abyssal_tuning_key", "abyssal_combat_archive", "abyssal_portal_fragment",
            "requisition_ticket", "dimensional_relay_core", "merit_medal",
            "main_gun", "torpedo_launcher", "missile_launcher", "depth_charge_projector",
            "fighter", "bomber", "torpedo_bomber", "reconnaissance_aircraft",
            "armor", "propulsion_system", "radar", "sonar", "quick_repair", "damage_control", "secondary_gun",
            "emerald", "emerald_block", "gunpowder"
    );

    private CanteenMath() {}

    public static int cuisineLevel(int cumulativeXp) {
        if (cumulativeXp >= LV3_XP_THRESHOLD) return 3;
        if (cumulativeXp >= LV2_XP_THRESHOLD) return 2;
        return 1;
    }

    public static int nextLevelThreshold(int cumulativeXp) {
        if (cumulativeXp >= LV3_XP_THRESHOLD) return LV3_XP_THRESHOLD;
        if (cumulativeXp >= LV2_XP_THRESHOLD) return LV3_XP_THRESHOLD;
        return LV2_XP_THRESHOLD;
    }

    public static int clampDepositBatch(int requested) {
        return Math.max(1, Math.min(MAX_DEPOSIT_BATCH, requested));
    }

    public static int clampOrderBatch(int requested) {
        return Math.max(1, Math.min(MAX_ORDER_BATCH, requested));
    }

    public static boolean canOrderDish(CanteenCuisineDefinition.Dish dish, int cuisineXp, int supplyPoints, int batches) {
        if (dish == null || batches < 1 || batches > MAX_ORDER_BATCH) return false;
        if (dish.tier() > cuisineLevel(cuisineXp)) return false;
        long totalCost = (long) dish.costPoints() * batches;
        return totalCost > 0L && totalCost <= supplyPoints;
    }

    public static boolean isForbiddenMilitaryOrCurrencyItem(ResourceLocation itemId) {
        if (itemId == null) return true;
        return FORBIDDEN_MILITARY_PATHS.contains(itemId.getPath());
    }
}
