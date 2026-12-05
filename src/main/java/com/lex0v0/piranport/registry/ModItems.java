package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.content.item.FoodValues;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.content.item.FuelBarrelItem;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.AbyssalResonanceCoreItem;
import com.lex0v0.piranport.content.item.NavalTargetBuoyItem;
import com.lex0v0.piranport.content.item.NavalTrophyItem;
import com.lex0v0.piranport.content.item.SeaChartLocatorItem;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

// 集中注册食物、矿物、流体容器、蓝图及舰装核心。
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PiranPort.MODID);
    public static final DeferredItem<BlockItem> AMMUNITION_FACTORY = ITEMS.register("ammunition_factory", () -> new BlockItem(ModBlocks.AMMUNITION_FACTORY.get(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> COPPER_NUGGET = ITEMS.register("copper_nugget", () -> new Item(new Item.Properties()));
    public static final DeferredItem<BlockItem> DEVELOPMENT_FACTORY = ITEMS.register("development_factory", () -> new BlockItem(ModBlocks.DEVELOPMENT_FACTORY.get(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<BlockItem> SHIPYARD = ITEMS.register("shipyard", () -> new BlockItem(ModBlocks.SHIPYARD.get(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<AmmunitionItem> HIGH_EXPLOSIVE_SHELL = registerAmmunition(AmmunitionType.HIGH_EXPLOSIVE_SHELL);
    public static final DeferredItem<AmmunitionItem> ARMOR_PIERCING_SHELL = registerAmmunition(AmmunitionType.ARMOR_PIERCING_SHELL);
    public static final DeferredItem<AmmunitionItem> ANTI_AIRCRAFT_SHELL = registerAmmunition(AmmunitionType.ANTI_AIRCRAFT_SHELL);
    public static final DeferredItem<AmmunitionItem> DEPTH_CHARGE = registerAmmunition(AmmunitionType.DEPTH_CHARGE);
    public static final DeferredItem<AmmunitionItem> STRAIGHT_RUNNING_TORPEDO = registerAmmunition(AmmunitionType.STRAIGHT_RUNNING_TORPEDO);
    public static final DeferredItem<AmmunitionItem> GUIDED_TORPEDO = registerAmmunition(AmmunitionType.GUIDED_TORPEDO);
    public static final DeferredItem<AmmunitionItem> ANTI_SHIP_MISSILE = registerAmmunition(AmmunitionType.ANTI_SHIP_MISSILE);
    public static final DeferredItem<AmmunitionItem> ANTI_AIRCRAFT_MISSILE = registerAmmunition(AmmunitionType.ANTI_AIRCRAFT_MISSILE);

    private static DeferredItem<AmmunitionItem> registerAmmunition(AmmunitionType type) {
        return ITEMS.register(type.id().getPath(), () -> new AmmunitionItem(type, new Item.Properties()));
    }

    public static AmmunitionItem ammunition(AmmunitionType type) {
        return switch (type) {
            case HIGH_EXPLOSIVE_SHELL -> HIGH_EXPLOSIVE_SHELL.get();
            case ARMOR_PIERCING_SHELL -> ARMOR_PIERCING_SHELL.get();
            case ANTI_AIRCRAFT_SHELL -> ANTI_AIRCRAFT_SHELL.get();
            case DEPTH_CHARGE -> DEPTH_CHARGE.get();
            case STRAIGHT_RUNNING_TORPEDO -> STRAIGHT_RUNNING_TORPEDO.get();
            case GUIDED_TORPEDO -> GUIDED_TORPEDO.get();
            case ANTI_SHIP_MISSILE -> ANTI_SHIP_MISSILE.get();
            case ANTI_AIRCRAFT_MISSILE -> ANTI_AIRCRAFT_MISSILE.get();
        };
    }

    public static final DeferredItem<RiggingCoreItem> RIGGING_CORE = ITEMS.register("rigging_core",
            () -> new RiggingCoreItem(new Item.Properties().stacksTo(1).fireResistant()));

    public static final DeferredItem<BlueprintItem> SHIP_BLUEPRINT = ITEMS.register("ship_blueprint",
            () -> new BlueprintItem(BlueprintFamily.SHIP, new Item.Properties().stacksTo(64)));
    public static final DeferredItem<BlueprintItem> EQUIPMENT_BLUEPRINT = ITEMS.register("equipment_blueprint",
            () -> new BlueprintItem(BlueprintFamily.EQUIPMENT, new Item.Properties().stacksTo(64)));

    // 舰R食物
    public static final DeferredItem<Item> TAPTAP_ICE_CREAM =
            registerFood("taptap_ice_cream", FoodValues.TAPTAP_ICE_CREAM);

    public static final DeferredItem<Item> INSTANT_NOODLES =
            registerFood("instant_noodles", FoodValues.INSTANT_NOODLES);

    public static final DeferredItem<Item> TOAST_BREAD =
            registerFood("toast_bread", FoodValues.TOAST_BREAD);

    public static final DeferredItem<Item> NAVY_BAKED_BEANS =
            registerFood("navy_baked_beans", FoodValues.NAVY_BAKED_BEANS);

    public static final DeferredItem<Item> SURSTROMMING =
            registerFood("surstromming", FoodValues.SURSTROMMING);

    public static final DeferredItem<Item> LATIAO =
            registerFood("latiao", FoodValues.LATIAO);

    public static final DeferredItem<Item> ASSORTED_CHAR_SIU_FRIED_RICE =
            registerFood("assorted_char_siu_fried_rice", FoodValues.ASSORTED_CHAR_SIU_FRIED_RICE);

    public static final DeferredItem<Item> DELUXE_BAOZI =
            registerFood("deluxe_baozi", FoodValues.DELUXE_BAOZI);

    public static final DeferredItem<Item> SWEET_TOFU_PUDDING =
            registerFood("sweet_tofu_pudding", FoodValues.SWEET_TOFU_PUDDING);

    public static final DeferredItem<Item> SAVORY_TOFU_PUDDING =
            registerFood("savory_tofu_pudding", FoodValues.SAVORY_TOFU_PUDDING);

    public static final DeferredItem<Item> DONGPO_PORK =
            registerFood("dongpo_pork", FoodValues.DONGPO_PORK);

    public static final DeferredItem<Item> MAPO_TOFU =
            registerFood("mapo_tofu", FoodValues.MAPO_TOFU);

    public static final DeferredItem<Item> TANGYUAN =
            registerFood("tangyuan", FoodValues.TANGYUAN);

    public static final DeferredItem<Item> BOUILLABAISSE =
            registerFood("bouillabaisse", FoodValues.BOUILLABAISSE);

    public static final DeferredItem<Item> TARTE_TATIN =
            registerFood("tarte_tatin", FoodValues.TARTE_TATIN);

    public static final DeferredItem<Item> MACARON =
            registerFood("macaron", FoodValues.MACARON);

    public static final DeferredItem<Item> RYE_BREAD =
            registerFood("rye_bread", FoodValues.RYE_BREAD);

    public static final DeferredItem<Item> FRESH_RYE_BREAD =
            registerFood("fresh_rye_bread", FoodValues.FRESH_RYE_BREAD);

    public static final DeferredItem<Item> PELMENI =
            registerFood("pelmeni", FoodValues.PELMENI);

    public static final DeferredItem<Item> KHOLODETS =
            registerFood("kholodets", FoodValues.KHOLODETS);

    public static final DeferredItem<Item> BORSCHT =
            registerFood("borscht", FoodValues.BORSCHT);

    public static final DeferredItem<Item> KVASS =
            registerDrink("kvass", FoodValues.KVASS);

    public static final DeferredItem<Item> PLATED_ROYAL_NAVAL_SALTED_BEEF =
            registerFood("plated_royal_naval_salted_beef", FoodValues.PLATED_ROYAL_NAVAL_SALTED_BEEF);

    public static final DeferredItem<Item> ROYAL_NAVAL_SALTED_BEEF =
            ITEMS.registerSimpleItem("royal_naval_salted_beef", new Item.Properties().stacksTo(16));

    public static final DeferredItem<Item> BLACK_TEA_SANDWICH =
            registerFood("black_tea_sandwich", FoodValues.BLACK_TEA_SANDWICH);

    public static final DeferredItem<Item> BLACK_TEA_SCONE =
            registerFood("black_tea_scone", FoodValues.BLACK_TEA_SCONE);

    public static final DeferredItem<Item> FISH_AND_CHIPS =
            registerFood("fish_and_chips", FoodValues.FISH_AND_CHIPS);

    public static final DeferredItem<Item> STARGAZY_PIE =
            registerFood("stargazy_pie", FoodValues.STARGAZY_PIE);

    public static final DeferredItem<Item> AMERICAN_BURGER =
            registerFood("american_burger", FoodValues.AMERICAN_BURGER);

    public static final DeferredItem<Item> DOUBLE_AMERICAN_BURGER =
            registerFood("double_american_burger", FoodValues.DOUBLE_AMERICAN_BURGER);

    public static final DeferredItem<Item> TRIPLE_AMERICAN_BURGER =
            registerFood("triple_american_burger", FoodValues.TRIPLE_AMERICAN_BURGER);

    public static final DeferredItem<Item> EGGS_BENEDICT =
            registerFood("eggs_benedict", FoodValues.EGGS_BENEDICT);

    public static final DeferredItem<Item> HOT_DOG =
            registerFood("hot_dog", FoodValues.HOT_DOG);

    public static final DeferredItem<Item> BARBECUE =
            registerFood("barbecue", FoodValues.BARBECUE);

    public static final DeferredItem<Item> APPLE_PIE =
            registerFood("apple_pie", FoodValues.APPLE_PIE);

    public static final DeferredItem<Item> TORPEDO_JUICE =
            registerDrink("torpedo_juice", FoodValues.TORPEDO_JUICE);

    public static final DeferredItem<Item> SALAMI_PIZZA =
            registerFood("salami_pizza", FoodValues.SALAMI_PIZZA);

    public static final DeferredItem<Item> SALAMI_PIZZA_SLICES =
            registerFood("salami_pizza_slices", FoodValues.SALAMI_PIZZA_SLICES);

    public static final DeferredItem<Item> BOLOGNESE_LINGUINE =
            registerFood("bolognese_linguine", FoodValues.BOLOGNESE_LINGUINE);

    public static final DeferredItem<Item> MUSSOLINIS_OO =
            registerFood("mussolinis_oo", FoodValues.MUSSOLINIS_OO);

    public static final DeferredItem<Item> THURINGIAN_ROSTBRATWURST_WITH_BEER =
            registerDrink("thuringian_rostbratwurst_with_beer", FoodValues.THURINGIAN_ROSTBRATWURST_WITH_BEER);

    public static final DeferredItem<Item> THURINGIAN_ROSTBRATWURST =
            registerFood("thuringian_rostbratwurst", FoodValues.THURINGIAN_ROSTBRATWURST);

    public static final DeferredItem<Item> SCHWEINSHAXE =
            registerFood("schweinshaxe", FoodValues.SCHWEINSHAXE);

    public static final DeferredItem<Item> LABLAB_BEAN_SOUP_WITH_RYE_BREAD =
            registerFood("lablab_bean_soup_with_rye_bread", FoodValues.LABLAB_BEAN_SOUP_WITH_RYE_BREAD);

    public static final DeferredItem<Item> WEISSWURST_WITH_BAGEL =
            registerFood("weisswurst_with_bagel", FoodValues.WEISSWURST_WITH_BAGEL);

    public static final DeferredItem<Item> BLACK_FOREST_GATEAU =
            registerFood("black_forest_gateau", FoodValues.BLACK_FOREST_GATEAU);

    public static final DeferredItem<Item> NAVAL_CURRY =
            registerFood("naval_curry", FoodValues.NAVAL_CURRY);

    public static final DeferredItem<Item> YOKAN =
            registerFood("yokan", FoodValues.YOKAN);

    public static final DeferredItem<Item> CHICKEN_TATSUTA_AGE =
            registerFood("chicken_tatsuta_age", FoodValues.CHICKEN_TATSUTA_AGE);

    public static final DeferredItem<Item> GRILLED_FISH_MISO_SOUP =
            registerFood("grilled_fish_miso_soup", FoodValues.GRILLED_FISH_MISO_SOUP);

    public static final DeferredItem<Item> TEMPURA_SOBA_NOODLES =
            registerFood("tempura_soba_noodles", FoodValues.TEMPURA_SOBA_NOODLES);

    public static final DeferredItem<Item> MISO_SOUP =
            registerFood("miso_soup", FoodValues.MISO_SOUP);

    public static final DeferredItem<Item> SOBA_NOODLES =
            registerFood("soba_noodles", FoodValues.SOBA_NOODLES);

    public static final DeferredItem<Item> FISH_TEMPURA =
            registerFood("fish_tempura", FoodValues.FISH_TEMPURA);

    public static final DeferredItem<Item> TOFU_WITH_SALTED_EGG =
            registerFood("tofu_with_salted_egg", FoodValues.TOFU_WITH_SALTED_EGG);

    public static final DeferredItem<Item> SCONE =
            registerFood("scone", FoodValues.SCONE);

    public static final DeferredItem<Item> EGG_SANDWICH =
            registerFood("egg_sandwich", FoodValues.EGG_SANDWICH);

    public static final DeferredItem<Item> BACON_SANDWICH =
            registerFood("bacon_sandwich", FoodValues.BACON_SANDWICH);

    public static final DeferredItem<Item> YORKSHIRE_PUDDING =
            registerFood("yorkshire_pudding", FoodValues.YORKSHIRE_PUDDING);

    public static final DeferredItem<Item> VENETIAN_CUTTLEFISH_NOODLES =
            registerFood("venetian_cuttlefish_noodles", FoodValues.VENETIAN_CUTTLEFISH_NOODLES);

    // 3.1 矿物资源
    public static final DeferredItem<Item> BAUXITE =
            ITEMS.registerSimpleItem("bauxite");

    public static final DeferredItem<Item> ALUMINUM_INGOT =
            ITEMS.registerSimpleItem("aluminum_ingot");

    public static final DeferredItem<Item> ALUMINUM_NUGGET =
            ITEMS.registerSimpleItem("aluminum_nugget");

    public static final DeferredItem<Item> SALTPETER =
            ITEMS.registerSimpleItem("saltpeter");

    public static final DeferredItem<Item> STEEL_INGOT =
            ITEMS.registerSimpleItem("steel_ingot");

    public static final DeferredItem<Item> STEEL_NUGGET =
            ITEMS.registerSimpleItem("steel_nugget");

    public static final DeferredItem<BlockItem> BAUXITE_ORE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.BAUXITE_ORE);

    public static final DeferredItem<BlockItem> BAUXITE_BLOCK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.BAUXITE_BLOCK);

    public static final DeferredItem<BlockItem> ALUMINUM_BLOCK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ALUMINUM_BLOCK);

    public static final DeferredItem<BlockItem> SALTPETER_BLOCK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.SALTPETER_BLOCK);

    public static final DeferredItem<BlockItem> STEEL_BLOCK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.STEEL_BLOCK);

    public static final DeferredItem<FuelBarrelItem> FUEL_BARREL_ITEM =
            ITEMS.register("fuel_barrel",
                    () -> new FuelBarrelItem(ModBlocks.FUEL_BARREL.get(), new Item.Properties()));

    public static final DeferredItem<BucketItem> CRUDE_OIL_BUCKET =
            ITEMS.register("crude_oil_bucket",
                    () -> new BucketItem(ModFluids.CRUDE_OIL.get(),
                            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET)));

    public static final DeferredItem<BucketItem> FUEL_OIL_BUCKET =
            ITEMS.register("fuel_oil_bucket",
                    () -> new BucketItem(ModFluids.FUEL_OIL.get(),
                            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET)));

    public static final DeferredItem<EquipmentItem> MAIN_GUN = ITEMS.register("main_gun", () -> new EquipmentItem(EquipmentCategory.MAIN_GUN, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> TORPEDO_LAUNCHER = ITEMS.register("torpedo_launcher", () -> new EquipmentItem(EquipmentCategory.TORPEDO_LAUNCHER, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> DEPTH_CHARGE_PROJECTOR = ITEMS.register("depth_charge_projector", () -> new EquipmentItem(EquipmentCategory.DEPTH_CHARGE_PROJECTOR, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> MISSILE_LAUNCHER = ITEMS.register("missile_launcher", () -> new EquipmentItem(EquipmentCategory.MISSILE_LAUNCHER, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> FIGHTER = ITEMS.register("fighter", () -> new EquipmentItem(EquipmentCategory.FIGHTER, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> BOMBER = ITEMS.register("bomber", () -> new EquipmentItem(EquipmentCategory.BOMBER, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> TORPEDO_BOMBER = ITEMS.register("torpedo_bomber", () -> new EquipmentItem(EquipmentCategory.TORPEDO_BOMBER, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> RECONNAISSANCE_AIRCRAFT = ITEMS.register("reconnaissance_aircraft", () -> new EquipmentItem(EquipmentCategory.RECONNAISSANCE_AIRCRAFT, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> ARMOR = ITEMS.register("armor", () -> new EquipmentItem(EquipmentCategory.ARMOR, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> PROPULSION_SYSTEM = ITEMS.register("propulsion_system", () -> new EquipmentItem(EquipmentCategory.PROPULSION_SYSTEM, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> RADAR = ITEMS.register("radar", () -> new EquipmentItem(EquipmentCategory.RADAR, new Item.Properties()));
    public static final DeferredItem<EquipmentItem> SONAR = ITEMS.register("sonar", () -> new EquipmentItem(EquipmentCategory.SONAR, new Item.Properties()));
    public static final DeferredItem<Item> QUICK_REPAIR = ITEMS.register("quick_repair", () -> new Item(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<Item> DAMAGE_CONTROL = ITEMS.register("damage_control", () -> new Item(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<EquipmentItem> SECONDARY_GUN = ITEMS.register("secondary_gun", () -> new EquipmentItem(EquipmentCategory.SECONDARY_GUN, new Item.Properties()));

    // 2.2.5 深海测试标靶与原型深海舰（演习靶场信标方块物品）
    public static final DeferredItem<NavalTargetBuoyItem> NAVAL_TARGET_BUOY = ITEMS.register("naval_target_buoy",
            () -> new NavalTargetBuoyItem(ModBlocks.TARGET_BEACON.get(), new Item.Properties().stacksTo(16)));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_CRUISER_SPAWN_EGG = ITEMS.register("abyssal_cruiser_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_CRUISER, 0x1F2430, 0xC82838, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_LIGHT_CARRIER_SPAWN_EGG = ITEMS.register("abyssal_light_carrier_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_LIGHT_CARRIER, 0x262D3F, 0x4EA3D8, new Item.Properties()));

    // 4.2.1 主世界传送门遗迹方块物品与残片（0.3.0）
    public static final DeferredItem<BlockItem> ABYSSAL_PORTAL_FRAME_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_PORTAL_FRAME);
    public static final DeferredItem<BlockItem> CRACKED_ABYSSAL_PORTAL_FRAME_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_BRICKS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_BRICKS);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_BRICK_STAIRS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_BRICK_STAIRS);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_BRICK_SLAB_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_BRICK_SLAB);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_BRICK_WALL_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_BRICK_WALL);
    public static final DeferredItem<BlockItem> ABYSSAL_GLOW_STONE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_GLOW_STONE);
    public static final DeferredItem<Item> ABYSSAL_PORTAL_FRAGMENT =
            ITEMS.registerSimpleItem("abyssal_portal_fragment");

    // 4.2.2 主世界补给站物品与轻型深海刷怪蛋（0.3.1）
    public static final DeferredItem<NavalTrophyItem> NAVAL_TROPHY = ITEMS.register("naval_trophy",
            () -> new NavalTrophyItem(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<SeaChartLocatorItem> SEA_CHART_LOCATOR = ITEMS.register("sea_chart_locator",
            () -> new SeaChartLocatorItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_SUPPLY_SHIP_SPAWN_EGG = ITEMS.register("abyssal_supply_ship_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_SUPPLY_SHIP, 0xDCE8F5, 0x3D80C4, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_DESTROYER_SPAWN_EGG = ITEMS.register("abyssal_destroyer_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_DESTROYER, 0x202736, 0xE05252, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_LIGHT_CRUISER_SPAWN_EGG = ITEMS.register("abyssal_light_cruiser_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_LIGHT_CRUISER, 0x242F42, 0x46B8C9, new Item.Properties()));

    // 4.2.3 前哨站军工建材、中阶传送门组件与深海战巡刷怪蛋（0.3.2）
    public static final DeferredItem<BlockItem> ABYSSAL_STEEL_DECK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STEEL_DECK);
    public static final DeferredItem<BlockItem> RUNWAY_MARKING_DECK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.RUNWAY_MARKING_DECK);
    public static final DeferredItem<BlockItem> ABYSSAL_WARNING_LAMP_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_WARNING_LAMP);
    public static final DeferredItem<AbyssalResonanceCoreItem> ABYSSAL_RESONANCE_CORE = ITEMS.register("abyssal_resonance_core",
            () -> new AbyssalResonanceCoreItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_BATTLECRUISER_SPAWN_EGG = ITEMS.register("abyssal_battlecruiser_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_BATTLECRUISER, 0x1A1E2B, 0xD92B4B, new Item.Properties()));

    // 4.2.4 深海基地高阶产物、调谐密钥与主力编制/要塞炮台刷怪蛋（0.3.3）
    public static final DeferredItem<com.lex0v0.piranport.content.item.ChaoticWillShardItem> CHAOTIC_WILL_SHARD =
            ITEMS.register("chaotic_will_shard",
                    () -> new com.lex0v0.piranport.content.item.ChaoticWillShardItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<com.lex0v0.piranport.content.item.AbyssalTuningKeyItem> ABYSSAL_TUNING_KEY =
            ITEMS.register("abyssal_tuning_key",
                    () -> new com.lex0v0.piranport.content.item.AbyssalTuningKeyItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<com.lex0v0.piranport.content.item.AbyssalCombatArchiveItem> ABYSSAL_COMBAT_ARCHIVE =
            ITEMS.register("abyssal_combat_archive",
                    () -> new com.lex0v0.piranport.content.item.AbyssalCombatArchiveItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_SUBMARINE_SPAWN_EGG = ITEMS.register("abyssal_submarine_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_SUBMARINE, 0x142A36, 0x3CE0E6, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_BATTLESHIP_SPAWN_EGG = ITEMS.register("abyssal_battleship_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_BATTLESHIP, 0x191524, 0xF02848, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_CARRIER_SPAWN_EGG = ITEMS.register("abyssal_carrier_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_CARRIER, 0x1C1B36, 0x9858F8, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> ABYSSAL_FORTRESS_TURRET_SPAWN_EGG = ITEMS.register("abyssal_fortress_turret_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntityTypes.ABYSSAL_FORTRESS_TURRET, 0x262D3B, 0xE63E4A, new Item.Properties()));

    // 4.2.5 遗迹美学重制新增建材方块物品（0.3.4，共 23 项）
    public static final DeferredItem<BlockItem> POLISHED_ABYSSAL_STONE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.POLISHED_ABYSSAL_STONE);
    public static final DeferredItem<BlockItem> POLISHED_ABYSSAL_STONE_STAIRS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.POLISHED_ABYSSAL_STONE_STAIRS);
    public static final DeferredItem<BlockItem> POLISHED_ABYSSAL_STONE_SLAB_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.POLISHED_ABYSSAL_STONE_SLAB);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_TILES_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_TILES);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_TILES_STAIRS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_TILES_STAIRS);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_TILES_SLAB_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_TILES_SLAB);
    public static final DeferredItem<BlockItem> CHISELED_ABYSSAL_STONE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.CHISELED_ABYSSAL_STONE);
    public static final DeferredItem<BlockItem> ABYSSAL_STONE_PILLAR_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STONE_PILLAR);
    public static final DeferredItem<BlockItem> CRACKED_ABYSSAL_STONE_BRICKS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS);
    public static final DeferredItem<BlockItem> BARNACLED_ABYSSAL_STONE_BRICKS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS);
    public static final DeferredItem<BlockItem> RED_ABYSSAL_DECK_LIGHT_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.RED_ABYSSAL_DECK_LIGHT);
    public static final DeferredItem<BlockItem> AMBER_ABYSSAL_DECK_LIGHT_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.AMBER_ABYSSAL_DECK_LIGHT);
    public static final DeferredItem<BlockItem> GREEN_ABYSSAL_DECK_LIGHT_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.GREEN_ABYSSAL_DECK_LIGHT);
    public static final DeferredItem<BlockItem> ABYSSAL_CONCRETE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_CONCRETE);
    public static final DeferredItem<BlockItem> ABYSSAL_CONCRETE_STAIRS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_CONCRETE_STAIRS);
    public static final DeferredItem<BlockItem> ABYSSAL_CONCRETE_SLAB_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_CONCRETE_SLAB);
    public static final DeferredItem<BlockItem> ABYSSAL_STEEL_GRATE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STEEL_GRATE);
    public static final DeferredItem<BlockItem> ABYSSAL_HULL_PLATE_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_HULL_PLATE);
    public static final DeferredItem<BlockItem> RUNWAY_THRESHOLD_DECK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.RUNWAY_THRESHOLD_DECK);
    public static final DeferredItem<BlockItem> ABYSSAL_STEEL_DECK_STAIRS_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STEEL_DECK_STAIRS);
    public static final DeferredItem<BlockItem> ABYSSAL_STEEL_DECK_SLAB_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ABYSSAL_STEEL_DECK_SLAB);
    public static final DeferredItem<BlockItem> HAZARD_STRIPE_BLOCK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.HAZARD_STRIPE_BLOCK);
    public static final DeferredItem<BlockItem> RUSTED_ABYSSAL_STEEL_DECK_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.RUSTED_ABYSSAL_STEEL_DECK);

    // 4.1.1/4.1.3 初始舰礼包、港区中枢提督府、提督终端、港区商店与港区餐厅物品
    public static final DeferredItem<com.lex0v0.piranport.content.item.StarterShipPackItem> STARTER_SHIP_PACK =
            ITEMS.register("starter_ship_pack",
                    () -> new com.lex0v0.piranport.content.item.StarterShipPackItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<BlockItem> ADMIRALTY_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ADMIRALTY);
    public static final DeferredItem<com.lex0v0.piranport.content.item.AdmiraltyTerminalItem> ADMIRALTY_TERMINAL =
            ITEMS.register("admiralty_terminal",
                    () -> new com.lex0v0.piranport.content.item.AdmiraltyTerminalItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<BlockItem> HARBOR_SHOP_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.HARBOR_SHOP);
    public static final DeferredItem<BlockItem> HARBOR_CANTEEN_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.HARBOR_CANTEEN);

    // 4.1.2 舾装图纸与夕张工程局工作台物品（0.3.6）
    public static final DeferredItem<com.lex0v0.piranport.content.item.OutfittingBlueprintItem> OUTFITTING_BLUEPRINT =
            ITEMS.register("outfitting_blueprint",
                    () -> new com.lex0v0.piranport.content.item.OutfittingBlueprintItem(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<BlockItem> ENGINEERING_BUREAU_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.ENGINEERING_BUREAU);
    public static final DeferredItem<BlockItem> HARBOR_ACADEMY_ITEM =
            ITEMS.registerSimpleBlockItem(ModBlocks.HARBOR_ACADEMY);

    // 4.3.1 双维陆海两栖归航浮标物品（0.4.0）
    public static final DeferredItem<com.lex0v0.piranport.content.item.HomingBuoyBlockItem> HOMING_BUOY_ITEM =
            ITEMS.register("homing_buoy",
                    () -> new com.lex0v0.piranport.content.item.HomingBuoyBlockItem(
                            ModBlocks.HOMING_BUOY.get(), new Item.Properties().stacksTo(16)));

    // 4.4 双维度海域战役战备券、跨维中继核心与指挥浮标方块物品
    public static final DeferredItem<Item> REQUISITION_TICKET = ITEMS.register("requisition_ticket",
            () -> new Item(new Item.Properties().stacksTo(64)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context,
                                            java.util.List<net.minecraft.network.chat.Component> tooltipComponents,
                                            net.minecraft.world.item.TooltipFlag tooltipFlag) {
                    tooltipComponents.add(net.minecraft.network.chat.Component.translatable("tooltip.piranport.requisition_ticket")
                            .withStyle(net.minecraft.ChatFormatting.GOLD));
                }
            });
    public static final DeferredItem<Item> DIMENSIONAL_RELAY_CORE = ITEMS.register("dimensional_relay_core",
            () -> new Item(new Item.Properties().stacksTo(16)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context,
                                            java.util.List<net.minecraft.network.chat.Component> tooltipComponents,
                                            net.minecraft.world.item.TooltipFlag tooltipFlag) {
                    tooltipComponents.add(net.minecraft.network.chat.Component.translatable("tooltip.piranport.dimensional_relay_core")
                            .withStyle(net.minecraft.ChatFormatting.AQUA));
                }
            });
    public static final DeferredItem<BlockItem> CAMPAIGN_COMMAND_BUOY_ITEM = ITEMS.register("campaign_command_buoy",
            () -> new BlockItem(ModBlocks.CAMPAIGN_COMMAND_BUOY.get(), new Item.Properties().stacksTo(16)));

    // 4.3.3 深海决战功勋货币与决战主岛中枢信标方块物品
    public static final DeferredItem<Item> MERIT_MEDAL = ITEMS.register("merit_medal",
            () -> new Item(new Item.Properties().stacksTo(64)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context,
                                            java.util.List<net.minecraft.network.chat.Component> tooltipComponents,
                                            net.minecraft.world.item.TooltipFlag tooltipFlag) {
                    tooltipComponents.add(net.minecraft.network.chat.Component.translatable("tooltip.piranport.merit_medal")
                            .withStyle(net.minecraft.ChatFormatting.GOLD));
                }
            });
    public static final DeferredItem<BlockItem> DECISIVE_COMMAND_BEACON_ITEM = ITEMS.register("decisive_command_beacon",
            () -> new BlockItem(ModBlocks.DECISIVE_COMMAND_BEACON.get(), new Item.Properties().stacksTo(16)));

    public static Item equipment(EquipmentCategory category) {
        return switch (category) {
            case MAIN_GUN -> MAIN_GUN.get();
            case TORPEDO_LAUNCHER -> TORPEDO_LAUNCHER.get();
            case DEPTH_CHARGE_PROJECTOR -> DEPTH_CHARGE_PROJECTOR.get();
            case MISSILE_LAUNCHER -> MISSILE_LAUNCHER.get();
            case FIGHTER -> FIGHTER.get();
            case BOMBER -> BOMBER.get();
            case TORPEDO_BOMBER -> TORPEDO_BOMBER.get();
            case RECONNAISSANCE_AIRCRAFT -> RECONNAISSANCE_AIRCRAFT.get();
            case ARMOR -> ARMOR.get();
            case PROPULSION_SYSTEM -> PROPULSION_SYSTEM.get();
            case RADAR -> RADAR.get();
            case SONAR -> SONAR.get();
            case QUICK_REPAIR -> QUICK_REPAIR.get();
            case DAMAGE_CONTROL -> DAMAGE_CONTROL.get();
            case SECONDARY_GUN -> SECONDARY_GUN.get();
        };
    }

    private ModItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }

    private static DeferredItem<Item> registerFood(String name, FoodProperties food) {
        return ITEMS.registerSimpleItem(name, new Item.Properties().stacksTo(16).food(food));
    }

    private static DeferredItem<Item> registerDrink(String name, FoodProperties food) {
        return ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(16).food(food)) {
            @Override
            public UseAnim getUseAnimation(ItemStack stack) {
                return UseAnim.DRINK;
            }

            @Override
            public SoundEvent getEatingSound() {
                return SoundEvents.GENERIC_DRINK;
            }
        });
    }
}
