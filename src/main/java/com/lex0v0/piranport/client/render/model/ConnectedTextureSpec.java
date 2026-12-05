package com.lex0v0.piranport.client.render.model;

import java.util.function.BiPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 单个方块的连接材质声明（纯客户端规格对象，零 BlockEntity / 零 BlockState 修改）。
public record ConnectedTextureSpec(
        ResourceLocation blockId,
        ConnectedTextureMath.Mode mode,
        ResourceLocation ctmTexture,
        @Nullable ResourceLocation targetFaceTexture,
        BiPredicate<BlockState, BlockState> connectsTo
) {
    /** 仅与相同方块连接。 */
    public static BiPredicate<BlockState, BlockState> sameBlock() {
        return (self, neighbor) -> neighbor.is(self.getBlock());
    }

    /** 与相同方块或同一方块 Tag 内的同类变体连接（如钢甲板 ↔ 锈蚀钢甲板）。 */
    public static BiPredicate<BlockState, BlockState> sameBlockOrTag(TagKey<Block> connectTag) {
        return (self, neighbor) -> neighbor.is(self.getBlock()) || neighbor.is(connectTag);
    }

    /** 仅与相同方块且具有相同 RotatedPillarBlock.AXIS 的柱子连接。 */
    public static BiPredicate<BlockState, BlockState> samePillarAxis() {
        return (self, neighbor) -> neighbor.is(self.getBlock())
                && self.hasProperty(RotatedPillarBlock.AXIS)
                && neighbor.hasProperty(RotatedPillarBlock.AXIS)
                && self.getValue(RotatedPillarBlock.AXIS) == neighbor.getValue(RotatedPillarBlock.AXIS);
    }

    /** 仅与相同方块且具有相同水平 AXIS 的薄片（如深海传送门光幕）连接。 */
    public static BiPredicate<BlockState, BlockState> sameHorizontalAxis() {
        return (self, neighbor) -> {
            if (!neighbor.is(self.getBlock())) {
                return false;
            }
            var prop = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;
            if (self.hasProperty(prop) && neighbor.hasProperty(prop)) {
                return self.getValue(prop) == neighbor.getValue(prop);
            }
            return true;
        };
    }
}
