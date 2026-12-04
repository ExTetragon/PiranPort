package com.lex0v0.piranport.client.render.npc;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

// 港区独立 NPC GeoModel 路由：仅绑定核心控制骨 head，原生兼容外部高精模型资源包热替换。
final class PortNpcGeoModel extends GeoModel<PortNpcGeoAnimatable> {
    @Override
    public ResourceLocation getModelResource(PortNpcGeoAnimatable animatable, @Nullable GeoRenderer<PortNpcGeoAnimatable> renderer) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getModelResource(PortNpcGeoAnimatable animatable) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getTextureResource(PortNpcGeoAnimatable animatable, @Nullable GeoRenderer<PortNpcGeoAnimatable> renderer) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getTextureResource(PortNpcGeoAnimatable animatable) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getAnimationResource(PortNpcGeoAnimatable animatable) {
        return animatable.animation();
    }

    @Override
    public RenderType getRenderType(PortNpcGeoAnimatable animatable, ResourceLocation texture) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public void setCustomAnimations(PortNpcGeoAnimatable animatable, long instanceId, AnimationState<PortNpcGeoAnimatable> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        GeoBone head = getAnimationProcessor().getBone("head");
        if (head != null) {
            head.setRotY(animatable.relativeHeadYawRad());
            head.setRotX(animatable.headPitchRad());
        }
    }
}
