package com.lex0v0.piranport.client.render.aircraft;

import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.entity.aircraft.NavalAircraftEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

// 舰载机程序化几何渲染器（零 GeckoLib）：区分玩家四型机与深海机配色/翼型，并按战斗血量分段绘 1–3 架 V 字编队视觉僚机。
public final class NavalAircraftRenderer extends EntityRenderer<NavalAircraftEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public NavalAircraftRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45F;
    }

    @Override
    public void render(NavalAircraftEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        float yaw = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float roll = entity.getBankRoll(partialTick);
        poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));

        int wingmen = Math.clamp(entity.visualWingmenCount(), 1, 3);
        AircraftRole role = entity.role();
        boolean hostile = entity.isHostile();
        int bodyColor = resolveBodyColor(role, hostile);
        int wingColor = resolveWingColor(role, hostile);
        int accentColor = resolveAccentColor(role, hostile);

        VertexConsumer vc = buffer.getBuffer(RenderType.entitySolid(WHITE_TEX));
        drawSinglePlane(poseStack, vc, packedLight, role, bodyColor, wingColor, accentColor);

        if (wingmen >= 2) {
            poseStack.pushPose();
            poseStack.translate(-1.35F, 0.12F, -1.15F);
            poseStack.scale(0.88F, 0.88F, 0.88F);
            drawSinglePlane(poseStack, vc, packedLight, role, bodyColor, wingColor, accentColor);
            poseStack.popPose();
        }
        if (wingmen >= 3) {
            poseStack.pushPose();
            poseStack.translate(1.35F, 0.12F, -1.15F);
            poseStack.scale(0.88F, 0.88F, 0.88F);
            drawSinglePlane(poseStack, vc, packedLight, role, bodyColor, wingColor, accentColor);
            poseStack.popPose();
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private static void drawSinglePlane(PoseStack poseStack, VertexConsumer vc, int light,
                                        AircraftRole role, int bodyColor, int wingColor, int accentColor) {
        Matrix4f mat = poseStack.last().pose();
        float span = switch (role) {
            case BOMBER -> 1.15F;
            case TORPEDO_BOMBER -> 0.98F;
            case RECONNAISSANCE -> 0.92F;
            case FIGHTER -> 0.82F;
        };
        float length = role == AircraftRole.BOMBER ? 0.78F : 0.68F;
        // 机身
        drawBox(mat, vc, light, -0.11F, -0.09F, -length, 0.11F, 0.10F, length, bodyColor);
        // 机翼
        drawBox(mat, vc, light, -span, -0.03F, -0.18F, span, 0.04F, 0.24F, wingColor);
        // 水平尾翼
        drawBox(mat, vc, light, -0.34F, 0.00F, -length, 0.34F, 0.05F, -length + 0.18F, wingColor);
        // 垂直尾翼
        drawBox(mat, vc, light, -0.03F, 0.05F, -length, 0.03F, 0.28F, -length + 0.20F, accentColor);
        // 座舱/机首点缀
        drawBox(mat, vc, light, -0.08F, 0.09F, 0.05F, 0.08F, 0.17F, 0.34F, accentColor);
    }

    private static int resolveBodyColor(AircraftRole role, boolean hostile) {
        if (hostile) {
            return role == AircraftRole.FIGHTER ? 0xFF2E2738 : 0xFF3A1E2A;
        }
        return switch (role) {
            case FIGHTER -> 0xFF4C6886;
            case BOMBER -> 0xFF566B53;
            case TORPEDO_BOMBER -> 0xFF3E5F74;
            case RECONNAISSANCE -> 0xFF456D65;
        };
    }

    private static int resolveWingColor(AircraftRole role, boolean hostile) {
        if (hostile) {
            return role == AircraftRole.FIGHTER ? 0xFF4B375C : 0xFF5D2638;
        }
        return switch (role) {
            case FIGHTER -> 0xFF7B9AB8;
            case BOMBER -> 0xFF798F73;
            case TORPEDO_BOMBER -> 0xFF618AA4;
            case RECONNAISSANCE -> 0xFF70A298;
        };
    }

    private static int resolveAccentColor(AircraftRole role, boolean hostile) {
        if (hostile) return 0xFFE6485A;
        return switch (role) {
            case FIGHTER -> 0xFF5CE1FF;
            case BOMBER -> 0xFFFFB64D;
            case TORPEDO_BOMBER -> 0xFF49E0B8;
            case RECONNAISSANCE -> 0xFF8CFF9E;
        };
    }

    private static void drawBox(Matrix4f mat, VertexConsumer vc, int light,
                                float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        quad(mat, vc, light, r, g, b, a, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0);
        quad(mat, vc, light, r, g, b, a, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0);
        quad(mat, vc, light, r, g, b, a, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1);
        quad(mat, vc, light, r, g, b, a, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1);
        quad(mat, vc, light, r, g, b, a, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0);
        quad(mat, vc, light, r, g, b, a, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0);
    }

    private static void quad(Matrix4f mat, VertexConsumer vc, int light,
                             int r, int g, int b, int a,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz) {
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalAircraftEntity entity) {
        return WHITE_TEX;
    }
}
