package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

// 0.3.3 深海调谐密钥：由门框残片、共鸣核心、混沌意志碎片与钢锭合成的深海传送门开门凭证。
public class AbyssalTuningKeyItem extends Item {
    public AbyssalTuningKeyItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.piranport.abyssal_tuning_key").withStyle(ChatFormatting.GOLD));
    }
}
