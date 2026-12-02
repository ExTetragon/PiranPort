package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructureProcessors;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

// 四层非均匀海洋斑块风化处理器（0.3.0～0.3.3 共用）：
// 1) 按建筑年代分级（遗迹 1.0 / 补给站 0.75 / 前哨站 0.45±0.15）；
// 2) 基于世界坐标的 3D 低频三线性插值斑块噪声（尺度 4.5 格），告别逐格均匀椒盐麻点，且跨拼装缝自然连贯；
// 3) 水线海拔分层（水下青苔海晶石 / 潮间带湿深板岩 / 水上斑块裂纹）；
// 4) 钢制甲板克制补丁风化，严格保护门框、标线主干、光源、宝箱与燃料桶。
public final class AbyssalMarineWeatheringProcessor extends StructureProcessor {
    public static final MapCodec<AbyssalMarineWeatheringProcessor> CODEC = Codec.FLOAT
            .optionalFieldOf("strength", 1.0F)
            .xmap(AbyssalMarineWeatheringProcessor::new, AbyssalMarineWeatheringProcessor::strength);

    public static final AbyssalMarineWeatheringProcessor DEFAULT = new AbyssalMarineWeatheringProcessor(1.0F);
    public static final AbyssalMarineWeatheringProcessor SUPPLY_STATION = new AbyssalMarineWeatheringProcessor(0.75F);
    public static final AbyssalMarineWeatheringProcessor OUTPOST = new AbyssalMarineWeatheringProcessor(0.45F);

    private static final float PATCH_SCALE = 4.5F;

    private final float strength;

    public AbyssalMarineWeatheringProcessor(float strength) {
        this.strength = Math.clamp(strength, 0.0F, 1.0F);
    }

    public static AbyssalMarineWeatheringProcessor of(float strength) {
        return new AbyssalMarineWeatheringProcessor(strength);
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
        if (isProtectedBlock(state.getBlock()) || strength <= 0.0F) {
            return currentInfo;
        }

        BlockPos worldPos = currentInfo.pos();
        int seaLevel = level.getSeaLevel();
        int relY = worldPos.getY() - seaLevel;
        float patch = samplePatchNoise(worldPos.getX(), worldPos.getY(), worldPos.getZ());
        RandomSource random = RandomSource.create(worldPos.asLong() * 341873128712L + 132897987541L);

        BlockState replaced = weatherBlock(state, relY, patch, random);
        if (replaced == state) {
            return currentInfo;
        }
        return new StructureTemplate.StructureBlockInfo(worldPos, replaced, currentInfo.nbt());
    }

    public static boolean isProtectedBlock(Block block) {
        return block == ModBlocks.ABYSSAL_PORTAL_FRAME.get()
                || block == ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get()
                || block == ModBlocks.ABYSSAL_GLOW_STONE.get()
                || block == ModBlocks.ABYSSAL_WARNING_LAMP.get()
                || block == ModBlocks.RUNWAY_MARKING_DECK.get()
                || block == ModBlocks.FUEL_BARREL.get()
                || block == Blocks.CHEST
                || block == Blocks.BARREL
                || block == Blocks.REDSTONE_LAMP
                || block == Blocks.REDSTONE_BLOCK;
    }

    // 3D 低频格点三线性插值斑块噪声，输出 [0, 1] 连续分布，形成 4–6 格尺度的成团风化斑块。
    public static float samplePatchNoise(int x, int y, int z) {
        float fx = x / PATCH_SCALE;
        float fy = y / PATCH_SCALE;
        float fz = z / PATCH_SCALE;
        int ix = Mth.floor(fx);
        int iy = Mth.floor(fy);
        int iz = Mth.floor(fz);
        float tx = smoothstep(fx - ix);
        float ty = smoothstep(fy - iy);
        float tz = smoothstep(fz - iz);

        float c000 = latticeHash(ix, iy, iz);
        float c100 = latticeHash(ix + 1, iy, iz);
        float c010 = latticeHash(ix, iy + 1, iz);
        float c110 = latticeHash(ix + 1, iy + 1, iz);
        float c001 = latticeHash(ix, iy, iz + 1);
        float c101 = latticeHash(ix + 1, iy, iz + 1);
        float c011 = latticeHash(ix, iy + 1, iz + 1);
        float c111 = latticeHash(ix + 1, iy + 1, iz + 1);

        float x00 = Mth.lerp(tx, c000, c100);
        float x10 = Mth.lerp(tx, c010, c110);
        float x01 = Mth.lerp(tx, c001, c101);
        float x11 = Mth.lerp(tx, c011, c111);
        float y0 = Mth.lerp(ty, x00, x10);
        float y1 = Mth.lerp(ty, x01, x11);
        return Mth.lerp(tz, y0, y1);
    }

