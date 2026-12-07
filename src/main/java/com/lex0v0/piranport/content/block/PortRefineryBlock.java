package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public final class PortRefineryBlock extends AbstractPackableHarborBlock<PortRefineryBlockEntity> {
    private static final VoxelShape NORTH = Shapes.or(
            box(0, 0, 0, 16, 6, 16),
            box(1, 6, 1, 15, 15, 15)).optimize();

    public PortRefineryBlock(Properties properties) {
        super(properties, NORTH, PortRefineryBlockEntity.class);
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(PortRefineryBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PortRefineryBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.PORT_REFINERY.get(), PortRefineryBlockEntity::serverTick);
    }

    @Override protected void restoreOnPlace(PortRefineryBlockEntity be, ItemStack stack, HolderLookup.Provider reg) {
        be.restoreFromItemStack(stack, reg);
    }
    @Override protected void syncToPlayer(ServerPlayer sp, PortRefineryBlockEntity be) { ExpeditionNetworking.syncPortRefineryTo(sp, be); }
    @Override protected int comparatorOutput(PortRefineryBlockEntity be) { return be.comparatorOutput(); }
    @Override protected void prepareHarvest(PortRefineryBlockEntity be, boolean pack) { be.prepareHarvest(pack); }
    @Override protected boolean isHarvestDrop(PortRefineryBlockEntity be) { return be.harvestDrop(); }
    @Override protected DataComponentType<?> storageComponent() { return ModDataComponents.PORT_REFINERY_STORAGE.get(); }
    @Override protected void dropContentsOnNonHarvest(PortRefineryBlockEntity be, Level level, BlockPos pos) {
        be.dropAllContents(level, pos);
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
