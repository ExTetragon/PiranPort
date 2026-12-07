package com.lex0v0.piranport.content.item.harbor;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

// 可打包/禁套娃方块物品：统一控制 canFitInsideContainerItems 与打包态存储提示渲染。
public final class StorageTooltipBlockItem extends BlockItem {
    private final boolean nestable;
    private final @Nullable BiConsumer<ItemStack, List<Component>> tooltipAppender;

    public StorageTooltipBlockItem(Block block, Properties properties, boolean nestable,
                                   @Nullable BiConsumer<ItemStack, List<Component>> tooltipAppender) {
        super(block, properties);
        this.nestable = nestable;
        this.tooltipAppender = tooltipAppender;
    }

    public static StorageTooltipBlockItem nonNestable(Block block, Properties properties) {
        return new StorageTooltipBlockItem(block, properties, false, null);
    }

    public static <T> StorageTooltipBlockItem component(Block block, Properties properties, boolean nestable,
                                                        Supplier<DataComponentType<T>> type,
                                                        Function<T, Component> formatter) {
        return new StorageTooltipBlockItem(block, properties, nestable, (stack, tooltip) -> {
            T value = stack.get(type.get());
            if (value != null) tooltip.add(formatter.apply(value));
        });
    }

    public static StorageTooltipBlockItem customData(Block block, Properties properties, boolean nestable,
                                                     Supplier<DataComponentType<CustomData>> type,
                                                     Function<CustomData, Component> formatter) {
        return new StorageTooltipBlockItem(block, properties, nestable, (stack, tooltip) -> {
            CustomData cd = stack.get(type.get());
            if (cd != null && !cd.isEmpty()) tooltip.add(formatter.apply(cd));
        });
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return nestable;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        if (tooltipAppender != null) tooltipAppender.accept(stack, tooltip);
    }
}
