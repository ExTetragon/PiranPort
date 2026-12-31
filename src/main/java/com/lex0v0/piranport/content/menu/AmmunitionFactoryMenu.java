package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionMaterials;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.network.payload.AmmunitionFactorySyncPayload;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

// 弹药生产线菜单：保持独立 AbstractContainerMenu 继承，以组合方式复用共享舰仓桥接与高延迟 clicked() 事务门禁。
public final class AmmunitionFactoryMenu extends AbstractContainerMenu implements CargoBridgeHost {
    public static final int MACHINE_SLOTS = 16;
    public static final int PLAYER_SLOTS_START = MACHINE_SLOTS;
    public static final int PLAYER_SLOTS_END = PLAYER_SLOTS_START + 36;
    public static final int CARGO_SLOTS_START = PLAYER_SLOTS_END;
    public static final int CARGO_SLOTS_END = CARGO_SLOTS_START + ShipCargoMenuBridge.VIEWPORT_SLOTS;
    // 绘制与点击共用坐标；提示下方四段留白均为4像素。
    public static final int INPUT_Y = 44, ARROW_Y = 84, OUTPUT_Y = 108;
    private static final String CARGO_VIEW_TAG = "PiranCargoView";

    public final AmmunitionFactoryBlockEntity factory;
    public AmmunitionBrowseState browse;
    private final Player viewer;
    private final ShipCargoMenuBridge cargoBridge;
    private long sentRevision = Long.MIN_VALUE;
    private int lastSyncedViewHash = Integer.MIN_VALUE;
    private long clientCoreGeneration;
    private boolean clientHarborOnline;
    private int[] clientItemNodeIds = new int[0];

