package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBrowseState;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.util.ModLog;
import java.util.List;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

// 军工设施共享菜单基类（船坞 / 开发工厂）：统一机器槽位、共享底部「物品栏｜舰仓」桥接、高延迟点击门禁与单次对齐同步。
public abstract class ManufacturingMenu<M extends ManufacturingBlockEntity<?, B>, B extends ManufacturingBrowseState<?>, E>
        extends AbstractContainerMenu implements CargoBridgeHost {
    public static final int MACHINE_SLOTS = ManufacturingBlockEntity.TOTAL_SLOTS;
    public static final int PLAYER_SLOTS_START = MACHINE_SLOTS;
    public static final int PLAYER_SLOTS_END = PLAYER_SLOTS_START + 36;
    public static final int CARGO_SLOTS_START = PLAYER_SLOTS_END;
    public static final int CARGO_SLOTS_END = CARGO_SLOTS_START + ShipCargoMenuBridge.VIEWPORT_SLOTS;

    public final M machine;
    public B browse;
    protected final Player viewer;
    protected ShipCargoMenuBridge cargoBridge;
    protected long sentRevision = Long.MIN_VALUE;
    protected int lastSyncedViewHash = Integer.MIN_VALUE;
    protected long clientCoreGeneration;

    // 两台设施仅在水平偏移、条目来源和网络载荷上不同，槽位相对布局保持一致。
    protected ManufacturingMenu(MenuType<?> type, int id, Inventory inventory, M machine, int offsetX) {
        super(type, id);
        this.machine = machine;
        this.viewer = inventory.player;
        this.browse = machine.remembered();
        for (int slot = 0; slot < ManufacturingBlockEntity.CACHE_START; slot++) {
            final int index = slot;
            addSlot(new SlotItemHandler(machine.menuInventory(), slot, offsetX + (slot == ManufacturingBlockEntity.BLUEPRINT_SLOT ? 213 : 323), 123) {
                @Override public boolean isActive() { return isBuildTabActive(); }
                @Override public boolean mayPickup(Player player) { return isBuildTabActive() && (index == ManufacturingBlockEntity.BLUEPRINT_SLOT && machine.job() != null || super.mayPickup(player)); }
                @Override public void onTake(Player player, ItemStack stack) {
                    super.onTake(player, stack);
                    if (index == ManufacturingBlockEntity.OUTPUT_SLOT && player instanceof ServerPlayer sp) {
                        machine.onOutputTaken(sp, stack);
                    }
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 4; col++)
            addSlot(new SlotItemHandler(machine.menuInventory(), ManufacturingBlockEntity.CACHE_START + row * 4 + col, 55 + offsetX / 2 + col * 18, 165 + row * 18));
        addPlayerInventorySlots(inventory, offsetX);
    }

    protected boolean isBuildTabActive() { return true; }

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

    protected static <T> T clientEntity(Inventory inventory, RegistryFriendlyByteBuf buffer, Class<T> type) {
        var entity = inventory.player.level().getBlockEntity(buffer.readBlockPos());
        if (!type.isInstance(entity)) throw new IllegalStateException("Missing " + type.getSimpleName() + " at menu position");
        return type.cast(entity);
    }

    protected final void readClientBrowse(RegistryFriendlyByteBuf buffer) {
        CompoundTag state = RecordStreamCodec.readBoundedNbt(buffer, RecordStreamCodec.S2C_MAX_NBT_BYTES);
        if (!state.isEmpty()) browse = loadBrowse(state);
        normalizeBrowse();
    }

    protected abstract B loadBrowse(CompoundTag tag);
    public abstract List<E> visible();
    protected abstract void revealTarget(ResourceLocation target);
    public abstract ResourceLocation entryId(E entry);
    // 开工意图中的目标字段名与提示文案前缀，保持两台设施原有网络格式和翻译键。
    public abstract String targetKey();
    public abstract String translationPrefix();
    protected abstract CustomPacketPayload syncPayload(CompoundTag data);

    public void normalizeBrowse() {
        List<E> entries = visible();
        if (entries.stream().noneMatch(entry -> entryId(entry).equals(browse.selected))) browse.selected = null;
        browse.scroll = Math.clamp(browse.scroll, 0, Math.max(0, entries.size() - 4));
    }

    // 只在备料成功后回传当前窗口的选择，常规机器同步不覆盖玩家刚修改的筛选。
    private boolean syncFilledRecipe;

    void selectFilledRecipe(ResourceLocation target) {
        revealTarget(target);
        var entries = visible();
        browse.selected = target;
        for (int i = 0; i < entries.size(); i++) {
            if (entryId(entries.get(i)).equals(target)) {
                browse.scroll = Math.clamp(browse.scroll, Math.max(0, i - 3), Math.min(i, Math.max(0, entries.size() - 4)));
                break;
            }
        }
        syncFilledRecipe = true;
    }

    protected boolean handleCargoBridgeAction(int action, CompoundTag data) {
        if (action == ACTION_SET_CARGO_VIEW) {
            boolean changed = cargoBridge.setCargoViewActive(data.getBoolean("CargoView"));
            if (changed) resetQuickCraft();
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
            if (changed) sendAllDataToRemote();
            return true;
        }
        if (action == ACTION_SET_CARGO_ROW) {
            boolean changed = cargoBridge.setRowOffset(data.getByte("Row"));
            if (changed) resetQuickCraft();
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
            if (changed) sendAllDataToRemote();
            return true;
        }
        return false;
    }

    public final void handleAction(int action, CompoundTag data) {
        if (viewer.level().isClientSide || !stillValid(viewer)) return;
        handleValidAction(action, data);
    }

    protected void handleValidAction(int action, CompoundTag data) {
        if (handleCargoBridgeAction(action, data)) return;
        if (action == 0) { browse = loadBrowse(data); normalizeBrowse(); }
        else if (viewer.isSpectator()) return;
        else if (action == 1) {
            ResourceLocation target = ResourceLocation.tryParse(data.getString(targetKey()));
            var result = machine.start(target, viewer);
            ModLog.machine(ModLog.Event.ACTION, machine, "action", "start", "target", target, "result", result);
            if (result == ManufacturingBlockEntity.StartResult.STARTED && viewer instanceof ServerPlayer sp) {
                com.lex0v0.piranport.event.NpcGameEvents.recordManufacturingAction(sp);
            } else if (result != ManufacturingBlockEntity.StartResult.STARTED)
                viewer.displayClientMessage(Component.translatable(translationPrefix() + "result." + result.name().toLowerCase(Locale.ROOT)), true);
        } else if (action == 2 && data.hasUUID("Job")) {
            boolean cancelled = machine.cancel(data.getUUID("Job"), viewer);
            ModLog.machine(ModLog.Event.ACTION, machine, "action", "cancel", "job", data.getUUID("Job"), "accepted", cancelled);
        } else if (action == 3) {
            var result = machine.transferContainer(getCarried(), data.getBoolean("Inject"), viewer, data.getBoolean("FillAll"));
            if (result.isSuccess()) setCarried(result.getResult());
            ModLog.machine(ModLog.Event.ACTION, machine, "action", "fluid_container", "accepted", result.isSuccess());
        }
        sentRevision = Long.MIN_VALUE;
        broadcastChanges();
    }

    protected int computeViewHash(ServerPlayer server) {
        return cargoBridge.viewHash(server);
    }

    protected boolean hasExtraDirtyState(ServerPlayer server) {
        return false;
    }

    protected CompoundTag buildSyncTag(ServerPlayer server) {
        return machine.saveWithoutMetadata(server.registryAccess());
    }

    protected final void writeBaseCargoViewFields(CompoundTag view, ServerPlayer server) {
        view.putBoolean("CargoView", cargoBridge.cargoViewActive());
        view.putByte("CargoRow", (byte) cargoBridge.rowOffset());
        view.putInt("CargoCap", cargoBridge.cargoCapacity());
        view.putLong("CoreGen", PlayerRiggingRules.coreGeneration(server));
    }

    protected final void applyBaseCargoViewFields(CompoundTag view) {
        long coreGen = view.getLong("CoreGen");
        cargoBridge.applyClientState(view.getBoolean("CargoView"), view.getByte("CargoRow"),
                view.getInt("CargoCap"), coreGen);
        clientCoreGeneration = coreGen;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer server)) return;
        boolean reconciled = cargoBridge.reconcileServerCore();
        if (reconciled) {
            resetQuickCraft();
        }
        int viewHash = computeViewHash(server);
        boolean forceSync = reconciled || viewHash != lastSyncedViewHash || hasExtraDirtyState(server);
        if (syncFilledRecipe || sentRevision == Long.MIN_VALUE
                || forceSync
                || (machine.revision() != sentRevision && viewer.tickCount % 5 == 0)) {
            lastSyncedViewHash = viewHash;
            var data = buildSyncTag(server);
            if (syncFilledRecipe) {
                data.put("FilledRecipeView", browse.save());
                syncFilledRecipe = false;
            }
            CustomPacketPayload payload = syncPayload(data);
            if (server.connection != null && server.connection.hasChannel(payload.type())) {
                PacketDistributor.sendToPlayer(server, payload);
            }
            sentRevision = machine.revision();
        }
    }

    public void receiveState(CompoundTag data) {
        machine.loadWithComponents(data, viewer.registryAccess());
        if (data.contains("FilledRecipeView")) browse = loadBrowse(data.getCompound("FilledRecipeView"));
        normalizeBrowse();
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractBlockEntityMenu.isBlockEntityStillValid(machine, player, false);
    }

    @Override
    public void removed(Player player) {
        if (!player.level().isClientSide) { normalizeBrowse(); machine.remember(browse); }
        super.removed(player);
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (index == ManufacturingBlockEntity.BLUEPRINT_SLOT && machine.job() != null && type == ClickType.SWAP) return;
        if (!player.level().isClientSide && cargoBridge.reconcileServerCore()) {
            resetQuickCraft();
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
            sendAllDataToRemote();
            if (index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END) return;
        }
        if (index >= 0 && index < slots.size() && !slots.get(index).isActive()) return;
        if (ShipCargoMenuBridge.tryHandleBundleRightClick(this, index, button, type, player)) return;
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

    protected final boolean moveToVisibleBottomPanel(Player player, Slot source, ItemStack original, int count) {
        ItemStack moving = original.copyWithCount(count);
        if (cargoBridge.cargoViewActive()) {
            if (!(player instanceof ServerPlayer serverPlayer)) return false;
            ItemStack remaining = cargoBridge.insertIntoFullCargo(serverPlayer, moving);
            int moved = count - remaining.getCount();
            if (moved <= 0) return false;
            source.remove(moved);
            source.setChanged();
        } else {
            if (!moveItemStackTo(moving, PLAYER_SLOTS_START, PLAYER_SLOTS_END, true)) return false;
            source.remove(count - moving.getCount());
            source.setChanged();
        }
        source.onTake(player, original);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.isActive()) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) return ItemStack.EMPTY;
        if (index < MACHINE_SLOTS) {
            int count = Math.min(original.getCount(), machine.extractable(index));
            if (count == 0) return ItemStack.EMPTY;
            return moveToVisibleBottomPanel(player, source, original, count) ? original : ItemStack.EMPTY;
        }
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
