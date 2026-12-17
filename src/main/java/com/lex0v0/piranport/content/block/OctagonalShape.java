package com.lex0v0.piranport.content.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 桶箍与浮筒共用的八角截面。五个交叠长方体在两侧各形成四级台阶。 */
final class OctagonalShape {
    private OctagonalShape() {}

    static VoxelShape upright(double inset, double height) {
        return create(Direction.Axis.Y, inset, height);
    }

    static VoxelShape barrel(Direction.Axis axis) {
        return create(axis, 0.5, 16);
    }

    private static VoxelShape create(Direction.Axis axis, double inset, double length) {
        VoxelShape shape = Shapes.empty();
        // 截面两端相对格边的缩进之和固定为 5。横桶下移半像素，使钢箍接地。
        double step = (5 - 2 * inset) / 4;
        for (int i = 0; i <= 4; i++) {
            double a = inset + i * step;
            double b = 5 - a;
            shape = Shapes.or(shape, switch (axis) {
                case Y -> Block.box(a, 0, b, 16 - a, length, 16 - b);
                case X -> Block.box(0, b - 0.5, a, length, 15.5 - b, 16 - a);
                case Z -> Block.box(a, b - 0.5, 0, 16 - a, 15.5 - b, length);
            });
        }
        return shape.optimize();
    }
}
