package com.lex0v0.piranport.content.worldgen.dimension;

import com.lex0v0.piranport.content.block.AbyssalPortalBlock;
import com.lex0v0.piranport.content.block.AbyssalPortalFrameBlock;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModPoiTypes;
import com.lex0v0.piranport.util.ModLog;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海跨维传送协调器：1:1 水平映射、动态读取目标维度 getSeaLevel()、128 格真圆 POI 复用、深海 11×11 半潜归航泊位与主世界轻量 4×5 门。
public final class AbyssalPortalForcer {
    private AbyssalPortalForcer() {}

    public static @Nullable DimensionTransition findOrCreateTransition(
            ServerLevel sourceLevel, ServerLevel targetLevel, Entity entity, BlockPos sourcePortalPos) {
        WorldBorder border = targetLevel.getWorldBorder();
        int targetSeaLevel = targetLevel.getChunkSource().getGenerator().getSeaLevel();
        BlockPos targetAnchor = border.clampToBounds(entity.getX(), targetSeaLevel, entity.getZ());

        Direction.Axis sourceAxis = sourceLevel.getBlockState(sourcePortalPos)
                .getOptionalValue(AbyssalPortalBlock.AXIS)
                .orElse(Direction.Axis.X);

        Optional<BlockPos> existing = findClosestPortal(targetLevel, targetAnchor, AbyssalDimensionConstants.PORTAL_SEARCH_RADIUS, border);
        BlockUtil.FoundRectangle targetRect = null;
        DimensionTransition.PostDimensionTransition postTransition = null;

        if (existing.isPresent()) {
            BlockPos matchedPos = existing.get();
            BlockState matchedState = targetLevel.getBlockState(matchedPos);
            Direction.Axis matchedAxis = matchedState.getOptionalValue(AbyssalPortalBlock.AXIS).orElse(Direction.Axis.X);
            BlockUtil.FoundRectangle candidateRect = BlockUtil.getLargestRectangleAround(
                    matchedPos, matchedAxis, AbyssalDimensionConstants.MAX_PORTAL_WIDTH,
                    Direction.Axis.Y, AbyssalDimensionConstants.MAX_PORTAL_HEIGHT,
                    p -> {
                        BlockState st = targetLevel.getBlockState(p);
                        return st.is(ModBlocks.ABYSSAL_PORTAL.get()) && st.getValue(AbyssalPortalBlock.AXIS) == matchedAxis;
                    });
            // 完全允许深水门（水无碰撞箱）；仅当既有门两面均被实心方块彻底封死时，不跳门、直接新造一座可用门。
            if (isPortalAccessible(targetLevel, candidateRect, matchedAxis)) {
                targetRect = candidateRect;
                postTransition = DimensionTransition.PLAY_PORTAL_SOUND
                        .then(e -> e.placePortalTicket(matchedPos));
            }
        }

        if (targetRect == null) {
            Optional<BlockUtil.FoundRectangle> created = AbyssalDimensions.isAbyssalWill(targetLevel)
                    ? createReturnDock(targetLevel, targetAnchor, sourceAxis, border)
                    : createOverworldLightPortal(targetLevel, targetAnchor, sourceAxis, border);
            if (created.isEmpty()) {
                return null;
            }
            targetRect = created.get();
            postTransition = DimensionTransition.PLAY_PORTAL_SOUND
                    .then(DimensionTransition.PLACE_PORTAL_TICKET);
        }

        return buildDimensionTransition(sourceLevel, targetLevel, sourcePortalPos, sourceAxis, targetRect, entity, postTransition);
    }

    public static Optional<BlockPos> findClosestPortal(ServerLevel targetLevel, BlockPos centerPos,
                                                       int radiusBlocks, WorldBorder border) {
        long radiusSqr = (long) radiusBlocks * radiusBlocks;
        PoiManager poiManager = targetLevel.getPoiManager();
        poiManager.ensureLoadedAndValid(targetLevel, centerPos, radiusBlocks);
        return poiManager.getInSquare(
                        holder -> holder.is(ModPoiTypes.ABYSSAL_PORTAL),
                        centerPos, radiusBlocks, PoiManager.Occupancy.ANY)
                .map(PoiRecord::getPos)
                .filter(border::isWithinBounds)
                .filter(p -> horizontalDistSqr(p, centerPos) <= radiusSqr)
                .filter(p -> targetLevel.getBlockState(p).is(ModBlocks.ABYSSAL_PORTAL.get()))
                .min(Comparator.<BlockPos>comparingDouble(p -> horizontalDistSqr(p, centerPos))
                        .thenComparingInt(Vec3i::getY));
    }

