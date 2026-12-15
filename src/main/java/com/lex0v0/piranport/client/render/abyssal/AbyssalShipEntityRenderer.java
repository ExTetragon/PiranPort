package com.lex0v0.piranport.client.render.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.combat.AircraftMeshSupport;
import com.lex0v0.piranport.client.render.geo.AnchorPoseCapture;
import com.lex0v0.piranport.client.render.geo.GeoCacheGuard;
import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
import com.lex0v0.piranport.client.render.rigging.DeckTakeoffAnimator;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationState;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipClientVisualSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipVisual;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.util.RenderUtil;

// 深海人形与演习标靶统一客户端渲染器：表驱动 12 预设 + GeoObjectRenderer 包装，烘焙资产缺失时安全回退至几何占位体。
public final class AbyssalShipEntityRenderer extends EntityRenderer<AbstractNavalSurfaceEntity> {
    private static final ResourceLocation SURFACE_SHIP_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_surface_ship.animation.json");
    private static final ResourceLocation HUMANOID_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_humanoid.animation.json");
    private static final int RELAY_BEAM_HEIGHT = 96;

    public enum Preset {
        TARGET_DUMMY("target_dummy", "target_dummy", false, true, 0xFF3E7CB1, 0.85F),
        CRUISER("abyssal_humanoid_body", "abyssal_cruiser", true, false, 0xFF2B2D3A, 0.55F),
        LIGHT_CARRIER("abyssal_humanoid_body", "abyssal_light_carrier", true, false, 0xFF243044, 0.55F),
        SUPPLY_SHIP("abyssal_humanoid_body", "abyssal_supply_ship", true, false, 0xFFD9E6F2, 0.50F),
        DESTROYER("abyssal_humanoid_body", "abyssal_destroyer", true, false, 0xFF262D3E, 0.48F),
        LIGHT_CRUISER("abyssal_humanoid_body", "abyssal_light_cruiser", true, false, 0xFF243448, 0.52F),
        BATTLECRUISER("abyssal_humanoid_body", "abyssal_battlecruiser", true, false, 0xFF221E2E, 0.60F),
        SUBMARINE("abyssal_humanoid_body", "abyssal_submarine", true, false, 0xFF163242, 0.45F),
        BATTLESHIP("abyssal_humanoid_body", "abyssal_battleship", true, false, 0xFF211626, 0.68F),
        CARRIER("abyssal_humanoid_body", "abyssal_carrier", true, false, 0xFF201D3A, 0.66F),
        FORTRESS_TURRET("abyssal_fortress_turret", false, 0xFF2C3444, 0.90F),
        DECISIVE_BOSS("abyssal_humanoid_body", "boss_pachina", true, false, 0xFF3A1230, 0.95F);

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
    private static final Map<Integer, ShipAnimatable> RIGGING_ANIMATABLES = new HashMap<>();
    private static final Map<Integer, DeckTransitionPulse> RECENT_DECK_TRANSITIONS = new HashMap<>();
    private static final Set<ResourceLocation> WARNED_MISSING_MODELS = new HashSet<>();
    private static final GeoCacheGuard CACHE_GUARD = new GeoCacheGuard();
    private static final AnchorPoseCapture ANCHOR_CAPTURE = new AnchorPoseCapture();
    private static final String PRIMARY_ANCHOR_BONE = "BackpackLocator";
    private static final String FALLBACK_ANCHOR_BONE = "rigging_anchor";
    private static final float FALLBACK_ANCHOR_HEIGHT = 1.125F;
    private static final float DECK_PLANE_SCALE = 0.35F;
    private static volatile DeckTakeoffAnimator takeoffAnimator = DeckTakeoffAnimator.DEFAULT_RUNWAY;

    private final Preset preset;
    private Set<String> activeRiggingHiddenBones = Set.of();
    private List<String> activeDeckParkBones = List.of();
    private final List<PendingDeckPlane> pendingDeckPlanes = new ArrayList<>(4);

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

