package com.lex0v0.piranport.util;

import java.util.function.Predicate;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

// 公共玩家背包原子查询、扣减与发放/防吞掉落工具类。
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

    // 沿用原版 placeItemBackInInventory 的合堆优先顺序，只交给 add 确实能放入的数量。
    // 直接 add 整叠时，创造模式会清空放不下的部分。这里保留余量供后续入舱。
    public static void insertIntoInventory(Inventory inv, ItemStack stack) {
        while (!stack.isEmpty()) {
            int slot = inv.getSlotWithRemainingSpace(stack);
            if (slot < 0) slot = inv.getFreeSlot();
            if (slot < 0) break;
            int room = inv.getMaxStackSize(stack) - inv.getItem(slot).getCount();
            inv.add(slot, stack.split(room));
            inv.setChanged();
        }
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
}
