package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingSlotRules;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

// 军工设施共享底部舰仓高延迟点击与事务门禁：在 clicked() 入口统一守住待 ACK 翻行、跨行 QUICK_CRAFT、隐藏槽与收纳袋单次点击原子回滚。
public final class ShipCargoClickGuard {
    @FunctionalInterface
    public interface ClickHandler {
        void click(int index, int button, ClickType type, Player player);
    }

    private int serverDragType = -1;
    private int serverDragLayoutRev = -1;
    private final List<Integer> serverDragSlots = new ArrayList<>();

    public void resetDrag() {
        serverDragType = -1;
        serverDragLayoutRev = -1;
        serverDragSlots.clear();
    }

    public static boolean canTakeItemForPickAll(ShipCargoMenuBridge bridge, Slot slot) {
        return slot.isActive() && !bridge.isAwaitingLayoutAck();
    }

    public static boolean canDragTo(ShipCargoMenuBridge bridge, Slot slot) {
        return slot.isActive() && !bridge.isAwaitingLayoutAck();
    }

    // 返回 true 表示本次点击已由门禁拦截或已完整代理执行，调用方直接返回；返回 false 表示继续走常规 super.clicked。
    public boolean interceptClicked(
            AbstractContainerMenu menu,
            ShipCargoMenuBridge bridge,
            int playerSlotsStart,
            int cargoSlotsStart,
            int cargoSlotsEnd,
            int index,
            int button,
            ClickType type,
            Player player,
            Runnable resetQuickCraft,
            Runnable onCoreReconciled,
            ClickHandler superClicked,
            ClickHandler selfClicked) {
        if (player.level().isClientSide) {
            return index >= 0 && index < menu.slots.size() && !menu.slots.get(index).isActive();
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }

        if (bridge.reconcileServerCore()) {
            resetQuickCraft.run();
            onCoreReconciled.run();
            menu.sendAllDataToRemote();
            if (index >= cargoSlotsStart && index < cargoSlotsEnd) return true;
        }

        // 布局切换/翻行等待客户端确认期间拦截视口相关旧包，覆盖原版 ServerGamePacketListenerImpl 先执行点击后同步的竞态窗口。
        if (bridge.isAwaitingLayoutAck()) {
            boolean touchesViewport = (index >= playerSlotsStart && index < cargoSlotsEnd)
                    || type == ClickType.PICKUP_ALL
                    || type == ClickType.QUICK_CRAFT
                    || type == ClickType.QUICK_MOVE;
            if (touchesViewport) {
                if (type == ClickType.QUICK_CRAFT) resetQuickCraft.run();
                menu.sendAllDataToRemote();
                return true;
            }
        }

        // 拦截拖拽状态机：绑定当前布局版本并在单槽拖拽释放时显式重入 selfClicked，堵死原版 private doClick 绕行舰仓事务。
        if (type == ClickType.QUICK_CRAFT) {
            int header = AbstractContainerMenu.getQuickcraftHeader(button);
            if (header == 0) {
                resetQuickCraft.run();
                int dragType = AbstractContainerMenu.getQuickcraftType(button);
                boolean validStart = !menu.getCarried().isEmpty() && AbstractContainerMenu.isValidQuickcraftType(dragType, player);
                superClicked.click(index, button, type, player);
                if (validStart) {
                    serverDragType = dragType;
                    serverDragLayoutRev = bridge.layoutRevision();
                }
                return true;
            }
            if (header == 1) {
                if (serverDragType < 0 || serverDragLayoutRev != bridge.layoutRevision()
                        || index < 0 || index >= menu.slots.size() || !menu.slots.get(index).isActive()) {
                    resetQuickCraft.run();
                    menu.sendAllDataToRemote();
                    return true;
                }
                Slot targetSlot = menu.slots.get(index);
                ItemStack carried = menu.getCarried();
                boolean eligible = !carried.isEmpty()
                        && AbstractContainerMenu.canItemQuickReplace(targetSlot, carried, true)
                        && targetSlot.mayPlace(carried)
                        && (serverDragType == 2 || carried.getCount() > serverDragSlots.size())
                        && menu.canDragTo(targetSlot);
                superClicked.click(index, button, type, player);
                if (eligible && !serverDragSlots.contains(index)) {
                    serverDragSlots.add(index);
                }
                return true;
            }
            if (header == 2) {
                if (serverDragType < 0 || serverDragLayoutRev != bridge.layoutRevision() || menu.getCarried().isEmpty()) {
                    resetQuickCraft.run();
                    menu.sendAllDataToRemote();
                    return true;
                }
                if (serverDragSlots.size() == 1) {
                    int targetIdx = serverDragSlots.getFirst();
                    int dragBtn = serverDragType;
                    resetQuickCraft.run();
                    selfClicked.click(targetIdx, dragBtn, ClickType.PICKUP, player);
                    return true;
                }
                for (int slotIdx : serverDragSlots) {
                    if (slotIdx < 0 || slotIdx >= menu.slots.size() || !menu.slots.get(slotIdx).isActive()) {
                        resetQuickCraft.run();
                        menu.sendAllDataToRemote();
                        return true;
                    }
                }
                superClicked.click(index, button, type, player);
                return true;
            }
            resetQuickCraft.run();
            return true;
        }

        // 严禁对任何当前隐藏（非活跃）槽位执行点击、拖拽、数字键交换或 Shift-点击。
        if (index >= 0 && index < menu.slots.size() && !menu.slots.get(index).isActive()) {
            menu.sendAllDataToRemote();
            return true;
        }

        // 舰仓视口槽单次点击事务：兼容 Bundle 等原地改组件物品并防核心套娃，校验失败整笔回滚光标与交换槽。
        if ((type == ClickType.PICKUP || type == ClickType.SWAP)
                && index >= cargoSlotsStart && index < cargoSlotsEnd
                && menu.slots.get(index) instanceof ShipCargoMenuBridge.ViewportCargoSlot cargoSlot) {
            long beforeGen = PlayerRiggingRules.coreGeneration(serverPlayer);
            int beforeBacking = cargoSlot.backingSlot();
            ItemStack beforeSlot = cargoSlot.getItem().copy();
            ItemStack beforeCarried = menu.getCarried().copy();
            int swapSlot = (type == ClickType.SWAP && button >= 0 && button < player.getInventory().getContainerSize()) ? button : -1;
            ItemStack beforeSwapStack = swapSlot >= 0 ? player.getInventory().getItem(swapSlot).copy() : ItemStack.EMPTY;
            cargoSlot.beginTransaction(beforeSlot);
            ItemStack afterSlot;
            try {
                superClicked.click(index, button, type, player);
                afterSlot = cargoSlot.finishTransaction();
            } catch (RuntimeException ex) {
                cargoSlot.finishTransaction();
                menu.setCarried(beforeCarried);
                if (swapSlot >= 0) {
                    player.getInventory().setItem(swapSlot, beforeSwapStack);
                    player.getInventory().setChanged();
                }
                menu.sendAllDataToRemote();
                throw ex;
            }
            if (!ItemStack.matches(beforeSlot, afterSlot)) {
                boolean committed = PlayerRiggingRules.coreGeneration(serverPlayer) == beforeGen
                        && (afterSlot.isEmpty() || (RiggingSlotRules.accepts(RiggingRegion.CARGO, afterSlot)
                                && afterSlot.getCount() <= cargoSlot.getMaxStackSize(afterSlot)))
                        && PlayerRiggingRules.setRegionItem(serverPlayer, RiggingRegion.CARGO, beforeBacking, afterSlot, true);
                if (!committed) {
                    menu.setCarried(beforeCarried);
                    if (swapSlot >= 0) {
                        player.getInventory().setItem(swapSlot, beforeSwapStack);
                        player.getInventory().setChanged();
                    }
                    menu.sendAllDataToRemote();
                }
            }
            return true;
        }
        return false;
    }
}
