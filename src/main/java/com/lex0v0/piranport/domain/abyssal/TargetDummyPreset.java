package com.lex0v0.piranport.domain.abyssal;

// 演习标靶四档预设：覆盖无甲/中甲/重甲与静止/定速巡航，一键切换用于 HE/AP 与火控提前量验收。
public enum TargetDummyPreset {
    STATIC_UNARMORED("static_unarmored", 0.0, 0.0, 0.0),
    STATIC_HEAVY("static_heavy", 20.0, 4.0, 0.0),
    CRUISE_MEDIUM("cruise_medium", 10.0, 2.0, 0.20),
    CRUISE_HEAVY("cruise_heavy", 20.0, 4.0, 0.20);

    private final String keySuffix;
    private final double armor;
    private final double armorToughness;
    private final double cruiseSpeed;

    TargetDummyPreset(String keySuffix, double armor, double armorToughness, double cruiseSpeed) {
        this.keySuffix = keySuffix;
        this.armor = armor;
        this.armorToughness = armorToughness;
        this.cruiseSpeed = cruiseSpeed;
    }

    public String translationKey() {
        return "entity.piranport.naval_target_dummy.preset." + keySuffix;
    }

    public double armor() { return armor; }
    public double armorToughness() { return armorToughness; }
    public double cruiseSpeed() { return cruiseSpeed; }
    public boolean cruising() { return cruiseSpeed > 0.001; }

    public TargetDummyPreset next() {
        TargetDummyPreset[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static TargetDummyPreset fromOrdinal(int ordinal) {
        TargetDummyPreset[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : STATIC_UNARMORED;
    }
}
