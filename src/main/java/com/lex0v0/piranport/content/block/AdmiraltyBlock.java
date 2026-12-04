package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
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

// 提督府方块：25×25×25（±12 格）港区中枢、秘书舰身份投影锚点、日常/周常委托与调查简报总控。
public final class AdmiraltyBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<AdmiraltyBlock> CODEC = simpleCodec(AdmiraltyBlock::new);
    private static final VoxelShape SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 15.0D, 16.0D);

    public AdmiraltyBlock(Properties properties) {
        super(properties);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ADMIRALTY;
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
        return new AdmiraltyBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.ADMIRALTY.get(), AdmiraltyBlockEntity::serverTick);
    }
}
