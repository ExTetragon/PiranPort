package com.lex0v0.piranport.block;

import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// 船坞方块只提供模型轮廓，交互与拆除沿用制造设施基类。
public final class ShipyardBlock extends ManufacturingBlock {
    // 与发行模型的元素一一对应；四向缓存由资源回归检查同步。
    private static final VoxelShape NORTH = Shapes.or(
                box(0, 0, 0, 16, 1.5, 16),
                box(2, 1.5, 0, 14, 2, 14),
                box(0, 1.5, 0, 2, 5.5, 16),
                box(14, 1.5, 0, 16, 5.5, 16),
                box(2, 1.5, 14, 14, 5, 16),
                box(0, 5.5, 0, 2, 6, 16),
                box(0.5, 6, 1, 1, 6.25, 13),
                box(14, 5.5, 0, 16, 6, 16),
                box(14.5, 6, 1, 15, 6.25, 13),
                box(2, 1.5, 0, 14, 2, 0.5),
                box(4, 2, 1.5, 4.5, 2.25, 13.5),
                box(11, 2, 1.5, 11.5, 2.25, 13.5),
                box(5, 2.25, 4.5, 11, 3.1, 5.5),
                box(5, 2.25, 9.5, 11, 3.1, 10.5),
                box(5.6, 3.0, 2.325, 10.4, 4.12, 12.675),
                box(3.8, 3.84, 4.625, 12.2, 5.52, 12.675),
                box(4.7, 3.84, 2.325, 11.3, 5.52, 4.625),
                box(5.9, 4.12, 1.175, 10.1, 5.52, 2.325),
                box(4.7, 3.84, 12.675, 11.3, 5.52, 13.825),
                box(3.2, 5.52, 4.625, 12.8, 6.92, 12.675),
                box(4.4, 5.52, 2.325, 11.6, 6.92, 4.625),
                box(5.6, 5.52, 1.175, 10.4, 6.92, 2.325),
                box(4.1, 5.52, 12.675, 11.9, 6.92, 13.825),
                box(3.8, 6.92, 4.625, 12.2, 7.2, 12.675),
                box(5.0, 6.92, 2.325, 11.0, 7.2, 4.625),
                box(6.2, 6.92, 1.463, 9.8, 7.2, 2.325),
                box(3.2, 6.92, 4.625, 3.8, 7.48, 12.675),
                box(12.2, 6.92, 4.625, 12.8, 7.48, 12.675),
                box(5.9, 7.2, 8.075, 10.1, 8.32, 10.95),
                box(6.5, 8.32, 8.65, 9.5, 9.44, 10.375),
                box(6.2, 9.44, 8.363, 9.8, 9.72, 10.662),
                box(4.4, 7.2, 11.525, 5.0, 8.32, 12.1),
                box(11.0, 7.2, 11.525, 11.6, 8.32, 12.1),
                box(4.4, 8.04, 11.525, 11.6, 8.32, 12.1),
                box(0.75, 6, 11.25, 3, 6.5, 14),
                box(1, 6.5, 11.5, 3, 13.75, 13.5),
                box(1, 6.5, 11.25, 1.5, 13.75, 11.5),
                box(13, 6, 11.25, 15.25, 6.5, 14),
                box(13, 6.5, 11.5, 15, 13.75, 13.5),
                box(13, 6.5, 11.25, 13.5, 13.75, 11.5),
                box(1, 13.75, 11.25, 15, 15.25, 13.75),
                box(2.5, 13.25, 12, 13.5, 13.75, 13),
                box(8.5, 12.5, 11.75, 10.5, 13.25, 13.25),
                box(9.375, 9.75, 12.375, 9.625, 12.5, 12.625),
                box(9.125, 9.25, 12.25, 9.875, 9.75, 12.75),
                box(0.25, 6, 5, 2.25, 6.5, 7),
                box(0.5, 6.5, 5.25, 2, 14.25, 6.75),
                box(0.25, 14.25, 5, 2.25, 15.5, 7),
                box(2.25, 14.25, 5.25, 7.5, 15.25, 6.75),
                box(6, 13.75, 5.5, 7.25, 14.25, 6.5),
                box(6.5, 9, 5.875, 6.75, 13.75, 6.125),
                box(6.25, 8.5, 5.75, 6.75, 9, 6.25),
                box(6.75, 8.5, 5.75, 7.25, 8.75, 6.25),
                box(14, 6, 0.5, 16, 8.5, 3),
                box(14.25, 6.75, 0.35, 15.75, 8, 0.5),
                box(14.75, 3, 13.5, 15.75, 5.5, 15)).optimize();

    public ShipyardBlock(Properties properties) { super(properties, NORTH); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ShipyardBlock::new); }
    @Override protected BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType() { return ModBlockEntities.SHIPYARD.get(); }
}
