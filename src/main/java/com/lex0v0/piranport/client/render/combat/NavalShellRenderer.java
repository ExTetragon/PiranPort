package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// 舰炮曳光弹渲染器：按弹种着色（HE 炽橙、AP 炽白蓝、AA 浅青）并以长条流光盒随速度朝向绘制。
public final class NavalShellRenderer extends EntityRenderer<NavalShellEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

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
        int argb = entity.isHostile() ? hostileColorFor(entity.shellType()) : colorFor(entity.shellType());

        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            poseStack.scale(scale, scale, scale);
            VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            drawBox(poseStack.last(), consumer, -0.075F, -0.075F, -0.26F, 0.075F, 0.075F, 0.28F, argb, LightTexture.FULL_BRIGHT);
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static int hostileColorFor(ShellType type) {
        return switch (type) {
            case HE -> 0xFFFF3355;
            case AP -> 0xFFB85CFF;
            case AA -> 0xFFFFAA66;
        };
    }

    private static int colorFor(ShellType type) {
        return switch (type) {
            case HE -> 0xFFFF9A2E;
            case AP -> 0xFF9EE6FF;
            case AA -> 0xFF8CFF9E;
        };
    }

    static void drawBox(PoseStack.Pose pose, VertexConsumer vc,
                        float x0, float y0, float z0, float x1, float y1, float z1, int color, int light) {
        // 前后面
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, color, light);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, color, light);
        // 左右面
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, color, light);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, color, light);
        // 上下面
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

    @Override
    public ResourceLocation getTextureLocation(NavalShellEntity entity) {
        return WHITE_TEX;
    }
}
