package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
import com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.AdmiraltyTerminalItem;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModMenus;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 港区五大设施（提督府/商店/工程局/餐厅/学院）统一容器：保留 5 个独立 MenuType 映射各自 Screen，统一零强载远程校验、本地提督府跳转距离绑定与底部居中「物品栏｜舰舱」切换。
public class AbstractHarborFacilityMenu extends AbstractContainerMenu implements CargoBridgeHost {
    public static final int GUI_WIDTH = 384;
    public static final int GUI_HEIGHT = 236;
    public static final int INV_X = 163;
    public static final int INV_Y = 152;
    public static final int HOTBAR_Y = 210;
    public static final int PLAYER_SLOTS_END = 36;
    public static final int CARGO_SLOTS_START = PLAYER_SLOTS_END;
    public static final int CARGO_SLOTS_END = CARGO_SLOTS_START + ShipCargoMenuBridge.VIEWPORT_SLOTS;
    public static final int BUTTON_TOGGLE_NPC_VISIBLE = 120;

    protected final HarborFacilityType facilityType;
    protected final BlockPos anchorPos;
    protected final @Nullable BlockPos admiraltyPos;
    protected final boolean remoteMode;
    protected final Player viewer;
    private final ShipCargoMenuBridge cargoBridge;
    private boolean clientCargoView;
    private int clientCargoRow;
    private int clientCargoCapacity;
    private long clientCargoGen;
    private boolean clientNpcVisible = true;
    private boolean clientLocalAnchorLoaded = false;
    private final ContainerData cargoSyncData = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> cargoBridge.cargoViewActive() ? 1 : 0;
                case 1 -> cargoBridge.rowOffset();
                case 2 -> cargoBridge.cargoCapacity();
                case 3 -> (int) (cargoBridge.observedCoreGeneration() & 0xFFFFL);
                case 4 -> {
                    AbstractPortNpcAnchorBlockEntity be = resolveLoadedLocalAnchor();
                    yield be == null || be.isNpcVisible() ? 1 : 0;
                }
                case 5 -> resolveLoadedLocalAnchor() != null ? 1 : 0;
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
                case 4 -> {
                    clientNpcVisible = value != 0;
                    return;
                }
                case 5 -> {
                    clientLocalAnchorLoaded = value != 0;
                    return;
                }
                default -> { return; }
            }
            cargoBridge.applyClientState(clientCargoView, clientCargoRow, clientCargoCapacity, clientCargoGen);
        }

        @Override
        public int getCount() {
            return 6;
        }
    };

    private int lastSyncedCooldownSec = -1;
    private boolean lastSyncedAlive = false;
    private @Nullable UUID lastSyncedNpcUuid = null;
    private @Nullable ResourceLocation lastSyncedSecretary = null;
    private @Nullable String lastSyncedCuisine = null;
    private int lastSyncedFacilitiesMask = -1;
    private int lastSyncedHarborLevel = -1;
    private int lastSyncedActiveRadius = -1;
    private @Nullable String lastSyncedHarborName = null;
    private int lastSyncedCanteenPoints = -1;
    private int lastSyncedCanteenXp = -1;
    private int lastSyncedCanteensHash = 0;
    private boolean lastSyncedRemoteCanteenLoaded = false;
    private boolean lastSyncedChunkLoadingEnabled = false;
    private boolean lastSyncedHarborLoaded = false;
    private boolean lastSyncedServerChunkLoadingAllowed = true;
    private int lastSyncedEquippedRefitCount = -1;
    private int lastSyncedDrillCoreAmmoCount;
    private int lastSyncedChunkLoadingReplacements;
    private Map<ResourceLocation, Integer> lastSyncedCargoCounts = Map.of();
    private int selectedCanteenIndex = 0;
    private @Nullable BlockPos selectedCanteenPos = null;
    private boolean jamNoticeSent = false;

    protected record OpenData(BlockPos anchorPos, @Nullable BlockPos admiraltyPos, boolean remoteMode) {}

    protected static OpenData readOpenData(FriendlyByteBuf buf) {
        BlockPos anchor = buf.readBlockPos();
        boolean hasAdm = buf.readBoolean();
        BlockPos adm = hasAdm ? buf.readBlockPos() : null;
        boolean remote = buf.readBoolean();
        return new OpenData(anchor, adm, remote);
    }

    public static void writeOpenData(
            FriendlyByteBuf buf, BlockPos anchorPos, @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        buf.writeBlockPos(anchorPos);
        buf.writeBoolean(admiraltyPos != null);
        if (admiraltyPos != null) {
            buf.writeBlockPos(admiraltyPos);
        }
        buf.writeBoolean(remoteMode);
    }

    public static MenuType<AbstractHarborFacilityMenu> menuTypeFor(HarborFacilityType type) {
        return switch (type) {
            case ADMIRALTY -> ModMenus.ADMIRALTY.get();
            case SHOP -> ModMenus.HARBOR_SHOP.get();
            case ENGINEERING -> ModMenus.ENGINEERING_BUREAU.get();
            case CANTEEN -> ModMenus.HARBOR_CANTEEN.get();
            case ACADEMY -> ModMenus.HARBOR_ACADEMY.get();
        };
    }

    public static AbstractHarborFacilityMenu create(
            HarborFacilityType facilityType, int containerId, Inventory playerInventory,
            BlockPos anchorPos, @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        return new AbstractHarborFacilityMenu(
                menuTypeFor(facilityType), containerId, playerInventory, facilityType, anchorPos, admiraltyPos, remoteMode);
    }

    public static AbstractHarborFacilityMenu fromNetwork(
            HarborFacilityType facilityType, int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        OpenData data = readOpenData(extraData);
        return create(facilityType, containerId, playerInventory, data.anchorPos(), data.admiraltyPos(), data.remoteMode());
    }

    public AbstractHarborFacilityMenu(
            MenuType<?> menuType,
            int containerId,
            Inventory playerInventory,
            HarborFacilityType facilityType,
            BlockPos anchorPos,
            @Nullable BlockPos admiraltyPos,
            boolean remoteMode) {
        super(menuType, containerId);
        this.facilityType = facilityType;
        this.anchorPos = anchorPos.immutable();
        this.admiraltyPos = admiraltyPos == null ? null : admiraltyPos.immutable();
        this.remoteMode = remoteMode;
        this.viewer = playerInventory.player;
        this.cargoBridge = new ShipCargoMenuBridge(this.viewer);
        if (hasInventorySlots()) {
            this.cargoBridge.addPlayerAndCargoSlots(this::addSlot, playerInventory, INV_X, INV_Y, HOTBAR_Y);
        }
        addDataSlots(this.cargoSyncData);
        if (this.viewer instanceof ServerPlayer sp) {
            this.lastSyncedCargoCounts = PlayerRiggingRules.snapshotCargoItemCounts(sp);
        }
    }

    public void markHubStateSynced(com.lex0v0.piranport.rigging.npc.HarborHubSnapshot hub) {
        if (hub == null) return;
        this.lastSyncedCargoCounts = hub.cargoItemCounts();
        this.lastSyncedChunkLoadingEnabled = hub.chunkLoadingEnabled();
        this.lastSyncedHarborLoaded = hub.harborLoaded();
        this.lastSyncedServerChunkLoadingAllowed = hub.serverChunkLoadingAllowed();
        this.lastSyncedEquippedRefitCount = hub.equippedRefitCount();
        this.lastSyncedDrillCoreAmmoCount = hub.drillCoreAmmoCount();
        this.lastSyncedChunkLoadingReplacements = hub.chunkLoadingReplacements();
    }

    public void syncCargoCoreIfChanged() {
        if (!viewer.level().isClientSide && cargoBridge.reconcileServerCore()) {
            resetQuickCraft();
            super.broadcastChanges();
            sendAllDataToRemote();
        }
    }

    @Override
    public ShipCargoMenuBridge cargoBridge() {
        return cargoBridge;
    }

    @Override
    public long observedCoreGeneration() {
        return cargoBridge.observedCoreGeneration();
    }

    public HarborFacilityType facilityType() { return facilityType; }
    public boolean hasInventorySlots() {
        return facilityType != HarborFacilityType.ENGINEERING
                && facilityType != HarborFacilityType.ADMIRALTY
                && facilityType != HarborFacilityType.CANTEEN
                && facilityType != HarborFacilityType.SHOP
                && facilityType != HarborFacilityType.ACADEMY;
    }
    public BlockPos anchorPos() { return anchorPos; }
    public @Nullable BlockPos admiraltyPos() { return admiraltyPos; }
    public boolean remoteMode() { return remoteMode; }
    public boolean clientNpcVisible() { return clientNpcVisible; }
    public boolean clientLocalAnchorLoaded() { return clientLocalAnchorLoaded; }
    public int selectedCanteenIndex() { return selectedCanteenIndex; }
    public @Nullable BlockPos selectedCanteenPos() { return selectedCanteenPos; }

    public void setSelectedCanteen(int index, @Nullable BlockPos pos) {
        this.selectedCanteenIndex = Math.clamp(index, 0, HarborInfrastructureMath.MAX_BOUND_CANTEENS - 1);
        this.selectedCanteenPos = pos == null ? null : pos.immutable();
    }

    private @Nullable AbstractPortNpcAnchorBlockEntity resolveLoadedLocalAnchor() {
        if (remoteMode) return null;
        return getLoadedBlockEntity(viewer.level(), anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be
                && be.facilityType() == facilityType ? be : null;
    }

    private static @Nullable net.minecraft.world.level.block.entity.BlockEntity getLoadedBlockEntity(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        if (level instanceof ServerLevel sl) {
            var chunk = sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk != null ? chunk.getBlockEntity(pos) : null;
        }
        return level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
    }

    @Override
    public void broadcastChanges() {
        boolean cargoReconciled = hasInventorySlots() && !viewer.level().isClientSide && cargoBridge.reconcileServerCore();
        if (cargoReconciled) {
            resetQuickCraft();
        }
        super.broadcastChanges();
        if (cargoReconciled) {
            sendAllDataToRemote();
        }
        if (!(viewer instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        boolean dirty = false;
        AbstractPortNpcAnchorBlockEntity syncAnchor = null;

        // 本地与远程共用零强载 SavedData 掩码/秘书舰/基建参数/多餐厅快照轮询，跨维远程模式安全委托主世界注册表。
        if (admiraltyPos != null && (remoteMode || sl.dimension() == Level.OVERWORLD)) {
            var recOpt = HarborRegistrySavedData.findRecord(sl, admiraltyPos);
            int mask = recOpt.map(HarborRegistrySavedData.HarborRecord::facilitiesMask).orElse(0);
            ResourceLocation regSec = recOpt.map(HarborRegistrySavedData.HarborRecord::secretaryShipId).orElse(null);
            int lv = recOpt.map(HarborRegistrySavedData.HarborRecord::harborLevel).orElse(0);
            int rad = recOpt.map(HarborRegistrySavedData.HarborRecord::activeRadius).orElse(HarborInfrastructureMath.DEFAULT_RADIUS);
            String name = recOpt.map(HarborRegistrySavedData.HarborRecord::customName).orElse("");
            int canteensHash = recOpt.map(r -> r.canteens().hashCode()).orElse(0);
            boolean chunkLoadOn = recOpt.map(HarborRegistrySavedData.HarborRecord::chunkLoadingEnabled).orElse(false);
            boolean serverChunkAllowed = com.lex0v0.piranport.Config.isAdmiraltyChunkLoadingEnabled();
            boolean harborLoadedNow = !remoteMode
                    || com.lex0v0.piranport.content.harbor.HarborChunkLoadManager.isHarborChunkLoaded(
                            sl.getServer().overworld(), admiraltyPos);
            boolean remoteLoadedNow = false;
            if (remoteMode && facilityType == HarborFacilityType.CANTEEN && recOpt.isPresent()) {
                var slots = recOpt.get().canteens();
                if (!slots.isEmpty()) {
                    BlockPos targetPos = selectedCanteenPos != null
                            ? selectedCanteenPos
                            : slots.get(Math.clamp(selectedCanteenIndex, 0, slots.size() - 1)).pos();
                    ServerLevel ow = sl.getServer().overworld();
                    remoteLoadedNow = getLoadedBlockEntity(ow, targetPos) instanceof HarborCanteenBlockEntity;
                }
            }
            if (mask != lastSyncedFacilitiesMask
                    || lv != lastSyncedHarborLevel
                    || rad != lastSyncedActiveRadius
                    || !Objects.equals(name, lastSyncedHarborName)
                    || canteensHash != lastSyncedCanteensHash
                    || chunkLoadOn != lastSyncedChunkLoadingEnabled
                    || (recOpt.isPresent() && HarborRegistrySavedData.chunkLoadingReplacements(sl, recOpt.get(), sp)
                            != lastSyncedChunkLoadingReplacements)
                    || serverChunkAllowed != lastSyncedServerChunkLoadingAllowed
                    || (remoteMode && harborLoadedNow != lastSyncedHarborLoaded)
                    || (remoteMode && facilityType == HarborFacilityType.CANTEEN && remoteLoadedNow != lastSyncedRemoteCanteenLoaded)
                    || (remoteMode && !Objects.equals(regSec, lastSyncedSecretary))) {
                lastSyncedFacilitiesMask = mask;
                lastSyncedHarborLevel = lv;
                lastSyncedActiveRadius = rad;
                lastSyncedHarborName = name;
                lastSyncedCanteensHash = canteensHash;
                lastSyncedChunkLoadingEnabled = chunkLoadOn;
                lastSyncedServerChunkLoadingAllowed = serverChunkAllowed;
                lastSyncedHarborLoaded = harborLoadedNow;
                lastSyncedRemoteCanteenLoaded = remoteLoadedNow;
                if (remoteMode) {
                    lastSyncedSecretary = regSec;
                }
                dirty = true;
            }
        }
        if (facilityType == HarborFacilityType.ADMIRALTY) {
            dirty |= PlayerRiggingRules.countEquippedRefitTargets(sp) != lastSyncedEquippedRefitCount;
        } else if (facilityType == HarborFacilityType.ACADEMY) {
            dirty |= NpcTransactionService.drillCoreAmmoCount(sp) != lastSyncedDrillCoreAmmoCount;
        }

        if (!remoteMode && getLoadedBlockEntity(sl, anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be
                && be.facilityType() == facilityType) {
            syncAnchor = be;
            int cdSec = be.remainingCooldownSeconds(sl);
            var npc = be.getManagedNpc();
            boolean alive = npc != null;
            UUID uuid = npc != null ? npc.getUUID() : null;
            ResourceLocation sec = be instanceof AdmiraltyBlockEntity adm ? adm.secretaryShipId() : null;
            String cui = be instanceof HarborCanteenBlockEntity can ? can.activeCuisineId() : null;
            int pts = be instanceof HarborCanteenBlockEntity can ? can.supplyPoints() : -1;
            int cxp = be instanceof HarborCanteenBlockEntity can ? can.cuisineXp(can.activeCuisineId()) : -1;
            if (cdSec != lastSyncedCooldownSec || alive != lastSyncedAlive
                    || !Objects.equals(uuid, lastSyncedNpcUuid)
                    || !Objects.equals(sec, lastSyncedSecretary)
                    || !Objects.equals(cui, lastSyncedCuisine)
                    || pts != lastSyncedCanteenPoints
                    || cxp != lastSyncedCanteenXp) {
                lastSyncedCooldownSec = cdSec;
                lastSyncedAlive = alive;
                lastSyncedNpcUuid = uuid;
                lastSyncedSecretary = sec;
                lastSyncedCuisine = cui;
                lastSyncedCanteenPoints = pts;
                lastSyncedCanteenXp = cxp;
                dirty = true;
            }
        }
        Map<ResourceLocation, Integer> cargoCounts = PlayerRiggingRules.snapshotCargoItemCounts(sp);
        if (!cargoCounts.equals(lastSyncedCargoCounts)) {
            lastSyncedCargoCounts = cargoCounts;
            dirty = true;
        }
        if (dirty) {
            NpcNetworking.syncLedgerTo(sp, syncAnchor);
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (player == null || player.level().isClientSide || player.isSpectator() || !stillValid(player)) {
            return false;
        }
        boolean changed;
        if (id == BUTTON_SET_CARGO_VIEW_INVENTORY) {
            if (!hasInventorySlots()) return false;
            changed = cargoBridge.setCargoViewActive(false);
        } else if (id == BUTTON_SET_CARGO_VIEW_CARGO) {
            if (!hasInventorySlots()) return false;
            changed = cargoBridge.setCargoViewActive(true);
        } else if (id >= BUTTON_SET_CARGO_ROW_BASE && id <= BUTTON_SET_CARGO_ROW_BASE + 1) {
            if (!hasInventorySlots()) return false;
            changed = cargoBridge.setRowOffset(id - BUTTON_SET_CARGO_ROW_BASE);
        } else if (id == BUTTON_TOGGLE_NPC_VISIBLE) {
            if (!(player instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel sl)) {
                return false;
            }
            AbstractPortNpcAnchorBlockEntity be = resolveLoadedLocalAnchor();
            if (be == null) {
                return false;
            }
            boolean ok = be.setNpcVisible(sl, !be.isNpcVisible(), sp);
            broadcastChanges();
            return ok;
        } else {
            return false;
        }
        if (changed) {
            resetQuickCraft();
        }
        broadcastChanges();
        if (changed) {
            sendAllDataToRemote();
        }
        return true;
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!hasInventorySlots()) {
            return;
        }
        if (!player.level().isClientSide && cargoBridge.reconcileServerCore()) {
            resetQuickCraft();
            broadcastChanges();
            sendAllDataToRemote();
            if (index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END) {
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
    public ItemStack quickMoveStack(Player player, int index) {
        if (!hasInventorySlots() || cargoBridge.cargoViewActive() || index < 0 || index >= PLAYER_SLOTS_END) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < 27) {
            if (!moveItemStackTo(stack, 27, 36, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, 27, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        if (remoteMode) {
            if (admiraltyPos == null) {
                return false;
            }
            boolean crossDim = player.level().dimension() != Level.OVERWORLD;
            if (player instanceof ServerPlayer sp && CampaignSiteTracker.isTerminalJammed(sp)) {
                if (!jamNoticeSent) {
                    jamNoticeSent = true;
                    sp.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.jammed")
                            .withStyle(ChatFormatting.RED), true);
                }
                return false;
            }
            if (player.level() instanceof ServerLevel sl) {
                return HarborRegistrySavedData.findRecord(sl, admiraltyPos)
                        .map(rec -> facilityType.isPresentIn(rec.facilitiesMask())
                                && AdmiraltyTerminalItem.hasBindingToHarbor(player, rec.harborId(), crossDim))
                        .orElse(false);
            }
            return AdmiraltyTerminalItem.hasBindingTo(player, admiraltyPos, crossDim);
        }

        // 本地模式：近距离直接面对目标锚点或该设施游荡中的活体托管 NPC，或站在主世界提督府旁经中枢一站式跳转均可保持会话有效（ServerLevel 走 getChunkNow 绝不强载）。
        if (getLoadedBlockEntity(player.level(), anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be
                && be.facilityType() == facilityType) {
            boolean nearAnchor = player.distanceToSqr(Vec3.atCenterOf(anchorPos)) <= 64.0D;
            boolean nearManagedNpc = false;
            if (!nearAnchor && player.level() instanceof ServerLevel) {
                var npc = be.getManagedNpc();
                nearManagedNpc = npc != null && npc.level() == player.level()
                        && player.distanceToSqr(npc) <= 64.0D;
            }
            if (nearAnchor || nearManagedNpc) {
                if (facilityType == HarborFacilityType.ADMIRALTY
                        && player.level() instanceof ServerLevel sl
                        && sl.dimension() == Level.OVERWORLD) {
                    return HarborRegistrySavedData.findRecord(sl, anchorPos).isPresent();
                }
                return true;
            }
        }
        if (admiraltyPos != null
                && player.distanceToSqr(Vec3.atCenterOf(admiraltyPos)) <= 64.0D
                && getLoadedBlockEntity(player.level(), admiraltyPos) instanceof AdmiraltyBlockEntity) {
            if (player.level() instanceof ServerLevel sl) {
                return HarborRegistrySavedData.findRecord(sl, admiraltyPos)
                        .map(rec -> facilityType.isPresentIn(rec.facilitiesMask()))
                        .orElse(false);
            }
            return true;
        }
        return false;
    }
}
