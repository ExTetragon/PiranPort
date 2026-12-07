package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.harbor.HarborBoundMachine;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;

// 可打包港区设施共享基类（1×1 带 LIT 状态）及静态交互工具（复用于 1×2 远征调度台）。
public abstract class AbstractPackableHarborBlock<BE extends BlockEntity & HarborBoundMachine & MenuProvider>
        extends FacingMachineBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private final Class<BE> blockEntityClass;

    protected AbstractPackableHarborBlock(Properties properties, VoxelShape north, Class<BE> blockEntityClass) {
        super(properties, north);
        this.blockEntityClass = blockEntityClass;
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, false));
    }

    public static void bindOverworldHarbor(ServerLevel sl, BlockPos pos, @Nullable LivingEntity placer,
                                           HarborBoundMachine machine) {
        if (sl.dimension() != Level.OVERWORLD) return;
        var placerUuid = (placer instanceof ServerPlayer sp && !(sp instanceof FakePlayer)) ? sp.getUUID() : null;
        machine.setBoundHarborId(HarborRegistrySavedData.get(sl).resolveHarborForPlacement(pos, placerUuid));
    }

    public static ItemInteractionResult tryFluidInteract(ItemStack stack, Level level, BlockPos anchor,
                                                         Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.isEmpty() && FluidUtil.getFluidHandler(stack).isPresent()) {
            if (!level.isClientSide && FluidUtil.interactWithFluidHandler(player, hand, level, anchor, hit.getDirection())) {
                return ItemInteractionResult.CONSUME;
            }
            return level.isClientSide ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    public static <T extends BlockEntity & MenuProvider> InteractionResult openAndSync(
            Level level, BlockPos anchor, Player player, Class<T> beClass, BiConsumer<ServerPlayer, T> syncFn) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            BlockEntity raw = level.getBlockEntity(anchor);
            if (beClass.isInstance(raw)) {
                T be = beClass.cast(raw);
                sp.openMenu(be, buf -> buf.writeBlockPos(anchor));
                syncFn.accept(sp, be);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static <T extends BlockEntity> List<ItemStack> stripStorageIfNotHarvest(
            List<ItemStack> drops, LootParams.Builder params, Class<T> beClass,
            Predicate<T> isHarvest, DataComponentType<?> storageComponent) {
        BlockEntity raw = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (beClass.isInstance(raw) && !isHarvest.test(beClass.cast(raw))) {
            for (ItemStack drop : drops) drop.remove(storageComponent);
        }
        return drops;
    }

    protected void restoreOnPlace(BE be, ItemStack stack, HolderLookup.Provider registries) {}
    protected abstract void syncToPlayer(ServerPlayer player, BE be);
    protected abstract int comparatorOutput(BE be);
    protected abstract void prepareHarvest(BE be, boolean pack);
    protected abstract boolean isHarvestDrop(BE be);
    protected abstract DataComponentType<?> storageComponent();
    protected void dropContentsOnNonHarvest(BE be, Level level, BlockPos pos) {}

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level instanceof ServerLevel sl) {
            BlockEntity raw = sl.getBlockEntity(pos);
            if (blockEntityClass.isInstance(raw)) {
                BE be = blockEntityClass.cast(raw);
                restoreOnPlace(be, stack, sl.registryAccess());
                bindOverworldHarbor(sl, pos, placer, be);
            }
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return tryFluidInteract(stack, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return openAndSync(level, pos, player, blockEntityClass, this::syncToPlayer);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        BlockEntity raw = level.getBlockEntity(pos);
        return blockEntityClass.isInstance(raw) ? comparatorOutput(blockEntityClass.cast(raw)) : 0;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockEntity raw = level.getBlockEntity(pos);
            if (blockEntityClass.isInstance(raw)) {
                prepareHarvest(blockEntityClass.cast(raw), !player.isCreative() && state.canHarvestBlock(level, pos, player));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return stripStorageIfNotHarvest(super.getDrops(state, params), params, blockEntityClass, this::isHarvestDrop, storageComponent());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            BlockEntity raw = level.getBlockEntity(pos);
            if (blockEntityClass.isInstance(raw)) {
                BE be = blockEntityClass.cast(raw);
                if (!isHarvestDrop(be)) dropContentsOnNonHarvest(be, level, pos);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
