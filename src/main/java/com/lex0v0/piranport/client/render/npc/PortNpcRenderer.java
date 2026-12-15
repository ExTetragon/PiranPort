package com.lex0v0.piranport.client.render.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.geo.GeoCacheGuard;
import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortCanteenChefEntity;
import com.lex0v0.piranport.content.entity.npc.PortSecretaryEntity;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

// 港区独立 NPC 渲染器：共用 port_humanoid_slim.geo.json，动态支持秘书舰/主厨换肤、缺失贴图回退与 WeakHashMap 零泄露缓存。
public final class PortNpcRenderer extends EntityRenderer<AbstractPortNpcEntity> {
    public static final ResourceLocation DEFAULT_GEO =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/npc/port_humanoid_slim.geo.json");
    public static final ResourceLocation DEFAULT_TEX =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/npc/port_yubari.png");
    public static final ResourceLocation DEFAULT_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_humanoid.animation.json");

    private static final Map<AbstractPortNpcEntity, NpcAnimatable> ANIMATABLES = new WeakHashMap<>();
    private static final GeoCacheGuard CACHE_GUARD = new GeoCacheGuard();

    private final GeoObjectRenderer<NpcAnimatable> geoRenderer = new SimpleGeoModel.OriginRenderer<>(new SimpleGeoModel<>() {
        @Override
        public void setCustomAnimations(NpcAnimatable animatable, long instanceId, AnimationState<NpcAnimatable> state) {
            super.setCustomAnimations(animatable, instanceId, state);
            GeoBone head = getAnimationProcessor().getBone("head");
            if (head == null) head = getAnimationProcessor().getBone("Head");
            if (head != null) {
                head.setRotY(animatable.relHeadYawRad);
                head.setRotX(animatable.headPitchRad);
            }
        }
    });

    public PortNpcRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45F;
    }

    public static void clearCache() {
        ANIMATABLES.clear();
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
            float renderScale = resolveRenderScale(entity);
            if (Math.abs(renderScale - 1.0F) > 1.0E-3F) {
                poseStack.scale(renderScale, renderScale, renderScale);
            }
            var models = GeckoLibCache.getBakedModels();
            CACHE_GUARD.refresh(models, GeckoLibCache.getBakedAnimations(), ANIMATABLES::clear);
            boolean geoPresent = models.containsKey(geo);
            ResourceLocation effectiveGeo = geoPresent ? geo : DEFAULT_GEO;
            ResourceLocation effectiveTex = geoPresent ? tex : DEFAULT_TEX;
            ResourceLocation effectiveAnim = geoPresent ? anim : DEFAULT_ANIM;
            if (models.containsKey(effectiveGeo)) {
                NpcAnimatable animatable = ANIMATABLES.get(entity);
                if (animatable == null
                        || !animatable.geoModel.equals(effectiveGeo)
                        || !animatable.animation.equals(effectiveAnim)) {
                    animatable = new NpcAnimatable(effectiveGeo, effectiveTex, effectiveAnim);
                    ANIMATABLES.put(entity, animatable);
                }
                animatable.texture = effectiveTex;
                animatable.relHeadYawRad = relHeadYawRad;
                animatable.headPitchRad = headPitchRad;
                RenderType renderType = RenderType.entityCutoutNoCull(effectiveTex);
                geoRenderer.render(poseStack, animatable, bufferSource, renderType, bufferSource.getBuffer(renderType),
                        packedLight, partialTick);
            } else {
                VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RenderPrimitives.WHITE_TEX));
                PoseStack.Pose pose = poseStack.last();
                RenderPrimitives.drawBox(pose, vc, -0.22F, 0.0F, -0.14F, 0.22F, 1.48F, 0.14F, 0xFF1F4B78, packedLight);
                RenderPrimitives.drawBox(pose, vc, -0.22F, 1.48F, -0.22F, 0.22F, 1.94F, 0.22F, 0xFFF2DEC8, packedLight);
            }
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(AbstractPortNpcEntity entity) {
        return resolveExistingTexture(entity.skinTextureLocation());
    }

    private static float resolveRenderScale(AbstractPortNpcEntity entity) {
        ResourceLocation shipId = null;
        if (entity instanceof PortSecretaryEntity sec) {
            shipId = sec.shipId();
        } else if (entity instanceof PortCanteenChefEntity chef) {
            shipId = chef.chefShipId();
        }
        if (shipId != null) {
            var charDef = RiggingAssetRegistry.INSTANCE.resolveCharacter(shipId);
            if (charDef != null && Float.isFinite(charDef.scale()) && charDef.scale() > 0.0F) {
                return charDef.scale();
            }
        }
        return 1.0F;
    }

    private static final class NpcAnimatable extends SimpleGeoAnimatable {
        private static final RawAnimation BLINK_LOOP = RawAnimation.begin().thenLoop("pre_parallel1");

        final ResourceLocation geoModel;
        final ResourceLocation animation;
        ResourceLocation texture;
        float relHeadYawRad;
        float headPitchRad;

        NpcAnimatable(ResourceLocation geoModel, ResourceLocation texture, ResourceLocation animation) {
            super("npc_idle", 4);
            this.geoModel = geoModel;
            this.texture = texture;
            this.animation = animation;
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            super.registerControllers(controllers);
            controllers.add(new AnimationController<>(this, "npc_blink", 0, state -> {
                BakedAnimations anims = GeckoLibCache.getBakedAnimations().get(animation());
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
