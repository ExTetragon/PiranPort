package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;

// 通过放置前的数据组件流程恢复桶内流体，并提供液位分档与悬浮储量提示。
public class FuelBarrelItem extends BlockItem {
    public FuelBarrelItem(Block block, Properties properties) {
        super(block, properties);
    }

    public static float fillTier(ItemStack stack) {
        SimpleFluidContent content = stack.get(ModDataComponents.FLUID_CONTENT.get());
        if (content == null || content.isEmpty()) return 0.0F;
        int amount = content.getAmount();
        if (amount <= 0) return 0.0F;
        int capacity = Math.max(1, Config.FUEL_BARREL_CAPACITY.get());
        double ratio = (double) amount / capacity;
        if (ratio <= 0.25) return 0.25F;
        if (ratio <= 0.50) return 0.50F;
        if (ratio <= 0.75) return 0.75F;
        return 1.0F;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        SimpleFluidContent content = stack.get(ModDataComponents.FLUID_CONTENT.get());
        int capacity = Config.FUEL_BARREL_CAPACITY.get();
        if (content == null || content.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.piranport.fuel_barrel.empty", capacity)
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        FluidStack fluid = content.copy();
        tooltip.add(Component.translatable("tooltip.piranport.fuel_barrel.stored",
                fluid.getHoverName(), fluid.getAmount(), capacity).withStyle(ChatFormatting.AQUA));
    }
}
