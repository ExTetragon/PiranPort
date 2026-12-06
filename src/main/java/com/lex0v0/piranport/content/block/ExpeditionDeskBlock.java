package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.LevelEvent;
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
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;

// 远征调度台 1×2 竖向双格方块（LOWER 为唯一 BE 主锚，交互/比较器/流体均归一化至 LOWER；生存打包冻结剩余 tick 并立即释放配额，创造散落物品并干净删除双格）。
public final class ExpeditionDeskBlock extends BaseEntityBlock {
    public static final MapCodec<ExpeditionDeskBlock> CODEC = simpleCodec(ExpeditionDeskBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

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
        if (state.getBlock() instanceof ExpeditionDeskBlock && state.hasProperty(HALF)
                && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            return pos.below();
        }
        return pos;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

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
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
            if (!level.isClientSide && level instanceof ServerLevel sl
                    && sl.getBlockEntity(pos) instanceof ExpeditionDeskBlockEntity be) {
                // applyImplicitComponents 在 setBlock 时 level 可能尚未就绪，显式补恢复一次确保核心/进度绝不丢失。
                be.restoreFromItemStack(stack, sl.registryAccess());
                if (sl.dimension() == Level.OVERWORLD) {
                    var placerUuid = (placer instanceof ServerPlayer sp && !(sp instanceof FakePlayer))
                            ? sp.getUUID() : null;
                    be.setBoundHarborId(HarborRegistrySavedData.get(sl).resolveHarborForPlacement(pos, placerUuid));
                }
            }
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        DoubleBlockHalf half = state.getValue(HALF);
        Direction partnerDir = half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
        if (direction == partnerDir) {
            DoubleBlockHalf expected = half == DoubleBlockHalf.LOWER ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER;
            if (!neighborState.is(this)
                    || neighborState.getValue(HALF) != expected
                    || neighborState.getValue(FACING) != state.getValue(FACING)) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos anchor = resolveAnchorPos(state, pos);
        if (!stack.isEmpty() && FluidUtil.getFluidHandler(stack).isPresent()) {
            if (!level.isClientSide && FluidUtil.interactWithFluidHandler(player, hand, level, anchor, hit.getDirection())) {
                return ItemInteractionResult.CONSUME;
            }
            return level.isClientSide ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos anchor = resolveAnchorPos(state, pos);
        if (!level.isClientSide && player instanceof ServerPlayer sp
                && level.getBlockEntity(anchor) instanceof ExpeditionDeskBlockEntity be) {
            sp.openMenu(be, buf -> buf.writeBlockPos(anchor));
            ExpeditionNetworking.syncDeskTo(sp, be);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        BlockPos anchor = resolveAnchorPos(state, pos);
        return level.getBlockEntity(anchor) instanceof ExpeditionDeskBlockEntity be ? be.comparatorOutput() : 0;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            DoubleBlockHalf half = state.getValue(HALF);
            BlockPos lowerPos = half == DoubleBlockHalf.UPPER ? pos.below() : pos;
            BlockState lowerState = level.getBlockState(lowerPos);
            boolean canPack = !player.isCreative() && lowerState.is(this) && lowerState.canHarvestBlock(level, lowerPos, player);
            if (level.getBlockEntity(lowerPos) instanceof ExpeditionDeskBlockEntity be) {
                be.prepareHarvest(canPack);
            }
            if (half == DoubleBlockHalf.UPPER && lowerState.is(this) && lowerState.getValue(HALF) == DoubleBlockHalf.LOWER) {
                if (canPack && level instanceof ServerLevel sl) {
                    BlockEntity lowerBe = sl.getBlockEntity(lowerPos);
                    Block.dropResources(lowerState, sl, lowerPos, lowerBe, player, player.getMainHandItem());
                }
                level.setBlock(lowerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, lowerPos, Block.getId(lowerState));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ExpeditionDeskBlockEntity be && !be.harvestDrop()) {
            for (ItemStack drop : drops) {
                drop.remove(ModDataComponents.EXPEDITION_DESK_STORAGE.get());
            }
        }
        return drops;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && state.getValue(HALF) == DoubleBlockHalf.LOWER
                && level.getBlockEntity(pos) instanceof ExpeditionDeskBlockEntity be) {
            be.releaseAllActiveTasksOnRemoval();
            if (!be.harvestDrop()) {
                be.dropAllContents(level, pos);
            }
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
        if (level.isClientSide || state.getValue(HALF) != DoubleBlockHalf.LOWER) return null;
        return createTickerHelper(type, ModBlockEntities.EXPEDITION_DESK.get(), ExpeditionDeskBlockEntity::serverTick);
    }
}
