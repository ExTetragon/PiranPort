package com.lex0v0.piranport.client.render.npc;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.InstancedAnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.util.RenderUtil;

// 客户端独占的港区独立 NPC GeckoLib 动画包装实例（严格隔离于 client.render.npc，满足 ArchUnit R7）。
final class PortNpcGeoAnimatable implements GeoAnimatable {
    private static final RawAnimation IDLE_LOOP = RawAnimation.begin().thenLoop("idle");

    private final AnimatableInstanceCache cache = new InstancedAnimatableInstanceCache(this);
    private ResourceLocation geoModel;
    private ResourceLocation texture;
    private ResourceLocation animation;
    private float relativeHeadYawRad;
    private float headPitchRad;

    PortNpcGeoAnimatable(ResourceLocation geoModel, ResourceLocation texture, ResourceLocation animation) {
        this.geoModel = geoModel;
        this.texture = texture;
        this.animation = animation;
    }

    ResourceLocation geoModel() { return geoModel; }
    ResourceLocation texture() { return texture; }
    ResourceLocation animation() { return animation; }
    float relativeHeadYawRad() { return relativeHeadYawRad; }
    float headPitchRad() { return headPitchRad; }

    void updateFrameState(ResourceLocation geoModel, ResourceLocation texture, ResourceLocation animation,
                          float relativeHeadYawRad, float headPitchRad) {
        this.geoModel = geoModel;
        this.texture = texture;
        this.animation = animation;
        this.relativeHeadYawRad = relativeHeadYawRad;
        this.headPitchRad = headPitchRad;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "npc_idle", 4, state -> {
            BakedAnimations anims = GeckoLibCache.getBakedAnimations().get(animation);
            if (anims != null && anims.getAnimation("idle") != null) {
                return state.setAndContinue(IDLE_LOOP);
            }
            return PlayState.STOP;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object object) {
        return RenderUtil.getCurrentTick();
    }
}
