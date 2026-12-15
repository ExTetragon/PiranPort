package com.lex0v0.piranport.domain.abyssal;

// 纯领域水面标靶与深海具体型号规格定义（零 MC 实体与客户端依赖，支持数据驱动型号化、外观路由、战术倾向、友伤策略与 6 槽模块化武器）。
public record AbyssalShipSpec(
        String id,
        double maxHealth,
        double armor,
        double armorToughness,
        double knockbackResistance,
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
        float shellSplashRadius,
        AbyssalShipIdentity identity,
        AbyssalShipVisual visual,
        AbyssalShipDoctrine doctrine,
        AbyssalFriendlyFireSpec friendlyFire,
        AbyssalWeaponLoadout weapons,
        double bossImpactPoints) {

    public AbyssalShipSpec(
            String id, double maxHealth, double armor, double armorToughness, double knockbackResistance,
            double cruiseSpeed, double sightRange, double minEngageRange, double maxEngageRange,
            int fireIntervalTicks, int telegraphTicks, int volleySize, int volleyStaggerTicks,
            float shellDamage, float shellSpeed, float shellGravity, float shellSplashRadius,
            AbyssalShipIdentity identity, AbyssalShipVisual visual,
            AbyssalShipDoctrine doctrine, AbyssalFriendlyFireSpec friendlyFire, AbyssalWeaponLoadout weapons) {
        this(id, maxHealth, armor, armorToughness, knockbackResistance, cruiseSpeed, sightRange,
                minEngageRange, maxEngageRange, fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                shellDamage, shellSpeed, shellGravity, shellSplashRadius,
                identity, visual, doctrine, friendlyFire, weapons, 0.0);
    }

    public AbyssalShipSpec(
            String id,
            double maxHealth,
            double armor,
            double armorToughness,
            double knockbackResistance,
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
            float shellSplashRadius,
            AbyssalShipIdentity identity,
            AbyssalShipVisual visual) {
        this(id, maxHealth, armor, armorToughness, knockbackResistance, cruiseSpeed, sightRange,
                minEngageRange, maxEngageRange, fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                shellDamage, shellSpeed, shellGravity, shellSplashRadius,
                identity, visual,
                null, AbyssalFriendlyFireSpec.INHERIT, null, 0.0);
    }

    public AbyssalShipSpec(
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
        this(id, maxHealth, armor, armorToughness, 0.5, cruiseSpeed, sightRange, minEngageRange, maxEngageRange,
                fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                shellDamage, shellSpeed, shellGravity, shellSplashRadius,
                AbyssalShipIdentity.defaultFor(AbyssalHullClass.fromLegacySpecId(id), id, 20),
                AbyssalShipVisual.INHERIT,
                null, AbyssalFriendlyFireSpec.INHERIT, null, 0.0);
    }

    public AbyssalShipSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("AbyssalShipSpec id must not be blank");
        }
        if (!Double.isFinite(maxHealth) || maxHealth < 1.0
                || !Double.isFinite(armor) || armor < 0.0
                || !Double.isFinite(armorToughness) || armorToughness < 0.0
                || !Double.isFinite(knockbackResistance) || knockbackResistance < 0.0 || knockbackResistance > 1.0
                || !Double.isFinite(cruiseSpeed) || cruiseSpeed < 0.0
                || !Double.isFinite(sightRange) || sightRange < 0.0
                || !Double.isFinite(minEngageRange) || minEngageRange < 0.0
                || !Double.isFinite(maxEngageRange) || maxEngageRange < minEngageRange
                || fireIntervalTicks < 0 || telegraphTicks < 0 || volleySize < 0 || volleyStaggerTicks < 0
                || !Float.isFinite(shellDamage) || shellDamage < 0.0F
                || !Float.isFinite(shellSpeed) || shellSpeed < 0.0F
                || !Float.isFinite(shellGravity) || shellGravity < 0.0F
                || !Float.isFinite(shellSplashRadius) || shellSplashRadius < 0.0F
                || !Double.isFinite(bossImpactPoints) || bossImpactPoints < 0.0 || bossImpactPoints > 100.0) {
            throw new IllegalArgumentException("Invalid AbyssalShipSpec numeric fields for " + id);
        }
        identity = identity == null
                ? AbyssalShipIdentity.defaultFor(AbyssalHullClass.fromLegacySpecId(id), id, 20)
                : identity;
        visual = visual == null ? AbyssalShipVisual.INHERIT : visual;
        doctrine = doctrine == null
                ? AbyssalShipDoctrine.defaultFor(identity.hullClass(), minEngageRange, maxEngageRange)
                : doctrine;
        friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
        weapons = weapons == null
                ? AbyssalWeaponLoadout.deriveLegacyDefault(
                        identity.hullClass(), sightRange, minEngageRange, maxEngageRange,
                        fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                        shellDamage, shellSpeed, shellGravity, shellSplashRadius)
                : weapons;
    }

    public AbyssalHullClass hullClass() {
        return identity.hullClass();
    }

    public AbyssalTier tier() {
        return identity.tier();
    }

    public AbyssalShipClientVisualSpec toClientVisual() {
        return AbyssalShipClientVisualSpec.fromSpec(this);
    }

    public static final AbyssalShipSpec TARGET_DUMMY = new AbyssalShipSpec(
            "naval_target_dummy",
            1000.0, 0.0, 0.0, 1.0, 0.20,
            0.0, 0.0, 0.0,
            0, 0, 0, 0,
            0.0F, 0.0F, 0.0F, 0.0F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.TARGET_DUMMY, "naval_target_dummy", 0),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_CRUISER = new AbyssalShipSpec(
            "abyssal_cruiser",
            125.0, 10.0, 2.0, 0.85, 0.10,
            40.0, 18.0, 34.0,
            70, 12, 2, 4,
            12.0F, 1.55F, 0.032F, 2.2F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.HEAVY_CRUISER, "abyssal_cruiser", 25),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_LIGHT_CARRIER = new AbyssalShipSpec(
            "abyssal_light_carrier",
            110.0, 6.0, 0.0, 0.80, 0.09,
            88.0, 48.0, 72.0,
            220, 16, 1, 0,
            8.0F, 1.45F, 0.028F, 1.5F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.LIGHT_CARRIER, "abyssal_light_carrier", 25),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_SUPPLY_SHIP = new AbyssalShipSpec(
            "abyssal_supply_ship",
            35.0, 2.0, 0.0, 0.25, 0.11,
            36.0, 24.0, 42.0,
            110, 14, 1, 0,
            4.0F, 1.25F, 0.030F, 1.2F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.SUPPLY_SHIP, "abyssal_supply_ship", 15),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_DESTROYER = new AbyssalShipSpec(
            "abyssal_destroyer",
            40.0, 2.0, 0.0, 0.35, 0.17,
            38.0, 12.0, 24.0,
            44, 10, 2, 3,
            6.0F, 1.65F, 0.028F, 1.5F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.DESTROYER, "abyssal_destroyer", 12),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_LIGHT_CRUISER = new AbyssalShipSpec(
            "abyssal_light_cruiser",
            70.0, 6.0, 0.0, 0.60, 0.13,
            40.0, 16.0, 30.0,
            58, 12, 2, 4,
            8.5F, 1.58F, 0.030F, 1.8F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.LIGHT_CRUISER, "abyssal_light_cruiser", 18),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_BATTLECRUISER = new AbyssalShipSpec(
            "abyssal_battlecruiser",
            180.0, 12.0, 2.0, 0.70, 0.13,
            60.0, 28.0, 56.0,
            85, 15, 3, 4,
            15.0F, 1.75F, 0.028F, 2.4F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.BATTLECRUISER, "abyssal_battlecruiser", 35),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_SUBMARINE = new AbyssalShipSpec(
            "abyssal_submarine",
            45.0, 2.0, 0.0, 0.50, 0.12,
            44.0, 14.0, 34.0,
            130, 14, 1, 0,
            14.0F, 0.78F, 0.020F, 2.0F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.SUBMARINE, "abyssal_submarine", 18),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_BATTLESHIP = new AbyssalShipSpec(
            "abyssal_battleship",
            260.0, 16.0, 4.0, 0.95, 0.08,
            64.0, 28.0, 60.0,
            105, 20, 4, 4,
            20.0F, 1.85F, 0.028F, 2.8F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.BATTLESHIP, "abyssal_battleship", 45),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_CARRIER = new AbyssalShipSpec(
            "abyssal_carrier",
            190.0, 10.0, 2.0, 0.90, 0.08,
            96.0, 52.0, 84.0,
            180, 18, 2, 0,
            10.0F, 1.50F, 0.028F, 1.8F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.CARRIER, "abyssal_carrier", 45),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec ABYSSAL_FORTRESS_TURRET = new AbyssalShipSpec(
            "abyssal_fortress_turret",
            110.0, 12.0, 2.0, 1.00, 0.0,
            48.0, 0.0, 48.0,
            64, 12, 2, 4,
            11.0F, 1.72F, 0.026F, 2.0F,
            AbyssalShipIdentity.defaultFor(AbyssalHullClass.FORTRESS_TURRET, "abyssal_fortress_turret", 25),
            AbyssalShipVisual.INHERIT);

    public static final AbyssalShipSpec BOSS_PACHINA = new AbyssalShipSpec(
            "boss_pachina",
            1400.0, 22.0, 8.0, 1.00, 0.10,
            84.0, 24.0, 74.0,
            76, 16, 5, 4,
            24.0F, 1.92F, 0.026F, 3.0F,
            new AbyssalShipIdentity(
                    AbyssalHullClass.DECISIVE_BOSS, "BOSS-Pachina", AbyssalTier.BOSS,
                    "abyssal.piranport.boss_pachina", 260, AbyssalKillRewardTier.BOSS,
                    null, java.util.List.of("boss", "decisive", "fortress_general")),
            new AbyssalShipVisual(
                    null,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("piranport", "textures/abyssal/boss_pachina.png"),
                    null, 1.30F, -1.0F, 0xFFFF55AA));

    public static final AbyssalShipSpec BOSS_SHINANO = new AbyssalShipSpec(
            "boss_shinano",
            860.0, 20.0, 8.0, 1.00, 0.11,
            90.0, 44.0, 62.0,
            124, 16, 3, 5,
            14.0F, 1.80F, 0.026F, 2.4F,
            new AbyssalShipIdentity(
                    AbyssalHullClass.DECISIVE_BOSS, "BOSS-Shinano", AbyssalTier.BOSS,
                    "abyssal.piranport.boss_shinano", 260, AbyssalKillRewardTier.BOSS,
                    null, java.util.List.of("boss", "decisive", "escort_carrier")),
            new AbyssalShipVisual(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("piranport", "geo/abyssal/abyssal_humanoid_body.geo.json"),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("piranport", "textures/abyssal/boss_shinano.png"),
                    null, 1.32F, -1.0F, 0xFF2EC4B6));

    public static final AbyssalShipSpec BOSS_ERIKA = new AbyssalShipSpec(
            "boss_erika",
            820.0, 16.0, 7.0, 1.00, 0.13,
            84.0, 18.0, 44.0,
            96, 14, 2, 4,
            13.0F, 1.75F, 0.025F, 2.2F,
            new AbyssalShipIdentity(
                    AbyssalHullClass.DECISIVE_BOSS, "BOSS-Erika", AbyssalTier.BOSS,
                    "abyssal.piranport.boss_erika", 260, AbyssalKillRewardTier.BOSS,
                    null, java.util.List.of("boss", "decisive", "submarine_admiral")),
            new AbyssalShipVisual(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("piranport", "geo/abyssal/abyssal_humanoid_body.geo.json"),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("piranport", "textures/abyssal/boss_erika.png"),
                    null, 1.24F, -1.0F, 0xFF7B2CBF));
}
