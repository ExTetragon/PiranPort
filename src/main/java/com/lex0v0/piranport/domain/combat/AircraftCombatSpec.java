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
        int airCombatIntervalTicks) {

    public static final int FUEL_CAPACITY_MB = 2000;
    public static final int MIN_LAUNCH_FUEL_MB = 400;
    public static final int CRUISE_FUEL_MB_PER_TICK = 4;
    public static final int COMBAT_FUEL_MB_PER_TICK = 6;
    public static final int RTB_FUEL_THRESHOLD_MB = 400;
    public static final int DEFAULT_TURNAROUND_TICKS = 100;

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
                || maxVisualWingmen < 1 || turnAroundCooldownTicks < 1 || airCombatIntervalTicks < 0
                || !Double.isFinite(cruiseAltitudeAboveWater) || cruiseAltitudeAboveWater <= 0.0
                || !Double.isFinite(maxOperatingRadius) || maxOperatingRadius <= 0.0
                || !Float.isFinite(cruiseSpeedBlocksPerTick) || cruiseSpeedBlocksPerTick <= 0.0F
                || !Float.isFinite(boostSpeedBlocksPerTick) || boostSpeedBlocksPerTick < cruiseSpeedBlocksPerTick
                || !Float.isFinite(primaryBaseDamage) || primaryBaseDamage < 0.0F
                || !Float.isFinite(secondaryBaseDamage) || secondaryBaseDamage < 0.0F
                || !Float.isFinite(splashRadius) || splashRadius < 0.0F) {
            throw new IllegalArgumentException("Invalid aircraft spec fields: " + equipmentId);
        }
    }

    public boolean requiresAmmo() {
        return ammoType != null && minSortieAmmo > 0;
    }
}
