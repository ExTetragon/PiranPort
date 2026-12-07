package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

// 通用纯提示文本物品：替代仅覆写 appendHoverText 的薄壳子类与匿名内部类。
public final class TooltipItem extends Item {
    public record Line(String key, ChatFormatting color) {}

    private final List<Line> lines;

    public TooltipItem(Properties properties, String key, ChatFormatting color) {
        this(properties, new Line(key, color));
    }

    public TooltipItem(Properties properties, Line... lines) {
        super(properties);
        this.lines = List.of(lines);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        for (Line line : lines) {
            tooltip.add(Component.translatable(line.key()).withStyle(line.color()));
        }
    }
}