    public AmmunitionFactoryMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer));
        var t = RecordStreamCodec.readBoundedNbt(buffer, RecordStreamCodec.S2C_MAX_NBT_BYTES);
        if (!t.isEmpty()) browse = AmmunitionBrowseState.load(t);
        normalizeQuantity();
    }

    private static AmmunitionFactoryBlockEntity clientEntity(Inventory inventory, RegistryFriendlyByteBuf buffer) {
        if (inventory.player.level().getBlockEntity(buffer.readBlockPos()) instanceof AmmunitionFactoryBlockEntity f) return f;
        throw new IllegalStateException("Missing ammunition factory");
    }

    public AmmunitionFactoryMenu(int id, Inventory inventory, AmmunitionFactoryBlockEntity factory) {
        super(ModMenus.AMMUNITION_FACTORY.get(), id);
        this.factory = factory;
        this.viewer = inventory.player;
        this.browse = factory.remembered();
        this.cargoBridge = new ShipCargoMenuBridge(viewer);
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 4; col++) {
                addSlot(new SlotItemHandler(factory.menuInventory(), row * 4 + col, 261 + col * 18, INPUT_Y + 1 + row * 18));
            }
        }
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 4; col++) {
                addSlot(new SlotItemHandler(factory.menuInventory(), 8 + row * 4 + col, 261 + col * 18, OUTPUT_Y + 1 + row * 18));
            }
        }
        this.cargoBridge.addPlayerAndCargoSlots(this::addSlot, inventory, 94, 171, 229);
        normalizeQuantity();
    }

    @Override
    public ShipCargoMenuBridge cargoBridge() {
        return cargoBridge;
    }

    @Override
    public long observedCoreGeneration() {
        return viewer.level().isClientSide ? clientCoreGeneration : PlayerRiggingRules.coreGeneration(viewer);
    }

    public boolean clientHarborOnline() { return clientHarborOnline; }
    public int[] clientItemNodeIds() { return clientItemNodeIds; }

    public void normalizeQuantity() {
        var r = factory.recipe(browse.selected.id());
        browse.quantity = r == null ? 0 : AmmunitionMaterials.normalize(browse.quantity, r.count(), factory.maximum(r));
    }

    void selectFilledRecipe(AmmunitionFactoryRecipe recipe) {
        browse.selected = recipe.ammunition();
        browse.quantity = recipe.count();
        sentRevision = Long.MIN_VALUE;
    }

    public void handleAction(int action, CompoundTag data) {
        if (viewer.level().isClientSide || !stillValid(viewer)) return;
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
        if (action == 0) {
            browse = AmmunitionBrowseState.load(data);
            normalizeQuantity();
        } else if (viewer.isSpectator()) {
            return;
        } else if (action == 1) {
            if (factory.autoMode() != AmmunitionFactoryBlockEntity.AutoMode.MANUAL) {
                return;
            }
            var target = ResourceLocation.tryParse(data.getString("Target"));
            int requested = data.getInt("Quantity");
            var result = factory.start(target, requested, viewer);
            if (result == AmmunitionFactoryBlockEntity.StartResult.STARTED) {
                browse.quantity = factory.job().totalPieces();
            } else {
                viewer.displayClientMessage(Component.translatable("gui.piranport.ammunition_factory.result." + result.name().toLowerCase(Locale.ROOT)), true);
            }
            ModLog.machine(ModLog.Event.ACTION, factory, "action", "start", "target", target, "result", result);
        } else if (action == 2 && data.hasUUID("Job")) {
            factory.interrupt(data.getUUID("Job"));
        } else if (action == 3) {
            var modes = AmmunitionFactoryBlockEntity.AutoMode.values();
            int ord = Math.clamp(data.getInt("Mode"), 0, modes.length - 1);
            factory.setAutoMode(modes[ord], browse.selected.id());
        } else if (action == 4 && viewer instanceof ServerPlayer sp) {
            int target = data.getInt("Target");
            if (target == AmmunitionFactoryBlockEntity.WIRELESS_LOCAL || target == AmmunitionFactoryBlockEntity.WIRELESS_AUTO_DESK) {
                factory.setWirelessTarget(target);
            } else if (target > 0) {
                var rec = com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.activeCoveringHarbor(
                        sp.serverLevel(), factory.boundHarborId(), factory.getBlockPos());
                if (rec != null) {
                    var node = com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.findNode(
                            com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.get(sp.serverLevel()),
                            rec.harborId(), target);
                    if (node != null && node.kind() != com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind.FLUID) {
                        factory.setWirelessTarget(target);
                    }
                }
            }
        }
        sentRevision = Long.MIN_VALUE;
        lastSyncedViewHash = Integer.MIN_VALUE;
        broadcastChanges();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer p)) return;
        boolean reconciled = cargoBridge.reconcileServerCore();
        if (reconciled) {
            resetQuickCraft();
        }
        int viewHash = cargoBridge.viewHash(p);
        boolean forceView = reconciled || viewHash != lastSyncedViewHash;
        if (forceView || sentRevision == Long.MIN_VALUE || (factory.revision() != sentRevision && viewer.tickCount % 5 == 0)) {
            CompoundTag stateTag = factory.saveWithoutMetadata(viewer.registryAccess());
            CompoundTag view = new CompoundTag();
            view.putBoolean("CargoView", cargoBridge.cargoViewActive());
            view.putByte("CargoRow", (byte) cargoBridge.rowOffset());
            view.putInt("CargoCap", cargoBridge.cargoCapacity());
            view.putLong("CoreGen", PlayerRiggingRules.coreGeneration(p));
            var hRec = com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.activeCoveringHarbor(
                    p.serverLevel(), factory.boundHarborId(), factory.getBlockPos());
            view.putBoolean("HarborOnline", hRec != null);
            if (hRec != null) {
                int[] ids = com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.get(p.serverLevel())
                        .nodes(hRec.harborId()).stream()
                        .filter(n -> n.kind() != com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind.FLUID)
                        .mapToInt(com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.BoundContainerNode::nodeId)
                        .toArray();
                view.putIntArray("ItemNodeIds", ids);
            }
            stateTag.put(CARGO_VIEW_TAG, view);
            if (p.connection != null && p.connection.hasChannel(AmmunitionFactorySyncPayload.TYPE)) {
                PacketDistributor.sendToPlayer(p, new AmmunitionFactorySyncPayload(containerId, stateTag, browse.save()));
            }
            sentRevision = factory.revision();
            lastSyncedViewHash = viewHash;
        }
    }

    public void receiveState(CompoundTag state, CompoundTag browser) {
        if (!viewer.level().isClientSide) return;
        if (state.contains(CARGO_VIEW_TAG, Tag.TAG_COMPOUND)) {
            CompoundTag view = state.getCompound(CARGO_VIEW_TAG);
            long coreGen = view.getLong("CoreGen");
            cargoBridge.applyClientState(view.getBoolean("CargoView"), view.getByte("CargoRow"),
                    view.getInt("CargoCap"), coreGen);
            clientCoreGeneration = coreGen;
            clientHarborOnline = view.getBoolean("HarborOnline");
            clientItemNodeIds = view.getIntArray("ItemNodeIds");
        }
        factory.loadWithComponents(state, viewer.registryAccess());
        browse = AmmunitionBrowseState.load(browser);
    }

    // 严禁在 stillValid 中放 layoutRevision 校验（每 tick 轮询返回 false 会导致高延迟切行直接踢关菜单）。
    @Override
    public boolean stillValid(Player p) {
        return AbstractBlockEntityMenu.isBlockEntityStillValid(factory, p, false);
    }

    @Override
    public void removed(Player p) {
        if (!p.level().isClientSide) factory.remember(browse);
        super.removed(p);
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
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

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.isActive()) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) return ItemStack.EMPTY;

        // 1. 从原料/产物槽（0..15）Shift-点击：仅送往当前可见面板（背包或整座舰仓），绝不串入隐藏面板。
        if (index < MACHINE_SLOTS) {
            ItemStack moving = original.copy();
            if (cargoBridge.cargoViewActive()) {
                if (!(p instanceof ServerPlayer serverPlayer)) return ItemStack.EMPTY;
                ItemStack remaining = cargoBridge.insertIntoFullCargo(serverPlayer, moving);
                int moved = original.getCount() - remaining.getCount();
                if (moved <= 0) return ItemStack.EMPTY;
                source.remove(moved);
                source.setChanged();
            } else {
                if (!moveItemStackTo(moving, PLAYER_SLOTS_START, PLAYER_SLOTS_END, true)) return ItemStack.EMPTY;
                source.remove(original.getCount() - moving.getCount());
                source.setChanged();
            }
            source.onTake(p, original);
            return original;
        }

        // 2. 从玩家背包（16..51）或舰仓视口（52..87）Shift-点击：仅送入 8 格原料槽（0..7），严禁插入产物槽（8..15）。
        boolean fromCargo = index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END;
        ItemStack remaining = original.copy();
        if (AmmunitionMaterials.accepts(remaining)) {
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < 8 && !remaining.isEmpty(); i++) {
                    boolean empty = factory.stack(i).isEmpty();
                    if ((pass == 0 && empty) || (pass == 1 && !empty)) continue;
                    remaining = factory.insert(i, remaining, false);
                }
            }
        } else if (!fromCargo) {
            if (index < PLAYER_SLOTS_START + 27) moveItemStackTo(remaining, PLAYER_SLOTS_START + 27, PLAYER_SLOTS_END, false);
            else moveItemStackTo(remaining, PLAYER_SLOTS_START, PLAYER_SLOTS_START + 27, false);
        }
        if (remaining.getCount() == original.getCount()) return ItemStack.EMPTY;
        source.set(remaining);
        source.setChanged();
        source.onTake(p, original);
        return original;
    }
}
