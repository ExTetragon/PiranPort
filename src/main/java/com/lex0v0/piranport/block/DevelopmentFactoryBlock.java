package com.lex0v0.piranport.block;

import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// 开发工厂方块只提供模型轮廓，交互与拆除沿用制造设施基类。
public final class DevelopmentFactoryBlock extends ManufacturingBlock {
    // 与发行模型的36个元素对应，开放工位不使用整格碰撞。
    private static final VoxelShape NORTH = Shapes.or(
                box(0, 0, 0, 16, 1, 16),
                box(0.75, 1, 0.75, 15.25, 5.75, 15.25),
                box(0.5, 5.75, 0.5, 15.5, 6.75, 15.5),
                box(1.25, 6.75, 1.25, 14.75, 7, 13.75),
                box(1, 7, 10.5, 2.5, 13.5, 12),
                box(0.75, 7, 10.25, 2.75, 7.75, 12.25),
                box(13.5, 7, 10.5, 15, 13.5, 12),
                box(13.25, 7, 10.25, 15.25, 7.75, 12.25),
                box(1, 13.5, 10.25, 15, 15.5, 12.25),
                box(2.5, 12.5, 11, 13.5, 13.5, 12),
                box(6.5, 12, 9.75, 9.5, 14.25, 12.75),
                box(7.4, 11, 10.4, 8.6, 12, 11.6),
                box(7.75, 10.25, 10.75, 8.25, 11, 11.25),
                box(5, 7, 6.5, 11, 7.75, 11.75),
                box(5.5, 7.75, 7.5, 10.5, 8.25, 11.5),
                box(5.75, 8.25, 8, 10.25, 9.5, 11.5),
                box(6.25, 9.5, 8.5, 9.75, 10, 11),
                box(6.4, 8.5, 3.25, 7.4, 9.5, 8.25),
                box(6.275, 8.375, 2.75, 7.525, 9.625, 3.5),
                box(6.65, 8.75, 2.7, 7.15, 9.25, 2.75),
                box(8.6, 8.5, 3.25, 9.6, 9.5, 8.25),
                box(8.475, 8.375, 2.75, 9.725, 9.625, 3.5),
                box(8.85, 8.75, 2.7, 9.35, 9.25, 2.75),
                box(3, 7, 14.25, 13, 13.25, 15.25),
                box(3.75, 8.1, 14, 8.75, 12.4, 14.25),
                box(9.25, 8.1, 14, 12.25, 12.4, 14.25),
                box(1.25, 7, 2, 4.75, 9.25, 5),
                box(1.5, 7.5, 1.875, 4.5, 8.9, 2),
                box(12.65, 7, 4.75, 14.35, 9.75, 6.75),
                box(12.5, 7.125, 5, 14.5, 9.625, 6.5),
                box(12.9, 9.75, 5.1, 14.1, 10.25, 6.4),
                box(13.25, 10.25, 5.6, 13.75, 10.75, 6.1),
                box(3, 12.75, 10.5, 4.5, 13, 11.75),
                box(3.125, 12.5, 10.625, 4.375, 12.75, 11.625),
                box(11.5, 12.75, 10.5, 13, 13, 11.75),
                box(11.625, 12.5, 10.625, 12.875, 12.75, 11.625)).optimize();

    public DevelopmentFactoryBlock(Properties properties) { super(properties, NORTH); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(DevelopmentFactoryBlock::new); }
    @Override protected BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType() { return ModBlockEntities.DEVELOPMENT_FACTORY.get(); }
}
