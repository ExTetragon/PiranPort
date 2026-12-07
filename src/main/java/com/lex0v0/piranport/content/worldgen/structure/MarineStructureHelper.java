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
public final class MarineStructureHelper {
    public static final int MAX_PILLAR_EXTEND = 40;
    public static final int MAX_LAND_FOUNDATION_EXTEND = 12;
    public static final int DEEP_OCEAN_SKIRT_DEPTH = 5;
    public static final int DEEP_OCEAN_BRACE_INTERVAL = 12;
    private static final Direction[] ALL_DIRECTIONS = Direction.values();

    public enum DecayProfile {
        ANCIENT_RUIN(0.34F, 2, 1, 0, 0),
        WAR_TORN_SUPPLY(0.22F, 2, 1, 1, 0),
        ACTIVE_OUTPOST(0.10F, 1, 0, 2, 0),
        ACTIVE_FORTRESS(0.04F, 0, 0, 2, 0);

        public final float edgeNibbleChance;
        public final int roofBreachCount;
        public final int deckPitCount;
        public final int scorchHotspotCount;
        public final int debrisClusterAttempts;

        DecayProfile(float edgeNibbleChance, int roofBreachCount, int deckPitCount,
                     int scorchHotspotCount, int debrisClusterAttempts) {
            this.edgeNibbleChance = edgeNibbleChance;
            this.roofBreachCount = roofBreachCount;
            this.deckPitCount = deckPitCount;
            this.scorchHotspotCount = scorchHotspotCount;
            this.debrisClusterAttempts = debrisClusterAttempts;
        }
    }

    public enum PillarEra {
        ANCIENT_STONE,
        SALVAGED_SUPPLY,
        MILITARY_CONCRETE,
        ABYSSAL_FORTRESS
    }

    public enum BiomeThemeKind {
        PORTAL_RUIN,
        SUPPLY_STATION,
        OUTPOST,
        ABYSSAL_BASE
    }

    public record CoastalPlacement(BlockPos origin, Rotation rotation, Direction seawardDirection) {}

    private MarineStructureHelper() {}

    // 水平方向掩码与旋转辅助工具（供多片拼装传递 connectedSides）。
    public static Set<Direction> rotatedHorizontalSides(Rotation rotation, Direction... localDirs) {
        java.util.EnumSet<Direction> out = java.util.EnumSet.noneOf(Direction.class);
        for (Direction d : localDirs) {
            if (d.getAxis().isHorizontal()) {
                out.add(rotation.rotate(d));
            }
        }
        return out;
    }

    public static int encodeHorizontalSides(Set<Direction> sides) {
        int mask = 0;
        for (Direction d : sides) {
            if (d.getAxis().isHorizontal()) {
                mask |= (1 << d.get2DDataValue());
            }
        }
        return mask;
    }

