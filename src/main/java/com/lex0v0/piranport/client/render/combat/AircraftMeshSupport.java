package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

// 敌我共享轻量化 UV 3D 舰载机几何助手（零 GeckoLib）：服务空中编队（1.0x）与友军/深海航母甲板停机（0.35x）；机首朝 +Z。
public final class AircraftMeshSupport {
    public static final ResourceLocation TEX_FRIENDLY_FIGHTER = ProjectileModelSupport.combatTex("aircraft_fighter.png");
    public static final ResourceLocation TEX_FRIENDLY_BOMBER = ProjectileModelSupport.combatTex("aircraft_bomber.png");
    public static final ResourceLocation TEX_FRIENDLY_TORPEDO = ProjectileModelSupport.combatTex("aircraft_torpedo_bomber.png");
    public static final ResourceLocation TEX_FRIENDLY_RECON = ProjectileModelSupport.combatTex("aircraft_recon.png");
    public static final ResourceLocation TEX_ABYSSAL_WING = ProjectileModelSupport.combatTex("aircraft_abyssal.png");
    public static final ResourceLocation TEX_AERIAL_DUMMY = ProjectileModelSupport.combatTex("aerial_target_dummy.png");

    private static final RiggingAssetRegistry.AircraftVisualDef TARGET_DUMMY_VISUAL =
            new RiggingAssetRegistry.AircraftVisualDef(0.95F, 0.72F, 0xFFDCE4EC, 0xFF3E7CB1, 0xFFFF8C2E,
                    0.0F, 0.0F, 0.0F, 1.0F, null);

    private AircraftMeshSupport() {}

    public static ResourceLocation preferredTexture(AircraftRole role, boolean hostile) {
        if (hostile) return TEX_ABYSSAL_WING;
        AircraftRole safe = role == null ? AircraftRole.FIGHTER : role;
        return switch (safe) {
            case FIGHTER -> TEX_FRIENDLY_FIGHTER;
            case BOMBER -> TEX_FRIENDLY_BOMBER;
            case TORPEDO_BOMBER -> TEX_FRIENDLY_TORPEDO;
            case RECONNAISSANCE -> TEX_FRIENDLY_RECON;
        };
    }

    public static ResourceLocation resolveTexture(AircraftRole role, boolean hostile,
                                                  Predicate<ResourceLocation> textureAvailable) {
        ResourceLocation preferred = preferredTexture(role, hostile);
        return textureAvailable.test(preferred) ? preferred : RenderPrimitives.WHITE_TEX;
    }

