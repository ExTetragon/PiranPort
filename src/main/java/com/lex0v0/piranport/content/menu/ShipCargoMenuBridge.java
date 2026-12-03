package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingSlotRules;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

// 跨军工设施共享的底部「物品栏｜舰仓」槽位桥接组件：严守 252px 4×9 视口、coreGeneration 世代门禁与即时写回。
public final class ShipCargoMenuBridge {
    public static final int VIEWPORT_ROWS = 4;
    public static final int COLS = 9;
    public static final int VIEWPORT_SLOTS = VIEWPORT_ROWS * COLS;

    private final Player viewer;
    private final SimpleContainer clientMirror = new SimpleContainer(VIEWPORT_SLOTS);
    private boolean cargoViewActive;
    private int rowOffset;
    private long observedCoreGeneration;
    private int clientCargoCapacity;
    private int layoutRevision;
    private boolean awaitingLayoutAck;

    public ShipCargoMenuBridge(Player viewer) {
        this.viewer = viewer;
        this.observedCoreGeneration = viewer.level().isClientSide ? 0L : PlayerRiggingRules.coreGeneration(viewer);
        this.clientCargoCapacity = computeServerCargoCapacity();
    }

    public boolean cargoViewActive() { return cargoViewActive; }
    public int rowOffset() { return rowOffset; }
    public long observedCoreGeneration() { return observedCoreGeneration; }
    public int layoutRevision() { return layoutRevision; }
    public boolean isAwaitingLayoutAck() { return awaitingLayoutAck; }

    private void bumpLayoutRevision() {
        if (!viewer.level().isClientSide) {
            layoutRevision++;
            awaitingLayoutAck = true;
        }
    }

    public boolean acknowledgeLayout(int revision) {
        if (viewer.level().isClientSide || !awaitingLayoutAck || revision != layoutRevision) return false;
        awaitingLayoutAck = false;
        return true;
    }

    public int cargoCapacity() {
        return viewer.level().isClientSide ? clientCargoCapacity : computeServerCargoCapacity();
    }

    public boolean canUseCargoView() {
        return cargoCapacity() > 0;
    }

    public int maxRowOffset() {
        return cargoCapacity() > VIEWPORT_SLOTS ? 1 : 0;
    }

    private long cachedCapacityGeneration = Long.MIN_VALUE;
    private int cachedServerCargoCapacity = 0;

    private int computeServerCargoCapacity() {
        if (viewer.level().isClientSide || !(viewer instanceof ServerPlayer)) return 0;
        long liveGen = PlayerRiggingRules.coreGeneration(viewer);
        if (liveGen == cachedCapacityGeneration) {
            return cachedServerCargoCapacity;
        }
        ItemStack core = PlayerRiggingRules.coreCopy(viewer);
        int cap = (core.isEmpty() || RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID)
                ? 0 : RiggingCoreRules.capacity(core, RiggingRegion.CARGO);
        cachedCapacityGeneration = liveGen;
        cachedServerCargoCapacity = cap;
        return cap;
    }

    // 服务端每刻/同步前校验核心世代与有效性：外部换核或核心失效立即强退回「物品栏」，绝不触碰玩家鼠标光标。
    public boolean reconcileServerCore() {
        if (viewer.level().isClientSide) return false;
        long liveGen = PlayerRiggingRules.coreGeneration(viewer);
        int cap = computeServerCargoCapacity();
        boolean changed = false;
        if (liveGen != observedCoreGeneration) {
            observedCoreGeneration = liveGen;
            if (cargoViewActive) {
                cargoViewActive = false;
                rowOffset = 0;
                changed = true;
            }
        }
        if (cargoViewActive && cap <= 0) {
            cargoViewActive = false;
            rowOffset = 0;
            changed = true;
        }
        int clampedRow = Math.clamp(rowOffset, 0, cap > VIEWPORT_SLOTS ? 1 : 0);
        if (clampedRow != rowOffset) {
            rowOffset = clampedRow;
            changed = true;
        }
        if (changed) {
            bumpLayoutRevision();
        }
        return changed;
    }

