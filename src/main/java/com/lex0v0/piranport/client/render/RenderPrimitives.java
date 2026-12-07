package com.lex0v0.piranport.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

// 客户端通用几何与标注渲染原语（零 GeckoLib 依赖）：收口纯色长方体、信标光柱、双行悬浮标签与脉冲配色。
public final class RenderPrimitives {
    public static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    public static final int DEFAULT_LABEL_BG = 0xB0081628;

    private RenderPrimitives() {}

    public static void drawBox(PoseStack.Pose pose, VertexConsumer vc,
                               float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light) {
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, argb, light);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, argb, light);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, argb, light);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, argb, light);
        quad(pose, vc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0, 1, 0, argb, light);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, argb, light);
    }

    public static void quad(PoseStack.Pose pose, VertexConsumer vc,
                            float x0, float y0, float z0, float x1, float y1, float z1,
                            float x2, float y2, float z2, float x3, float y3, float z3,
                            float nx, float ny, float nz, int argb, int light) {
        vc.addVertex(pose, x0, y0, z0).setColor(argb).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(argb).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(argb).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(argb).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    public static void renderBeaconBeam(PoseStack poseStack, MultiBufferSource buffer, float partialTick, long gameTime,
                                        double ox, double oy, double oz, int height, int argb, float inner, float outer) {
        poseStack.pushPose();
        poseStack.translate(ox, oy, oz);
        BeaconRenderer.renderBeaconBeam(poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                1.0F, gameTime, 0, height, argb, inner, outer);
        poseStack.popPose();
    }

    public static void renderTwoLineLabel(PoseStack poseStack, MultiBufferSource buffer, Font font, Minecraft mc,
                                          double yOffset, Component line1, int color1, Component line2, int color2) {
        poseStack.pushPose();
        poseStack.translate(0.5, yOffset, 0.5);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        poseStack.scale(0.028F, -0.028F, 0.028F);
        Matrix4f mat = poseStack.last().pose();
        font.drawInBatch(line1, -font.width(line1) * 0.5F, -11.0F, color1, false, mat, buffer,
                Font.DisplayMode.NORMAL, DEFAULT_LABEL_BG, LightTexture.FULL_BRIGHT);
        font.drawInBatch(line2, -font.width(line2) * 0.5F, 1.0F, color2, false, mat, buffer,
                Font.DisplayMode.NORMAL, DEFAULT_LABEL_BG, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    public static boolean isWithinHorizontalRange(BlockPos pos, Vec3 cameraPos, int viewDistance) {
        return Vec3.atCenterOf(pos).multiply(1.0, 0.0, 1.0)
                .closerThan(cameraPos.multiply(1.0, 0.0, 1.0), viewDistance);
    }

    public static int pulseRgb(float ticks, int r0, int g0, int b0, int r1, int g1, int b1) {
        float t = 0.5F + 0.5F * Mth.sin(ticks * 0.14F);
        int r = (int) Mth.lerp(t, r0, r1);
        int g = (int) Mth.lerp(t, g0, g1);
        int b = (int) Mth.lerp(t, b0, b1);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
