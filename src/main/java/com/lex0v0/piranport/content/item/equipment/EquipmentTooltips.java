package com.lex0v0.piranport.content.item.equipment;

import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.util.ClassificationText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

// 普通提示显示分类和单件状态，Shift 详情显示属性修正与被动功能概要。
public final class EquipmentTooltips {
    private EquipmentTooltips() {}
    private static Component line(String key, Object... args) { return Component.translatable("tooltip.piranport.equipment." + key, args).withStyle(ChatFormatting.GRAY); }
    public static List<Component> summary(ItemStack stack) {
        var result = new ArrayList<Component>();
        if (!(stack.getItem() instanceof EquipmentItem item)) return result;
        var definition = EquipmentRules.definition(stack);
        if (definition.isPresent()) {
            var tier = definition.get().tier();
            result.add(Component.literal(tier.starString() + " ")
                    .append(Component.translatable(tier.translationKey()))
                    .withStyle(style -> style.withColor(tier.colorRgb())));
        }
        result.add(line("classification", definition.map(ClassificationText::equipment).orElseGet(() -> ClassificationText.equipment(item.category()))));
        if (definition.isEmpty()) return result;
        var value = definition.get();
        result.add(line("durability", EquipmentRules.remainingDurability(stack), stack.getMaxDamage()));
        if (EquipmentRules.broken(stack)) result.add(Component.translatable("tooltip.piranport.equipment.broken").withStyle(ChatFormatting.RED));
        if (value.category().group() == EquipmentCategory.Group.AIRCRAFT) result.add(line("fuel", EquipmentRules.fuel(stack).getFluid().getAmount(), value.fuelCapacity()));
        result.add(line("hold_shift"));
        return result;
    }
    public static List<Component> details(ItemStack stack) {
        var definition = EquipmentRules.definition(stack);
        if (definition.isEmpty()) return List.of();
        var value = definition.get();
        var stats = value.modifiers();
        var lines = new ArrayList<Component>();
        lines.add(line("modifiers", stats.durability(), stats.armor(), stats.speed()));
        switch (value.category()) {
            case ARMOR -> lines.add(line("armor_detail",
                    fmt((float) EquipmentSurvivalMath.armorToughnessBonus(value)),
                    fmt((float) EquipmentSurvivalMath.armorImpactPoints(value))));
            case PROPULSION_SYSTEM -> lines.add(line("propulsion_detail", fmtTrim((float) stats.speed())));
            case RADAR -> {
                lines.add(line("radar_detail"));
                lines.add(line("hint.diminishing"));
            }
            case SONAR -> {
                lines.add(line("sonar_detail"));
                lines.add(line("hint.diminishing"));
            }
            case MAIN_GUN -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendMainGunDetails(lines, spec));
            case SECONDARY_GUN -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> {
                lines.add(line(
                        "secondary_gun_detail", spec.barrels(), fmt(spec.baseDamage()),
                        fmtSec(spec.reloadTicks()), fmtInt(spec.effectiveRange()), fmt(spec.aaProximityRadius())));
                lines.add(line(spec.canInterceptMissiles()
                        ? "secondary_anti_missile.yes" : "secondary_anti_missile.no"));
            });
            case TORPEDO_LAUNCHER -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendTorpedoDetails(lines, spec));
            case DEPTH_CHARGE_PROJECTOR -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> lines.add(line(
                    "depth_charge_detail", spec.barrels(), fmt(spec.underwaterDamage()),
                    fmt(spec.underwaterSplashRadius()), fmtSec(spec.reloadTicks()))));
            case MISSILE_LAUNCHER -> WeaponCombatCatalog.find(value.id()).ifPresent(spec -> appendMissileDetails(lines, value, spec));
            case FIGHTER, BOMBER, TORPEDO_BOMBER, RECONNAISSANCE_AIRCRAFT ->
                    AircraftCombatCatalog.find(value.id()).ifPresent(spec -> appendAircraftDetails(lines, spec));
            case QUICK_REPAIR, DAMAGE_CONTROL -> lines.add(line("consumable_detail"));
        }
        return lines;
    }

    private static void appendMainGunDetails(List<Component> lines, WeaponCombatSpec spec) {
        lines.add(line("main_gun_detail_1", spec.barrels(), fmt(spec.baseDamage()),
                fmtSec(spec.reloadTicks()), fmtInt(spec.effectiveRange())));
        lines.add(line("main_gun_detail_2", pct(spec.apArmorIgnore()),
                fmt(spec.heSplashRadius()), fmt(spec.aaProximityRadius())));
        lines.add(line("hint.main_gun_armor"));
    }

    private static void appendTorpedoDetails(List<Component> lines, WeaponCombatSpec spec) {
        lines.add(line("torpedo_detail_1", spec.barrels(), fmt(spec.baseDamage()),
                fmt(spec.underwaterDamage()), fmtSec(spec.reloadTicks())));
        lines.add(line("torpedo_detail_2", fmtInt(spec.effectiveRange()), pct(spec.apArmorIgnore())));
        lines.add(line("hint.torpedo_armor"));
    }

    private static void appendMissileDetails(List<Component> lines, EquipmentDefinition def, WeaponCombatSpec spec) {
        MissileSpec ms = spec.missileSpec().or(() -> def.missileSpec()).orElse(MissileSpec.SURFACE_ANTI_SHIP);
        MutableComponent role = Component.translatable("tooltip.piranport.equipment.missile_role."
                + (ms.isAntiAir() ? "anti_air" : "anti_ship"));
        if (ms.submarineCapable()) {
            role = role.append(Component.translatable("tooltip.piranport.equipment.missile_role.sub_suffix"));
        }
        lines.add(line("missile_detail_1", role, fmt(spec.baseDamage()),
                fmtSec(spec.reloadTicks()), fmtInt(spec.effectiveRange())));
        if (ms.isAntiAir()) {
            lines.add(line("missile_detail_2_aa", fmt(spec.aaProximityRadius())));
        } else {
            lines.add(line("missile_detail_2_as", pct(spec.apArmorIgnore()), fmt(spec.aaProximityRadius())));
            lines.add(line("hint.missile_armor"));
        }
    }

    private static void appendAircraftDetails(List<Component> lines, AircraftCombatSpec spec) {
        String roleKey = "tooltip.piranport.equipment.aircraft_role." + spec.role().name().toLowerCase(Locale.ROOT);
        lines.add(line("aircraft_detail_1", Component.translatable(roleKey),
                spec.maxVisualWingmen(), fmtInt(spec.maxOperatingRadius())));
        if (!spec.requiresAmmo()) {
            lines.add(line("aircraft_detail_recon", fmtSec(spec.turnAroundCooldownTicks())));
        } else if (spec.category() == EquipmentCategory.FIGHTER && spec.secondaryBaseDamage() > 0.0F) {
            lines.add(line("aircraft_detail_fighter", spec.minSortieAmmo(), spec.maxSortieAmmo(),
                    spec.ammoPerEngagement(), fmt(spec.primaryBaseDamage()),
                    fmt(spec.secondaryBaseDamage()), fmtSec(spec.turnAroundCooldownTicks())));
        } else {
            lines.add(line("aircraft_detail_strike", spec.minSortieAmmo(), spec.maxSortieAmmo(),
                    spec.ammoPerEngagement(), fmt(spec.primaryBaseDamage()),
                    fmtSec(spec.turnAroundCooldownTicks())));
            if (spec.category() == EquipmentCategory.BOMBER) {
                lines.add(line("hint.bomber_armor"));
            } else if (spec.category() == EquipmentCategory.TORPEDO_BOMBER) {
                lines.add(line("hint.torpedo_armor"));
            }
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
        return fmt(ticks / 20.0F);
    }

    private static String fmtInt(double value) {
        return Integer.toString((int) Math.round(value));
    }

    private static int pct(float ratio) {
        return Math.round(ratio * 100.0F);
    }
}
