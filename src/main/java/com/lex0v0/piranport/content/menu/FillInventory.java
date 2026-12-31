package com.lex0v0.piranport.content.menu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 一次填料的库存副本。只读当前菜单中启用的背包与快捷栏，机器已有的物品不移位。
final class FillInventory {
    private final List<Slot> sources;
    private final List<Slot> destinations;
    private final int[] remaining = new int[36];
    final NonNullList<ItemStack> inputs;
    private final boolean compact;
    private ItemStack blueprint = ItemStack.EMPTY;

    FillInventory(AbstractContainerMenu menu, Player player, int playerStart, int inputStart, int inputCount, boolean compact) {
        this.compact = compact;
        sources = menu.slots.subList(playerStart, playerStart + remaining.length);
        destinations = menu.slots.subList(inputStart, inputStart + inputCount);
        for (int i = 0; i < sources.size(); i++) {
            Slot slot = sources.get(i);
            remaining[i] = slot.isActive() && slot.mayPickup(player) ? slot.getItem().getCount() : -1;
        }
        inputs = NonNullList.withSize(inputCount, ItemStack.EMPTY);
        for (int i = 0; i < inputCount; i++) inputs.set(i, destinations.get(i).getItem().copy());
    }

    ItemStack source(int i) { return sources.get(i).getItem(); }
    int size() { return sources.size(); }
    int moved(int i) { return remaining[i] < 0 ? 0 : source(i).getCount() - remaining[i]; }
    boolean available(int i) { return remaining[i] > 0; }

    void takeBlueprint(int i) {
        blueprint = source(i).copyWithCount(1);
        remaining[i]--;
    }

    // 同物品、同组件的背包堆叠可合并装填。每个候选表示可并入的一堆或可占用的一个空位。
    private record Offer(ItemStack stack, int unit, int count, int destination) {
        int capacity() { return unit * count; }
        boolean needsSpace() { return destination < 0; }
    }

    // 正数表示缺料，负数表示输入仓空间不足。已经预留的物品不再参与后续匹配。
    int supply(int need, ToIntFunction<ItemStack> value) {
        if (need <= 0) return 0;
        var offers = new ArrayList<Offer>();
        int total = 0;
        boolean[] grouped = new boolean[size()];
        for (int i = 0; i < size(); i++) {
            if (!available(i) || grouped[i]) continue;
            ItemStack stack = source(i);
            int unit = value.applyAsInt(stack);
            if (unit <= 0 || !destinations.getFirst().mayPlace(stack)) continue;
            int count = remaining[i];
            for (int j = i + 1; j < size(); j++) {
                if (available(j) && ItemStack.isSameItemSameComponents(stack, source(j))) {
                    grouped[j] = true;
                    count += remaining[j];
                }
            }
            total += count * unit;
            for (int j = 0; j < inputs.size() && count > 0; j++) {
                var present = inputs.get(j);
                if (!ItemStack.isSameItemSameComponents(stack, present)) continue;
                int room = Math.min(count, destinations.get(j).getMaxStackSize(stack) - present.getCount());
                if (room > 0) {
                    offers.add(new Offer(stack, unit, room, j));
                    count -= room;
                }
            }
            int limit = destinations.getFirst().getMaxStackSize(stack);
            for (; count > 0; count -= limit) offers.add(new Offer(stack, unit, Math.min(limit, count), -1));
        }
        if (total < need) return need - total;

        offers.sort(Comparator.comparing(Offer::needsSpace).thenComparing(Comparator.comparingInt(Offer::capacity).reversed()));
        int[] take = choose(offers, need);
        int next = 0;
        for (int i = 0; i < offers.size(); i++) {
            if (take[i] == 0) continue;
            var offer = offers.get(i);
            int dest = offer.destination();
            if (offer.needsSpace()) {
                while (next < inputs.size() && !inputs.get(next).isEmpty()) next++;
                if (next == inputs.size()) return -1;
                dest = next++;
            }
            inputs.set(dest, offer.stack().copyWithCount(inputs.get(dest).getCount() + take[i]));
            for (int j = 0; j < size() && take[i] > 0; j++) {
                if (!available(j) || !ItemStack.isSameItemSameComponents(source(j), offer.stack())) continue;
                int moved = Math.min(take[i], remaining[j]);
                remaining[j] -= moved;
                take[i] -= moved;
            }
        }
        return 0;
    }

    // 优先少超额。单一面值或仓位不足时，先合并已有堆叠，再按每堆可提供的总量取用。
    private int[] choose(List<Offer> offers, int need) {
        int[] take = new int[offers.size()];
        if (compact || offers.stream().allMatch(o -> o.unit() == offers.getFirst().unit())) {
            for (int i = 0; need > 0; i++) {
                var offer = offers.get(i);
                take[i] = Math.min(offer.count(), Math.ceilDiv(need, offer.unit()));
                need -= take[i] * offer.unit();
            }
            return take;
        }

        // 有界背包。费用已由实际库存限定，超额不会达到最大面值。
        int largest = offers.stream().mapToInt(Offer::unit).max().orElseThrow();
        int[] last = new int[need + largest];
        Arrays.fill(last, -1);
        last[0] = offers.size();
        int[] used = new int[last.length];
        for (int i = 0; i < offers.size() && last[need] < 0; i++) {
            var offer = offers.get(i);
            for (int n = offer.unit(); n < last.length; n++) {
                int previous = n - offer.unit();
                if (last[n] >= 0 || last[previous] < 0) continue;
                int count = last[previous] == i ? used[previous] : 0;
                if (count >= offer.count()) continue;
                last[n] = i;
                used[n] = count + 1;
            }
        }
        int sum = need;
        while (last[sum] < 0) sum++;
        while (sum > 0) {
            int i = last[sum];
            take[i]++;
            sum -= offers.get(i).unit();
        }
        return take;
    }

    void commit(@Nullable Slot blueprintSlot) {
        for (int i = 0; i < size(); i++) {
            if (moved(i) > 0) sources.get(i).setByPlayer(source(i).copyWithCount(remaining[i]));
        }
        if (blueprintSlot != null && !blueprint.isEmpty()) blueprintSlot.set(blueprint);
        for (int i = 0; i < inputs.size(); i++) {
            Slot slot = destinations.get(i);
            if (slot.getItem().getCount() != inputs.get(i).getCount()) slot.set(inputs.get(i));
        }
    }
}
