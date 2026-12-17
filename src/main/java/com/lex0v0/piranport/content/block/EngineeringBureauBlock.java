package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.EngineeringBureauBlockEntity;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 工程局制图台：首席技师「夕张」的入驻与传召锚点。
public final class EngineeringBureauBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<EngineeringBureauBlock> CODEC = simpleCodec(EngineeringBureauBlock::new);
    // 支腿、图纸卷和抽屉分别占位，侧视时可穿过斜腿之间的空隙。
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            trestle(1), trestle(13.5),
            Shapes4Way.boxPx(2.5, 2, 3, 13.5, 2.85, 13),
            Shapes4Way.boxPx(5.1, 2.85, 2.15, 7.4, 5.05, 12.5),
            Shapes4Way.boxPx(8.6, 2.85, 2.15, 10.9, 5.05, 12.5),
            Shapes4Way.boxPx(2.5, 5.6, 10, 13.5, 6.7, 11.2),
            Shapes4Way.boxPx(2.5, 5.85, 2.25, 13.5, 7.85, 8.5),
            Shapes4Way.boxPx(0, 7.85, 2, 16, 9.5, 5),
            Shapes4Way.boxPx(0, 9, 5, 16, 10.75, 8),
            Shapes4Way.boxPx(0, 10, 8, 16, 12, 11),
            Shapes4Way.boxPx(0, 11.25, 11, 16, 13.5, 14.25),
            Shapes4Way.boxPx(1, 13.5, 11.1, 15, 15.15, 13.55)
    ));

    private static VoxelShape trestle(double x) {
        return Shapes.or(
                legPair(x, 0, 1.4, 2.6, 4.8),
                legPair(x, 1.4, 3.6, 3.35, 5.5),
                legPair(x, 3.6, 6, 4.3, 6.45),
                legPair(x, 6, 8.85, 5.4, 7.55),
                Shapes4Way.boxPx(x - 0.25, 8.85, 5.75, x + 1.75, 10, 10.25));
    }

    private static VoxelShape legPair(double x, double bottom, double top, double front, double back) {
        return Shapes.or(Shapes4Way.boxPx(x, bottom, front, x + 1.5, top, back),
                Shapes4Way.boxPx(x, bottom, 16 - back, x + 1.5, top, 16 - front));
    }

    public EngineeringBureauBlock(Properties properties) {
        super(properties);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ENGINEERING;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape anchorShape(BlockState state) {
        return SHAPES.getOrDefault(state.getValue(FACING), SHAPES.get(Direction.NORTH));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EngineeringBureauBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.ENGINEERING_BUREAU.get(), EngineeringBureauBlockEntity::serverTick);
    }
}
