package com.lex0v0.piranport.content.loot;

import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 仅传输可展示的结果。名称留到客户端翻译，保留物品组件以区分同物品的不同许可和型号。
public record LootPreview(List<Source> chests, List<Source> enemies) {
    public static final LootPreview EMPTY = new LootPreview(List.of(), List.of());

    public record Source(ResourceLocation id, String nameKey, List<Pool> pools, List<String> modelKeys,
                         List<AbyssalTier> tiers, @Nullable ResourceLocation skin) {
        public Component name() { return Component.translatable(nameKey); }
    }

    public record Pool(List<Entry> entries) {
        @Nullable public Entry find(ItemStack stack) {
            for (Entry entry : entries) {
                if (ItemStack.isSameItemSameComponents(stack, entry.stack())) return entry;
            }
            return null;
        }
    }

    // probability 是本池至少获得一次的概率。动态条件无法静态求值时用负数标记。
    public record Entry(ItemStack stack, double probability, String quantity, String durability, String fuel) {}
}
