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
}