        @Override
        public void renderRecursively(PoseStack poseStack, ShipAnimatable animatable, GeoBone bone,
                                      RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                                      boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                    isReRender, partialTick, packedLight, packedOverlay, colour);
            ANCHOR_CAPTURE.captureIfMatched(poseStack, bone, isReRender);
        }
    };

    private final GeoObjectRenderer<ShipAnimatable> riggingGeoRenderer = new SimpleGeoModel.OriginRenderer<>(new SimpleGeoModel<>() {
        @Override
        public void setCustomAnimations(ShipAnimatable a, long instanceId, AnimationState<ShipAnimatable> state) {
            super.setCustomAnimations(a, instanceId, state);
            var processor = getAnimationProcessor();
            rotateBoneY(processor.getBone("turret"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_left"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_right"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_aux_left"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_aux_right"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_aux_0"), a.relTurretYawRad);
            rotateBoneY(processor.getBone("turret_aux_1"), a.relTurretYawRad);
        }
    }) {
        @Override
        public Color getRenderColor(ShipAnimatable a, float partialTick, int packedLight) {
            if (!a.charging) return Color.WHITE;
            int argb = a.chargingTintArgb;
            return Color.ofRGB(((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F);
        }

        @Override
        public void renderRecursively(PoseStack poseStack, ShipAnimatable animatable, GeoBone bone,
                                      RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                                      boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
            // 零污染按武器位掩码与三院长光环隐去对应子树，绝不修改共享 BakedGeoModel 状态。
            if (activeRiggingHiddenBones.contains(bone.getName())) return;
            if (!isReRender && !activeDeckParkBones.isEmpty()) {
                int slotIdx = activeDeckParkBones.indexOf(bone.getName());
                if (slotIdx >= 0) {
                    poseStack.pushPose();
                    RenderUtil.translateMatrixToBone(poseStack, bone);
                    RenderUtil.translateToPivotPoint(poseStack, bone);
                    RenderUtil.rotateMatrixAroundBone(poseStack, bone);
                    RenderUtil.scaleMatrixForBone(poseStack, bone);
                    pendingDeckPlanes.add(new PendingDeckPlane(slotIdx, new Matrix4f(poseStack.last().pose()), new Matrix3f(poseStack.last().normal())));
                    poseStack.popPose();
                }
            }
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                    isReRender, partialTick, packedLight, packedOverlay, colour);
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

    public static void setTakeoffAnimator(@Nullable DeckTakeoffAnimator animator) {
        takeoffAnimator = animator != null ? animator : DeckTakeoffAnimator.DEFAULT_RUNWAY;
    }

    public static DeckTakeoffAnimator takeoffAnimator() {
        return takeoffAnimator;
    }

    // 深海航母放飞任务机时在客户端登记短时起飞滑跑相位。
    public static void notifyDeckTakeoff(Entity carrier, int deckSlot) {
        if (carrier == null) return;
        int safeSlot = Math.max(0, deckSlot);
        RECENT_DECK_TRANSITIONS.put(carrier.getId(), new DeckTransitionPulse(
                safeSlot, DeckTakeoffAnimator.DeckFlightPhase.LAUNCHING, carrier.level().getGameTime()));
    }

    // 深海航母任务机返航着舰离场时在客户端登记短时着舰相位，并同步通知可插拔 DeckTakeoffAnimator。
    public static void notifyDeckLanding(Entity carrier, int deckSlot, float landingYawDeg) {
        if (carrier == null) return;
        int safeSlot = Math.max(0, deckSlot);
        RECENT_DECK_TRANSITIONS.put(carrier.getId(), new DeckTransitionPulse(
                safeSlot, DeckTakeoffAnimator.DeckFlightPhase.LANDING, carrier.level().getGameTime()));
        takeoffAnimator.onLandingTouchdown(carrier, safeSlot, landingYawDeg);
    }

    public static float resolveDeckLandingProgress(long startGameTime, long currentGameTime, float partialTick) {
        float elapsed = (currentGameTime - startGameTime) + Mth.clamp(partialTick, 0.0F, 1.0F);
        if (elapsed < 0.0F || elapsed >= RiggingAnimationState.MAX_DECK_TRANSITION_TICKS) {
            return -1.0F;
        }
        return Mth.clamp(elapsed / RiggingAnimationState.MAX_DECK_TRANSITION_TICKS, 0.0F, 1.0F);
    }

    public static boolean hasEmbeddedLegacyRigging(@Nullable BakedGeoModel l1Model) {
        return l1Model != null
                && (l1Model.getBone("wing_left").isPresent() || l1Model.getBone("wing_right").isPresent());
    }

    public static boolean shouldAttachAbyssalRigging(boolean humanoid,
                                                     @Nullable BakedGeoModel l1Model,
                                                     @Nullable RiggingAssetRegistry.AbyssalHullVisualDef l2Def,
                                                     Predicate<ResourceLocation> geoAvailable) {
        if (!humanoid || l2Def == null || hasEmbeddedLegacyRigging(l1Model)) {
            return false;
        }
        return geoAvailable.test(l2Def.geoModel());
    }

    // 0.6.6 深海武器位掩码与三院长光环零污染隐骨计算。
    public static Set<String> computeHiddenRiggingBones(@Nullable AbyssalTier tier, byte weaponFeatureMask) {
        Set<String> hidden = new HashSet<>(4);
        boolean hasMissile = (weaponFeatureMask & AbyssalShipClientVisualSpec.BIT_MISSILE) != 0;
        boolean hasTorpedo = (weaponFeatureMask & AbyssalShipClientVisualSpec.BIT_TORPEDO) != 0;
        boolean hasSonar = (weaponFeatureMask & AbyssalShipClientVisualSpec.BIT_ASW_SONAR) != 0;
        if (!hasMissile) hidden.add("missile_rack");
        if (!(hasTorpedo && !hasMissile)) hidden.add("torpedo_pod");
        if (!hasSonar) hidden.add("sonar_pod");
        if (tier != AbyssalTier.BOSS) hidden.add("boss_crown");
        return Set.copyOf(hidden);
    }

    public static void removeCached(int entityId) {
        ANIMATABLES.remove(entityId);
        RIGGING_ANIMATABLES.remove(entityId);
        RECENT_DECK_TRANSITIONS.remove(entityId);
    }

    public static void clearCache() {
        ANIMATABLES.clear();
        RIGGING_ANIMATABLES.clear();
        RECENT_DECK_TRANSITIONS.clear();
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
                ANCHOR_CAPTURE.begin(PRIMARY_ANCHOR_BONE, FALLBACK_ANCHOR_BONE);
                try {
                    geoRenderer.render(poseStack, animatable, bufferSource, renderType, bufferSource.getBuffer(renderType),
                            packedLight, partialTick);
                    if (entity instanceof AbstractAbyssalShipEntity abyssal && preset.humanoid) {
                        renderAttachedAbyssalRigging(poseStack, bufferSource, packedLight, partialTick,
                                abyssal, models.get(activeGeo), models, cruising, charging, relTurretRad, resolvedTint);
                    }
                } finally {
                    ANCHOR_CAPTURE.reset();
                }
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

    private void renderAttachedAbyssalRigging(PoseStack poseStack,
                                              MultiBufferSource bufferSource,
                                              int packedLight,
                                              float partialTick,
                                              AbstractAbyssalShipEntity abyssal,
                                              @Nullable BakedGeoModel l1Model,
                                              Map<ResourceLocation, BakedGeoModel> models,
                                              boolean cruising,
                                              boolean charging,
                                              float relTurretRad,
                                              int resolvedTint) {
        AbyssalShipClientVisualSpec clientVis = abyssal.activeClientVisual();
        if (clientVis == null) return;
        ResourceLocation specId = abyssal.specId();
        AbyssalHullClass hullClass = clientVis.hullClass();
        var l2Def = RiggingAssetRegistry.INSTANCE.resolveAvailableAbyssalHull(specId, hullClass, models::containsKey);
        if (!shouldAttachAbyssalRigging(preset.humanoid, l1Model, l2Def, models::containsKey)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation l2Tex = RiggingAssetRegistry.INSTANCE.resolveAbyssalHullTexture(l2Def, clientVis.tier(),
                loc -> mc != null && mc.getResourceManager() != null && mc.getResourceManager().getResource(loc).isPresent());
        ShipAnimatable rigAnim = RIGGING_ANIMATABLES.get(abyssal.getId());
        if (rigAnim == null || !rigAnim.matchesAssets(l2Def.geoModel(), l2Tex, l2Def.animation())) {
            rigAnim = new ShipAnimatable(l2Def.geoModel(), l2Tex, l2Def.animation());
            RIGGING_ANIMATABLES.put(abyssal.getId(), rigAnim);
        }
        rigAnim.updateFrameState(cruising, charging, relTurretRad, 0.0F, 0.0F, resolvedTint);

        Set<String> prevHidden = this.activeRiggingHiddenBones;
        List<String> prevDeckBones = this.activeDeckParkBones;
        this.activeRiggingHiddenBones = computeHiddenRiggingBones(clientVis.tier(), clientVis.weaponFeatureMask());
        this.activeDeckParkBones = clientVis.hasAirWing() ? l2Def.deckParkBones() : List.of();
        this.pendingDeckPlanes.clear();
        poseStack.pushPose();
        try {
            if (ANCHOR_CAPTURE.hasCaptured()) {
                poseStack.last().pose().set(ANCHOR_CAPTURE.pose());
                poseStack.last().normal().set(ANCHOR_CAPTURE.normal());
                poseStack.translate(l2Def.anchorOffsetX() + l2Def.offsetX(),
                        l2Def.anchorOffsetY() + l2Def.offsetY(),
                        l2Def.anchorOffsetZ() + l2Def.offsetZ());
            } else {
                poseStack.translate(l2Def.offsetX(), FALLBACK_ANCHOR_HEIGHT + l2Def.offsetY(), l2Def.offsetZ());
            }
            if (Math.abs(l2Def.scale() - 1.0F) > 1.0E-3F) {
                poseStack.scale(l2Def.scale(), l2Def.scale(), l2Def.scale());
            }
            RenderType l2RenderType = RenderType.entityCutoutNoCull(l2Tex);
            riggingGeoRenderer.render(poseStack, rigAnim, bufferSource, l2RenderType,
                    bufferSource.getBuffer(l2RenderType), packedLight, partialTick);
            if (!this.pendingDeckPlanes.isEmpty()) {
                var planeVisual = RiggingAssetRegistry.INSTANCE.resolveAircraft(null, AircraftRole.BOMBER, true);
                DeckTransitionPulse pulse = RECENT_DECK_TRANSITIONS.get(abyssal.getId());
                int activeSlot = -1;
                DeckTakeoffAnimator.DeckFlightPhase activePhase = DeckTakeoffAnimator.DeckFlightPhase.PARKED;
                float activeProgress = 1.0F;
                if (pulse != null) {
                    float p = resolveDeckLandingProgress(pulse.startGameTime(), abyssal.level().getGameTime(), partialTick);
                    if (p < 0.0F) {
                        RECENT_DECK_TRANSITIONS.remove(abyssal.getId());
                    } else {
                        activeSlot = Math.floorMod(pulse.deckSlot(), this.pendingDeckPlanes.size());
                        activePhase = pulse.phase();
                        activeProgress = p;
                    }
                }
                for (PendingDeckPlane parked : this.pendingDeckPlanes) {
                    PoseStack planePose = new PoseStack();
                    planePose.last().pose().set(parked.pose);
                    planePose.last().normal().set(parked.normal);
                    boolean inTransition = parked.slotIndex == activeSlot;
                    DeckTakeoffAnimator.DeckFlightPhase phase = inTransition
                            ? activePhase
                            : DeckTakeoffAnimator.DeckFlightPhase.PARKED;
                    float progress = inTransition ? activeProgress : 1.0F;
                    if (takeoffAnimator.applyDeckPose(abyssal, parked.slotIndex, phase, progress, planePose, partialTick)) {
                        planePose.translate(0.0F, 0.05F, 0.0F);
                        planePose.mulPose(Axis.YP.rotationDegrees(180.0F));
                        AircraftMeshSupport.renderSinglePlane(
                                planePose, bufferSource, planeVisual, AircraftRole.BOMBER, true,
                                1.0F, packedLight, DECK_PLANE_SCALE, inTransition);
                    }
                }
            }
        } finally {
            poseStack.popPose();
            this.pendingDeckPlanes.clear();
            this.activeRiggingHiddenBones = prevHidden;
            this.activeDeckParkBones = prevDeckBones;
        }
    }

    private record PendingDeckPlane(int slotIndex, Matrix4f pose, Matrix3f normal) {}
    private record DeckTransitionPulse(int deckSlot, DeckTakeoffAnimator.DeckFlightPhase phase, long startGameTime) {}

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
