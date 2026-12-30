package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.render.geo.AnchorPoseCapture;
import com.lex0v0.piranport.client.render.geo.GeoCacheGuard;
import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

// 舰娘 3D 本体与第一人称手臂按 visuals.json characters.ships 共用模型和图集，
// 并严格礼让 YSM 等已取消原版渲染的兼容模组，锚定 BackpackLocator（回退 rigging_anchor）续绘背部舰装。
public final class ShipgirlBodyRenderer {
    private static final float INVISIBLE_TEAMMATE_ALPHA = 0.15F;
    private static final float FALLBACK_TORSO_HEIGHT = 1.50F;
    private static final String LEGACY_ANCHOR_BONE = "rigging_anchor";

    private static volatile Predicate<AbstractClientPlayer> externalBodyActiveCheck = player -> false;

    private static final Map<AbstractClientPlayer, ShipgirlAnimatable> ANIMATABLES = new WeakHashMap<>();
    private static final Map<HumanoidArm, ShipgirlArm> ARMS = new EnumMap<>(HumanoidArm.class);
    private static final GeoCacheGuard CACHE_GUARD = new GeoCacheGuard();
    private static final AnchorPoseCapture ANCHOR_CAPTURE = new AnchorPoseCapture();
    private static int nativeRenderedEntityId = Integer.MIN_VALUE;

