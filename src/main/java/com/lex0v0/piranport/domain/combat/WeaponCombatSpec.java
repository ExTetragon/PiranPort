package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.MissileRole;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

// 单型武器/副炮/深弹/导弹的不可变战斗参数：按武器用途通道严格隔离装填、耗弹、导引与近炸参数。
public record WeaponCombatSpec(
        ResourceLocation equipmentId,
        EquipmentCategory category,
        int barrels,
        int ammoCostPerShot,
        int reloadTicks,
        int convergeTicks,
        float baseDamage,
        float underwaterDamage,
        float muzzleSpeed,
        float gravity,
        double effectiveRange,
        float lockedSigmaDeg,
        float freeSigmaDeg,
        float heSplashRadius,
        float underwaterSplashRadius,
        float apArmorIgnore,
        float aaProximityRadius,
        int durabilityCost,
        GuidanceKind guidanceKind,
        boolean requiresFullLock,
        Optional<MissileSpec> missileSpec) {

    public static final int MAX_BARRELS = 16;
    public static final int MAX_AMMO_COST_PER_SHOT = 64;
    public static final int MAX_RELOAD_TICKS = 24_000;
    public static final int MAX_CONVERGE_TICKS = 2_400;
    public static final float MAX_DAMAGE = 10_000.0F;
    public static final float MIN_MUZZLE_SPEED = 0.05F;
    public static final float MAX_MUZZLE_SPEED = 32.0F;
    public static final float MAX_GRAVITY = 2.0F;
    public static final double MIN_EFFECTIVE_RANGE = 1.0;
    public static final double MAX_EFFECTIVE_RANGE = 512.0;
    public static final float MAX_SIGMA_DEG = 90.0F;
    public static final float MAX_SPLASH_RADIUS = 32.0F;
    public static final int MAX_DURABILITY_COST = 1_000;

    public WeaponCombatSpec {
        Objects.requireNonNull(equipmentId);
        Objects.requireNonNull(category);
        Objects.requireNonNull(guidanceKind);
        Objects.requireNonNull(missileSpec);
        if ((category == EquipmentCategory.MISSILE_LAUNCHER) != missileSpec.isPresent()) {
            throw new IllegalArgumentException("MissileLauncher spec requires MissileSpec: " + equipmentId);
        }
        requireIntRange(equipmentId, "barrels", barrels, 1, MAX_BARRELS);
        requireIntRange(equipmentId, "ammo_cost_per_shot", ammoCostPerShot, 0, MAX_AMMO_COST_PER_SHOT);
        requireIntRange(equipmentId, "reload_ticks", reloadTicks, 1, MAX_RELOAD_TICKS);
        requireIntRange(equipmentId, "converge_ticks", convergeTicks, 0, MAX_CONVERGE_TICKS);
        requireFloatRange(equipmentId, "base_damage", baseDamage, 0.0F, MAX_DAMAGE);
        requireFloatRange(equipmentId, "secondary_damage", underwaterDamage, 0.0F, MAX_DAMAGE);
        requireFloatRange(equipmentId, "muzzle_speed", muzzleSpeed, MIN_MUZZLE_SPEED, MAX_MUZZLE_SPEED);
        requireFloatRange(equipmentId, "gravity", gravity, 0.0F, MAX_GRAVITY);
        requireDoubleRange(equipmentId, "effective_range", effectiveRange, MIN_EFFECTIVE_RANGE, MAX_EFFECTIVE_RANGE);
        requireFloatRange(equipmentId, "spread_base_deg", lockedSigmaDeg, 0.0F, MAX_SIGMA_DEG);
        requireFloatRange(equipmentId, "spread_free_deg", freeSigmaDeg, 0.0F, MAX_SIGMA_DEG);
        requireFloatRange(equipmentId, "he_splash_radius", heSplashRadius, 0.0F, MAX_SPLASH_RADIUS);
        requireFloatRange(equipmentId, "depth_charge_water_radius", underwaterSplashRadius, 0.0F, MAX_SPLASH_RADIUS);
        requireFloatRange(equipmentId, "ap_armor_ignore", apArmorIgnore, 0.0F, 1.0F);
        requireFloatRange(equipmentId, "aa_proximity_radius", aaProximityRadius, 0.0F, MAX_SPLASH_RADIUS);
        requireIntRange(equipmentId, "durability_cost", durabilityCost, 0, MAX_DURABILITY_COST);
    }

    private static void requireIntRange(ResourceLocation id, String field, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("Invalid weapon spec " + id + ": " + field + "=" + value
                    + " out of range [" + min + ", " + max + "]");
        }
    }

    private static void requireFloatRange(ResourceLocation id, String field, float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException("Invalid weapon spec " + id + ": " + field + "=" + value
                    + " out of range [" + min + ", " + max + "]");
        }
    }

    private static void requireDoubleRange(ResourceLocation id, String field, double value, double min, double max) {
        if (!Double.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException("Invalid weapon spec " + id + ": " + field + "=" + value
                    + " out of range [" + min + ", " + max + "]");
        }
    }

    public WeaponCombatSpec(
            ResourceLocation equipmentId, EquipmentCategory category, int barrels, int ammoCostPerShot,
            int reloadTicks, int convergeTicks, float baseDamage, float underwaterDamage,
            float muzzleSpeed, float gravity, double effectiveRange, float lockedSigmaDeg, float freeSigmaDeg,
            float heSplashRadius, float underwaterSplashRadius, float apArmorIgnore, float aaProximityRadius,
            int durabilityCost, GuidanceKind guidanceKind, boolean requiresFullLock) {
        this(equipmentId, category, barrels, ammoCostPerShot, reloadTicks, convergeTicks, baseDamage,
                underwaterDamage, muzzleSpeed, gravity, effectiveRange, lockedSigmaDeg, freeSigmaDeg,
                heSplashRadius, underwaterSplashRadius, apArmorIgnore, aaProximityRadius,
                durabilityCost, guidanceKind, requiresFullLock, Optional.empty());
    }

    public boolean isMainGun() { return category == EquipmentCategory.MAIN_GUN; }
    public boolean isDepthCharge() { return category == EquipmentCategory.DEPTH_CHARGE_PROJECTOR; }
    public boolean isTorpedo() { return category == EquipmentCategory.TORPEDO_LAUNCHER; }
    public boolean isSecondary() { return category == EquipmentCategory.SECONDARY_GUN; }
    public boolean isMissile() { return category == EquipmentCategory.MISSILE_LAUNCHER; }
    public boolean isAntiShipMissile() { return isMissile() && missileSpec.map(MissileSpec::isAntiShip).orElse(false); }
    public boolean isAntiAirMissile() { return isMissile() && missileSpec.map(MissileSpec::isAntiAir).orElse(false); }
    public boolean isSubmarineCapableMissile() { return isMissile() && missileSpec.map(MissileSpec::submarineCapable).orElse(false); }
    public boolean isAircraft() { return category.group() == EquipmentCategory.Group.AIRCRAFT; }

    public CombatWeaponChannel combatChannel() {
        return switch (category) {
            case MAIN_GUN -> CombatWeaponChannel.MAIN_GUN;
            case DEPTH_CHARGE_PROJECTOR -> CombatWeaponChannel.DEPTH_CHARGE;
            case TORPEDO_LAUNCHER -> CombatWeaponChannel.TORPEDO;
            case SECONDARY_GUN -> CombatWeaponChannel.SECONDARY_GUN;
            case MISSILE_LAUNCHER -> missileSpec.map(MissileSpec::role).orElse(MissileRole.ANTI_SHIP) == MissileRole.ANTI_AIR
                    ? CombatWeaponChannel.ANTI_AIR_MISSILE : CombatWeaponChannel.ANTI_SHIP_MISSILE;
            case FIGHTER -> CombatWeaponChannel.FIGHTER;
            case BOMBER -> CombatWeaponChannel.BOMBER;
            case TORPEDO_BOMBER -> CombatWeaponChannel.TORPEDO_BOMBER;
            case RECONNAISSANCE_AIRCRAFT -> CombatWeaponChannel.RECONNAISSANCE;
            default -> CombatWeaponChannel.MAIN_GUN;
        };
    }

    public AmmunitionType requiredAmmo(ShellType selectedShell) {
        return requiredAmmo(selectedShell, TorpedoType.STRAIGHT);
    }

    public AmmunitionType requiredAmmo(ShellType selectedShell, TorpedoType selectedTorpedo) {
        if (isDepthCharge()) return AmmunitionType.DEPTH_CHARGE;
        if (isSecondary()) return AmmunitionType.ANTI_AIRCRAFT_SHELL;
        if (isTorpedo()) return (selectedTorpedo != null ? selectedTorpedo : TorpedoType.STRAIGHT).ammunitionType();
        if (isMissile()) return isAntiAirMissile() ? AmmunitionType.ANTI_AIRCRAFT_MISSILE : AmmunitionType.ANTI_SHIP_MISSILE;
        if (isAircraft()) {
            return switch (category) {
                case FIGHTER -> AmmunitionType.ANTI_AIRCRAFT_SHELL;
                case BOMBER -> AmmunitionType.HIGH_EXPLOSIVE_SHELL;
                case TORPEDO_BOMBER -> AmmunitionType.STRAIGHT_RUNNING_TORPEDO;
                default -> AmmunitionType.HIGH_EXPLOSIVE_SHELL;
            };
        }
        return (selectedShell != null ? selectedShell : ShellType.HE).ammunitionType();
    }

    // 鱼雷基准伤害：baseDamage 存直航伤害，underwaterDamage 存制导伤害。
    public float torpedoDamage(TorpedoType type) {
        return type != null && type.isGuided() ? underwaterDamage : baseDamage;
    }

    // 鱼雷水下航速：直航用 muzzleSpeed，制导略降速换取 5°/tick 高机动声自导。
    public float torpedoWaterSpeed(TorpedoType type) {
        if (type != null && type.isGuided()) {
            return "g7e_t10_submarine".equals(equipmentId.getPath()) ? 0.72F : 0.75F;
        }
        return muzzleSpeed;
    }

    // 鱼雷入水后有效航行 tick（六联 100t / G7eT10 110t）。
    public int torpedoMaxWaterTicks() {
        return "g7e_t10_submarine".equals(equipmentId.getPath()) ? 110 : 100;
    }

    // 按当前武器派生收敛度（0..1）线性插值角散布 σ。
    public float effectiveSigmaDeg(int accumulatedLockTicks, LockSensorProfile sensor, float extraMultiplier) {
        int needed = sensor != null ? sensor.effectiveConvergeTicks(convergeTicks) : convergeTicks;
        float progress = needed <= 0 ? 1.0F : Math.clamp((float) accumulatedLockTicks / needed, 0.0F, 1.0F);
        float base = lockedSigmaDeg + (freeSigmaDeg - lockedSigmaDeg) * (1.0F - progress);
        return Math.max(0.05F, base * Math.max(0.25F, extraMultiplier));
    }

    public float lockProgress(int accumulatedLockTicks, LockSensorProfile sensor) {
        int needed = sensor != null ? sensor.effectiveConvergeTicks(convergeTicks) : convergeTicks;
        if (needed <= 0) return 1.0F;
        return Math.clamp((float) accumulatedLockTicks / needed, 0.0F, 1.0F);
    }
}
