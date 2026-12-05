package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructureProcessors;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

// 四层非均匀海洋斑块风化处理器（0.3.4 遗迹美学重制升级版）：
// 1) 同色系风化（cracked / barnacled / rusted），彻底移除苔石砖与蓝灰跨色系杂斑；
// 2) 深海基地水下密闭干室护罩门禁（dryInteriorBox 内关闭水下生物附着）；
// 3) 暗海晶石仅在 relY <= -2 出现并随水深递增概率；
// 4) 铜饰严格按切制铜 vs 铜块分族氧化（补齐斑驳/轻度氧化切制铜），木板绝不跨材质变石材。
public final class AbyssalMarineWeatheringProcessor extends StructureProcessor {
    public static final MapCodec<AbyssalMarineWeatheringProcessor> CODEC = Codec.FLOAT
            .optionalFieldOf("strength", 1.0F)
            .xmap(AbyssalMarineWeatheringProcessor::new, AbyssalMarineWeatheringProcessor::strength);

    public static final AbyssalMarineWeatheringProcessor DEFAULT = new AbyssalMarineWeatheringProcessor(1.0F);
    public static final AbyssalMarineWeatheringProcessor SUPPLY_STATION = new AbyssalMarineWeatheringProcessor(0.75F);
    public static final AbyssalMarineWeatheringProcessor OUTPOST = new AbyssalMarineWeatheringProcessor(0.45F);

    private static final float PATCH_SCALE = 4.5F;
    private static volatile @Nullable Set<Block> weatherableBlocks;
    private static volatile @Nullable Set<Block> protectedBlocks;

    private final float strength;
    private final @Nullable BoundingBox dryInteriorBox;

    public AbyssalMarineWeatheringProcessor(float strength) {
        this(strength, null);
    }

    public AbyssalMarineWeatheringProcessor(float strength, @Nullable BoundingBox dryInteriorBox) {
        this.strength = Math.clamp(strength, 0.0F, 1.0F);
        this.dryInteriorBox = dryInteriorBox;
    }

    public static AbyssalMarineWeatheringProcessor of(float strength) {
        return new AbyssalMarineWeatheringProcessor(strength, null);
    }

    public static AbyssalMarineWeatheringProcessor of(float strength, @Nullable BoundingBox dryInteriorBox) {
        return new AbyssalMarineWeatheringProcessor(strength, dryInteriorBox);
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
        if (strength <= 0.0F) {
            return currentInfo;
        }
        BlockState state = currentInfo.state();
        if (!isWeatherableBlock(state.getBlock())) {
            return currentInfo;
        }

        BlockPos worldPos = currentInfo.pos();
        int seaLevel = level.getSeaLevel();
        int relY = worldPos.getY() - seaLevel;
        boolean dryProtected = dryInteriorBox != null && dryInteriorBox.isInside(worldPos);
        float patch = samplePatchNoise(worldPos.getX(), worldPos.getY(), worldPos.getZ());
        float roll = hashRoll(worldPos);

        BlockState replaced = weatherBlockWithRoll(state, relY, patch, roll, dryProtected);
        if (replaced == state) {
            return currentInfo;
        }
        return new StructureTemplate.StructureBlockInfo(worldPos, replaced, currentInfo.nbt());
    }

    private static boolean isWeatherableBlock(Block block) {
        Set<Block> set = weatherableBlocks;
        if (set == null) {
            set = buildWeatherableBlocks();
            weatherableBlocks = set;
        }
        return set.contains(block);
    }

