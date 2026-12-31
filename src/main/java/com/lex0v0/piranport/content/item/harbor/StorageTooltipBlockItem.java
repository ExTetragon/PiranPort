package com.lex0v0.piranport.content.item.harbor;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
                                                     BiConsumer<CompoundTag, List<Component>> formatter) {
        return new StorageTooltipBlockItem(block, properties, nestable, (stack, tooltip) -> {
            CustomData cd = stack.get(type.get());
            if (cd != null && !cd.isEmpty()) formatter.accept(cd.copyTag(), tooltip);
        });
    }

    public static void oilRefinery(CompoundTag tag, List<Component> lines) {
        addTanks(tag, lines, true);
    }

    public static void portRefinery(CompoundTag tag, List<Component> lines) {
        addTanks(tag, lines, false);
    }

    private static void addTanks(CompoundTag tag, List<Component> lines, boolean crudeFirst) {
        int fuel = tag.getInt("FuelMb");
        int crude = tag.getInt("CrudeMb");
        if (fuel <= 0 && crude <= 0) return;
        String fuelAmount = String.format(java.util.Locale.ROOT, "%,d", fuel);
        String crudeAmount = String.format(java.util.Locale.ROOT, "%,d", crude);
        Component text;
        if (crude <= 0) text = Component.translatable("tooltip.piranport.port_refinery.storage", fuelAmount);
        else if (fuel <= 0) text = Component.translatable("tooltip.piranport.expedition_desk.crude", crudeAmount);
        else if (crudeFirst) text = Component.translatable("tooltip.piranport.oil_refinery.storage", crudeAmount, fuelAmount);
        else text = Component.translatable("tooltip.piranport.expedition_desk.tanks", fuelAmount, crudeAmount);
        lines.add(text.copy().withStyle(ChatFormatting.AQUA));
    }

    public static void expeditionDesk(CompoundTag tag, List<Component> lines) {
        int cores = tag.getCompound("CoreSlots").getList("Items", Tag.TAG_COMPOUND).size();
        if (cores > 0) {
            lines.add(Component.translatable("tooltip.piranport.expedition_desk.storage", cores).withStyle(ChatFormatting.AQUA));
        }
        addTanks(tag, lines, false);
        var teams = tag.getList("Teams", Tag.TAG_COMPOUND);
        int paused = 0;
        boolean pending = false;
        for (int i = 0; i < teams.size(); i++) {
            var team = teams.getCompound(i);
            if ("PAUSED".equals(team.getString("State"))) paused++;
            if ("PENDING_CLAIM".equals(team.getString("State"))) pending = true;
        }
        if (paused > 0) {
            lines.add(Component.translatable("tooltip.piranport.expedition_desk.paused", paused).withStyle(ChatFormatting.YELLOW));
            lines.add(Component.translatable("tooltip.piranport.expedition_desk.auto_off").withStyle(ChatFormatting.GRAY));
        }
        if (pending) {
            lines.add(Component.translatable("tooltip.piranport.expedition_desk.pending").withStyle(ChatFormatting.GREEN));
        }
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
