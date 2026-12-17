package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// 开发工厂方块只提供模型轮廓，交互与拆除沿用制造设施基类。
public final class DevelopmentFactoryBlock extends ManufacturingBlock {
    // 双柱与灯梁之间留空，齿轮按轮心和十字轴向的齿顶近似，避免逐齿合并斜面。
    private static final VoxelShape NORTH = Shapes.or(
            box(0.1, 0, 0.5, 3.5, 0.75, 15.5),
            box(12.5, 0, 0.5, 15.9, 0.75, 15.5),
            box(0.1, 0.75, 0.5, 15.9, 7.2, 15.5),
            box(0.5, 7.2, 10, 3.5, 14, 14.25),
            box(12.5, 7.2, 10, 15.5, 14, 14.25),
            box(3.5, 8.5, 12.5, 12.5, 13, 14.25),
            box(0.5, 14, 9, 15.5, 15.94, 14.25),
            box(5, 13, 6, 11, 15.94, 9),
            box(1.75, 7.2, 3.4, 3.5, 10, 8.5),
            box(12.5, 7.2, 3.4, 14.25, 10, 8.5),
            box(5, 7.2, 4.125, 11, 8.5, 9),
            box(6.5, 8.5, 4.125, 9.5, 13, 8.5),
            box(5, 10, 4.125, 11, 12, 5)).optimize();

    public DevelopmentFactoryBlock(Properties properties) { super(properties, NORTH); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(DevelopmentFactoryBlock::new); }
    @Override protected BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType() { return ModBlockEntities.DEVELOPMENT_FACTORY.get(); }
}
