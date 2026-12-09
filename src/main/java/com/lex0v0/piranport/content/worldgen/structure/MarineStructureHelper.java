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
    static final Direction[] ALL_DIRECTIONS = Direction.values();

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
        MarineFoundationSupport.extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxExtend, random);
    }

    public static void extendSupportPillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                      BoundingBox structBox, int baseY, int maxExtend,
                                                      RandomSource random, PillarEra era) {
        MarineFoundationSupport.extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, maxExtend, random, era);
    }

    public static void extendDeepOceanPillars(WorldGenLevel level, BoundingBox chunkBox,
                                              BoundingBox structBox, BoundingBox deckBox,
                                              int baseY, int seaLevel, int maxExtend,
                                              RandomSource random, PillarEra era,
                                              boolean extrudeExplicitPillars) {
        MarineFoundationSupport.extendDeepOceanPillars(
                level, chunkBox, structBox, deckBox, baseY, seaLevel, maxExtend, random, era, extrudeExplicitPillars);
    }

    public static int deepOceanSkirtDepth(int x, int z, BoundingBox deckBox) {
        return MarineFoundationSupport.deepOceanSkirtDepth(x, z, deckBox);
    }

    public static boolean isDeepOceanBraceLevel(int y, int seaLevel, int baseY) {
        return MarineFoundationSupport.isDeepOceanBraceLevel(y, seaLevel, baseY);
    }

    public static boolean isDeepOceanPierColumn(int x, int z, BoundingBox deckBox) {
        return MarineFoundationSupport.isDeepOceanPierColumn(x, z, deckBox);
    }

    public static boolean isDeepOceanCrossBraceColumn(int x, int z, BoundingBox deckBox) {
        return MarineFoundationSupport.isDeepOceanCrossBraceColumn(x, z, deckBox);
    }

    public static void extendOffshorePillarsToSeabed(WorldGenLevel level, BoundingBox chunkBox,
                                                      BoundingBox structBox, BoundingBox deckBox,
                                                      int baseY, int maxExtend, RandomSource random,
                                                      PillarEra era, boolean extrudeExplicitPillars) {
        MarineFoundationSupport.extendOffshorePillarsToSeabed(
                level, chunkBox, structBox, deckBox, baseY, maxExtend, random, era, extrudeExplicitPillars);
    }

    public static boolean isOffshoreStiltColumn(int x, int z, BoundingBox deckBox) {
        return MarineFoundationSupport.isOffshoreStiltColumn(x, z, deckBox);
    }

    public static void extendLandEmbankment(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int baseY, int maxExtend,
                                            RandomSource random, Direction seawardDirection) {
        MarineFoundationSupport.extendLandEmbankment(
                level, chunkBox, structBox, baseY, maxExtend, random, seawardDirection);
    }

    public static void clearCoastalHeadroom(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int deckTopY, int clearHeight) {
        MarineFoundationSupport.clearCoastalHeadroom(level, chunkBox, structBox, deckTopY, clearHeight);
    }

    public static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random) {
        MarineFoundationSupport.fillSubmergedFoundation(level, chunkBox, structBox, baseY, maxFill, random);
    }

    public static void fillSubmergedFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                               BoundingBox structBox, int baseY, int maxFill,
                                               RandomSource random, PillarEra era) {
        MarineFoundationSupport.fillSubmergedFoundation(level, chunkBox, structBox, baseY, maxFill, random, era);
    }

    public static void clearOverheadIce(WorldGenLevel level, BoundingBox chunkBox,
                                        BoundingBox structBox, int seaLevel) {
        MarineFoundationSupport.clearOverheadIce(level, chunkBox, structBox, seaLevel);
    }

    public static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  RandomSource random, DecayProfile profile) {
        MarineDecayAndBiomeSupport.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, random, profile);
    }

    public static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  long worldSeed, DecayProfile profile,
                                                  Set<Direction> connectedWorldSides) {
        MarineDecayAndBiomeSupport.applyTieredStructuralDecay(
                level, chunkBox, structBox, seaLevel, worldSeed, profile, connectedWorldSides);
    }

    public static void applyBiomeAdaptation(WorldGenLevel level, BoundingBox chunkBox, BoundingBox structBox,
                                            int seaLevel, long worldSeed, BiomeThemeKind kind,
                                            Set<Direction> connectedWorldSides) {
        MarineDecayAndBiomeSupport.applyBiomeAdaptation(
                level, chunkBox, structBox, seaLevel, worldSeed, kind, connectedWorldSides);
    }

    public static void scatterFloatingDebris(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, BoundingBox exclusionBox,
                                             int seaLevel, long worldSeed, int attempts,
                                             Set<Direction> connectedWorldSides) {
        MarineDecayAndBiomeSupport.scatterFloatingDebris(
                level, chunkBox, structBox, exclusionBox, seaLevel, worldSeed, attempts, connectedWorldSides);
    }

    public static void bindStructureContainers(
            WorldGenLevel level, BoundingBox chunkBox, BoundingBox structBox,
            RandomSource random, long worldSeed,
            @Nullable ResourceKey<LootTable> chestLoot,
            int fuelMinMb, int fuelRangeMb,
            @Nullable ResourceKey<LootTable> archaeologyLoot) {
        MarineDecayAndBiomeSupport.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed, chestLoot, fuelMinMb, fuelRangeMb, archaeologyLoot);
    }
}
