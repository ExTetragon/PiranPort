package com.lex0v0.piranport.client.render.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

// 港区独立 NPC 渲染器：共用 port_humanoid_slim.geo.json，动态支持秘书舰/主厨换肤、缺失贴图回退与 WeakHashMap 零泄露缓存。
public final class PortNpcRenderer extends EntityRenderer<AbstractPortNpcEntity> {
    public static final ResourceLocation DEFAULT_GEO =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/npc/port_humanoid_slim.geo.json");
    public static final ResourceLocation DEFAULT_TEX =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/npc/port_yubari.png");
    public static final ResourceLocation DEFAULT_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_humanoid.animation.json");
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private static final Map<AbstractPortNpcEntity, PortNpcGeoAnimatable> ANIMATABLES = new WeakHashMap<>();
    private static Object bakedModels;
    private static Object bakedAnimations;

    private final GeoObjectRenderer<PortNpcGeoAnimatable> geoRenderer = new PortNpcGeoObjectRenderer();

    public PortNpcRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45F;
    }

    public static void clearCache() {
        ANIMATABLES.clear();
    }

    private static void refreshCache(Object models, Object animations) {
        if (models == bakedModels && animations == bakedAnimations) return;
        ANIMATABLES.clear();
        bakedModels = models;
        bakedAnimations = animations;
    }

    private static ResourceLocation resolveExistingTexture(ResourceLocation candidate) {
        if (candidate == null) return DEFAULT_TEX;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getResourceManager().getResource(candidate).isPresent()) {
            return candidate;
        }
        return DEFAULT_TEX;
    }

    @Override
    public void render(AbstractPortNpcEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        ResourceLocation geo = entity.geoModelLocation();
        ResourceLocation tex = resolveExistingTexture(entity.skinTextureLocation());
        ResourceLocation anim = entity.animationLocation();

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        float headPitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float relHeadYawRad = -Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F) * Mth.DEG_TO_RAD;
        float headPitchRad = -Mth.clamp(headPitch, -35.0F, 35.0F) * Mth.DEG_TO_RAD;

        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            var models = GeckoLibCache.getBakedModels();
            refreshCache(models, GeckoLibCache.getBakedAnimations());
            boolean geoPresent = models.containsKey(geo);
            ResourceLocation effectiveGeo = geoPresent ? geo : DEFAULT_GEO;
            ResourceLocation effectiveTex = geoPresent ? tex : DEFAULT_TEX;
            ResourceLocation effectiveAnim = geoPresent ? anim : DEFAULT_ANIM;
            if (models.containsKey(effectiveGeo)) {
                PortNpcGeoAnimatable animatable = ANIMATABLES.get(entity);
                if (animatable == null
                        || !animatable.geoModel().equals(effectiveGeo)
                        || !animatable.animation().equals(effectiveAnim)) {
                    animatable = new PortNpcGeoAnimatable(effectiveGeo, effectiveTex, effectiveAnim);
                    ANIMATABLES.put(entity, animatable);
                }
                animatable.updateFrameState(effectiveGeo, effectiveTex, effectiveAnim, relHeadYawRad, headPitchRad);
                RenderType renderType = RenderType.entityCutoutNoCull(effectiveTex);
                VertexConsumer buffer = bufferSource.getBuffer(renderType);
                geoRenderer.render(poseStack, animatable, bufferSource, renderType, buffer, packedLight, partialTick);
            } else {
                renderFallbackNpc(poseStack, bufferSource, packedLight);
            }
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static void renderFallbackNpc(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        drawBox(pose, vc, -0.22F, 0.0F, -0.14F, 0.22F, 1.48F, 0.14F, 0xFF1F4B78, packedLight);
        drawBox(pose, vc, -0.22F, 1.48F, -0.22F, 0.22F, 1.94F, 0.22F, 0xFFF2DEC8, packedLight);
    }

    private static void drawBox(PoseStack.Pose pose, VertexConsumer vc,
                                float x0, float y0, float z0, float x1, float y1, float z1, int color, int light) {
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, color, light);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, color, light);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, color, light);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, color, light);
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
    public ResourceLocation getTextureLocation(AbstractPortNpcEntity entity) {
        return resolveExistingTexture(entity.skinTextureLocation());
    }

    private static final class PortNpcGeoObjectRenderer extends GeoObjectRenderer<PortNpcGeoAnimatable> {
        PortNpcGeoObjectRenderer() {
            super(new PortNpcGeoModel());
        }

        @Override
        public void preRender(PoseStack poseStack, PortNpcGeoAnimatable animatable, BakedGeoModel model,
                              @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                              boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender, partialTick, packedLight, packedOverlay);
        }
    }
}
