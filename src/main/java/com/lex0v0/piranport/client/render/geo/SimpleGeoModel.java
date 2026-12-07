package com.lex0v0.piranport.client.render.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.GeoRenderer;

// 共享 GeckoLib 模型路由与零居中偏移对象渲染器（严格位于 client.render.geo，满足 ArchUnit R7）。
public class SimpleGeoModel<T extends SimpleGeoAnimatable> extends GeoModel<T> {
    @Override
    public ResourceLocation getModelResource(T animatable, @Nullable GeoRenderer<T> renderer) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getModelResource(T animatable) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getTextureResource(T animatable, @Nullable GeoRenderer<T> renderer) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return animatable.animation();
    }

    @Override
    public RenderType getRenderType(T animatable, ResourceLocation texture) {
        return RenderType.entityCutoutNoCull(texture);
    }

    // 去除 GeoObjectRenderer 默认的 (0.5, 0.51, 0.5) 方块居中偏移，直接锚定在调用方原点。
    public static class OriginRenderer<T extends SimpleGeoAnimatable> extends GeoObjectRenderer<T> {
        public OriginRenderer(GeoModel<T> model) {
            super(model);
        }

        @Override
        public void preRender(PoseStack poseStack, T animatable, BakedGeoModel model,
                              @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                              boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender,
                    partialTick, packedLight, packedOverlay);
        }
    }
}
