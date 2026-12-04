package com.lex0v0.piranport.domain.abyssal;

// 深海型号战术倾向与交战距离/潜航双深度参数（零 MC 实体依赖）。
public record AbyssalShipDoctrine(
        AbyssalDoctrineArchetype archetype,
        double minEngageRange,
        double maxEngageRange,
        String preferredRole,
        double submergedCruiseDepth,
        double submergedEvadeDepth,
        int submergedEvadeTicks) {

    public static final double DEFAULT_SUBMERGED_CRUISE_DEPTH = 3.5;
    public static final double DEFAULT_SUBMERGED_EVADE_DEPTH = 6.5;
    public static final int DEFAULT_SUBMERGED_EVADE_TICKS = 100;

    public AbyssalShipDoctrine {
        archetype = archetype == null ? AbyssalDoctrineArchetype.BROADSIDE_LINE : archetype;
        if (!Double.isFinite(minEngageRange) || minEngageRange < 0.0
                || !Double.isFinite(maxEngageRange) || maxEngageRange < minEngageRange
                || !Double.isFinite(submergedCruiseDepth) || submergedCruiseDepth < 1.0
                || !Double.isFinite(submergedEvadeDepth) || submergedEvadeDepth < submergedCruiseDepth
                || submergedEvadeTicks < 0) {
            throw new IllegalArgumentException("Invalid AbyssalShipDoctrine parameters");
        }
        preferredRole = (preferredRole == null || preferredRole.isBlank())
                ? defaultRoleForArchetype(archetype) : preferredRole.trim();
    }

    public static String defaultRoleForArchetype(AbyssalDoctrineArchetype archetype) {
        return switch (archetype) {
            case TORPEDO_DASH -> "VANGUARD";
            case AA_ASW_SCREEN -> "SCREEN";
            case BROADSIDE_LINE, FLANK_KITE, LONG_RANGE_ANCHOR -> "MAIN_LINE";
            case STANDOFF_CARRIER -> "CARRIER";
            case SUB_AMBUSH_DIVE -> "SUB_FLANK";
            case EVASIVE_SUPPORT -> "SUPPORT";
        };
    }

    public static AbyssalShipDoctrine defaultFor(AbyssalHullClass hull, double minEngage, double maxEngage) {
        AbyssalDoctrineArchetype arch = AbyssalDoctrineArchetype.defaultForHull(hull);
        double min = Math.max(0.0, minEngage);
        double max = Math.max(min, maxEngage);
        return new AbyssalShipDoctrine(
                arch, min, max, defaultRoleForArchetype(arch),
                DEFAULT_SUBMERGED_CRUISE_DEPTH, DEFAULT_SUBMERGED_EVADE_DEPTH, DEFAULT_SUBMERGED_EVADE_TICKS);
    }
}
