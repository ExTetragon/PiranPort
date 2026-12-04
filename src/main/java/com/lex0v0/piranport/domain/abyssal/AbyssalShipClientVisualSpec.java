package com.lex0v0.piranport.domain.abyssal;

// 联机同步客户端轻量视图：仅下发客户端渲染与显示名称所需的最小子集，避免冗余同步服务端 AI/战斗数值。
public record AbyssalShipClientVisualSpec(
        String id,
        AbyssalHullClass hullClass,
        AbyssalTier tier,
        String displayNameKey,
        AbyssalShipVisual visual) {

    public AbyssalShipClientVisualSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("AbyssalShipClientVisualSpec id must not be blank");
        }
        hullClass = hullClass == null ? AbyssalHullClass.HEAVY_CRUISER : hullClass;
        tier = tier == null ? AbyssalTier.TIER_1 : tier;
        displayNameKey = displayNameKey == null ? "" : displayNameKey.trim();
        visual = visual == null ? AbyssalShipVisual.INHERIT : visual;
    }

    public static AbyssalShipClientVisualSpec fromSpec(AbyssalShipSpec spec) {
        return new AbyssalShipClientVisualSpec(
                spec.id(),
                spec.identity().hullClass(),
                spec.identity().tier(),
                spec.identity().displayNameKey(),
                spec.visual());
    }
}
