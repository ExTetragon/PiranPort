package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.PiranPort;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * 提督府（方案 C · 舰队经纬地球仪战略台）双层黄铜经纬环共享动画渲染器（纯客户端）：
 * - 内层竖向子午环（Meridian Ring）绕极轴匀速正转；
 * - 外层 -22.5° 倾斜黄道环（Ecliptic Ring）带微幅进动章动并反旋；
 * 两环几何半径严格分离（静态地球仪最大水平半径 5.83px < 内子午环 6.00..6.75px < 外黄道环 7.25..8.00px），
 * 在世界方块与物品栏/手持状态下 360° 全角度零穿模、零 Z-Fighting，纹素与 admiralty_atlas.png 保持 16.0 px/格一致。
 */
public final class AdmiraltyArmillaryRenderer {
    public static final float GLOBE_MAX_HORIZ_RADIUS_PX = 5.831F;
    public static final float MERIDIAN_INNER_RADIUS_PX = 6.00F;
    public static final float MERIDIAN_OUTER_RADIUS_PX = 6.75F;
    public static final float MERIDIAN_HALF_WIDTH_PX = 0.80F;

    public static final float ECLIPTIC_INNER_RADIUS_PX = 7.25F;
    public static final float ECLIPTIC_OUTER_RADIUS_PX = 8.00F;
    public static final float ECLIPTIC_HALF_HEIGHT_PX = 0.80F;

    public static final float MERIDIAN_SPIN_DEG_PER_TICK = 1.15F;
    public static final float ECLIPTIC_SPIN_DEG_PER_TICK = -0.80F;
    public static final float ECLIPTIC_BASE_TILT_DEG = -22.5F;
    public static final float ECLIPTIC_NUTATION_AMP_DEG = 5.5F;
    public static final float ECLIPTIC_NUTATION_RAD_PER_TICK = 0.032F;

    private static final float ATLAS_SIZE = 64.0F;
    private static final float PX = 1.0F / 16.0F;
    private static final ResourceLocation ATLAS_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/admiralty_atlas.png");

    private AdmiraltyArmillaryRenderer() {}

    /** 物品栏/手持/展示框通用流畅动画时基（20 tick/s，2 小时安全取模防浮点精度衰减）。 */
    public static float clientGuiAnimationTicks() {
        return (Util.getMillis() % 7_200_000L) / 50.0F;
    }

    /** 计算内层竖向子午环的 Y 轴自转角（度，[0, 360)），供渲染与单测共用。 */
    public static float computeMeridianYawDegrees(float timeTicks, float phaseOffset) {
        return wrap360(timeTicks * MERIDIAN_SPIN_DEG_PER_TICK + phaseOffset * 57.29578F);
    }

    /** 计算外层黄道环的 Y 轴反旋角（度，[0, 360)），供渲染与单测共用。 */
    public static float computeEclipticYawDegrees(float timeTicks, float phaseOffset) {
        return wrap360(timeTicks * ECLIPTIC_SPIN_DEG_PER_TICK - phaseOffset * 41.0F);
    }

    /** 计算外层黄道环的 X 轴倾角（度，以 -22.5° 为基准做缓慢章动），供渲染与单测共用。 */
    public static float computeEclipticTiltDegrees(float timeTicks, float phaseOffset) {
        return ECLIPTIC_BASE_TILT_DEG
                + Mth.sin(timeTicks * ECLIPTIC_NUTATION_RAD_PER_TICK + phaseOffset) * ECLIPTIC_NUTATION_AMP_DEG;
    }

    private static float wrap360(float deg) {
        float m = deg % 360.0F;
        return m < 0.0F ? m + 360.0F : m;
    }

