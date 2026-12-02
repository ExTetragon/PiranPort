package com.lex0v0.piranport.client.render.abyssal;

import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 空中演习靶机渲染器：高辨识橙银双翼靶机几何轮廓 + 64 格内悬浮/盘旋模式标识。
public final class AerialTargetDummyRenderer extends EntityRenderer<AerialTargetDummyEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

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
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            PoseStack.Pose pose = poseStack.last();
            // 机身与橙色高可视演习涂装机鼻
            drawBox(pose, vc, -0.14F, -0.10F, -0.65F, 0.14F, 0.12F, 0.40F, 0xFFDCE4EC, packedLight);
            drawBox(pose, vc, -0.11F, -0.08F, 0.40F, 0.11F, 0.10F, 0.72F, 0xFFFF8C2E, packedLight);
            // 后掠主翼
            drawBox(pose, vc, -0.95F, -0.03F, -0.22F, 0.95F, 0.04F, 0.18F, 0xFF3E7CB1, packedLight);
            drawBox(pose, vc, -0.92F, -0.02F, -0.18F, -0.58F, 0.05F, 0.16F, 0xFFFF8C2E, packedLight);
            drawBox(pose, vc, 0.58F, -0.02F, -0.18F, 0.92F, 0.05F, 0.16F, 0xFFFF8C2E, packedLight);
            // 水平尾翼与垂尾
            drawBox(pose, vc, -0.42F, -0.02F, -0.66F, 0.42F, 0.03F, -0.44F, 0xFF6286A3, packedLight);
            drawBox(pose, vc, -0.03F, 0.04F, -0.64F, 0.03F, 0.30F, -0.44F, 0xFFFF8C2E, packedLight);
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
        return WHITE_TEX;
    }

    private static void drawBox(PoseStack.Pose pose, VertexConsumer vc,
                                float x0, float y0, float z0, float x1, float y1, float z1, int color, int light) {
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, color, light);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, color, light);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, color, light);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, color, light);
        quad(pose, vc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0, 1, 0, color, light);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, color, light);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz, int color, int light) {
        vc.addVertex(pose, x0, y0, z0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
