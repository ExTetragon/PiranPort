package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 四型舰载机纯领域冻结参数表：严禁依赖实体或客户端类。
public record AircraftCombatSpec(
        ResourceLocation equipmentId,
        EquipmentCategory category,
        AircraftRole role,
        @Nullable AmmunitionType ammoType,
        int minSortieAmmo,
        int maxSortieAmmo,
        int ammoPerEngagement,
        float maxBattleHp,
        int maxVisualWingmen,
        int turnAroundCooldownTicks,
        double cruiseAltitudeAboveWater,
        double maxOperatingRadius,
        float cruiseSpeedBlocksPerTick,
        float boostSpeedBlocksPerTick,
        float primaryBaseDamage,
        float secondaryBaseDamage,
        float splashRadius,
        int airCombatIntervalTicks,
        float perPlaneHp,
        int maxPasses,
        int dropPerPass,
        int rippleIntervalTicks,
        int strafeBurstCount,
        int regroupOrbitTicks,
        float regroupAaHitMultiplier,
        double autoRetargetRadius,
        float aswDamageMultiplier) {

    public static final int FUEL_CAPACITY_MB = 2000;
    public static final int MIN_LAUNCH_FUEL_MB = 400;
    public static final int CRUISE_FUEL_MB_PER_TICK = 4;
    public static final int COMBAT_FUEL_MB_PER_TICK = 6;
    public static final int RTB_FUEL_THRESHOLD_MB = 400;
    public static final int DEFAULT_TURNAROUND_TICKS = 100;

    public AircraftCombatSpec(
            ResourceLocation equipmentId, EquipmentCategory category, AircraftRole role,
            @Nullable AmmunitionType ammoType, int minSortieAmmo, int maxSortieAmmo, int ammoPerEngagement,
            float maxBattleHp, int maxVisualWingmen, int turnAroundCooldownTicks,
            double cruiseAltitudeAboveWater, double maxOperatingRadius,
            float cruiseSpeedBlocksPerTick, float boostSpeedBlocksPerTick,
            float primaryBaseDamage, float secondaryBaseDamage, float splashRadius,
            int airCombatIntervalTicks) {
        this(equipmentId, category, role, ammoType, minSortieAmmo, maxSortieAmmo, ammoPerEngagement,
                maxBattleHp, maxVisualWingmen, turnAroundCooldownTicks, cruiseAltitudeAboveWater,
                maxOperatingRadius, cruiseSpeedBlocksPerTick, boostSpeedBlocksPerTick,
                primaryBaseDamage, secondaryBaseDamage, splashRadius, airCombatIntervalTicks,
                maxBattleHp / Math.max(1, maxVisualWingmen),
                role == AircraftRole.RECONNAISSANCE ? 0 : 1,
                role == AircraftRole.RECONNAISSANCE ? 0
                        : (role == AircraftRole.FIGHTER ? 1 : maxSortieAmmo),
                AircraftSortieStateMath.defaultRippleIntervalTicks(role),
                AircraftSortieStateMath.defaultStrafeBurstCount(role),
                AircraftSortieStateMath.DEFAULT_REGROUP_ORBIT_TICKS,
                AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER,
                AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS,
                1.0F);
    }

    public AircraftCombatSpec {
        Objects.requireNonNull(equipmentId);
        Objects.requireNonNull(category);
        Objects.requireNonNull(role);
        if (category.group() != EquipmentCategory.Group.AIRCRAFT) {
            throw new IllegalArgumentException("Invalid aircraft spec " + equipmentId + ": category=" + category + " is not aircraft");
        }
        if (minSortieAmmo < 0 || maxSortieAmmo < minSortieAmmo || ammoPerEngagement < 0 || ammoPerEngagement > maxSortieAmmo
                || (ammoType == null && (minSortieAmmo != 0 || maxSortieAmmo != 0 || ammoPerEngagement != 0))
                || (ammoType != null && minSortieAmmo > 0 && ammoPerEngagement <= 0)
                || !Float.isFinite(maxBattleHp) || maxBattleHp <= 0.0F
                || !Float.isFinite(perPlaneHp) || perPlaneHp <= 0.0F
                || maxVisualWingmen < 1 || turnAroundCooldownTicks < 1 || airCombatIntervalTicks < 0
                || maxPasses < 0 || maxPasses > 6
                || dropPerPass < 0
                || rippleIntervalTicks < 0 || rippleIntervalTicks > 20
                || strafeBurstCount < 1 || strafeBurstCount > 8
                || regroupOrbitTicks < 10 || regroupOrbitTicks > 200
                || !Float.isFinite(regroupAaHitMultiplier) || regroupAaHitMultiplier < 0.1F || regroupAaHitMultiplier > 1.0F
                || !Double.isFinite(autoRetargetRadius) || autoRetargetRadius < 0.0 || autoRetargetRadius > 96.0
                || !Float.isFinite(aswDamageMultiplier) || aswDamageMultiplier < 0.5F || aswDamageMultiplier > 5.0F
                || !Double.isFinite(cruiseAltitudeAboveWater) || cruiseAltitudeAboveWater <= 0.0
                || !Double.isFinite(maxOperatingRadius) || maxOperatingRadius <= 0.0
                || !Float.isFinite(cruiseSpeedBlocksPerTick) || cruiseSpeedBlocksPerTick <= 0.0F
                || !Float.isFinite(boostSpeedBlocksPerTick) || boostSpeedBlocksPerTick < cruiseSpeedBlocksPerTick
                || !Float.isFinite(primaryBaseDamage) || primaryBaseDamage < 0.0F
                || !Float.isFinite(secondaryBaseDamage) || secondaryBaseDamage < 0.0F
                || !Float.isFinite(splashRadius) || splashRadius < 0.0F) {
            throw new IllegalArgumentException("Invalid aircraft spec fields: " + equipmentId);
        }
        maxBattleHp = perPlaneHp * maxVisualWingmen;
    }

    public boolean requiresAmmo() {
        return ammoType != null && minSortieAmmo > 0;
    }
}
