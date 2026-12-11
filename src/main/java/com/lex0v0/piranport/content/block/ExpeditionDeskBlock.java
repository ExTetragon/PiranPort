package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 远征调度台 1×2 竖向双格方块（LOWER 为唯一 BE 主锚，交互/比较器/流体均归一化至 LOWER；生存打包冻结剩余 tick 并立即释放配额，创造散落物品并干净删除双格）。
public final class ExpeditionDeskBlock extends BaseEntityBlock {
    public static final MapCodec<ExpeditionDeskBlock> CODEC = simpleCodec(ExpeditionDeskBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = VerticalDoubleBlockSupport.HALF;

    private static final VoxelShape LOWER_SHAPE = Shapes.or(
            box(1, 0, 1, 15, 4, 15),
            box(2, 4, 2, 14, 16, 14)).optimize();
    private static final VoxelShape UPPER_SHAPE = box(2, 0, 2, 14, 14, 14);

    public ExpeditionDeskBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER));
    }

    public static BlockPos resolveAnchorPos(BlockState state, BlockPos pos) {
        return VerticalDoubleBlockSupport.resolveAnchorPos(state, pos, ExpeditionDeskBlock.class);
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? UPPER_SHAPE : LOWER_SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return VerticalDoubleBlockSupport.stateForPlacement(context, defaultBlockState(), FACING);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER) return;
        VerticalDoubleBlockSupport.placeUpperHalf(level, pos, state);
        if (!level.isClientSide && level instanceof ServerLevel sl
                && sl.getBlockEntity(pos) instanceof ExpeditionDeskBlockEntity be) {
            // applyImplicitComponents 在 setBlock 时 level 可能尚未就绪，显式补恢复一次确保核心/进度绝不丢失。
            be.restoreFromItemStack(stack, sl.registryAccess());
            AbstractPackableHarborBlock.bindOverworldHarbor(sl, pos, placer, be);
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (!VerticalDoubleBlockSupport.isPartnerValid(this, state, direction, neighborState, FACING)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return AbstractPackableHarborBlock.tryFluidInteract(stack, level, resolveAnchorPos(state, pos), player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return AbstractPackableHarborBlock.openAndSync(
                level, resolveAnchorPos(state, pos), player, ExpeditionDeskBlockEntity.class, ExpeditionNetworking::syncDeskTo);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(resolveAnchorPos(state, pos)) instanceof ExpeditionDeskBlockEntity be
                ? be.comparatorOutput() : 0;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        VerticalDoubleBlockSupport.handlePlayerWillDestroy(level, pos, state, player, this, (be, canPack) -> {
            if (be instanceof ExpeditionDeskBlockEntity desk) desk.prepareHarvest(canPack);
        });
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return AbstractPackableHarborBlock.stripStorageIfNotHarvest(
                super.getDrops(state, params), params, ExpeditionDeskBlockEntity.class,
                ExpeditionDeskBlockEntity::harvestDrop, ModDataComponents.EXPEDITION_DESK_STORAGE.get());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && state.getValue(HALF) == DoubleBlockHalf.LOWER
                && level.getBlockEntity(pos) instanceof ExpeditionDeskBlockEntity be) {
            be.releaseAllActiveTasksOnRemoval();
            if (!be.harvestDrop()) be.dropAllContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new ExpeditionDeskBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER) return null;
        return createTickerHelper(type, ModBlockEntities.EXPEDITION_DESK.get(),
                level.isClientSide ? ExpeditionDeskBlockEntity::clientTick : ExpeditionDeskBlockEntity::serverTick);
    }
}
