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
    // 规整粗轮廓碰撞与选框（8 盒、~315 体素格）：保留船坞底台、船身舰桥、后龙门吊与左悬臂吊轮廓，避免 56 装饰盒引发体素网格爆炸与瞄准掉帧。
    private static final VoxelShape NORTH = Shapes.or(
            box(0, 0, 0, 16, 6, 16),
            box(3, 6, 1, 13, 7.5, 14),
            box(6, 7.5, 8, 10, 9.5, 11),
            box(1, 6, 11, 3, 13.5, 14),
            box(13, 6, 11, 15, 13.5, 14),
            box(1, 13.5, 11, 15, 15.5, 14),
            box(0, 6, 5, 2, 15.5, 7),
            box(2, 13.5, 5, 7.5, 15.5, 7)).optimize();

    public ShipyardBlock(Properties properties) { super(properties, NORTH); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ShipyardBlock::new); }
    @Override protected BlockEntityType<? extends ManufacturingBlockEntity<?, ?>> blockEntityType() { return ModBlockEntities.SHIPYARD.get(); }
}
