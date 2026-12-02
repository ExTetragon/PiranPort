package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// 舰载鱼雷实体渲染器：绘制流线型鱼雷雷身、彩色战斗部（直航红/制导青）与尾翼，沿实时速度矢量定向。
public final class NavalTorpedoRenderer extends EntityRenderer<NavalTorpedoEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public NavalTorpedoRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(NavalTorpedoEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        Vec3 vel = entity.getDeltaMovement();
        float yaw = entity.getViewYRot(partialTick);
        float pitch = entity.getViewXRot(partialTick);
        if (vel.lengthSqr() > 1.0E-5) {
            double horiz = Math.hypot(vel.x, vel.z);
            yaw = (float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG);
            pitch = (float) (Mth.atan2(vel.y, horiz) * Mth.RAD_TO_DEG);
        }
        int warheadColor = entity.isGuidedVisual() ? 0xFF39D2E8 : 0xFFD94A38;

        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.2F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            // 金属深灰主雷体
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.10F, -0.10F, -0.45F, 0.10F, 0.10F, 0.25F, 0xFF3B4A58, packedLight);
            // 彩色战斗部弹头（直航猩红 / 制导海青）
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.09F, -0.09F, 0.25F, 0.09F, 0.09F, 0.48F, warheadColor, packedLight);
            // 尾部稳定鳍
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.18F, -0.02F, -0.52F, 0.18F, 0.02F, -0.36F, 0xFF9FB2C4, packedLight);
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.02F, -0.18F, -0.52F, 0.02F, 0.18F, -0.36F, 0xFF9FB2C4, packedLight);
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalTorpedoEntity entity) {
        return WHITE_TEX;
    }
}
