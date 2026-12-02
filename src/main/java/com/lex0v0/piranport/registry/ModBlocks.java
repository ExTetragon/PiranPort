package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.AbyssalPortalFrameBlock;
import com.lex0v0.piranport.content.block.RunwayMarkingDeckBlock;
import com.lex0v0.piranport.content.block.FuelBarrelBlock;
import com.lex0v0.piranport.content.block.ShipyardBlock;
import com.lex0v0.piranport.content.block.TargetBeaconBlock;
import com.lex0v0.piranport.content.block.DevelopmentFactoryBlock;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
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
                    .strength(6.0F, 10.0F)));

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
                .strength(2.5F, 6.0F);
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
    public static final DeferredBlock<Block> ABYSSAL_STEEL_DECK = BLOCKS.register("abyssal_steel_deck",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK)
                    .strength(3.5F, 8.0F)));

    public static final DeferredBlock<RunwayMarkingDeckBlock> RUNWAY_MARKING_DECK = BLOCKS.register("runway_marking_deck",
            () -> new RunwayMarkingDeckBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK)
                    .strength(3.5F, 8.0F)));

    public static final DeferredBlock<Block> ABYSSAL_WARNING_LAMP = BLOCKS.register("abyssal_warning_lamp",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .instrument(NoteBlockInstrument.HAT)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.LANTERN)
                    .strength(2.0F, 6.0F)
                    .lightLevel(state -> 12)));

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
