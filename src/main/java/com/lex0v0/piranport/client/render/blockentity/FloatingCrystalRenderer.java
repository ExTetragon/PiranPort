package com.lex0v0.piranport.client.render.blockentity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 星辉魔法式悬空多面棱晶共享渲染器（纯客户端）：
 * 绘制修长双尖八面体棱柱（实心炽亮内芯 + 半透外层切面晶壳）、倾斜旋转星轨光环、轨道卫星副晶及底面聚焦环。
 */
public final class FloatingCrystalRenderer {
    public record CrystalStyle(
            float halfHeight,
            float shoulderY,
            float radius,
            float hoverAmplitude,
            float spinSpeedDegPerTick,
            float ringRadius,
            int ringCount,
            int satelliteCount,
            float satelliteRadius,
            int outerTintArgb,
            int coreTintArgb,
            int ringTintArgb
    ) {}

    private FloatingCrystalRenderer() {}

    /** 计算给定时刻与位置相位下的上下悬浮偏移量（格），供渲染与单测共用。 */
    public static float computeHoverOffset(float timeTicks, float phaseOffset, float amplitude) {
        return Mth.sin(timeTicks * 0.085F + phaseOffset) * amplitude;
    }

    /** 计算给定时刻与位置相位下的主晶自转角度（度），供渲染与单测共用。 */
    public static float computeSpinDegrees(float timeTicks, float phaseOffset, float degPerTick) {
        return (timeTicks * degPerTick + phaseOffset * 57.29578F) % 360.0F;
    }

    /** 渲染完整悬空星辉棱晶（以当前方块中心 (0.5, 0.5, 0.5) 为原点）。 */
    public static void renderFloatingCrystal(
            PoseStack poseStack,
            MultiBufferSource buffer,
            ResourceLocation texture,
            float timeTicks,
            float phaseOffset,
            CrystalStyle style) {
        float hover = computeHoverOffset(timeTicks, phaseOffset, style.hoverAmplitude());
        float mainSpin = computeSpinDegrees(timeTicks, phaseOffset, style.spinSpeedDegPerTick());
        float innerSpin = -computeSpinDegrees(timeTicks, phaseOffset * 0.7F, style.spinSpeedDegPerTick() * 1.45F);

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F + hover, 0.5F);