    /**
     * 在当前方块坐标系 [0..1, 0..1, 0..1] 的中心 (0.5, 0.5, 0.5) 处绘制双层旋转黄铜经纬环。
     */
    public static void renderRings(
            PoseStack poseStack,
            MultiBufferSource buffer,
            float timeTicks,
            float phaseOffset,
            int packedLight,
            int packedOverlay) {
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(ATLAS_TEXTURE));
        float meridianYaw = computeMeridianYawDegrees(timeTicks, phaseOffset);
        float eclipticYaw = computeEclipticYawDegrees(timeTicks, phaseOffset);
        float eclipticTilt = computeEclipticTiltDegrees(timeTicks, phaseOffset);

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F);

        // 1. 内层竖向黄铜子午环（绕极轴匀速正转，留出中央极轴与北极星顶针空档）
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(meridianYaw));
        drawMeridianRing(poseStack.last(), vc, packedLight, packedOverlay);
        poseStack.popPose();

        // 2. 外层倾斜刻度黄铜黄道环（-22.5°±5.5° 缓慢进动章动 + 优雅反旋，与内环保持 0.5px 净空）
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(eclipticYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(eclipticTilt));
        drawEclipticRing(poseStack.last(), vc, packedLight, packedOverlay);
        poseStack.popPose();

        poseStack.popPose();
    }

    private static void drawMeridianRing(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
        float hw = MERIDIAN_HALF_WIDTH_PX;
        float rIn = MERIDIAN_INNER_RADIUS_PX;
        float rOut = MERIDIAN_OUTER_RADIUS_PX;
        float poleGap = 1.05F; // 避让静态极轴/顶针 [7..9]（局部 -1..+1）

        // 下北/下南半臂（z: -rOut..-poleGap 与 +poleGap..+rOut，y: -rOut..-rIn）
        drawBoxPx(pose, vc, -hw, -rOut, -rOut, hw, -rIn, -poleGap, light, overlay,
                40, 12, 42, 18, 40, 12, 42, 18, 42, 14, 44, 15, -1, 0, 0, 0, 42, 12, 48, 13, 42, 12, 48, 13);
        drawBoxPx(pose, vc, -hw, -rOut, poleGap, hw, -rIn, rOut, light, overlay,
                40, 12, 42, 18, 40, 12, 42, 18, -1, 0, 0, 0, 42, 14, 44, 15, 42, 12, 48, 13, 42, 12, 48, 13);
        // 上北/上南半臂（y: +rIn..+rOut）
        drawBoxPx(pose, vc, -hw, rIn, -rOut, hw, rOut, -poleGap, light, overlay,
                40, 12, 42, 18, 40, 12, 42, 18, 42, 14, 44, 15, -1, 0, 0, 0, 42, 12, 48, 13, 42, 12, 48, 13);
        drawBoxPx(pose, vc, -hw, rIn, poleGap, hw, rOut, rOut, light, overlay,
                40, 12, 42, 18, 40, 12, 42, 18, -1, 0, 0, 0, 42, 14, 44, 15, 42, 12, 48, 13, 42, 12, 48, 13);
        // 北侧与南侧竖弧段（y: -rIn..+rIn，z: -rOut..-rIn 与 +rIn..+rOut）
        drawBoxPx(pose, vc, -hw, -rIn, -rOut, hw, rIn, -rIn, light, overlay,
                -1, 0, 0, 0, -1, 0, 0, 0, 36, 12, 38, 24, 36, 12, 38, 24, 38, 12, 39, 24, 38, 12, 39, 24);
        drawBoxPx(pose, vc, -hw, -rIn, rIn, hw, rIn, rOut, light, overlay,
                -1, 0, 0, 0, -1, 0, 0, 0, 36, 12, 38, 24, 36, 12, 38, 24, 38, 12, 39, 24, 38, 12, 39, 24);
    }

    private static void drawEclipticRing(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
        float hh = ECLIPTIC_HALF_HEIGHT_PX;
        float rIn = ECLIPTIC_INNER_RADIUS_PX;
        float rOut = ECLIPTIC_OUTER_RADIUS_PX;

        // 北边横梁（x: -rOut..+rOut, z: -rOut..-rIn）带刻度与天青北向指示点
        drawBoxPx(pose, vc, -rOut, -hh, -rOut, rOut, hh, -rIn, light, overlay,
                36, 2, 52, 3, 36, 2, 52, 3, 36, 0, 52, 2, 36, 0, 52, 2, 36, 8, 37, 10, 36, 8, 37, 10);
        // 南边横梁（z: +rIn..+rOut）
        drawBoxPx(pose, vc, -rOut, -hh, rIn, rOut, hh, rOut, light, overlay,
                36, 2, 52, 3, 36, 2, 52, 3, 36, 0, 52, 2, 36, 0, 52, 2, 36, 8, 37, 10, 36, 8, 37, 10);
        // 西边纵梁（x: -rOut..-rIn, z: -rIn..+rIn，省略南北端面防隐藏重叠）
        drawBoxPx(pose, vc, -rOut, -hh, -rIn, -rIn, hh, rIn, light, overlay,
                54, 0, 55, 14, 54, 0, 55, 14, -1, 0, 0, 0, -1, 0, 0, 0, 36, 4, 50, 6, 36, 4, 50, 6);
        // 东边纵梁（x: +rIn..+rOut, z: -rIn..+rIn）
        drawBoxPx(pose, vc, rIn, -hh, -rIn, rOut, hh, rIn, light, overlay,
                54, 0, 55, 14, 54, 0, 55, 14, -1, 0, 0, 0, -1, 0, 0, 0, 36, 4, 50, 6, 36, 4, 50, 6);
    }

    /** 绘制局部像素坐标 [x0..x1, y0..y1, z0..z1] 的长方体，u0<0 时跳过对应面；六面均采用标准逆时针外法线。 */
    private static void drawBoxPx(
            PoseStack.Pose pose, VertexConsumer vc,
            float px0, float py0, float pz0, float px1, float py1, float pz1,
            int light, int overlay,
            float upU0, float upV0, float upU1, float upV1,
            float dnU0, float dnV0, float dnU1, float dnV1,
            float nU0, float nV0, float nU1, float nV1,
            float sU0, float sV0, float sU1, float sV1,
            float wU0, float wV0, float wU1, float wV1,
            float eU0, float eV0, float eU1, float eV1) {
        float x0 = px0 * PX, y0 = py0 * PX, z0 = pz0 * PX;
        float x1 = px1 * PX, y1 = py1 * PX, z1 = pz1 * PX;
        Matrix4f m = pose.pose();

        if (upU0 >= 0) {
            emitQuad(m, pose, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0,
                    upU0, upV0, upU1, upV1, 0.0F, 1.0F, 0.0F, light, overlay);
        }
        if (dnU0 >= 0) {
            emitQuad(m, pose, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1,
                    dnU0, dnV0, dnU1, dnV1, 0.0F, -1.0F, 0.0F, light, overlay);
        }
        if (nU0 >= 0) {
            emitQuad(m, pose, vc, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0,
                    nU0, nV0, nU1, nV1, 0.0F, 0.0F, -1.0F, light, overlay);
        }
        if (sU0 >= 0) {
            emitQuad(m, pose, vc, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1,
                    sU0, sV0, sU1, sV1, 0.0F, 0.0F, 1.0F, light, overlay);
        }
        if (wU0 >= 0) {
            emitQuad(m, pose, vc, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1,
                    wU0, wV0, wU1, wV1, -1.0F, 0.0F, 0.0F, light, overlay);
        }
        if (eU0 >= 0) {
            emitQuad(m, pose, vc, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0,
                    eU0, eV0, eU1, eV1, 1.0F, 0.0F, 0.0F, light, overlay);
        }
    }

    private static void emitQuad(
            Matrix4f m, PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0Px, float v0Px, float u1Px, float v1Px,
            float nx, float ny, float nz,
            int light, int overlay) {
        float u0 = u0Px / ATLAS_SIZE;
        float v0 = v0Px / ATLAS_SIZE;
        float u1 = u1Px / ATLAS_SIZE;
        float v1 = v1Px / ATLAS_SIZE;
        vc.addVertex(m, x0, y0, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(m, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(m, x2, y2, z2).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(m, x3, y3, z3).setColor(255, 255, 255, 255).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
