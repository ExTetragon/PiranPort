package com.lex0v0.piranport.util;

import java.util.function.Predicate;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

// 公共玩家背包原子查询、扣减、空位校验与发放/防吞掉落工具类。
public final class InventoryUtil {
    private InventoryUtil() {}

    public static void giveOrDrop(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) return;
        ItemStack copy = stack.copy();
        player.getInventory().add(copy);
        if (!copy.isEmpty()) {
            player.drop(copy, false);
        }
    }

    // 分栈发放超出单格最大堆叠的物品（如批量点单 16 份堆叠 16 的餐品），溢出安全掉落绝不吞件。
    public static void giveOrDropCount(Player player, ItemStack template, int totalCount) {
        if (player == null || template == null || template.isEmpty() || totalCount <= 0) return;
        int maxStack = Math.max(1, template.getMaxStackSize());
        int remaining = totalCount;
        while (remaining > 0) {
            int batch = Math.min(maxStack, remaining);
            giveOrDrop(player, template.copyWithCount(batch));
            remaining -= batch;
        }
    }

    // 校验玩家主背包 36 格（不含护甲/副手）能否在不掉落的前提下完整容纳指定数量的目标物品。
    public static boolean canFitCount(Inventory inv, ItemStack template, int totalCount) {
        if (inv == null || template == null || template.isEmpty() || totalCount <= 0) return false;
        int maxStack = Math.max(1, template.getMaxStackSize());
        int remaining = totalCount;
        for (int i = 0; i < inv.items.size() && remaining > 0; i++) {
            ItemStack slot = inv.items.get(i);
            if (slot.isEmpty()) {
                remaining -= maxStack;
            } else if (ItemStack.isSameItemSameComponents(slot, template) && slot.getCount() < maxStack) {
                remaining -= (maxStack - slot.getCount());
            }
        }
        return remaining <= 0;
    }

    public static int countMatching(Inventory inv, Predicate<ItemStack> predicate) {
        if (inv == null || predicate == null) return 0;
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && predicate.test(s)) {
                total += s.getCount();
            }
        }
        return total;
    }

    public static boolean consumeMatching(Inventory inv, Predicate<ItemStack> predicate, int needed) {
        if (inv == null || predicate == null || needed < 0) return false;
        if (needed == 0) return true;
        if (countMatching(inv, predicate) < needed) return false;
        int remaining = needed;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && predicate.test(s)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
        inv.setChanged();
        return remaining == 0;
    }
}
