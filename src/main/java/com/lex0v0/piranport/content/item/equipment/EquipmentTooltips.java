package com.lex0v0.piranport.content.item.equipment;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.util.ClassificationText;
import java.util.ArrayList;
import java.util.List;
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
                    (int) EquipmentSurvivalMath.armorToughnessBonus(value),
                    (int) EquipmentSurvivalMath.armorImpactPoints(value)));
            case PROPULSION_SYSTEM -> lines.add(line("propulsion_detail", String.format(java.util.Locale.ROOT, "%.1f", stats.speed())));
            case RADAR -> lines.add(line("radar_detail"));
            case SONAR -> lines.add(line("sonar_detail"));
            default -> lines.add(line("functions_pending"));
        }
        return lines;
    }
}
