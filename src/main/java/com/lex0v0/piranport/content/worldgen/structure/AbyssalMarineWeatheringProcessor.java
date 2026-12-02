package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructureProcessors;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

// 水线海拔感知风化处理器：按相对海平面高度动态打散石砖、楼梯、台阶、墙与氧化铜肌理，严格保护门框、光源、宝箱与燃料桶。
public final class AbyssalMarineWeatheringProcessor extends StructureProcessor {
    public static final MapCodec<AbyssalMarineWeatheringProcessor> CODEC = Codec.FLOAT
            .optionalFieldOf("strength", 1.0F)
            .xmap(AbyssalMarineWeatheringProcessor::new, AbyssalMarineWeatheringProcessor::strength);

    public static final AbyssalMarineWeatheringProcessor DEFAULT = new AbyssalMarineWeatheringProcessor(1.0F);

    private final float strength;

    public AbyssalMarineWeatheringProcessor(float strength) {
        this.strength = Math.clamp(strength, 0.0F, 1.0F);
    }

    public float strength() {
        return strength;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return ModStructureProcessors.ABYSSAL_MARINE_WEATHERING.get();
    }

    @Override
    public @Nullable StructureTemplate.StructureBlockInfo process(
            LevelReader level,
            BlockPos offset,
            BlockPos pos,
            StructureTemplate.StructureBlockInfo originalInfo,
            StructureTemplate.StructureBlockInfo currentInfo,
            StructurePlaceSettings settings,
            @Nullable StructureTemplate template) {
        BlockState state = currentInfo.state();
        Block block = state.getBlock();

        // 绝不替换门框、幽光石、燃料桶或任何容器。
        if (block == ModBlocks.ABYSSAL_PORTAL_FRAME.get()
                || block == ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get()
                || block == ModBlocks.ABYSSAL_GLOW_STONE.get()
                || block == ModBlocks.FUEL_BARREL.get()
                || block == Blocks.CHEST
                || block == Blocks.BARREL) {
            return currentInfo;
        }

        if (strength <= 0.0F) {
            return currentInfo;
        }

        BlockPos worldPos = currentInfo.pos();
        int seaLevel = level.getSeaLevel();
        int relY = worldPos.getY() - seaLevel;
        RandomSource random = RandomSource.create(worldPos.asLong() * 341873128712L + 132897987541L);

        BlockState replaced = weatherBlock(state, relY, random);
        if (replaced == state) {
            return currentInfo;
        }
        return new StructureTemplate.StructureBlockInfo(worldPos, replaced, currentInfo.nbt());
    }

    public BlockState weatherBlock(BlockState state, int relY, RandomSource random) {
        Block block = state.getBlock();
        float roll = random.nextFloat();

        if (block == ModBlocks.ABYSSAL_STONE_BRICKS.get()) {
            if (relY < 0) {
                // 水下区：偏向暗海晶石与苔石砖。
                if (roll < 0.22F * strength) return Blocks.DARK_PRISMARINE.defaultBlockState();
                if (roll < 0.40F * strength) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
                if (roll < 0.54F * strength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.64F * strength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            } else if (relY <= 1) {
                // 浪溅潮间带：深湿深板岩与裂纹砖混搭。
                if (roll < 0.22F * strength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.36F * strength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
                if (roll < 0.48F * strength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                if (roll < 0.56F * strength) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
            } else {
                // 水上干燥区：以深海石砖为主，穿插裂纹深板岩与砖瓦。
                if (roll < 0.18F * strength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.30F * strength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
                if (roll < 0.38F * strength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            }
            return state;
        }

        if (block == Blocks.DEEPSLATE_BRICKS) {
            if (relY < 0) {
                if (roll < 0.24F * strength) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
                if (roll < 0.40F * strength) return Blocks.DARK_PRISMARINE.defaultBlockState();
                if (roll < 0.52F * strength) return ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
            } else {
                if (roll < 0.20F * strength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.32F * strength) return ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get()) {
            if (roll < 0.30F * strength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState());
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get()) {
            if (roll < 0.30F * strength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState());
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()) {
            if (roll < 0.30F * strength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState());
            }
            return state;
        }

        if (block == Blocks.WAXED_OXIDIZED_COPPER || block == Blocks.WAXED_WEATHERED_COPPER
                || block == Blocks.WAXED_EXPOSED_COPPER || block == Blocks.WAXED_OXIDIZED_CUT_COPPER) {
            if (roll < 0.28F * strength) return Blocks.WAXED_WEATHERED_COPPER.defaultBlockState();
            if (roll < 0.50F * strength) return Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
            if (roll < 0.65F * strength) return Blocks.WAXED_EXPOSED_COPPER.defaultBlockState();
            return Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState();
        }

        if (block == Blocks.DARK_OAK_PLANKS) {
            if (roll < 0.22F * strength) return Blocks.SPRUCE_PLANKS.defaultBlockState();
            if (roll < 0.30F * strength) return Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
            return state;
        }

        return state;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copyCommonProperties(BlockState from, BlockState to) {
        BlockState result = to;
        for (Property prop : from.getProperties()) {
            if (result.hasProperty(prop)) {
                result = result.setValue(prop, from.getValue(prop));
            }
        }
        return result;
    }
}
