package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.block.AbyssalStonePillarBlock;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModFluids;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

// 主世界海洋与沿海建筑共享放置与地形后处理底座（0.3.4 美学与工程契约重构）：
// 覆盖模板局部锚点四向反推、零强载开阔水域与沿海定向、局部陆侧护坡、动态石岸净空、四级时代沉箱支柱、
// 片级确定性跨区块战损与 16 格按材落屑、连接边保护、温暖/冰冻/深渊群系覆层及避让泊位的漂浮残骸。

// 海洋结构基础支撑与桩基模块：处理浅海/深海桩柱延展、岸壁填筑、冰盖/净空清理与水下基座填充。
final class MarineFoundationSupport {
    private MarineFoundationSupport() {}

    static void extendSupportPillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                    BoundingBox structBox, int baseY, int maxExtend,
                                                    RandomSource random) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxExtend, random, MarineStructureHelper.PillarEra.ANCIENT_STONE);
    }

    // 时代匹配海床承重桩基延伸 + 触底碎石扩底过渡（严格裁剪在 chunkBox 内）。
    static void extendSupportPillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                    BoundingBox structBox, int baseY, int maxExtend,
                                                    RandomSource random, MarineStructureHelper.PillarEra era) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minYLimit = Math.max(level.getMinBuildHeight() + 1, baseY - maxExtend);
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                cursor.set(x, baseY, z);
                BlockState anchor = level.getBlockState(cursor);
                if (!isPillarAnchorBlock(anchor)) {
                    continue;
                }
                extrudePillarColumn(level, chunkBox, cursor, x, baseY, z, minYLimit, anchor, random, era);
            }
        }
    }

    // 百米深水专用复合沉箱基础（Pack 4：适配深海意志世界 sea_level=127、21–107 格水深，严守 chunkBox 裁剪与跨区块确定性）：
    // 1) 水下 5 格阶梯收分防浪裙板（外沿藤壶石砖 + 内收船壳/混凝土），消除浅水露细腿悬浮感；
    // 2) 向内收束的离散 2×2 承重桥墩（含显式石柱锚点）下潜至海床并扩脚过渡；
    // 3) 每下潜 12 格拉通一层含水钢格栅 + 深海石砖水平交叉桁架，仅落于实体结构投影下方，绝不侵占内湾与航道。
    static void extendDeepOceanPillars(WorldGenLevel level, BoundingBox chunkBox,
                                              BoundingBox structBox, BoundingBox deckBox,
                                              int baseY, int seaLevel, int maxExtend,
                                              RandomSource random, MarineStructureHelper.PillarEra era,
                                              boolean extrudeExplicitPillars) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minYLimit = Math.max(level.getMinBuildHeight() + 1, baseY - maxExtend);
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());

        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState concrete = ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState();
        BlockState barnacled = ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
        BlockState stoneBricks = ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
        BlockState steelGrate = ModBlocks.ABYSSAL_STEEL_GRATE.get().defaultBlockState();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                cursor.set(x, baseY, z);
                BlockState anchor = level.getBlockState(cursor);
                if (!isPillarAnchorBlock(anchor)) {
                    continue;
                }

                // 1. 4–5 格阶梯收分水下装甲裙板（仅替换水/空气/海草，触底即止）
                int skirtDepth = deepOceanSkirtDepth(x, z, deckBox);
                int skirtBottomY = Math.max(minYLimit, baseY - skirtDepth);
                for (int y = baseY - 1; y >= skirtBottomY; y--) {
                    cursor.set(x, y, z);
                    BlockState existing = level.getBlockState(cursor);
                    if (!isReplaceableWaterOrAir(existing)) {
                        break;
                    }
                    int dy = baseY - y;
                    BlockState placed;
                    if (dy <= 2 && skirtDepth <= 2) {
                        placed = barnacled;
                    } else if (dy <= 3) {
                        placed = hull;
                    } else {
                        placed = concrete;
                    }
                    level.setBlock(cursor, placed, Block.UPDATE_CLIENTS);
                }

                // 2. 离散 2×2 承重桥墩（或显式石柱锚点）延伸至海床并带海底扩底过渡
                boolean explicitPillar = extrudeExplicitPillars && anchor.is(ModBlocks.ABYSSAL_STONE_PILLAR.get());
                boolean isPier = explicitPillar || isDeepOceanPierColumn(x, z, deckBox);
                if (isPier) {
                    int pierStartY = Math.max(minYLimit, baseY - skirtDepth);
                    extrudePillarColumn(level, chunkBox, cursor, x, pierStartY, z, minYLimit, anchor, random, era);
                    continue;
                }

                // 3. 每下降 12 格拉通水平交叉桁架（含水钢格栅 + 深海石砖，严禁悬空越过海床或露出航道）
                if (isDeepOceanCrossBraceColumn(x, z, deckBox)) {
                    int firstCheckY = Math.max(minYLimit, baseY - MarineStructureHelper.DEEP_OCEAN_SKIRT_DEPTH - 2);
                    for (int y = firstCheckY; y >= minYLimit + 1; y--) {
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        if (!isReplaceableWaterOrAir(existing)) {
                            break; // 触底即停，不穿入海床下方
                        }
                        if (!isDeepOceanBraceLevel(y, seaLevel, baseY)) {
                            continue;
                        }
                        boolean useBricks = Math.floorMod(x + z, 3) == 0;
                        BlockState braceState = useBricks
                                ? stoneBricks
                                : steelGrate.setValue(BlockStateProperties.WATERLOGGED,
                                        existing.getFluidState().is(FluidTags.WATER));
                        level.setBlock(cursor, braceState, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    // 纯数学：按距离 deckBox 边界的内收格数计算阶梯裙板下探深度（外缘 1 格 → 次外圈 3 格 → 核心区 5 格）。
    static int deepOceanSkirtDepth(int x, int z, BoundingBox deckBox) {
        if (x < deckBox.minX() || x > deckBox.maxX() || z < deckBox.minZ() || z > deckBox.maxZ()) {
            return 1;
        }
        int distEdge = Math.min(
                Math.min(x - deckBox.minX(), deckBox.maxX() - x),
                Math.min(z - deckBox.minZ(), deckBox.maxZ() - z));
        int minSpan = Math.min(deckBox.getXSpan(), deckBox.getZSpan());
        if (minSpan <= 6) {
            return distEdge == 0 ? 2 : MarineStructureHelper.DEEP_OCEAN_SKIRT_DEPTH;
        }
        if (distEdge == 0) {
            return 1;
        }
        if (distEdge == 1) {
            return 3;
        }
        return MarineStructureHelper.DEEP_OCEAN_SKIRT_DEPTH;
    }

    // 纯数学：判断高度 y 是否为深海 12 格周期水平交叉桁架层。
    static boolean isDeepOceanBraceLevel(int y, int seaLevel, int baseY) {
        int depthBelowSea = seaLevel - y;
        return y <= baseY - MarineStructureHelper.DEEP_OCEAN_SKIRT_DEPTH - 2
                && depthBelowSea >= MarineStructureHelper.DEEP_OCEAN_BRACE_INTERVAL
                && depthBelowSea % MarineStructureHelper.DEEP_OCEAN_BRACE_INTERVAL == 0;
    }

    // 纯数学：向内收束的 2×2 深海桥墩列（收束进防浪裙板下方，避免外露侵占航道）。
    static boolean isDeepOceanPierColumn(int x, int z, BoundingBox deckBox) {
        int insetX = deckBox.getXSpan() >= 10 ? 2 : 1;
        int insetZ = deckBox.getZSpan() >= 10 ? 2 : 1;
        int minX = deckBox.minX() + insetX;
        int maxX = deckBox.maxX() - insetX;
        int minZ = deckBox.minZ() + insetZ;
        int maxZ = deckBox.maxZ() - insetZ;
        if (minX > maxX || minZ > maxZ || x < minX || x > maxX || z < minZ || z > maxZ) {
            return false;
        }
        int thickX = (maxX - minX + 1) >= 5 ? 2 : 1;
        int thickZ = (maxZ - minZ + 1) >= 5 ? 2 : 1;
        return isOnDeepPierStation(x, minX, maxX, thickX) && isOnDeepPierStation(z, minZ, maxZ, thickZ);
    }

    // 纯数学：连接相邻 2×2 深海桥墩的水平桁架网格线（沿内收轴线分布，不覆盖整片实心面积）。
    static boolean isDeepOceanCrossBraceColumn(int x, int z, BoundingBox deckBox) {
        int insetX = deckBox.getXSpan() >= 10 ? 2 : 1;
        int insetZ = deckBox.getZSpan() >= 10 ? 2 : 1;
        int minX = deckBox.minX() + insetX;
        int maxX = deckBox.maxX() - insetX;
        int minZ = deckBox.minZ() + insetZ;
        int maxZ = deckBox.maxZ() - insetZ;
        if (minX > maxX || minZ > maxZ || x < minX || x > maxX || z < minZ || z > maxZ) {
            return false;
        }
        int thickX = (maxX - minX + 1) >= 5 ? 2 : 1;
        int thickZ = (maxZ - minZ + 1) >= 5 ? 2 : 1;
        return isOnDeepBraceAxis(x, minX, maxX, thickX) || isOnDeepBraceAxis(z, minZ, maxZ, thickZ);
    }

    private static boolean isOnDeepPierStation(int coord, int min, int max, int thick) {
        int span = max - min + 1;
        if (span <= thick * 2 + 2) {
            return coord < min + thick || coord > max - thick;
        }
        int usable = span - thick;
        int segments = Math.max(1, (int) Math.round(usable / 9.0));
        for (int i = 0; i <= segments; i++) {
            int start = min + (int) Math.round(i * (double) usable / segments);
            if (coord >= start && coord < start + thick) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOnDeepBraceAxis(int coord, int min, int max, int thick) {
        int span = max - min + 1;
        if (span <= thick * 2 + 2) {
            return coord == min || coord == max;
        }
        int usable = span - thick;
        int segments = Math.max(1, (int) Math.round(usable / 9.0));
        for (int i = 0; i <= segments; i++) {
            int start = min + (int) Math.round(i * (double) usable / segments);
            if (coord == start) {
                return true;
            }
        }
        return false;
    }

    // 海上高脚平台柱基延伸：仅在 deckBox 外缘角柱/分跨边柱（及可选显式石柱）处向下立柱，保持平台正下方水体贯通镂空。
    static void extendOffshorePillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                     BoundingBox structBox, BoundingBox deckBox,
                                                     int baseY, int maxExtend, RandomSource random,
                                                     MarineStructureHelper.PillarEra era, boolean extrudeExplicitPillars) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minYLimit = Math.max(level.getMinBuildHeight() + 1, baseY - maxExtend);
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                cursor.set(x, baseY, z);
                BlockState anchor = level.getBlockState(cursor);
                if (!isPillarAnchorBlock(anchor)) {
                    continue;
                }
                boolean explicitPillar = extrudeExplicitPillars && anchor.is(ModBlocks.ABYSSAL_STONE_PILLAR.get());
                if (!explicitPillar && !isOffshoreStiltColumn(x, z, deckBox)) {
                    continue;
                }
                extrudePillarColumn(level, chunkBox, cursor, x, baseY, z, minYLimit, anchor, random, era);
            }
        }
    }

    static boolean isOffshoreStiltColumn(int x, int z, BoundingBox deckBox) {
        if (x < deckBox.minX() || x > deckBox.maxX() || z < deckBox.minZ() || z > deckBox.maxZ()) {
            return false;
        }
        int spanX = deckBox.getXSpan();
        int spanZ = deckBox.getZSpan();
        int thickX = spanX >= 6 ? 2 : 1;
        int thickZ = spanZ >= 6 ? 2 : 1;
        boolean onXEdge = (x < deckBox.minX() + thickX) || (x > deckBox.maxX() - thickX);
        boolean onZEdge = (z < deckBox.minZ() + thickZ) || (z > deckBox.maxZ() - thickZ);
        if (!onXEdge && !onZEdge) {
            return false;
        }
        return (onXEdge && isOnStiltStation(z, deckBox.minZ(), deckBox.maxZ(), thickZ))
                || (onZEdge && isOnStiltStation(x, deckBox.minX(), deckBox.maxX(), thickX));
    }

    private static boolean isOnStiltStation(int coord, int min, int max, int thick) {
        if (coord < min || coord > max) return false;
        int span = max - min + 1;
        if (span <= thick * 2 + 1) {
            return coord < min + thick || coord > max - thick;
        }
        int usable = span - thick;
        int segments = Math.max(1, (int) Math.round(usable / 8.0));
        for (int i = 0; i <= segments; i++) {
            int start = min + (int) Math.round(i * (double) usable / segments);
            if (coord >= start && coord < start + thick) {
                return true;
            }
        }
        return false;
    }

    private static void extrudePillarColumn(WorldGenLevel level, BoundingBox chunkBox,
                                            BlockPos.MutableBlockPos cursor, int x, int baseY, int z,
                                            int minYLimit, BlockState anchor, RandomSource random, MarineStructureHelper.PillarEra era) {
        int bottomY = baseY;
        for (int y = baseY - 1; y >= minYLimit; y--) {
            cursor.set(x, y, z);
            BlockState existing = level.getBlockState(cursor);
            if (!isReplaceableWaterOrAir(existing)) {
                break;
            }
            BlockState placed = chooseUnderwaterPillarBlock(random, era, anchor);
            if (placed.hasProperty(AbyssalStonePillarBlock.WATERLOGGED)) {
                placed = placed.setValue(AbyssalStonePillarBlock.WATERLOGGED, existing.getFluidState().is(FluidTags.WATER));
            }
            level.setBlock(cursor, placed, Block.UPDATE_CLIENTS);
            bottomY = y;
        }
        // 若锚点或水下延伸段包含三维瘦身深海石柱，统一重算该竖列各节的 part（single/top/middle/bottom），避免生成一串独立单节。
        if (bottomY < baseY) {
            AbyssalStonePillarBlock pillarBlock = ModBlocks.ABYSSAL_STONE_PILLAR.get();
            for (int y = bottomY; y <= baseY; y++) {
                cursor.set(x, y, z);
                BlockState state = level.getBlockState(cursor);
                if (state.is(pillarBlock) && state.getValue(AbyssalStonePillarBlock.AXIS) == Direction.Axis.Y) {
                    BlockState resolved = pillarBlock.resolveStateInWorld(
                            level, cursor, Direction.Axis.Y, state.getValue(AbyssalStonePillarBlock.WATERLOGGED));
                    if (resolved != state) {
                        level.setBlock(cursor, resolved, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        if (bottomY < baseY) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int sx = x + d.getStepX();
                int sz = z + d.getStepZ();
                if (!chunkBox.isInside(sx, bottomY, sz)) continue;
                BlockPos footPos = new BlockPos(sx, bottomY, sz);
                if (isReplaceableWaterOrAir(level.getBlockState(footPos))
                        && !isReplaceableWaterOrAir(level.getBlockState(footPos.below()))
                        && random.nextFloat() < 0.42F) {
                    level.setBlock(footPos, chooseSkirtBlock(random, era), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    // 沿海陆侧局部护坡（替代会向深海跑道下隆起人工岛的原版 beard_thin）：仅对陆侧组件补混凝土/碎石护脚与挡土裙边。
    static void extendLandEmbankment(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int baseY, int maxExtend,
                                            RandomSource random, Direction seawardDirection) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY,
                Math.min(maxExtend, MarineStructureHelper.MAX_LAND_FOUNDATION_EXTEND), random, MarineStructureHelper.PillarEra.MILITARY_CONCRETE);
        Direction landward = seawardDirection.getOpposite();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minY = Math.max(level.getMinBuildHeight() + 1, baseY - Math.min(maxExtend, MarineStructureHelper.MAX_LAND_FOUNDATION_EXTEND));
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                boolean onLandEdge = switch (landward) {
                    case NORTH -> z == structBox.minZ();
                    case SOUTH -> z == structBox.maxZ();
                    case WEST -> x == structBox.minX();
                    case EAST -> x == structBox.maxX();
                    default -> false;
                };
                if (!onLandEdge) continue;
                int bx = x + landward.getStepX();
                int bz = z + landward.getStepZ();
                if (!chunkBox.isInside(bx, baseY, bz)) continue;
                for (int y = baseY; y >= minY; y--) {
                    cursor.set(bx, y, bz);
                    BlockState existing = level.getBlockState(cursor);
                    if (!existing.isAir() && !existing.getFluidState().is(FluidTags.WATER)) {
                        break;
                    }
                    level.setBlock(cursor, random.nextFloat() < 0.65F
                            ? ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState()
                            : Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    // 沿海动态净空清理（落模板前执行，不外扩水平边界）：覆盖最高 24 格塔台并清理石岸自然岩石。
    static void clearCoastalHeadroom(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int deckTopY, int clearHeight) {
        int effectiveMaxY = Math.min(level.getMaxBuildHeight() - 1,
                Math.max(deckTopY + clearHeight, structBox.maxY() + 2));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = deckTopY + 1; y <= effectiveMaxY; y++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (MarineDecayAndBiomeSupport.isNaturalCoastalIntrusion(state)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random) {
        fillSubmergedFoundation(level, chunkBox, structBox, baseY, maxFill, random, MarineStructureHelper.PillarEra.ANCIENT_STONE);
    }

    static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random, MarineStructureHelper.PillarEra era) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxFill, random, era);
    }

    // 冰洋破冰：清理结构外接盒外扩 1 格内海面及上方 1 格冰盖，保护登岸台阶、门框与宝箱不被冰堵死。
    static void clearOverheadIce(WorldGenLevel level, BoundingBox chunkBox,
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


    static boolean isPillarAnchorBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                || b == ModBlocks.POLISHED_ABYSSAL_STONE.get()
                || b == ModBlocks.ABYSSAL_STONE_PILLAR.get()
                || b == ModBlocks.ABYSSAL_CONCRETE.get()
                || b == ModBlocks.ABYSSAL_STEEL_DECK.get()
                || b == ModBlocks.ABYSSAL_HULL_PLATE.get()
                || b == ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get()
                || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.CRACKED_DEEPSLATE_BRICKS
                || b == Blocks.DEEPSLATE_TILES
                || b == Blocks.COBBLED_DEEPSLATE
                || b == Blocks.DARK_PRISMARINE
                || b == Blocks.POLISHED_DEEPSLATE
                || b == Blocks.SANDSTONE
                || b == Blocks.CUT_SANDSTONE
                || b == Blocks.WAXED_OXIDIZED_COPPER
                || b == Blocks.WAXED_WEATHERED_COPPER
                || b == Blocks.WAXED_EXPOSED_COPPER
                || b == Blocks.WAXED_OXIDIZED_CUT_COPPER
                || b == Blocks.WAXED_WEATHERED_CUT_COPPER
                || b == Blocks.WAXED_EXPOSED_CUT_COPPER;
    }

    static boolean isReplaceableWaterOrAir(BlockState state) {
        return state.isAir()
                || state.getFluidState().is(FluidTags.WATER)
                || state.is(Blocks.KELP)
                || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SEAGRASS)
                || state.is(Blocks.TALL_SEAGRASS);
    }

    static BlockState chooseUnderwaterPillarBlock(RandomSource random, MarineStructureHelper.PillarEra era, BlockState anchor) {
        float r = random.nextFloat();
        return switch (era) {
            case ANCIENT_STONE -> {
                if (anchor.is(ModBlocks.ABYSSAL_STONE_PILLAR.get()) && r < 0.72F) {
                    yield anchor;
                }
                if (r < 0.45F) yield ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                if (r < 0.72F) yield ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                if (r < 0.88F) yield Blocks.DARK_PRISMARINE.defaultBlockState();
                yield Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            }
            case SALVAGED_SUPPLY -> {
                if (r < 0.42F) yield Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                if (r < 0.74F) yield ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                yield Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            }
            case MILITARY_CONCRETE -> {
                if (r < 0.65F) yield ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState();
                if (r < 0.86F) yield ModBlocks.ABYSSAL_STONE_TILES.get().defaultBlockState();
                yield Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            }
            case ABYSSAL_FORTRESS -> {
                if (r < 0.46F) yield ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState();
                if (r < 0.78F) yield ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
                if (r < 0.90F) yield ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
                yield Blocks.DEEPSLATE_TILES.defaultBlockState();
            }
        };
    }

    static BlockState chooseSkirtBlock(RandomSource random, MarineStructureHelper.PillarEra era) {
        return switch (era) {
            case ANCIENT_STONE -> random.nextFloat() < 0.6F
                    ? Blocks.COBBLED_DEEPSLATE.defaultBlockState()
                    : ModBlocks.ABYSSAL_STONE_TILES.get().defaultBlockState();
            case SALVAGED_SUPPLY -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            case MILITARY_CONCRETE, ABYSSAL_FORTRESS -> random.nextFloat() < 0.5F
                    ? ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState()
                    : Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        };
    }
}