    public static ResourceLocation resolveLiveTexture(AircraftRole role, boolean hostile) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return RenderPrimitives.WHITE_TEX;
        return resolveTexture(role, hostile, loc -> mc.getResourceManager().getResource(loc).isPresent());
    }

    public static ResourceLocation resolveTargetDummyTexture(Predicate<ResourceLocation> textureAvailable) {
        return textureAvailable.test(TEX_AERIAL_DUMMY) ? TEX_AERIAL_DUMMY : RenderPrimitives.WHITE_TEX;
    }

    public static ResourceLocation resolveLiveTargetDummyTexture() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return RenderPrimitives.WHITE_TEX;
        return resolveTargetDummyTexture(loc -> mc.getResourceManager().getResource(loc).isPresent());
    }

    public static void renderTargetDrone(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        ResourceLocation tex = resolveLiveTargetDummyTexture();
        boolean textured = !RenderPrimitives.WHITE_TEX.equals(tex);
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(tex));
        drawSinglePlane(poseStack.last(), vc, TARGET_DUMMY_VISUAL, AircraftRole.FIGHTER, false, 1.0F, packedLight, textured, true);
    }

    public static void renderSinglePlane(PoseStack poseStack,
                                         MultiBufferSource bufferSource,
                                         RiggingAssetRegistry.AircraftVisualDef visual,
                                         AircraftRole role,
                                         boolean hostile,
                                         float alpha,
                                         int packedLight,
                                         float scale,
                                         boolean spinningPropeller) {
        ResourceLocation tex = resolveLiveTexture(role, hostile);
        boolean textured = !RenderPrimitives.WHITE_TEX.equals(tex);
        RenderType rt = alpha < 0.99F
                ? RenderType.entityTranslucent(tex)
                : RenderType.entityCutoutNoCull(tex);
        VertexConsumer vc = bufferSource.getBuffer(rt);
        poseStack.pushPose();
        try {
            if (Math.abs(scale - 1.0F) > 1.0E-3F) {
                poseStack.scale(scale, scale, scale);
            }
            drawSinglePlane(poseStack.last(), vc, visual, role, hostile, alpha, packedLight, textured, spinningPropeller);
        } finally {
            poseStack.popPose();
        }
    }

    public static void drawSinglePlane(PoseStack.Pose pose,
                                       VertexConsumer vc,
                                       RiggingAssetRegistry.AircraftVisualDef visual,
                                       AircraftRole role,
                                       boolean hostile,
                                       float alpha,
                                       int light,
                                       boolean textured,
                                       boolean spinningPropeller) {
        float span = visual.wingSpan();
        float length = visual.bodyLength();
        int bodyColor = applyAlpha(textured ? 0xFFFFFFFF : visual.bodyColor(), alpha);
        int wingColor = applyAlpha(textured ? 0xFFFFFFFF : visual.wingColor(), alpha);
        int accentColor = applyAlpha(textured ? 0xFFFFFFFF : visual.accentColor(), alpha);
        int darkColor = applyAlpha(textured ? 0xFFD8E0E8 : darken(visual.bodyColor(), 0.72F), alpha);

        // 流线型机身（后窄前宽 + 机首整流罩）
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.055F, 0.055F, -length,
                0.115F, 0.105F, length * 0.42F,
                0.0F, 0.0F, 0.50F, 0.25F, 0.50F, 0.0F, 0.75F, 0.25F, bodyColor, light);
        ProjectileModelSupport.drawZFrustum(pose, vc,
                0.115F, 0.105F, length * 0.42F,
                0.055F, 0.055F, length,
                0.50F, 0.0F, 0.75F, 0.25F, 0.75F, 0.0F, 1.0F, 0.25F, darkColor, light);

        // 主翼（深海机采用后掠蝠翼分段，友军采用平直/微梯形舰载机主翼；UV 严对齐 64x64 整数像素网格零溢色）
        if (hostile) {
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -span * 0.55F, -0.025F, -0.14F, span * 0.55F, 0.035F, 0.22F,
                    0.0F, 0.25F, 0.75F, 0.5625F, wingColor, light);
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -span, -0.015F, -0.34F, -span * 0.50F, 0.030F, 0.06F,
                    0.0F, 0.25F, 0.50F, 0.5625F, wingColor, light);
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    span * 0.50F, -0.015F, -0.34F, span, 0.030F, 0.06F,
                    0.50F, 0.25F, 1.0F, 0.5625F, wingColor, light);
        } else {
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -span, -0.028F, -0.16F, span, 0.035F, 0.24F,
                    0.0F, 0.25F, 1.0F, 0.5625F, wingColor, light);
            // 翼尖色带点缀
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -span, -0.024F, -0.14F, -span * 0.84F, 0.038F, 0.20F,
                    0.0F, 0.5625F, 0.25F, 0.75F, accentColor, light);
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    span * 0.84F, -0.024F, -0.14F, span, 0.038F, 0.20F,
                    0.0F, 0.5625F, 0.25F, 0.75F, accentColor, light);
        }

        // 水平尾翼与垂直尾翼
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -0.34F, 0.005F, -length, 0.34F, 0.048F, -length + 0.19F,
                0.25F, 0.5625F, 0.50F, 0.75F, wingColor, light);
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -0.028F, 0.045F, -length, 0.028F, 0.27F, -length + 0.21F,
                0.50F, 0.5625F, 0.75F, 0.8125F, accentColor, light);

        // 座舱玻璃
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -0.075F, 0.095F, 0.02F, 0.075F, 0.175F, 0.34F,
                0.75F, 0.5625F, 1.0F, 0.8125F, accentColor, light);

        // 螺旋桨桨盘（空中飞行高亮展开，甲板停机收敛为静态桨叶）
        float propSpan = spinningPropeller ? 0.20F : 0.14F;
        ProjectileModelSupport.drawBoxUv(pose, vc,
                -propSpan, -0.022F, length - 0.02F, propSpan, 0.022F, length + 0.03F,
                0.75F, 0.8125F, 1.0F, 1.0F, darkColor, light);
        if (spinningPropeller) {
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -0.022F, -propSpan, length - 0.02F, 0.022F, propSpan, length + 0.03F,
                    0.75F, 0.8125F, 1.0F, 1.0F, darkColor, light);
        }

        // 腹挂弹药（轰炸机/鱼雷机挂弹区分，战斗机/侦察机保持洁净）
        if (role == AircraftRole.TORPEDO_BOMBER) {
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -0.042F, -0.155F, -0.26F, 0.042F, -0.085F, 0.32F,
                    0.0F, 0.8125F, 0.50F, 1.0F, darkColor, light);
        } else if (role == AircraftRole.BOMBER) {
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    -0.28F, -0.115F, -0.10F, -0.18F, -0.035F, 0.14F,
                    0.0F, 0.8125F, 0.50F, 1.0F, darkColor, light);
            ProjectileModelSupport.drawBoxUv(pose, vc,
                    0.18F, -0.115F, -0.10F, 0.28F, -0.035F, 0.14F,
                    0.0F, 0.8125F, 0.50F, 1.0F, darkColor, light);
        }
    }

    private static int applyAlpha(int argb, float alpha) {
        int baseA = (argb >>> 24) & 0xFF;
        int scaledA = Math.clamp(Math.round(baseA * Math.clamp(alpha, 0.0F, 1.0F)), 0, 255);
        return (scaledA << 24) | (argb & 0x00FFFFFF);
    }

    private static int darken(int argb, float factor) {
        int r = Math.clamp(Math.round(((argb >> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp(Math.round(((argb >> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
