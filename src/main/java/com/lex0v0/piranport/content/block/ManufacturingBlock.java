package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidUtil;

// 船坞与开发工厂负责打开菜单、世界加取油及拆除前取消任务。
public abstract class ManufacturingBlock extends FacingMachineBlock {
    protected ManufacturingBlock(Properties properties, VoxelShape north) { super(properties, north); }

    protected abstract BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType();

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return blockEntityType().create(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != blockEntityType() ? null
                : (tickLevel, pos, tickState, entity) -> ManufacturingBlockEntity.tick(tickLevel, pos, tickState, (ManufacturingBlockEntity<?, ?>) entity);
    }

    private void open(Level level, BlockPos pos, Player player) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof ManufacturingBlockEntity<?, ?> machine)
            server.openMenu(machine, buffer -> { buffer.writeBlockPos(pos); buffer.writeNbt(machine.remembered().save()); });
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) open(level, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!FluidUtil.getFluidHandler(stack).isPresent()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ManufacturingBlockEntity<?, ?> machine) {
            boolean inject = machine.fuel().getAmount() < machine.fuelCapacity();
            var result = machine.transferContainer(stack, inject, player, inject && player.isShiftKeyDown());
            if (result.isSuccess()) player.setItemInHand(hand, result.getResult());
            else open(level, pos, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ManufacturingBlockEntity<?, ?> machine) {
            // 无法采集时战利品表不执行，缓存须按创造拆除散落，避免整机内容丢失。
            if (player.isCreative() || !state.canHarvestBlock(level, pos, player)) machine.destroyCreative();
            else machine.cancelCurrent(player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ManufacturingBlockEntity<?, ?> machine) {
            var entity = params.getOptionalParameter(LootContextParams.THIS_ENTITY);
            machine.cancelCurrent(entity instanceof Player player ? player : null);
        }
        return super.getDrops(state, params);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof ManufacturingBlockEntity<?, ?> machine) machine.cancelCurrent(null);
        super.onRemove(state, level, pos, next, moved);
    }
}
