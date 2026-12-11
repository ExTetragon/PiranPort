package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

// 远征调度台菜单（436×288 三图标页签：远征出航 / 后勤补给 / 港区调拨；唯一 2×2 弹药槽跨页固定同步，底栏接入 ShipCargoMenuBridge）。
public final class ExpeditionDeskMenu extends AbstractBlockEntityMenu<ExpeditionDeskBlockEntity> implements CargoBridgeHost {
    public static final int TAB_DISPATCH = 0;
    public static final int TAB_SUPPLY = 1;
    public static final int TAB_ROUTING = 2;
    public static final int BUTTON_TAB_BASE = 10;

    public static final int CORE_X = 212;
    public static final int CORE_Y = 85;
    public static final int CORE_STEP_X = 32;
    public static final int AMMO_X = 55;
    public static final int AMMO_Y = 222;
    public static final int OUT_X = 260;
    public static final int OUT_Y = 74;
    public static final int INV_X = 221;
    public static final int INV_Y = 205;
    public static final int HOTBAR_Y = 263;

    public static final int CORE_START = 0;
    public static final int CORE_END = ExpeditionDeskBlockEntity.TOTAL_CORE_SLOTS; // 24
    public static final int AMMO_START = CORE_END; // 24
    public static final int AMMO_END = AMMO_START + ExpeditionDeskBlockEntity.AMMO_SLOTS; // 28
    public static final int OUT_START = AMMO_END; // 28
    public static final int OUT_END = OUT_START + ExpeditionDeskBlockEntity.OUTPUT_SLOTS; // 46
    public static final int PLAYER_START = OUT_END; // 46
    public static final int PLAYER_END = PLAYER_START + 36; // 82
    public static final int CARGO_START = PLAYER_END; // 82
    public static final int CARGO_END = CARGO_START + ShipCargoMenuBridge.VIEWPORT_SLOTS; // 118

    private final Player viewer;
    private final ShipCargoMenuBridge cargoBridge;
    private int activeTab = TAB_DISPATCH;
    private int selectedTeam;
    private boolean clientCargoView;
    private int clientCargoRow;
    private int clientCargoCapacity;
    private long clientCargoGen;

    private final ContainerData cargoSyncData = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> cargoBridge.cargoViewActive() ? 1 : 0;
                case 1 -> cargoBridge.rowOffset();
                case 2 -> cargoBridge.cargoCapacity();
                case 3 -> (int) (cargoBridge.observedCoreGeneration() & 0xFFFFL);
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            switch (index) {
                case 0 -> clientCargoView = value != 0;
                case 1 -> clientCargoRow = value;
                case 2 -> clientCargoCapacity = value;
                case 3 -> clientCargoGen = value & 0xFFFFL;
                default -> { return; }
            }
            cargoBridge.applyClientState(clientCargoView, clientCargoRow, clientCargoCapacity, clientCargoGen);
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public ExpeditionDeskMenu(int id, Inventory playerInv, FriendlyByteBuf extra) {
        this(id, playerInv, readBlockEntity(playerInv, extra.readBlockPos(), ExpeditionDeskBlockEntity.class), null);
    }

    public ExpeditionDeskMenu(int id, Inventory playerInv, ExpeditionDeskBlockEntity be) {
        this(id, playerInv, be, be.getBlockPos());
    }

