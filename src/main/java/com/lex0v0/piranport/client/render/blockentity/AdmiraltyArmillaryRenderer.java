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
import org.joml.Quaternionf;

/** 提督府世界模型与物品共用的银色子午环和黄铜刻度环。 */
public final class AdmiraltyArmillaryRenderer {
    // 环半径表示正多边形的内切圆半径。顶点半径还要除以 cos(π / 边数)。
    public static final float GLOBE_MAX_HORIZ_RADIUS_PX = 5.883F;
    public static final float MERIDIAN_INNER_RADIUS_PX = 6.125F;
    public static final float MERIDIAN_OUTER_RADIUS_PX = 6.65F;
    public static final float MERIDIAN_HALF_WIDTH_PX = 0.42F;
    public static final float ECLIPTIC_INNER_RADIUS_PX = 7.06F;
    public static final float ECLIPTIC_OUTER_RADIUS_PX = 7.31F;
    public static final float ECLIPTIC_HALF_HEIGHT_PX = 0.40F;
    static final int MERIDIAN_SIDES = 16;
    static final int ECLIPTIC_SIDES = 8;

    public static final float MERIDIAN_SPIN_DEG_PER_TICK = 1.15F;
    public static final float ECLIPTIC_SPIN_DEG_PER_TICK = -0.80F;
    public static final float ECLIPTIC_BASE_TILT_DEG = 0.0F;
    public static final float ECLIPTIC_NUTATION_AMP_DEG = 5.5F;
    // 两环自转和章动在一小时内都完成整圈，物品计时按两小时回绕。
    static final int WORLD_PERIOD_TICKS = 72_000;
    static final int ITEM_PERIOD_TICKS = 2 * WORLD_PERIOD_TICKS;
    public static final float ECLIPTIC_NUTATION_RAD_PER_TICK = (float) (Math.TAU * 367 / WORLD_PERIOD_TICKS);

    private static final float ATLAS_SIZE = 64.0F;
    private static final float PX = 1.0F / 16.0F;
    private static final ResourceLocation ATLAS_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/admiralty_atlas.png");

    private AdmiraltyArmillaryRenderer() {}

    /** 物品栏/手持/展示框通用流畅动画时基（20 tick/s，2 小时安全取模防浮点精度衰减）。 */
    public static float clientGuiAnimationTicks() {
        return (Util.getMillis() % (ITEM_PERIOD_TICKS * 50L)) / 50.0F;
    }

    /** 计算内层竖向子午环的 Y 轴自转角（度，[0, 360)），供渲染与单测共用。 */
    public static float computeMeridianYawDegrees(float timeTicks, float phaseOffset) {
        return wrap360(timeTicks * MERIDIAN_SPIN_DEG_PER_TICK + phaseOffset * 57.29578F);
    }

    /** 计算外层黄道环的 Y 轴反旋角（度，[0, 360)），供渲染与单测共用。 */
    public static float computeEclipticYawDegrees(float timeTicks, float phaseOffset) {
        return wrap360(timeTicks * ECLIPTIC_SPIN_DEG_PER_TICK - phaseOffset * 41.0F);
    }

    /** 计算外层黄道环的 X 轴倾角（度，以水平面为基准做缓慢章动），供渲染与单测共用。 */
    public static float computeEclipticTiltDegrees(float timeTicks, float phaseOffset) {
        return ECLIPTIC_BASE_TILT_DEG
                + Mth.sin(timeTicks * ECLIPTIC_NUTATION_RAD_PER_TICK + phaseOffset) * ECLIPTIC_NUTATION_AMP_DEG;
    }

    private static float wrap360(float deg) {
        float m = deg % 360.0F;
        return m < 0.0F ? m + 360.0F : m;
    }

    /**
     * 以当前方块中心 (0.5, 0.5, 0.5) 为轴心绘制银色子午环与黄铜刻度环。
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

        // 竖向银色子午环绕极轴正转。
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(meridianYaw));
        MERIDIAN.draw(poseStack, vc, packedLight, packedOverlay);
        poseStack.popPose();

        // XY 环转入赤道面，再叠加轻微章动和反旋。
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(eclipticYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F + eclipticTilt));
        ECLIPTIC.draw(poseStack, vc, packedLight, packedOverlay);
        poseStack.popPose();

        poseStack.popPose();
    }

    private static final Band MERIDIAN = new Band(MERIDIAN_SIDES, MERIDIAN_INNER_RADIUS_PX,
            MERIDIAN_OUTER_RADIUS_PX, MERIDIAN_HALF_WIDTH_PX, 36, 5);
    private static final Band ECLIPTIC = new Band(ECLIPTIC_SIDES, ECLIPTIC_INNER_RADIUS_PX,
            ECLIPTIC_OUTER_RADIUS_PX, ECLIPTIC_HALF_HEIGHT_PX, 44, 12);

    /** 在 XY 平面拼接梯形环段。相邻斜切端共用角点，只画正反面及内外壁。 */
    private static final class Band {
        private final int sides;
        private final float inner, outer, inHalf, outHalf, depth;
        private final int row, texels;
        private final Quaternionf step;

        Band(int sides, float innerPx, float outerPx, float halfDepthPx, int row, int texels) {
            this.sides = sides;
            this.inner = innerPx * PX;
            this.outer = outerPx * PX;
            float slope = (float) Math.tan(Math.PI / sides);
            this.inHalf = inner * slope;
            this.outHalf = outer * slope;
            this.depth = halfDepthPx * PX;
            this.row = row;
            this.texels = texels;
            this.step = Axis.ZP.rotationDegrees(360.0F / sides);
        }

        void draw(PoseStack stack, VertexConsumer vc, int light, int overlay) {
            // 调用方分别 push / pop 两个环，段间旋转不影响另一个环或后续渲染。
            for (int i = 0; i < sides; i++) {
                PoseStack.Pose p = stack.last();
                Matrix4f m = p.pose();
                int u = 34 + i % (17 - texels);
                int end = u + texels;
                emitQuad(m, p, vc, inner, -inHalf, depth, outer, -outHalf, depth,
                        outer, outHalf, depth, inner, inHalf, depth,
                        u, row, end, row + 2, 0, 0, 1, light, overlay);
                emitQuad(m, p, vc, outer, -outHalf, -depth, inner, -inHalf, -depth,
                        inner, inHalf, -depth, outer, outHalf, -depth,
                        u, row + 2, end, row, 0, 0, -1, light, overlay);
                emitQuad(m, p, vc, outer, -outHalf, depth, outer, -outHalf, -depth,
                        outer, outHalf, -depth, outer, outHalf, depth,
                        u, row, end, row + 2, 1, 0, 0, light, overlay);
                emitQuad(m, p, vc, inner, -inHalf, -depth, inner, -inHalf, depth,
                        inner, inHalf, depth, inner, inHalf, -depth,
                        u, row + 2, end, row, -1, 0, 0, light, overlay);
                stack.mulPose(step);
            }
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
