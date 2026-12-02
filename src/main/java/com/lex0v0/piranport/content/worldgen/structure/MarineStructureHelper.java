package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.registry.ModBlocks;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

// 主世界海洋建筑共享放置与地形后处理底座（0.3.0～0.3.3 复用）：开阔水域预检、海床支柱延伸、冰洋破冰、受保护边缘战损与漂浮残骸。
public final class MarineStructureHelper {
    public static final int MAX_PILLAR_EXTEND = 40;

    private MarineStructureHelper() {}

    // 水面变体前置预检：中心及四角共 5 点均须满足最小水深且无陆地山体/高冰山遮挡。
    public static boolean checkOpenSurfaceWater(Structure.GenerationContext context,
                                                int minX, int minZ, int sizeX, int sizeZ, int minWaterDepth) {
        int seaLevel = context.chunkGenerator().getSeaLevel();
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        int[][] points = {
                {minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}, {midX, midZ}
        };
        for (int[] pt : points) {
            int oceanFloor = context.chunkGenerator().getFirstOccupiedHeight(
                    pt[0], pt[1], Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
            int surface = context.chunkGenerator().getFirstOccupiedHeight(
                    pt[0], pt[1], Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
            if (oceanFloor > seaLevel - minWaterDepth) {
                return false;
            }
            if (surface > seaLevel + 1) {
                return false;
            }
        }
        return true;
    }

    // 海底沉没变体前置预检：中心及四角海床高差 <= maxHeightDiff，且最高海床点 <= seaLevel - minSubmergedDepth。
    public static OptionalInt findSubmergedSeabedY(Structure.GenerationContext context,
                                                   int minX, int minZ, int sizeX, int sizeZ,
                                                   int minSubmergedDepth, int maxHeightDiff) {
        int seaLevel = context.chunkGenerator().getSeaLevel();
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        int[][] points = {
                {minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}, {midX, midZ}
        };
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int[] pt : points) {
            int floorY = context.chunkGenerator().getFirstOccupiedHeight(
                    pt[0], pt[1], Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
            if (floorY > seaLevel - minSubmergedDepth) {
                return OptionalInt.empty();
            }
            minY = Math.min(minY, floorY);
            maxY = Math.max(maxY, floorY);
        }
        if (maxY - minY > maxHeightDiff) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(minY);
    }

    // 自适应海床支撑柱：从模板底面承重支柱格沿 -Y 向下填补水下深海石/苔石/暗海晶石柱，直至触及实心海床或上限深度。
    public static void extendSupportPillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                    BoundingBox structBox, int baseY, int maxExtend,
                                                    RandomSource random) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minYLimit = Math.max(level.getMinBuildHeight() + 1, baseY - maxExtend);
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                cursor.set(x, baseY, z);
                BlockState anchor = level.getBlockState(cursor);
                if (!isPillarAnchorBlock(anchor)) {
                    continue;
                }
                for (int y = baseY - 1; y >= minYLimit; y--) {
                    cursor.set(x, y, z);
                    BlockState existing = level.getBlockState(cursor);
                    if (!isReplaceableWaterOrAir(existing)) {
                        break;
                    }
                    level.setBlock(cursor, chooseUnderwaterPillarBlock(random), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    // 海底沉没变体底部托实：仅向下补足 1–4 格防止不平海床边角悬空。
    public static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxFill, random);
    }

    // 冰洋破冰：清理结构外接盒外扩 1 格内海面及上方 1 格的冰盖，防止封死登岸台阶、门框与宝箱。
    public static void clearOverheadIce(WorldGenLevel level, BoundingBox chunkBox,
                                        BoundingBox structBox, int seaLevel) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX() - 1, chunkBox.minX());
        int maxX = Math.min(structBox.maxX() + 1, chunkBox.maxX());
        int minZ = Math.max(structBox.minZ() - 1, chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ() + 1, chunkBox.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = seaLevel - 1; y <= seaLevel + 2; y++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(BlockTags.ICE)) {
                        level.setBlock(cursor, y < seaLevel ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    // 外围海面漂浮残骸点缀：在结构外围 2–5 格开阔水面上撒落少量 1×1 漂浮木板半砖或断桩。
    public static void scatterFloatingDebris(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, int seaLevel,
                                             RandomSource random, int attempts) {
        BlockPos.MutableBlockPos waterPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < attempts; i++) {
            int side = random.nextInt(4);
            int offset = 2 + random.nextInt(4);
            int x;
            int z;
            if (side == 0) {
                x = structBox.minX() - offset;
                z = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            } else if (side == 1) {
                x = structBox.maxX() + offset;
                z = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            } else if (side == 2) {
                x = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
                z = structBox.minZ() - offset;
            } else {
                x = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
                z = structBox.maxZ() + offset;
            }
            if (!chunkBox.isInside(x, seaLevel, z)) continue;
            waterPos.set(x, seaLevel - 1, z);
            abovePos.set(x, seaLevel, z);
            if (!level.getFluidState(waterPos).is(FluidTags.WATER)) continue;
            if (!level.getBlockState(abovePos).isAir()) continue;
            BlockState debris = random.nextFloat() < 0.72F
                    ? Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                    : Blocks.DARK_OAK_FENCE.defaultBlockState();
            level.setBlock(abovePos, debris, Block.UPDATE_CLIENTS);
        }
    }

    // 受保护边界的局部边缘战损蚀刻：仅蚀刻高层可损毁装饰边（栏杆/墙顶/屋檐），严格保护门框、楼梯、台阶、宝箱、油桶与光源。
    public static void applyEdgeBattleDamage(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, int minDamageY,
                                             RandomSource random, int craterCount) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int maxY = structBox.maxY();
        if (maxY < minDamageY) return;
        for (int c = 0; c < craterCount; c++) {
            int cx = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
            int cz = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            int cy = minDamageY + random.nextInt(Math.max(1, maxY - minDamageY + 1));
            double r = 1.4 + random.nextDouble() * 0.9;
            double rSq = r * r;
            int ir = (int) Math.ceil(r);
            for (int x = Math.max(cx - ir, chunkBox.minX()); x <= Math.min(cx + ir, chunkBox.maxX()); x++) {
                for (int y = Math.max(Math.max(cy - ir, minDamageY), chunkBox.minY()); y <= Math.min(cy + ir, chunkBox.maxY()); y++) {
                    for (int z = Math.max(cz - ir, chunkBox.minZ()); z <= Math.min(cz + ir, chunkBox.maxZ()); z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        if (isDamageableDecor(existing)) {
                            level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    private static boolean isDamageableDecor(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.IRON_BARS
                || b == Blocks.DEEPSLATE_BRICK_WALL
                || b == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()
                || b == Blocks.DARK_OAK_FENCE;
    }

    private static boolean isPillarAnchorBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.CRACKED_DEEPSLATE_BRICKS
                || b == Blocks.DEEPSLATE_TILES
                || b == Blocks.COBBLED_DEEPSLATE
                || b == Blocks.MOSSY_STONE_BRICKS
                || b == Blocks.DARK_PRISMARINE
                || b == Blocks.POLISHED_DEEPSLATE
                || b == Blocks.WAXED_OXIDIZED_COPPER
                || b == Blocks.WAXED_WEATHERED_COPPER
                || b == Blocks.WAXED_EXPOSED_COPPER
                || b == Blocks.WAXED_OXIDIZED_CUT_COPPER;
    }

    private static boolean isReplaceableWaterOrAir(BlockState state) {
        return state.isAir()
                || state.getFluidState().is(FluidTags.WATER)
                || state.is(Blocks.KELP)
                || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SEAGRASS)
                || state.is(Blocks.TALL_SEAGRASS);
    }

    private static BlockState chooseUnderwaterPillarBlock(RandomSource random) {
        float r = random.nextFloat();
        if (r < 0.35F) return Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        if (r < 0.60F) return ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
        if (r < 0.78F) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        if (r < 0.90F) return Blocks.DARK_PRISMARINE.defaultBlockState();
        return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
    }
}
