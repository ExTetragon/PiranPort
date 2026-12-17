package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// 船坞方块只提供模型轮廓，交互与拆除沿用制造设施基类。
public final class ShipyardBlock extends ManufacturingBlock {
    // 底座与台面共用一套轮廓。上方按托架、船体和烟囱分段，留出台面前沿与船身两侧。
    private static final VoxelShape NORTH = Shapes.or(
            box(0.1, 0, 0.5, 3.5, 0.75, 4),
            box(12.5, 0, 0.5, 15.9, 0.75, 4),
            box(0.1, 0, 11.6, 3.5, 0.75, 15.5),
            box(12.5, 0, 11.6, 15.9, 0.75, 15.5),
            box(0.1, 0.75, 0.5, 15.9, 7.2, 15.5),
            box(3.5, 7.2, 4.75, 12.5, 9.45, 9.25),
            box(0.4, 9.45, 4.75, 14.25, 11.6, 9.25),
            box(3.5, 11.6, 4.75, 12.5, 13, 9.25),
            box(3.5, 13, 4.75, 6.5, 14, 9.25),
            box(6.9, 13, 6, 8.6, 15.45, 8),
            box(9.6, 13, 6, 11.4, 15.45, 8),
            box(4.6, 14, 6, 6.5, 15.72, 8),
            box(0.1, 7.2, 11.6, 15.9, 8.65, 15.5)).optimize();

    public ShipyardBlock(Properties properties) { super(properties, NORTH); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ShipyardBlock::new); }
    @Override protected BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType() { return ModBlockEntities.SHIPYARD.get(); }
}
