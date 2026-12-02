package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.registry.ModBlocks;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

// 主世界海洋与沿海建筑共享放置与地形后处理底座（0.3.0～0.3.3 复用）：
// 覆盖 5 点/9 点开阔水域预检、沿海海岸线自动朝海定向与贴岸吸附、海床支柱/岸坡护墙延伸、冰洋破冰、
// 分级动态几何缺损（边缘啃蚀、屋顶破口落屑、偶发甲板塌洞、弹着焦痕热点）及成簇漂浮残骸。
public final class MarineStructureHelper {
    public static final int MAX_PILLAR_EXTEND = 40;
    public static final int MAX_LAND_FOUNDATION_EXTEND = 12;

    // 建筑级动态几何缺损档位：拉开古代遗迹、战损补给站与现役前哨站的破旧层次。
    public enum DecayProfile {
        ANCIENT_RUIN(0.34F, 2, 1, 0, 4),
        WAR_TORN_SUPPLY(0.22F, 2, 1, 1, 5),
        ACTIVE_OUTPOST(0.10F, 1, 0, 2, 4);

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

    // 沿海结构海岸线定向结果：锚点位置、自动对齐向海侧的旋转与世界空间向海朝向。
    public record CoastalPlacement(BlockPos origin, Rotation rotation, Direction seawardDirection) {}

    private MarineStructureHelper() {}

    // 5 点水面变体前置预检（中小型结构 0.3.0 / 0.3.1）：中心及四角满足最小水深且无陆地/高冰山遮挡。
    public static boolean checkOpenSurfaceWater(Structure.GenerationContext context,
                                                int minX, int minZ, int sizeX, int sizeZ, int minWaterDepth) {
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        int[][] points = {
                {minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}, {midX, midZ}
        };
        return checkWaterPoints(context, points, minWaterDepth);
    }

    // 9 点水面预检（大型结构 0.3.2 海上前哨站）：中心 + 四角 + 四边中点均须为开阔深水，防止跑道撞击小岛。
    public static boolean checkOpenSurfaceWater9Point(Structure.GenerationContext context,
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
        return checkWaterPoints(context, points, minWaterDepth);
    }

