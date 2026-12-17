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

// 胜利号的航海课讲台。黑板向后倾斜 22.5°，按高度分段近似，保留板前的空气。
public final class HarborAcademyBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborAcademyBlock> CODEC = simpleCodec(HarborAcademyBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            // 底脚、书柜和台面
            Shapes4Way.boxPx(0.75, 0, 1.25, 3.25, 1, 3.75),
            Shapes4Way.boxPx(12.75, 0, 1.25, 15.25, 1, 3.75),
            Shapes4Way.boxPx(0.75, 0, 12.25, 3.25, 1, 14.75),
            Shapes4Way.boxPx(12.75, 0, 12.25, 15.25, 1, 14.75),
            Shapes4Way.boxPx(0.5, 1, 1, 15.5, 2.25, 15),
            Shapes4Way.boxPx(1, 2.25, 1.75, 15, 6.5, 14.25),
            Shapes4Way.boxPx(0.25, 6.5, 0.5, 15.75, 8, 15.5),
            // 书本、墨水瓶和羽毛笔
            Shapes4Way.boxPx(4, 8, 1.5, 11.5, 8.88, 6.75),
            Shapes4Way.boxPx(11.65, 8, 2.38, 15.45, 11.09, 7),
            Shapes4Way.boxPx(1, 8, 4.5, 3.5, 10.18, 7.1),
            Shapes4Way.boxPx(1.3, 10.18, 5.55, 2.5, 12.2, 6.1),
            Shapes4Way.boxPx(0.22, 12.2, 5.55, 1.95, 14.45, 6.1),
            // 板槽、斜板和支脚
            Shapes4Way.boxPx(1, 8.25, 8.75, 15, 9.5, 11.25),
            Shapes4Way.boxPx(1, 9.5, 10.1, 15, 11, 12.1),
            Shapes4Way.boxPx(1, 11, 10.85, 15, 12.5, 12.85),
            Shapes4Way.boxPx(1, 12.5, 11.5, 15, 14, 13.45),
            Shapes4Way.boxPx(1, 14, 12.05, 15, 15.18, 13.75),
            Shapes4Way.boxPx(1.86, 8, 10.05, 2.96, 10.2, 14.7),
            Shapes4Way.boxPx(13.04, 8, 10.05, 14.14, 10.2, 14.7)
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
