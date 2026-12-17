package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.HarborShopBlockEntity;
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

// 艾拉的柜台。玻璃展柜、收银机、三件台上礼盒和后置短篷共用一个驻守锚点。
public final class HarborShopBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborShopBlock> CODEC = simpleCodec(HarborShopBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            Shapes4Way.boxPx(0.5, 0, 0.75, 15.5, 6.75, 15.25),
            Shapes4Way.boxPx(0, 6.75, 0.4, 16, 8.25, 15.75),
            Shapes4Way.boxPx(9.65, 8.25, 1.25, 15, 10, 5.9),
            Shapes4Way.boxPx(10.1, 10, 3.7, 14.5, 11.45, 5.4),
            Shapes4Way.boxPx(1.65, 8.25, 1.55, 6.65, 10.55, 5.9),
            Shapes4Way.boxPx(1.5, 8.25, 8.7, 14.5, 9.55, 15),
            Shapes4Way.boxPx(2.6, 9.55, 9.05, 7.5, 11.9, 13.45),
            Shapes4Way.boxPx(8.5, 9.55, 9.05, 13.5, 12.25, 13.45),
            Shapes4Way.boxPx(0.35, 8.25, 13.1, 1.5, 15.95, 14.3),
            Shapes4Way.boxPx(14.5, 8.25, 13.1, 15.65, 15.95, 14.3),
            Shapes4Way.boxPx(0, 12.69, 8.95, 16, 13.76, 9.6),
            Shapes4Way.boxPx(0, 13.24, 9.6, 16, 14.18, 11),
            Shapes4Way.boxPx(0, 13.86, 11, 16, 14.94, 12.75),
            Shapes4Way.boxPx(0, 14.6, 12.75, 16, 15.95, 14.79)
    ));

    public HarborShopBlock(Properties properties) {
        super(properties);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.SHOP;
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
        return new HarborShopBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.HARBOR_SHOP.get(), HarborShopBlockEntity::serverTick);
    }
}
