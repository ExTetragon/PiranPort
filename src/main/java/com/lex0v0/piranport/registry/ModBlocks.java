package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.AbyssalDeckLightBlock;
import com.lex0v0.piranport.content.block.AbyssalPortalBlock;
import com.lex0v0.piranport.content.block.AbyssalPortalFrameBlock;
import com.lex0v0.piranport.content.block.AbyssalStonePillarBlock;
import com.lex0v0.piranport.content.block.CampaignCommandBuoyBlock;
import com.lex0v0.piranport.content.block.HomingBuoyBlock;
import com.lex0v0.piranport.content.block.RunwayMarkingDeckBlock;
import com.lex0v0.piranport.content.block.FuelBarrelBlock;
import com.lex0v0.piranport.content.block.ShipyardBlock;
import com.lex0v0.piranport.content.block.TargetBeaconBlock;
import com.lex0v0.piranport.content.block.DevelopmentFactoryBlock;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WaterloggedTransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册实体与流体方块，对应物品交由 ModItems 注册。
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PiranPort.MODID);
    public static final DeferredBlock<com.lex0v0.piranport.content.block.AmmunitionFactoryBlock> AMMUNITION_FACTORY = BLOCKS.register("ammunition_factory", () -> new com.lex0v0.piranport.content.block.AmmunitionFactoryBlock(machine()));
    public static final DeferredBlock<DevelopmentFactoryBlock> DEVELOPMENT_FACTORY = BLOCKS.register("development_factory", () -> new DevelopmentFactoryBlock(machine()));
    public static final DeferredBlock<ShipyardBlock> SHIPYARD = BLOCKS.register("shipyard", () -> new ShipyardBlock(machine()));

    // 三台制造设施共用金属外观、镐采集、开放模型及防活塞推动。
    private static BlockBehaviour.Properties machine() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).requiresCorrectToolForDrops()
                .noOcclusion().sound(SoundType.METAL).strength(4.0F, 8.0F).pushReaction(PushReaction.BLOCK);
    }

    // 3.1 矿物资源
    public static final DeferredBlock<Block> BAUXITE_ORE = BLOCKS.register("bauxite_ore",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .instrument(NoteBlockInstrument.BASEDRUM)
                    .requiresCorrectToolForDrops()
                    .strength(3.0F, 3.0F)));

    public static final DeferredBlock<Block> BAUXITE_BLOCK = BLOCKS.register("bauxite_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DIRT)
                    .instrument(NoteBlockInstrument.BASEDRUM)
                    .requiresCorrectToolForDrops()
                    .strength(5.0F, 6.0F)));

    public static final DeferredBlock<Block> ALUMINUM_BLOCK = BLOCKS.register("aluminum_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(5.0F, 6.0F)));

    public static final DeferredBlock<Block> SALTPETER_BLOCK = BLOCKS.register("saltpeter_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .instrument(NoteBlockInstrument.SNARE)
                    .sound(SoundType.SAND)
                    .strength(0.5F, 0.5F)));

    public static final DeferredBlock<Block> STEEL_BLOCK = BLOCKS.register("steel_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(6.0F, 13.0F)));

    public static final DeferredBlock<FuelBarrelBlock> FUEL_BARREL = BLOCKS.register("fuel_barrel",
            () -> new FuelBarrelBlock(BlockBehaviour.Properties.of()
                    .noOcclusion()
                    .mapColor(MapColor.METAL)
                    .instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(3.0F, 6.0F)
                    .pushReaction(PushReaction.BLOCK)));

    public static final DeferredBlock<TargetBeaconBlock> TARGET_BEACON = BLOCKS.register("naval_target_buoy",
            () -> new TargetBeaconBlock(BlockBehaviour.Properties.of()
                    .noOcclusion()
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .sound(SoundType.METAL)
                    .strength(1.5F, 6.0F)
                    .lightLevel(state -> 12)
                    .pushReaction(PushReaction.DESTROY)));

    // 4.2.1 主世界传送门遗迹与深海建筑基础石材（0.3.0）
    public static final DeferredBlock<AbyssalPortalFrameBlock> ABYSSAL_PORTAL_FRAME = BLOCKS.register("abyssal_portal_frame",
            () -> new AbyssalPortalFrameBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .instrument(NoteBlockInstrument.BASEDRUM)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .strength(12.0F, 1200.0F)
                    .pushReaction(PushReaction.BLOCK), false));

    public static final DeferredBlock<AbyssalPortalFrameBlock> CRACKED_ABYSSAL_PORTAL_FRAME = BLOCKS.register("cracked_abyssal_portal_frame",
            () -> new AbyssalPortalFrameBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .instrument(NoteBlockInstrument.BASEDRUM)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .strength(8.0F, 600.0F)
                    .lightLevel(state -> 4)
                    .pushReaction(PushReaction.BLOCK), true));

    private static BlockBehaviour.Properties abyssalStoneBrickProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_BLUE)
                .instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops()
                .sound(SoundType.DEEPSLATE_BRICKS)
                .strength(2.5F, 9.0F);
    }

    public static final DeferredBlock<Block> ABYSSAL_STONE_BRICKS = BLOCKS.register("abyssal_stone_bricks",
            () -> new Block(abyssalStoneBrickProperties()));

    public static final DeferredBlock<StairBlock> ABYSSAL_STONE_BRICK_STAIRS = BLOCKS.register("abyssal_stone_brick_stairs",
            () -> new StairBlock(ABYSSAL_STONE_BRICKS.get().defaultBlockState(), abyssalStoneBrickProperties()));

    public static final DeferredBlock<SlabBlock> ABYSSAL_STONE_BRICK_SLAB = BLOCKS.register("abyssal_stone_brick_slab",
            () -> new SlabBlock(abyssalStoneBrickProperties()));

    public static final DeferredBlock<WallBlock> ABYSSAL_STONE_BRICK_WALL = BLOCKS.register("abyssal_stone_brick_wall",
            () -> new WallBlock(abyssalStoneBrickProperties()));

    public static final DeferredBlock<Block> ABYSSAL_GLOW_STONE = BLOCKS.register("abyssal_glow_stone",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .instrument(NoteBlockInstrument.HAT)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE_TILES)
                    .strength(1.8F, 6.0F)
                    .lightLevel(state -> 11)));

    // 4.2.3 前哨站与深海基地共用军工建材（0.3.2）
    private static BlockBehaviour.Properties abyssalSteelDeckProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                .requiresCorrectToolForDrops()
                .sound(SoundType.NETHERITE_BLOCK)
                .strength(3.5F, 13.0F);
    }

    public static final DeferredBlock<Block> ABYSSAL_STEEL_DECK = BLOCKS.register("abyssal_steel_deck",
            () -> new Block(abyssalSteelDeckProperties()));

    public static final DeferredBlock<RunwayMarkingDeckBlock> RUNWAY_MARKING_DECK = BLOCKS.register("runway_marking_deck",
            () -> new RunwayMarkingDeckBlock(abyssalSteelDeckProperties()));

    public static final DeferredBlock<Block> ABYSSAL_WARNING_LAMP = BLOCKS.register("abyssal_warning_lamp",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .instrument(NoteBlockInstrument.HAT)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.LANTERN)
                    .strength(2.0F, 6.0F)
                    .lightLevel(state -> 12)));

    // 4.2.5 遗迹美学重制新增建材家族：深海石衍生与风化、三色甲板边灯、深海混凝土及军工钢材（0.3.4，共 23 项）
    public static final DeferredBlock<Block> POLISHED_ABYSSAL_STONE = BLOCKS.register("polished_abyssal_stone",
            () -> new Block(abyssalStoneBrickProperties()));
    public static final DeferredBlock<StairBlock> POLISHED_ABYSSAL_STONE_STAIRS = BLOCKS.register("polished_abyssal_stone_stairs",
            () -> new StairBlock(POLISHED_ABYSSAL_STONE.get().defaultBlockState(), abyssalStoneBrickProperties()));
    public static final DeferredBlock<SlabBlock> POLISHED_ABYSSAL_STONE_SLAB = BLOCKS.register("polished_abyssal_stone_slab",
            () -> new SlabBlock(abyssalStoneBrickProperties()));

    public static final DeferredBlock<Block> ABYSSAL_STONE_TILES = BLOCKS.register("abyssal_stone_tiles",
            () -> new Block(abyssalStoneBrickProperties()));
    public static final DeferredBlock<StairBlock> ABYSSAL_STONE_TILES_STAIRS = BLOCKS.register("abyssal_stone_tiles_stairs",
            () -> new StairBlock(ABYSSAL_STONE_TILES.get().defaultBlockState(), abyssalStoneBrickProperties()));
    public static final DeferredBlock<SlabBlock> ABYSSAL_STONE_TILES_SLAB = BLOCKS.register("abyssal_stone_tiles_slab",
            () -> new SlabBlock(abyssalStoneBrickProperties()));

    public static final DeferredBlock<Block> CHISELED_ABYSSAL_STONE = BLOCKS.register("chiseled_abyssal_stone",
            () -> new Block(abyssalStoneBrickProperties()));
    public static final DeferredBlock<AbyssalStonePillarBlock> ABYSSAL_STONE_PILLAR = BLOCKS.register("abyssal_stone_pillar",
            () -> new AbyssalStonePillarBlock(abyssalStoneBrickProperties().noOcclusion()));
    public static final DeferredBlock<Block> CRACKED_ABYSSAL_STONE_BRICKS = BLOCKS.register("cracked_abyssal_stone_bricks",
            () -> new Block(abyssalStoneBrickProperties().explosionResistance(6.0F)));
    public static final DeferredBlock<Block> BARNACLED_ABYSSAL_STONE_BRICKS = BLOCKS.register("barnacled_abyssal_stone_bricks",
            () -> new Block(abyssalStoneBrickProperties()));

    private static BlockBehaviour.Properties abyssalDeckLightProperties(MapColor color) {
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .noOcclusion()
                .requiresCorrectToolForDrops()
                .sound(SoundType.METAL)
                .strength(1.0F, 6.0F)
                .lightLevel(state -> 11);
    }

    public static final DeferredBlock<AbyssalDeckLightBlock> RED_ABYSSAL_DECK_LIGHT = BLOCKS.register("red_abyssal_deck_light",
            () -> new AbyssalDeckLightBlock(abyssalDeckLightProperties(MapColor.COLOR_RED)));
    public static final DeferredBlock<AbyssalDeckLightBlock> AMBER_ABYSSAL_DECK_LIGHT = BLOCKS.register("amber_abyssal_deck_light",
            () -> new AbyssalDeckLightBlock(abyssalDeckLightProperties(MapColor.COLOR_ORANGE)));
    public static final DeferredBlock<AbyssalDeckLightBlock> GREEN_ABYSSAL_DECK_LIGHT = BLOCKS.register("green_abyssal_deck_light",
            () -> new AbyssalDeckLightBlock(abyssalDeckLightProperties(MapColor.COLOR_LIGHT_GREEN)));

    private static BlockBehaviour.Properties abyssalConcreteProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.DEEPSLATE)
                .instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops()
                .sound(SoundType.DEEPSLATE)
                .strength(3.0F, 11.0F);
    }

    public static final DeferredBlock<Block> ABYSSAL_CONCRETE = BLOCKS.register("abyssal_concrete",
            () -> new Block(abyssalConcreteProperties()));
    public static final DeferredBlock<StairBlock> ABYSSAL_CONCRETE_STAIRS = BLOCKS.register("abyssal_concrete_stairs",
            () -> new StairBlock(ABYSSAL_CONCRETE.get().defaultBlockState(), abyssalConcreteProperties()));
    public static final DeferredBlock<SlabBlock> ABYSSAL_CONCRETE_SLAB = BLOCKS.register("abyssal_concrete_slab",
            () -> new SlabBlock(abyssalConcreteProperties()));

    public static final DeferredBlock<WaterloggedTransparentBlock> ABYSSAL_STEEL_GRATE = BLOCKS.register("abyssal_steel_grate",
            () -> new WaterloggedTransparentBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.COPPER_GRATE)
                    .strength(3.5F, 8.0F)
                    .noOcclusion()
                    .isValidSpawn(Blocks::never)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false)));

    public static final DeferredBlock<Block> ABYSSAL_HULL_PLATE = BLOCKS.register("abyssal_hull_plate",
            () -> new Block(abyssalSteelDeckProperties().explosionResistance(17.0F)));

    public static final DeferredBlock<RunwayMarkingDeckBlock> RUNWAY_THRESHOLD_DECK = BLOCKS.register("runway_threshold_deck",
            () -> new RunwayMarkingDeckBlock(abyssalSteelDeckProperties()));

    public static final DeferredBlock<StairBlock> ABYSSAL_STEEL_DECK_STAIRS = BLOCKS.register("abyssal_steel_deck_stairs",
            () -> new StairBlock(ABYSSAL_STEEL_DECK.get().defaultBlockState(), abyssalSteelDeckProperties()));

    public static final DeferredBlock<SlabBlock> ABYSSAL_STEEL_DECK_SLAB = BLOCKS.register("abyssal_steel_deck_slab",
            () -> new SlabBlock(abyssalSteelDeckProperties()));

    public static final DeferredBlock<Block> HAZARD_STRIPE_BLOCK = BLOCKS.register("hazard_stripe_block",
            () -> new Block(abyssalSteelDeckProperties()));

    public static final DeferredBlock<Block> RUSTED_ABYSSAL_STEEL_DECK = BLOCKS.register("rusted_abyssal_steel_deck",
            () -> new Block(abyssalSteelDeckProperties().explosionResistance(8.0F)));

    // 4.1.3 港区中枢提督府、港区商店与港区餐厅（0.3.7 正式替换海军锅/测绘台/港务联络台）
    public static final DeferredBlock<com.lex0v0.piranport.content.block.AdmiraltyBlock> ADMIRALTY = BLOCKS.register("admiralty",
            () -> new com.lex0v0.piranport.content.block.AdmiraltyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(3.0F, 7.0F)
                    .pushReaction(PushReaction.BLOCK)));

    public static final DeferredBlock<com.lex0v0.piranport.content.block.HarborShopBlock> HARBOR_SHOP = BLOCKS.register("harbor_shop",
            () -> new com.lex0v0.piranport.content.block.HarborShopBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE)
                    .noOcclusion()
                    .sound(SoundType.WOOD)
                    .strength(2.5F, 6.0F)
                    .pushReaction(PushReaction.BLOCK)));

    public static final DeferredBlock<com.lex0v0.piranport.content.block.HarborCanteenBlock> HARBOR_CANTEEN = BLOCKS.register("harbor_canteen",
            () -> new com.lex0v0.piranport.content.block.HarborCanteenBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .noOcclusion()
                    .sound(SoundType.WOOD)
                    .strength(2.5F, 6.0F)
                    .pushReaction(PushReaction.BLOCK)));

    // 4.1.2 工程局工作台（0.3.6 工程局与定向整备锚点）
    public static final DeferredBlock<com.lex0v0.piranport.content.block.EngineeringBureauBlock> ENGINEERING_BUREAU = BLOCKS.register("engineering_bureau",
            () -> new com.lex0v0.piranport.content.block.EngineeringBureauBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(3.5F, 7.0F)
                    .pushReaction(PushReaction.BLOCK)));

    // 4.1.4 港区学院（0.3.8 教官胜利号驻守与单核核心战术研修锚点）
    public static final DeferredBlock<com.lex0v0.piranport.content.block.HarborAcademyBlock> HARBOR_ACADEMY = BLOCKS.register("harbor_academy",
            () -> new com.lex0v0.piranport.content.block.HarborAcademyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.WOOD)
                    .strength(2.8F, 6.5F)
                    .pushReaction(PushReaction.BLOCK)));

    // 3.3 远征与无线物流设施（0.4.7）
    public static final DeferredBlock<com.lex0v0.piranport.content.block.OilRefineryBlock> OIL_REFINERY = BLOCKS.register("oil_refinery",
            () -> new com.lex0v0.piranport.content.block.OilRefineryBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(3.5F, 7.0F)
                    .lightLevel(state -> state.getValue(com.lex0v0.piranport.content.block.OilRefineryBlock.LIT) ? 9 : 0)
                    .pushReaction(PushReaction.BLOCK)));

    public static final DeferredBlock<com.lex0v0.piranport.content.block.ExpeditionDeskBlock> EXPEDITION_DESK = BLOCKS.register("expedition_desk",
            () -> new com.lex0v0.piranport.content.block.ExpeditionDeskBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(3.5F, 7.0F)
                    .pushReaction(PushReaction.BLOCK)));

    public static final DeferredBlock<com.lex0v0.piranport.content.block.PortRefineryBlock> PORT_REFINERY = BLOCKS.register("port_refinery",
            () -> new com.lex0v0.piranport.content.block.PortRefineryBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(3.5F, 7.0F)
                    .lightLevel(state -> state.getValue(com.lex0v0.piranport.content.block.PortRefineryBlock.LIT) ? 8 : 0)
                    .pushReaction(PushReaction.BLOCK)));

    // 4.3.1 深海传送门激活幕布与双维陆海两栖归航浮标（0.4.0）
    public static final DeferredBlock<AbyssalPortalBlock> ABYSSAL_PORTAL = BLOCKS.register("abyssal_portal",
            () -> new AbyssalPortalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .noCollission()
                    .strength(-1.0F)
                    .sound(SoundType.GLASS)
                    .lightLevel(state -> 11)
                    .noLootTable()
                    .pushReaction(PushReaction.BLOCK)));

    public static final DeferredBlock<HomingBuoyBlock> HOMING_BUOY = BLOCKS.register("homing_buoy",
            () -> new HomingBuoyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .strength(8.0F, 600.0F)
                    .lightLevel(state -> com.lex0v0.piranport.domain.world.AbyssalDimensionConstants.homingBuoyLightLevel(
                            state.getValue(HomingBuoyBlock.CHARGES)))
                    .pushReaction(PushReaction.BLOCK)));

    // 4.4 双维度海域战役「海域共鸣核心」方块（星辉式悬空水晶，无掉落表、防活塞、战中/待领奖抗爆防拆）
    public static final DeferredBlock<CampaignCommandBuoyBlock> CAMPAIGN_COMMAND_BUOY = BLOCKS.register("campaign_command_buoy",
            () -> new CampaignCommandBuoyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .noOcclusion()
                    .sound(SoundType.AMETHYST)
                    .strength(25.0F, 1200.0F)
                    .lightLevel(state -> state.getValue(CampaignCommandBuoyBlock.PHASE).lightLevel())
                    .noLootTable()
                    .pushReaction(PushReaction.BLOCK)));

    // 4.3.3 深海决战主岛「深渊共鸣核心」方块（星辉式悬空主晶，战中/未领奖 1 格抗爆防拆，其余时间自由拆除）
    public static final DeferredBlock<com.lex0v0.piranport.content.block.DecisiveCommandBeaconBlock> DECISIVE_COMMAND_BEACON =
            BLOCKS.register("decisive_command_beacon",
                    () -> new com.lex0v0.piranport.content.block.DecisiveCommandBeaconBlock(BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_PURPLE)
                            .noOcclusion()
                            .sound(SoundType.AMETHYST)
                            .strength(25.0F, 1200.0F)
                            .lightLevel(state -> state.getValue(
                                    com.lex0v0.piranport.content.block.DecisiveCommandBeaconBlock.STATE).lightLevel())
                            .noLootTable()
                            .pushReaction(PushReaction.BLOCK)));

    // 流体方块
    public static final DeferredBlock<LiquidBlock> CRUDE_OIL_BLOCK = BLOCKS.register("crude_oil",
            () -> new LiquidBlock(ModFluids.CRUDE_OIL.get(), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .replaceable()
                    .noCollission()
                    .strength(100.0F)
                    .noLootTable()
                    .liquid()
                    .pushReaction(PushReaction.DESTROY)));

    public static final DeferredBlock<LiquidBlock> FUEL_OIL_BLOCK = BLOCKS.register("fuel_oil",
            () -> new LiquidBlock(ModFluids.FUEL_OIL.get(), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .replaceable()
                    .noCollission()
                    .strength(100.0F)
                    .noLootTable()
                    .liquid()
                    .pushReaction(PushReaction.DESTROY)));

    private ModBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
