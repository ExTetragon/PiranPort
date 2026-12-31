package com.lex0v0.piranport.util;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

// 制造界面统一显示粒折锭数与向上取整到秒的任务时长。
public final class ManufacturingText {
    public static final int NUGGETS_PER_INGOT = 9;

    private ManufacturingText() {}

    // 只由制造页面的材料槽调用，保留原版标题、归属和高级提示的相对顺序。
    public static List<Component> ammunitionTooltip(List<Component> original, ItemStack stack) {
        int points = AmmunitionItem.points(stack);
        if (points == 0) return original;
        List<Component> lines = new ArrayList<>(original);
        String key = stack.getCount() == 1
                ? "tooltip.piranport.manufacturing.ammunition_points"
                : "tooltip.piranport.manufacturing.ammunition_total";
        lines.add(Math.min(1, lines.size()), Component.translatable(key, (long) points * stack.getCount())
                .withStyle(ChatFormatting.GRAY));
        return lines;
    }
    public static String metalParts(long units, String ingot, String nugget, String separator) {
        if (units <= 0) return "0";
        if (units < NUGGETS_PER_INGOT) return units + " " + nugget;
        String whole = units / NUGGETS_PER_INGOT + " " + ingot;
        long remainder = units % NUGGETS_PER_INGOT;
        return remainder == 0 ? whole : whole + separator + remainder + " " + nugget;
    }

    public static String time(int ticks) {
        int seconds = Math.max(0, (int) ((ticks + 19L) / 20));
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
