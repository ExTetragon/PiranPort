package com.lex0v0.piranport.client.render.abyssal;

import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 空中演习靶机渲染器：高辨识橙银双翼靶机几何轮廓 + 64 格内悬浮/盘旋模式标识。
public final class AerialTargetDummyRenderer extends EntityRenderer<AerialTargetDummyEntity> {
    public AerialTargetDummyRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45F;
    }

    @Override
    public void render(AerialTargetDummyEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.36F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RenderPrimitives.WHITE_TEX));
            PoseStack.Pose pose = poseStack.last();
            // 机身与橙色高可视演习涂装机鼻
            RenderPrimitives.drawBox(pose, vc, -0.14F, -0.10F, -0.65F, 0.14F, 0.12F, 0.40F, 0xFFDCE4EC, packedLight);
            RenderPrimitives.drawBox(pose, vc, -0.11F, -0.08F, 0.40F, 0.11F, 0.10F, 0.72F, 0xFFFF8C2E, packedLight);
            // 后掠主翼
            RenderPrimitives.drawBox(pose, vc, -0.95F, -0.03F, -0.22F, 0.95F, 0.04F, 0.18F, 0xFF3E7CB1, packedLight);
            RenderPrimitives.drawBox(pose, vc, -0.92F, -0.02F, -0.18F, -0.58F, 0.05F, 0.16F, 0xFFFF8C2E, packedLight);
            RenderPrimitives.drawBox(pose, vc, 0.58F, -0.02F, -0.18F, 0.92F, 0.05F, 0.16F, 0xFFFF8C2E, packedLight);
            // 水平尾翼与垂尾
            RenderPrimitives.drawBox(pose, vc, -0.42F, -0.02F, -0.66F, 0.42F, 0.03F, -0.44F, 0xFF6286A3, packedLight);
            RenderPrimitives.drawBox(pose, vc, -0.03F, 0.04F, -0.64F, 0.03F, 0.30F, -0.44F, 0xFFFF8C2E, packedLight);
        } finally {
            poseStack.popPose();
        }

        if (entityRenderDispatcher.distanceToSqr(entity) <= 64.0 * 64.0) {
            Component modeTag = Component.translatable(entity.isOrbiting()
                    ? "entity.piranport.aerial_target_dummy.orbit"
                    : "entity.piranport.aerial_target_dummy.hover");
            renderNameTag(entity, modeTag, poseStack, bufferSource, packedLight, partialTick);
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(AerialTargetDummyEntity entity) {
        return RenderPrimitives.WHITE_TEX;
    }
}
