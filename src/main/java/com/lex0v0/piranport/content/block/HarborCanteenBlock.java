package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity;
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

// 港区双锅料理台。甜点柜和锅具分别取形，料理台上方留出空隙。
public final class HarborCanteenBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborCanteenBlock> CODEC = simpleCodec(HarborCanteenBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            // 底脚、蓝白柜体和钢台面
            Shapes4Way.boxPx(0.75, 0, 1.25, 3.25, 1, 3.75),
            Shapes4Way.boxPx(12.75, 0, 1.25, 15.25, 1, 3.75),
            Shapes4Way.boxPx(0.75, 0, 12.25, 3.25, 1, 14.75),
            Shapes4Way.boxPx(12.75, 0, 12.25, 15.25, 1, 14.75),
            Shapes4Way.boxPx(0.5, 1, 1.25, 15.5, 1.75, 14.75),
            Shapes4Way.boxPx(0.75, 1.75, 1.4, 15.25, 6.25, 14.6),
            Shapes4Way.boxPx(0, 6.25, 0.5, 16, 7.5, 15.5),
            // 甜点柜、灶台与双锅
            Shapes4Way.boxPx(8.06, 7.5, 1, 15.54, 12.24, 11.32),
            Shapes4Way.boxPx(0.65, 7.5, 1.35, 7.68, 8.1, 12.88),
            Shapes4Way.boxPx(1.73, 8.1, 2.08, 6.67, 11.77, 7.02),
            Shapes4Way.boxPx(0.69, 10, 3.89, 7.71, 10.68, 5.21),
            Shapes4Way.boxPx(3.47, 11.77, 4.03, 4.93, 12.46, 5.07),
            Shapes4Way.boxPx(1.95, 8.1, 8.08, 6.45, 10.7, 12.58),
            // 背墙、烟罩与菜单
            Shapes4Way.boxPx(0.7, 7.5, 13.3, 15.3, 13.2, 15.05),
            Shapes4Way.boxPx(0.35, 13.2, 8.96, 15.65, 15.62, 15.35),
            Shapes4Way.boxPx(0.89, 15.62, 9.29, 15.11, 16, 15.07),
            Shapes4Way.boxPx(0.8, 12.66, 8.05, 15.2, 15.86, 8.96)
    ));

    public HarborCanteenBlock(Properties properties) {
        super(properties);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.CANTEEN;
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
        return new HarborCanteenBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.HARBOR_CANTEEN.get(), HarborCanteenBlockEntity::serverTick);
    }
}
