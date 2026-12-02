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

    public static final int MAX_SORTIE_AMMO_LIMIT = 256;
    public static final float MAX_BATTLE_HP_LIMIT = 10_000.0F;
    public static final int MAX_VISUAL_WINGMEN_LIMIT = 16;
    public static final int MAX_TURNAROUND_TICKS = 24_000;
    public static final double MIN_CRUISE_ALTITUDE = 1.0;
    public static final double MAX_CRUISE_ALTITUDE = 128.0;
    public static final double MIN_OPERATING_RADIUS = 8.0;
    public static final double MAX_OPERATING_RADIUS = 512.0;
    public static final float MIN_AIRCRAFT_SPEED = 0.05F;
    public static final float MAX_AIRCRAFT_SPEED = 16.0F;
    public static final float MAX_AIRCRAFT_DAMAGE = 10_000.0F;
    public static final float MAX_AIRCRAFT_SPLASH = 32.0F;
    public static final int MAX_AIR_COMBAT_INTERVAL_TICKS = 2_400;

    public AircraftCombatSpec {
        Objects.requireNonNull(equipmentId);
        Objects.requireNonNull(category);
        Objects.requireNonNull(role);
        if (category.group() != EquipmentCategory.Group.AIRCRAFT) {
            throw new IllegalArgumentException("Invalid aircraft spec " + equipmentId + ": category=" + category + " is not aircraft");
        }
        requireIntRange(equipmentId, "min_sortie_ammo", minSortieAmmo, 0, MAX_SORTIE_AMMO_LIMIT);
        requireIntRange(equipmentId, "max_sortie_ammo", maxSortieAmmo, minSortieAmmo, MAX_SORTIE_AMMO_LIMIT);
        requireIntRange(equipmentId, "ammo_per_attack", ammoPerEngagement, 0, maxSortieAmmo);
        if (ammoType == null) {
            if (minSortieAmmo != 0 || maxSortieAmmo != 0 || ammoPerEngagement != 0) {
                throw new IllegalArgumentException("Invalid aircraft spec " + equipmentId
                        + ": ammo_type is null but ammo counts are non-zero");
            }
        } else if (minSortieAmmo > 0 && ammoPerEngagement <= 0) {
            throw new IllegalArgumentException("Invalid aircraft spec " + equipmentId
                    + ": ammo_per_attack must be >= 1 when min_sortie_ammo > 0");
        }
        requireFloatRange(equipmentId, "max_battle_hp", maxBattleHp, 1.0F, MAX_BATTLE_HP_LIMIT);
        requireIntRange(equipmentId, "visual_wingmen", maxVisualWingmen, 1, MAX_VISUAL_WINGMEN_LIMIT);
        requireIntRange(equipmentId, "turnaround_ticks", turnAroundCooldownTicks, 1, MAX_TURNAROUND_TICKS);
        requireDoubleRange(equipmentId, "cruise_altitude", cruiseAltitudeAboveWater, MIN_CRUISE_ALTITUDE, MAX_CRUISE_ALTITUDE);
        requireDoubleRange(equipmentId, "max_operating_radius", maxOperatingRadius, MIN_OPERATING_RADIUS, MAX_OPERATING_RADIUS);
        requireFloatRange(equipmentId, "cruise_speed", cruiseSpeedBlocksPerTick, MIN_AIRCRAFT_SPEED, MAX_AIRCRAFT_SPEED);
        requireFloatRange(equipmentId, "dive_speed", boostSpeedBlocksPerTick, cruiseSpeedBlocksPerTick, MAX_AIRCRAFT_SPEED);
        requireFloatRange(equipmentId, "primary_base_damage", primaryBaseDamage, 0.0F, MAX_AIRCRAFT_DAMAGE);
        requireFloatRange(equipmentId, "secondary_base_damage", secondaryBaseDamage, 0.0F, MAX_AIRCRAFT_DAMAGE);
        requireFloatRange(equipmentId, "splash_radius", splashRadius, 0.0F, MAX_AIRCRAFT_SPLASH);
        requireIntRange(equipmentId, "strafe_cooldown_ticks", airCombatIntervalTicks, 0, MAX_AIR_COMBAT_INTERVAL_TICKS);
    }

    private static void requireIntRange(ResourceLocation id, String field, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("Invalid aircraft spec " + id + ": " + field + "=" + value
                    + " out of range [" + min + ", " + max + "]");
        }
    }

    private static void requireFloatRange(ResourceLocation id, String field, float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException("Invalid aircraft spec " + id + ": " + field + "=" + value
                    + " out of range [" + min + ", " + max + "]");
        }
    }

    private static void requireDoubleRange(ResourceLocation id, String field, double value, double min, double max) {
        if (!Double.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException("Invalid aircraft spec " + id + ": " + field + "=" + value
                    + " out of range [" + min + ", " + max + "]");
        }
    }

    public boolean requiresAmmo() {
        return ammoType != null && minSortieAmmo > 0;
    }
}
