package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

// 舾装图纸：不可复印的工程局核心通用耗材，用于科技树升级与夕张定向整备。
public final class OutfittingBlueprintItem extends Item {
    public OutfittingBlueprintItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.piranport.outfitting_blueprint.line1").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.piranport.outfitting_blueprint.line2").withStyle(ChatFormatting.GRAY));
    }
}
