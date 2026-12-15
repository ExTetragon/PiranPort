package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.domain.ship.ShipType;
import org.jetbrains.annotations.Nullable;

// 三元舰船甲型与弹种克制倍率矩阵（纯领域，零 MC 实体依赖）：原版/外部模组生物及标靶恒返回 1.00F。
public enum NavalArmorClass {
    LIGHT,
    MEDIUM,
    HEAVY;

    public enum NavalDamageChannel {
        HE,
        AP,
        AA,
        TORPEDO,
        BOMB,
        MISSILE
    }

    public static @Nullable NavalArmorClass fromShipType(@Nullable ShipType type) {
        if (type == null) return null;
        return switch (type) {
            case DESTROYER, SUBMARINE, MONITOR -> LIGHT;
            case LIGHT_CRUISER, HEAVY_CRUISER, LIGHT_AIRCRAFT_CARRIER -> MEDIUM;
            case BATTLECRUISER, BATTLESHIP, AIRCRAFT_CARRIER -> HEAVY;
        };
    }

    public static @Nullable NavalArmorClass fromAbyssalHull(@Nullable AbyssalHullClass hull) {
        if (hull == null || hull == AbyssalHullClass.TARGET_DUMMY) return null;
        return switch (hull) {
            case DESTROYER, SUBMARINE, SUPPLY_SHIP -> LIGHT;
            case LIGHT_CRUISER, HEAVY_CRUISER, LIGHT_CARRIER -> MEDIUM;
            case BATTLECRUISER, BATTLESHIP, CARRIER, FORTRESS_TURRET, DECISIVE_BOSS -> HEAVY;
            case TARGET_DUMMY -> null;
        };
    }

    public static float multiplier(@Nullable NavalArmorClass armorClass, @Nullable NavalDamageChannel channel) {
        if (armorClass == null || channel == null) return 1.00F;
        return switch (channel) {
            case HE -> switch (armorClass) {
                case LIGHT -> 1.15F;
                case MEDIUM -> 1.00F;
                case HEAVY -> 0.78F;
            };
            case AP -> switch (armorClass) {
                case LIGHT -> 0.85F;
                case MEDIUM -> 1.05F;
                case HEAVY -> 1.18F;
            };
            case AA -> ShellType.AA.damageMultiplier();
            case TORPEDO -> switch (armorClass) {
                case LIGHT -> 0.85F;
                case MEDIUM -> 1.00F;
                case HEAVY -> 1.15F;
            };
            case BOMB -> switch (armorClass) {
                case LIGHT -> 1.10F;
                case MEDIUM -> 1.00F;
                case HEAVY -> 0.88F;
            };
            case MISSILE -> switch (armorClass) {
                case LIGHT -> 0.90F;
                case MEDIUM -> 1.05F;
                case HEAVY -> 1.12F;
            };
        };
    }

    // 主炮对水面/地面目标已乘 ShellType.damageMultiplier()，此处仅补 HE/AP 甲型克制，防止 AA 二次乘 0.75F。
    public static float shellArmorAdjustment(@Nullable NavalArmorClass armorClass, @Nullable ShellType shellType) {
        if (armorClass == null || shellType == null) return 1.00F;
        return switch (shellType) {
            case HE -> multiplier(armorClass, NavalDamageChannel.HE);
            case AP -> multiplier(armorClass, NavalDamageChannel.AP);
            case AA -> 1.00F;
        };
    }

    // 高阶深海对原版 Protection 附魔的温和穿透比例（零 Mixin，仅作用于 DamageContainer.Reduction.ENCHANTMENTS）。
    public static float epfPierceForTier(@Nullable AbyssalTier tier) {
        if (tier == null) return 0.0F;
        return switch (tier) {
            case TIER_1, TIER_2 -> 0.0F;
            case TIER_3 -> 0.15F;
            case TIER_4, ELITE -> 0.25F;
            case BOSS -> 0.35F;
        };
    }

    // 0.6.5 敌方高阶 HE 直击低概率点火参数（T1/T2 永不点火，仅 HE 直击生效）。
    public static float hostileHeIgniteChance(@Nullable AbyssalTier tier) {
        if (tier == null) return 0.0F;
        return switch (tier) {
            case TIER_1, TIER_2 -> 0.0F;
            case TIER_3 -> 0.15F;
            case TIER_4, ELITE -> 0.20F;
            case BOSS -> 0.25F;
        };
    }

    public static float hostileHeIgniteSeconds(@Nullable AbyssalTier tier) {
        if (tier == null) return 0.0F;
        return switch (tier) {
            case TIER_1, TIER_2 -> 0.0F;
            case TIER_3 -> 3.0F;
            case TIER_4, ELITE -> 3.5F;
            case BOSS -> 4.0F;
        };
    }
}
