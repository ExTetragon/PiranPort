package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingEquipment;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 变身态生效属性与生存快照：一次遍历汇总面板属性、韧性、抗冲击点数、雷达/声呐传感器档案及舰种适配/超重结果。
public record RiggingStatsSnapshot(
        ShipStats effectiveStats,
        double armorToughnessBonus,
        double navalArmorPoints,
        int activeRadarCount,
        int activeSonarCount,
        LockSensorProfile sensorProfile,
        RiggingFitEvaluator.FitReport fitReport,
        long nextWarmupExpiryTick) {

    public static final RiggingStatsSnapshot EMPTY = new RiggingStatsSnapshot(
            ShipStats.ZERO, 0.0, 0.0, 0, 0,
            LockSensorProfile.OPTICAL_DEFAULT, RiggingFitEvaluator.FitReport.CLEAN, 0L);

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
        double armorPoints = EquipmentSurvivalMath.DEFAULT_CLASS_DEFENSE_HOOK.bonusArmorPoints(ship.type());
        int radars = 0;
        int sonars = 0;
        long earliestExpiry = 0L;
        List<RiggingFitEvaluator.SlotEntry> activeWeapons = new ArrayList<>();
        List<RiggingFitEvaluator.SlotEntry> activeEquipment = new ArrayList<>();

        for (RiggingRegion region : new RiggingRegion[]{RiggingRegion.WEAPONS, RiggingRegion.EQUIPMENT}) {
            var items = RiggingCoreRules.inventory(core, region);
            int cap = region.capacity(ship.size());
            for (int slot = 0; slot < cap; slot++) {
                long endTick = data != null ? data.warmupEndTick(region, slot) : 0L;
                if (endTick > now) {
                    earliestExpiry = earliestExpiry == 0L ? endTick : Math.min(earliestExpiry, endTick);
                    continue;
                }
                ItemStack stack = items.getStackInSlot(slot);
                if (stack.isEmpty() || !items.isItemValid(slot, stack)) continue;
                if (stack.getItem() instanceof RiggingEquipment equipment) {
                    stats = stats.add(equipment.riggingStats(stack));
                }
                if (!EquipmentRules.operational(stack)) continue;
                var defOpt = EquipmentRules.definition(stack);
                if (defOpt.isEmpty()) continue;
                EquipmentDefinition def = defOpt.get();
                if (region == RiggingRegion.WEAPONS) {
                    activeWeapons.add(new RiggingFitEvaluator.SlotEntry(slot, def));
                } else {
                    activeEquipment.add(new RiggingFitEvaluator.SlotEntry(slot, def));
                    if (def.category() == EquipmentCategory.ARMOR) {
                        toughness += EquipmentSurvivalMath.armorToughnessBonus(def);
                        armorPoints += EquipmentSurvivalMath.armorImpactPoints(def);
                    } else if (def.category() == EquipmentCategory.RADAR) {
                        radars++;
                    } else if (def.category() == EquipmentCategory.SONAR) {
                        sonars++;
                    }
                }
            }
        }

        LockSensorProfile sensor = EquipmentSurvivalMath.sensorProfile(radars, sonars);
        RiggingFitEvaluator.FitReport fit = RiggingFitEvaluator.evaluate(ship, activeWeapons, activeEquipment);
        return new RiggingStatsSnapshot(stats, toughness, armorPoints, radars, sonars, sensor, fit, earliestExpiry);
    }
}
