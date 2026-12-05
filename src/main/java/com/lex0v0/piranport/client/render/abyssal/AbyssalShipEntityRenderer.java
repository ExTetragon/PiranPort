package com.lex0v0.piranport.client.render.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipClientVisualSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipVisual;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.Color;

// 深海人形与演习标靶统一客户端渲染器：以 GeoObjectRenderer 包装纯 PathfinderMob，烘焙资产缺失时安全回退至对应几何占位体。
public final class AbyssalShipEntityRenderer extends EntityRenderer<AbstractNavalSurfaceEntity> {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final ResourceLocation SURFACE_SHIP_ANIM = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "animations/abyssal/naval_surface_ship.animation.json");
    private static final ResourceLocation HUMANOID_ANIM = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "animations/abyssal/naval_humanoid.animation.json");

    public static final ResourceLocation DUMMY_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/target_dummy.geo.json");
    public static final ResourceLocation DUMMY_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/target_dummy.png");

    public static final ResourceLocation CRUISER_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_cruiser.geo.json");
    public static final ResourceLocation CRUISER_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_cruiser.png");

    public static final ResourceLocation LIGHT_CARRIER_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_light_carrier.geo.json");
    public static final ResourceLocation LIGHT_CARRIER_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_light_carrier.png");

    public static final ResourceLocation SUPPLY_SHIP_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_supply_ship.geo.json");
    public static final ResourceLocation SUPPLY_SHIP_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_supply_ship.png");

    public static final ResourceLocation DESTROYER_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_destroyer.geo.json");
    public static final ResourceLocation DESTROYER_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_destroyer.png");

    public static final ResourceLocation LIGHT_CRUISER_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_light_cruiser.geo.json");
    public static final ResourceLocation LIGHT_CRUISER_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_light_cruiser.png");

    public static final ResourceLocation BATTLECRUISER_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_battlecruiser.geo.json");
    public static final ResourceLocation BATTLECRUISER_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_battlecruiser.png");

    public static final ResourceLocation SUBMARINE_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_submarine.geo.json");
    public static final ResourceLocation SUBMARINE_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_submarine.png");

    public static final ResourceLocation BATTLESHIP_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_battleship.geo.json");
    public static final ResourceLocation BATTLESHIP_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_battleship.png");

    public static final ResourceLocation CARRIER_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_carrier.geo.json");
    public static final ResourceLocation CARRIER_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_carrier.png");

    public static final ResourceLocation FORTRESS_TURRET_GEO = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "geo/abyssal/abyssal_fortress_turret.geo.json");
    public static final ResourceLocation FORTRESS_TURRET_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/abyssal_fortress_turret.png");
    public static final ResourceLocation BOSS_PACHINA_TEX = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/abyssal/boss_pachina.png");
    private static final int RELAY_BEAM_HEIGHT = 96;

    private static final Map<Integer, AbyssalGeoAnimatable> ANIMATABLES = new HashMap<>();
    private static final Set<ResourceLocation> WARNED_MISSING_MODELS = new HashSet<>();
    private static Object bakedModels;
    private static Object bakedAnimations;

    private static void refreshBakedResources(Object models, Object animations) {
        if (models == bakedModels && animations == bakedAnimations) return;
        clearCache();
        WARNED_MISSING_MODELS.clear();
        bakedModels = models;
        bakedAnimations = animations;
    }

    private final ResourceLocation geoModel;
    private final ResourceLocation texture;
    private final ResourceLocation animation;
    private final boolean humanoid;
    private final boolean showPresetLabel;
    private final int fallbackColor;
    private final GeoObjectRenderer<AbyssalGeoAnimatable> geoRenderer;

    private AbyssalShipEntityRenderer(EntityRendererProvider.Context context,
                                      ResourceLocation geoModel, ResourceLocation texture,
                                      ResourceLocation animation, boolean humanoid,
                                      boolean showPresetLabel, int fallbackColor, float shadowRadius) {
        super(context);
        this.geoModel = geoModel;
        this.texture = texture;
        this.animation = animation;
        this.humanoid = humanoid;
        this.showPresetLabel = showPresetLabel;
        this.fallbackColor = fallbackColor;
        this.shadowRadius = shadowRadius;
        this.geoRenderer = new ShipGeoObjectRenderer();
    }

    public static AbyssalShipEntityRenderer targetDummy(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, DUMMY_GEO, DUMMY_TEX, SURFACE_SHIP_ANIM, false, true, 0xFF3E7CB1, 0.85F);
    }

    public static AbyssalShipEntityRenderer abyssalCruiser(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, CRUISER_GEO, CRUISER_TEX, HUMANOID_ANIM, true, false, 0xFF2B2D3A, 0.55F);
    }

    public static AbyssalShipEntityRenderer abyssalLightCarrier(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, LIGHT_CARRIER_GEO, LIGHT_CARRIER_TEX, HUMANOID_ANIM, true, false, 0xFF243044, 0.55F);
    }

    public static AbyssalShipEntityRenderer abyssalSupplyShip(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, SUPPLY_SHIP_GEO, SUPPLY_SHIP_TEX, HUMANOID_ANIM, true, false, 0xFFD9E6F2, 0.50F);
    }

    public static AbyssalShipEntityRenderer abyssalDestroyer(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, DESTROYER_GEO, DESTROYER_TEX, HUMANOID_ANIM, true, false, 0xFF262D3E, 0.48F);
    }

    public static AbyssalShipEntityRenderer abyssalLightCruiser(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, LIGHT_CRUISER_GEO, LIGHT_CRUISER_TEX, HUMANOID_ANIM, true, false, 0xFF243448, 0.52F);
    }

    public static AbyssalShipEntityRenderer abyssalBattlecruiser(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, BATTLECRUISER_GEO, BATTLECRUISER_TEX, HUMANOID_ANIM, true, false, 0xFF221E2E, 0.60F);
    }

    public static AbyssalShipEntityRenderer abyssalSubmarine(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, SUBMARINE_GEO, SUBMARINE_TEX, HUMANOID_ANIM, true, false, 0xFF163242, 0.45F);
    }

    public static AbyssalShipEntityRenderer abyssalBattleship(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, BATTLESHIP_GEO, BATTLESHIP_TEX, HUMANOID_ANIM, true, false, 0xFF211626, 0.68F);
    }

    public static AbyssalShipEntityRenderer abyssalCarrier(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, CARRIER_GEO, CARRIER_TEX, HUMANOID_ANIM, true, false, 0xFF201D3A, 0.66F);
    }

    public static AbyssalShipEntityRenderer abyssalFortressTurret(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, FORTRESS_TURRET_GEO, FORTRESS_TURRET_TEX, SURFACE_SHIP_ANIM, false, false, 0xFF2C3444, 0.90F);
    }

    public static AbyssalShipEntityRenderer abyssalDecisiveBoss(EntityRendererProvider.Context context) {
        return new AbyssalShipEntityRenderer(
                context, BATTLESHIP_GEO, BOSS_PACHINA_TEX, HUMANOID_ANIM, true, false, 0xFF3A1230, 0.95F);
    }

    @Override
    public boolean shouldRender(AbstractNavalSurfaceEntity entity, Frustum frustum, double camX, double camY, double camZ) {
        if (entity instanceof AbyssalFortressTurretEntity turret && turret.decisiveNodeBit() != 0) {
            AABB beamBox = entity.getBoundingBoxForCulling().expandTowards(0.0, RELAY_BEAM_HEIGHT + 2.0, 0.0).inflate(1.5);
            return frustum.isVisible(beamBox);
        }
        return super.shouldRender(entity, frustum, camX, camY, camZ);
    }

    public static void removeCached(int entityId) {
        ANIMATABLES.remove(entityId);
    }

    public static void clearCache() {
        ANIMATABLES.clear();
    }

    @Override
    public void render(AbstractNavalSurfaceEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        float headPitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float clampedTurretDeg = Mth.clamp(Mth.wrapDegrees(entity.turretYawDeg() - bodyYaw), -110.0F, 110.0F);
        float clampedHeadYawDeg = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F);
        float clampedHeadPitchDeg = Mth.clamp(headPitch, -35.0F, 35.0F);

        float relTurretRad = -clampedTurretDeg * Mth.DEG_TO_RAD;
        float relHeadYawRad = -clampedHeadYawDeg * Mth.DEG_TO_RAD;
        float headPitchRad = -clampedHeadPitchDeg * Mth.DEG_TO_RAD;
        boolean cruising = entity.getDeltaMovement().horizontalDistanceSqr() > 0.0009;
        boolean charging = entity.isChargingSalvo();

        ResourceLocation resolvedGeo = geoModel;
        ResourceLocation resolvedTex = texture;
        ResourceLocation resolvedAnim = animation;
        float resolvedScale = 1.0F;
        int resolvedTint = AbyssalShipVisual.DEFAULT_CHARGING_TINT;
        if (entity instanceof AbstractAbyssalShipEntity abyssal) {
            AbyssalShipClientVisualSpec clientVis = abyssal.activeClientVisual();
            if (clientVis != null) {
                AbyssalShipVisual vis = clientVis.visual();
                if (vis.geoModel() != null) resolvedGeo = vis.geoModel();
                if (vis.texture() != null) resolvedTex = vis.texture();
                if (vis.animation() != null) resolvedAnim = vis.animation();
                resolvedScale = vis.renderScale();
                resolvedTint = vis.chargingTintArgb();
            }
        }

        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            if (Math.abs(resolvedScale - 1.0F) > 1.0E-3F) {
                poseStack.scale(resolvedScale, resolvedScale, resolvedScale);
            }
            var models = GeckoLibCache.getBakedModels();
            refreshBakedResources(models, GeckoLibCache.getBakedAnimations());
            ResourceLocation activeGeo = models.containsKey(resolvedGeo) ? resolvedGeo
                    : (models.containsKey(geoModel) ? geoModel : null);
            if (activeGeo != null) {
                AbyssalGeoAnimatable animatable = ANIMATABLES.get(entity.getId());
                if (animatable == null || !animatable.matchesAssets(activeGeo, resolvedTex, resolvedAnim)) {
                    animatable = new AbyssalGeoAnimatable(activeGeo, resolvedTex, resolvedAnim);
                    ANIMATABLES.put(entity.getId(), animatable);
                }
                animatable.updateFrameState(cruising, charging, relTurretRad, relHeadYawRad, headPitchRad, resolvedTint);
                RenderType renderType = RenderType.entityCutoutNoCull(resolvedTex);
                VertexConsumer buffer = bufferSource.getBuffer(renderType);
                geoRenderer.render(poseStack, animatable, bufferSource, renderType, buffer, packedLight, partialTick);
            } else {
                if (WARNED_MISSING_MODELS.add(resolvedGeo)) {
                    ModLog.warn(ModLog.Event.ABYSSAL_COMBAT, "action", "fallback_missing_model", "model", resolvedGeo);
                }
                if (humanoid) {
                    renderFallbackHumanoid(poseStack, bufferSource, packedLight, charging ? 0xFFE04858 : fallbackColor);
                } else {
                    renderFallbackHull(poseStack, bufferSource, packedLight, charging ? 0xFFE04858 : fallbackColor);
                }
            }
        } finally {
            poseStack.popPose();
        }

        if (entity instanceof AbyssalFortressTurretEntity turret && turret.decisiveNodeBit() != 0) {
            DecisiveSubNodeType.fromBitMask(turret.decisiveNodeBit()).ifPresent(node -> {
                long gameTime = entity.level() != null ? entity.level().getGameTime() : 0L;
                poseStack.pushPose();
                poseStack.translate(-0.5, 1.5, -0.5);
                BeaconRenderer.renderBeaconBeam(
                        poseStack, bufferSource, BeaconRenderer.BEAM_LOCATION, partialTick,
                        1.0F, gameTime, 0, RELAY_BEAM_HEIGHT, node.beamColorArgb(), 0.16F, 0.24F);
                poseStack.popPose();
            });
        }
        if (showPresetLabel && entity instanceof NavalTargetDummyEntity dummy && shouldShowPresetTag(dummy)) {
            Component label = Component.translatable(dummy.preset().translationKey())
                    .append(Component.literal(" [" + (int) dummy.preset().armor() + "]"));
            renderNameTag(entity, label, poseStack, bufferSource, packedLight, partialTick);
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private boolean shouldShowPresetTag(NavalTargetDummyEntity dummy) {
        return entityRenderDispatcher.distanceToSqr(dummy) <= 64.0 * 64.0;
    }

    private static void renderFallbackHull(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int argb) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        drawBox(pose, vc, -0.65F, 0.05F, -1.05F, 0.65F, 0.70F, 1.05F, argb, packedLight);
        drawBox(pose, vc, -0.35F, 0.70F, -0.45F, 0.35F, 1.15F, 0.35F, 0xFFCFD8E3, packedLight);
    }

    private static void renderFallbackHumanoid(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int argb) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        drawBox(pose, vc, -0.25F, 0.0F, -0.15F, 0.25F, 1.50F, 0.15F, argb, packedLight);
        drawBox(pose, vc, -0.25F, 1.50F, -0.25F, 0.25F, 2.00F, 0.25F, 0xFFDCE2EA, packedLight);
        drawBox(pose, vc, -0.75F, 0.85F, 0.15F, 0.75F, 1.45F, 0.45F, 0xFF232734, packedLight);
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
    public ResourceLocation getTextureLocation(AbstractNavalSurfaceEntity entity) {
        if (entity instanceof AbstractAbyssalShipEntity abyssal) {
            AbyssalShipClientVisualSpec vis = abyssal.activeClientVisual();
            if (vis != null && vis.visual().texture() != null) {
                return vis.visual().texture();
            }
        }
        return texture;
    }

    private static final class ShipGeoObjectRenderer extends GeoObjectRenderer<AbyssalGeoAnimatable> {
        ShipGeoObjectRenderer() {
            super(new AbyssalGeoModel());
        }

        @Override
        public void preRender(PoseStack poseStack, AbyssalGeoAnimatable animatable, BakedGeoModel model,
                              @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                              boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
            // 去除 GeoObjectRenderer 默认的方块中心偏移，直接锚定于实体脚底中心。
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender, partialTick, packedLight, packedOverlay);
        }

        @Override
        public Color getRenderColor(AbyssalGeoAnimatable animatable, float partialTick, int packedLight) {
            if (!animatable.charging()) return Color.WHITE;
            int argb = animatable.chargingTintArgb();
            return Color.ofRGB(((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F);
        }
    }
}
