package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import net.minecraft.resources.ResourceLocation;

// 单个渲染主体（玩家或独立 GUI 预览）持有的 GeckoLib 动画实例，避免多人共享状态污染。
public final class RiggingGeoAnimatable extends SimpleGeoAnimatable {
    private RiggingAssetRegistry.HullVisualDef visual;

    public RiggingGeoAnimatable(RiggingAssetRegistry.HullVisualDef visual) {
        super("main", 4);
        this.visual = visual;
    }

    public RiggingAssetRegistry.HullVisualDef visual() { return visual; }
    public void updateVisual(RiggingAssetRegistry.HullVisualDef nextVisual) { this.visual = nextVisual; }

    @Override public ResourceLocation geoModel() { return visual.geoModel(); }
    @Override public ResourceLocation texture() { return visual.texture(); }
    @Override public ResourceLocation animation() { return visual.animation(); }
}