    public boolean setCargoViewActive(boolean active) {
        reconcileServerCore();
        if (active && !canUseCargoView()) {
            boolean wasActive = cargoViewActive || rowOffset != 0;
            cargoViewActive = false;
            rowOffset = 0;
            if (wasActive) bumpLayoutRevision();
            return false;
        }
        if (cargoViewActive == active) return false;
        cargoViewActive = active;
        if (!active) rowOffset = 0;
        bumpLayoutRevision();
        return true;
    }

    public boolean setRowOffset(int nextOffset) {
        reconcileServerCore();
        if (!cargoViewActive) return false;
        int clamped = Math.clamp(nextOffset, 0, maxRowOffset());
        if (clamped == rowOffset) return false;
        rowOffset = clamped;
        bumpLayoutRevision();
        return true;
    }

    public void applyClientState(boolean cargoActive, int row, int capacity, long coreGen, int layoutRev) {
        this.clientCargoCapacity = Math.max(0, capacity);
        this.observedCoreGeneration = coreGen;
        this.layoutRevision = layoutRev;
        this.cargoViewActive = cargoActive && this.clientCargoCapacity > 0;
        this.rowOffset = this.cargoViewActive ? Math.clamp(row, 0, this.clientCargoCapacity > VIEWPORT_SLOTS ? 1 : 0) : 0;
    }