    private static final GeoObjectRenderer<ShipgirlAnimatable> GEO_RENDERER =
            new SimpleGeoModel.OriginRenderer<>(new SimpleGeoModel<>() {
                @Override
                public void setCustomAnimations(ShipgirlAnimatable animatable, long instanceId,
                                                AnimationState<ShipgirlAnimatable> state) {
                    super.setCustomAnimations(animatable, instanceId, state);
                    SimpleGeoModel.applyHeadPoseAfterAnimation(
                            getAnimationProcessor(), animatable.relHeadYawRad, animatable.headPitchRad);
                }
            }) {
                @Override
                public void renderRecursively(PoseStack poseStack, ShipgirlAnimatable animatable, GeoBone bone,
                                              RenderType renderType, MultiBufferSource bufferSource,
                                              VertexConsumer buffer, boolean isReRender, float partialTick,
                                              int packedLight, int packedOverlay, int colour) {
                    super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                            isReRender, partialTick, packedLight, packedOverlay, colour);
                    ANCHOR_CAPTURE.captureIfMatched(poseStack, bone, isReRender);
                }
            };

    private ShipgirlBodyRenderer() {}

    public static void registerExternalBodyCheck(Predicate<AbstractClientPlayer> check) {
        externalBodyActiveCheck = Objects.requireNonNull(check, "check");
    }

    public static boolean isExternalBodyActive(AbstractClientPlayer player) {
        return player != null && externalBodyActiveCheck.test(player);
    }

    public static boolean wasNativeBodyRendered(int entityId) {
        return nativeRenderedEntityId == entityId;
    }

    public static void clearCache() {
        ANIMATABLES.clear();
        ARMS.clear();
    }

    // 只替换原版已经决定绘制的手臂，保留空手挥动、地图双手与物品的原版变换。
    public static void onRenderArm(RenderArmEvent event) {
        var player = event.getPlayer();
        ResourceLocation shipId = ShipgirlSkinResolver.activeShipIdForPlayer(player);
        if (shipId == null || isExternalBodyActive(player)) return;
        var visual = RiggingAssetRegistry.INSTANCE.resolveCharacter(shipId);
        if (visual == null) return;
        var model = GeckoLibCache.getBakedModels().get(visual.geoModel());
        if (model == null) return;

        HumanoidArm side = event.getArm();
        ShipgirlArm arm = ARMS.get(side);
        if (arm == null || arm.model() != model || !arm.texture().equals(visual.texture())) {
            if (Minecraft.getInstance().getResourceManager().getResource(visual.texture()).isEmpty()) return;
            arm = ShipgirlArm.bind(model, visual.texture(), side);
            if (arm == null) return;
            ARMS.put(side, arm);
        }
        var buffer = event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(arm.texture()));
        arm.render(GEO_RENDERER, event.getPoseStack(), buffer, event.getPackedLight());
        event.setCanceled(true);
    }

    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        AbstractClientPlayer player = event.getEntity() instanceof AbstractClientPlayer p ? p : null;
        if (player == null) return;

        RiggingRenderState preview = RiggingPreviewContext.current();
        RiggingRenderState state;
        float alpha = 1.0F;
        if (preview != null) {
            state = preview;
            if (!state.visible()) return;
        } else {
            if (!player.isAlive() || player.isSpectator() || player.isFallFlying() || player.getPose() == Pose.SLEEPING) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            state = RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
            if (!state.visible()) return;
            if (player.isInvisible()) {
                if (mc.player != null && player.isInvisibleTo(mc.player)) {
                    return;
                }
                alpha = INVISIBLE_TEAMMATE_ALPHA;
            }
        }

        boolean externallyHandled = event.isCanceled() || isExternalBodyActive(player);
        var models = GeckoLibCache.getBakedModels();
        var animations = GeckoLibCache.getBakedAnimations();
        RiggingAssetRegistry.CharacterVisualDef charDef = ShipgirlBodyReplacementHook.resolveReadyCharacter(
                externallyHandled,
                ClientConfig.ENABLE_SHIPGIRL_BODY_MODEL.get(),
                state,
                models::containsKey);
        if (charDef == null) {
            return;
        }

        // 仅当原生角色模型就绪且未与 YSM 等外部模组冲突时接管原版玩家绘制。
        event.setCanceled(true);
        nativeRenderedEntityId = player.getId();

        CACHE_GUARD.refresh(models, animations, ANIMATABLES::clear);
        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource bufferSource = event.getMultiBufferSource();
        int packedLight = event.getPackedLight();

        ResourceLocation effectiveAnim = charDef.animation() != null
                ? charDef.animation()
                : RiggingAssetRegistry.DEFAULT_ANIM;
        ShipgirlAnimatable animatable = resolveAnimatable(player, charDef, effectiveAnim);
        animatable.texture = charDef.texture();
        animatable.clipName = resolveClipName(player, state.guiPreview(), animations.get(effectiveAnim));

        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float headPitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());
        animatable.relHeadYawRad = -Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F) * Mth.DEG_TO_RAD;
        animatable.headPitchRad = -Mth.clamp(headPitch, -35.0F, 35.0F) * Mth.DEG_TO_RAD;

        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            if (charDef.scale() != 1.0F) {
                poseStack.scale(charDef.scale(), charDef.scale(), charDef.scale());
            }

            ANCHOR_CAPTURE.begin(charDef.riggingAnchorBone(), LEGACY_ANCHOR_BONE);

            RenderType renderType = alpha < 0.99F
                    ? RenderType.entityTranslucent(charDef.texture())
                    : RenderType.entityCutoutNoCull(charDef.texture());
            GEO_RENDERER.render(poseStack, animatable, bufferSource, renderType,
                    bufferSource.getBuffer(renderType), packedLight, partialTick);

            renderAttachedRigging(poseStack, bufferSource, packedLight, partialTick, player, state, charDef, alpha);
        } finally {
            ANCHOR_CAPTURE.reset();
            nativeRenderedEntityId = Integer.MIN_VALUE;
            poseStack.popPose();
        }
    }

    private static void renderAttachedRigging(PoseStack poseStack,
                                              MultiBufferSource bufferSource,
                                              int packedLight,
                                              float partialTick,
                                              AbstractClientPlayer player,
                                              RiggingRenderState state,
                                              RiggingAssetRegistry.CharacterVisualDef charDef,
                                              float alpha) {
        Minecraft mc = Minecraft.getInstance();
        boolean isSelf = mc.player == player;
        if (!state.guiPreview()) {
            if (isSelf && !ClientConfig.RENDER_SELF_RIGGING.get().shouldRender(state.fireControlActive())) return;
            if (!isSelf && !ClientConfig.RENDER_OTHER_PLAYERS_RIGGING.get()) return;
        }
        var models = GeckoLibCache.getBakedModels();
        RiggingAssetRegistry.HullVisualDef hullVisual = RiggingAssetRegistry.INSTANCE.resolveAvailableHull(
                state.shipId(), state.shipType(), state.shipSize(), models::containsKey);
        if (hullVisual == null) return;

        RiggingAnimationState animState = state.guiPreview()
                ? RiggingAnimationState.EMPTY
                : RiggingAnimationManager.getOrEmpty(player.getId());
        RenderPassOptions options = state.guiPreview()
                ? RenderPassOptions.GUI_PREVIEW
                : RenderPassOptions.worldThirdPerson(alpha, null, player.getSwimAmount(partialTick));

        poseStack.pushPose();
        try {
            float invCharScale = charDef.scale() > 1.0E-3F ? (1.0F / charDef.scale()) : 1.0F;
            if (ANCHOR_CAPTURE.hasCaptured()) {
                poseStack.last().pose().set(ANCHOR_CAPTURE.pose());
                poseStack.last().normal().set(ANCHOR_CAPTURE.normal());
                // BackpackLocator 处于 GeckoLib 坐标系；先以 det=+1 转入 PlayerModel 空间，并抵消角色自身 scale 避免背架被连带缩放。
                poseStack.scale(-invCharScale, -invCharScale, invCharScale);
                RiggingBodyRenderer.INSTANCE.renderAnchored(
                        poseStack, bufferSource, packedLight, partialTick,
                        player, state, animState, hullVisual, options,
                        hullVisual.offsetX() + hullVisual.anchorOffsetX() + charDef.riggingOffsetX(),
                        hullVisual.anchorOffsetY() + charDef.riggingOffsetY(),
                        0.06F + hullVisual.anchorOffsetZ() + charDef.riggingOffsetZ(),
                        hullVisual.scale());
            } else {
                poseStack.scale(invCharScale, invCharScale, invCharScale);
                poseStack.translate(0.0F, FALLBACK_TORSO_HEIGHT, 0.0F);
                poseStack.scale(-1.0F, -1.0F, 1.0F);
                RiggingBodyRenderer.INSTANCE.renderAnchored(
                        poseStack, bufferSource, packedLight, partialTick,
                        player, state, animState, hullVisual, options,
                        hullVisual.offsetX() + charDef.riggingOffsetX(),
                        hullVisual.offsetY() + charDef.riggingOffsetY(),
                        hullVisual.offsetZ() + charDef.riggingOffsetZ(),
                        hullVisual.scale());
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static ShipgirlAnimatable resolveAnimatable(AbstractClientPlayer player,
                                                        RiggingAssetRegistry.CharacterVisualDef charDef,
                                                        ResourceLocation animLoc) {
        ShipgirlAnimatable animatable = ANIMATABLES.get(player);
        if (animatable == null
                || !animatable.geoModel.equals(charDef.geoModel())
                || !animatable.animation.equals(animLoc)) {
            animatable = new ShipgirlAnimatable(charDef.geoModel(), charDef.texture(), animLoc);
            ANIMATABLES.put(player, animatable);
        }
        return animatable;
    }

    private static String resolveClipName(AbstractClientPlayer player, boolean guiPreview,
                                        @Nullable BakedAnimations animations) {
        String preferred;
        if (guiPreview) {
            preferred = "gui";
        } else if (player.isFallFlying()) {
            preferred = "elytra_fly";
        } else if (player.isSwimming() || player.isVisuallySwimming()) {
            preferred = "swim";
        } else if (player.isPassenger()) {
            preferred = "sit";
        } else if (player.isCrouching()) {
            preferred = "sneaking";
        } else if (player.swinging) {
            preferred = "swing_hand";
        } else if (player.walkAnimation.speed() > 0.08F) {
            preferred = player.isSprinting() ? "run" : "walk";
        } else {
            preferred = "idle";
        }
        if (animations == null || animations.getAnimation(preferred) != null) {
            return preferred;
        }
        if (animations.getAnimation("idle") != null) return "idle";
        return "empty";
    }

    private static final class ShipgirlAnimatable extends SimpleGeoAnimatable {
        private static final RawAnimation BLINK_LOOP = RawAnimation.begin().thenLoop("pre_parallel1");

        final ResourceLocation geoModel;
        final ResourceLocation animation;
        ResourceLocation texture;
        String clipName = "idle";
        float relHeadYawRad;
        float headPitchRad;

        ShipgirlAnimatable(ResourceLocation geoModel, ResourceLocation texture, ResourceLocation animation) {
            super("idle", 2);
            this.geoModel = geoModel;
            this.texture = texture;
            this.animation = animation;
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new AnimationController<GeoAnimatable>(this, "shipgirl_body", 2, state -> {
                state.getController().setAnimation(RawAnimation.begin().thenLoop(clipName));
                return PlayState.CONTINUE;
            }));
            controllers.add(new AnimationController<GeoAnimatable>(this, "shipgirl_blink", 0, state -> {
                BakedAnimations anims = GeckoLibCache.getBakedAnimations().get(animation);
                return (anims != null && anims.getAnimation("pre_parallel1") != null)
                        ? state.setAndContinue(BLINK_LOOP)
                        : PlayState.STOP;
            }));
        }

        @Override public ResourceLocation geoModel() { return geoModel; }
        @Override public ResourceLocation texture() { return texture; }
        @Override public ResourceLocation animation() { return animation; }
    }
}