    private static boolean checkWaterPoints(Structure.GenerationContext context, int[][] points, int minWaterDepth) {
        int seaLevel = context.chunkGenerator().getSeaLevel();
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

    // 0.3.2 沿海前哨站海岸线检测与局部贴岸吸附（零区块强载，纯噪声高度探测）：
    // 向四向探测 12/24/36 格，寻找“向海侧开阔深水 + 背海侧低缓岸坡”方向，并将中心点微调至水陆交界线（±16 格内）。
    public static Optional<CoastalPlacement> findCoastalPlacement(Structure.GenerationContext context,
                                                                  int centerX, int centerZ,
                                                                  int footprintX, int footprintZ) {
        int seaLevel = context.chunkGenerator().getSeaLevel();
        Direction[] dirs = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        Direction bestSeaward = null;
        int bestSnapShift = 0;
        int bestScore = Integer.MIN_VALUE;

        for (Direction seaward : dirs) {
            Direction landward = seaward.getOpposite();
            Direction lateral = seaward.getClockWise();

            // 沿法线 -16..+16 每 4 格寻找最贴近水陆分界线的吸附偏移。
            int snapShift = 0;
            boolean foundTransition = false;
            for (int shift = -16; shift <= 16; shift += 4) {
                int sx = centerX + seaward.getStepX() * shift;
                int sz = centerZ + seaward.getStepZ() * shift;
                int seaNearFloor = sampleFloor(context, sx + seaward.getStepX() * 8, sz + seaward.getStepZ() * 8);
                int landNearSurf = sampleSurface(context, sx + landward.getStepX() * 8, sz + landward.getStepZ() * 8);
                if (seaNearFloor <= seaLevel - 2 && landNearSurf >= seaLevel && landNearSurf <= seaLevel + 9) {
                    snapShift = shift;
                    foundTransition = true;
                    break;
                }
            }
            if (!foundTransition) {
                continue;
            }

            int ax = centerX + seaward.getStepX() * snapShift;
            int az = centerZ + seaward.getStepZ() * snapShift;

            // 向海侧 12 / 24 / 36 格与左右各 10 格必须为开阔海洋水面，杜绝内陆小河/水塘误判。
            boolean seaValid = true;
            for (int dist : new int[]{12, 24, 36}) {
                int minDepth = dist >= 24 ? 3 : 2;
                for (int lat : new int[]{-10, 0, 10}) {
                    int px = ax + seaward.getStepX() * dist + lateral.getStepX() * lat;
                    int pz = az + seaward.getStepZ() * dist + lateral.getStepZ() * lat;
                    int floor = sampleFloor(context, px, pz);
                    int surf = sampleSurface(context, px, pz);
                    if (floor > seaLevel - minDepth || surf > seaLevel + 1) {
                        seaValid = false;
                        break;
                    }
                }
                if (!seaValid) break;
            }
            if (!seaValid) {
                continue;
            }

            // 背海侧 6..14 格需有低缓陆地（seaLevel..seaLevel+10），排除纯深海与陡峭悬崖。
            int landPoints = 0;
            int maxLandY = Integer.MIN_VALUE;
            for (int dist : new int[]{6, 12}) {
                for (int lat : new int[]{-8, 0, 8}) {
                    int px = ax + landward.getStepX() * dist + lateral.getStepX() * lat;
                    int pz = az + landward.getStepZ() * dist + lateral.getStepZ() * lat;
                    int surf = sampleSurface(context, px, pz);
                    if (surf > seaLevel + 10) {
                        maxLandY = surf;
                        break;
                    }
                    if (surf >= seaLevel) {
                        landPoints++;
                    }
                    maxLandY = Math.max(maxLandY, surf);
                }
                if (maxLandY > seaLevel + 10) break;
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
        int rotW = (rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90) ? footprintZ : footprintX;
        int rotD = (rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90) ? footprintX : footprintZ;
        BlockPos origin = new BlockPos(anchorX - rotW / 2, seaLevel - 1, anchorZ - rotD / 2);
        return Optional.of(new CoastalPlacement(origin, rot, bestSeaward));
    }

    // 约定所有前哨站模板本地 +Z 轴为向海方向（SOUTH），返回将其旋转至目标世界向海朝向的 Rotation。
    public static Rotation rotationForSeawardSouth(Direction seaward) {
        return switch (seaward) {
            case SOUTH -> Rotation.NONE;
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static int sampleFloor(Structure.GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstOccupiedHeight(
                x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
    }

    private static int sampleSurface(Structure.GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstOccupiedHeight(
                x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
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
            int floorY = sampleFloor(context, pt[0], pt[1]);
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

    // 沿海陆侧地基托底：将岸侧防波墙/塔台/机库底面承重石材向下补实至原版陆地沙石，杜绝斜坡悬空。
    public static void extendLandFoundation(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int baseY, int maxExtend,
                                            RandomSource random) {
        extendSupportPillarsToSeabed(level, chunkBox, structBox, baseY, Math.min(maxExtend, MAX_LAND_FOUNDATION_EXTEND), random);
    }

    // 沿海净空清理：削去侵占沿海前哨站跑道、机库与塔台正上方空间的自然沙土、草块、积雪与树叶。
    public static void clearCoastalHeadroom(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int deckTopY, int clearHeight) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());
        int maxY = Math.min(level.getMaxBuildHeight() - 1, deckTopY + clearHeight);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = deckTopY + 1; y <= maxY; y++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (isNaturalCoastalIntrusion(state)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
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

    // 分级动态几何缺损（0.3.0 / 0.3.1 / 0.3.2 共用）：
    // 严格保护门框、楼梯、宝箱、油桶、跑道标线与光源，按建筑年代档位叠加边缘啃蚀、屋顶破口落屑、偶发甲板塌洞与焦痕热点。
    public static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  RandomSource random, DecayProfile profile) {
        // 1. 外缘低频团块啃蚀与崩角（打破规整矩形轮廓）
        applyEdgeNibbling(level, chunkBox, structBox, seaLevel, random, profile.edgeNibbleChance);
        // 2. 屋顶/高墙真实破口 + 下方空甲板落屑联动
        applyRoofBreachAndRubble(level, chunkBox, structBox, seaLevel + 2, random, profile.roofBreachCount);
        // 3. 偶发非关键区甲板小塌洞（仅古代遗迹与战损补给站）
        if (profile.deckPitCount > 0) {
            applyDeckCollapsePit(level, chunkBox, structBox, seaLevel, random, profile.deckPitCount);
        }
        // 4. 局部弹着焦痕热点晕圈（制造“此处刚挨过一发炮弹”的局部反差）
        if (profile.scorchHotspotCount > 0) {
            applyScorchHotspots(level, chunkBox, structBox, seaLevel, random, profile.scorchHotspotCount);
        }
    }

    // 保留旧签名兼容调用，默认按中度战损执行。
    public static void applyEdgeBattleDamage(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, int minDamageY,
                                             RandomSource random, int craterCount) {
        applyRoofBreachAndRubble(level, chunkBox, structBox, minDamageY, random, craterCount);
    }

    private static void applyEdgeNibbling(WorldGenLevel level, BoundingBox chunkBox,
                                          BoundingBox structBox, int seaLevel,
                                          RandomSource random, float nibbleChance) {
        if (nibbleChance <= 0.0F) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());
        int maxY = Math.min(structBox.maxY(), seaLevel + 4);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                boolean onOuterEdge = (x == structBox.minX() || x == structBox.maxX()
                        || z == structBox.minZ() || z == structBox.maxZ());
                if (!onOuterEdge) continue;
                float patch = AbyssalMarineWeatheringProcessor.samplePatchNoise(x, seaLevel + 1, z);
                if (patch < 0.56F) continue;
                for (int y = Math.max(seaLevel, structBox.minY() + 1); y <= maxY; y++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (!isNibblableOuterBlock(state)) continue;
                    if (isProtectedOrNearCritical(level, cursor)) continue;
                    if (random.nextFloat() >= nibbleChance) continue;

                    BlockState above = level.getBlockState(cursor.above());
                    if (!above.isAir()) continue;
                    float mode = random.nextFloat();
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
            int rubbleDropped = 0;
            for (int x = Math.max(cx - ir, chunkBox.minX()); x <= Math.min(cx + ir, chunkBox.maxX()); x++) {
                for (int y = Math.max(Math.max(cy - ir, minDamageY), chunkBox.minY()); y <= Math.min(cy + ir, chunkBox.maxY()); y++) {
                    for (int z = Math.max(cz - ir, chunkBox.minZ()); z <= Math.min(cz + ir, chunkBox.maxZ()); z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        if (!isBreachableUpperBlock(existing) || isProtectedOrNearCritical(level, cursor)) {
                            continue;
                        }
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        // 破口下方空甲板顺落 1–2 块碎石/半砖，呈现真实坍塌因果感。
                        if (rubbleDropped < 2 && random.nextFloat() < 0.45F) {
                            BlockPos.MutableBlockPos drop = cursor.mutable();
                            for (int dy = 1; dy <= 5; dy++) {
                                drop.set(x, y - dy, z);
                                if (drop.getY() <= structBox.minY()) break;
                                BlockState floor = level.getBlockState(drop);
                                if (!floor.isAir() && !floor.getFluidState().is(FluidTags.WATER)) {
                                    BlockPos landPos = drop.above();
                                    if (level.getBlockState(landPos).isAir() && !isProtectedOrNearCritical(level, landPos)) {
                                        BlockState rubble = random.nextBoolean()
                                                ? Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                                                : Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
                                        level.setBlock(landPos, rubble, Block.UPDATE_CLIENTS);
                                        rubbleDropped++;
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
            for (int attempt = 0; attempt < 10; attempt++) {
                int px = structBox.minX() + 2 + random.nextInt(Math.max(1, structBox.getXSpan() - 4));
                int pz = structBox.minZ() + 2 + random.nextInt(Math.max(1, structBox.getZSpan() - 4));
                int py = seaLevel + 1;
                if (!chunkBox.isInside(px, py, pz)) continue;
                cursor.set(px, py, pz);
                BlockState deck = level.getBlockState(cursor);
                if (!isNibblableOuterBlock(deck)) continue;
                if (!level.getBlockState(cursor.above()).isAir()) continue;
                if (isProtectedOrNearCritical(level, cursor)) continue;
                // 小塌洞：削掉 1 格露出水下或下层结构，邻格半砖过渡
                level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                BlockPos side = cursor.east();
                if (chunkBox.isInside(side) && isNibblableOuterBlock(level.getBlockState(side))
                        && level.getBlockState(side.above()).isAir() && !isProtectedOrNearCritical(level, side)) {
                    level.setBlock(side, downgradeToSlab(level.getBlockState(side)), Block.UPDATE_CLIENTS);
                }
                break;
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
            boolean strippedMarking = false;
            for (int x = Math.max(cx - ir, chunkBox.minX()); x <= Math.min(cx + ir, chunkBox.maxX()); x++) {
                for (int y = Math.max(cy - 2, chunkBox.minY()); y <= Math.min(cy + 2, chunkBox.maxY()); y++) {
                    for (int z = Math.max(cz - ir, chunkBox.minZ()); z <= Math.min(cz + ir, chunkBox.maxZ()); z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        Block b = existing.getBlock();
                        if (b == ModBlocks.RUNWAY_MARKING_DECK.get() && !strippedMarking && dSq <= 1.5 && random.nextFloat() < 0.35F) {
                            // 弹着中心极低概率擦掉 1 格标线露底板，不破坏跑道完整性。
                            level.setBlock(cursor, ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                            strippedMarking = true;
                            continue;
                        }
                        if (isProtectedBlock(b)) continue;
                        if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get() || b == Blocks.DEEPSLATE_BRICKS || b == ModBlocks.ABYSSAL_STEEL_DECK.get()) {
                            float chance = dSq <= 3.0 ? 0.52F : 0.25F;
                            if (random.nextFloat() < chance) {
                                BlockState scorch = (dSq <= 2.5 && random.nextFloat() < 0.45F)
                                        ? Blocks.BLACKSTONE.defaultBlockState()
                                        : Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                                level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
            }
        }
    }

    // 外围海面漂浮残骸点缀：生成 2–3 格成簇浮木筏与偶发半淹断桩，摆脱孤立 1×1 碎片感。
    public static void scatterFloatingDebris(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, int seaLevel,
                                             RandomSource random, int attempts) {
        BlockPos.MutableBlockPos waterPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < attempts; i++) {
            int side = random.nextInt(4);
            int offset = 2 + random.nextInt(5);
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

            if (random.nextFloat() < 0.72F) {
                // 2–3 格成簇浮木半砖
                BlockState raft = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
                level.setBlock(abovePos, raft, Block.UPDATE_CLIENTS);
                int extra = 1 + random.nextInt(2);
                int cx = x;
                int cz = z;
                for (int k = 0; k < extra; k++) {
                    Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                    cx += d.getStepX();
                    cz += d.getStepZ();
                    if (!chunkBox.isInside(cx, seaLevel, cz)) break;
                    waterPos.set(cx, seaLevel - 1, cz);
                    abovePos.set(cx, seaLevel, cz);
                    if (level.getFluidState(waterPos).is(FluidTags.WATER) && level.getBlockState(abovePos).isAir()) {
                        level.setBlock(abovePos, raft, Block.UPDATE_CLIENTS);
                    }
                }
            } else {
                // 半淹断桩
                level.setBlock(abovePos, Blocks.DARK_OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static boolean isProtectedOrNearCritical(WorldGenLevel level, BlockPos pos) {
        if (isProtectedBlock(level.getBlockState(pos).getBlock())) return true;
        if (level.getBlockState(pos).getBlock() instanceof StairBlock) return true;
        for (Direction d : Direction.values()) {
            BlockState adj = level.getBlockState(pos.relative(d));
            if (isProtectedBlock(adj.getBlock()) || adj.getBlock() instanceof StairBlock) {
                return true;
            }
        }
        return false;
    }

    private static boolean isProtectedBlock(Block b) {
        return AbyssalMarineWeatheringProcessor.isProtectedBlock(b)
                || b == Blocks.LANTERN
                || b == Blocks.SOUL_LANTERN;
    }

    private static boolean isNibblableOuterBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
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
        if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get()) {
            return ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        return Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
    }

    private static boolean isBreachableUpperBlock(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.IRON_BARS
                || b == Blocks.DEEPSLATE_BRICK_WALL
                || b == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()
                || b == Blocks.DARK_OAK_FENCE
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS
                || b == Blocks.DEEPSLATE_BRICK_SLAB
                || b == Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB
                || b == ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get();
    }

    private static boolean isNaturalCoastalIntrusion(BlockState state) {
        return state.is(BlockTags.SAND)
                || state.is(BlockTags.DIRT)
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.SNOW)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.SUGAR_CANE);
    }

    private static boolean isPillarAnchorBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.ABYSSAL_STEEL_DECK.get()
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
