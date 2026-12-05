package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.HarborAcademyBlockEntity;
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

// 港区学院方块：教官「胜利号」唯一驻守锚点（1:1 深海军蓝暖木阶梯讲台 + 单轴 22.5° 倾斜海战战术沙盘）。
public final class HarborAcademyBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborAcademyBlock> CODEC = simpleCodec(HarborAcademyBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            Shapes4Way.boxPx(1, 0, 2, 15, 11, 15),   // 阶梯式讲台底座与黄铜锚徽
            Shapes4Way.boxPx(1, 11, 3, 15, 15, 14)   // 22.5° 倾斜海战战术沙盘与书册
    ));

    public HarborAcademyBlock(Properties properties) {
        super(properties);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ACADEMY;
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
        return new HarborAcademyBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.HARBOR_ACADEMY.get(), HarborAcademyBlockEntity::serverTick);
    }
}
