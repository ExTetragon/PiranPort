package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.HarborShopBlockEntity;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 港区商店方块（0.3.7 由港务联络台纯化更名）：商铺掌柜「艾拉」唯一驻守锚点，专注多币种商店兑换。
public final class HarborShopBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<HarborShopBlock> CODEC = simpleCodec(HarborShopBlock::new);
    private static final VoxelShape SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 14.0D, 16.0D);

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
    protected VoxelShape anchorShape() {
        return SHAPE;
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
