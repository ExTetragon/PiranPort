package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

// 深弹按原双轴角速度翻滚。
public final class DepthChargeRenderer extends EntityRenderer<DepthChargeEntity> {
    public static final ResourceLocation TEXTURE = ProjectileModelSupport.combatTex("depth_charge.png");

    public DepthChargeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(DepthChargeEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float age = entity.tickCount + partialTick;
        float spin = age * 16.0F;
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.20F, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(spin));
            poseStack.mulPose(Axis.ZP.rotationDegrees(spin * 0.45F));
            if (!OrdnanceMesh.DEPTH_CHARGE.draw(entity.isHostile(), poseStack, bufferSource, packedLight, 0)) {
                drawFallback(entity, poseStack, bufferSource, packedLight);
            }
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static void drawFallback(DepthChargeEntity entity, PoseStack poseStack, MultiBufferSource bufferSource,
                                     int packedLight) {
        int tint = entity.isHostile() ? 0xFFD99AA6 : 0xFFFFFFFF;
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));

        // 铆接桶身（含中段黄色警戒箍）
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.135F, 0.135F, -0.20F,
                0.135F, 0.135F, 0.20F,
                0.0F, 0.0F, 0.5F, 0.5F,
                0.0F, 0.5F, 0.5F, 1.0F,
                tint, packedLight);
        // 前后凸起加强滚箍
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.152F, 0.152F, 0.145F,
                0.152F, 0.152F, 0.215F,
                0.5F, 0.0F, 1.0F, 0.5F,
                0.0F, 0.5F, 0.5F, 1.0F,
                tint, packedLight);
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.152F, 0.152F, -0.215F,
                0.152F, 0.152F, -0.145F,
                0.5F, 0.0F, 1.0F, 0.5F,
                0.5F, 0.5F, 1.0F, 1.0F,
                tint, packedLight);
        // 端盖定深引信旋钮
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -0.045F, -0.045F, 0.215F, 0.045F, 0.045F, 0.245F,
                0.0F, 0.5F, 0.5F, 1.0F, tint, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(DepthChargeEntity entity) {
        return OrdnanceMesh.DEPTH_CHARGE.texture(entity.isHostile(), TEXTURE);
    }
}
