package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;

public final class PortRefineryBlock extends FacingMachineBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final VoxelShape NORTH = Shapes.or(
            box(0, 0, 0, 16, 6, 16),
            box(1, 6, 1, 15, 15, 15)).optimize();

    public PortRefineryBlock(Properties properties) {
        super(properties, NORTH);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT);
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(PortRefineryBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PortRefineryBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.PORT_REFINERY.get(), PortRefineryBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level instanceof ServerLevel sl
                && sl.getBlockEntity(pos) instanceof PortRefineryBlockEntity be) {
            be.restoreFromItemStack(stack, sl.registryAccess());
            if (sl.dimension() == Level.OVERWORLD) {
                var placerUuid = (placer instanceof ServerPlayer sp && !(sp instanceof FakePlayer)) ? sp.getUUID() : null;
                be.setBoundHarborId(HarborRegistrySavedData.get(sl).resolveHarborForPlacement(pos, placerUuid));
            }
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.isEmpty() && FluidUtil.getFluidHandler(stack).isPresent()) {
            if (!level.isClientSide && FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection())) {
                return ItemInteractionResult.CONSUME;
            }
            return level.isClientSide ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp
                && level.getBlockEntity(pos) instanceof PortRefineryBlockEntity be) {
            sp.openMenu(be, buf -> buf.writeBlockPos(pos));
            ExpeditionNetworking.syncPortRefineryTo(sp, be);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PortRefineryBlockEntity be ? be.comparatorOutput() : 0;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PortRefineryBlockEntity be) {
            be.prepareHarvest(!player.isCreative() && state.canHarvestBlock(level, pos, player));
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PortRefineryBlockEntity be && !be.harvestDrop()) {
            for (ItemStack drop : drops) drop.remove(ModDataComponents.PORT_REFINERY_STORAGE.get());
        }
        return drops;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof PortRefineryBlockEntity be && !be.harvestDrop()) {
            be.dropAllContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT) && random.nextInt(5) == 0) {
            level.addParticle(ParticleTypes.SMOKE,
                    pos.getX() + 0.72D, pos.getY() + 1.02D, pos.getZ() + 0.5D,
                    0.0D, 0.03D, 0.0D);
        }
    }
}
