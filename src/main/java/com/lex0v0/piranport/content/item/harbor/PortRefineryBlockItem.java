package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;

public final class PortRefineryBlockItem extends BlockItem {
    public PortRefineryBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CustomData cd = stack.get(ModDataComponents.PORT_REFINERY_STORAGE.get());
        if (cd != null && !cd.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.piranport.port_refinery.storage",
                    cd.copyTag().getInt("FuelMb")).withStyle(ChatFormatting.AQUA));
        }
    }
}
