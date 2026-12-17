package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.domain.combat.ShellType;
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

// 舰炮弹按弹种选取几何，亮度、口径倍率与曳光颜色沿用实体设置。
public final class NavalShellRenderer extends EntityRenderer<NavalShellEntity> {
    public static final ResourceLocation TEXTURE = ProjectileModelSupport.combatTex("naval_shell.png");

    public NavalShellRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(NavalShellEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        Vec3 vel = entity.getDeltaMovement();
        float yaw = vel.lengthSqr() > 1.0E-6 ? (float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG) : entityYaw;
        float pitch = vel.lengthSqr() > 1.0E-6 ? (float) (Mth.atan2(vel.y, vel.horizontalDistance()) * Mth.RAD_TO_DEG) : 0.0F;
        float scale = entity.visualScale();
        ShellType type = entity.shellType();
        int accentArgb = entity.isHostile() ? hostileColorFor(type) : colorFor(type);
        int trailArgb = (0xD8 << 24) | (accentArgb & 0x00FFFFFF);

        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            poseStack.scale(scale, scale, scale);
            PoseStack.Pose pose = poseStack.last();

            if (!OrdnanceMesh.shell(type).draw(entity.isHostile(), poseStack, bufferSource, LightTexture.FULL_BRIGHT, 0)) {
                int bodyTint = entity.isHostile() ? 0xFFD9C2C8 : 0xFFFFFFFF;
                drawFallback(poseStack, bufferSource, bodyTint, accentArgb);
            }

            // 高亮曳光尾迹十字片
            VertexConsumer glow = bufferSource.getBuffer(RenderType.entityTranslucent(TEXTURE));
            ProjectileModelSupport.drawCrossedTrailZ(pose, glow,
                    0.088F, -0.64F, -0.10F,
                    0.0F, 0.5F, 0.5F, 1.0F,
                    trailArgb, LightTexture.FULL_BRIGHT);
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static int hostileColorFor(ShellType type) {
        return switch (type) {
            case HE -> 0xFFFF3A5C;
            case AP -> 0xFFC266FF;
            case AA -> 0xFFFFB066;
        };
    }

    private static int colorFor(ShellType type) {
        return switch (type) {
            case HE -> 0xFFFF9A2E;
            case AP -> 0xFF9BE6FF;
            case AA -> 0xFF8CFF9E;
        };
    }

    private static void drawFallback(PoseStack poseStack, MultiBufferSource bufferSource,
                                     int bodyTint, int accentArgb) {
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer solid = bufferSource.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        // 钢质弹身与黄铜导带
        ProjectileModelSupport.drawZFrustum(pose, solid,
                0.068F, 0.068F, -0.18F,
                0.072F, 0.072F, 0.14F,
                0.0F, 0.0F, 0.5F, 0.5F,
                0.5F, 0.5F, 1.0F, 1.0F,
                bodyTint, LightTexture.FULL_BRIGHT);
        // 尖头染色弹帽（区分 AP/HE/AA 与敌我）
        ProjectileModelSupport.drawZFrustum(pose, solid,
                0.070F, 0.070F, 0.14F,
                0.022F, 0.022F, 0.34F,
                0.5F, 0.0F, 1.0F, 0.5F,
                0.5F, 0.0F, 1.0F, 0.5F,
                accentArgb, LightTexture.FULL_BRIGHT);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalShellEntity entity) {
        return OrdnanceMesh.shell(entity.shellType()).texture(entity.isHostile(), TEXTURE);
    }
}
