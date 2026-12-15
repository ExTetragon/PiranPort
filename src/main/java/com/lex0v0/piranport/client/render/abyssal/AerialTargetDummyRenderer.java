package com.lex0v0.piranport.client.render.abyssal;

import com.lex0v0.piranport.client.render.combat.AircraftMeshSupport;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 空中演习靶机渲染器：复用 AircraftMeshSupport 轻量化 UV 3D 橙银靶机（零 WHITE_TEX）+ 64 格内悬浮/盘旋模式标识。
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
            AircraftMeshSupport.renderTargetDrone(poseStack, bufferSource, packedLight);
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
        return AircraftMeshSupport.resolveLiveTargetDummyTexture();
    }
}
