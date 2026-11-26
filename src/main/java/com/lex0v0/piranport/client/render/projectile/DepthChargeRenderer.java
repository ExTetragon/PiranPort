package com.lex0v0.piranport.client.render.projectile;

import com.lex0v0.piranport.entity.projectile.DepthChargeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

// 深水炸弹抛射体渲染器：绘制旋转的军灰桶身与黄色警戒箍环。
public final class DepthChargeRenderer extends EntityRenderer<DepthChargeEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public DepthChargeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(DepthChargeEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float spin = (entity.tickCount + partialTick) * 18.0F;
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.2F, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(spin));
            poseStack.mulPose(Axis.ZP.rotationDegrees(spin * 0.5F));
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.14F, -0.14F, -0.20F, 0.14F, 0.14F, 0.20F, 0xFF4B5B6B, packedLight);
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.15F, -0.15F, -0.05F, 0.15F, 0.15F, 0.05F, 0xFFE4B949, packedLight);
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(DepthChargeEntity entity) {
        return WHITE_TEX;
    }
}
