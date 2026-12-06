package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;

public final class OilRefineryBlockItem extends BlockItem {
    public OilRefineryBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CustomData cd = stack.get(ModDataComponents.OIL_REFINERY_STORAGE.get());
        if (cd != null && !cd.isEmpty()) {
            CompoundTag tag = cd.copyTag();
            tooltip.add(Component.translatable("tooltip.piranport.oil_refinery.storage",
                    tag.getInt("CrudeMb"), tag.getInt("FuelMb")).withStyle(ChatFormatting.AQUA));
        }
    }
}