    public static Set<Direction> decodeHorizontalSides(int mask) {
        java.util.EnumSet<Direction> out = java.util.EnumSet.noneOf(Direction.class);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if ((mask & (1 << d.get2DDataValue())) != 0) {
                out.add(d);
            }
        }
        return out;
    }

    public static int[] encodeBox(BoundingBox box) {
        return new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()};
    }

    public static @Nullable BoundingBox decodeBox(int[] arr) {
        if (arr == null || arr.length != 6) return null;
        return new BoundingBox(arr[0], arr[1], arr[2], arr[3], arr[4], arr[5]);
    }

    // 统一按模板局部锚点反推世界原点，消除 CLOCKWISE_90/180/270 旋转负方向展开导致的多方向错位。
    public static BlockPos anchoredOrigin(BlockPos worldAnchor, BlockPos localAnchor, Rotation rotation) {
        return worldAnchor.subtract(localAnchor.rotate(rotation));
    }

    // 片级确定性随机源：确保单片跨 2–4 区块执行 postProcess 时，破口、塌洞、焦痕与落屑在区块接缝处 100% 连贯、次数不翻倍。
    public static RandomSource pieceRandom(long worldSeed, BoundingBox structBox, long salt) {
        long h = worldSeed ^ 0x9E3779B97F4A7C15L;
        h = (h * 6364136223846793005L) + structBox.minX() * 341873128712L;
        h = (h ^ (h >>> 29)) + structBox.minY() * 132897987541L;
        h = (h * 2685821657736338717L) + structBox.minZ() * 42317861L + salt;
        return RandomSource.create(h);
    }

    public static boolean checkOpenSurfaceWater(Structure.GenerationContext context,
                                                int minX, int minZ, int sizeX, int sizeZ, int minWaterDepth) {
        return checkOpenSurfaceWater(context.chunkGenerator(), context.heightAccessor(), context.randomState(),
                minX, minZ, sizeX, sizeZ, minWaterDepth);
    }

    public static boolean checkOpenSurfaceWater(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                                RandomState randomState,
                                                int minX, int minZ, int sizeX, int sizeZ, int minWaterDepth) {
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        int[][] points = {
                {minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}, {midX, midZ}
        };
        return checkWaterPoints(generator, heightAccessor, randomState, points, minWaterDepth);
    }

    public static boolean checkOpenSurfaceWater9Point(Structure.GenerationContext context,
                                                      int minX, int minZ, int sizeX, int sizeZ, int minWaterDepth) {
        return checkOpenSurfaceWater9Point(context.chunkGenerator(), context.heightAccessor(), context.randomState(),
                minX, minZ, sizeX, sizeZ, minWaterDepth);
    }

    public static boolean checkOpenSurfaceWater9Point(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                                      RandomState randomState,
                                                      int minX, int minZ, int sizeX, int sizeZ, int minWaterDepth) {
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        int[][] points = {
                {minX, minZ}, {midX, minZ}, {maxX, minZ},
                {minX, midZ}, {midX, midZ}, {maxX, midZ},
                {minX, maxZ}, {midX, maxZ}, {maxX, maxZ}
        };
        return checkWaterPoints(generator, heightAccessor, randomState, points, minWaterDepth);
    }

    private static final double FAST_SOLID_DENSITY_THRESHOLD = 0.05;
    private static final double FAST_OPEN_DENSITY_THRESHOLD = -0.05;
    private static final Direction[] CARDINALS = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
    private static final int[] SEA_DISTS_LARGE = {12, 24, 34};
    private static final int[] SEA_DISTS_SMALL = {10, 20};
    private static final int[] LAND_DISTS = {6, 12};

    private static final class MutablePointContext implements DensityFunction.FunctionContext {
        private int x;
        private int y;
        private int z;

        MutablePointContext set(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override public int blockX() { return x; }
        @Override public int blockY() { return y; }
        @Override public int blockZ() { return z; }
    }

    private static final class ColumnHeightCache {
        private final ChunkGenerator generator;
        private final LevelHeightAccessor heightAccessor;
        private final RandomState randomState;
        private final Long2IntOpenHashMap floorCache;
        private final Long2IntOpenHashMap surfaceCache;

        ColumnHeightCache(ChunkGenerator generator, LevelHeightAccessor heightAccessor, RandomState randomState, int expectedColumns) {
            this.generator = generator;
            this.heightAccessor = heightAccessor;
            this.randomState = randomState;
            this.floorCache = new Long2IntOpenHashMap(expectedColumns);
            this.floorCache.defaultReturnValue(Integer.MIN_VALUE);
            this.surfaceCache = new Long2IntOpenHashMap(expectedColumns);
            this.surfaceCache.defaultReturnValue(Integer.MIN_VALUE);
        }

        private static long key(int x, int z) {
            return (((long) x) << 32) | (z & 0xFFFFFFFFL);
        }

        int floor(int x, int z) {
            long k = key(x, z);
            int cached = floorCache.get(k);
            if (cached != Integer.MIN_VALUE) return cached;
            int val = sampleFloor(generator, heightAccessor, randomState, x, z);
            floorCache.put(k, val);
            return val;
        }

        int surface(int x, int z) {
            long k = key(x, z);
            int cached = surfaceCache.get(k);
            if (cached != Integer.MIN_VALUE) return cached;
            int val = sampleSurface(generator, heightAccessor, randomState, x, z);
            surfaceCache.put(k, val);
            return val;
        }
    }

    private static boolean checkWaterPoints(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                            RandomState randomState, int[][] points, int minWaterDepth) {
        int seaLevel = generator.getSeaLevel();
        int maxFloorY = seaLevel - minWaterDepth;
        if (generator instanceof NoiseBasedChunkGenerator) {
            DensityFunction density = randomState.router().finalDensity();
            MutablePointContext ctx = new MutablePointContext();
            int waterCheckY = maxFloorY + 1;
            int aboveSeaY = seaLevel + 2;
            for (int[] pt : points) {
                if (density.compute(ctx.set(pt[0], waterCheckY, pt[1])) > FAST_SOLID_DENSITY_THRESHOLD
                        || density.compute(ctx.set(pt[0], aboveSeaY, pt[1])) > FAST_SOLID_DENSITY_THRESHOLD) {
                    return false;
                }
            }
        }
        ColumnHeightCache cache = points.length > 5
                ? new ColumnHeightCache(generator, heightAccessor, randomState, points.length)
                : null;
        for (int[] pt : points) {
            int oceanFloor = cache != null
                    ? cache.floor(pt[0], pt[1])
                    : sampleFloor(generator, heightAccessor, randomState, pt[0], pt[1]);
            if (oceanFloor > maxFloorY) {
                return false;
            }
            int surface = cache != null
                    ? cache.surface(pt[0], pt[1])
                    : sampleSurface(generator, heightAccessor, randomState, pt[0], pt[1]);
            if (surface > seaLevel + 1) {
                return false;
            }
        }
        return true;
    }

    // 零区块加载纯数学结构集邻近互斥校验：补充原版单 exclusion_zone 无法表达的多边无循环互斥。
    public static boolean isNearStructureSet(Structure.GenerationContext context, ResourceLocation setId, int chunkRadius) {
        Optional<Registry<StructureSet>> regOpt = context.registryAccess().registry(Registries.STRUCTURE_SET);
        return regOpt.isPresent() && isNearStructureSet(regOpt.get(), context.seed(), context.chunkPos(), setId, chunkRadius);
    }

    public static boolean isNearStructureSet(Registry<StructureSet> registry, long seed, ChunkPos centerChunk,
                                             ResourceLocation setId, int chunkRadius) {
        StructureSet set = registry.get(setId);
        if (set == null || set.structures().isEmpty()) {
            return false;
        }
        if (!(set.placement() instanceof RandomSpreadStructurePlacement spread)) {
            return false;
        }
        if (spread instanceof ConfigurableSpreadPlacement configurable && !configurable.isDensityEnabled()) {
            return false;
        }
        int spacing = Math.max(1, spread.spacing());
        int minCellX = Math.floorDiv(centerChunk.x - chunkRadius, spacing);
        int maxCellX = Math.floorDiv(centerChunk.x + chunkRadius, spacing);
        int minCellZ = Math.floorDiv(centerChunk.z - chunkRadius, spacing);
        int maxCellZ = Math.floorDiv(centerChunk.z + chunkRadius, spacing);
        for (int cx = minCellX; cx <= maxCellX; cx++) {
            for (int cz = minCellZ; cz <= maxCellZ; cz++) {
                ChunkPos cand = spread.getPotentialStructureChunk(seed, cx * spacing, cz * spacing);
                if (Math.abs(cand.x - centerChunk.x) <= chunkRadius
                        && Math.abs(cand.z - centerChunk.z) <= chunkRadius
                        && spread.applyAdditionalChunkRestrictions(cand.x, cand.z, seed)) {
                    return true;
                }
            }
        }
        return false;
    }

    // 驻军全船宽（3x3）水深与水面净空校验，防止 1.15 格宽大型深海舰出生卡岸或浅水搁浅。
    public static boolean isGarrisonWaterClear(ServerLevelAccessor level, int wx, int wz, int seaLevel, boolean submerged) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minWaterY = submerged ? (seaLevel - 4) : (seaLevel - 2);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = wx + dx;
                int z = wz + dz;
                for (int y = minWaterY; y <= seaLevel - 1; y++) {
                    cursor.set(x, y, z);
                    if (!level.getFluidState(cursor).is(FluidTags.WATER) || level.getBlockState(cursor).blocksMotion()) {
                        return false;
                    }
                }
                if (!submerged) {
                    cursor.set(x, seaLevel, z);
                    if (level.getBlockState(cursor).blocksMotion()) return false;
                    cursor.set(x, seaLevel + 1, z);
                    if (level.getBlockState(cursor).blocksMotion()) return false;
                }
            }
        }
        return true;
    }

    // 沿海海岸线检测与贴岸锚点定位：返回精确水陆分界线锚点 origin（按实际 footprintX/Z 校验海陆横向跨度）。
    public static Optional<CoastalPlacement> findCoastalPlacement(Structure.GenerationContext context,
                                                                  int centerX, int centerZ,
                                                                  int footprintX, int footprintZ) {
        return findCoastalPlacement(context.chunkGenerator(), context.heightAccessor(), context.randomState(),
                centerX, centerZ, footprintX, footprintZ);
    }

    public static Optional<CoastalPlacement> findCoastalPlacement(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                                                  RandomState randomState,
                                                                  int centerX, int centerZ,
                                                                  int footprintX, int footprintZ) {
        int seaLevel = generator.getSeaLevel();
        Direction bestSeaward = null;
        int bestSnapShift = 0;
        int bestScore = Integer.MIN_VALUE;

        int seaHalfLat = Math.max(10, Math.min(18, footprintX / 2));
        int landHalfLat = Math.max(8, Math.min(16, footprintX / 2));
        int[] seaDists = footprintZ >= 24 ? SEA_DISTS_LARGE : SEA_DISTS_SMALL;
        int[] seaLats = {-seaHalfLat, 0, seaHalfLat};
        int[] landLats = {-landHalfLat, 0, landHalfLat};
        DensityFunction density = generator instanceof NoiseBasedChunkGenerator
                ? randomState.router().finalDensity()
                : null;
        MutablePointContext ctx = density != null ? new MutablePointContext() : null;
        ColumnHeightCache cache = new ColumnHeightCache(generator, heightAccessor, randomState, 64);

        for (Direction seaward : CARDINALS) {
            Direction landward = seaward.getOpposite();
            Direction lateral = seaward.getClockWise();
            int seaStepX = seaward.getStepX();
            int seaStepZ = seaward.getStepZ();
            int landStepX = landward.getStepX();
            int landStepZ = landward.getStepZ();
            int latStepX = lateral.getStepX();
            int latStepZ = lateral.getStepZ();

            int snapShift = 0;
            boolean foundTransition = false;
            for (int shift = -16; shift <= 16; shift += 4) {
                int sx = centerX + seaStepX * shift;
                int sz = centerZ + seaStepZ * shift;
                int seaNearX = sx + seaStepX * 8;
                int seaNearZ = sz + seaStepZ * 8;
                int landNearX = sx + landStepX * 8;
                int landNearZ = sz + landStepZ * 8;
                if (density != null) {
                    if (density.compute(ctx.set(seaNearX, seaLevel - 1, seaNearZ)) > FAST_SOLID_DENSITY_THRESHOLD) {
                        continue;
                    }
                    if (density.compute(ctx.set(landNearX, seaLevel, landNearZ)) < FAST_OPEN_DENSITY_THRESHOLD
                            && density.compute(ctx.set(landNearX, seaLevel + 4, landNearZ)) < FAST_OPEN_DENSITY_THRESHOLD) {
                        continue;
                    }
                    if (density.compute(ctx.set(landNearX, seaLevel + 10, landNearZ)) > FAST_SOLID_DENSITY_THRESHOLD) {
                        continue;
                    }
                }
                int seaNearFloor = cache.floor(seaNearX, seaNearZ);
                if (seaNearFloor > seaLevel - 2) {
                    continue;
                }
                int landNearSurf = cache.surface(landNearX, landNearZ);
                if (landNearSurf >= seaLevel && landNearSurf <= seaLevel + 9) {
                    snapShift = shift;
                    foundTransition = true;
                    break;
                }
            }
            if (!foundTransition) {
                continue;
            }

            int ax = centerX + seaStepX * snapShift;
            int az = centerZ + seaStepZ * snapShift;

            boolean seaValid = true;
            for (int dist : seaDists) {
                int minDepth = dist >= 20 ? 3 : 2;
                int maxFloorY = seaLevel - minDepth;
                for (int lat : seaLats) {
                    int px = ax + seaStepX * dist + latStepX * lat;
                    int pz = az + seaStepZ * dist + latStepZ * lat;
                    if (density != null && (density.compute(ctx.set(px, maxFloorY + 1, pz)) > FAST_SOLID_DENSITY_THRESHOLD
                            || density.compute(ctx.set(px, seaLevel + 2, pz)) > FAST_SOLID_DENSITY_THRESHOLD)) {
                        seaValid = false;
                        break;
                    }
                    int floor = cache.floor(px, pz);
                    if (floor > maxFloorY) {
                        seaValid = false;
                        break;
                    }
                    int surf = cache.surface(px, pz);
                    if (surf > seaLevel + 1) {
                        seaValid = false;
                        break;
                    }
                }
                if (!seaValid) break;
            }
            if (!seaValid) {
                continue;
            }

            int landPoints = 0;
            int remaining = LAND_DISTS.length * landLats.length;
            int maxLandY = Integer.MIN_VALUE;
            for (int dist : LAND_DISTS) {
                for (int lat : landLats) {
                    int px = ax + landStepX * dist + latStepX * lat;
                    int pz = az + landStepZ * dist + latStepZ * lat;
                    int surf = cache.surface(px, pz);
                    remaining--;
                    if (surf > seaLevel + 10) {
                        maxLandY = surf;
                        break;
                    }
                    if (surf >= seaLevel) {
                        landPoints++;
                    }
                    maxLandY = Math.max(maxLandY, surf);
                    if (landPoints + remaining < 3) {
                        break;
                    }
                }
                if (maxLandY > seaLevel + 10 || landPoints + remaining < 3) break;
            }
            if (maxLandY > seaLevel + 10 || landPoints < 3) {
                continue;
            }

            int score = landPoints * 10 - Math.abs(snapShift);
            if (score > bestScore) {
                bestScore = score;
                bestSeaward = seaward;
                bestSnapShift = snapShift;
            }
        }

        if (bestSeaward == null) {
            return Optional.empty();
        }
        Rotation rot = rotationForSeawardSouth(bestSeaward);
        int anchorX = centerX + bestSeaward.getStepX() * bestSnapShift;
        int anchorZ = centerZ + bestSeaward.getStepZ() * bestSnapShift;
        BlockPos waterlineAnchor = new BlockPos(anchorX, seaLevel - 1, anchorZ);
        return Optional.of(new CoastalPlacement(waterlineAnchor, rot, bestSeaward));
    }

    public static Rotation rotationForSeawardSouth(Direction seaward) {
        return switch (seaward) {
            case SOUTH -> Rotation.NONE;
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static int sampleFloor(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                   RandomState randomState, int x, int z) {
        return generator.getFirstOccupiedHeight(
                x, z, Heightmap.Types.OCEAN_FLOOR_WG, heightAccessor, randomState);
    }

    private static int sampleSurface(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                     RandomState randomState, int x, int z) {
        return generator.getFirstOccupiedHeight(
                x, z, Heightmap.Types.WORLD_SURFACE_WG, heightAccessor, randomState);
    }

    public static OptionalInt findSubmergedSeabedY(Structure.GenerationContext context,
                                                   int minX, int minZ, int sizeX, int sizeZ,
                                                   int minSubmergedDepth, int maxHeightDiff) {
        return findSubmergedSeabedY(context.chunkGenerator(), context.heightAccessor(), context.randomState(),
                minX, minZ, sizeX, sizeZ, minSubmergedDepth, maxHeightDiff);
    }

    public static OptionalInt findSubmergedSeabedY(ChunkGenerator generator, LevelHeightAccessor heightAccessor,
                                                   RandomState randomState,
                                                   int minX, int minZ, int sizeX, int sizeZ,
                                                   int minSubmergedDepth, int maxHeightDiff) {
        int seaLevel = generator.getSeaLevel();
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        int[][] points = {
                {minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}, {midX, midZ}
        };
        int maxFloorY = seaLevel - minSubmergedDepth;
        if (generator instanceof NoiseBasedChunkGenerator) {
            DensityFunction density = randomState.router().finalDensity();
            MutablePointContext ctx = new MutablePointContext();
            int checkY = maxFloorY + 1;
            for (int[] pt : points) {
                if (density.compute(ctx.set(pt[0], checkY, pt[1])) > FAST_SOLID_DENSITY_THRESHOLD) {
                    return OptionalInt.empty();
                }
            }
        }
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int[] pt : points) {
            int floorY = sampleFloor(generator, heightAccessor, randomState, pt[0], pt[1]);
            if (floorY > maxFloorY) {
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

    public static void extendSupportPillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                    BoundingBox structBox, int baseY, int maxExtend,
                                                    RandomSource random) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxExtend, random, PillarEra.ANCIENT_STONE);
    }

    // 时代匹配海床承重桩基延伸 + 触底碎石扩底过渡（严格裁剪在 chunkBox 内）。
    public static void extendSupportPillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                    BoundingBox structBox, int baseY, int maxExtend,
                                                    RandomSource random, PillarEra era) {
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
    public static void extendDeepOceanPillars(WorldGenLevel level, BoundingBox chunkBox,
                                              BoundingBox structBox, BoundingBox deckBox,
                                              int baseY, int seaLevel, int maxExtend,
                                              RandomSource random, PillarEra era,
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
                    int firstCheckY = Math.max(minYLimit, baseY - DEEP_OCEAN_SKIRT_DEPTH - 2);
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
    public static int deepOceanSkirtDepth(int x, int z, BoundingBox deckBox) {
        if (x < deckBox.minX() || x > deckBox.maxX() || z < deckBox.minZ() || z > deckBox.maxZ()) {
            return 1;
        }
        int distEdge = Math.min(
                Math.min(x - deckBox.minX(), deckBox.maxX() - x),
                Math.min(z - deckBox.minZ(), deckBox.maxZ() - z));
        int minSpan = Math.min(deckBox.getXSpan(), deckBox.getZSpan());
        if (minSpan <= 6) {
            return distEdge == 0 ? 2 : DEEP_OCEAN_SKIRT_DEPTH;
        }
        if (distEdge == 0) {
            return 1;
        }
        if (distEdge == 1) {
            return 3;
        }
        return DEEP_OCEAN_SKIRT_DEPTH;
    }

    // 纯数学：判断高度 y 是否为深海 12 格周期水平交叉桁架层。
    public static boolean isDeepOceanBraceLevel(int y, int seaLevel, int baseY) {
        int depthBelowSea = seaLevel - y;
        return y <= baseY - DEEP_OCEAN_SKIRT_DEPTH - 2
                && depthBelowSea >= DEEP_OCEAN_BRACE_INTERVAL
                && depthBelowSea % DEEP_OCEAN_BRACE_INTERVAL == 0;
    }

    // 纯数学：向内收束的 2×2 深海桥墩列（收束进防浪裙板下方，避免外露侵占航道）。
    public static boolean isDeepOceanPierColumn(int x, int z, BoundingBox deckBox) {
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
    public static boolean isDeepOceanCrossBraceColumn(int x, int z, BoundingBox deckBox) {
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
    public static void extendOffshorePillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                     BoundingBox structBox, BoundingBox deckBox,
                                                     int baseY, int maxExtend, RandomSource random,
                                                     PillarEra era, boolean extrudeExplicitPillars) {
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

    public static boolean isOffshoreStiltColumn(int x, int z, BoundingBox deckBox) {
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
                                            int minYLimit, BlockState anchor, RandomSource random, PillarEra era) {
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
    public static void extendLandEmbankment(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int baseY, int maxExtend,
                                            RandomSource random, Direction seawardDirection) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY,
                Math.min(maxExtend, MAX_LAND_FOUNDATION_EXTEND), random, PillarEra.MILITARY_CONCRETE);
        Direction landward = seawardDirection.getOpposite();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minY = Math.max(level.getMinBuildHeight() + 1, baseY - Math.min(maxExtend, MAX_LAND_FOUNDATION_EXTEND));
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
    public static void clearCoastalHeadroom(WorldGenLevel level, BoundingBox chunkBox,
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
                    if (isNaturalCoastalIntrusion(state)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    public static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random) {
        fillSubmergedFoundation(level, chunkBox, structBox, baseY, maxFill, random, PillarEra.ANCIENT_STONE);
    }

    public static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random, PillarEra era) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxFill, random, era);
    }

    // 冰洋破冰：清理结构外接盒外扩 1 格内海面及上方 1 格冰盖，保护登岸台阶、门框与宝箱不被冰堵死。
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

    public static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  RandomSource random, DecayProfile profile) {
        applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, 0L, profile, Set.of());
    }

    public static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  long worldSeed, DecayProfile profile,
                                                  Set<Direction> connectedWorldSides) {
        RandomSource nibbleRng = pieceRandom(worldSeed, structBox, 0x11A5L);
        RandomSource breachRng = pieceRandom(worldSeed, structBox, 0x22B6L);
        RandomSource pitRng = pieceRandom(worldSeed, structBox, 0x33C7L);
        RandomSource scorchRng = pieceRandom(worldSeed, structBox, 0x44D8L);

        applyEdgeNibbling(level, chunkBox, structBox, seaLevel, nibbleRng, profile.edgeNibbleChance, connectedWorldSides);
        applyRoofBreachAndRubble(level, chunkBox, structBox, seaLevel + 2, breachRng, profile.roofBreachCount);
        if (profile.deckPitCount > 0) {
            applyDeckCollapsePit(level, chunkBox, structBox, seaLevel, pitRng, profile.deckPitCount);
        }
        if (profile.scorchHotspotCount > 0) {
            applyScorchHotspots(level, chunkBox, structBox, seaLevel, scorchRng, profile.scorchHotspotCount);
        }
    }

    private static void applyEdgeNibbling(WorldGenLevel level, BoundingBox chunkBox,
                                          BoundingBox structBox, int seaLevel,
                                          RandomSource random, float nibbleChance,
                                          Set<Direction> connectedWorldSides) {
        if (nibbleChance <= 0.0F) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int maxY = Math.min(structBox.maxY(), seaLevel + 5);
        int minY = Math.max(seaLevel, structBox.minY() + 1);
        for (int x = structBox.minX(); x <= structBox.maxX(); x++) {
            for (int z = structBox.minZ(); z <= structBox.maxZ(); z++) {
                boolean skipEdge = (x == structBox.minX() && connectedWorldSides.contains(Direction.WEST))
                        || (x == structBox.maxX() && connectedWorldSides.contains(Direction.EAST))
                        || (z == structBox.minZ() && connectedWorldSides.contains(Direction.NORTH))
                        || (z == structBox.maxZ() && connectedWorldSides.contains(Direction.SOUTH));
                boolean onOuterEdge = (x == structBox.minX() || x == structBox.maxX()
                        || z == structBox.minZ() || z == structBox.maxZ());
                if (!onOuterEdge || skipEdge) continue;
                boolean columnInChunk = x >= chunkBox.minX() && x <= chunkBox.maxX()
                        && z >= chunkBox.minZ() && z <= chunkBox.maxZ();
                float patch = columnInChunk
                        ? AbyssalMarineWeatheringProcessor.samplePatchNoise(x, seaLevel + 1, z)
                        : 0.0F;
                for (int y = minY; y <= maxY; y++) {
                    float roll = random.nextFloat();
                    float mode = random.nextFloat();
                    if (!columnInChunk || patch < 0.56F || roll >= nibbleChance) continue;
                    if (!chunkBox.isInside(x, y, z)) continue;
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (!isNibblableOuterBlock(state) || isProtectedOrNearCritical(level, cursor, state)) continue;
                    if (!level.getBlockState(cursor.above()).isAir()) continue;
                    if (mode < 0.45F) {
                        level.setBlock(cursor, downgradeToSlab(state), Block.UPDATE_CLIENTS);
                    } else if (mode < 0.78F) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else {
                        level.setBlock(cursor, Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static void applyRoofBreachAndRubble(WorldGenLevel level, BoundingBox chunkBox,
                                                 BoundingBox structBox, int minDamageY,
                                                 RandomSource random, int breachCount) {
        int maxY = structBox.maxY();
        if (maxY < minDamageY || breachCount <= 0) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int c = 0; c < breachCount; c++) {
            int cx = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
            int cz = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            int cy = minDamageY + random.nextInt(Math.max(1, maxY - minDamageY + 1));
            double r = 1.5 + random.nextDouble() * 0.9;
            double rSq = r * r;
            int ir = (int) Math.ceil(r);
            for (int x = cx - ir; x <= cx + ir; x++) {
                for (int y = Math.max(cy - ir, minDamageY); y <= Math.min(cy + ir, maxY); y++) {
                    for (int z = cz - ir; z <= cz + ir; z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        boolean dropRubbleRoll = random.nextFloat() < 0.30F;
                        if (!chunkBox.isInside(x, y, z)) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        if (!isBreachableUpperBlock(existing) || isProtectedOrNearCritical(level, cursor, existing)) {
                            continue;
                        }
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        // 破口塌落物向下扫描扩至 16 格并按原材家族掉对应半砖，严避箱/桶/梯/门/楼梯（纯无状态骰点保持跨区块确定性）。
                        if (dropRubbleRoll) {
                            BlockPos.MutableBlockPos drop = cursor.mutable();
                            for (int dy = 1; dy <= 16; dy++) {
                                drop.set(x, y - dy, z);
                                if (drop.getY() < structBox.minY() || drop.getY() < chunkBox.minY()) break;
                                BlockState floor = level.getBlockState(drop);
                                if (!floor.isAir() && !floor.getFluidState().is(FluidTags.WATER)) {
                                    BlockPos landPos = drop.above();
                                    if (chunkBox.isInside(landPos)) {
                                        BlockState landState = level.getBlockState(landPos);
                                        if (landState.isAir() && !isProtectedOrNearCritical(level, landPos, landState)) {
                                            level.setBlock(landPos, downgradeToSlab(existing), Block.UPDATE_CLIENTS);
                                        }
                                    }
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void applyDeckCollapsePit(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, int seaLevel,
                                             RandomSource random, int pitCount) {
        if (structBox.getXSpan() < 7 || structBox.getZSpan() < 7) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int p = 0; p < pitCount; p++) {
            int px = structBox.minX() + 2 + random.nextInt(Math.max(1, structBox.getXSpan() - 4));
            int pz = structBox.minZ() + 2 + random.nextInt(Math.max(1, structBox.getZSpan() - 4));
            int py = seaLevel + 1;
            cursor.set(px, py, pz);
            if (chunkBox.isInside(px, py, pz)) {
                BlockState deck = level.getBlockState(cursor);
                if (isPitEligibleDeckBlock(deck) && level.getBlockState(cursor.above()).isAir()
                        && !isProtectedOrNearCritical(level, cursor, deck)) {
                    level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            BlockPos side = cursor.east();
            if (chunkBox.isInside(side)) {
                BlockState sideState = level.getBlockState(side);
                if (isPitEligibleDeckBlock(sideState) && level.getBlockState(side.above()).isAir()
                        && !isProtectedOrNearCritical(level, side, sideState)) {
                    level.setBlock(side, downgradeToSlab(sideState), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void applyScorchHotspots(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int seaLevel,
                                            RandomSource random, int hotspotCount) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int h = 0; h < hotspotCount; h++) {
            int cx = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
            int cz = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            int cy = Math.min(structBox.maxY(), seaLevel + 1 + random.nextInt(3));
            double r = 3.2 + random.nextDouble() * 1.3;
            double rSq = r * r;
            int ir = (int) Math.ceil(r);
            for (int x = cx - ir; x <= cx + ir; x++) {
                for (int y = Math.max(cy - 2, structBox.minY()); y <= Math.min(cy + 2, structBox.maxY()); y++) {
                    for (int z = cz - ir; z <= cz + ir; z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        float roll1 = random.nextFloat();
                        float roll2 = random.nextFloat();
                        if (!chunkBox.isInside(x, y, z)) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        Block b = existing.getBlock();
                        if (AbyssalMarineWeatheringProcessor.isProtectedBlock(b)) continue;

                        float chance = dSq <= 3.0 ? 0.50F : 0.24F;
                        if (roll1 >= chance) continue;

                        if (b == ModBlocks.ABYSSAL_STEEL_DECK.get() || b == ModBlocks.ABYSSAL_HULL_PLATE.get()) {
                            BlockState scorch = (dSq <= 2.0 && roll2 < 0.30F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get().defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        } else if (b == ModBlocks.ABYSSAL_CONCRETE.get()) {
                            BlockState scorch = (dSq <= 2.2 && roll2 < 0.35F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        } else if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get() || b == ModBlocks.ABYSSAL_STONE_TILES.get()) {
                            BlockState scorch = (dSq <= 2.2 && roll2 < 0.35F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        } else if (b == Blocks.DEEPSLATE_BRICKS) {
                            BlockState scorch = (dSq <= 2.2 && roll2 < 0.35F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    // 群系变体覆层（D11 / D15）：温暖海域砂岩/珊瑚、冰冻海域外圈浮冰/薄雪、深渊海域发光脉络。
    public static void applyBiomeAdaptation(WorldGenLevel level, BoundingBox chunkBox, BoundingBox structBox,
                                            int seaLevel, long worldSeed, BiomeThemeKind kind,
                                            Set<Direction> connectedWorldSides) {
        int bx = Mth.clamp(structBox.getCenter().getX(), chunkBox.minX(), chunkBox.maxX());
        int bz = Mth.clamp(structBox.getCenter().getZ(), chunkBox.minZ(), chunkBox.maxZ());
        Holder<Biome> biome = level.getBiome(new BlockPos(bx, seaLevel, bz));

        boolean isWarm = biome.is(Biomes.WARM_OCEAN) || biome.is(Biomes.LUKEWARM_OCEAN) || biome.is(Biomes.DEEP_LUKEWARM_OCEAN);
        boolean isFrozen = biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN) || biome.is(Biomes.SNOWY_BEACH);
        boolean isAbyssal = biome.is(AbyssalBiomeInjection.ABYSSAL_WATERS);
        if (!isWarm && !isFrozen && !isAbyssal) {
            return;
        }

        RandomSource rng = pieceRandom(worldSeed, structBox, 0x77E1L);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());

        if (isWarm) {
            boolean sandstoneBase = (kind == BiomeThemeKind.PORTAL_RUIN || kind == BiomeThemeKind.SUPPLY_STATION);
            BlockState[] corals = {
                    Blocks.TUBE_CORAL_FAN.defaultBlockState(),
                    Blocks.BRAIN_CORAL_FAN.defaultBlockState(),
                    Blocks.BUBBLE_CORAL_FAN.defaultBlockState(),
                    Blocks.FIRE_CORAL_FAN.defaultBlockState(),
                    Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 2)
            };
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int y = structBox.minY(); y <= Math.min(structBox.maxY(), seaLevel); y++) {
                        cursor.set(x, y, z);
                        BlockState cur = level.getBlockState(cursor);
                        Block b = cur.getBlock();
                        if (sandstoneBase) {
                            if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                                    || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                                    || b == Blocks.DEEPSLATE_BRICKS) {
                                level.setBlock(cursor, (y == seaLevel ? Blocks.CUT_SANDSTONE : Blocks.SANDSTONE).defaultBlockState(), Block.UPDATE_CLIENTS);
                            } else if (b == Blocks.SUSPICIOUS_GRAVEL) {
                                level.setBlock(cursor, Blocks.SUSPICIOUS_SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                        }
                        if (y < seaLevel - 1 && isPillarAnchorBlock(cur) && rng.nextFloat() < 0.08F) {
                            BlockPos above = cursor.above();
                            if (chunkBox.isInside(above) && level.getFluidState(above).is(FluidTags.WATER)
                                    && level.getBlockState(above).is(Blocks.WATER)) {
                                BlockState coral = corals[rng.nextInt(corals.length)];
                                if (coral.hasProperty(SeaPickleBlock.WATERLOGGED)) {
                                    coral = coral.setValue(SeaPickleBlock.WATERLOGGED, true);
                                }
                                level.setBlock(above, coral, Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
            }
        } else if (isFrozen) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    // 非连接边外圈桩基周边补浮冰领圈（避开中心登岸主槽）。
                    boolean onOuter = (x == structBox.minX() && !connectedWorldSides.contains(Direction.WEST))
                            || (x == structBox.maxX() && !connectedWorldSides.contains(Direction.EAST))
                            || (z == structBox.minZ() && !connectedWorldSides.contains(Direction.NORTH))
                            || (z == structBox.maxZ() && !connectedWorldSides.contains(Direction.SOUTH));
                    if (onOuter) {
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            int ix = x + d.getStepX();
                            int iz = z + d.getStepZ();
                            BlockPos icePos = new BlockPos(ix, seaLevel - 1, iz);
                            if (chunkBox.isInside(icePos)
                                    && level.getBlockState(icePos).is(Blocks.WATER)
                                    && level.getBlockState(icePos.above()).isAir()
                                    && rng.nextFloat() < 0.25F) {
                                level.setBlock(icePos, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                    // 非跑道、非光源、非交互块的屋顶/外甲板铺 1–2 层薄雪。
                    for (int y = structBox.maxY(); y >= seaLevel + 2; y--) {
                        cursor.set(x, y, z);
                        BlockState st = level.getBlockState(cursor);
                        if (st.isAir() || st.getFluidState().is(FluidTags.WATER)) continue;
                        Block b = st.getBlock();
                        if (st.isFaceSturdy(level, cursor, Direction.UP)
                                && b != ModBlocks.RUNWAY_MARKING_DECK.get()
                                && b != ModBlocks.RUNWAY_THRESHOLD_DECK.get()
                                && b != ModBlocks.ABYSSAL_STEEL_GRATE.get()
                                && b != ModBlocks.ABYSSAL_WARNING_LAMP.get()
                                && b != ModBlocks.RED_ABYSSAL_DECK_LIGHT.get()
                                && b != ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get()
                                && b != ModBlocks.GREEN_ABYSSAL_DECK_LIGHT.get()
                                && b != Blocks.CHEST
                                && b != ModBlocks.FUEL_BARREL.get()
                                && chunkBox.isInside(cursor.above())
                                && level.getBlockState(cursor.above()).isAir()
                                && rng.nextFloat() < 0.55F) {
                            int layers = rng.nextFloat() < 0.25F ? 2 : 1;
                            level.setBlock(cursor.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers), Block.UPDATE_CLIENTS);
                        }
                        break;
                    }
                }
            }
        } else {
            // 深渊海域：沿基地水线/外墙结构线加密生物发光脉络点。
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if ((x + z) % 4 != 0) continue;
                    cursor.set(x, seaLevel - 1, z);
                    Block b = level.getBlockState(cursor).getBlock();
                    if ((b == ModBlocks.ABYSSAL_HULL_PLATE.get() || b == ModBlocks.ABYSSAL_CONCRETE.get()
                            || b == ModBlocks.ABYSSAL_STONE_BRICKS.get()) && rng.nextFloat() < 0.28F) {
                        level.setBlock(cursor, ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    public static void scatterFloatingDebris(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, BoundingBox exclusionBox,
                                             int seaLevel, long worldSeed, int attempts,
                                             Set<Direction> connectedWorldSides) {
        RandomSource rng = pieceRandom(worldSeed, structBox, 0x55E9L);
        BlockPos.MutableBlockPos waterPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < attempts; i++) {
            int side = rng.nextInt(4);
            Direction sideDir = switch (side) {
                case 0 -> Direction.WEST;
                case 1 -> Direction.EAST;
                case 2 -> Direction.NORTH;
                default -> Direction.SOUTH;
            };
            int offset = 2 + rng.nextInt(5);
            int x;
            int z;
            if (side == 0) {
                x = structBox.minX() - offset;
                z = structBox.minZ() + rng.nextInt(Math.max(1, structBox.getZSpan()));
            } else if (side == 1) {
                x = structBox.maxX() + offset;
                z = structBox.minZ() + rng.nextInt(Math.max(1, structBox.getZSpan()));
            } else if (side == 2) {
                x = structBox.minX() + rng.nextInt(Math.max(1, structBox.getXSpan()));
                z = structBox.minZ() - offset;
            } else {
                x = structBox.minX() + rng.nextInt(Math.max(1, structBox.getXSpan()));
                z = structBox.maxZ() + offset;
            }
            boolean isRaft = rng.nextFloat() < 0.72F;
            int extra = isRaft ? (1 + rng.nextInt(2)) : 0;
            if (connectedWorldSides.contains(sideDir)) continue;
            if (exclusionBox.isInside(x, seaLevel, z)) continue;
            if (!chunkBox.isInside(x, seaLevel, z)) continue;

            waterPos.set(x, seaLevel - 1, z);
            abovePos.set(x, seaLevel, z);
            if (!level.getFluidState(waterPos).is(FluidTags.WATER)) continue;
            if (!level.getBlockState(abovePos).isAir()) continue;

            if (isRaft) {
                BlockState raft = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
                level.setBlock(abovePos, raft, Block.UPDATE_CLIENTS);
                int cx = x;
                int cz = z;
                for (int k = 0; k < extra; k++) {
                    Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(rng);
                    cx += d.getStepX();
                    cz += d.getStepZ();
                    if (exclusionBox.isInside(cx, seaLevel, cz) || !chunkBox.isInside(cx, seaLevel, cz)) break;
                    waterPos.set(cx, seaLevel - 1, cz);
                    abovePos.set(cx, seaLevel, cz);
                    if (level.getFluidState(waterPos).is(FluidTags.WATER) && level.getBlockState(abovePos).isAir()) {
                        level.setBlock(abovePos, raft, Block.UPDATE_CLIENTS);
                    }
                }
            } else {
                level.setBlock(abovePos, Blocks.DARK_OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    // 统一绑定结构内的箱子战利品表、燃料桶注油与考古方块（先按方块类型短路，绝不对空气/普通石块调 getBlockEntity）。
    public static void bindStructureContainers(
            WorldGenLevel level, BoundingBox chunkBox, BoundingBox structBox,
            RandomSource random, long worldSeed,
            @Nullable ResourceKey<LootTable> chestLoot,
            int fuelMinMb, int fuelRangeMb,
            @Nullable ResourceKey<LootTable> archaeologyLoot) {
        Block fuelBarrelBlock = fuelMinMb > 0 ? ModBlocks.FUEL_BARREL.get() : null;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minY = Math.max(structBox.minY(), chunkBox.minY());
        int maxY = Math.min(structBox.maxY(), chunkBox.maxY());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    Block block = state.getBlock();
                    if (chestLoot != null && block == Blocks.CHEST) {
                        RandomizableContainer.setBlockEntityLootTable(level, random, cursor, chestLoot);
                    } else if (fuelBarrelBlock != null && block == fuelBarrelBlock) {
                        if (level.getBlockEntity(cursor) instanceof FuelBarrelBlockEntity barrel) {
                            int amount = fuelMinMb + (fuelRangeMb > 0 ? random.nextInt(fuelRangeMb) : 0);
                            barrel.seedWorldgenFuel(new FluidStack(ModFluids.FUEL_OIL.get(), amount));
                        }
                    } else if (archaeologyLoot != null
                            && (block == Blocks.SUSPICIOUS_SAND || block == Blocks.SUSPICIOUS_GRAVEL)) {
                        if (level.getBlockEntity(cursor) instanceof BrushableBlockEntity brushable) {
                            BlockPos below = cursor.below();
                            if (level.getBlockState(below).isAir() || !level.getFluidState(below).isEmpty()) {
                                Block support = block == Blocks.SUSPICIOUS_SAND ? Blocks.SANDSTONE : Blocks.COBBLED_DEEPSLATE;
                                level.setBlock(below, support.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                            brushable.setLootTable(archaeologyLoot, cursor.asLong() ^ worldSeed);
                            brushable.setChanged();
                        }
                    }
                }
            }
        }
    }

    private static boolean isProtectedOrNearCritical(WorldGenLevel level, BlockPos pos, BlockState here) {
        if (isProtectedBlock(here.getBlock()) || here.is(BlockTags.STAIRS)) return true;
        BlockPos.MutableBlockPos adjPos = new BlockPos.MutableBlockPos();
        for (Direction d : ALL_DIRECTIONS) {
            adjPos.setWithOffset(pos, d);
            BlockState adj = level.getBlockState(adjPos);
            if (isProtectedBlock(adj.getBlock()) || adj.is(BlockTags.STAIRS)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isProtectedBlock(Block b) {
        return AbyssalMarineWeatheringProcessor.isProtectedBlock(b);
    }

    private static boolean isNibblableOuterBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                || b == ModBlocks.ABYSSAL_CONCRETE.get()
                || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.CRACKED_DEEPSLATE_BRICKS
                || b == Blocks.DEEPSLATE_TILES
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS;
    }

    private static boolean isPitEligibleDeckBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.CRACKED_DEEPSLATE_BRICKS
                || b == Blocks.DEEPSLATE_TILES
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS;
    }

    private static BlockState downgradeToSlab(BlockState state) {
        Block b = state.getBlock();
        if (b == Blocks.DARK_OAK_PLANKS || b == Blocks.SPRUCE_PLANKS) {
            return Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_STEEL_DECK.get() || b == ModBlocks.ABYSSAL_HULL_PLATE.get()
                || b == ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get()) {
            return ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_CONCRETE.get()) {
            return ModBlocks.ABYSSAL_CONCRETE_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_STONE_TILES.get()) {
            return ModBlocks.ABYSSAL_STONE_TILES_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.POLISHED_ABYSSAL_STONE.get()) {
            return ModBlocks.POLISHED_ABYSSAL_STONE_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get() || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()) {
            return ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        return Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
    }

    // 严格移除了 IRON_BARS 以保护桅杆/雷达柱身不遭破口腰斩。
    private static boolean isBreachableUpperBlock(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.DEEPSLATE_BRICK_WALL
                || b == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()
                || b == Blocks.DARK_OAK_FENCE
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS
                || b == Blocks.DEEPSLATE_BRICK_SLAB
                || b == Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB
                || b == Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB
                || b == ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES_SLAB.get()
                || b == ModBlocks.POLISHED_ABYSSAL_STONE_SLAB.get()
                || b == ModBlocks.ABYSSAL_CONCRETE_SLAB.get()
                || b == ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get()
                || b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get();
    }

    private static boolean isNaturalCoastalIntrusion(BlockState state) {
        return state.is(BlockTags.SAND)
                || state.is(BlockTags.DIRT)
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.SNOW)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.SMOOTH_SANDSTONE)
                || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.CALCITE)
                || state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.SUGAR_CANE);
    }

    private static boolean isPillarAnchorBlock(BlockState state) {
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

    private static boolean isReplaceableWaterOrAir(BlockState state) {
        return state.isAir()
                || state.getFluidState().is(FluidTags.WATER)
                || state.is(Blocks.KELP)
                || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SEAGRASS)
                || state.is(Blocks.TALL_SEAGRASS);
    }

    private static BlockState chooseUnderwaterPillarBlock(RandomSource random, PillarEra era, BlockState anchor) {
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

    private static BlockState chooseSkirtBlock(RandomSource random, PillarEra era) {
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
