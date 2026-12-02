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
    }

    public boolean requiresAmmo() {
        return ammoType != null && minSortieAmmo > 0;
    }
}
