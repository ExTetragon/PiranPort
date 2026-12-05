package com.lex0v0.piranport.domain.world;

// 将二维结构密度换算为随机散布网格。
public final class StructureDensityMath {
    public static final String KEY_PORTAL_RUIN = "portal_ruin";
    public static final String KEY_SUPPLY_STATION = "supply_station";
    public static final String KEY_OUTPOST = "outpost";
    public static final String KEY_ABYSSAL_BASE = "abyssal_base";
    public static final String KEY_OVERWORLD_CAMPAIGN = "overworld_campaign_site";
    public static final String KEY_ABYSSAL_CAMPAIGN = "abyssal_will_campaign_site";
    public static final String KEY_DECISIVE_MAIN_ISLAND = "decisive_main_island";

    public record EffectiveGrid(boolean enabled, int spacing, int separation) {}

    private StructureDensityMath() {}

    public static boolean isDensityEnabled(double density) {
        return Double.isFinite(density) && density > 0.0;
    }

    public static EffectiveGrid computeEffectiveGrid(int baseSpacing, int baseSeparation, double density) {
        boolean enabled = isDensityEnabled(density);
        double scale = enabled ? Math.sqrt(Math.clamp(density, 0.25, 4.0)) : 1.0;
        int spacing = Math.clamp(Math.round(baseSpacing / scale), 4, 256);
        int separation = Math.clamp(Math.round(baseSeparation / scale), 1, spacing - 2);
        return new EffectiveGrid(enabled, spacing, separation);
    }
}
