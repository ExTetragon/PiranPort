package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;

// 主炮可切换弹种：与固定弹药物品一一对应，不修改底层弹药枚举。
public enum ShellType {
    HE(AmmunitionType.HIGH_EXPLOSIVE_SHELL, 1.00F, "he"),
    AP(AmmunitionType.ARMOR_PIERCING_SHELL, 1.00F, "ap"),
    AA(AmmunitionType.ANTI_AIRCRAFT_SHELL, 0.75F, "aa");

    public static final float AA_AERIAL_MULTIPLIER = 1.60F;

    private final AmmunitionType ammunitionType;
    private final float damageMultiplier;
    private final String keySuffix;

    ShellType(AmmunitionType ammunitionType, float damageMultiplier, String keySuffix) {
        this.ammunitionType = ammunitionType;
        this.damageMultiplier = damageMultiplier;
        this.keySuffix = keySuffix;
    }

    public AmmunitionType ammunitionType() { return ammunitionType; }
    public float damageMultiplier() { return damageMultiplier; }
    public String translationKey() { return "hud.piranport.combat.shell." + keySuffix; }

    public ShellType next() {
        ShellType[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static ShellType fromOrdinal(int ordinal) {
        ShellType[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : HE;
    }
}
