package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingSlotRules;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BundleItem;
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
    private BooleanSupplier visiblePredicate = () -> true;

    public void setVisiblePredicate(BooleanSupplier predicate) {
        this.visiblePredicate = predicate != null ? predicate : () -> true;
    }

    public ShipCargoMenuBridge(Player viewer) {
        this.viewer = viewer;
        this.observedCoreGeneration = viewer.level().isClientSide ? 0L : PlayerRiggingRules.coreGeneration(viewer);
        this.clientCargoCapacity = computeServerCargoCapacity();
    }

    int viewHash(ServerPlayer server) {
        return Objects.hash(cargoViewActive(), rowOffset(), cargoCapacity(), PlayerRiggingRules.coreGeneration(server));
    }

    public boolean cargoViewActive() { return cargoViewActive; }
    public int rowOffset() { return rowOffset; }
    public long observedCoreGeneration() { return observedCoreGeneration; }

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
        return changed;
    }

    public boolean setCargoViewActive(boolean active) {
        reconcileServerCore();
        if (active && !canUseCargoView()) {
            cargoViewActive = false;
            rowOffset = 0;
            return false;
        }
        if (cargoViewActive == active) return false;
        cargoViewActive = active;
        if (!active) rowOffset = 0;
        return true;
    }

    public boolean setRowOffset(int nextOffset) {
        reconcileServerCore();
        if (!cargoViewActive) return false;
        int clamped = Math.clamp(nextOffset, 0, maxRowOffset());
        if (clamped == rowOffset) return false;
        rowOffset = clamped;
        return true;
    }

    public void applyClientState(boolean cargoActive, int row, int capacity, long coreGen) {
        this.clientCargoCapacity = Math.max(0, capacity);
        this.observedCoreGeneration = coreGen;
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

    // 服务端代理槽返回物品副本，对收纳袋副键交互在临时副本上执行原版回调并校验套娃禁放，防止原地改副本刷/吞物。
    public static boolean tryHandleBundleRightClick(AbstractContainerMenu menu, int slotIndex, int button, ClickType type, Player player) {
        if (player.level().isClientSide || type != ClickType.PICKUP || button != 1
                || slotIndex < 0 || slotIndex >= menu.slots.size()) {
            return false;
        }
        Slot slot = menu.slots.get(slotIndex);
        if (!(slot instanceof ViewportCargoSlot) || !slot.isActive() || !slot.mayPickup(player)) {
            return false;
        }
        ItemStack slotStack = slot.getItem();
        ItemStack carried = menu.getCarried();
        boolean slotBundle = slotStack.getItem() instanceof BundleItem;
        boolean carriedBundle = carried.getItem() instanceof BundleItem;
        if (!slotBundle && !carriedBundle) {
            return false;
        }
        SimpleContainer scratch = new SimpleContainer(1);
        scratch.setItem(0, slotStack.copy());
        Slot proxySlot = new Slot(scratch, 0, 0, 0) {
            @Override public boolean mayPlace(ItemStack s) { return slot.mayPlace(s); }
            @Override public boolean mayPickup(Player p) { return true; }
            @Override public boolean allowModification(Player p) { return true; }
            @Override public int getMaxStackSize(ItemStack s) { return slot.getMaxStackSize(s); }
        };
        ItemStack[] carriedRef = { carried.copy() };
        SlotAccess carriedAccess = new SlotAccess() {
            @Override public ItemStack get() { return carriedRef[0]; }
            @Override public boolean set(ItemStack s) { carriedRef[0] = s; return true; }
        };
        boolean handled = carriedBundle && carriedRef[0].overrideStackedOnOther(proxySlot, ClickAction.SECONDARY, player);
        if (!handled && slotBundle) {
            handled = scratch.getItem(0).overrideOtherStackedOnMe(carriedRef[0], proxySlot, ClickAction.SECONDARY, player, carriedAccess);
        }
        if (!handled) {
            return false;
        }
        ItemStack nextSlot = scratch.getItem(0);
        if (!nextSlot.isEmpty() && !slot.mayPlace(nextSlot)) {
            return true;
        }
        slot.set(nextSlot);
        menu.setCarried(carriedRef[0]);
        return true;
    }

    public final class ToggleableInventorySlot extends Slot {
        public ToggleableInventorySlot(Inventory inventory, int slot, int x, int y) {
            super(inventory, slot, x, y);
        }

        @Override
        public boolean isActive() {
            return visiblePredicate.getAsBoolean() && !cargoViewActive;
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

        public ViewportCargoSlot(int viewIndex, int x, int y) {
            super(clientMirror, viewIndex, x, y);
            this.viewIndex = viewIndex;
        }

        public int backingSlot() {
            return rowOffset * COLS + viewIndex;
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
            if (!visiblePredicate.getAsBoolean() || !cargoViewActive) return false;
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
        public boolean allowModification(Player player) {
            return mayPickup(player);
        }

        @Override
        public ItemStack getItem() {
            if (viewer.level().isClientSide) {
                return super.getItem();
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
            if (amount <= 0 || !canOperateServer(viewer)) return ItemStack.EMPTY;
            return PlayerRiggingRules.extractRegionItem((ServerPlayer) viewer, RiggingRegion.CARGO, backingSlot(), amount, false, true);
        }

        @Override
        public ItemStack safeInsert(ItemStack stack, int increment) {
            if (stack.isEmpty() || !mayPlace(stack)) return stack;
            if (viewer instanceof ServerPlayer serverPlayer) {
                int toTry = Math.min(Math.min(increment, stack.getCount()), getMaxStackSize(stack));
                if (toTry <= 0) return stack;
                ItemStack remainder = PlayerRiggingRules.insertRegionItem(
                        serverPlayer, RiggingRegion.CARGO, backingSlot(), stack.copyWithCount(toTry), false, true);
                int inserted = toTry - remainder.getCount();
                if (inserted > 0) {
                    stack.shrink(inserted);
                    setChanged();
                }
                return stack;
            }
            return super.safeInsert(stack, increment);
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
