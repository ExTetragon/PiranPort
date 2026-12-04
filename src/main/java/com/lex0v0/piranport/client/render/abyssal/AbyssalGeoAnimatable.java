package com.lex0v0.piranport.client.render.abyssal;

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

// 客户端独占的深海人形与演习标靶 GeckoLib 动画包装实例（严守 ArchUnit R7，支持 idle/cruise/charge 状态切换）。
final class AbyssalGeoAnimatable implements GeoAnimatable {
    private static final RawAnimation IDLE_LOOP = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation CRUISE_LOOP = RawAnimation.begin().thenLoop("cruise");
    private static final RawAnimation CHARGE_LOOP = RawAnimation.begin().thenLoop("charge");

    private final AnimatableInstanceCache cache = new InstancedAnimatableInstanceCache(this);
    private final ResourceLocation geoModel;
    private final ResourceLocation texture;
    private final ResourceLocation animation;
    private int chargingTintArgb = com.lex0v0.piranport.domain.abyssal.AbyssalShipVisual.DEFAULT_CHARGING_TINT;
    private boolean cruising;
    private boolean charging;
    private float relativeTurretYawRad;
    private float relativeHeadYawRad;
    private float headPitchRad;

    AbyssalGeoAnimatable(ResourceLocation geoModel, ResourceLocation texture, ResourceLocation animation) {
        this.geoModel = geoModel;
        this.texture = texture;
        this.animation = animation;
    }

    boolean matchesAssets(ResourceLocation geo, ResourceLocation tex, ResourceLocation anim) {
        return geoModel.equals(geo) && texture.equals(tex) && animation.equals(anim);
    }

    ResourceLocation geoModel() { return geoModel; }
    ResourceLocation texture() { return texture; }
    ResourceLocation animation() { return animation; }
    int chargingTintArgb() { return chargingTintArgb; }
    float relativeTurretYawRad() { return relativeTurretYawRad; }
    float relativeHeadYawRad() { return relativeHeadYawRad; }
    float headPitchRad() { return headPitchRad; }
    boolean charging() { return charging; }

    void updateFrameState(boolean cruising, boolean charging, float relativeTurretYawRad,
                          float relativeHeadYawRad, float headPitchRad, int chargingTintArgb) {
        this.cruising = cruising;
        this.charging = charging;
        this.relativeTurretYawRad = relativeTurretYawRad;
        this.relativeHeadYawRad = relativeHeadYawRad;
        this.headPitchRad = headPitchRad;
        this.chargingTintArgb = chargingTintArgb;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "hull_motion", 3, state -> {
            BakedAnimations anims = GeckoLibCache.getBakedAnimations().get(animation);
            if (anims == null) return PlayState.STOP;
            if (charging && anims.getAnimation("charge") != null) {
                return state.setAndContinue(CHARGE_LOOP);
            }
            if (cruising && anims.getAnimation("cruise") != null) {
                return state.setAndContinue(CRUISE_LOOP);
            }
            if (anims.getAnimation("idle") != null) {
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
