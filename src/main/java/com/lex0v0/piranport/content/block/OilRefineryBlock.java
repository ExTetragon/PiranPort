package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 原油精炼釜方块：1×1 工业蒸馏塔，lit 态发光 9 并冒少量烟雾，支持油桶/铁桶直接交互与比较器读数。
public final class OilRefineryBlock extends AbstractPackableHarborBlock<OilRefineryBlockEntity> {
    private static final VoxelShape NORTH = Shapes.or(
            box(0, 0, 0, 16, 5, 16),
            box(8, 5, 5.5, 15, 14, 12.5),
            box(1, 5, 4, 7.5, 11.5, 10.5),
            box(4.5, 5, 1, 11.5, 8.25, 4.25),
            box(4.75, 8.25, 2, 8.5, 11.25, 4),
            box(1, 5, 11, 3.5, 10, 14.75),
            box(5.5, 5, 12.25, 10.5, 10.75, 14.75),
            box(3, 11.5, 7.25, 5.25, 14.25, 9.25),
            box(3, 14, 7.25, 12.5, 16, 9.25)).optimize();

    public OilRefineryBlock(Properties properties) {
        super(properties, NORTH, OilRefineryBlockEntity.class);
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(OilRefineryBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new OilRefineryBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.OIL_REFINERY.get(), OilRefineryBlockEntity::serverTick);
    }

    @Override protected void syncToPlayer(ServerPlayer sp, OilRefineryBlockEntity be) { ExpeditionNetworking.syncOilRefineryTo(sp, be); }
    @Override protected int comparatorOutput(OilRefineryBlockEntity be) { return be.comparatorOutput(); }
    @Override protected void prepareHarvest(OilRefineryBlockEntity be, boolean pack) { be.prepareHarvest(pack); }
    @Override protected boolean isHarvestDrop(OilRefineryBlockEntity be) { return be.harvestDrop(); }
    @Override protected DataComponentType<?> storageComponent() { return ModDataComponents.OIL_REFINERY_STORAGE.get(); }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT) && random.nextInt(4) == 0) {
            level.addParticle(ParticleTypes.SMOKE,
                    pos.getX() + 0.5D + (random.nextDouble() - 0.5D) * 0.25D,
                    pos.getY() + 1.05D,
                    pos.getZ() + 0.5D + (random.nextDouble() - 0.5D) * 0.25D,
                    0.0D, 0.04D, 0.0D);
        }
    }
}
