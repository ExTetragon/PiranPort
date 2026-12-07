package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItemTags;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.registries.DeferredHolder;

// 插入时统一检查类别和受支持的容器，保守拒绝打包机器套娃与无法完成的超深扫描。
public final class RiggingSlotRules {
    private static final String RIGGING_CORE_ITEM_ID = PiranPort.MODID + ":rigging_core";
    private static final int MAX_VISITED = 16384;
    private static final int MAX_DEPTH = 64;
    private static final List<DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>>> PACKED_ITEM_STORAGES = List.of(
            ModDataComponents.EXPEDITION_DESK_STORAGE,
            ModDataComponents.PORT_REFINERY_STORAGE,
            ModDataComponents.SHIPYARD_STORAGE,
            ModDataComponents.DEVELOPMENT_FACTORY_STORAGE,
            ModDataComponents.AMMUNITION_FACTORY_STORAGE);
    private static final List<Function<ItemStack, Iterable<ItemStack>>> CONTAINERS = new CopyOnWriteArrayList<>(List.of(
            stack -> stack.has(DataComponents.CONTAINER) ? stack.get(DataComponents.CONTAINER).nonEmptyItemsCopy() : List.of(),
            stack -> stack.has(DataComponents.BUNDLE_CONTENTS) ? stack.get(DataComponents.BUNDLE_CONTENTS).itemsCopy() : List.of()));
    private RiggingSlotRules() {}
    public static void registerContainerAdapter(Function<ItemStack, Iterable<ItemStack>> adapter) {
        CONTAINERS.add(java.util.Objects.requireNonNull(adapter));
    }
    public static boolean hasPackedItemStorage(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        for (var holder : PACKED_ITEM_STORAGES) {
            if (!holder.isBound()) continue;
            CustomData cd = stack.get(holder.get());
            if (cd != null && !cd.isEmpty()) return true;
        }
        return false;
    }
    public static boolean canInsertIntoMachineInput(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.getItem().canFitInsideContainerItems()
                && !RiggingCoreRules.isCore(stack)
                && !stack.has(DataComponents.CONTAINER)
                && !stack.has(DataComponents.BUNDLE_CONTENTS)
                && !hasPackedItemStorage(stack);
    }
    public static boolean accepts(RiggingRegion region, ItemStack stack) {
        if (stack.isEmpty()) return true;
        if (containsForbiddenNestedItem(stack, true)) return false;
        return switch (region) {
            case WEAPONS -> stack.is(ModItemTags.WEAPONS) || stack.is(ModItemTags.AIRCRAFT);
            case EQUIPMENT -> stack.is(ModItemTags.DEVICES);
            case AMMUNITION -> stack.is(ModItemTags.AMMUNITION);
            case CARGO -> true;
        };
    }
    public static boolean containsCore(ItemStack stack) {
        return containsForbiddenNestedItem(stack, false);
    }
    private static boolean containsForbiddenNestedItem(ItemStack stack, boolean rejectPackedStorage) {
        record Entry(ItemStack stack, int depth) {}
        var pending = new ArrayDeque<Entry>();
        pending.push(new Entry(stack, 0));
        int visited = 0;
        while (!pending.isEmpty()) {
            var entry = pending.pop();
            if (++visited > MAX_VISITED || entry.depth() > MAX_DEPTH || RiggingCoreRules.isCore(entry.stack())) return true;
            if (hasPackedItemStorage(entry.stack())) {
                if (rejectPackedStorage || packedStorageContainsCore(entry.stack(), entry.depth(), visited)) return true;
            }
            for (var adapter : CONTAINERS) {
                for (var child : adapter.apply(entry.stack())) {
                    if (!child.isEmpty()) pending.push(new Entry(child, entry.depth() + 1));
                    if (pending.size() > MAX_VISITED) return true;
                }
            }
        }
        return false;
    }
    private static boolean packedStorageContainsCore(ItemStack stack, int baseDepth, int baseVisited) {
        record TagEntry(Tag tag, int depth) {}
        var pending = new ArrayDeque<TagEntry>();
        for (var holder : PACKED_ITEM_STORAGES) {
            if (!holder.isBound()) continue;
            CustomData cd = stack.get(holder.get());
            if (cd != null && !cd.isEmpty()) {
                pending.push(new TagEntry(cd.copyTag(), baseDepth + 1));
            }
        }
        int visited = baseVisited;
        while (!pending.isEmpty()) {
            var entry = pending.pop();
            if (++visited > MAX_VISITED || entry.depth() > MAX_DEPTH) return true;
            Tag t = entry.tag();
            if (t instanceof CompoundTag ct) {
                if (RIGGING_CORE_ITEM_ID.equals(ct.getString("id"))) return true;
                for (String key : ct.getAllKeys()) {
                    Tag child = ct.get(key);
                    if (child instanceof CompoundTag || child instanceof ListTag) {
                        pending.push(new TagEntry(child, entry.depth() + 1));
                        if (pending.size() > MAX_VISITED) return true;
                    }
                }
            } else if (t instanceof ListTag lt) {
                for (int i = 0; i < lt.size(); i++) {
                    Tag child = lt.get(i);
                    if (child instanceof CompoundTag || child instanceof ListTag) {
                        pending.push(new TagEntry(child, entry.depth() + 1));
                        if (pending.size() > MAX_VISITED) return true;
                    }
                }
            }
        }
        return false;
    }
}
