package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

// 0.3.3 混沌意志碎片：深海基地水下核心库必出的高阶传送门激活组件。
public class ChaoticWillShardItem extends Item {
    public ChaoticWillShardItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.piranport.chaotic_will_shard").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
