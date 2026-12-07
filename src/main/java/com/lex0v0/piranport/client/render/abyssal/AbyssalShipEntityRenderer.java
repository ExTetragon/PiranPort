package com.lex0v0.piranport.client.render.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.geo.GeoCacheGuard;
import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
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
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.Color;

// 深海人形与演习标靶统一客户端渲染器：表驱动 12 预设 + GeoObjectRenderer 包装，烘焙资产缺失时安全回退至几何占位体。
public final class AbyssalShipEntityRenderer extends EntityRenderer<AbstractNavalSurfaceEntity> {
    private static final ResourceLocation SURFACE_SHIP_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_surface_ship.animation.json");
    private static final ResourceLocation HUMANOID_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_humanoid.animation.json");
    private static final int RELAY_BEAM_HEIGHT = 96;

    public enum Preset {
        TARGET_DUMMY("target_dummy", "target_dummy", false, true, 0xFF3E7CB1, 0.85F),
        CRUISER("abyssal_cruiser", true, 0xFF2B2D3A, 0.55F),
        LIGHT_CARRIER("abyssal_light_carrier", true, 0xFF243044, 0.55F),
        SUPPLY_SHIP("abyssal_supply_ship", true, 0xFFD9E6F2, 0.50F),
        DESTROYER("abyssal_destroyer", true, 0xFF262D3E, 0.48F),
        LIGHT_CRUISER("abyssal_light_cruiser", true, 0xFF243448, 0.52F),
        BATTLECRUISER("abyssal_battlecruiser", true, 0xFF221E2E, 0.60F),
        SUBMARINE("abyssal_submarine", true, 0xFF163242, 0.45F),
        BATTLESHIP("abyssal_battleship", true, 0xFF211626, 0.68F),
        CARRIER("abyssal_carrier", true, 0xFF201D3A, 0.66F),
        FORTRESS_TURRET("abyssal_fortress_turret", false, 0xFF2C3444, 0.90F),
        DECISIVE_BOSS("abyssal_battleship", "boss_pachina", true, false, 0xFF3A1230, 0.95F);

        final ResourceLocation geoModel;
        final ResourceLocation texture;
        final ResourceLocation animation;
        final boolean humanoid;
        final boolean showPresetLabel;
        final int fallbackColor;
        final float shadowRadius;

        Preset(String id, boolean humanoid, int fallbackColor, float shadowRadius) {
            this(id, id, humanoid, false, fallbackColor, shadowRadius);
        }

        Preset(String geoId, String texId, boolean humanoid, boolean showPresetLabel, int fallbackColor, float shadowRadius) {
            this.geoModel = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/abyssal/" + geoId + ".geo.json");
            this.texture = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/abyssal/" + texId + ".png");
            this.animation = humanoid ? HUMANOID_ANIM : SURFACE_SHIP_ANIM;
            this.humanoid = humanoid;
            this.showPresetLabel = showPresetLabel;
            this.fallbackColor = fallbackColor;
            this.shadowRadius = shadowRadius;
        }
    }

    private static final Map<Integer, ShipAnimatable> ANIMATABLES = new HashMap<>();
    private static final Set<ResourceLocation> WARNED_MISSING_MODELS = new HashSet<>();
    private static final GeoCacheGuard CACHE_GUARD = new GeoCacheGuard();

