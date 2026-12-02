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
    // 规整粗轮廓碰撞与选框（6 盒、~196 体素格）：保留装配底台、龙门架、背板与中央工位开放轮廓，避免 36 细碎装饰盒导致瞄准掉帧。
    private static final VoxelShape NORTH = Shapes.or(
            box(0, 0, 0, 16, 7, 16),
            box(1, 7, 10, 3, 13.5, 12.5),
            box(13, 7, 10, 15, 13.5, 12.5),
            box(1, 13.5, 10, 15, 15.5, 12.5),
            box(3, 7, 14, 13, 13.5, 15.5),
            box(5, 7, 3, 11, 10, 11.5)).optimize();

    public DevelopmentFactoryBlock(Properties properties) { super(properties, NORTH); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(DevelopmentFactoryBlock::new); }
    @Override protected BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType() { return ModBlockEntities.DEVELOPMENT_FACTORY.get(); }
}
