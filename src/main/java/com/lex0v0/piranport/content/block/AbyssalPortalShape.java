package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.registry.ModBlocks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 深海传送门自由矩形水门校验与填充器：支持 2..21 × 3..21 立式矩形内空（空气或水），仅认完好门框。
public final class AbyssalPortalShape {
    public enum ActivationResult {
        ACTIVATED,
        ALREADY_ACTIVE,
        CONTAINS_CRACKED,
        INVALID_SIZE,
        INCOMPLETE
    }

    private static final int MAX_DIAGNOSTIC_SCAN_BLOCKS = 128;

    private final LevelAccessor level;
    private final Direction.Axis axis;
    private final Direction rightDir;
    private int numPortalBlocks;
    private @Nullable BlockPos bottomLeft;
    private int height;
    private final int width;

    public static Optional<AbyssalPortalShape> findEmptyPortalShape(LevelAccessor level, BlockPos origin, Direction.Axis axis) {
        return findPortalShape(level, origin, shape -> shape.isValid() && shape.numPortalBlocks == 0, axis);
    }

    public static Optional<AbyssalPortalShape> findPortalShape(LevelAccessor level, BlockPos origin,
                                                               Predicate<AbyssalPortalShape> predicate,
                                                               Direction.Axis preferredAxis) {
        Optional<AbyssalPortalShape> first = Optional.of(new AbyssalPortalShape(level, origin, preferredAxis)).filter(predicate);
        if (first.isPresent()) {
            return first;
        }
        Direction.Axis other = preferredAxis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        return Optional.of(new AbyssalPortalShape(level, origin, other)).filter(predicate);
    }

    // 右键任一完好门框时按点击面优先、其余邻面兜底检索闭环矩形，并在失败时返回精确诊断原因。
    public static ActivationResult tryActivate(LevelAccessor level, BlockPos clickedFramePos, Direction clickedFace) {
        List<BlockPos> candidates = new ArrayList<>(6);
        BlockPos preferred = clickedFramePos.relative(clickedFace);
        if (isInteriorAllowed(level.getBlockState(preferred))) {
            candidates.add(preferred);
        }
        for (Direction dir : Direction.values()) {
            if (dir == clickedFace) continue;
            BlockPos neighbor = clickedFramePos.relative(dir);
            if (isInteriorAllowed(level.getBlockState(neighbor))) {
                candidates.add(neighbor);
            }
        }

        // 先检测是否已经处于完整激活状态。
        for (BlockPos candidate : candidates) {
            if (findPortalShape(level, candidate, AbyssalPortalShape::isComplete, Direction.Axis.X).isPresent()) {
                return ActivationResult.ALREADY_ACTIVE;
            }
        }

        // 再尝试激活合法空矩形（含水中自由矩形）。
        for (BlockPos candidate : candidates) {
            Optional<AbyssalPortalShape> valid = findPortalShape(
                    level, candidate, shape -> shape.isValid() && !shape.isComplete(), Direction.Axis.X);
            if (valid.isPresent()) {
                valid.get().createPortalBlocks();
                return ActivationResult.ACTIVATED;
            }
        }

        return diagnoseFailure(level, clickedFramePos);
    }