    private static Set<Block> buildWeatherableBlocks() {
        Set<Block> set = Collections.newSetFromMap(new IdentityHashMap<>(32));
        set.add(ModBlocks.ABYSSAL_STEEL_DECK.get());
        set.add(ModBlocks.ABYSSAL_HULL_PLATE.get());
        set.add(ModBlocks.ABYSSAL_CONCRETE.get());
        set.add(ModBlocks.POLISHED_ABYSSAL_STONE.get());
        set.add(ModBlocks.ABYSSAL_STONE_TILES.get());
        set.add(ModBlocks.ABYSSAL_STONE_BRICKS.get());
        set.add(Blocks.DEEPSLATE_BRICKS);
        set.add(ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get());
        set.add(ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get());
        set.add(ModBlocks.ABYSSAL_STONE_BRICK_WALL.get());
        set.add(Blocks.WAXED_CUT_COPPER);
        set.add(Blocks.WAXED_EXPOSED_CUT_COPPER);
        set.add(Blocks.WAXED_WEATHERED_CUT_COPPER);
        set.add(Blocks.WAXED_OXIDIZED_CUT_COPPER);
        set.add(Blocks.WAXED_COPPER_BLOCK);
        set.add(Blocks.WAXED_EXPOSED_COPPER);
        set.add(Blocks.WAXED_WEATHERED_COPPER);
        set.add(Blocks.WAXED_OXIDIZED_COPPER);
        set.add(Blocks.DARK_OAK_PLANKS);
        return set;
    }

    public static boolean isProtectedBlock(Block block) {
        if (block instanceof BannerBlock || block instanceof WallBannerBlock) {
            return true;
        }
        Set<Block> set = protectedBlocks;
        if (set == null) {
            set = buildProtectedBlocks();
            protectedBlocks = set;
        }
        return set.contains(block);
    }

    private static Set<Block> buildProtectedBlocks() {
        Set<Block> set = Collections.newSetFromMap(new IdentityHashMap<>(64));
        set.add(ModBlocks.ABYSSAL_PORTAL_FRAME.get());
        set.add(ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get());
        set.add(ModBlocks.ABYSSAL_GLOW_STONE.get());
        set.add(ModBlocks.ABYSSAL_WARNING_LAMP.get());
        set.add(ModBlocks.RED_ABYSSAL_DECK_LIGHT.get());
        set.add(ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get());
        set.add(ModBlocks.GREEN_ABYSSAL_DECK_LIGHT.get());
        set.add(ModBlocks.RUNWAY_MARKING_DECK.get());
        set.add(ModBlocks.RUNWAY_THRESHOLD_DECK.get());
        set.add(ModBlocks.HAZARD_STRIPE_BLOCK.get());
        set.add(ModBlocks.CHISELED_ABYSSAL_STONE.get());
        set.add(ModBlocks.ABYSSAL_STONE_PILLAR.get());
        set.add(ModBlocks.ABYSSAL_STEEL_GRATE.get());
        set.add(ModBlocks.DECISIVE_COMMAND_BEACON.get());
        set.add(ModBlocks.FUEL_BARREL.get());
        set.add(Blocks.CHEST);
        set.add(Blocks.BARREL);
        set.add(Blocks.CARTOGRAPHY_TABLE);
        set.add(Blocks.REDSTONE_LAMP);
        set.add(Blocks.REDSTONE_BLOCK);
        set.add(Blocks.SUSPICIOUS_GRAVEL);
        set.add(Blocks.SUSPICIOUS_SAND);
        set.add(Blocks.LIGHTNING_ROD);
        set.add(Blocks.LADDER);
        set.add(Blocks.LANTERN);
        set.add(Blocks.SOUL_LANTERN);
        set.add(Blocks.COPPER_GRATE);
        set.add(Blocks.EXPOSED_COPPER_GRATE);
        set.add(Blocks.WEATHERED_COPPER_GRATE);
        set.add(Blocks.OXIDIZED_COPPER_GRATE);
        set.add(Blocks.WAXED_COPPER_GRATE);
        set.add(Blocks.WAXED_EXPOSED_COPPER_GRATE);
        set.add(Blocks.WAXED_WEATHERED_COPPER_GRATE);
        set.add(Blocks.WAXED_OXIDIZED_COPPER_GRATE);
        set.add(Blocks.GLASS);
        set.add(Blocks.GLASS_PANE);
        set.add(Blocks.TINTED_GLASS);
        set.add(Blocks.GRAY_STAINED_GLASS);
        set.add(Blocks.GRAY_STAINED_GLASS_PANE);
        set.add(Blocks.CYAN_STAINED_GLASS);
        set.add(Blocks.CYAN_STAINED_GLASS_PANE);
        set.add(Blocks.LIGHT_BLUE_STAINED_GLASS);
        set.add(Blocks.LIGHT_BLUE_STAINED_GLASS_PANE);
        set.add(Blocks.BLACK_STAINED_GLASS);
        return set;
    }

