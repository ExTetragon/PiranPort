package com.lex0v0.piranport.domain.abyssal;

// 演习标靶六档预设：4 档水面（无甲/中甲/重甲 × 静止/巡航）+ 2 档水下定深潜靶（静止/巡航），用于主炮/深弹/声呐/鱼雷验收。
public enum TargetDummyPreset {
    STATIC_UNARMORED("static_unarmored", 0.0, 0.0, 0.0, false, 0.0),
    STATIC_HEAVY("static_heavy", 20.0, 4.0, 0.0, false, 0.0),
    CRUISE_MEDIUM("cruise_medium", 10.0, 2.0, 0.20, false, 0.0),
    CRUISE_HEAVY("cruise_heavy", 20.0, 4.0, 0.20, false, 0.0),
    STATIC_SUBMERGED("static_submerged", 10.0, 2.0, 0.0, true, 4.0),
    CRUISE_SUBMERGED("cruise_submerged", 10.0, 2.0, 0.15, true, 4.0);

    private final String keySuffix;
    private final double armor;
    private final double armorToughness;
    private final double cruiseSpeed;
    private final boolean submerged;
    private final double submergedDepth;

    TargetDummyPreset(String keySuffix, double armor, double armorToughness, double cruiseSpeed,
                      boolean submerged, double submergedDepth) {
        this.keySuffix = keySuffix;
        this.armor = armor;
        this.armorToughness = armorToughness;
        this.cruiseSpeed = cruiseSpeed;
        this.submerged = submerged;
        this.submergedDepth = submergedDepth;
    }

    public String translationKey() {
        return "entity.piranport.naval_target_dummy.preset." + keySuffix;
    }

    public double armor() { return armor; }
    public double armorToughness() { return armorToughness; }
    public double cruiseSpeed() { return cruiseSpeed; }
    public boolean cruising() { return cruiseSpeed > 0.001; }
    public boolean submerged() { return submerged; }
    public double submergedDepth() { return submergedDepth; }

    public TargetDummyPreset next() {
        TargetDummyPreset[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static TargetDummyPreset fromOrdinal(int ordinal) {
        TargetDummyPreset[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : STATIC_UNARMORED;
    }
}
