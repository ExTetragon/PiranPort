package com.lex0v0.piranport.content.item.equipment;

import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import com.lex0v0.piranport.domain.equipment.SensorSpec;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.util.ClassificationText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

// 普通提示显示分类和单件状态，Shift 详情显示属性修正与被动功能概要。
public final class EquipmentTooltips {
    private EquipmentTooltips() {}
    private static Component line(String key, Object... args) { return Component.translatable("tooltip.piranport.equipment." + key, args).withStyle(ChatFormatting.GRAY); }
    public static List<Component> summary(ItemStack stack) {
        var result = new ArrayList<Component>();
        if (!(stack.getItem() instanceof EquipmentItem item)) return result;
        var definition = EquipmentRules.definition(stack);
        result.add(line("classification", definition.map(ClassificationText::equipment).orElseGet(() -> ClassificationText.equipment(item.category()))));
        if (definition.isEmpty()) return result;
        var value = definition.get();
        int remaining = EquipmentRules.remainingDurability(stack);
        if (remaining < stack.getMaxDamage()) result.add(line("durability", remaining, stack.getMaxDamage()));
        if (EquipmentRules.broken(stack)) result.add(Component.translatable("tooltip.piranport.equipment.broken").withStyle(ChatFormatting.RED));
        if (value.category().group() == EquipmentCategory.Group.AIRCRAFT && value.fuelCapacity() > 0) {
            int fuelAmount = EquipmentRules.fuel(stack).getFluid().getAmount();
            result.add(line("fuel", String.format(Locale.ROOT, "%,d", fuelAmount),
                    String.format(Locale.ROOT, "%,d", value.fuelCapacity())));
        }
        if (!details(stack).isEmpty()) result.add(line("hold_shift"));
        return result;
    }
    public static List<Component> details(ItemStack stack) {
        var definition = EquipmentRules.definition(stack);
        if (definition.isEmpty()) return List.of();
        var value = definition.get();
        var stats = value.modifiers();
        var lines = new ArrayList<Component>();
        appendNonZeroModifiers(lines, stats);
        switch (value.category()) {
            case ARMOR -> {
                lines.add(line("stat.toughness", fmt((float) EquipmentSurvivalMath.armorToughnessBonus(value))));
                lines.add(line("stat.impact", fmt((float) EquipmentSurvivalMath.armorImpactPoints(value))));
                double floodRed = EquipmentSurvivalMath.floodingDurationReduction(value);
                if (floodRed > 0.001) {
                    lines.add(line("stat.flooding_reduction", pct((float) floodRed)));
                }
            }
            case PROPULSION_SYSTEM -> {
                double fuelMult = EquipmentSurvivalMath.fuelConsumptionMultiplier(value);
                if (fuelMult < 0.999) {
                    lines.add(line("stat.fuel_saving", Math.round((1.0 - fuelMult) * 100.0)));
                }
            }
            case RADAR -> {
                SensorSpec s = EquipmentSurvivalMath.effectiveSensorSpec(value);
                if (s != null) {
                    double lockGain = EquipmentSurvivalMath.radarMaxLockRangeFromWeight(s.rangeWeight())
                            - LockSensorProfile.OPTICAL_DEFAULT.maxLockRange();
                    float convPct = (EquipmentSurvivalMath.radarConvergeMultiplierFromWeight(s.convergeWeight()) - 1.0F) * 100.0F;
                    double secGain = EquipmentSurvivalMath.radarSecondaryRangeFromWeight(s.secondaryRangeWeight())
                            - LockSensorProfile.OPTICAL_DEFAULT.secondaryRange();
                    lines.add(line("stat.radar_lock_range", fmtInt(lockGain)));
                    lines.add(line("stat.radar_converge", fmtInt(convPct)));
                    lines.add(line("stat.radar_secondary_range", fmt((float) secGain)));
                }
            }
            case SONAR -> {
                SensorSpec s = EquipmentSurvivalMath.effectiveSensorSpec(value);
                if (s != null) {
                    double underwater = EquipmentSurvivalMath.sonarUnderwaterRangeFromWeight(s.underwaterWeight());
                    lines.add(line("stat.sonar_range", fmtInt(underwater)));
                }
            }
            case MAIN_GUN -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendMainGunDetails(lines, spec));
            case SECONDARY_GUN -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendSecondaryGunDetails(lines, spec));
            case TORPEDO_LAUNCHER -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendTorpedoDetails(lines, spec));
            case DEPTH_CHARGE_PROJECTOR -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendDepthChargeDetails(lines, spec));
            case MISSILE_LAUNCHER -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendMissileDetails(lines, value, spec));
            case FIGHTER, BOMBER, TORPEDO_BOMBER, RECONNAISSANCE_AIRCRAFT ->
                    AircraftCombatCatalog.find(value.id()).ifPresent(spec -> appendAircraftDetails(lines, spec));
            case QUICK_REPAIR, DAMAGE_CONTROL -> {}
        }
        return lines;
    }

    private static void appendNonZeroModifiers(List<Component> lines, ShipStats stats) {
        if (Math.abs(stats.durability()) > 1e-6) {
            lines.add(line("mod_durability", signedFmt(stats.durability())));
        }
        if (Math.abs(stats.armor()) > 1e-6) {
            lines.add(line("mod_armor", signedFmt(stats.armor())));
        }
        if (Math.abs(stats.speed()) > 1e-6) {
            lines.add(line("mod_speed", signedFmt(stats.speed())));
        }
    }

    private static String signedFmt(double value) {
        return (value > 0 ? "+" : "−") + fmtTrim((float) Math.abs(value));
    }

    private static void appendMainGunDetails(List<Component> lines, WeaponCombatSpec spec) {
        lines.add(line("stat.damage", fmt(spec.baseDamage())));
        lines.add(line("stat.reload", fmtSec(spec.reloadTicks())));
        lines.add(line("stat.range", fmtInt(spec.effectiveRange())));
        lines.add(line("stat.ap_pen", pct(spec.apArmorIgnore())));
        lines.add(line("stat.he_splash", fmt(spec.heSplashRadius())));
        lines.add(line("stat.aa_prox", fmt(spec.aaProximityRadius())));
    }

    private static void appendSecondaryGunDetails(List<Component> lines, WeaponCombatSpec spec) {
        lines.add(line("stat.damage", fmt(spec.baseDamage())));
        lines.add(line("stat.reload", fmtSec(spec.reloadTicks())));
        lines.add(line("stat.secondary_range", fmtInt(spec.effectiveRange())));
        lines.add(line("stat.aa_prox", fmt(spec.aaProximityRadius())));
        if (spec.canInterceptMissiles()) lines.add(line("secondary_anti_missile.yes"));
    }

    private static void appendTorpedoDetails(List<Component> lines, WeaponCombatSpec spec) {
        lines.add(line("stat.torpedo_straight", fmt(spec.baseDamage())));
        lines.add(line("stat.torpedo_guided", fmt(spec.underwaterDamage())));
        lines.add(line("stat.reload", fmtSec(spec.reloadTicks())));
        lines.add(line("stat.range", fmtInt(spec.effectiveRange())));
        lines.add(line("stat.armor_pen", pct(spec.apArmorIgnore())));
    }

    private static void appendDepthChargeDetails(List<Component> lines, WeaponCombatSpec spec) {
        lines.add(line("stat.damage", fmt(spec.underwaterDamage())));
        lines.add(line("stat.splash", fmt(spec.underwaterSplashRadius())));
        lines.add(line("stat.reload", fmtSec(spec.reloadTicks())));
    }

    private static void appendMissileDetails(List<Component> lines, EquipmentDefinition def, WeaponCombatSpec spec) {
        MissileSpec ms = spec.missileSpec().or(() -> def.missileSpec()).orElse(MissileSpec.SURFACE_ANTI_SHIP);
        lines.add(line("stat.damage", fmt(spec.baseDamage())));
        lines.add(line("stat.reload", fmtSec(spec.reloadTicks())));
        lines.add(line("stat.range", fmtInt(spec.effectiveRange())));
        if (ms.isAntiAir()) {
            lines.add(line("stat.missile_aa_prox", fmt(spec.aaProximityRadius())));
        } else {
            lines.add(line("stat.armor_pen", pct(spec.apArmorIgnore())));
            lines.add(line("stat.contact_prox", fmt(spec.aaProximityRadius())));
        }
        if (ms.submarineCapable()) {
            lines.add(line("stat.launch_submarine"));
        }
    }

    private static void appendAircraftDetails(List<Component> lines, AircraftCombatSpec spec) {
        lines.add(line("stat.operating_radius", fmtInt(spec.maxOperatingRadius())));
        if (!spec.requiresAmmo()) {
            lines.add(line("stat.turnaround", fmtSec(spec.turnAroundCooldownTicks())));
        } else if (spec.category() == EquipmentCategory.FIGHTER && spec.secondaryBaseDamage() > 0.0F) {
            lines.add(line("stat.cap_damage", fmt(spec.primaryBaseDamage())));
            lines.add(line("stat.intercept_damage", fmt(spec.secondaryBaseDamage())));
            lines.add(line("stat.turnaround", fmtSec(spec.turnAroundCooldownTicks())));
        } else {
            lines.add(line("stat.damage", fmt(spec.primaryBaseDamage())));
            lines.add(line("stat.turnaround", fmtSec(spec.turnAroundCooldownTicks())));
        }
        if (spec.aswDamageMultiplier() > 1.001F) {
            lines.add(line("stat.asw_multiplier", fmt(spec.aswDamageMultiplier())));
        }
    }

    private static String fmt(float value) {
        if (Math.abs(value - Math.rint(value)) < 0.05F) {
            return Integer.toString(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String fmtTrim(float value) {
        String s = String.format(Locale.ROOT, "%.2f", value);
        if (s.endsWith("00")) return s.substring(0, s.length() - 3);
        if (s.endsWith("0")) return s.substring(0, s.length() - 1);
        return s;
    }

    private static String fmtSec(int ticks) {
        return fmtTrim(ticks / 20.0F);
    }

    private static String fmtInt(double value) {
        return Integer.toString((int) Math.round(value));
    }

    private static int pct(float ratio) {
        return Math.round(ratio * 100.0F);
    }
}