    private static float hashRoll(BlockPos worldPos) {
        long z = worldPos.asLong() * 341873128712L + 132897987541L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= (z >>> 31);
        return ((z >>> 40) & 0xFFFFFFL) * (1.0F / (float) (1 << 24));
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
        return weatherBlock(state, relY, patch, random, false);
    }

    public BlockState weatherBlock(BlockState state, int relY, float patch, RandomSource random, boolean dryProtected) {
        return weatherBlockWithRoll(state, relY, patch, random.nextFloat(), dryProtected);
    }

    private BlockState weatherBlockWithRoll(BlockState state, int relY, float patch, float roll, boolean dryProtected) {
        Block block = state.getBlock();
        float threshold = (relY < 0 && !dryProtected) ? 0.36F : (relY <= 1 ? 0.44F : 0.50F);
        if (patch < threshold) {
            return state;
        }
        float clusterFactor = Mth.clamp((patch - threshold) / (1.0F - threshold), 0.0F, 1.0F);
        float localStrength = Mth.clamp((0.40F + 0.90F * clusterFactor) * strength, 0.0F, 1.0F);

        // 暗海晶石仅在非干室且水下 >= 2 格出现，并随水深递增出现概率。
        float prismarineChance = (!dryProtected && relY <= -2)
                ? Mth.clamp(0.08F + (-relY - 2) * 0.038F, 0.08F, 0.34F)
                : 0.0F;

        // 1. 钢制甲板与船壳钢板：P2 统一由锈蚀钢甲板接管，绝不变石砖或苔藓。
        if (block == ModBlocks.ABYSSAL_STEEL_DECK.get() || block == ModBlocks.ABYSSAL_HULL_PLATE.get()) {
            if (patch < 0.64F) return state;
            float rate = (block == ModBlocks.ABYSSAL_HULL_PLATE.get()) ? 0.24F : 0.30F;
            if (roll < rate * localStrength) {
                return ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get().defaultBlockState();
            }
            return state;
        }

        // 2. 深海混凝土：在本族中克制风化，仅水线/重斑块呈现少量磨损石面。
        if (block == ModBlocks.ABYSSAL_CONCRETE.get()) {
            if (patch < 0.60F) return state;
            if (roll < 0.18F * localStrength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            if (roll < 0.28F * localStrength) return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            return state;
        }

        // 3. 磨制深海石（线脚/框边）：极低概率裂纹，保留清晰明度台阶。
        if (block == ModBlocks.POLISHED_ABYSSAL_STONE.get()) {
            if (patch > 0.80F && roll < 0.18F * localStrength) {
                return ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
            }
            return state;
        }

        // 4. 深海石台砖：在斑块中心拉高对比度（裂纹/藤壶/深板岩台砖），外缘整洁区保留原貌。
        if (block == ModBlocks.ABYSSAL_STONE_TILES.get()) {
            if (relY < 0 && !dryProtected) {
                if (roll < 0.38F * localStrength) return ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                if (roll < 0.56F * localStrength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
            } else {
                if (roll < 0.30F * localStrength) return ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                if (roll < 0.50F * localStrength) return Blocks.DEEPSLATE_TILES.defaultBlockState();
            }
            return state;
        }

        // 5. 深海石砖：同色系裂纹 / 深板岩砖 / 水下藤壶 / 深度递增暗海晶石，强化斑块聚类与整洁区反差。
        if (block == ModBlocks.ABYSSAL_STONE_BRICKS.get()) {
            if (relY < 0 && !dryProtected) {
                if (prismarineChance > 0.0F && roll < prismarineChance * localStrength) {
                    return Blocks.DARK_PRISMARINE.defaultBlockState();
                }
                if (roll < (prismarineChance + 0.55F) * localStrength) {
                    return ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                }
                if (roll < (prismarineChance + 0.78F) * localStrength) {
                    return ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                }
            } else if (relY <= 1 && !dryProtected) {
                if (roll < 0.48F * localStrength) {
                    return ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                }
                if (roll < 0.72F * localStrength) {
                    return ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                }
                if (roll < 0.84F * localStrength) {
                    return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                }
            } else {
                if (roll < 0.52F * localStrength) {
                    return ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                }
                if (roll < 0.74F * localStrength) {
                    return Blocks.DEEPSLATE_BRICKS.defaultBlockState();
                }
                if (roll < 0.85F * localStrength) {
                    return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                }
            }
            return state;
        }

        // 6. 深板岩砖：不再替成苔石砖，也不与深海石砖逐格混铺。
        if (block == Blocks.DEEPSLATE_BRICKS) {
            if (relY < 0 && !dryProtected) {
                if (prismarineChance > 0.0F && roll < prismarineChance * 0.70F * localStrength) {
                    return Blocks.DARK_PRISMARINE.defaultBlockState();
                }
                if (roll < 0.34F * localStrength) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                if (roll < 0.52F * localStrength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
            } else {
                if (roll < 0.38F * localStrength) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
            }
            return state;
        }

        // 7. 深海石砖楼梯 / 台阶 / 墙：保同色系为主，高斑块低概率转深海石台砖或深板岩衍生件。
        if (block == ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get()) {
            if (patch > 0.68F && roll < 0.22F * localStrength) {
                return copyCommonProperties(state, ModBlocks.ABYSSAL_STONE_TILES_STAIRS.get().defaultBlockState());
            }
            if (patch > 0.78F && roll < 0.30F * localStrength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState());
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get()) {
            if (patch > 0.68F && roll < 0.22F * localStrength) {
                return copyCommonProperties(state, ModBlocks.ABYSSAL_STONE_TILES_SLAB.get().defaultBlockState());
            }
            if (patch > 0.78F && roll < 0.30F * localStrength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState());
            }
            return state;
        }

        if (block == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()) {
            if (patch > 0.74F && roll < 0.18F * localStrength) {
                return copyCommonProperties(state, Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState());
            }
            return state;
        }

        // 8. 铜饰严格分族 + 保护油罐竖向渐变：仅在高斑块区对当前氧化等级做 +1 阶风化，绝不将铜罐拉平为全绿。
        if (block == Blocks.WAXED_CUT_COPPER || block == Blocks.WAXED_EXPOSED_CUT_COPPER
                || block == Blocks.WAXED_WEATHERED_CUT_COPPER || block == Blocks.WAXED_OXIDIZED_CUT_COPPER) {
            if (patch > 0.62F && roll < 0.42F * localStrength) {
                if (block == Blocks.WAXED_CUT_COPPER) return Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState();
                if (block == Blocks.WAXED_EXPOSED_CUT_COPPER) return Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState();
                if (block == Blocks.WAXED_WEATHERED_CUT_COPPER) return Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
            }
            return state;
        }

        if (block == Blocks.WAXED_COPPER_BLOCK || block == Blocks.WAXED_EXPOSED_COPPER
                || block == Blocks.WAXED_WEATHERED_COPPER || block == Blocks.WAXED_OXIDIZED_COPPER) {
            if (patch > 0.62F && roll < 0.42F * localStrength) {
                if (block == Blocks.WAXED_COPPER_BLOCK) return Blocks.WAXED_EXPOSED_COPPER.defaultBlockState();
                if (block == Blocks.WAXED_EXPOSED_COPPER) return Blocks.WAXED_WEATHERED_COPPER.defaultBlockState();
                if (block == Blocks.WAXED_WEATHERED_COPPER) return Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState();
            }
            return state;
        }

        // 9. 木构件只在木色系内风化，绝不跨材质变石材。
        if (block == Blocks.DARK_OAK_PLANKS) {
            if (roll < 0.30F * localStrength) return Blocks.SPRUCE_PLANKS.defaultBlockState();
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
