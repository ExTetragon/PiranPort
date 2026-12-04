package com.lex0v0.piranport.domain.world;

// 深海意志世界与跨维传送门纯领域常量与纯数学工具（零 Minecraft Level/内容物依赖，满足 ArchUnit R4）。
public final class AbyssalDimensionConstants {
    public static final String MOD_ID = "piranport";

    public static final String DIMENSION_PATH = "abyssal_will";
    public static final String DIMENSION_ID = MOD_ID + ":" + DIMENSION_PATH;

    public static final String BIOME_DARKTIDE_OCEAN = "darktide_ocean";
    public static final String BIOME_SHROUDED_FJORD = "shrouded_fjord";
    public static final String BIOME_CRIMSON_TIDE_SEA = "crimson_tide_sea";

    public static final int MIN_PORTAL_WIDTH = 2;
    public static final int MAX_PORTAL_WIDTH = 21;
    public static final int MIN_PORTAL_HEIGHT = 3;
    public static final int MAX_PORTAL_HEIGHT = 21;

    public static final int PORTAL_TRANSITION_TICKS = 20;
    public static final int CREATIVE_PORTAL_TRANSITION_TICKS = 1;
    public static final int PORTAL_SEARCH_RADIUS = 128;
    public static final int PORTAL_SAFE_ZONE_RADIUS = 32;
    public static final int RETURN_DOCK_HALF_SIZE = 5;

    public static final int DIMENSION_MIN_Y = 0;
    public static final int DIMENSION_HEIGHT = 320;
    public static final int DIMENSION_SEA_LEVEL = 127;
    public static final int DIMENSION_BEDROCK_SOLID_CEILING = 19;

    public static final int OVERWORLD_DEEP_OCEAN_MIN_DEPTH = 14;
    public static final int ABYSSAL_DEEP_OCEAN_MIN_DEPTH = 56;

    public static final int HOMING_BUOY_MAX_CHARGES = 4;

    public static final float SHROUDED_FJORD_FF_MULTIPLIER = 0.5F;

    public static final float DARKTIDE_FOG_NEAR = 18.0F;
    public static final float DARKTIDE_FOG_FAR = 136.0F;
    public static final float SHROUDED_FJORD_FOG_NEAR = 8.0F;
    public static final float SHROUDED_FJORD_FOG_FAR = 48.0F;
    public static final float CRIMSON_TIDE_FOG_NEAR = 12.0F;
    public static final float CRIMSON_TIDE_FOG_FAR = 96.0F;

    private AbyssalDimensionConstants() {}

    public static boolean isValidPortalInnerSize(int width, int height) {
        return width >= MIN_PORTAL_WIDTH && width <= MAX_PORTAL_WIDTH
                && height >= MIN_PORTAL_HEIGHT && height <= MAX_PORTAL_HEIGHT;
    }

    public static int deepOceanMinDepthForDimension(String dimId) {
        return DIMENSION_ID.equals(dimId) ? ABYSSAL_DEEP_OCEAN_MIN_DEPTH : OVERWORLD_DEEP_OCEAN_MIN_DEPTH;
    }

    public static int homingBuoyLightLevel(int charges) {
        return switch (Math.clamp(charges, 0, HOMING_BUOY_MAX_CHARGES)) {
            case 1 -> 4;
            case 2 -> 8;
            case 3 -> 11;
            case 4 -> 15;
            default -> 0;
        };
    }

    public static int homingBuoyComparatorSignal(int charges) {
        int clamped = Math.clamp(charges, 0, HOMING_BUOY_MAX_CHARGES);
        return (clamped * 15) / HOMING_BUOY_MAX_CHARGES;
    }
}
