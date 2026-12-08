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

// 0.5.2-E 舰载鱼雷贴图 3D 渲染器：焊缝雷身气室 + 区分直航/声导/敌我的染色弹头 + 尾锥 + 十字舵面 + 旋转双铜螺旋桨。
public final class NavalTorpedoRenderer extends EntityRenderer<NavalTorpedoEntity> {
    public static final ResourceLocation TEXTURE = ProjectileModelSupport.combatTex("naval_torpedo.png");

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
        int bodyTint = entity.isHostile() ? 0xFFD2A4AE : 0xFFFFFFFF;
        int warheadTint = entity.isHostile()
                ? (entity.isGuidedVisual() ? 0xFFC855FF : 0xFFFF3652)
                : (entity.isGuidedVisual() ? 0xFF39D2E8 : 0xFFD94A38);
        float propSpin = (entity.tickCount + partialTick) * 44.0F;

        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.18F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            PoseStack.Pose pose = poseStack.last();

            // 主雷体（气室与机械舱）
            ProjectileModelSupport.drawZFrustum(pose, vc,
                    0.098F, 0.098F, -0.30F,
                    0.102F, 0.102F, 0.24F,
                    0.0F, 0.0F, 0.5F, 0.5F,
                    0.25F, 0.5F, 0.5F, 1.0F,
                    bodyTint, packedLight);
            // 染色圆锥战斗部
            ProjectileModelSupport.drawZFrustum(pose, vc,
                    0.098F, 0.098F, 0.24F,
                    0.055F, 0.055F, 0.50F,
                    0.5F, 0.0F, 0.75F, 0.5F,
                    0.25F, 0.5F, 0.5F, 1.0F,
                    warheadTint, packedLight);
            // 尾部收束锥段
            ProjectileModelSupport.drawZFrustum(pose, vc,
                    0.048F, 0.048F, -0.50F,
                    0.098F, 0.098F, -0.30F,
                    0.0F, 0.0F, 0.5F, 0.5F,
                    0.75F, 0.0F, 1.0F, 0.5F,
                    bodyTint, packedLight);
            // 十字稳定舵鳍
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -0.175F, -0.015F, -0.51F, 0.175F, 0.015F, -0.35F,
                    0.0F, 0.5F, 0.25F, 1.0F, bodyTint, packedLight);
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -0.015F, -0.175F, -0.51F, 0.015F, 0.175F, -0.35F,
                    0.0F, 0.5F, 0.25F, 1.0F, bodyTint, packedLight);

            // 尾部对转铜螺旋桨
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, -0.53F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(propSpin));
            PoseStack.Pose propPose = poseStack.last();
            ProjectileModelSupport.drawBoxUv(propPose, vc,
                    -0.115F, -0.022F, -0.012F, 0.115F, 0.022F, 0.012F,
                    0.75F, 0.0F, 1.0F, 0.5F, 0xFFFFFFFF, packedLight);
            ProjectileModelSupport.drawBoxUv(propPose, vc,
                    -0.022F, -0.115F, -0.036F, 0.022F, 0.115F, -0.014F,
                    0.75F, 0.0F, 1.0F, 0.5F, 0xFFFFFFFF, packedLight);
            poseStack.popPose();
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalTorpedoEntity entity) {
        return TEXTURE;
    }
}
