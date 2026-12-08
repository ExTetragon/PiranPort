package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.PiranPort;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

// 0.5.2-E 轻量化带贴图 3D 投射物几何绘制助手（零 WHITE_TEX、零 GeckoLib 开销，适配高并发齐射帧率）。
public final class ProjectileModelSupport {
    public static final ResourceLocation MUZZLE_FLASH_TEX =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/combat/muzzle_flash.png");

    private ProjectileModelSupport() {}

    public static ResourceLocation combatTex(String file) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/combat/" + file);
    }

    public static void quadUv(PoseStack.Pose pose, VertexConsumer vc,
                              float x0, float y0, float z0, float u0, float v0,
                              float x1, float y1, float z1, float u1, float v1,
                              float x2, float y2, float z2, float u2, float v2,
                              float x3, float y3, float z3, float u3, float v3,
                              float nx, float ny, float nz, int argb, int light) {
        vc.addVertex(pose, x0, y0, z0).setColor(argb).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(argb).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(argb).setUv(u2, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(argb).setUv(u3, v3).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    // 沿 Z 轴（z0=尾 -> z1=头）绘制带独立端面 UV 的棱台/流线弹体，u 轴沿弹长方向映射。
    public static void drawZFrustum(PoseStack.Pose pose, VertexConsumer vc,
                                    float halfW0, float halfH0, float z0,
                                    float halfW1, float halfH1, float z1,
                                    float su0, float sv0, float su1, float sv1,
                                    float cu0, float cv0, float cu1, float cv1,
                                    int argb, int light) {
        // +Y 顶面
        quadUv(pose, vc,
                -halfW0, halfH0, z0, su0, sv0,
                halfW0, halfH0, z0, su0, sv1,
                halfW1, halfH1, z1, su1, sv1,
                -halfW1, halfH1, z1, su1, sv0,
                0.0F, 1.0F, 0.0F, argb, light);
        // -Y 底面
        quadUv(pose, vc,
                halfW0, -halfH0, z0, su0, sv0,
                -halfW0, -halfH0, z0, su0, sv1,
                -halfW1, -halfH1, z1, su1, sv1,
                halfW1, -halfH1, z1, su1, sv0,
                0.0F, -1.0F, 0.0F, argb, light);
        // -X 左舷
        quadUv(pose, vc,
                -halfW0, -halfH0, z0, su0, sv0,
                -halfW0, halfH0, z0, su0, sv1,
                -halfW1, halfH1, z1, su1, sv1,
                -halfW1, -halfH1, z1, su1, sv0,
                -1.0F, 0.0F, 0.0F, argb, light);
        // +X 右舷
        quadUv(pose, vc,
                halfW0, halfH0, z0, su0, sv0,
                halfW0, -halfH0, z0, su0, sv1,
                halfW1, -halfH1, z1, su1, sv1,
                halfW1, halfH1, z1, su1, sv0,
                1.0F, 0.0F, 0.0F, argb, light);
        // +Z 前端面
        if (halfW1 > 1.0E-4F && halfH1 > 1.0E-4F) {
            quadUv(pose, vc,
                    -halfW1, -halfH1, z1, cu0, cv0,
                    halfW1, -halfH1, z1, cu1, cv0,
                    halfW1, halfH1, z1, cu1, cv1,
                    -halfW1, halfH1, z1, cu0, cv1,
                    0.0F, 0.0F, 1.0F, argb, light);
        }
        // -Z 后端面
        if (halfW0 > 1.0E-4F && halfH0 > 1.0E-4F) {
            quadUv(pose, vc,
                    halfW0, -halfH0, z0, cu0, cv0,
                    -halfW0, -halfH0, z0, cu1, cv0,
                    -halfW0, halfH0, z0, cu1, cv1,
                    halfW0, halfH0, z0, cu0, cv1,
                    0.0F, 0.0F, -1.0F, argb, light);
        }
    }

    public static void drawBoxUv(PoseStack.Pose pose, VertexConsumer vc,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 float u0, float v0, float u1, float v1, int argb, int light) {
        quadUv(pose, vc, x0, y0, z1, u0, v0, x1, y0, z1, u1, v0, x1, y1, z1, u1, v1, x0, y1, z1, u0, v1, 0, 0, 1, argb, light);
        quadUv(pose, vc, x1, y0, z0, u0, v0, x0, y0, z0, u1, v0, x0, y1, z0, u1, v1, x1, y1, z0, u0, v1, 0, 0, -1, argb, light);
        quadUv(pose, vc, x0, y0, z0, u0, v0, x0, y0, z1, u1, v0, x0, y1, z1, u1, v1, x0, y1, z0, u0, v1, -1, 0, 0, argb, light);
        quadUv(pose, vc, x1, y0, z1, u0, v0, x1, y0, z0, u1, v0, x1, y1, z0, u1, v1, x1, y1, z1, u0, v1, 1, 0, 0, argb, light);
        quadUv(pose, vc, x0, y1, z1, u0, v0, x1, y1, z1, u1, v0, x1, y1, z0, u1, v1, x0, y1, z0, u0, v1, 0, 1, 0, argb, light);
        quadUv(pose, vc, x0, y0, z0, u0, v0, x1, y0, z0, u1, v0, x1, y0, z1, u1, v1, x0, y0, z1, u0, v1, 0, -1, 0, argb, light);
    }

    // 十字交叉发光片：用于曳光尾迹与火箭尾焰。
    public static void drawCrossedTrailZ(PoseStack.Pose pose, VertexConsumer vc,
                                         float halfW, float zTail, float zHead,
                                         float u0, float v0, float u1, float v1,
                                         int argb, int light) {
        quadUv(pose, vc,
                -halfW, 0.0F, zTail, u0, v0,
                halfW, 0.0F, zTail, u0, v1,
                halfW, 0.0F, zHead, u1, v1,
                -halfW, 0.0F, zHead, u1, v0,
                0.0F, 1.0F, 0.0F, argb, light);
        quadUv(pose, vc,
                0.0F, -halfW, zTail, u0, v0,
                0.0F, halfW, zTail, u0, v1,
                0.0F, halfW, zHead, u1, v1,
                0.0F, -halfW, zHead, u1, v0,
                1.0F, 0.0F, 0.0F, argb, light);
    }

    // 三轴交叉星芒炮口闪光（同 tick 齐亮，视角无关）。
    public static void drawMuzzleStar(PoseStack.Pose pose, VertexConsumer vc,
                                      float cx, float cy, float cz, float radius, int argb, int light) {
        quadUv(pose, vc,
                cx - radius, cy - radius, cz, 0, 0,
                cx + radius, cy - radius, cz, 1, 0,
                cx + radius, cy + radius, cz, 1, 1,
                cx - radius, cy + radius, cz, 0, 1,
                0, 0, -1, argb, light);
        float len = radius * 1.45F;
        quadUv(pose, vc,
                cx - radius * 0.72F, cy, cz + radius * 0.25F, 0, 0,
                cx + radius * 0.72F, cy, cz + radius * 0.25F, 1, 0,
                cx + radius * 0.72F, cy, cz - len, 1, 1,
                cx - radius * 0.72F, cy, cz - len, 0, 1,
                0, 1, 0, argb, light);
        quadUv(pose, vc,
                cx, cy - radius * 0.72F, cz + radius * 0.25F, 0, 0,
                cx, cy + radius * 0.72F, cz + radius * 0.25F, 1, 0,
                cx, cy + radius * 0.72F, cz - len, 1, 1,
                cx, cy - radius * 0.72F, cz - len, 0, 1,
                1, 0, 0, argb, light);
    }
}
