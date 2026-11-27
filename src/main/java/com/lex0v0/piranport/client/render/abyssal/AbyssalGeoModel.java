package com.lex0v0.piranport.client.render.abyssal;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

// 深海人形/标靶模型路由：仅按名称绑定核心控制骨（head/turret/turret_left/turret_right），不限分辨率与子骨数，原生兼容外部高精模型包热替换。
final class AbyssalGeoModel extends GeoModel<AbyssalGeoAnimatable> {
    @Override
    public ResourceLocation getModelResource(AbyssalGeoAnimatable animatable, @Nullable GeoRenderer<AbyssalGeoAnimatable> renderer) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getModelResource(AbyssalGeoAnimatable animatable) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getTextureResource(AbyssalGeoAnimatable animatable, @Nullable GeoRenderer<AbyssalGeoAnimatable> renderer) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getTextureResource(AbyssalGeoAnimatable animatable) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getAnimationResource(AbyssalGeoAnimatable animatable) {
        return animatable.animation();
    }

    @Override
    public RenderType getRenderType(AbyssalGeoAnimatable animatable, ResourceLocation texture) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public void setCustomAnimations(AbyssalGeoAnimatable animatable, long instanceId, AnimationState<AbyssalGeoAnimatable> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);
        var processor = getAnimationProcessor();
        GeoBone head = processor.getBone("head");
        if (head != null) {
            head.setRotY(animatable.relativeHeadYawRad());
            head.setRotX(animatable.headPitchRad());
        }
        float turretRad = animatable.relativeTurretYawRad();
        GeoBone singleTurret = processor.getBone("turret");
        if (singleTurret != null) {
            singleTurret.setRotY(turretRad);
        }
        GeoBone leftTurret = processor.getBone("turret_left");
        if (leftTurret != null) {
            leftTurret.setRotY(turretRad);
        }
        GeoBone rightTurret = processor.getBone("turret_right");
        if (rightTurret != null) {
            rightTurret.setRotY(turretRad);
        }
    }
}