    public void addPlayerAndCargoSlots(Consumer<Slot> adder, Inventory inventory, int gridX, int gridY, int hotbarY) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < COLS; col++) {
                adder.accept(new ToggleableInventorySlot(inventory, col + row * COLS + 9, gridX + col * 18, gridY + row * 18));
            }
        }
        for (int col = 0; col < COLS; col++) {
            adder.accept(new ToggleableInventorySlot(inventory, col, gridX + col * 18, hotbarY));
        }
        for (int row = 0; row < VIEWPORT_ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                adder.accept(new ViewportCargoSlot(row * COLS + col, gridX + col * 18, gridY + row * 18));
            }
        }
    }

    // Shift-点击机器槽或手动槽送往舰仓时遍历整座舰仓（含当前未滚出的第 5 行），绝不跨面板落入隐藏背包。
    public ItemStack insertIntoFullCargo(ServerPlayer serverPlayer, ItemStack source) {
        if (source == null || source.isEmpty() || !cargoViewActive) return source;
        if (PlayerRiggingRules.coreGeneration(serverPlayer) != observedCoreGeneration) return source;
        int cap = computeServerCargoCapacity();
        if (cap <= 0) return source;
        ItemStack remaining = source.copy();
        for (int pass = 0; pass < 2 && !remaining.isEmpty(); pass++) {
            for (int slot = 0; slot < cap && !remaining.isEmpty(); slot++) {
                ItemStack existing = PlayerRiggingRules.readRegionItem(serverPlayer, RiggingRegion.CARGO, slot);
                boolean empty = existing.isEmpty();
                if ((pass == 0 && empty) || (pass == 1 && !empty)) continue;
                remaining = PlayerRiggingRules.insertRegionItem(serverPlayer, RiggingRegion.CARGO, slot, remaining, false, false);
            }
        }
        if (remaining.getCount() != source.getCount()) {
            PlayerRiggingRules.notifyAfterRegionChange(serverPlayer, RiggingRegion.CARGO);
        }
        return remaining;
    }

    public final class ToggleableInventorySlot extends Slot {
        public ToggleableInventorySlot(Inventory inventory, int slot, int x, int y) {
            super(inventory, slot, x, y);
        }

        @Override
        public boolean isActive() {
            return !cargoViewActive;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isActive() && super.mayPlace(stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive() && super.mayPickup(player);
        }
    }

    public final class ViewportCargoSlot extends Slot {
        private final int viewIndex;
        private boolean inTransaction;
        private ItemStack txStack = ItemStack.EMPTY;

        public ViewportCargoSlot(int viewIndex, int x, int y) {
            super(clientMirror, viewIndex, x, y);
            this.viewIndex = viewIndex;
        }

        public int backingSlot() {
            return rowOffset * COLS + viewIndex;
        }

        // 单次点击事务副本：令 Bundle 等原地改组件物品与 super.clicked 操作同一份工作副本，结束后再整体校验提交或回滚。
        public void beginTransaction(ItemStack snapshot) {
            this.inTransaction = true;
            this.txStack = snapshot == null ? ItemStack.EMPTY : snapshot.copy();
        }

        public ItemStack finishTransaction() {
            ItemStack result = this.txStack == null ? ItemStack.EMPTY : this.txStack;
            this.inTransaction = false;
            this.txStack = ItemStack.EMPTY;
            return result;
        }

        private boolean canOperateServer(Player player) {
            if (!cargoViewActive || !(player instanceof ServerPlayer serverPlayer)) return false;
            if (PlayerRiggingRules.coreGeneration(serverPlayer) != observedCoreGeneration) return false;
            int backing = backingSlot();
            return backing >= 0 && backing < computeServerCargoCapacity()
                    && PlayerRiggingRules.canModifyRegion(serverPlayer, RiggingRegion.CARGO);
        }

        @Override
        public boolean isActive() {
            if (!cargoViewActive) return false;
            int backing = backingSlot();
            return backing >= 0 && backing < cargoCapacity();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (stack == null || stack.isEmpty() || !isActive()) return false;
            if (!RiggingSlotRules.accepts(RiggingRegion.CARGO, stack)) return false;
            return viewer.level().isClientSide || canOperateServer(viewer);
        }

        @Override
        public boolean mayPickup(Player player) {
            if (!isActive()) return false;
            return viewer.level().isClientSide || canOperateServer(player);
        }

        @Override
        public ItemStack getItem() {
            if (viewer.level().isClientSide) {
                return super.getItem();
            }
            if (inTransaction) {
                return txStack;
            }
            if (!cargoViewActive || !(viewer instanceof ServerPlayer serverPlayer)) return ItemStack.EMPTY;
            if (PlayerRiggingRules.coreGeneration(serverPlayer) != observedCoreGeneration) return ItemStack.EMPTY;
            int backing = backingSlot();
            if (backing < 0 || backing >= computeServerCargoCapacity()) return ItemStack.EMPTY;
            return PlayerRiggingRules.readRegionItem(serverPlayer, RiggingRegion.CARGO, backing);
        }

        @Override
        public void set(ItemStack stack) {
            if (viewer.level().isClientSide) {
                super.set(stack);
                return;
            }
            if (inTransaction) {
                this.txStack = stack == null ? ItemStack.EMPTY : stack;
                return;
            }
            if (!canOperateServer(viewer)) return;
            PlayerRiggingRules.setRegionItem((ServerPlayer) viewer, RiggingRegion.CARGO, backingSlot(), stack, true);
        }

        @Override
        public void setByPlayer(ItemStack newStack, ItemStack oldStack) {
            set(newStack);
        }

        @Override
        public ItemStack remove(int amount) {
            if (viewer.level().isClientSide) {
                return super.remove(amount);
            }
            if (inTransaction) {
                if (amount <= 0 || txStack.isEmpty()) return ItemStack.EMPTY;
                ItemStack split = txStack.split(amount);
                if (txStack.isEmpty()) txStack = ItemStack.EMPTY;
                return split;
            }
            if (amount <= 0 || !canOperateServer(viewer)) return ItemStack.EMPTY;
            return PlayerRiggingRules.extractRegionItem((ServerPlayer) viewer, RiggingRegion.CARGO, backingSlot(), amount, false, true);
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.min(stack.getMaxStackSize(), 64);
        }

        @Override
        public void setChanged() {
            if (viewer.level().isClientSide) {
                super.setChanged();
            }
        }
    }
}
