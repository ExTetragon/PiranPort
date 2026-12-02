package com.lex0v0.piranport.domain.abyssal;

// 纯领域水面标靶与原型深海舰数值定义（零 MC 实体与客户端依赖，供 0.5.x 深海体系扩展复用）。
public record AbyssalShipSpec(
        String id,
        double maxHealth,
        double armor,
        double armorToughness,
        double cruiseSpeed,
        double sightRange,
        double minEngageRange,
        double maxEngageRange,
        int fireIntervalTicks,
        int telegraphTicks,
        int volleySize,
        int volleyStaggerTicks,
        float shellDamage,
        float shellSpeed,
        float shellGravity,
        float shellSplashRadius) {

    public AbyssalShipSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("AbyssalShipSpec id must not be blank");
        }
        if (!Double.isFinite(maxHealth) || maxHealth < 1.0 || maxHealth > 100_000.0
                || !Double.isFinite(armor) || armor < 0.0 || armor > 1_000.0
                || !Double.isFinite(armorToughness) || armorToughness < 0.0 || armorToughness > 1_000.0
                || !Double.isFinite(cruiseSpeed) || cruiseSpeed < 0.0 || cruiseSpeed > 4.0
                || !Double.isFinite(sightRange) || sightRange < 0.0 || sightRange > 512.0
                || !Double.isFinite(minEngageRange) || minEngageRange < 0.0 || minEngageRange > 512.0
                || !Double.isFinite(maxEngageRange) || maxEngageRange < minEngageRange || maxEngageRange > 512.0
                || fireIntervalTicks < 0 || fireIntervalTicks > 24_000
                || telegraphTicks < 0 || telegraphTicks > 2_400
                || volleySize < 0 || volleySize > 32
                || volleyStaggerTicks < 0 || volleyStaggerTicks > 200
                || !Float.isFinite(shellDamage) || shellDamage < 0.0F || shellDamage > 10_000.0F
                || !Float.isFinite(shellSpeed) || shellSpeed < 0.0F || shellSpeed > 32.0F
                || !Float.isFinite(shellGravity) || shellGravity < 0.0F || shellGravity > 2.0F
                || !Float.isFinite(shellSplashRadius) || shellSplashRadius < 0.0F || shellSplashRadius > 32.0F) {
            throw new IllegalArgumentException("Invalid AbyssalShipSpec numeric fields for " + id);
        }
    }

    public static final AbyssalShipSpec TARGET_DUMMY = new AbyssalShipSpec(
            "naval_target_dummy",
            1000.0, 0.0, 0.0, 0.20,
            0.0, 0.0, 0.0,
            0, 0, 0, 0,
            0.0F, 0.0F, 0.0F, 0.0F);

    public static final AbyssalShipSpec ABYSSAL_CRUISER = new AbyssalShipSpec(
            "abyssal_cruiser",
            300.0, 20.0, 4.0, 0.10,
            40.0, 18.0, 34.0,
            70, 12, 2, 4,
            12.0F, 1.55F, 0.032F, 2.2F);

    public static final AbyssalShipSpec ABYSSAL_LIGHT_CARRIER = new AbyssalShipSpec(
            "abyssal_light_carrier",
            240.0, 14.0, 2.0, 0.09,
            88.0, 48.0, 72.0,
            220, 16, 1, 0,
            8.0F, 1.45F, 0.028F, 1.5F);

    public static final AbyssalShipSpec ABYSSAL_SUPPLY_SHIP = new AbyssalShipSpec(
            "abyssal_supply_ship",
            80.0, 4.0, 0.0, 0.11,
            36.0, 24.0, 42.0,
            110, 14, 1, 0,
            4.0F, 1.25F, 0.030F, 1.2F);

    public static final AbyssalShipSpec ABYSSAL_DESTROYER = new AbyssalShipSpec(
            "abyssal_destroyer",
            70.0, 6.0, 0.0, 0.17,
            38.0, 12.0, 24.0,
            44, 10, 2, 3,
            6.0F, 1.65F, 0.028F, 1.5F);

    public static final AbyssalShipSpec ABYSSAL_LIGHT_CRUISER = new AbyssalShipSpec(
            "abyssal_light_cruiser",
            140.0, 12.0, 2.0, 0.13,
            40.0, 16.0, 30.0,
            58, 12, 2, 4,
            8.5F, 1.58F, 0.030F, 1.8F);

    public static final AbyssalShipSpec ABYSSAL_BATTLECRUISER = new AbyssalShipSpec(
            "abyssal_battlecruiser",
            360.0, 16.0, 4.0, 0.13,
            60.0, 28.0, 56.0,
            85, 15, 3, 4,
            15.0F, 1.75F, 0.028F, 2.4F);

    public static final AbyssalShipSpec ABYSSAL_SUBMARINE = new AbyssalShipSpec(
            "abyssal_submarine",
            110.0, 6.0, 0.0, 0.12,
            44.0, 14.0, 34.0,
            130, 14, 1, 0,
            14.0F, 0.78F, 0.020F, 2.0F);

    public static final AbyssalShipSpec ABYSSAL_BATTLESHIP = new AbyssalShipSpec(
            "abyssal_battleship",
            560.0, 26.0, 8.0, 0.08,
            64.0, 28.0, 60.0,
            105, 20, 4, 4,
            20.0F, 1.85F, 0.028F, 2.8F);

    public static final AbyssalShipSpec ABYSSAL_CARRIER = new AbyssalShipSpec(
            "abyssal_carrier",
            420.0, 18.0, 4.0, 0.08,
            96.0, 52.0, 84.0,
            180, 18, 2, 0,
            10.0F, 1.50F, 0.028F, 1.8F);

    public static final AbyssalShipSpec ABYSSAL_FORTRESS_TURRET = new AbyssalShipSpec(
            "abyssal_fortress_turret",
            220.0, 18.0, 4.0, 0.0,
            48.0, 0.0, 48.0,
            64, 12, 2, 4,
            11.0F, 1.72F, 0.026F, 2.0F);
}