    private static ActivationResult diagnoseFailure(LevelAccessor level, BlockPos startFramePos) {
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(startFramePos);
        visited.add(startFramePos);

        int minX = startFramePos.getX(), maxX = minX;
        int minY = startFramePos.getY(), maxY = minY;
        int minZ = startFramePos.getZ(), maxZ = minZ;
        boolean sawCracked = false;

        while (!queue.isEmpty() && visited.size() < MAX_DIAGNOSTIC_SCAN_BLOCKS) {
            BlockPos cur = queue.poll();
            minX = Math.min(minX, cur.getX());
            maxX = Math.max(maxX, cur.getX());
            minY = Math.min(minY, cur.getY());
            maxY = Math.max(maxY, cur.getY());
            minZ = Math.min(minZ, cur.getZ());
            maxZ = Math.max(maxZ, cur.getZ());

            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) continue;
                BlockState st = level.getBlockState(next);
                if (isCrackedFrame(st)) {
                    sawCracked = true;
                    queue.add(next);
                } else if (isIntactFrame(st)) {
                    queue.add(next);
                }
            }
        }
        if (sawCracked) {
            return ActivationResult.CONTAINS_CRACKED;
        }

        int spanX = maxX - minX + 1;
        int spanY = maxY - minY + 1;
        int spanZ = maxZ - minZ + 1;
        int horizSpan = Math.max(spanX, spanZ);
        if (horizSpan > AbyssalDimensionConstants.MAX_PORTAL_WIDTH + 2
                || spanY > AbyssalDimensionConstants.MAX_PORTAL_HEIGHT + 2) {
            return ActivationResult.INVALID_SIZE;
        }
        // 已成环但内空过小（如 3×4 外框，内空 1×2）。
        if (visited.size() >= 8 && (spanX == 1 || spanZ == 1)
                && (horizSpan < AbyssalDimensionConstants.MIN_PORTAL_WIDTH + 2
                || spanY < AbyssalDimensionConstants.MIN_PORTAL_HEIGHT + 2)) {
            return ActivationResult.INVALID_SIZE;
        }
        return ActivationResult.INCOMPLETE;
    }

    public AbyssalPortalShape(LevelAccessor level, BlockPos origin, Direction.Axis axis) {
        this.level = level;
        this.axis = axis;
        this.rightDir = axis == Direction.Axis.X ? Direction.WEST : Direction.SOUTH;
        this.bottomLeft = calculateBottomLeft(origin);
        if (this.bottomLeft == null) {
            this.bottomLeft = origin;
            this.width = 0;
            this.height = 0;
        } else {
            this.width = calculateWidth();
            if (this.width > 0) {
                this.height = calculateHeight();
            }
        }
    }

    private @Nullable BlockPos calculateBottomLeft(BlockPos pos) {
        if (!isInteriorAllowed(level.getBlockState(pos))) {
            return null;
        }
        int minY = Math.max(level.getMinBuildHeight(), pos.getY() - AbyssalDimensionConstants.MAX_PORTAL_HEIGHT);
        BlockPos cur = pos;
        while (cur.getY() > minY && isInteriorAllowed(level.getBlockState(cur.below()))) {
            cur = cur.below();
        }

        Direction leftDir = rightDir.getOpposite();
        int distToLeft = getDistanceUntilEdgeAboveFrame(cur, leftDir) - 1;
        return distToLeft < 0 ? null : cur.relative(leftDir, distToLeft);
    }

    private int calculateWidth() {
        int dist = getDistanceUntilEdgeAboveFrame(bottomLeft, rightDir);
        return dist >= AbyssalDimensionConstants.MIN_PORTAL_WIDTH
                && dist <= AbyssalDimensionConstants.MAX_PORTAL_WIDTH ? dist : 0;
    }

    private int getDistanceUntilEdgeAboveFrame(BlockPos origin, Direction direction) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i <= AbyssalDimensionConstants.MAX_PORTAL_WIDTH; i++) {
            cursor.set(origin).move(direction, i);
            BlockState state = level.getBlockState(cursor);
            if (!isInteriorAllowed(state)) {
                if (isIntactFrame(state)) {
                    return i;
                }
                break;
            }
            BlockState floor = level.getBlockState(cursor.move(Direction.DOWN));
            if (!isIntactFrame(floor)) {
                break;
            }
        }
        return 0;
    }

    private int calculateHeight() {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int h = getDistanceUntilTop(cursor);
        return h >= AbyssalDimensionConstants.MIN_PORTAL_HEIGHT
                && h <= AbyssalDimensionConstants.MAX_PORTAL_HEIGHT
                && hasTopFrame(cursor, h) ? h : 0;
    }

    private boolean hasTopFrame(BlockPos.MutableBlockPos cursor, int distanceToTop) {
        for (int i = 0; i < width; i++) {
            cursor.set(bottomLeft).move(Direction.UP, distanceToTop).move(rightDir, i);
            if (!isIntactFrame(level.getBlockState(cursor))) {
                return false;
            }
        }
        return true;
    }

    private int getDistanceUntilTop(BlockPos.MutableBlockPos cursor) {
        for (int y = 0; y < AbyssalDimensionConstants.MAX_PORTAL_HEIGHT; y++) {
            cursor.set(bottomLeft).move(Direction.UP, y).move(rightDir, -1);
            if (!isIntactFrame(level.getBlockState(cursor))) {
                return y;
            }
            cursor.set(bottomLeft).move(Direction.UP, y).move(rightDir, width);
            if (!isIntactFrame(level.getBlockState(cursor))) {
                return y;
            }
            for (int x = 0; x < width; x++) {
                cursor.set(bottomLeft).move(Direction.UP, y).move(rightDir, x);
                BlockState state = level.getBlockState(cursor);
                if (!isInteriorAllowed(state)) {
                    return y;
                }
                if (state.is(ModBlocks.ABYSSAL_PORTAL.get())) {
                    numPortalBlocks++;
                }
            }
        }
        return AbyssalDimensionConstants.MAX_PORTAL_HEIGHT;
    }

    public static boolean isIntactFrame(BlockState state) {
        return state.is(ModBlocks.ABYSSAL_PORTAL_FRAME.get());
    }

    public static boolean isCrackedFrame(BlockState state) {
        return state.is(ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get());
    }

    // 门幕内空支持空气、水源/流水（水门兼容）及水生可替换植物，保持海面无缝水柱。
    public static boolean isInteriorAllowed(BlockState state) {
        if (state.isAir() || state.is(Blocks.WATER) || state.is(ModBlocks.ABYSSAL_PORTAL.get())) {
            return true;
        }
        return state.canBeReplaced() && state.getFluidState().is(FluidTags.WATER);
    }

    public boolean isValid() {
        return bottomLeft != null && AbyssalDimensionConstants.isValidPortalInnerSize(width, height);
    }

    public boolean isComplete() {
        return isValid() && numPortalBlocks == width * height;
    }

    public Direction.Axis axis() {
        return axis;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public @Nullable BlockPos bottomLeft() {
        return bottomLeft;
    }

    public void createPortalBlocks() {
        if (!isValid() || bottomLeft == null) return;
        BlockPos topRight = bottomLeft.relative(Direction.UP, height - 1).relative(rightDir, width - 1);
        BlockState baseState = ModBlocks.ABYSSAL_PORTAL.get().defaultBlockState()
                .setValue(AbyssalPortalBlock.AXIS, axis);
        BlockPos.betweenClosed(bottomLeft, topRight).forEach(pos -> {
            boolean waterlogged = level.getFluidState(pos).is(FluidTags.WATER);
            level.setBlock(pos, baseState.setValue(AbyssalPortalBlock.WATERLOGGED, waterlogged), 18);
        });
    }
}
