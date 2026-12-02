package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// 舰载导弹渲染器：按用途与敌我配色绘制流线弹体、鼻锥引导头、十字弹翼与高亮尾焰（SY-1 炽红 / MK-10 苍蓝）。
public final class NavalMissileRenderer extends EntityRenderer<NavalMissileEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public NavalMissileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(NavalMissileEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        Vec3 vel = entity.getDeltaMovement();
        float yaw = entity.getViewYRot(partialTick);
        float pitch = entity.getViewXRot(partialTick);
        if (vel.lengthSqr() > 1.0E-5) {
            double horiz = Math.hypot(vel.x, vel.z);
            yaw = (float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG);
            pitch = (float) (Mth.atan2(vel.y, horiz) * Mth.RAD_TO_DEG);
        }
        boolean antiAir = entity.isAntiAir();
        int bodyColor = entity.isHostile() ? 0xFF4A252E : (antiAir ? 0xFFE3EDF5 : 0xFF516273);
        int warheadColor = entity.isHostile() ? 0xFFFF3344 : (antiAir ? 0xFF40D5FF : 0xFFFF7A2E);
        int finColor = antiAir ? 0xFF7EA5BF : 0xFFB0BEC5;

        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.12F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            float halfW = antiAir ? 0.075F : 0.11F;
            float halfLen = antiAir ? 0.36F : 0.52F;
            // 主弹体
            NavalShellRenderer.drawBox(poseStack.last(), vc, -halfW, -halfW, -halfLen, halfW, halfW, halfLen * 0.55F,
                    bodyColor, packedLight);
            // 引导头鼻锥
            NavalShellRenderer.drawBox(poseStack.last(), vc, -halfW * 0.82F, -halfW * 0.82F, halfLen * 0.55F,
                    halfW * 0.82F, halfW * 0.82F, halfLen, warheadColor, packedLight);
            // 十字稳定尾翼
            float finSpan = halfW * 2.1F;
            NavalShellRenderer.drawBox(poseStack.last(), vc, -finSpan, -0.015F, -halfLen - 0.08F,
                    finSpan, 0.015F, -halfLen + 0.14F, finColor, packedLight);
            NavalShellRenderer.drawBox(poseStack.last(), vc, -0.015F, -finSpan, -halfLen - 0.08F,
                    0.015F, finSpan, -halfLen + 0.14F, finColor, packedLight);
            // 尾部发动机炽焰
            NavalShellRenderer.drawBox(poseStack.last(), vc, -halfW * 0.6F, -halfW * 0.6F, -halfLen - 0.24F,
                    halfW * 0.6F, halfW * 0.6F, -halfLen, 0xFFFFC145, LightTexture.FULL_BRIGHT);
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalMissileEntity entity) {
        return WHITE_TEX;
    }
}
