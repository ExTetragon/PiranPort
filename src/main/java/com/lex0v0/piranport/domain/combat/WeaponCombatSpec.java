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
        Optional<MissileSpec> missileSpec,
        float guidedWaterSpeed,
        int maxWaterTicks,
        double floodingDurationMultiplier,
        boolean canInterceptMissiles) {

    public WeaponCombatSpec {
        Objects.requireNonNull(equipmentId);
        Objects.requireNonNull(category);
        Objects.requireNonNull(guidanceKind);
        Objects.requireNonNull(missileSpec);
        if ((category == EquipmentCategory.MISSILE_LAUNCHER) != missileSpec.isPresent()) {
            throw new IllegalArgumentException("MissileLauncher spec requires MissileSpec: " + equipmentId);
        }
        if (barrels < 1 || ammoCostPerShot < 0 || reloadTicks < 1 || convergeTicks < 0 || durabilityCost < 0
                || !Float.isFinite(baseDamage) || baseDamage < 0.0F
                || !Float.isFinite(underwaterDamage) || underwaterDamage < 0.0F
                || !Float.isFinite(muzzleSpeed) || muzzleSpeed <= 0.0F
                || !Float.isFinite(gravity) || gravity < 0.0F
                || !Double.isFinite(effectiveRange) || effectiveRange <= 0.0
                || !Float.isFinite(lockedSigmaDeg) || lockedSigmaDeg < 0.0F
                || !Float.isFinite(freeSigmaDeg) || freeSigmaDeg < 0.0F
                || !Float.isFinite(heSplashRadius) || heSplashRadius < 0.0F
                || !Float.isFinite(underwaterSplashRadius) || underwaterSplashRadius < 0.0F
                || !Float.isFinite(apArmorIgnore) || apArmorIgnore < 0.0F || apArmorIgnore > 1.0F
                || !Float.isFinite(aaProximityRadius) || aaProximityRadius < 0.0F
                || !Float.isFinite(guidedWaterSpeed) || guidedWaterSpeed < 0.0F
                || maxWaterTicks < 0
                || !Double.isFinite(floodingDurationMultiplier) || floodingDurationMultiplier <= 0.0 || floodingDurationMultiplier > 5.0) {
            throw new IllegalArgumentException("Invalid weapon spec fields: " + equipmentId);
        }
    }

    public WeaponCombatSpec(
            ResourceLocation equipmentId, EquipmentCategory category, int barrels, int ammoCostPerShot,
            int reloadTicks, int convergeTicks, float baseDamage, float underwaterDamage,
            float muzzleSpeed, float gravity, double effectiveRange, float lockedSigmaDeg, float freeSigmaDeg,
            float heSplashRadius, float underwaterSplashRadius, float apArmorIgnore, float aaProximityRadius,
            int durabilityCost, GuidanceKind guidanceKind, boolean requiresFullLock,
            Optional<MissileSpec> missileSpec, float guidedWaterSpeed, int maxWaterTicks,
            double floodingDurationMultiplier) {
        this(equipmentId, category, barrels, ammoCostPerShot, reloadTicks, convergeTicks, baseDamage,
                underwaterDamage, muzzleSpeed, gravity, effectiveRange, lockedSigmaDeg, freeSigmaDeg,
                heSplashRadius, underwaterSplashRadius, apArmorIgnore, aaProximityRadius,
                durabilityCost, guidanceKind, requiresFullLock, missileSpec, guidedWaterSpeed, maxWaterTicks,
                floodingDurationMultiplier, true);
    }

    public WeaponCombatSpec(
            ResourceLocation equipmentId, EquipmentCategory category, int barrels, int ammoCostPerShot,
            int reloadTicks, int convergeTicks, float baseDamage, float underwaterDamage,
            float muzzleSpeed, float gravity, double effectiveRange, float lockedSigmaDeg, float freeSigmaDeg,
            float heSplashRadius, float underwaterSplashRadius, float apArmorIgnore, float aaProximityRadius,
            int durabilityCost, GuidanceKind guidanceKind, boolean requiresFullLock,
            Optional<MissileSpec> missileSpec, float guidedWaterSpeed, int maxWaterTicks) {
        this(equipmentId, category, barrels, ammoCostPerShot, reloadTicks, convergeTicks, baseDamage,
                underwaterDamage, muzzleSpeed, gravity, effectiveRange, lockedSigmaDeg, freeSigmaDeg,
                heSplashRadius, underwaterSplashRadius, apArmorIgnore, aaProximityRadius,
                durabilityCost, guidanceKind, requiresFullLock, missileSpec, guidedWaterSpeed, maxWaterTicks, 1.0);
    }

    public WeaponCombatSpec(
            ResourceLocation equipmentId, EquipmentCategory category, int barrels, int ammoCostPerShot,
            int reloadTicks, int convergeTicks, float baseDamage, float underwaterDamage,
            float muzzleSpeed, float gravity, double effectiveRange, float lockedSigmaDeg, float freeSigmaDeg,
            float heSplashRadius, float underwaterSplashRadius, float apArmorIgnore, float aaProximityRadius,
            int durabilityCost, GuidanceKind guidanceKind, boolean requiresFullLock,
            Optional<MissileSpec> missileSpec) {
        this(equipmentId, category, barrels, ammoCostPerShot, reloadTicks, convergeTicks, baseDamage,
                underwaterDamage, muzzleSpeed, gravity, effectiveRange, lockedSigmaDeg, freeSigmaDeg,
                heSplashRadius, underwaterSplashRadius, apArmorIgnore, aaProximityRadius,
                durabilityCost, guidanceKind, requiresFullLock, missileSpec, 0.0F, 0, 1.0);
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
                durabilityCost, guidanceKind, requiresFullLock, Optional.empty(), 0.0F, 0, 1.0);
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

    // 鱼雷水下航速：直航用 muzzleSpeed，制导优先读 JSON guided_water_speed，否则按 0.88×muzzleSpeed 推导（保底 0.45）。
    public float torpedoWaterSpeed(TorpedoType type) {
        if (type != null && type.isGuided()) {
            return guidedWaterSpeed > 0.0F ? guidedWaterSpeed : Math.max(0.45F, muzzleSpeed * 0.88F);
        }
        return muzzleSpeed;
    }

    // 鱼雷入水后有效航行 tick：优先读 JSON max_water_ticks，否则按 ceil(effectiveRange / waterSpeed) + 6 推导。
    public int torpedoMaxWaterTicks() {
        return torpedoMaxWaterTicks(TorpedoType.STRAIGHT);
    }

    public int torpedoMaxWaterTicks(TorpedoType type) {
        if (maxWaterTicks > 0) return maxWaterTicks;
        float speed = Math.max(0.35F, torpedoWaterSpeed(type));
        return Math.max(40, (int) Math.ceil(effectiveRange / speed) + 6);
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
