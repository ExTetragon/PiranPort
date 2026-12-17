package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.content.entity.combat.AerialBombEntity;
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

// 航空炸弹沿速度方向显示，与空投雷共用空中比例。
public final class AerialBombRenderer extends EntityRenderer<AerialBombEntity> {
    public static final ResourceLocation TEXTURE = ProjectileModelSupport.combatTex("aerial_bomb.png");

    public AerialBombRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(AerialBombEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        Vec3 vel = entity.getDeltaMovement();
        float yaw = entityYaw;
        float pitch = -75.0F;
        if (vel.lengthSqr() > 1.0E-5) {
            yaw = (float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG);
            pitch = (float) (Mth.atan2(vel.y, vel.horizontalDistance()) * Mth.RAD_TO_DEG);
        }
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.14F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            poseStack.scale(OrdnanceMesh.AIR_DROP_SCALE, OrdnanceMesh.AIR_DROP_SCALE, OrdnanceMesh.AIR_DROP_SCALE);
            if (!OrdnanceMesh.BOMB.draw(entity.isHostile(), poseStack, bufferSource, packedLight, 0)) {
                drawFallback(entity, poseStack, bufferSource, packedLight);
            }
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static void drawFallback(AerialBombEntity entity, PoseStack poseStack, MultiBufferSource bufferSource,
                                     int packedLight) {
        int tint = entity.isHostile() ? 0xFFD48894 : 0xFFFFFFFF;
        int finTint = entity.isHostile() ? 0xFFA86874 : 0xFFFFFFFF;
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));

        // 粗壮流线主弹体
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.105F, 0.105F, -0.14F,
                0.115F, 0.115F, 0.18F,
                0.0F, 0.0F, 0.5F, 0.5F,
                0.5F, 0.5F, 1.0F, 1.0F,
                tint, packedLight);
        // 弹头与黄铜碰炸引信
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.112F, 0.112F, 0.18F,
                0.036F, 0.036F, 0.36F,
                0.5F, 0.0F, 1.0F, 0.5F,
                0.5F, 0.0F, 1.0F, 0.5F,
                tint, packedLight);
        // 收束尾锥
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.048F, 0.048F, -0.34F,
                0.105F, 0.105F, -0.14F,
                0.0F, 0.0F, 0.5F, 0.5F,
                0.5F, 0.5F, 1.0F, 1.0F,
                tint, packedLight);
        // 十字稳定尾翼
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -0.145F, -0.012F, -0.39F, 0.145F, 0.012F, -0.22F,
                0.0F, 0.5F, 0.5F, 1.0F, finTint, packedLight);
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -0.012F, -0.145F, -0.39F, 0.012F, 0.145F, -0.22F,
                0.0F, 0.5F, 0.5F, 1.0F, finTint, packedLight);
        // 尾部环形盒框（航空炸弹高辨识度剪影）
        float s = 0.135F;
        float t = 0.014F;
        ProjectileModelSupport.drawBoxUv(pose, vc, -s, s - t, -0.39F, s, s, -0.31F, 0.0F, 0.5F, 0.5F, 1.0F, finTint, packedLight);
        ProjectileModelSupport.drawBoxUv(pose, vc, -s, -s, -0.39F, s, -s + t, -0.31F, 0.0F, 0.5F, 0.5F, 1.0F, finTint, packedLight);
        ProjectileModelSupport.drawBoxUv(pose, vc, -s, -s, -0.39F, -s + t, s, -0.31F, 0.0F, 0.5F, 0.5F, 1.0F, finTint, packedLight);
        ProjectileModelSupport.drawBoxUv(pose, vc, s - t, -s, -0.39F, s, s, -0.31F, 0.0F, 0.5F, 0.5F, 1.0F, finTint, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(AerialBombEntity entity) {
        return OrdnanceMesh.BOMB.texture(entity.isHostile(), TEXTURE);
    }
}