    // 校验既有门是否至少存在一处非实心进出空间（空气或水均无碰撞箱，完全允许潜艇水下基地门；仅两面彻底砖死才返回 false）。
    public static boolean isPortalAccessible(ServerLevel level, BlockUtil.FoundRectangle rect, Direction.Axis axis) {
        Direction along = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        Direction sideA = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        Direction sideB = sideA.getOpposite();
        int maxStartY = Math.max(0, rect.axis2Size - 2);
        for (int a = 0; a < rect.axis1Size; a++) {
            for (int y = 0; y <= maxStartY; y++) {
                BlockPos cell = rect.minCorner.relative(along, a).above(y);
                BlockPos outA = cell.relative(sideA);
                if (isPassable(level, outA) && isPassable(level, outA.above())) {
                    return true;
                }
                BlockPos outB = cell.relative(sideB);
                if (isPassable(level, outB) && isPassable(level, outB.above())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPassable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty();
    }

    // 返回主世界无既有门时的轻量标准 4×5 门生成器（参照原版 PortalForcer：不铺 11×11 巨型泊位、优先避开方块实体与实心建筑、绝不拒传）。
    public static Optional<BlockUtil.FoundRectangle> createOverworldLightPortal(
            ServerLevel targetLevel, BlockPos anchorPos, Direction.Axis axis, WorldBorder border) {
        int seaLevel = targetLevel.getChunkSource().getGenerator().getSeaLevel();
        int minY = targetLevel.getMinBuildHeight() + 5;
        int maxY = Math.min(targetLevel.getMaxBuildHeight(), targetLevel.getMinBuildHeight() + targetLevel.getLogicalHeight()) - 8;
        Direction alongDir = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        Direction sideDir = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;

        int clampedX = Mth.clamp(anchorPos.getX(), Mth.floor(border.getMinX()) + 4, Mth.floor(border.getMaxX()) - 4);
        int clampedZ = Mth.clamp(anchorPos.getZ(), Mth.floor(border.getMinZ()) + 4, Mth.floor(border.getMaxZ()) - 4);
        BlockPos searchOrigin = new BlockPos(clampedX, seaLevel, clampedZ);

        BlockPos bestLand = null;
        double bestLandDist = Double.MAX_VALUE;
        BlockPos bestWater = null;
        double bestWaterDist = Double.MAX_VALUE;
        BlockPos fallbackNoBe = null;
        double fallbackDist = Double.MAX_VALUE;

        // 阶段 1：±16 格内按原版节奏优先寻干净可替换陆地或水面；同时顺带记录无 BlockEntity 的安全兜底位。
        // spiralAround 按切比雪夫环半径单调递增：命中 bestLand 后，外环 ring² >= bestLandDist 时绝无更优解，直接早退。
        for (BlockPos.MutableBlockPos cand : BlockPos.spiralAround(searchOrigin, 16, Direction.EAST, Direction.SOUTH)) {
            int cx = cand.getX();
            int cz = cand.getZ();
            int ring = Math.max(Math.abs(cx - searchOrigin.getX()), Math.abs(cz - searchOrigin.getZ()));
            if (bestLand != null && (double) ring * ring >= bestLandDist) {
                break;
            }
            if (!isPortalBoxWithinBorder(cx, cz, alongDir, sideDir, border)) continue;
            double d2 = horizontalDistSqr(cand, searchOrigin);
            if (bestLand != null && d2 >= bestLandDist) continue;
            targetLevel.getChunk(cx >> 4, cz >> 4);
            int topY = targetLevel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);

            // 干净陆地：底框下方实心（非方块实体），门体与前后 1 格全为可替换非流体块。
            int landInnerY = Mth.clamp(topY, minY, maxY);
            BlockPos landOrigin = new BlockPos(cx, landInnerY, cz);
            if (d2 < bestLandDist && isCleanLandPortalSpot(targetLevel, landOrigin, alongDir, sideDir)) {
                bestLandDist = d2;
                bestLand = landOrigin;
                continue;
            }
            if (bestLand != null) continue;

            // 干净水面：底框嵌入顶层水面（seaLevel - 1）齐水起门，仅垫门底紧贴 1 格窄浮踏板。
            int waterInnerY = Mth.clamp(seaLevel, minY, maxY);
            BlockPos waterOrigin = new BlockPos(cx, waterInnerY, cz);
            if (d2 < bestWaterDist && isCleanWaterPortalSpot(targetLevel, waterOrigin, alongDir, sideDir, seaLevel)) {
                bestWaterDist = d2;
                bestWater = waterOrigin;
                continue;
            }

            // 次优无 BlockEntity 兜底位（避免覆盖箱子/机器/港区设施）。
            if (bestWater == null && d2 < fallbackDist && !hasBlockEntityInPortalBox(targetLevel, landOrigin, alongDir, sideDir)) {
                fallbackDist = d2;
                fallbackNoBe = landOrigin;
            }
        }

        BlockPos originLeft;
        boolean needNarrowWaterPad;
        if (bestLand != null) {
            originLeft = bestLand;
            needNarrowWaterPad = false;
        } else if (bestWater != null) {
            originLeft = bestWater;
            needNarrowWaterPad = true;
        } else if (fallbackNoBe != null) {
            originLeft = fallbackNoBe;
            needNarrowWaterPad = targetLevel.getFluidState(originLeft.below()).is(FluidTags.WATER);
        } else {
            // 极端兜底：抬至目标坐标最高地表上方直接起轻量门，绝不拒绝玩家回主世界。
            targetLevel.getChunk(clampedX >> 4, clampedZ >> 4);
            int safeY = Mth.clamp(
                    Math.max(seaLevel + 1, targetLevel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, clampedX, clampedZ) + 1),
                    minY, maxY);
            originLeft = new BlockPos(clampedX, safeY, clampedZ);
            needNarrowWaterPad = targetLevel.getFluidState(originLeft.below()).is(FluidTags.WATER);
        }

        // 清空门框内空与前后 1 格净空，仅在水面落点沿门底紧贴铺 1 格窄踏板（4×3，不铺 11×11 泊位）。
        BlockState padState = ModBlocks.POLISHED_ABYSSAL_STONE.get().defaultBlockState();
        for (int a = -1; a <= 2; a++) {
            for (int s = -1; s <= 1; s++) {
                if (needNarrowWaterPad) {
                    BlockPos floorPos = originLeft.relative(alongDir, a).relative(sideDir, s).below();
                    if (targetLevel.getBlockEntity(floorPos) == null && targetLevel.getBlockState(floorPos).canBeReplaced()) {
                        targetLevel.setBlock(floorPos, padState, 2);
                    }
                }
                for (int y = 0; y <= 2; y++) {
                    BlockPos clearPos = originLeft.relative(alongDir, a).relative(sideDir, s).above(y);
                    if (s != 0 && targetLevel.getBlockEntity(clearPos) == null) {
                        targetLevel.setBlock(clearPos, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }

        buildStandardPortalFrameAndFill(targetLevel, originLeft, alongDir, axis);
        ModLog.debug(ModLog.Event.ABYSSAL_DIMENSION, "action", "create_overworld_light_portal",
                "dim", targetLevel.dimension().location(),
                "x", originLeft.getX(), "y", originLeft.getY(), "z", originLeft.getZ(), "waterPad", needNarrowWaterPad);
        return Optional.of(new BlockUtil.FoundRectangle(originLeft, 2, 3));
    }

    private static boolean isPortalBoxWithinBorder(int cx, int cz, Direction along, Direction side, WorldBorder border) {
        return border.isWithinBounds(cx - 2, cz - 2) && border.isWithinBounds(cx + 3, cz + 3)
                && border.isWithinBounds(cx + along.getStepX() * 2 + side.getStepX(), cz + along.getStepZ() * 2 + side.getStepZ());
    }

    private static boolean isCleanLandPortalSpot(ServerLevel level, BlockPos originLeft, Direction along, Direction side) {
        for (int a = -1; a <= 2; a++) {
            BlockPos base = originLeft.relative(along, a).below();
            BlockState belowSt = level.getBlockState(base.below());
            if (!belowSt.isSolid() || level.getBlockEntity(base) != null || level.getBlockEntity(base.below()) != null) {
                return false;
            }
            for (int s = -1; s <= 1; s++) {
                for (int y = 0; y <= 3; y++) {
                    BlockPos p = originLeft.relative(along, a).relative(side, s).above(y);
                    if (level.getBlockEntity(p) != null) return false;
                    BlockState st = level.getBlockState(p);
                    if (!st.canBeReplaced() || !st.getFluidState().isEmpty()) return false;
                }
            }
        }
        return true;
    }

    private static boolean isCleanWaterPortalSpot(ServerLevel level, BlockPos originLeft, Direction along, Direction side, int seaLevel) {
        for (int a = -1; a <= 2; a++) {
            for (int s = -1; s <= 1; s++) {
                BlockPos waterSurface = originLeft.relative(along, a).relative(side, s).below();
                if (waterSurface.getY() != seaLevel - 1) return false;
                if (!level.getFluidState(waterSurface).is(FluidTags.WATER)) return false;
                if (level.getBlockEntity(waterSurface) != null) return false;
                for (int y = 0; y <= 3; y++) {
                    BlockPos p = originLeft.relative(along, a).relative(side, s).above(y);
                    if (level.getBlockEntity(p) != null) return false;
                    BlockState st = level.getBlockState(p);
                    if (!st.canBeReplaced()) return false;
                }
            }
        }
        return true;
    }

    private static boolean hasBlockEntityInPortalBox(ServerLevel level, BlockPos originLeft, Direction along, Direction side) {
        for (int a = -1; a <= 2; a++) {
            for (int s = -1; s <= 1; s++) {
                for (int y = -1; y <= 3; y++) {
                    if (level.getBlockEntity(originLeft.relative(along, a).relative(side, s).above(y)) != null) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void buildStandardPortalFrameAndFill(ServerLevel targetLevel, BlockPos originLeft,
                                                        Direction alongDir, Direction.Axis axis) {
        List<BlockPos> framePositions = new java.util.ArrayList<>(14);
        for (int a = -1; a <= 2; a++) {
            for (int y = -1; y <= 3; y++) {
                boolean borderCell = (a == -1 || a == 2 || y == -1 || y == 3);
                if (!borderCell) continue;
                BlockPos fp = originLeft.relative(alongDir, a).above(y);
                targetLevel.setBlock(fp, ModBlocks.ABYSSAL_PORTAL_FRAME.get().defaultBlockState(), 2);
                framePositions.add(fp);
            }
        }
        for (BlockPos fp : framePositions) {
            BlockState shaped = ModBlocks.ABYSSAL_PORTAL_FRAME.get().defaultBlockState()
                    .setValue(AbyssalPortalFrameBlock.SHAPE, AbyssalPortalFrameBlock.computeShape(targetLevel, fp))
                    .setValue(AbyssalPortalFrameBlock.AXIS, AbyssalPortalFrameBlock.computeAxis(targetLevel, fp, axis));
            targetLevel.setBlock(fp, shaped, 2);
        }
        BlockState portalState = ModBlocks.ABYSSAL_PORTAL.get().defaultBlockState()
                .setValue(AbyssalPortalBlock.AXIS, axis)
                .setValue(AbyssalPortalBlock.WATERLOGGED, false);
        for (int a = 0; a <= 1; a++) {
            for (int y = 0; y <= 2; y++) {
                BlockPos pp = originLeft.relative(alongDir, a).above(y);
                targetLevel.setBlock(pp, portalState, 18);
            }
        }
    }

    // 生成统一 11×11 半潜浮箱沉箱归航泊位（吃水 3 格零深水悬空、齐水 3 格登岸阶梯、2 盏深海发光石灯标、绝不附带免费油桶/归航浮标）。
    public static Optional<BlockUtil.FoundRectangle> createReturnDock(
            ServerLevel targetLevel, BlockPos anchorPos, Direction.Axis axis, WorldBorder border) {
        int half = AbyssalDimensionConstants.RETURN_DOCK_HALF_SIZE;
        int seaLevel = targetLevel.getChunkSource().getGenerator().getSeaLevel();
        int maxY = Math.min(targetLevel.getMaxBuildHeight(), targetLevel.getMinBuildHeight() + targetLevel.getLogicalHeight()) - 10;
        int minY = targetLevel.getMinBuildHeight() + 6;

        BlockPos deckCenter = selectDockOrigin(targetLevel, anchorPos, seaLevel, minY, maxY, border, half);
        if (deckCenter == null) {
            return Optional.empty();
        }

        int cx = deckCenter.getX();
        int deckY = deckCenter.getY();
        int cz = deckCenter.getZ();

        BlockState hullPlate = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState polishedStone = ModBlocks.POLISHED_ABYSSAL_STONE.get().defaultBlockState();
        BlockState concrete = ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState();
        BlockState stoneBricks = ModBlocks.ABYSSAL_STONE_BRICKS.get().defaultBlockState();
        BlockState steelDeck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState pillar = ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
        BlockState glowStone = ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState();

        boolean axisX = (axis == Direction.Axis.X);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        // 1. 铺设半潜浮箱沉箱基座（dy = -3..-1）与主甲板（dy = 0），切去四角呈现舰船浮箱轮廓。
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                boolean cornerCut = Math.abs(dx) == half && Math.abs(dz) == half;
                if (cornerCut) continue;

                boolean outerRim = Math.abs(dx) == half || Math.abs(dz) == half;
                boolean walkway = axisX ? (Math.abs(dx) <= 1) : (Math.abs(dz) <= 1);

                // 水下沉箱吃水 3 格（dy = -3..-1），无论 21–107 格水深均厚重接地视觉无悬空。
                for (int dy = -3; dy <= -1; dy++) {
                    cursor.set(cx + dx, deckY + dy, cz + dz);
                    BlockState fill;
                    if (dy == -3) {
                        fill = outerRim ? hullPlate : polishedStone;
                    } else if (outerRim) {
                        fill = hullPlate;
                    } else {
                        fill = (dy == -2) ? concrete : stoneBricks;
                    }
                    setBlockPreservingEntity(targetLevel, cursor, fill);
                }

                // 主甲板表面（dy = 0）。
                cursor.set(cx + dx, deckY, cz + dz);
                BlockState deckState = outerRim ? stoneBricks : (walkway ? steelDeck : polishedStone);
                setBlockPreservingEntity(targetLevel, cursor, deckState);

                // 清空泊位上方 6 格净空，确保高礁地形绝不卡山窒息。
                for (int dy = 1; dy <= 6; dy++) {
                    cursor.set(cx + dx, deckY + dy, cz + dz);
                    setBlockPreservingEntity(targetLevel, cursor, Blocks.AIR.defaultBlockState());
                }
            }
        }

        // 2. 在门幕垂直两侧铺设宽 3 格的齐水登岸阶梯，方便舰娘变身态直接从水面顺滑踏上泊位。
        Direction frontDir = axisX ? Direction.SOUTH : Direction.EAST;
        Direction backDir = frontDir.getOpposite();
        Direction alongDir = axisX ? Direction.EAST : Direction.SOUTH;
        placeBoardingStairs(targetLevel, deckCenter, frontDir, alongDir, half);
        placeBoardingStairs(targetLevel, deckCenter, backDir, alongDir, half);

        // 3. 在泊位正中建造标准 4×5 完好深海传送门框架（内空 2×3，底框嵌入 deckY）并填充 2×3 门幕。
        BlockPos originLeft = new BlockPos(cx, deckY + 1, cz).relative(alongDir, -1);
        buildStandardPortalFrameAndFill(targetLevel, originLeft, alongDir, axis);

        // 5. 门柱两侧立 2 盏深海发光石灯标（无免费油桶、无免费归航浮标）。
        for (int lampOffset : new int[]{-2, 3}) {
            BlockPos base = originLeft.relative(alongDir, lampOffset);
            targetLevel.setBlock(base, pillar, 2);
            targetLevel.setBlock(base.above(), glowStone, 2);
        }

        ModLog.debug(ModLog.Event.ABYSSAL_DIMENSION, "action", "create_return_dock",
                "dim", targetLevel.dimension().location(), "x", cx, "y", deckY, "z", cz);
        return Optional.of(new BlockUtil.FoundRectangle(originLeft, 2, 3));
    }

    private static void placeBoardingStairs(ServerLevel level, BlockPos deckCenter,
                                            Direction outward, Direction along, int half) {
        BlockState stairs = ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get().defaultBlockState()
                .setValue(StairBlock.FACING, outward.getOpposite());
        for (int s = -1; s <= 1; s++) {
            BlockPos stairPos = deckCenter.relative(outward, half).relative(along, s);
            level.setBlock(stairPos, stairs, 2);
        }
    }

    private static @Nullable BlockPos selectDockOrigin(ServerLevel level, BlockPos anchorPos, int seaLevel,
                                                       int minY, int maxY, WorldBorder border, int half) {
        int clampedX = Mth.clamp(anchorPos.getX(),
                Mth.floor(border.getMinX()) + half + 2, Mth.floor(border.getMaxX()) - half - 2);
        int clampedZ = Mth.clamp(anchorPos.getZ(),
                Mth.floor(border.getMinZ()) + half + 2, Mth.floor(border.getMaxZ()) - half - 2);

        // 1. 若目标点即为水面且泊位足迹内无方块实体，直接在海平面（seaLevel）起浮箱泊位。
        int clampedDeckY = Mth.clamp(seaLevel, minY, maxY);
        if (isWaterSurfaceSpot(level, clampedX, clampedZ, seaLevel)
                && !hasBlockEntityInDockArea(level, clampedX, clampedDeckY, clampedZ, half)) {
            return new BlockPos(clampedX, clampedDeckY, clampedZ);
        }

        // 2. 若落点位于礁岛高地或临近玩家设施，在 24 格内螺旋寻找最近开阔水面且无方块实体的岸边泊位。
        for (int r = 4; r <= 24; r += 4) {
            for (int dx = -r; dx <= r; dx += 4) {
                for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    int tx = clampedX + dx;
                    int tz = clampedZ + dz;
                    if (!border.isWithinBounds(tx - half, tz - half) || !border.isWithinBounds(tx + half, tz + half)) {
                        continue;
                    }
                    if (isWaterSurfaceSpot(level, tx, tz, seaLevel)
                            && isWaterSurfaceSpot(level, tx - 3, tz, seaLevel)
                            && isWaterSurfaceSpot(level, tx + 3, tz, seaLevel)
                            && isWaterSurfaceSpot(level, tx, tz - 3, seaLevel)
                            && isWaterSurfaceSpot(level, tx, tz + 3, seaLevel)
                            && !hasBlockEntityInDockArea(level, tx, clampedDeckY, tz, half)) {
                        return new BlockPos(tx, clampedDeckY, tz);
                    }
                }
            }
        }

        // 3. 纯陆地高岛兜底：贴地表起台并清空上方 6 格净空；若足迹内存在方块实体则优先抬升至其上方避让。
        level.getChunk(clampedX >> 4, clampedZ >> 4);
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, clampedX, clampedZ);
        int deckY = Mth.clamp(Math.max(seaLevel, groundY - 1), minY, maxY);
        int highestBeY = findHighestBlockEntityYInDockArea(level, clampedX, deckY, clampedZ, half);
        if (highestBeY != Integer.MIN_VALUE) {
            int lifted = highestBeY + 4;
            if (lifted <= maxY && !hasBlockEntityInDockArea(level, clampedX, lifted, clampedZ, half)) {
                deckY = lifted;
            }
        }
        return new BlockPos(clampedX, deckY, clampedZ);
    }

    private static void setBlockPreservingEntity(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos) == null) {
            level.setBlock(pos, state, 2);
        }
    }

    // 直接检查覆盖 1–4 个区块的 BlockEntity 键集，替代 11×11×10（1,170 次）逐格 getBlockEntity 扫描。
    private static boolean hasBlockEntityInDockArea(ServerLevel level, int cx, int deckY, int cz, int half) {
        return findHighestBlockEntityYInDockArea(level, cx, deckY, cz, half) != Integer.MIN_VALUE;
    }

    private static int findHighestBlockEntityYInDockArea(ServerLevel level, int cx, int deckY, int cz, int half) {
        int minX = cx - half;
        int maxX = cx + half;
        int minZ = cz - half;
        int maxZ = cz + half;
        int minY = deckY - 3;
        int maxY = deckY + 6;
        int highest = Integer.MIN_VALUE;
        for (int chX = minX >> 4; chX <= maxX >> 4; chX++) {
            for (int chZ = minZ >> 4; chZ <= maxZ >> 4; chZ++) {
                var chunk = level.getChunk(chX, chZ);
                for (BlockPos bePos : chunk.getBlockEntities().keySet()) {
                    int bx = bePos.getX();
                    int by = bePos.getY();
                    int bz = bePos.getZ();
                    if (bx < minX || bx > maxX || bz < minZ || bz > maxZ || by < minY || by > maxY) continue;
                    if (Math.abs(bx - cx) == half && Math.abs(bz - cz) == half) continue;
                    if (by > highest) highest = by;
                }
            }
        }
        return highest;
    }

    private static boolean isWaterSurfaceSpot(ServerLevel level, int x, int z, int seaLevel) {
        level.getChunk(x >> 4, z >> 4);
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (surfaceY > seaLevel + 1) {
            return false;
        }
        return level.getFluidState(new BlockPos(x, seaLevel - 1, z)).is(FluidTags.WATER);
    }

    private static DimensionTransition buildDimensionTransition(
            ServerLevel sourceLevel, ServerLevel targetLevel,
            BlockPos sourcePos, Direction.Axis sourceAxis,
            BlockUtil.FoundRectangle targetRect, Entity entity,
            DimensionTransition.PostDimensionTransition postTransition) {
        BlockPos minCorner = targetRect.minCorner;
        BlockState cornerState = targetLevel.getBlockState(minCorner);
        Direction.Axis targetAxis = cornerState.getOptionalValue(BlockStateProperties.HORIZONTAL_AXIS)
                .orElse(Direction.Axis.X);

        int rotOffset = sourceAxis == targetAxis ? 0 : 90;
        Vec3 speed = entity.getDeltaMovement();
        Vec3 rotatedSpeed = sourceAxis == targetAxis ? speed : new Vec3(speed.z, speed.y, -speed.x);

        double centerAlong = targetRect.axis1Size * 0.5;
        boolean targetX = targetAxis == Direction.Axis.X;
        double exitX = minCorner.getX() + (targetX ? centerAlong : 0.5);
        double exitZ = minCorner.getZ() + (targetX ? 0.5 : centerAlong);

        // 若目标门幕浸没在水中，尽量落于门幕水线附近而非最底端，防止玩家沉底呛水。
        int seaLevel = targetLevel.getChunkSource().getGenerator().getSeaLevel();
        int exitY = minCorner.getY();
        if (cornerState.getOptionalValue(AbyssalPortalBlock.WATERLOGGED).orElse(false)) {
            int maxPortalY = minCorner.getY() + Math.max(0, targetRect.axis2Size - 1);
            exitY = Mth.clamp(seaLevel - 1, minCorner.getY(), maxPortalY);
        }

        EntityDimensions dims = entity.getDimensions(entity.getPose());
        Vec3 safePos = PortalShape.findCollisionFreePosition(new Vec3(exitX, exitY, exitZ), targetLevel, entity, dims);
        return new DimensionTransition(
                targetLevel, safePos, rotatedSpeed,
                entity.getYRot() + rotOffset, entity.getXRot(),
                postTransition);
    }

    private static double horizontalDistSqr(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }
}
