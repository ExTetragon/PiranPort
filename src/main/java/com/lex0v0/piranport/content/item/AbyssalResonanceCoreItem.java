package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

// 0.3.2 深海共鸣核心：前哨站塔台核心箱必出的中阶传送门激活组件，留待 0.3.3 与残片及高阶碎片合成开门密钥。
public class AbyssalResonanceCoreItem extends Item {
    public AbyssalResonanceCoreItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.piranport.abyssal_resonance_core").withStyle(ChatFormatting.AQUA));
    }
}
