package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintSubclass;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册创造栏：主栏按「完整方块 → 不完整方块 → 物品」分模块排列（提督府动态图标）；舰娘与武装栏按「舰娘 → 武器装备 → 弹药」分段并依规则排序。
public final class ModCreativeTabs {
    public static final String MAIN_TITLE_KEY = "itemGroup.piranport.main";
    public static final String ARMAMENT_TITLE_KEY = "itemGroup.piranport.armament";

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, PiranPort.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = CREATIVE_MODE_TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable(MAIN_TITLE_KEY))
                    .icon(() -> new ItemStack(ModItems.ADMIRALTY_ITEM.get()))
                    .displayItems((parameters, output) -> populateMain(output))
                    .build());

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ARMAMENT = CREATIVE_MODE_TABS.register("armament",
            () -> CreativeModeTab.builder()
                    .withTabsBefore(MAIN.getKey())
                    .title(Component.translatable(ARMAMENT_TITLE_KEY))
                    .icon(() -> {
                        var iconId = ShipDefinitions.byId(ShipDefinitions.DEFAULT_ICON_SHIP_ID) != null
                                ? ShipDefinitions.DEFAULT_ICON_SHIP_ID
                                : ShipDefinitions.all().getFirst().id();
                        return RiggingCoreRules.create(iconId);
                    })
                    .displayItems((parameters, output) -> populateArmament(output))
                    .build());

    private ModCreativeTabs() {
    }

    public static boolean isModTabTitleKey(String key) {
        return MAIN_TITLE_KEY.equals(key) || ARMAMENT_TITLE_KEY.equals(key);
    }

    public static boolean isArmamentItem(Item item) {
        return item instanceof RiggingCoreItem
                || item instanceof EquipmentItem
                || item instanceof AmmunitionItem;
    }

    private static void populateArmament(CreativeModeTab.Output output) {
        for (var ship : ArmamentCreativeOrder.sortShips(ShipDefinitions.all())) {
            output.accept(RiggingCoreRules.create(ship.id()));
        }
        for (var model : ArmamentCreativeOrder.sortEquipment(EquipmentDefinitions.all())) {
            output.accept(EquipmentRules.create(model.id()));
        }
        for (var type : AmmunitionType.values()) {
            output.accept(ModItems.ammunition(type));
        }
    }

    private static void populateMain(CreativeModeTab.Output output) {
        Set<Item> added = new HashSet<>();
        acceptUnique(output, added, mainFullBlocks());
        acceptUnique(output, added, mainNonFullBlocks());
        acceptUnique(output, added, List.of(
                // 港区指引与开局工具
                ModItems.STARTER_SHIP_PACK,
                ModItems.HARBOR_MANUAL,
                ModItems.ADMIRALTY_TERMINAL));
        // 建造与开发蓝图
        for (var subclass : BlueprintSubclass.values()) {
            output.accept(BlueprintRules.create(subclass));
        }
        acceptUnique(output, added, mainItemsAfterBlueprints());
        // 兜底：后续新注册且未显式排版的常规物品追加到末尾，避免静默遗漏。
        for (var entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (!isArmamentItem(item) && !(item instanceof BlueprintItem) && added.add(item)) {
                output.accept(item);
            }
        }
    }

    private static void acceptUnique(CreativeModeTab.Output output, Set<Item> added, List<? extends ItemLike> items) {
        for (ItemLike entry : items) {
            Item item = entry.asItem();
            if (added.add(item)) {
                output.accept(item);
            }
        }
    }

    /** 完整方块（16×16×16 满格立方体），按「矿物存储 → 深海传送门与石材 → 深海混凝土与军工钢材 → 深海照明」分组。 */
    private static List<ItemLike> mainFullBlocks() {
        return List.of(
                // 矿物资源存储块
                ModItems.BAUXITE_ORE_ITEM,
                ModItems.BAUXITE_BLOCK_ITEM,
                ModItems.ALUMINUM_BLOCK_ITEM,
                ModItems.STEEL_BLOCK_ITEM,
                ModItems.SALTPETER_BLOCK_ITEM,
                // 深海传送门框架与石材
                ModItems.ABYSSAL_PORTAL_FRAME_ITEM,
                ModItems.CRACKED_ABYSSAL_PORTAL_FRAME_ITEM,
                ModItems.ABYSSAL_STONE_BRICKS_ITEM,
                ModItems.CRACKED_ABYSSAL_STONE_BRICKS_ITEM,
                ModItems.BARNACLED_ABYSSAL_STONE_BRICKS_ITEM,
                ModItems.POLISHED_ABYSSAL_STONE_ITEM,
                ModItems.ABYSSAL_STONE_TILES_ITEM,
                ModItems.CHISELED_ABYSSAL_STONE_ITEM,
                // 深海混凝土与军工钢材
                ModItems.ABYSSAL_CONCRETE_ITEM,
                ModItems.ABYSSAL_HULL_PLATE_ITEM,
                ModItems.ABYSSAL_STEEL_DECK_ITEM,
                ModItems.RUSTED_ABYSSAL_STEEL_DECK_ITEM,
                ModItems.RUNWAY_MARKING_DECK_ITEM,
                ModItems.RUNWAY_THRESHOLD_DECK_ITEM,
                ModItems.HAZARD_STRIPE_BLOCK_ITEM,
                ModItems.ABYSSAL_STEEL_GRATE_ITEM,
                // 深海完整照明方块
                ModItems.ABYSSAL_GLOW_STONE_ITEM,
                ModItems.ABYSSAL_WARNING_LAMP_ITEM);
    }

    /** 不完整方块（衍生建材、边灯、港区/制造/后勤功能模型与海域浮标信标），按模块分组。 */
    private static List<ItemLike> mainNonFullBlocks() {
        return List.of(
                // 深海石材衍生（楼梯 / 台阶 / 墙 / 瘦身石柱）
                ModItems.ABYSSAL_STONE_BRICK_STAIRS_ITEM,
                ModItems.ABYSSAL_STONE_BRICK_SLAB_ITEM,
                ModItems.ABYSSAL_STONE_BRICK_WALL_ITEM,
                ModItems.POLISHED_ABYSSAL_STONE_STAIRS_ITEM,
                ModItems.POLISHED_ABYSSAL_STONE_SLAB_ITEM,
                ModItems.ABYSSAL_STONE_TILES_STAIRS_ITEM,
                ModItems.ABYSSAL_STONE_TILES_SLAB_ITEM,
                ModItems.ABYSSAL_STONE_PILLAR_ITEM,
                // 深海混凝土与军工钢材衍生
                ModItems.ABYSSAL_CONCRETE_STAIRS_ITEM,
                ModItems.ABYSSAL_CONCRETE_SLAB_ITEM,
                ModItems.ABYSSAL_STEEL_DECK_STAIRS_ITEM,
                ModItems.ABYSSAL_STEEL_DECK_SLAB_ITEM,
                // 深海甲板边灯
                ModItems.RED_ABYSSAL_DECK_LIGHT_ITEM,
                ModItems.AMBER_ABYSSAL_DECK_LIGHT_ITEM,
                ModItems.GREEN_ABYSSAL_DECK_LIGHT_ITEM,
                // 港区核心设施
                ModItems.ADMIRALTY_ITEM,
                ModItems.HARBOR_SHOP_ITEM,
                ModItems.HARBOR_CANTEEN_ITEM,
                ModItems.ENGINEERING_BUREAU_ITEM,
                ModItems.HARBOR_ACADEMY_ITEM,
                // 制造与后勤设施
                ModItems.SHIPYARD,
                ModItems.DEVELOPMENT_FACTORY,
                ModItems.AMMUNITION_FACTORY,
                ModItems.EXPEDITION_DESK_ITEM,
                ModItems.OIL_REFINERY_ITEM,
                ModItems.FUEL_BARREL_ITEM,
                ModItems.PORT_REFINERY_ITEM,
                // 海域浮标与战役信标
                ModItems.NAVAL_TARGET_BUOY,
                ModItems.HOMING_BUOY_ITEM,
                ModItems.CAMPAIGN_COMMAND_BUOY_ITEM,
                ModItems.DECISIVE_COMMAND_BEACON_ITEM);
    }

    /** 蓝图之后的常规物品，按「图纸/整备 → 矿物与燃油容器 → 远征/货币 → 深海探索材料 → 深海刷怪蛋 → 舰 R 餐饮」分组。 */
    private static List<ItemLike> mainItemsAfterBlueprints() {
        return List.of(
                // 舾装图纸
                ModItems.OUTFITTING_BLUEPRINT,
                // 战备整备消耗品
                ModItems.QUICK_REPAIR,
                ModItems.DAMAGE_CONTROL,
                // 矿物、金属与流体桶
                ModItems.BAUXITE,
                ModItems.ALUMINUM_INGOT,
                ModItems.ALUMINUM_NUGGET,
                ModItems.STEEL_INGOT,
                ModItems.STEEL_NUGGET,
                ModItems.COPPER_NUGGET,
                ModItems.SALTPETER,
                ModItems.CRUDE_OIL_BUCKET,
                ModItems.FUEL_OIL_BUCKET,
                // 航海、远征、货币与战利品
                ModItems.SEA_CHART_LOCATOR,
                ModItems.SALVAGE_CRATE,
                ModItems.NAVAL_TROPHY,
                ModItems.REQUISITION_TICKET,
                ModItems.MERIT_MEDAL,
                // 深海探索与高阶材料
                ModItems.ABYSSAL_PORTAL_FRAGMENT,
                ModItems.ABYSSAL_RESONANCE_CORE,
                ModItems.DIMENSIONAL_RELAY_CORE,
                ModItems.CHAOTIC_WILL_SHARD,
                ModItems.ABYSSAL_TUNING_KEY,
                ModItems.ABYSSAL_COMBAT_ARCHIVE,
                // 深海刷怪蛋（补给 → 潜艇 → 驱逐/巡洋 → 战巡/战列 → 航母 → 要塞）
                ModItems.ABYSSAL_SUPPLY_SHIP_SPAWN_EGG,
                ModItems.ABYSSAL_SUBMARINE_SPAWN_EGG,
                ModItems.ABYSSAL_DESTROYER_SPAWN_EGG,
                ModItems.ABYSSAL_LIGHT_CRUISER_SPAWN_EGG,
                ModItems.ABYSSAL_CRUISER_SPAWN_EGG,
                ModItems.ABYSSAL_BATTLECRUISER_SPAWN_EGG,
                ModItems.ABYSSAL_BATTLESHIP_SPAWN_EGG,
                ModItems.ABYSSAL_LIGHT_CARRIER_SPAWN_EGG,
                ModItems.ABYSSAL_CARRIER_SPAWN_EGG,
                ModItems.ABYSSAL_FORTRESS_TURRET_SPAWN_EGG,
                // 舰 R 餐饮：通用简餐与联动彩蛋
                ModItems.TAPTAP_ICE_CREAM,
                ModItems.INSTANT_NOODLES,
                ModItems.TOAST_BREAD,
                ModItems.NAVY_BAKED_BEANS,
                ModItems.SURSTROMMING,
                ModItems.LATIAO,
                // 中餐
                ModItems.ASSORTED_CHAR_SIU_FRIED_RICE,
                ModItems.DELUXE_BAOZI,
                ModItems.SWEET_TOFU_PUDDING,
                ModItems.SAVORY_TOFU_PUDDING,
                ModItems.DONGPO_PORK,
                ModItems.MAPO_TOFU,
                ModItems.TANGYUAN,
                // 法餐
                ModItems.BOUILLABAISSE,
                ModItems.TARTE_TATIN,
                ModItems.MACARON,
                // 苏/俄餐
                ModItems.RYE_BREAD,
                ModItems.PELMENI,
                ModItems.KHOLODETS,
                ModItems.BORSCHT,
                ModItems.KVASS,
                // 英餐
                ModItems.ROYAL_NAVAL_SALTED_BEEF,
                ModItems.BLACK_TEA_SANDWICH,
                ModItems.BLACK_TEA_SCONE,
                ModItems.FISH_AND_CHIPS,
                ModItems.STARGAZY_PIE,
                ModItems.YORKSHIRE_PUDDING,
                // 美餐
                ModItems.AMERICAN_BURGER,
                ModItems.EGGS_BENEDICT,
                ModItems.HOT_DOG,
                ModItems.BARBECUE,
                ModItems.APPLE_PIE,
                ModItems.TORPEDO_JUICE,
                // 意餐
                ModItems.SALAMI_PIZZA,
                ModItems.BOLOGNESE_LASAGNA,
                ModItems.MUSSOLINIS_OO,
                ModItems.VENETIAN_CUTTLEFISH_NOODLES,
                // 德餐
                ModItems.THURINGIAN_ROSTBRATWURST_WITH_BEER,
                ModItems.SCHWEINSHAXE,
                ModItems.LABLAB_BEAN_SOUP_WITH_RYE_BREAD,
                ModItems.WEISSWURST_WITH_BAGEL,
                ModItems.BLACK_FOREST_GATEAU,
                // 日餐
                ModItems.NAVAL_CURRY,
                ModItems.YOKAN,
                ModItems.CHICKEN_TATSUTA_AGE,
                ModItems.GRILLED_FISH_MISO_SOUP,
                ModItems.TEMPURA_SOBA_NOODLES,
                ModItems.SHRIMP_TEMPURA);
    }

    public static void register(IEventBus modEventBus) {
        CREATIVE_MODE_TABS.register(modEventBus);
    }
}