    private final Preset preset;
    private final GeoObjectRenderer<ShipAnimatable> geoRenderer = new SimpleGeoModel.OriginRenderer<>(new SimpleGeoModel<>() {
        @Override
        public void setCustomAnimations(ShipAnimatable a, long instanceId, AnimationState<ShipAnimatable> state) {
            super.setCustomAnimations(a, instanceId, state);
            var processor = getAnimationProcessor();
            GeoBone head = processor.getBone("head");
            if (head != null) {
                head.setRotY(a.relHeadYawRad);
                head.setRotX(a.headPitchRad);
            }
            rotateBoneY(processor.getBone("turret"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_left"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_right"), a.relTurretYawRad);
        }
    }) {
        @Override
        public Color getRenderColor(ShipAnimatable a, float partialTick, int packedLight) {
            if (!a.charging) return Color.WHITE;
            int argb = a.chargingTintArgb;
            return Color.ofRGB(((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F);
        }
    };

    private AbyssalShipEntityRenderer(EntityRendererProvider.Context context, Preset preset) {
        super(context);
        this.preset = preset;
        this.shadowRadius = preset.shadowRadius;
    }

    public static AbyssalShipEntityRenderer of(EntityRendererProvider.Context context, Preset preset) {
        return new AbyssalShipEntityRenderer(context, preset);
    }

    public static void removeCached(int entityId) {
        ANIMATABLES.remove(entityId);
    }

    public static void clearCache() {
        ANIMATABLES.clear();
    }

    private static void rotateBoneY(GeoBone bone, float rad) {
        if (bone != null) bone.setRotY(rad);
    }

    @Override
    public boolean shouldRender(AbstractNavalSurfaceEntity entity, Frustum frustum, double camX, double camY, double camZ) {
        if (entity instanceof AbyssalFortressTurretEntity turret && turret.decisiveNodeBit() != 0) {
            AABB beamBox = entity.getBoundingBoxForCulling().expandTowards(0.0, RELAY_BEAM_HEIGHT + 2.0, 0.0).inflate(1.5);
            return frustum.isVisible(beamBox);
        }
        return super.shouldRender(entity, frustum, camX, camY, camZ);
    }

    @Override
    public void render(AbstractNavalSurfaceEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        float headPitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float relTurretRad = -Mth.clamp(Mth.wrapDegrees(entity.turretYawDeg() - bodyYaw), -110.0F, 110.0F) * Mth.DEG_TO_RAD;
        float relHeadYawRad = -Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F) * Mth.DEG_TO_RAD;
        float headPitchRad = -Mth.clamp(headPitch, -35.0F, 35.0F) * Mth.DEG_TO_RAD;
        boolean cruising = entity.getDeltaMovement().horizontalDistanceSqr() > 0.0009;
        boolean charging = entity.isChargingSalvo();

        ResourceLocation resolvedGeo = preset.geoModel;
        ResourceLocation resolvedTex = preset.texture;
        ResourceLocation resolvedAnim = preset.animation;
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
            CACHE_GUARD.refresh(models, GeckoLibCache.getBakedAnimations(), () -> {
                clearCache();
                WARNED_MISSING_MODELS.clear();
            });
            ResourceLocation activeGeo = models.containsKey(resolvedGeo) ? resolvedGeo
                    : (models.containsKey(preset.geoModel) ? preset.geoModel : null);
            if (activeGeo != null) {
                ShipAnimatable animatable = ANIMATABLES.get(entity.getId());
                if (animatable == null || !animatable.matchesAssets(activeGeo, resolvedTex, resolvedAnim)) {
                    animatable = new ShipAnimatable(activeGeo, resolvedTex, resolvedAnim);
                    ANIMATABLES.put(entity.getId(), animatable);
                }
                animatable.updateFrameState(cruising, charging, relTurretRad, relHeadYawRad, headPitchRad, resolvedTint);
                RenderType renderType = RenderType.entityCutoutNoCull(resolvedTex);
                geoRenderer.render(poseStack, animatable, bufferSource, renderType, bufferSource.getBuffer(renderType),
                        packedLight, partialTick);
            } else {
                if (WARNED_MISSING_MODELS.add(resolvedGeo)) {
                    ModLog.warn(ModLog.Event.ABYSSAL_COMBAT, "action", "fallback_missing_model", "model", resolvedGeo);
                }
                renderFallback(poseStack, bufferSource, packedLight, charging ? 0xFFE04858 : preset.fallbackColor, preset.humanoid);
            }
        } finally {
            poseStack.popPose();
        }

        if (entity instanceof AbyssalFortressTurretEntity turret && turret.decisiveNodeBit() != 0) {
            DecisiveSubNodeType.fromBitMask(turret.decisiveNodeBit()).ifPresent(node -> {
                long gameTime = entity.level() != null ? entity.level().getGameTime() : 0L;
                RenderPrimitives.renderBeaconBeam(poseStack, bufferSource, partialTick, gameTime,
                        -0.5, 1.5, -0.5, RELAY_BEAM_HEIGHT, node.beamColorArgb(), 0.16F, 0.24F);
            });
        }
        if (preset.showPresetLabel && entity instanceof NavalTargetDummyEntity dummy
                && entityRenderDispatcher.distanceToSqr(dummy) <= 64.0 * 64.0) {
            Component label = Component.translatable(dummy.preset().translationKey())
                    .append(Component.literal(" [" + (int) dummy.preset().armor() + "]"));
            renderNameTag(entity, label, poseStack, bufferSource, packedLight, partialTick);
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static void renderFallback(PoseStack poseStack, MultiBufferSource bufferSource, int light, int argb, boolean humanoid) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RenderPrimitives.WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        if (humanoid) {
            RenderPrimitives.drawBox(pose, vc, -0.25F, 0.0F, -0.15F, 0.25F, 1.50F, 0.15F, argb, light);
            RenderPrimitives.drawBox(pose, vc, -0.25F, 1.50F, -0.25F, 0.25F, 2.00F, 0.25F, 0xFFDCE2EA, light);
            RenderPrimitives.drawBox(pose, vc, -0.75F, 0.85F, 0.15F, 0.75F, 1.45F, 0.45F, 0xFF232734, light);
        } else {
            RenderPrimitives.drawBox(pose, vc, -0.65F, 0.05F, -1.05F, 0.65F, 0.70F, 1.05F, argb, light);
            RenderPrimitives.drawBox(pose, vc, -0.35F, 0.70F, -0.45F, 0.35F, 1.15F, 0.35F, 0xFFCFD8E3, light);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(AbstractNavalSurfaceEntity entity) {
        if (entity instanceof AbstractAbyssalShipEntity abyssal) {
            AbyssalShipClientVisualSpec vis = abyssal.activeClientVisual();
            if (vis != null && vis.visual().texture() != null) {
                return vis.visual().texture();
            }
        }
        return preset.texture;
    }

    private static final class ShipAnimatable extends SimpleGeoAnimatable {
        private static final RawAnimation CRUISE_LOOP = RawAnimation.begin().thenLoop("cruise");
        private static final RawAnimation CHARGE_LOOP = RawAnimation.begin().thenLoop("charge");

        final ResourceLocation geoModel;
        final ResourceLocation texture;
        final ResourceLocation animation;
        int chargingTintArgb = AbyssalShipVisual.DEFAULT_CHARGING_TINT;
        boolean cruising;
        boolean charging;
        float relTurretYawRad;
        float relHeadYawRad;
        float headPitchRad;

        ShipAnimatable(ResourceLocation geoModel, ResourceLocation texture, ResourceLocation animation) {
            super("hull_motion", 3);
            this.geoModel = geoModel;
            this.texture = texture;
            this.animation = animation;
        }

        boolean matchesAssets(ResourceLocation geo, ResourceLocation tex, ResourceLocation anim) {
            return geoModel.equals(geo) && texture.equals(tex) && animation.equals(anim);
        }

        void updateFrameState(boolean cruising, boolean charging, float relTurretYawRad,
                              float relHeadYawRad, float headPitchRad, int chargingTintArgb) {
            this.cruising = cruising;
            this.charging = charging;
            this.relTurretYawRad = relTurretYawRad;
            this.relHeadYawRad = relHeadYawRad;
            this.headPitchRad = headPitchRad;
            this.chargingTintArgb = chargingTintArgb;
        }

        @Override public ResourceLocation geoModel() { return geoModel; }
        @Override public ResourceLocation texture() { return texture; }
        @Override public ResourceLocation animation() { return animation; }

        @Override
        protected PlayState selectAnimation(BakedAnimations anims, AnimationState<? extends SimpleGeoAnimatable> state) {
            if (charging && anims.getAnimation("charge") != null) return state.setAndContinue(CHARGE_LOOP);
            if (cruising && anims.getAnimation("cruise") != null) return state.setAndContinue(CRUISE_LOOP);
            return super.selectAnimation(anims, state);
        }
    }
}