    private ExpeditionDeskMenu(int id, Inventory playerInv, @Nullable ExpeditionDeskBlockEntity be, @Nullable BlockPos explicitPos) {
        super(ModMenus.EXPEDITION_DESK.get(), id, playerInv, be, explicitPos);
        this.viewer = playerInv.player;
        this.cargoBridge = new ShipCargoMenuBridge(this.viewer);
        this.cargoBridge.setVisiblePredicate(() -> activeTab != TAB_ROUTING);

        Runnable notify = be != null ? be::notifyInventoryChanged : null;
        IItemHandler cores = be != null ? be.coreSlots() : new ItemStackHandler(ExpeditionDeskBlockEntity.TOTAL_CORE_SLOTS);
        IItemHandler ammo = be != null ? be.ammoSlots() : new ItemStackHandler(ExpeditionDeskBlockEntity.AMMO_SLOTS);
        IItemHandler output = be != null ? be.outputSlots() : new ItemStackHandler(ExpeditionDeskBlockEntity.OUTPUT_SLOTS);

        // 0..23: 6 队 × 4 舰装核心槽（仅「远征出航」页且对应选中队伍可见）
        for (int t = 0; t < ExpeditionDeskBlockEntity.TEAM_COUNT; t++) {
            final int teamIdx = t;
            for (int c = 0; c < ExpeditionDeskBlockEntity.CORES_PER_TEAM; c++) {
                addSlot(new ToggleHandlerSlot(cores, t * ExpeditionDeskBlockEntity.CORES_PER_TEAM + c,
                        CORE_X + c * CORE_STEP_X, CORE_Y,
                        () -> activeTab == TAB_DISPATCH && selectedTeam == teamIdx, notify) {
                    @Override public boolean mayPlace(ItemStack stack) { return !isLocked(teamIdx) && ExpeditionDeskBlockEntity.isValidCoreStack(stack); }
                    @Override public boolean mayPickup(Player p) { return !isLocked(teamIdx) && super.mayPickup(p); }
                    @Override public int getMaxStackSize() { return 1; }
                });
            }
        }
        // 24..27: 唯一 2×2 弹药补给槽（远征出航 / 后勤补给共用固定坐标，零副本实时同步）
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                addSlot(new ToggleHandlerSlot(ammo, row * 2 + col, AMMO_X + col * 18, AMMO_Y + row * 18,
                        () -> activeTab != TAB_ROUTING, notify) {
                    @Override public boolean mayPlace(ItemStack stack) { return !stack.isEmpty() && stack.getItem() instanceof AmmunitionItem; }
                });
            }
        }
        // 28..45: 3×6 输出仓（仅「后勤补给」页，只取不存）
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 6; col++) {
                addSlot(new ToggleHandlerSlot(output, row * 6 + col, OUT_X + col * 18, OUT_Y + row * 18,
                        () -> activeTab == TAB_SUPPLY, notify) {
                    @Override public boolean mayPlace(ItemStack stack) { return false; }
                });
            }
        }
        // 46..117: 居中玩家物品栏与舰舱视口槽（「港区调拨」页隐藏）
        this.cargoBridge.addPlayerAndCargoSlots(this::addSlot, playerInv, INV_X, INV_Y, HOTBAR_Y);
        addDataSlots(this.cargoSyncData);
    }

    @Override
    public ShipCargoMenuBridge cargoBridge() {
        return cargoBridge;
    }

    @Override
    public long observedCoreGeneration() {
        return cargoBridge.observedCoreGeneration();
    }

    public boolean isTeamLocked(int teamIdx) {
        return isLocked(teamIdx);
    }

    private boolean isLocked(int teamIdx) {
        if (blockEntity != null) return blockEntity.isTeamCoreLocked(teamIdx);
        var sync = ExpeditionNetworking.clientDeskSync();
        if (sync != null && sync.pos().equals(pos) && teamIdx >= 0 && teamIdx < sync.teams().size()) {
            byte ord = sync.teams().get(teamIdx).stateOrdinal();
            return ord == ExpeditionDeskBlockEntity.TeamState.RUNNING.ordinal()
                    || ord == ExpeditionDeskBlockEntity.TeamState.PAUSED.ordinal();
        }
        return false;
    }

    public int activeTab() { return activeTab; }
    public int selectedTeam() { return selectedTeam; }

    public void setClientView(int tab, int team) {
        this.activeTab = Math.clamp(tab, TAB_DISPATCH, TAB_ROUTING);
        this.selectedTeam = Math.clamp(team, 0, ExpeditionDeskBlockEntity.TEAM_COUNT - 1);
    }

    @Override protected Block expectedBlock() { return ModBlocks.EXPEDITION_DESK.get(); }

    @Override
    public boolean clickMenuButton(Player p, int id) {
        if (id >= 0 && id < ExpeditionDeskBlockEntity.TEAM_COUNT) {
            this.selectedTeam = id;
            return true;
        }
        if (id >= BUTTON_TAB_BASE && id <= BUTTON_TAB_BASE + TAB_ROUTING) {
            this.activeTab = id - BUTTON_TAB_BASE;
            return true;
        }
        boolean changed;
        if (id == BUTTON_SET_CARGO_VIEW_INVENTORY) {
            changed = cargoBridge.setCargoViewActive(false);
        } else if (id == BUTTON_SET_CARGO_VIEW_CARGO) {
            if (activeTab == TAB_ROUTING) return false;
            changed = cargoBridge.setCargoViewActive(true);
        } else if (id >= BUTTON_SET_CARGO_ROW_BASE && id <= BUTTON_SET_CARGO_ROW_BASE + 1) {
            if (activeTab == TAB_ROUTING) return false;
            changed = cargoBridge.setRowOffset(id - BUTTON_SET_CARGO_ROW_BASE);
        } else {
            return false;
        }
        if (changed) {
            resetQuickCraft();
        }
        super.broadcastChanges();
        if (changed) {
            sendAllDataToRemote();
        }
        return true;
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!player.level().isClientSide && cargoBridge.reconcileServerCore()) {
            resetQuickCraft();
            super.broadcastChanges();
            sendAllDataToRemote();
            if (index >= CARGO_START && index < CARGO_END) {
                return;
            }
        }
        if (index >= 0 && index < slots.size() && !slots.get(index).isActive()) {
            return;
        }
        if (ShipCargoMenuBridge.tryHandleBundleRightClick(this, index, button, type, player)) {
            return;
        }
        super.clicked(index, button, type, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.isActive() && super.canDragTo(slot);
    }

    @Override
    public void broadcastChanges() {
        boolean reconciled = !viewer.level().isClientSide && cargoBridge.reconcileServerCore();
        if (reconciled) {
            resetQuickCraft();
        }
        super.broadcastChanges();
        if (reconciled) {
            sendAllDataToRemote();
        }
        syncPeriodically(10, ExpeditionNetworking::syncDeskTo);
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (activeTab == TAB_ROUTING || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean fromCargo = index >= CARGO_START && index < CARGO_END;

        if (index < PLAYER_START) {
            if (index < CORE_END && isLocked(index / ExpeditionDeskBlockEntity.CORES_PER_TEAM)) return ItemStack.EMPTY;
            if (cargoBridge.cargoViewActive()) {
                if (!(p instanceof ServerPlayer sp)) return ItemStack.EMPTY;
                ItemStack rem = cargoBridge.insertIntoFullCargo(sp, stack);
                if (rem.getCount() == copy.getCount()) return ItemStack.EMPTY;
                stack.setCount(rem.getCount());
            } else if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (activeTab == TAB_DISPATCH && ExpeditionDeskBlockEntity.isValidCoreStack(stack)) {
            int start = selectedTeam * ExpeditionDeskBlockEntity.CORES_PER_TEAM;
            if (isLocked(selectedTeam) || !moveItemStackTo(stack, start, start + ExpeditionDeskBlockEntity.CORES_PER_TEAM, false)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof AmmunitionItem) {
            if (!moveItemStackTo(stack, AMMO_START, AMMO_END, false)) return ItemStack.EMPTY;
        } else if (!fromCargo) {
            if (index < PLAYER_START + 27) {
                if (!moveItemStackTo(stack, PLAYER_START + 27, PLAYER_END, false)) return ItemStack.EMPTY;
            } else if (!moveItemStackTo(stack, PLAYER_START, PLAYER_START + 27, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (fromCargo) {
            slot.set(stack.isEmpty() ? ItemStack.EMPTY : stack);
            slot.setChanged();
        } else if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(p, stack);
        return copy;
    }
}
