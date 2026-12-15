package com.lex0v0.piranport.domain.abyssal;

// 联机同步客户端轻量视图：仅下发客户端渲染与显示名称所需的最小子集（含 1 字节武器位掩码），避免冗余同步服务端 AI/战斗数值。
public record AbyssalShipClientVisualSpec(
        String id,
        AbyssalHullClass hullClass,
        AbyssalTier tier,
        String displayNameKey,
        AbyssalShipVisual visual,
        byte weaponFeatureMask) {

    public static final byte BIT_MAIN_GUN = 1 << 0;
    public static final byte BIT_SECONDARY_AA = 1 << 1;
    public static final byte BIT_TORPEDO = 1 << 2;
    public static final byte BIT_ASW_SONAR = 1 << 3;
    public static final byte BIT_MISSILE = 1 << 4;
    public static final byte BIT_AIR_WING = 1 << 5;

    public AbyssalShipClientVisualSpec(
            String id,
            AbyssalHullClass hullClass,
            AbyssalTier tier,
            String displayNameKey,
            AbyssalShipVisual visual) {
        this(id, hullClass, tier, displayNameKey, visual, (byte) 0);
    }

    public AbyssalShipClientVisualSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("AbyssalShipClientVisualSpec id must not be blank");
        }
        hullClass = hullClass == null ? AbyssalHullClass.HEAVY_CRUISER : hullClass;
        tier = tier == null ? AbyssalTier.TIER_1 : tier;
        displayNameKey = displayNameKey == null ? "" : displayNameKey.trim();
        visual = visual == null ? AbyssalShipVisual.INHERIT : visual;
    }

    public boolean hasMainGun() { return (weaponFeatureMask & BIT_MAIN_GUN) != 0; }
    public boolean hasSecondaryAa() { return (weaponFeatureMask & BIT_SECONDARY_AA) != 0; }
    public boolean hasTorpedo() { return (weaponFeatureMask & BIT_TORPEDO) != 0; }
    public boolean hasAswSonar() { return (weaponFeatureMask & BIT_ASW_SONAR) != 0; }
    public boolean hasMissile() { return (weaponFeatureMask & BIT_MISSILE) != 0; }
    public boolean hasAirWing() { return (weaponFeatureMask & BIT_AIR_WING) != 0; }

    public static byte deriveWeaponFeatureMask(AbyssalWeaponLoadout weapons) {
        if (weapons == null) return 0;
        int mask = 0;
        if (weapons.mainBattery() != null) mask |= BIT_MAIN_GUN;
        if (weapons.secondaryAa() != null && (weapons.secondaryAa().hasSurfaceDefense() || weapons.secondaryAa().hasAntiAir())) {
            mask |= BIT_SECONDARY_AA;
        }
        if (weapons.torpedoTube() != null) mask |= BIT_TORPEDO;
        if (weapons.aswSuite() != null && (weapons.aswSuite().hasSonar() || weapons.aswSuite().hasDepthCharge())) {
            mask |= BIT_ASW_SONAR;
        }
        if (weapons.missilePod() != null && !weapons.missilePod().isEmpty()) mask |= BIT_MISSILE;
        if (weapons.airWing() != null) mask |= BIT_AIR_WING;
        return (byte) mask;
    }

    public static AbyssalShipClientVisualSpec fromSpec(AbyssalShipSpec spec) {
        return new AbyssalShipClientVisualSpec(
                spec.id(),
                spec.identity().hullClass(),
                spec.identity().tier(),
                spec.identity().displayNameKey(),
                spec.visual(),
                deriveWeaponFeatureMask(spec.weapons()));
    }
}
