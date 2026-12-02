package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

// 0.3.3 深海战报档案：深海基地核心库高阶收藏品与后续演习场/海域挑战预留消耗凭证。
public class AbyssalCombatArchiveItem extends Item {
    public AbyssalCombatArchiveItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.piranport.abyssal_combat_archive").withStyle(ChatFormatting.AQUA));
    }
}
