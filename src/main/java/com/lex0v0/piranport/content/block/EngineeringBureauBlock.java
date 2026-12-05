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

// 夕张工程局工作台：首席技师「夕张」的唯一入驻与传召锚点方块（1:1 精密舾装整备台 + 后置工业蓝穿孔工具背板）。
public final class EngineeringBureauBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<EngineeringBureauBlock> CODEC = simpleCodec(EngineeringBureauBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            Shapes4Way.boxPx(1, 0, 2, 15, 12, 15),   // 双腿工业整备台主体
            Shapes4Way.boxPx(1, 12, 12, 15, 16, 15)  // 后置工业蓝穿孔工具背板
    ));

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
