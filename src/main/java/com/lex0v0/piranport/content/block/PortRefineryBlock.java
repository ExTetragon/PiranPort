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
            box(0.35, 0, 0.75, 15.65, 1.9, 15.25),
            box(0.4, 1.9, 1, 15.6, 4.1, 15),
            box(0.4, 4.1, 7.8, 15.6, 8.25, 15),
            box(0.4, 4.1, 1, 1.4, 8.25, 7.8),
            box(14.6, 4.1, 1, 15.6, 8.25, 7.8),
            box(3.4, 5.1, 1, 12.6, 6.2, 4.4),
            box(5.75, 6.2, 1, 10.25, 8.25, 4.4),
            box(0, 8.25, 1, 16, 9.25, 15.5),
            // 左侧料斗逐级放宽，右侧仪表板随坡度抬升，信号灯单独留轮廓。
            box(7.55, 9.25, 3.35, 14.05, 10.5, 13.35),
            box(6.9, 10.5, 2.5, 14.85, 11.7, 14.15),
            box(6.25, 11.7, 1.35, 15.5, 14.4, 15.1),
            box(0.45, 9.25, 3.4, 5.5, 10.2, 14.45),
            box(0.25, 9.55, 2.25, 5.6, 10.7, 4.5),
            box(0.25, 10.2, 4.5, 5.6, 11.65, 7),
            box(0.25, 10.2, 7, 5.6, 12.65, 10),
            box(0.55, 10.2, 10, 5.45, 12, 12),
            box(2.35, 10.2, 12.2, 3.55, 13.8, 13.5),
            box(2, 13.8, 12, 3.9, 15.5, 13.8)).optimize();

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
            // 料斗中心偏离中轴，烟气随设备朝向转动。
            var towardHopper = state.getValue(FACING).getClockWise();
            level.addParticle(ParticleTypes.SMOKE,
                    pos.getX() + 0.5D + towardHopper.getStepX() * 0.18D, pos.getY() + 0.92D,
                    pos.getZ() + 0.5D + towardHopper.getStepZ() * 0.18D,
                    0.0D, 0.03D, 0.0D);
        }
    }
}
