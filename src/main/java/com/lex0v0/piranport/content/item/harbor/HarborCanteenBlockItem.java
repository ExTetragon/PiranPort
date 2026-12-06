package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

// 港区餐厅方块物品：携带打包态 CANTEEN_STORAGE 时显示值班菜系与食材储备点。
public final class HarborCanteenBlockItem extends BlockItem {
    public HarborCanteenBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CanteenStorageData storage = stack.get(ModDataComponents.CANTEEN_STORAGE.get());
        if (storage != null) {
            Component cuisineName = NpcCatalog.canteenCuisine(storage.activeCuisineId())
                    .map(c -> (Component) Component.translatable(c.titleKey()))
                    .orElse(Component.literal(storage.activeCuisineId()));
            tooltip.add(Component.translatable("tooltip.piranport.canteen.storage",
                    cuisineName, storage.supplyPoints()).withStyle(ChatFormatting.GOLD));
        }
    }
}
