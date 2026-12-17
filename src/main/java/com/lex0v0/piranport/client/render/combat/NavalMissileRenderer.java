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

// 反舰和防空导弹独立选型，尾焰沿用原脉动与阵营色。
public final class NavalMissileRenderer extends EntityRenderer<NavalMissileEntity> {
    public static final ResourceLocation TEXTURE = ProjectileModelSupport.combatTex("naval_missile.png");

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
        int flameTint = entity.isHostile() ? 0xFFFF66AA : 0xFFFFFFFF;
        float flicker = 0.88F + 0.24F * Mth.sin((entity.tickCount + partialTick) * 1.9F);

        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.14F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            PoseStack.Pose pose = poseStack.last();
            float halfW = antiAir ? 0.072F : 0.105F;
            float halfLen = antiAir ? 0.36F : 0.52F;
            if (!model(entity).draw(entity.isHostile(), poseStack, bufferSource, packedLight, 0)) {
                drawFallback(entity, poseStack, bufferSource, packedLight, halfW, halfLen);
            }

            // 高亮脉动发动机尾焰十字片
            VertexConsumer flame = bufferSource.getBuffer(RenderType.entityTranslucent(TEXTURE));
            ProjectileModelSupport.drawCrossedTrailZ(pose, flame,
                    halfW * 0.95F * flicker, -halfLen - 0.08F - (antiAir ? 0.36F : 0.52F) * flicker, -halfLen - 0.04F,
                    0.75F, 0.0F, 1.0F, 0.5F,
                    flameTint, LightTexture.FULL_BRIGHT);
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static OrdnanceMesh model(NavalMissileEntity entity) {
        return entity.isAntiAir() ? OrdnanceMesh.ANTI_AIR : OrdnanceMesh.ANTI_SHIP;
    }

    private static void drawFallback(NavalMissileEntity entity, PoseStack poseStack, MultiBufferSource bufferSource,
                                     int packedLight, float halfW, float halfLen) {
        boolean antiAir = entity.isAntiAir();
        int bodyTint = entity.isHostile() ? 0xFF7B4452 : (antiAir ? 0xFFF2F7FC : 0xFF7D92A6);
        int seekerTint = entity.isHostile() ? 0xFFFF364A : (antiAir ? 0xFF42D8FF : 0xFFFF7D2E);
        int finTint = entity.isHostile() ? 0xFF5D333E : (antiAir ? 0xFF8FB5CF : 0xFFB8C6D0);
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer solid = bufferSource.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));

        // 主弹体（含面板接缝与警戒带）
        ProjectileModelSupport.drawZFrustum(pose, solid,
                halfW * 0.96F, halfW * 0.96F, -halfLen,
                halfW, halfW, halfLen * 0.50F,
                0.0F, 0.0F, 0.5F, 0.5F,
                0.25F, 0.5F, 0.5F, 1.0F,
                bodyTint, packedLight);
        // 尖锥雷达导引头
        ProjectileModelSupport.drawZFrustum(pose, solid,
                halfW * 0.96F, halfW * 0.96F, halfLen * 0.50F,
                halfW * 0.24F, halfW * 0.24F, halfLen * 1.04F,
                0.5F, 0.0F, 0.75F, 0.5F,
                0.5F, 0.0F, 0.75F, 0.5F,
                seekerTint, packedLight);
        // 中段主升力翼（反舰 SY-1 翼展更宽）
        float midSpan = antiAir ? halfW * 2.0F : halfW * 3.1F;
        ProjectileModelSupport.drawBoxUv(pose, solid,
                -midSpan, -0.012F, -halfLen * 0.18F, midSpan, 0.012F, halfLen * 0.22F,
                0.0F, 0.5F, 0.25F, 1.0F, finTint, packedLight);
        if (antiAir) {
            ProjectileModelSupport.drawBoxUv(pose, solid,
                    -0.012F, -midSpan, -halfLen * 0.18F, 0.012F, midSpan, halfLen * 0.22F,
                    0.0F, 0.5F, 0.25F, 1.0F, finTint, packedLight);
        }
        // 尾部十字控制翼
        float finSpan = halfW * 2.25F;
        ProjectileModelSupport.drawBoxUv(pose, solid,
                -finSpan, -0.014F, -halfLen - 0.06F, finSpan, 0.014F, -halfLen + 0.15F,
                0.0F, 0.5F, 0.25F, 1.0F, finTint, packedLight);
        ProjectileModelSupport.drawBoxUv(pose, solid,
                -0.014F, -finSpan, -halfLen - 0.06F, 0.014F, finSpan, -halfLen + 0.15F,
                0.0F, 0.5F, 0.25F, 1.0F, finTint, packedLight);
        // 发动机尾喷管
        ProjectileModelSupport.drawZFrustum(pose, solid,
                halfW * 0.65F, halfW * 0.65F, -halfLen - 0.08F,
                halfW * 0.85F, halfW * 0.85F, -halfLen,
                0.25F, 0.5F, 0.5F, 1.0F,
                0.25F, 0.5F, 0.5F, 1.0F,
                0xFFFFFFFF, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalMissileEntity entity) {
        return model(entity).texture(entity.isHostile(), TEXTURE);
    }
}
