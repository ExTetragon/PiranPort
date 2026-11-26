package com.lex0v0.piranport.client.render.rigging;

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

// 单个渲染主体（玩家或独立 GUI 预览）持有的 GeckoLib 动画实例，避免多人共享状态污染。
public final class RiggingGeoAnimatable implements GeoAnimatable {
    private static final RawAnimation IDLE_LOOP = RawAnimation.begin().thenLoop("idle");

    private final AnimatableInstanceCache cache = new InstancedAnimatableInstanceCache(this);
    private RiggingAssetRegistry.HullVisualDef visual;

    public RiggingGeoAnimatable(RiggingAssetRegistry.HullVisualDef visual) {
        this.visual = visual;
    }

    public RiggingAssetRegistry.HullVisualDef visual() {
        return visual;
    }

    public void updateVisual(RiggingAssetRegistry.HullVisualDef nextVisual) {
        this.visual = nextVisual;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, state -> {
            BakedAnimations anims = GeckoLibCache.getBakedAnimations().get(visual.animation());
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