    private static float smoothstep(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    private static float latticeHash(int x, int y, int z) {
        long h = x * 374761393L + y * 668265263L + z * 2147483647L;
        h = (h ^ (h >>> 13)) * 1274126177L;
        h ^= (h >>> 16);
        return (h & 0xFFFFL) / 65535.0F;
    }

    public BlockState weatherBlock(BlockState state, int relY, float patch, RandomSource random) {
        Block block = state.getBlock();
        // 水线以下稍放宽斑块门槛，水上干燥区低于 0.45 保持整片干净原材质，制造明显块面呼吸感。
        float threshold = relY < 0 ? 0.30F : (relY <= 1 ? 0.38F : 0.45F);
        if (patch < threshold) {
            return state;
        }
        float clusterFactor = Mth.clamp((patch - threshold) / (1.0F - threshold), 0.0F, 1.0F);
        float localStrength = Mth.clamp((0.35F + 0.95F * clusterFactor) * strength, 0.0F, 1.0F);
        float roll = random.nextFloat();

        // 0.3.2 钢制甲板克制风化：仅在高斑块处呈现少量磨损补丁，绝不变成苔藓或圆石。
        if (block == ModBlocks.ABYSSAL_STEEL_DECK.get()) {
            if (patch < 0.70F) return state;
            if (roll < 0.16F * localStrength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
            if (roll < 0.26F * localStrength) return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICKS.get()) {
            if (relY < 0) {
                if (roll < 0.28F * localStrength) return Blocks.DARK_PRISMARINE.defaultBlockState();
                if (roll < 0.52F * localStrength) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
                if (roll < 0.68F * localStrength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.78F * localStrength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            } else if (relY <= 1) {
                if (roll < 0.28F * localStrength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.46F * localStrength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
                if (roll < 0.60F * localStrength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                if (roll < 0.70F * localStrength) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
            } else {
                if (roll < 0.28F * localStrength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.44F * localStrength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
                if (roll < 0.54F * localStrength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            }
            return state;
        }

        if (block == Blocks.DEEPSLATE_BRICKS) {
            if (relY < 0) {
                if (roll < 0.30F * localStrength) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
                if (roll < 0.50F * localStrength) return Blocks.DARK_PRISMARINE.defaultBlockState();
                if (roll < 0.64F * localStrength) return ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
            } else {
                if (roll < 0.28F * localStrength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                if (roll < 0.44F * localStrength) return ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get()) {
            if (roll < 0.42F * localStrength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState());
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get()) {
            if (roll < 0.42F * localStrength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState());
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()) {
            if (roll < 0.42F * localStrength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState());
            }
            return state;
        }

        if (block == Blocks.WAXED_OXIDIZED_COPPER || block == Blocks.WAXED_WEATHERED_COPPER
                || block == Blocks.WAXED_EXPOSED_COPPER || block == Blocks.WAXED_OXIDIZED_CUT_COPPER) {
            // 铜饰按斑块值分区成片氧化，高斑块区全绿氧化、中斑块区风化斑驳。
            if (patch > 0.72F) return Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState();
            if (roll < 0.40F * localStrength) return Blocks.WAXED_WEATHERED_COPPER.defaultBlockState();
            if (roll < 0.66F * localStrength) return Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
            if (roll < 0.80F * localStrength) return Blocks.WAXED_EXPOSED_COPPER.defaultBlockState();
            return state;
        }

        if (block == Blocks.DARK_OAK_PLANKS) {
            if (roll < 0.30F * localStrength) return Blocks.SPRUCE_PLANKS.defaultBlockState();
            if (roll < 0.42F * localStrength) return Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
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
