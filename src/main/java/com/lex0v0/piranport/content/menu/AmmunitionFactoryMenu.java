package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionMaterials;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.payload.AmmunitionFactorySyncPayload;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.Locale;
import java.util.Objects;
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
    private final ShipCargoClickGuard clickGuard = new ShipCargoClickGuard();
    private long sentRevision = Long.MIN_VALUE;
    private int lastSyncedViewHash = Integer.MIN_VALUE;
    private long clientCoreGeneration;
    private long syncedServerRevision = Long.MIN_VALUE;
    private boolean syncedServerHasJob;
    private int pendingLayoutAckRev = -1;
    private int pendingCommitSeq;
    private byte pendingCommitOutcome; // 0=none, 1=accepted, 2=rejected
    private int clientCommitSeq;
    private byte clientCommitOutcome;

    public record QuantityCommitResult(int seq, boolean accepted, boolean rejected) {}

    public AmmunitionFactoryMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer));
        var t = buffer.readNbt();
        if (t != null) browse = AmmunitionBrowseState.load(t);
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

    @Override
    public int pollPendingLayoutAckRevision() {
        int rev = pendingLayoutAckRev;
        pendingLayoutAckRev = -1;
        return rev;
    }

    public QuantityCommitResult pollQuantityCommitResult() {
        if (clientCommitOutcome == 0) return null;
        var res = new QuantityCommitResult(clientCommitSeq, clientCommitOutcome == 1, clientCommitOutcome == 2);
        clientCommitOutcome = 0;
        return res;
    }

    public long syncedServerRevision() {
        return viewer.level().isClientSide ? syncedServerRevision : factory.revision();
    }

    public boolean syncedServerHasJob() {
        return viewer.level().isClientSide ? syncedServerHasJob : factory.job() != null;
    }

    public void normalizeQuantity() {
        var r = factory.recipe(browse.selected.id());
        browse.quantity = r == null ? 0 : AmmunitionMaterials.normalize(browse.quantity, r.count(), factory.maximum(r));
    }

    private int computeViewHash(ServerPlayer server) {
        return Objects.hash(cargoBridge.cargoViewActive(), cargoBridge.rowOffset(),
                cargoBridge.cargoCapacity(), cargoBridge.layoutRevision(), cargoBridge.isAwaitingLayoutAck(),
                PlayerRiggingRules.coreGeneration(server), pendingCommitSeq, pendingCommitOutcome);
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
        if (action == ACTION_ACK_LAYOUT) {
            if (cargoBridge.acknowledgeLayout(data.getInt("LayoutRev"))) {
                lastSyncedViewHash = Integer.MIN_VALUE;
                broadcastChanges();
            }
            return;
        }
        if (action == 0) {
            boolean commit = data.getBoolean("CommitQuantity");
            int commitSeq = data.getInt("CommitSeq");
            boolean hasExpectedRev = data.contains("ExpectedRevision", Tag.TAG_LONG);
            long expectedRev = hasExpectedRev ? data.getLong("ExpectedRevision") : Long.MIN_VALUE;
            boolean hasExpectedJob = data.contains("ExpectedHasJob", Tag.TAG_BYTE);
            boolean expectedHasJob = hasExpectedJob && data.getBoolean("ExpectedHasJob");
            AmmunitionBrowseState incoming = AmmunitionBrowseState.load(data);
            if (commit) {
                var r = factory.recipe(incoming.selected.id());
                int normalized = r == null ? 0 : AmmunitionMaterials.normalize(incoming.quantity, r.count(), factory.maximum(r));
                boolean serverHasJob = factory.job() != null;
                boolean revStale = hasExpectedRev && expectedRev != Long.MIN_VALUE && expectedRev != factory.revision();
                boolean jobChanged = hasExpectedJob && expectedHasJob != serverHasJob;
                if ((revStale && (normalized != incoming.quantity || serverHasJob)) || (jobChanged && serverHasJob)) {
                    pendingCommitSeq = commitSeq;
                    pendingCommitOutcome = 2;
                } else {
                    browse = incoming;
                    browse.quantity = normalized;
                    pendingCommitSeq = commitSeq;
                    pendingCommitOutcome = 1;
                }
            } else {
                // 非数量提交动作（如切换单次/总需求显示开关）只更新显示字段，绝不绕过数量校验覆写服务端数量草稿。
                browse.total = incoming.total;
            }
        } else if (viewer.isSpectator()) {
            return;
        } else if (action == 1) {
            // 点击「开始」将数量版本校验与开工合为单一原子事务，杜绝同一次点击既标红拒绝又扣料开工。
            var target = ResourceLocation.tryParse(data.getString("Target"));
            int requested = data.getInt("Quantity");
            int commitSeq = data.getInt("CommitSeq");
            boolean hasExpectedRev = data.contains("ExpectedRevision", Tag.TAG_LONG);
            long expectedRev = hasExpectedRev ? data.getLong("ExpectedRevision") : Long.MIN_VALUE;
            boolean hasExpectedJob = data.contains("ExpectedHasJob", Tag.TAG_BYTE);
            boolean expectedHasJob = hasExpectedJob && data.getBoolean("ExpectedHasJob");
            boolean serverHasJob = factory.job() != null;
            var r = target != null ? factory.recipe(target) : null;
            int normalized = r == null ? 0 : AmmunitionMaterials.normalize(requested, r.count(), factory.maximum(r));
            boolean revStale = hasExpectedRev && expectedRev != Long.MIN_VALUE && expectedRev != factory.revision();
            boolean jobChanged = hasExpectedJob && expectedHasJob != serverHasJob;
            if ((revStale && (normalized != requested || serverHasJob)) || (jobChanged && serverHasJob)) {
                pendingCommitSeq = commitSeq;
                pendingCommitOutcome = 2;
            } else {
                var result = factory.start(target, requested);
                if (result == AmmunitionFactoryBlockEntity.StartResult.STARTED) {
                    browse.quantity = factory.job().totalPieces();
                    pendingCommitSeq = commitSeq;
                    pendingCommitOutcome = 1;
                } else {
                    viewer.displayClientMessage(Component.translatable("gui.piranport.ammunition_factory.result." + result.name().toLowerCase(Locale.ROOT)), true);
                }
                ModLog.machine(ModLog.Event.ACTION, factory, "action", "start", "target", target, "result", result);
            }
        } else if (action == 2 && data.hasUUID("Job")) {
            factory.interrupt(data.getUUID("Job"));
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
        int viewHash = computeViewHash(p);
        boolean forceView = reconciled || viewHash != lastSyncedViewHash || pendingCommitOutcome != 0;
        if (forceView || sentRevision == Long.MIN_VALUE || (factory.revision() != sentRevision && viewer.tickCount % 5 == 0)) {
            CompoundTag stateTag = factory.saveWithoutMetadata(viewer.registryAccess());
            CompoundTag view = new CompoundTag();
            view.putBoolean("CargoView", cargoBridge.cargoViewActive());
            view.putByte("CargoRow", (byte) cargoBridge.rowOffset());
            view.putInt("CargoCap", cargoBridge.cargoCapacity());
            view.putInt("LayoutRev", cargoBridge.layoutRevision());
            view.putBoolean("AwaitingAck", cargoBridge.isAwaitingLayoutAck());
            view.putLong("CoreGen", PlayerRiggingRules.coreGeneration(p));
            view.putLong("ServerRevision", factory.revision());
            view.putBoolean("ServerHasJob", factory.job() != null);
            boolean clearedCommit = false;
            if (pendingCommitOutcome != 0) {
                view.putInt("CommitSeq", pendingCommitSeq);
                view.putByte("CommitOutcome", pendingCommitOutcome);
                pendingCommitOutcome = 0;
                clearedCommit = true;
            }
            stateTag.put(CARGO_VIEW_TAG, view);
            if (p.connection != null && p.connection.hasChannel(AmmunitionFactorySyncPayload.TYPE)) {
                PacketDistributor.sendToPlayer(p, new AmmunitionFactorySyncPayload(containerId, stateTag, browse.save()));
            }
            sentRevision = factory.revision();
            lastSyncedViewHash = clearedCommit ? computeViewHash(p) : viewHash;
        }
    }

    public void receiveState(CompoundTag state, CompoundTag browser) {
        if (!viewer.level().isClientSide) return;
        if (state.contains(CARGO_VIEW_TAG, Tag.TAG_COMPOUND)) {
            CompoundTag view = state.getCompound(CARGO_VIEW_TAG);
            long coreGen = view.getLong("CoreGen");
            int layoutRev = view.getInt("LayoutRev");
            cargoBridge.applyClientState(view.getBoolean("CargoView"), view.getByte("CargoRow"),
                    view.getInt("CargoCap"), coreGen, layoutRev);
            clientCoreGeneration = coreGen;
            if (view.contains("ServerRevision", Tag.TAG_LONG)) {
                syncedServerRevision = view.getLong("ServerRevision");
            }
            syncedServerHasJob = view.getBoolean("ServerHasJob");
            if (view.getBoolean("AwaitingAck")) {
                pendingLayoutAckRev = layoutRev;
            }
            if (view.contains("CommitOutcome", Tag.TAG_BYTE)) {
                clientCommitSeq = view.getInt("CommitSeq");
                clientCommitOutcome = view.getByte("CommitOutcome");
            }
        }
        factory.loadWithComponents(state, viewer.registryAccess());
        browse = AmmunitionBrowseState.load(browser);
    }

    // 严禁在 stillValid 中放 layoutRevision 校验（每 tick 轮询返回 false 会导致高延迟切行直接踢关菜单）。
    @Override
    public boolean stillValid(Player p) {
        return !factory.isRemoved()
                && p.level().getBlockEntity(factory.getBlockPos()) == factory
                && p.distanceToSqr(factory.getBlockPos().getCenter()) <= 64;
    }

    @Override
    public void removed(Player p) {
        if (!p.level().isClientSide) factory.remember(browse);
        super.removed(p);
    }

    @Override
    protected void resetQuickCraft() {
        super.resetQuickCraft();
        clickGuard.resetDrag();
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
    public ItemStack quickMoveStack(Player p, int index) {
        if (!p.level().isClientSide && cargoBridge.isAwaitingLayoutAck()) return ItemStack.EMPTY;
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