        // 1. 实心高亮内芯晶核（先绘制实心内芯，确保透过外晶半透切面清晰可见星辉双层晶核质感）
        VertexConsumer solid = buffer.getBuffer(RenderType.entityCutoutNoCull(texture));
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(innerSpin));
        drawElongatedBipyramid(
                poseStack.last(), solid,
                style.halfHeight() * 0.62F,
                style.shoulderY() * 0.62F,
                style.radius() * 0.56F,
                style.coreTintArgb(),
                LightTexture.FULL_BRIGHT);
        poseStack.popPose();

        // 2. 轨道卫星副晶（绕核反旋公转 + 错相起伏）
        if (style.satelliteCount() > 0) {
            float orbitBase = -timeTicks * style.spinSpeedDegPerTick() * 1.25F + phaseOffset * 57.29578F;
            for (int i = 0; i < style.satelliteCount(); i++) {
                float angleDeg = orbitBase + (360.0F / style.satelliteCount()) * i;
                float angleRad = angleDeg * Mth.DEG_TO_RAD;
                float bob = Mth.sin(timeTicks * 0.13F + phaseOffset + i * 1.5707964F) * 0.065F;
                float sx = Mth.cos(angleRad) * style.satelliteRadius();
                float sz = Mth.sin(angleRad) * style.satelliteRadius();

                poseStack.pushPose();
                poseStack.translate(sx, bob, sz);
                poseStack.mulPose(Axis.YP.rotationDegrees(-angleDeg * 1.6F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(14.0F));
                drawElongatedBipyramid(
                        poseStack.last(), solid,
                        style.halfHeight() * 0.25F,
                        style.shoulderY() * 0.22F,
                        style.radius() * 0.27F,
                        style.ringTintArgb(),
                        LightTexture.FULL_BRIGHT);
                poseStack.popPose();
            }
        }

        // 3. 半透明外层主棱晶壳（带切面受光调制与像素晶纹）
        VertexConsumer translucent = buffer.getBuffer(RenderType.entityTranslucent(texture));
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(mainSpin));
        drawElongatedBipyramid(
                poseStack.last(), translucent,
                style.halfHeight(),
                style.shoulderY(),
                style.radius(),
                style.outerTintArgb(),
                LightTexture.FULL_BRIGHT);
        poseStack.popPose();

        // 4. 倾斜旋转星轨光环（海域核心 1 环 / 深渊核心正交 2 环）
        if (style.ringCount() >= 1) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(mainSpin * 0.75F));
            poseStack.mulPose(Axis.XP.rotationDegrees(style.ringCount() >= 2 ? 28.0F : 22.0F));
            drawDiamondHaloRing(poseStack.last(), translucent, style.ringRadius(), 0.024F, 0.018F,
                    withAlpha(style.ringTintArgb(), 0xCC), LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
        if (style.ringCount() >= 2) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(-mainSpin * 0.95F + 45.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-28.0F));
            drawDiamondHaloRing(poseStack.last(), translucent, style.ringRadius() * 0.84F, 0.022F, 0.016F,
                    withAlpha(style.coreTintArgb(), 0xBA), LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }

        // 5. 晶底水平聚焦星环（略宽于晶腰并悬于下晶尖正下方，与脚下净空处的雕纹石座形成星辉仪式呼应）
        poseStack.pushPose();
        poseStack.translate(0.0F, -style.halfHeight() * 1.06F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-mainSpin * 0.6F));
        drawDiamondHaloRing(poseStack.last(), translucent, style.radius() * 1.48F, 0.022F, 0.014F,
                withAlpha(style.ringTintArgb(), 0xB8), LightTexture.FULL_BRIGHT);
        poseStack.popPose();

        poseStack.popPose();
    }

    /** 绘制 4 棱修长双尖棱柱（上锥 4 面 + 竖棱 4 面 + 下锥 4 面 = 12 个锐利晶面）。 */
    private static void drawElongatedBipyramid(
            PoseStack.Pose pose, VertexConsumer vc,
            float halfH, float shoulderY, float r, int argb, int light) {
        // 4 个 45° 菱形角点：(r, 0), (0, r), (-r, 0), (0, -r)
        float[][] ring = {
                {r, 0.0F},
                {0.0F, r},
                {-r, 0.0F},
                {0.0F, -r}
        };
        float[] faceMul = {1.00F, 0.86F, 0.76F, 0.92F};

        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float x0 = ring[i][0];
            float z0 = ring[i][1];
            float x1 = ring[j][0];
            float z1 = ring[j][1];

            // 侧面外法线
            float mx = (x0 + x1) * 0.5F;
            float mz = (z0 + z1) * 0.5F;
            float mLen = Mth.sqrt(mx * mx + mz * mz);
            float nx = mLen > 1e-4F ? mx / mLen : 0.0F;
            float nz = mLen > 1e-4F ? mz / mLen : 1.0F;

            int sideColor = shadeRgb(argb, faceMul[i]);
            int topColor = shadeRgb(argb, Math.min(1.0F, faceMul[i] * 1.08F));
            int botColor = shadeRgb(argb, faceMul[i] * 0.78F);

            // 中部修长棱面（UV 采样 16x16 晶面中段 v: 0.25..0.75）
            emitQuad(pose, vc,
                    x0, shoulderY, z0, 0.125F, 0.25F,
                    x0, -shoulderY, z0, 0.125F, 0.75F,
                    x1, -shoulderY, z1, 0.875F, 0.75F,
                    x1, shoulderY, z1, 0.875F, 0.25F,
                    sideColor, light, nx, 0.0F, nz);

            // 上部尖锥面（退化四边形，顶尖 UV 收拢到顶亮棱）
            float topNy = 0.55F;
            emitQuad(pose, vc,
                    0.0F, halfH, 0.0F, 0.5F, 0.0F,
                    x0, shoulderY, z0, 0.125F, 0.25F,
                    x1, shoulderY, z1, 0.875F, 0.25F,
                    0.0F, halfH, 0.0F, 0.5F, 0.0F,
                    topColor, light, nx * 0.83F, topNy, nz * 0.83F);

            // 下部尖锥面
            emitQuad(pose, vc,
                    x0, -shoulderY, z0, 0.125F, 0.75F,
                    0.0F, -halfH, 0.0F, 0.5F, 1.0F,
                    0.0F, -halfH, 0.0F, 0.5F, 1.0F,
                    x1, -shoulderY, z1, 0.875F, 0.75F,
                    botColor, light, nx * 0.83F, -topNy, nz * 0.83F);
        }
    }

    /** 绘制像素风 4 边菱形光环（顶面、底面与外侧立棱）。 */
    private static void drawDiamondHaloRing(
            PoseStack.Pose pose, VertexConsumer vc,
            float outerR, float thickness, float halfThicknessY, int argb, int light) {
        float innerR = Math.max(0.02F, outerR - thickness);
        float[][] outPts = {{outerR, 0.0F}, {0.0F, outerR}, {-outerR, 0.0F}, {0.0F, -outerR}};
        float[][] inPts = {{innerR, 0.0F}, {0.0F, innerR}, {-innerR, 0.0F}, {0.0F, -innerR}};

        int topCol = argb;
        int sideCol = shadeRgb(argb, 0.85F);
        int botCol = shadeRgb(argb, 0.72F);

        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float ox0 = outPts[i][0], oz0 = outPts[i][1];
            float ox1 = outPts[j][0], oz1 = outPts[j][1];
            float ix0 = inPts[i][0], iz0 = inPts[i][1];
            float ix1 = inPts[j][0], iz1 = inPts[j][1];

            // 环顶面
            emitQuad(pose, vc,
                    ox0, halfThicknessY, oz0, 0.25F, 0.25F,
                    ox1, halfThicknessY, oz1, 0.75F, 0.25F,
                    ix1, halfThicknessY, iz1, 0.75F, 0.375F,
                    ix0, halfThicknessY, iz0, 0.25F, 0.375F,
                    topCol, light, 0.0F, 1.0F, 0.0F);
            // 环底面
            emitQuad(pose, vc,
                    ix0, -halfThicknessY, iz0, 0.25F, 0.25F,
                    ix1, -halfThicknessY, iz1, 0.75F, 0.25F,
                    ox1, -halfThicknessY, oz1, 0.75F, 0.375F,
                    ox0, -halfThicknessY, oz0, 0.25F, 0.375F,
                    botCol, light, 0.0F, -1.0F, 0.0F);
            // 环外沿立面
            float mx = (ox0 + ox1) * 0.5F;
            float mz = (oz0 + oz1) * 0.5F;
            float len = Mth.sqrt(mx * mx + mz * mz);
            float nx = len > 1e-4F ? mx / len : 0.0F;
            float nz = len > 1e-4F ? mz / len : 1.0F;
            emitQuad(pose, vc,
                    ox0, halfThicknessY, oz0, 0.25F, 0.25F,
                    ox0, -halfThicknessY, oz0, 0.25F, 0.375F,
                    ox1, -halfThicknessY, oz1, 0.75F, 0.375F,
                    ox1, halfThicknessY, oz1, 0.75F, 0.25F,
                    sideCol, light, nx, 0.0F, nz);
        }
    }

    private static void emitQuad(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0, float u0, float v0,
            float x1, float y1, float z1, float u1, float v1,
            float x2, float y2, float z2, float u2, float v2,
            float x3, float y3, float z3, float u3, float v3,
            int argb, int light, float nx, float ny, float nz) {
        vc.addVertex(pose, x0, y0, z0).setColor(argb).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(argb).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(argb).setUv(u2, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(argb).setUv(u3, v3)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    public static int shadeRgb(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Mth.clamp((int) Math.round(((argb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp((int) Math.round(((argb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp((int) Math.round((argb & 0xFF) * factor), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }
}
