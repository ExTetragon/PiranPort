package com.lex0v0.piranport.client.render.geo;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.InstancedAnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.util.RenderUtil;

// 客户端共享 GeckoLib 动画实例基类（严格位于 client.render.geo，满足 ArchUnit R7）。
public abstract class SimpleGeoAnimatable implements GeoAnimatable {
    protected static final RawAnimation IDLE_LOOP = RawAnimation.begin().thenLoop("idle");

    private final AnimatableInstanceCache cache = new InstancedAnimatableInstanceCache(this);
    private final String controllerName;
    private final int transitionTicks;

    protected SimpleGeoAnimatable(String controllerName, int transitionTicks) {
        this.controllerName = controllerName;
        this.transitionTicks = transitionTicks;
    }

    public abstract ResourceLocation geoModel();
    public abstract ResourceLocation texture();
    public abstract ResourceLocation animation();

    protected PlayState selectAnimation(BakedAnimations anims, AnimationState<? extends SimpleGeoAnimatable> state) {
        return anims.getAnimation("idle") != null ? state.setAndContinue(IDLE_LOOP) : PlayState.STOP;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, controllerName, transitionTicks, state -> {
            BakedAnimations anims = GeckoLibCache.getBakedAnimations().get(animation());
            return anims == null ? PlayState.STOP : selectAnimation(anims, state);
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
