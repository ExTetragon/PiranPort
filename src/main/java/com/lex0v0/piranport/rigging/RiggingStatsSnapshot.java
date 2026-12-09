package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.equipment.SensorSpec;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingEquipment;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 变身态生效属性与生存快照：一次遍历汇总面板属性、韧性、抗冲击点数、雷达/声呐/动力/副炮/MK-10 标志及舰种适配/超重结果。
public record RiggingStatsSnapshot(
        ShipStats effectiveStats,
        double armorToughnessBonus,
        double navalArmorPoints,
        int activeRadarCount,
        int activeSonarCount,
        LockSensorProfile sensorProfile,
        RiggingFitEvaluator.FitReport fitReport,
        long nextWarmupExpiryTick,
        int activePropulsionCount,
        boolean hasInstalledMk10,
        boolean hasInstalledSecondaryGun,
        double floodingDurationReduction,
        double fuelConsumptionMultiplier) {

    public static final RiggingStatsSnapshot EMPTY = new RiggingStatsSnapshot(
            ShipStats.ZERO, 0.0, 0.0, 0, 0,
            LockSensorProfile.OPTICAL_DEFAULT, RiggingFitEvaluator.FitReport.CLEAN, 0L,
            0, false, false, 0.0, 1.0);

    public RiggingStatsSnapshot(
            ShipStats effectiveStats,
            double armorToughnessBonus,
            double navalArmorPoints,
            int activeRadarCount,
            int activeSonarCount,
            LockSensorProfile sensorProfile,
            RiggingFitEvaluator.FitReport fitReport,
            long nextWarmupExpiryTick,
            int activePropulsionCount,
            boolean hasInstalledMk10,
            boolean hasInstalledSecondaryGun) {
        this(effectiveStats, armorToughnessBonus, navalArmorPoints, activeRadarCount, activeSonarCount,
                sensorProfile, fitReport, nextWarmupExpiryTick, activePropulsionCount, hasInstalledMk10,
                hasInstalledSecondaryGun, 0.0, 1.0);
    }

    public RiggingStatsSnapshot(
            ShipStats effectiveStats,
            double armorToughnessBonus,
            double navalArmorPoints,
            int activeRadarCount,
            int activeSonarCount,
            LockSensorProfile sensorProfile,
            RiggingFitEvaluator.FitReport fitReport,
            long nextWarmupExpiryTick) {
        this(effectiveStats, armorToughnessBonus, navalArmorPoints, activeRadarCount, activeSonarCount,
                sensorProfile, fitReport, nextWarmupExpiryTick, 0, false, false, 0.0, 1.0);
    }

    public boolean needsRefreshAt(long now) {
        return nextWarmupExpiryTick > 0L && now >= nextWarmupExpiryTick;
    }

    public static RiggingStatsSnapshot evaluatePreview(ItemStack core) {
        return compute(core, null, 0L);
    }

    public static RiggingStatsSnapshot compute(ItemStack core, @Nullable PlayerRiggingData data, long now) {
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return EMPTY;
        var ship = shipOpt.get();
        ShipStats stats = ship.baseStats();
        double toughness = 0.0;
        double armorPoints = EquipmentSurvivalMath.hullArmorImpactPoints(ship.baseStats().armor());
        int radars = 0;
        int sonars = 0;
        List<SensorSpec> radarSpecs = new ArrayList<>();
        List<SensorSpec> sonarSpecs = new ArrayList<>();
        int propulsions = 0;
        double floodingReduction = 0.0;
        double fuelMult = 1.0;
        boolean hasMk10 = false;
        boolean hasSecondary = false;
        long earliestExpiry = 0L;
        List<RiggingFitEvaluator.SlotEntry> fitWeapons = new ArrayList<>();
        List<RiggingFitEvaluator.SlotEntry> activeEquipment = new ArrayList<>();

        for (RiggingRegion region : new RiggingRegion[]{RiggingRegion.WEAPONS, RiggingRegion.EQUIPMENT}) {
            var items = RiggingCoreRules.inventory(core, region);
            int cap = region.capacity(ship.size());
            for (int slot = 0; slot < cap; slot++) {
                ItemStack stack = items.getStackInSlot(slot);
                if (stack.isEmpty() || !items.isItemValid(slot, stack)) continue;
                var defOpt = EquipmentRules.definition(stack);
                if (region == RiggingRegion.WEAPONS && defOpt.isPresent()) {
                    // 武器槽适配与超限名额严格按容量内有效型号固定槽序统计，不因维修预热或损坏归零漂移顺位。
                    fitWeapons.add(new RiggingFitEvaluator.SlotEntry(slot, defOpt.get()));
                    if (!hasMk10 && EquipmentRules.operational(stack)) {
                        hasMk10 = WeaponCombatCatalog.find(defOpt.get().id())
                                .map(spec -> spec.combatChannel() == CombatWeaponChannel.ANTI_AIR_MISSILE)
                                .orElse(false);
                    }
                } else if (region == RiggingRegion.EQUIPMENT && defOpt.isPresent()
                        && defOpt.get().category() == EquipmentCategory.SECONDARY_GUN) {
                    hasSecondary = true;
                }
                long endTick = data != null ? data.warmupEndTick(region, slot) : 0L;
                if (endTick > now) {
                    earliestExpiry = earliestExpiry == 0L ? endTick : Math.min(earliestExpiry, endTick);
                    continue;
                }
                if (stack.getItem() instanceof RiggingEquipment equipment) {
                    stats = stats.add(equipment.riggingStats(stack));
                }
                if (!EquipmentRules.operational(stack) || defOpt.isEmpty()) continue;
                EquipmentDefinition def = defOpt.get();
                if (region == RiggingRegion.EQUIPMENT) {
                    activeEquipment.add(new RiggingFitEvaluator.SlotEntry(slot, def));
                    if (def.category() == EquipmentCategory.ARMOR) {
                        toughness += EquipmentSurvivalMath.armorToughnessBonus(def);
                        armorPoints += EquipmentSurvivalMath.armorImpactPoints(def);
                        floodingReduction += EquipmentSurvivalMath.floodingDurationReduction(def);
                    } else if (def.category() == EquipmentCategory.RADAR) {
                        radars++;
                        SensorSpec spec = EquipmentSurvivalMath.effectiveSensorSpec(def);
                        if (spec != null) radarSpecs.add(spec);
                    } else if (def.category() == EquipmentCategory.SONAR) {
                        sonars++;
                        SensorSpec spec = EquipmentSurvivalMath.effectiveSensorSpec(def);
                        if (spec != null) sonarSpecs.add(spec);
                    } else if (def.category() == EquipmentCategory.PROPULSION_SYSTEM) {
                        propulsions++;
                        fuelMult *= EquipmentSurvivalMath.fuelConsumptionMultiplier(def);
                    }
                }
            }
        }

        if (ship.baseStats().speed() > 0.0 && stats.speed() < EquipmentSurvivalMath.MIN_SHIP_CRUISE_SPEED_BPS) {
            stats = new ShipStats(stats.durability(), stats.armor(), EquipmentSurvivalMath.MIN_SHIP_CRUISE_SPEED_BPS);
        }
        double clampedFloodRed = Math.clamp(floodingReduction, 0.0, EquipmentSurvivalMath.MAX_FLOODING_DURATION_REDUCTION);
        double clampedFuelMult = Math.clamp(fuelMult, EquipmentSurvivalMath.MIN_FUEL_CONSUMPTION_MULTIPLIER, 2.0);
        LockSensorProfile sensor = EquipmentSurvivalMath.sensorProfile(radarSpecs, sonarSpecs);
        RiggingFitEvaluator.FitReport fit = RiggingFitEvaluator.evaluate(ship, fitWeapons, activeEquipment);
        return new RiggingStatsSnapshot(stats, toughness, armorPoints, radars, sonars, sensor, fit, earliestExpiry,
                propulsions, hasMk10, hasSecondary, clampedFloodRed, clampedFuelMult);
    }
}
