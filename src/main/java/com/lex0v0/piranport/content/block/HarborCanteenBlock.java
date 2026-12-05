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

// 港区餐厅方块：五菜系舰娘主厨一体化料理台（1:1 舰R 餐厅 R1：蓝白斜菱格吧台 + 大小双耳不锈钢高汤锅 + 迷你 cutout 玻璃餐品柜 + 厨具背墙与悬挑抽油烟罩墨绿菜单牌）。
public final class HarborCanteenBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborCanteenBlock> CODEC = simpleCodec(HarborCanteenBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            Shapes4Way.boxPx(1, 0, 2, 15, 9, 15),   // 蓝白斜菱格吧台与不锈钢台面
            Shapes4Way.boxPx(1, 9, 2, 15, 13, 15),  // 大小双银高汤锅、迷你玻璃餐品柜与后背厨具壁
            Shapes4Way.boxPx(1, 13, 7, 15, 16, 15)  // 不锈钢悬挑抽油烟罩与红木墨绿黑板菜单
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
