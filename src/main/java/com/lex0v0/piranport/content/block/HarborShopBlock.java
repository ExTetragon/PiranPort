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

// 港区商店方块：商铺掌柜「艾拉」唯一驻守锚点（1:1 商店 S1 海港条纹雨篷精品柜台：前倾 -22.5° 蓝白金穗遮阳篷 + cutout 透明玻璃珍品展柜 + 复古黄铜收银机）。
public final class HarborShopBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborShopBlock> CODEC = simpleCodec(HarborShopBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
            Shapes4Way.boxPx(1, 0, 2, 15, 8, 15),   // 洁白漆海军蓝柜台主箱与红柚木台面
            Shapes4Way.boxPx(1, 8, 1, 15, 11, 15),  // 透明玻璃珍品展柜、黄铜收银机与后立柱
            Shapes4Way.boxPx(0, 11, 6, 16, 16, 15)  // 前倾 -22.5° 蓝白条纹海港遮阳篷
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
