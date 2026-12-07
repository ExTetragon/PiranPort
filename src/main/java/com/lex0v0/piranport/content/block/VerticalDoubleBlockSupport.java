package com.lex0v0.piranport.content.block;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.Nullable;

// 1×2 竖向双格方块公共契约（LOWER 为唯一 BE 主锚）：统一放置、邻格同步与 P1-5 上半格破坏工具校验。
public final class VerticalDoubleBlockSupport {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    private VerticalDoubleBlockSupport() {}

    public static BlockPos resolveAnchorPos(BlockState state, BlockPos pos, Class<? extends Block> blockClass) {
        if (blockClass.isInstance(state.getBlock()) && state.hasProperty(HALF)
                && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            return pos.below();
        }
        return pos;
    }

    public static @Nullable BlockState stateForPlacement(BlockPlaceContext context, BlockState defaultState,
                                                         DirectionProperty facing) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultState
                .setValue(facing, context.getHorizontalDirection().getOpposite())
                .setValue(HALF, DoubleBlockHalf.LOWER);
    }

    public static void placeUpperHalf(Level level, BlockPos lowerPos, BlockState lowerState) {
        level.setBlock(lowerPos.above(), lowerState.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    public static boolean isPartnerValid(Block block, BlockState state, Direction direction,
                                         BlockState neighborState, DirectionProperty facing) {
        DoubleBlockHalf half = state.getValue(HALF);
        Direction partnerDir = half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
        if (direction != partnerDir) return true;
        DoubleBlockHalf expected = half == DoubleBlockHalf.LOWER ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER;
        return neighborState.is(block)
                && neighborState.getValue(HALF) == expected
                && neighborState.getValue(facing) == state.getValue(facing);
    }

    public static void handlePlayerWillDestroy(Level level, BlockPos pos, BlockState state, Player player,
                                               Block block, @Nullable BiConsumer<BlockEntity, Boolean> prepareLower) {
        if (level.isClientSide) return;
        DoubleBlockHalf half = state.getValue(HALF);
        BlockPos lowerPos = half == DoubleBlockHalf.UPPER ? pos.below() : pos;
        BlockState lowerState = level.getBlockState(lowerPos);
        boolean lowerMatches = lowerState.is(block) && lowerState.getValue(HALF) == DoubleBlockHalf.LOWER;
        boolean canHarvest = !player.isCreative() && lowerMatches && lowerState.canHarvestBlock(level, lowerPos, player);
        if (prepareLower != null) {
            BlockEntity lowerBe = level.getBlockEntity(lowerPos);
            if (lowerBe != null) prepareLower.accept(lowerBe, canHarvest);
        }
        if (half == DoubleBlockHalf.UPPER && lowerMatches) {
            if (canHarvest && level instanceof ServerLevel sl) {
                Block.dropResources(lowerState, sl, lowerPos, sl.getBlockEntity(lowerPos), player, player.getMainHandItem());
            }
            level.setBlock(lowerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, lowerPos, Block.getId(lowerState));
        }
    }
}
