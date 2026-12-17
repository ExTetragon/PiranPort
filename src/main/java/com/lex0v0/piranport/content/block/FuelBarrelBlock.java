package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.item.FuelBarrelItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModFluids;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.Nullable;

// 处理燃料桶的放置、交互、连接更新和采集结算。
public class FuelBarrelBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private static final VoxelShape UPRIGHT = OctagonalShape.barrel(Direction.Axis.Y);
    private static final VoxelShape ALONG_X = OctagonalShape.barrel(Direction.Axis.X);
    private static final VoxelShape ALONG_Z = OctagonalShape.barrel(Direction.Axis.Z);

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(AXIS)) {
            case X -> ALONG_X;
            case Y -> UPRIGHT;
            case Z -> ALONG_Z;
        };
    }

    // 连接外观按轴向空间顺序划分，与先放置的主桶身份无关。
    public enum Part implements StringRepresentable {
        SINGLE, LOWER, UPPER;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public FuelBarrelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Y).setValue(PART, Part.SINGLE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(FuelBarrelBlock::new); }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS, PART); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = context.isSecondaryUseActive()
                ? context.getNearestLookingDirection().getAxis()
                : context.getClickedFace().getAxis();
        return defaultBlockState().setValue(AXIS, axis);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FuelBarrelBlockEntity(pos, state); }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        // 流体已在物品消耗前恢复，此处记录放置策略并建立连接。
        if (level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel) barrel.initializePlacement();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        // 切轴前结算旧配对，再按新轴重连。
        if (stack.is(ItemTags.AXES)) {
            if (!level.isClientSide) {
                barrel.detachForAxisChange();
                Direction.Axis next = switch (state.getValue(AXIS)) {
                    case Y -> Direction.Axis.X;
                    case X -> Direction.Axis.Z;
                    case Z -> Direction.Axis.Y;
                };
                level.setBlock(pos, state.setValue(AXIS, next), Block.UPDATE_ALL);
                barrel.refreshConnection();
                ModLog.machine(ModLog.Event.AXIS, barrel, "from", state.getValue(AXIS), "to", next);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // 携带桶仍走放置，避免物品流体能力吞掉原有连接放置操作。
        if (stack.getItem() instanceof FuelBarrelItem) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        // 任何模式下手持飞机均不允许直接右键燃料桶加油或抽油。
        if (EquipmentRules.isAircraft(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (FluidUtil.getFluidHandler(stack).isPresent()) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            var handler = barrel.getFluidHandler(hit.getDirection());
            int before = handler.getFluidInTank(0).getAmount();
            boolean success;
            if (RiggingCoreRules.isCore(stack)) {
                // 沿用 FluidUtil 原顺序（优先给手持核心加油，失败再倒入桶），并直接写回以支持创造模式。
                var result = FluidUtil.tryFillContainer(stack, handler, Integer.MAX_VALUE, player, true);
                if (!result.isSuccess()) result = FluidUtil.tryEmptyContainer(stack, handler, Integer.MAX_VALUE, player, true);
                success = result.isSuccess();
                if (success) player.setItemInHand(hand, result.getResult());
            } else {
                success = FluidUtil.interactWithFluidHandler(player, hand, handler);
            }
            if (success) ModLog.machine(ModLog.Event.TRANSFER, barrel, "delta", handler.getFluidInTank(0).getAmount() - before);
            return success ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    // 主手空手右键装有本模组燃油的燃料桶方块时，直接向当前已穿戴的有效舰装核心单向注油（常态/变身态均可用，无需脱核心）。
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel)) return InteractionResult.PASS;
        if (level.isClientSide) {
            FluidStack display = barrel.getDisplayFluid();
            if (display.isEmpty() || !display.is(ModFluids.FUEL_OIL.get())) return InteractionResult.PASS;
            var summary = com.lex0v0.piranport.client.ClientRiggingCache.self();
            if (!summary.hasCore() || summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID) {
                return InteractionResult.PASS;
            }
            return InteractionResult.SUCCESS;
        }
        var handler = barrel.getFluidHandler(hit.getDirection());
        FluidStack inTank = handler.getFluidInTank(0);
        if (inTank.isEmpty() || !inTank.is(ModFluids.FUEL_OIL.get())) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer serverPlayer) || !PlayerRiggingRules.hasValidEquippedCore(serverPlayer)) {
            return InteractionResult.PASS;
        }
        int canFill = PlayerRiggingRules.fillFuel(serverPlayer, inTank.copy(), FluidAction.SIMULATE, false);
        if (canFill <= 0) {
            serverPlayer.displayClientMessage(Component.translatable("message.piranport.fuel_barrel.core_full"), true);
            return InteractionResult.CONSUME;
        }
        FluidStack drained = handler.drain(inTank.copyWithAmount(canFill), FluidAction.EXECUTE);
        if (drained.isEmpty()) return InteractionResult.PASS;
        int filled = PlayerRiggingRules.fillFuel(serverPlayer, drained.copy(), FluidAction.EXECUTE, true);
        if (filled < drained.getAmount()) {
            handler.fill(drained.copyWithAmount(drained.getAmount() - filled), FluidAction.EXECUTE);
        }
        if (filled <= 0) return InteractionResult.PASS;
        RiggingTransformRules.applyFlammableIfInCombat(serverPlayer);
        var summary = PlayerRiggingRules.selfSummary(serverPlayer);
        serverPlayer.displayClientMessage(Component.translatable("message.piranport.fuel_barrel.refueled",
                filled, summary.fuelAmount(), summary.fuelCapacity()), true);
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.7F, 1.0F);
        ModLog.machine(ModLog.Event.TRANSFER, barrel, "delta", -filled);
        return InteractionResult.CONSUME;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel ? barrel.getComparatorOutput() : 0;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel) {
            barrel.prepareForPlayerRemoval();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel) {
            if (!state.is(newState.getBlock())) barrel.disconnect();
            else if (state.getValue(AXIS) != newState.getValue(AXIS)) barrel.detachForAxisChange();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean movedByPiston) {
        if (!level.isClientSide) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof FuelBarrelBlockEntity barrel) barrel.refreshConnection();
    }
}
