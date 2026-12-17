package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.loading.object.BakedAnimations;

// 单个渲染主体（玩家或独立 GUI 预览）持有的 GeckoLib 动画实例，避免多人共享状态污染。
public final class RiggingGeoAnimatable extends SimpleGeoAnimatable {
    private RiggingAssetRegistry.HullVisualDef visual;

    public RiggingGeoAnimatable(RiggingAssetRegistry.HullVisualDef visual) {
        super("main", 4);
        this.visual = visual;
    }

    public RiggingAssetRegistry.HullVisualDef visual() { return visual; }
    public void updateVisual(RiggingAssetRegistry.HullVisualDef nextVisual) { this.visual = nextVisual; }

    private String clip = "idle";
    private RawAnimation loop = IDLE_LOOP;
    private String fallback = "idle";
    private RawAnimation fallbackLoop = IDLE_LOOP;

    void selectGait(@Nullable ResourceLocation ship, String gait) {
        if (!fallback.equals(gait)) {
            fallback = gait;
            fallbackLoop = RawAnimation.begin().thenLoop(gait);
        }
        String key = ship == null ? gait : ship.getPath() + "." + gait;
        if (!clip.equals(key)) {
            clip = key;
            loop = RawAnimation.begin().thenLoop(key);
        }
    }

    @Override
    protected PlayState selectAnimation(BakedAnimations anims, AnimationState<? extends SimpleGeoAnimatable> state) {
        if (anims.getAnimation(clip) != null) return state.setAndContinue(loop);
        if (anims.getAnimation(fallback) != null) return state.setAndContinue(fallbackLoop);
        return super.selectAnimation(anims, state);
    }

    @Override public ResourceLocation geoModel() { return visual.geoModel(); }
    @Override public ResourceLocation texture() { return visual.texture(); }
    @Override public ResourceLocation animation() { return visual.animation(); }
}
