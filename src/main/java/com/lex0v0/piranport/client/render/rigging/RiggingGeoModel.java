package com.lex0v0.piranport.client.render.rigging;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

// 舰装 GeckoLib 模型路由：按实例当前 HullVisualDef 动态返回 geo、texture 与 animation 资源路径。
public final class RiggingGeoModel extends GeoModel<RiggingGeoAnimatable> {
    private long renderSequence;

    @Override
    public void handleAnimations(RiggingGeoAnimatable animatable, long instanceId,
                                 AnimationState<RiggingGeoAnimatable> state, float partialTick) {
        // 两个渲染通道共享烘焙骨骼；每次重绘重放姿态，动画管理器仍由实例独占。
        super.handleAnimations(animatable, ++renderSequence, state, partialTick);
    }

    @Override
    public ResourceLocation getModelResource(RiggingGeoAnimatable animatable, @Nullable GeoRenderer<RiggingGeoAnimatable> renderer) {
        return animatable.visual().geoModel();
    }

    @Override
    public ResourceLocation getModelResource(RiggingGeoAnimatable animatable) {
        return animatable.visual().geoModel();
    }

    @Override
    public ResourceLocation getTextureResource(RiggingGeoAnimatable animatable, @Nullable GeoRenderer<RiggingGeoAnimatable> renderer) {
        return animatable.visual().texture();
    }

    @Override
    public ResourceLocation getTextureResource(RiggingGeoAnimatable animatable) {
        return animatable.visual().texture();
    }

    @Override
    public ResourceLocation getAnimationResource(RiggingGeoAnimatable animatable) {
        return animatable.visual().animation();
    }

    @Override
    public RenderType getRenderType(RiggingGeoAnimatable animatable, ResourceLocation texture) {
        // 玩家模型层做了单轴 Y 翻转，使用 NoCull 避免背面剔除异常。
        return RenderType.entityCutoutNoCull(texture);
    }
}
