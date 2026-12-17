package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.render.geo.GeoCacheGuard;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.GeckoLibCache;

// 与 PlayerModel 解耦的共享舰装渲染执行体：供原版层、第一人称管线、GUI 预览及未来舰娘本体/YSM 软联动共同复用。
public final class RiggingBodyRenderer {
    public static final RiggingBodyRenderer INSTANCE = new RiggingBodyRenderer();

    private static final float BREATH_AMPLITUDE = 0.016F;

    private RiggingGeoRenderer worldRenderer = new RiggingGeoRenderer();
    private RiggingGeoRenderer previewRenderer = new RiggingGeoRenderer();
    // 绘制入口在客户端渲染线程；世界缓存不延长玩家实体的寿命。
    private final Map<Object, CachedAnimatable> worldAnimatables = new WeakHashMap<>();
    private final Map<ResourceLocation, CachedAnimatable> previewAnimatables = new HashMap<>();
    private final GeoCacheGuard cacheGuard = new GeoCacheGuard();

    RiggingBodyRenderer() {}

    // 调用方需先把 PoseStack 变换到躯干/锚点坐标空间（PlayerModel 坐标系：+Y 向下, -Z 朝前）；本方法负责偏移、呼吸、倾角、Y 翻转与绘制。
    public boolean renderAnchored(PoseStack poseStack,
                                  MultiBufferSource bufferSource,
                                  int packedLight,
                                  float partialTick,
                                  Object animKey,
                                  RiggingRenderState state,
                                  RiggingAnimationState animState,
                                  RiggingAssetRegistry.HullVisualDef visual,
                                  RenderPassOptions options,
                                  float offsetX,
                                  float offsetY,
                                  float offsetZ,
                                  float scaleOverride) {
        var models = GeckoLibCache.getBakedModels();
        refreshBakedResources(models, GeckoLibCache.getBakedAnimations());
        if (visual == null || !models.containsKey(visual.geoModel())) {
            if (visual != null) {
                RiggingAssetRegistry.INSTANCE.warnMissingAssetOnce(visual.geoModel(), "geo model");
            }
            return false;
        }

        RiggingGeoAnimatable animatable = resolveAnimatable(animKey, state, visual);
        boolean sectional = RiggingDeployment.COMMON.equals(visual.animation());
        if (sectional) animatable.selectGait(state.shipId(), state.guiPreview() ? "idle" : animState.deployment().gait());
        RiggingGeoRenderer activeRenderer = state.guiPreview() ? previewRenderer : worldRenderer;
        float tiltDeg = (!state.guiPreview() && options.applyCruiseTilt()) ? animState.lerpTiltDeg(partialTick) : 0.0F;
        if (Math.abs(tiltDeg) <= 0.01F) tiltDeg = 0.0F;

        poseStack.pushPose();
        try {
            float breathY = 0.0F;
            if (!sectional && options.applyBreathBob()) {
                float phase = (Util.getMillis() % 3200L) / 3200.0F * Mth.TWO_PI;
                breathY = -Mth.sin(phase) * BREATH_AMPLITUDE;
            }
            poseStack.translate(offsetX, offsetY + breathY, offsetZ);
            if (tiltDeg != 0.0F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(tiltDeg));
            }
            // 从 PlayerModel (+X 左, +Y 下, -Z 前) 以 det=+1 旋回 GeckoLib (-X 左, +Y 上, -Z 前)，避免左右镜像与法线翻转。
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            if (Math.abs(visual.yawOffset()) > 0.01F) {
                poseStack.mulPose(Axis.YP.rotationDegrees(visual.yawOffset()));
            }
            float scale = scaleOverride > 0.0F ? scaleOverride : visual.scale();
            poseStack.scale(scale, scale, scale);

            activeRenderer.renderRigging(poseStack, animatable, bufferSource, packedLight, OverlayTexture.NO_OVERLAY,
                    partialTick, animKey, state, animState, visual, options);
            return true;
        } finally {
            poseStack.popPose();
        }
    }

    // GeckoLib 重载会替换两张烘焙表；即使资源 ID 没变，也不能沿用旧关键帧和骨骼。
    void refreshBakedResources(Map<?, ?> models, Map<?, ?> animations) {
        cacheGuard.refreshOnReload(models, animations, () -> {
            worldAnimatables.clear();
            previewAnimatables.clear();
            worldRenderer = new RiggingGeoRenderer();
            previewRenderer = new RiggingGeoRenderer();
        });
    }

    // 跨舰换核时若 geoModel 或 animation 发生变化，立即新建 RiggingGeoAnimatable 替换缓存，消除动画控制器过渡残留。
    RiggingGeoAnimatable resolveAnimatable(Object animKey,
                                           RiggingRenderState state,
                                           RiggingAssetRegistry.HullVisualDef visual) {
        if (state.guiPreview()) {
            ResourceLocation key = state.shipId() != null ? state.shipId() : visual.geoModel();
            CachedAnimatable cached = previewAnimatables.compute(key, (k, existing) -> refreshCached(existing, visual));
            return cached.animatable();
        }
        CachedAnimatable existing = worldAnimatables.get(animKey);
        CachedAnimatable updated = refreshCached(existing, visual);
        if (updated != existing) {
            worldAnimatables.put(animKey, updated);
        }
        return updated.animatable();
    }

    private static CachedAnimatable refreshCached(@Nullable CachedAnimatable existing,
                                                  RiggingAssetRegistry.HullVisualDef visual) {
        if (existing != null
                && Objects.equals(existing.geoModel(), visual.geoModel())
                && Objects.equals(existing.animation(), visual.animation())) {
            existing.animatable().updateVisual(visual);
            return existing;
        }
        return new CachedAnimatable(visual.geoModel(), visual.animation(), new RiggingGeoAnimatable(visual));
    }

    private record CachedAnimatable(ResourceLocation geoModel, ResourceLocation animation, RiggingGeoAnimatable animatable) {}
}
