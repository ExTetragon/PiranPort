package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.ShipyardBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardFilter;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

// 船坞菜单：按船型与舰种浏览舰船，接入共享底部「物品栏｜舰仓」桥接与高延迟事务门禁。
public final class ShipyardMenu extends ManufacturingMenu<ShipyardBlockEntity, ShipyardBrowseState, ShipDefinition>
        implements CargoBridgeHost {
    public static final int PLAYER_SLOTS_START = MACHINE_SLOTS;
    public static final int PLAYER_SLOTS_END = PLAYER_SLOTS_START + 36;
    public static final int CARGO_SLOTS_START = PLAYER_SLOTS_END;
    public static final int CARGO_SLOTS_END = CARGO_SLOTS_START + ShipCargoMenuBridge.VIEWPORT_SLOTS;
    private static final String CARGO_VIEW_TAG = "PiranCargoView";

    public final ShipyardBlockEntity shipyard;
    private ShipCargoMenuBridge cargoBridge;
    private final ShipCargoClickGuard clickGuard = new ShipCargoClickGuard();
    private int lastSyncedViewHash = Integer.MIN_VALUE;
    private long clientCoreGeneration;
    private int pendingLayoutAckRev = -1;

    public ShipyardMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer, ShipyardBlockEntity.class));
        readClientBrowse(buffer);
    }

    public ShipyardMenu(int id, Inventory inventory, ShipyardBlockEntity shipyard) {
        super(ModMenus.SHIPYARD.get(), id, inventory, shipyard, 0);
        this.shipyard = shipyard;
        normalizeBrowse();
    }

    @Override
    protected void addPlayerInventorySlots(Inventory inventory, int offsetX) {
        this.cargoBridge = new ShipCargoMenuBridge(viewer);
        int lower = offsetX / 2;
        this.cargoBridge.addPlayerAndCargoSlots(this::addSlot, inventory, 151 + lower, 165, 223);
    }

    @Override
    public ShipCargoMenuBridge cargoBridge() {
        return cargoBridge;
    }

    @Override
    public long observedCoreGeneration() {
        return viewer.level().isClientSide ? clientCoreGeneration : PlayerRiggingRules.coreGeneration(viewer);
    }

    @Override
    public int pollPendingLayoutAckRevision() {
        int rev = pendingLayoutAckRev;
        pendingLayoutAckRev = -1;
        return rev;
    }

    public List<ShipDefinition> visibleShips() { return visibleShips(browse.filter); }

    public List<ShipDefinition> visibleShips(ShipyardFilter filter) {
        return ShipDefinitions.ALL.stream().filter(ship -> browse.all || machine.permitted(ship.id()))
                .filter(filter::matches)
                .sorted(Comparator.comparingInt((ShipDefinition ship) -> ship.size().ordinal())
                        .thenComparingInt(ship -> ship.type().ordinal())).toList();
    }

    @Override protected ShipyardBrowseState loadBrowse(CompoundTag tag) { return ShipyardBrowseState.load(tag); }
    @Override public List<ShipDefinition> visible() { return visibleShips(); }
    @Override public ResourceLocation entryId(ShipDefinition ship) { return ship.id(); }
    @Override public String targetKey() { return "Ship"; }
    @Override public String translationPrefix() { return "gui.piranport.shipyard."; }
    @Override protected CustomPacketPayload syncPayload(CompoundTag data) { return new ManufacturingSyncPayload(containerId, data); }

    private int computeViewHash(ServerPlayer server) {
        return Objects.hash(cargoBridge.cargoViewActive(), cargoBridge.rowOffset(),
                cargoBridge.cargoCapacity(), cargoBridge.layoutRevision(), cargoBridge.isAwaitingLayoutAck(),
                PlayerRiggingRules.coreGeneration(server));
    }

    @Override
    protected boolean shouldForceSync(ServerPlayer server) {
        boolean reconciled = cargoBridge.reconcileServerCore();
        if (reconciled) {
            resetQuickCraft();
        }
        return reconciled || computeViewHash(server) != lastSyncedViewHash;
    }

    @Override
    protected CompoundTag buildSyncTag(ServerPlayer server) {
        if (cargoBridge.reconcileServerCore()) {
            resetQuickCraft();
        }
        lastSyncedViewHash = computeViewHash(server);
        CompoundTag data = super.buildSyncTag(server);
        CompoundTag view = new CompoundTag();
        view.putBoolean("CargoView", cargoBridge.cargoViewActive());
        view.putByte("CargoRow", (byte) cargoBridge.rowOffset());
        view.putInt("CargoCap", cargoBridge.cargoCapacity());
        view.putInt("LayoutRev", cargoBridge.layoutRevision());
        view.putBoolean("AwaitingAck", cargoBridge.isAwaitingLayoutAck());
        view.putLong("CoreGen", PlayerRiggingRules.coreGeneration(server));
        data.put(CARGO_VIEW_TAG, view);
        return data;
    }

    @Override
    public void receiveState(CompoundTag data) {
        super.receiveState(data);
        if (!data.contains(CARGO_VIEW_TAG, Tag.TAG_COMPOUND)) return;
        CompoundTag view = data.getCompound(CARGO_VIEW_TAG);
        long coreGen = view.getLong("CoreGen");
        int layoutRev = view.getInt("LayoutRev");
        cargoBridge.applyClientState(view.getBoolean("CargoView"), view.getByte("CargoRow"),
                view.getInt("CargoCap"), coreGen, layoutRev);
        clientCoreGeneration = coreGen;
        if (view.getBoolean("AwaitingAck")) {
            pendingLayoutAckRev = layoutRev;
        }
    }

    @Override
    protected void resetQuickCraft() {
        super.resetQuickCraft();
        clickGuard.resetDrag();
    }

    @Override
    public void handleAction(int action, CompoundTag data) {
        if (!stillValid(viewer) || viewer.level().isClientSide) return;
        if (action == ACTION_SET_CARGO_VIEW) {
            boolean changed = cargoBridge.setCargoViewActive(data.getBoolean("CargoView"));
            if (changed) resetQuickCraft();
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
            if (changed) sendAllDataToRemote();
            return;
        }
        if (action == ACTION_SET_CARGO_ROW) {
            boolean changed = cargoBridge.setRowOffset(data.getByte("Row"));
            if (changed) resetQuickCraft();
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
            if (changed) sendAllDataToRemote();
            return;
        }
        if (action == ACTION_ACK_LAYOUT) {
            if (cargoBridge.acknowledgeLayout(data.getInt("LayoutRev"))) {
                lastSyncedViewHash = Integer.MIN_VALUE;
                broadcastChanges();
            }
            return;
        }
        super.handleAction(action, data);
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (clickGuard.interceptClicked(
                this, cargoBridge, PLAYER_SLOTS_START, CARGO_SLOTS_START, CARGO_SLOTS_END,
                index, button, type, player,
                this::resetQuickCraft,
                () -> {
                    lastSyncedViewHash = Integer.MIN_VALUE;
                    broadcastChanges();
                },
                super::clicked,
                this::clicked)) {
            return;
        }
        super.clicked(index, button, type, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return ShipCargoClickGuard.canTakeItemForPickAll(cargoBridge, slot) && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return ShipCargoClickGuard.canDragTo(cargoBridge, slot) && super.canDragTo(slot);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!player.level().isClientSide && cargoBridge.isAwaitingLayoutAck()) return ItemStack.EMPTY;
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.isActive()) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) return ItemStack.EMPTY;

        // 从船坞机器槽（0..13）Shift-点击仅送往当前可见面板（背包或整座舰仓），严禁偷塞隐藏面板。
        if (index < MACHINE_SLOTS) {
            int count = Math.min(original.getCount(), machine.extractable(index));
            if (count == 0) return ItemStack.EMPTY;
            ItemStack moving = original.copyWithCount(count);
            if (cargoBridge.cargoViewActive()) {
                if (!(player instanceof ServerPlayer serverPlayer)) return ItemStack.EMPTY;
                ItemStack remaining = cargoBridge.insertIntoFullCargo(serverPlayer, moving);
                int moved = count - remaining.getCount();
                if (moved <= 0) return ItemStack.EMPTY;
                source.remove(moved);
                source.setChanged();
            } else {
                if (!moveItemStackTo(moving, PLAYER_SLOTS_START, PLAYER_SLOTS_END, true)) return ItemStack.EMPTY;
                source.remove(count - moving.getCount());
                source.setChanged();
            }
            source.onTake(player, original);
            return original;
        }

        // 从玩家背包或舰仓视口 Shift-点击进入船坞蓝图槽或 12 格材料缓存。
        boolean fromCargo = index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END;
        ItemStack remaining = original.copy();
        if (original.getItem() instanceof BlueprintItem) {
            remaining = machine.menuInventory().insertItem(ManufacturingBlockEntity.BLUEPRINT_SLOT, remaining, false);
        } else if (ManufacturingMaterials.accepts(original)) {
            for (int i = ManufacturingBlockEntity.CACHE_START; i < MACHINE_SLOTS && !remaining.isEmpty(); i++) {
                remaining = machine.menuInventory().insertItem(i, remaining, false);
            }
        } else if (!fromCargo) {
            if (index < PLAYER_SLOTS_START + 27) moveItemStackTo(remaining, PLAYER_SLOTS_START + 27, PLAYER_SLOTS_END, false);
            else moveItemStackTo(remaining, PLAYER_SLOTS_START, PLAYER_SLOTS_START + 27, false);
        }
        if (remaining.getCount() == original.getCount()) return ItemStack.EMPTY;
        source.set(remaining);
        source.setChanged();
        source.onTake(player, original);
        return original;
    }
}
