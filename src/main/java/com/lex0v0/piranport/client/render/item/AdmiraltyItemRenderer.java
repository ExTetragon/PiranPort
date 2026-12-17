package com.lex0v0.piranport.client.render.item;

import com.lex0v0.piranport.client.render.blockentity.AdmiraltyArmillaryRenderer;
import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * 提督府物品自定义渲染器（BEWLR，纯客户端）：
 * 在物品栏、快捷栏、手持、掉落物与展示框中以 1:1 标准方块尺寸绘制提督府上半部分（深海蓝战略地球仪）
 * 并实时叠加流畅反旋的银色子午环与黄铜刻度环动画。
 */
public final class AdmiraltyItemRenderer extends BlockEntityWithoutLevelRenderer {
    public AdmiraltyItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                             MultiBufferSource buffer, int packedLight, int packedOverlay) {
        BlockState upperState = ModBlocks.ADMIRALTY.get().defaultBlockState()
                .setValue(AdmiraltyBlock.HALF, DoubleBlockHalf.UPPER);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
                upperState, poseStack, buffer, packedLight, packedOverlay);

        float timeTicks = AdmiraltyArmillaryRenderer.clientGuiAnimationTicks();
        AdmiraltyArmillaryRenderer.renderRings(poseStack, buffer, timeTicks, 0.0F, packedLight, packedOverlay);
    }
}
