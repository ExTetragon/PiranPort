package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingCombatController;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingSlotRules;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.RiggingMenuNetworking;
import com.lex0v0.piranport.network.payload.RiggingMenuActionPayload;
import com.lex0v0.piranport.network.payload.RiggingMenuStatePayload;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItemTags;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidActionResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

// 完整舰装界面菜单：固定 100 格槽位走原版逐格 diff，服务端受控事务消除副本原地修改与半提交，核心世代门禁拦截迟到包。
public final class RiggingMenu extends AbstractContainerMenu {
    public static final int WEAPONS_START = 0, WEAPONS_COUNT = 6;
    public static final int EQUIPMENT_START = 6, EQUIPMENT_COUNT = 4;
    public static final int AMMO_START = 10, AMMO_COUNT = 9;
    public static final int CARGO_START = 19, CARGO_COUNT = 45;
    public static final int RIGGING_SLOT_COUNT = 64;
    public static final int PLAYER_MAIN_START = 64, PLAYER_HOTBAR_START = 91, TOTAL_SLOTS = 100;

    public enum Tab {
        ARMAMENT, CARGO;
        public static Tab fromOrdinal(int value) {
            return value == CARGO.ordinal() ? CARGO : ARMAMENT;
        }
    }

    // 预留给后续变身/战斗模块的界面生命周期回调（模块 2 默认无副作用）。
    public interface SessionListener {
        default void onOpen(ServerPlayer player, RiggingMenu menu) {}
        default void onClose(ServerPlayer player, RiggingMenu menu, boolean ammoChanged, boolean fuelIncreased) {}
    }

    private static volatile SessionListener sessionListener = new SessionListener() {};

    private final Player viewer;
    private final ResourceKey<Level> openedDimension;
    private final SimpleContainer clientMirror = new SimpleContainer(RIGGING_SLOT_COUNT);
    private Tab activeTab;
    private int coreRevision;
    private boolean awaitingCoreAck;
    private boolean canReplaceOrExtractCore;
    private byte regionWritableMask;
    private boolean canDrainFuel;
    private PlayerRiggingSummary.SelfSummary summary;
    private List<Long> slotWarmupEndTicks = RiggingMenuStatePayload.ZERO_WARMUPS;
    private int minTransformFuelMb = 100;
    private int hotSwapWarmupTicks = 80;
    private int aircraftRefuelReserveMb = 0;
    private long observedCoreGeneration;
    private CoreSignature lastCoreSignature;
    private RiggingMenuStatePayload lastSentState;
    private boolean ammoChangedDuringSession;
    private boolean fuelIncreasedDuringSession;
    private int serverDragType = -1;
    private int serverDragStatus = 0;
    private final Set<Slot> serverDragSlots = new LinkedHashSet<>();

    private record CoreSignature(boolean hasCore, RiggingCoreRules.IdentityStatus status, Optional<ResourceLocation> shipId) {}

    public static void setSessionListener(SessionListener listener) {
        sessionListener = Objects.requireNonNull(listener);
    }

    public static void resetSessionListener() {
        sessionListener = new SessionListener() {};
    }

    // 服务端唯一打开入口：校验存活、非旁观与非假玩家，自动退出射控态并立即下发首帧控制态。
    public static boolean open(ServerPlayer player, Tab preferredTab) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        Tab tab = preferredTab == null ? Tab.ARMAMENT : preferredTab;
        PlayerRiggingRules.setFireControlActive(player, false);
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new RiggingMenu(id, inv, tab),
                Component.translatable("gui.piranport.rigging.title")));
        if (player.containerMenu instanceof RiggingMenu opened) {
            RiggingMenuNetworking.sendMenuState(player, opened.buildStatePayload());
            sessionListener.onOpen(player, opened);
            ModLog.debug(ModLog.Event.RIGGING_GUI, "player", player.getUUID(), "action", "open", "tab", tab);
            return true;
        }
        return false;
    }

    // 服务端构造：绑定实时玩家数据、核心世代与当前维度，切页与换核门禁完全由服务端裁决。
    public RiggingMenu(int containerId, Inventory inventory, Tab initialTab) {
        super(ModMenus.RIGGING.get(), containerId);
        this.viewer = inventory.player;
        this.openedDimension = viewer.level().dimension();
        this.activeTab = initialTab == null ? Tab.ARMAMENT : initialTab;
        this.coreRevision = 0;
        this.awaitingCoreAck = false;
        refreshServerControlState();
        this.observedCoreGeneration = PlayerRiggingRules.coreGeneration(viewer);
        this.lastCoreSignature = signatureOf(this.summary);
        this.lastSentState = buildStatePayload();
        buildSlots(inventory);
    }

    // 客户端菜单构造：先以 ClientRiggingCache 预填充首帧防闪烁，随即由服务端 RiggingMenuStatePayload 校准。
    public static RiggingMenu clientMenu(int containerId, Inventory inventory) {
        return new RiggingMenu(containerId, inventory);
    }

    private RiggingMenu(int containerId, Inventory inventory) {
        super(ModMenus.RIGGING.get(), containerId);
        this.viewer = inventory.player;
        this.openedDimension = viewer.level().dimension();
        this.activeTab = Tab.fromOrdinal(ClientRiggingCache.lastMenuTab());
        this.coreRevision = 0;
        this.awaitingCoreAck = false;
        this.summary = ClientRiggingCache.self();
        this.canReplaceOrExtractCore = !this.summary.transformed();
        this.regionWritableMask = (byte) (isCoreValid() ? 0x0F : 0);
        this.canDrainFuel = isCoreValid();
        this.observedCoreGeneration = 0L;
        this.lastCoreSignature = signatureOf(this.summary);
        buildSlots(inventory);
    }

    private void buildSlots(Inventory inventory) {
        for (int col = 0; col < WEAPONS_COUNT; col++) {
            addSlot(new RiggingRegionSlot(RiggingRegion.WEAPONS, col, WEAPONS_START + col, 194 + col * 18, 35));
        }
        for (int col = 0; col < EQUIPMENT_COUNT; col++) {
            addSlot(new RiggingRegionSlot(RiggingRegion.EQUIPMENT, col, EQUIPMENT_START + col, 194 + col * 18, 67));
        }
        for (int col = 0; col < AMMO_COUNT; col++) {
            addSlot(new RiggingRegionSlot(RiggingRegion.AMMUNITION, col, AMMO_START + col, 194 + col * 18, 99));
        }
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 9; col++) {
                int local = row * 9 + col;
                addSlot(new RiggingRegionSlot(RiggingRegion.CARGO, local, CARGO_START + local, 194 + col * 18, 36 + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 194 + col * 18, 144 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 194 + col * 18, 202));
        }
    }

    public Tab activeTab() { return activeTab; }
    public int coreRevision() { return coreRevision; }
    public boolean awaitingCoreAck() { return awaitingCoreAck; }
    public boolean canReplaceOrExtractCore() { return canReplaceOrExtractCore; }
    public byte regionWritableMask() { return regionWritableMask; }
    public boolean canDrainFuel() { return canDrainFuel; }
    public PlayerRiggingSummary.SelfSummary summary() { return summary; }
    public boolean ammoChangedDuringSession() { return ammoChangedDuringSession; }
    public boolean fuelIncreasedDuringSession() { return fuelIncreasedDuringSession; }

    public boolean isRegionPolicyWritable(RiggingRegion region) {
        return region != null && (regionWritableMask & (1 << region.ordinal())) != 0;
    }

    public boolean isCoreValid() {
        return summary != null && summary.hasCore() && summary.identityStatus() == RiggingCoreRules.IdentityStatus.VALID;
    }

    public int regionCapacity(RiggingRegion region) {
        if (!isCoreValid() || summary.shipSize().isEmpty()) return 0;
        return region.capacity(summary.shipSize().get());
    }

    public static boolean isAircraftItem(ItemStack stack) {
        return EquipmentRules.isAircraft(stack);
    }

    public static ShipSize requiredShipSize(RiggingRegion region, int localSlot) {
        if (localSlot < region.capacity(ShipSize.SMALL)) return ShipSize.SMALL;
        if (localSlot < region.capacity(ShipSize.MEDIUM)) return ShipSize.MEDIUM;
        return ShipSize.LARGE;
    }

    // 客户端乐观预切页签（仅改本地渲染与点击过滤，由服务端 SET_TAB 确认或纠正）。
    public void setClientTabOptimistic(Tab tab) {
        if (tab != null) this.activeTab = tab;
    }

    public long slotWarmupEndTick(RiggingRegion region, int localSlot) {
        if (region == RiggingRegion.WEAPONS && localSlot >= 0 && localSlot < PlayerRiggingData.WEAPON_WARMUP_SLOTS) {
            return slotWarmupEndTicks.get(localSlot);
        }
        if (region == RiggingRegion.EQUIPMENT && localSlot >= 0 && localSlot < PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS) {
            return slotWarmupEndTicks.get(PlayerRiggingData.WEAPON_WARMUP_SLOTS + localSlot);
        }
        return 0L;
    }

    public int minTransformFuelMb() {
        return minTransformFuelMb;
    }

    public int hotSwapWarmupTicks() {
        return hotSwapWarmupTicks;
    }

    public int aircraftRefuelReserveMb() {
        return aircraftRefuelReserveMb;
    }

    // 应用服务端下发控制态；若服务端正等待当前世代确认则返回 true，由网络层立即回发 ACK。
    public boolean applyClientState(RiggingMenuStatePayload state) {
        boolean needsAck = state.awaitingCoreAck();
        this.coreRevision = state.coreRevision();
        this.awaitingCoreAck = state.awaitingCoreAck();
        this.activeTab = Tab.fromOrdinal(state.activeTab());
        this.canReplaceOrExtractCore = state.canReplaceOrExtractCore();
        this.regionWritableMask = state.regionWritableMask();
        this.canDrainFuel = state.canDrainFuel();
        this.summary = state.summary();
        this.slotWarmupEndTicks = state.slotWarmupEndTicks();
        this.minTransformFuelMb = state.minTransformFuelMb();
        this.hotSwapWarmupTicks = state.hotSwapWarmupTicks();
        this.aircraftRefuelReserveMb = state.aircraftRefuelReserveMb();
        return needsAck;
    }

    // 每次服务端操作前实时同步核心世代与策略；若检测到外部换核或状态突变则立即锁门并推送全量校准。
    private boolean detectExternalCoreChange(ServerPlayer player) {
        refreshServerControlState();
        long currentGen = PlayerRiggingRules.coreGeneration(player);
        CoreSignature currentSig = signatureOf(this.summary);
        if (currentGen != this.observedCoreGeneration || !Objects.equals(this.lastCoreSignature, currentSig)) {
            this.observedCoreGeneration = currentGen;
            this.lastCoreSignature = currentSig;
            this.coreRevision++;
            this.awaitingCoreAck = true;
            resetQuickCraft();
            pushStateAndBroadcast(player, true);
            return true;
        }
        return false;
    }

    // 服务端动作包统一入口：严格校验存活/维度/世代号、页签与门禁。
    public void handleAction(RiggingMenuActionPayload payload) {
        if (!(viewer instanceof ServerPlayer serverPlayer) || !stillValid(serverPlayer)) return;
        if (detectExternalCoreChange(serverPlayer)) {
            return;
        }
        switch (payload.action()) {
            case RiggingMenuActionPayload.ACTION_SET_TAB -> {
                Tab next = Tab.fromOrdinal(payload.slotId());
                if (this.activeTab != next) {
                    this.activeTab = next;
                    resetQuickCraft();
                    ModLog.debug(ModLog.Event.RIGGING_GUI, "player", serverPlayer.getUUID(), "action", "set_tab", "tab", next);
                }
                pushStateAndBroadcast(serverPlayer, false);
            }
            case RiggingMenuActionPayload.ACTION_ACK_CORE_REVISION -> {
                if (this.awaitingCoreAck && payload.revision() == this.coreRevision) {
                    this.awaitingCoreAck = false;
                    pushStateAndBroadcast(serverPlayer, false);
                }
            }
            case RiggingMenuActionPayload.ACTION_CORE_SWAP_CARRIED -> {
                if (rejectStaleRevision(serverPlayer, payload.revision())) return;
                handleCoreSwapCarried(serverPlayer);
            }
            case RiggingMenuActionPayload.ACTION_CORE_EQUIP_MENU_SLOT -> {
                if (rejectStaleRevision(serverPlayer, payload.revision())) return;
                handleCoreEquipFromMenuSlot(serverPlayer, payload.slotId());
            }
            case RiggingMenuActionPayload.ACTION_CORE_EXTRACT -> {
                if (rejectStaleRevision(serverPlayer, payload.revision())) return;
                handleCoreExtract(serverPlayer);
            }
            case RiggingMenuActionPayload.ACTION_FUEL_TRANSFER -> {
                if (rejectStaleRevision(serverPlayer, payload.revision())) return;
                handleFuelTransfer(serverPlayer, payload.flag());
            }
            case RiggingMenuActionPayload.ACTION_SET_TRANSFORM -> {
                if (rejectStaleRevision(serverPlayer, payload.revision())) return;
                RiggingTransformRules.requestTransform(serverPlayer, payload.flag());
                pushStateAndBroadcast(serverPlayer, false);
            }
            case RiggingMenuActionPayload.ACTION_TOGGLE_MISSILE_GUARD -> {
                if (rejectStaleRevision(serverPlayer, payload.revision())) return;
                PlayerRiggingCombatController.toggleMissileAutoGuardFromMenu(serverPlayer);
                refreshServerControlState();
                pushStateAndBroadcast(serverPlayer, false);
            }
            default -> {}
        }
    }

    private boolean rejectStaleRevision(ServerPlayer player, int expectedRevision) {
        if (this.awaitingCoreAck || expectedRevision != this.coreRevision) {
            pushStateAndBroadcast(player, true);
            return true;
        }
        return false;
    }

    private void handleCoreSwapCarried(ServerPlayer player) {
        boolean hadCoreBefore = this.summary.hasCore();
        boolean hadCarriedBefore = !getCarried().isEmpty();
        if (!hadCoreBefore && !hadCarriedBefore) return;
        if (!PlayerRiggingRules.swapCoreWithCarried(player, this)) {
            pushStateAndBroadcast(player, true);
            return;
        }
        onCoreMutated(player, "swap_carried");
    }

    private void handleCoreEquipFromMenuSlot(ServerPlayer player, int menuSlotId) {
        // 仅武装页签且核心槽为空时允许 Shift 快捷装入，避免整理背包或仓库页签误触顶替已有核心。
        if (this.activeTab != Tab.ARMAMENT || this.summary.hasCore()
                || menuSlotId < PLAYER_MAIN_START || menuSlotId >= TOTAL_SLOTS) {
            pushStateAndBroadcast(player, true);
            return;
        }
        int invSlot = getSlot(menuSlotId).getContainerSlot();
        if (!PlayerRiggingRules.swapCoreWithInventorySlot(player, invSlot)) {
            pushStateAndBroadcast(player, true);
            return;
        }
        onCoreMutated(player, "equip_menu_slot");
    }

    private void handleCoreExtract(ServerPlayer player) {
        if (!this.summary.hasCore()) return;
        if (!PlayerRiggingRules.canReplaceOrExtractCore(player)) {
            pushStateAndBroadcast(player, true);
            return;
        }
        if (player.getInventory().getFreeSlot() < 0) {
            player.displayClientMessage(Component.translatable("gui.piranport.rigging.inventory_full"), true);
            pushStateAndBroadcast(player, true);
            return;
        }
        if (!PlayerRiggingRules.extractCoreToInventory(player)) {
            pushStateAndBroadcast(player, true);
            return;
        }
        onCoreMutated(player, "extract_core");
    }

    private void onCoreMutated(ServerPlayer player, String action) {
        this.coreRevision++;
        this.awaitingCoreAck = true;
        resetQuickCraft();
        refreshServerControlState();
        this.observedCoreGeneration = PlayerRiggingRules.coreGeneration(player);
        this.lastCoreSignature = signatureOf(this.summary);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.6F, 1.05F);
        ModLog.debug(ModLog.Event.RIGGING_GUI, "player", player.getUUID(), "action", action, "coreRevision", coreRevision);
        pushStateAndBroadcast(player, true);
    }

        // 燃油箱容器交互：先在临时储罐与容器副本上试算并核对双端增减守恒，再落地真实核心与光标。
    private void handleFuelTransfer(ServerPlayer player, boolean inject) {
        ItemStack carried = getCarried();
        if (carried.isEmpty() || isAircraftItem(carried) || !isCoreValid()
                || (!inject && !this.canDrainFuel)) {
            pushStateAndBroadcast(player, false);
            return;
        }
        int beforeFuel = this.summary.fuelAmount();
        int capacity = this.summary.fuelCapacity();

        FluidTank scratchTank = new FluidTank(capacity, s -> s.is(ModFluids.FUEL_OIL.get()));
        if (beforeFuel > 0) {
            scratchTank.setFluid(new FluidStack(ModFluids.FUEL_OIL.get(), Math.min(beforeFuel, capacity)));
        }
        ItemStack singleCopy = carried.copyWithCount(1);
        int containerBefore = fuelOilAmountInContainer(singleCopy);
        if (containerBefore < 0) {
            pushStateAndBroadcast(player, false);
            return;
        }
        FluidActionResult scratchResult = inject
                ? FluidUtil.tryEmptyContainer(singleCopy, scratchTank, Integer.MAX_VALUE, null, true)
                : FluidUtil.tryFillContainer(singleCopy, scratchTank, Integer.MAX_VALUE, null, true);
        int delta = scratchTank.getFluidAmount() - beforeFuel;
        int containerAfter = scratchResult.isSuccess() ? fuelOilAmountInContainer(scratchResult.getResult()) : -1;
        int containerDelta = containerAfter >= 0 ? containerAfter - containerBefore : 0;
        if (!scratchResult.isSuccess() || containerAfter < 0 || delta == 0 || delta != -containerDelta) {
            pushStateAndBroadcast(player, false);
            return;
        }

        // 落地真实核心（禁用底层即时发包，双端提交完成后再统一通知与播音）。
        boolean committed = inject
                ? PlayerRiggingRules.fillFuel(player, new FluidStack(ModFluids.FUEL_OIL.get(), delta), FluidAction.EXECUTE, false) == delta
                : PlayerRiggingRules.drainFuel(player, -delta, FluidAction.EXECUTE, false).getAmount() == -delta;
        if (!committed) {
            pushStateAndBroadcast(player, false);
            return;
        }
        if (inject) {
            this.fuelIncreasedDuringSession = true;
            RiggingTransformRules.applyFlammableIfInCombat(player);
        }

        if (carried.getCount() == 1) {
            setCarried(scratchResult.getResult());
        } else {
            ItemStack remaining = carried.copy();
            remaining.shrink(1);
            setCarried(remaining);
            ItemStack converted = scratchResult.getResult().copy();
            if (!converted.isEmpty() && !player.getInventory().add(converted)) {
                player.drop(converted, false);
            }
        }
        PlayerRiggingRules.notifyAfterFuelChange(player);
        player.level().playSound(null, player.blockPosition(),
                inject ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 0.7F, 1.0F);
        ModLog.debug(ModLog.Event.RIGGING_GUI, "player", player.getUUID(), "action", "fuel_transfer",
                "inject", inject, "delta", delta);
        pushStateAndBroadcast(player, false);
    }

    // 统计流体容器内本模组燃油总量（mB）；容器不具备流体能力时返回 -1 供调用方安全拒绝。
    public static int fuelOilAmountInContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        IFluidHandler handler = stack.getCapability(Capabilities.FluidHandler.ITEM);
        if (handler == null) return -1;
        long total = 0L;
        for (int t = 0; t < handler.getTanks(); t++) {
            FluidStack fluid = handler.getFluidInTank(t);
            if (fluid.is(ModFluids.FUEL_OIL.get())) {
                total += fluid.getAmount();
            }
        }
        return total > Integer.MAX_VALUE ? -1 : (int) total;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!stillValid(player)) return;
        if (player instanceof ServerPlayer serverPlayer) {
            if (detectExternalCoreChange(serverPlayer)) {
                return;
            }
            if (clickType == ClickType.QUICK_CRAFT) {
                handleServerQuickCraft(serverPlayer, slotId, button);
                return;
            }
            if (serverDragStatus != 0) {
                resetQuickCraft();
            }
            if (clickType == ClickType.PICKUP_ALL) {
                handleServerPickupAll(serverPlayer, slotId, button);
                return;
            }
            if (slotId >= 0 && slotId < RIGGING_SLOT_COUNT) {
                RiggingRegionSlot slot = (RiggingRegionSlot) this.slots.get(slotId);
                if (!slot.canInteractNow()) {
                    pushStateAndBroadcast(serverPlayer, true);
                    return;
                }
                // 服务端直接以双端守恒事务处理舰装槽 PICKUP/SWAP/THROW，阻断收纳袋副本原地修改与策略切换半提交。
                if (clickType == ClickType.PICKUP) {
                    handleServerRiggingPickup(serverPlayer, slot, button);
                    return;
                }
                if (clickType == ClickType.SWAP) {
                    handleServerRiggingSwap(serverPlayer, slot, button);
                    return;
                }
                if (clickType == ClickType.THROW) {
                    handleServerRiggingThrow(serverPlayer, slot, button);
                    return;
                }
            }
        } else if (slotId >= 0 && slotId < RIGGING_SLOT_COUNT) {
            RiggingRegionSlot slot = (RiggingRegionSlot) this.slots.get(slotId);
            if (!slot.canInteractNow()) return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    protected void resetQuickCraft() {
        super.resetQuickCraft();
        this.serverDragStatus = 0;
        this.serverDragSlots.clear();
    }

    // 服务端受控拖拽分堆：单槽委托受控 PICKUP，多槽逐格按实际成功写入量扣光标，中途策略拒写严格零丢失。
    private void handleServerQuickCraft(ServerPlayer player, int slotId, int button) {
        int prevStatus = this.serverDragStatus;
        this.serverDragStatus = getQuickcraftHeader(button);
        if ((prevStatus != 1 || this.serverDragStatus != 2) && prevStatus != this.serverDragStatus) {
            resetQuickCraft();
            return;
        }
        ItemStack carried = getCarried();
        if (carried.isEmpty()) {
            resetQuickCraft();
            return;
        }
        if (this.serverDragStatus == 0) {
            this.serverDragType = getQuickcraftType(button);
            if (isValidQuickcraftType(this.serverDragType, player)) {
                this.serverDragStatus = 1;
                this.serverDragSlots.clear();
            } else {
                resetQuickCraft();
            }
            return;
        }
        if (this.serverDragStatus == 1) {
            if (slotId >= 0 && slotId < TOTAL_SLOTS) {
                Slot slot = this.slots.get(slotId);
                if (canDragTo(slot) && slot.mayPlace(carried) && canItemQuickReplace(slot, carried, true)
                        && (this.serverDragType == 2 || carried.getCount() > this.serverDragSlots.size())) {
                    this.serverDragSlots.add(slot);
                }
            }
            return;
        }
        if (this.serverDragStatus == 2) {
            if (!this.serverDragSlots.isEmpty()) {
                if (this.serverDragSlots.size() == 1) {
                    int singleId = this.serverDragSlots.iterator().next().index;
                    int singleButton = this.serverDragType;
                    resetQuickCraft();
                    clicked(singleId, singleButton, ClickType.PICKUP, player);
                    return;
                }
                ItemStack working = carried.copy();
                boolean creativeClone = this.serverDragType == 2 && player.hasInfiniteMaterials();
                int share = creativeClone ? working.getMaxStackSize()
                        : getQuickCraftPlaceCount(this.serverDragSlots, this.serverDragType, working);
                int remaining = working.getCount();
                boolean hadRejected = false;
                boolean touchedWeapons = false;
                boolean touchedAnyRigging = false;
                for (Slot slot : this.serverDragSlots) {
                    if (!creativeClone && remaining <= 0) break;
                    if (slot instanceof RiggingRegionSlot rSlot) {
                        if (!rSlot.mayPlace(working)) {
                            hadRejected = true;
                            continue;
                        }
                        ItemStack existing = rSlot.getItem();
                        if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, working)) {
                            hadRejected = true;
                            continue;
                        }
                        int room = rSlot.getMaxStackSize(working) - existing.getCount();
                        int want = creativeClone ? Math.min(share, room) : Math.min(remaining, Math.min(share, room));
                        if (want <= 0) continue;
                        ItemStack left = PlayerRiggingRules.insertRegionItem(player, rSlot.region, rSlot.localSlot,
                                working.copyWithCount(want), false, false);
                        int inserted = want - left.getCount();
                        if (inserted > 0) {
                            touchedAnyRigging = true;
                            if (rSlot.region == RiggingRegion.WEAPONS) touchedWeapons = true;
                            if (rSlot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                            if (!creativeClone) remaining -= inserted;
                            rSlot.setChanged();
                        } else {
                            hadRejected = true;
                        }
                    } else if (canItemQuickReplace(slot, working, true) && slot.mayPlace(working)) {
                        ItemStack existing = slot.getItem();
                        int base = existing.isEmpty() ? 0 : existing.getCount();
                        int max = Math.min(working.getMaxStackSize(), slot.getMaxStackSize(working));
                        int want = creativeClone ? Math.min(share, max - base) : Math.min(remaining, Math.min(share, max - base));
                        if (want <= 0) continue;
                        slot.setByPlayer(working.copyWithCount(base + want));
                        if (!creativeClone) remaining -= want;
                    }
                }
                if (!creativeClone) {
                    working.setCount(remaining);
                    setCarried(working.isEmpty() ? ItemStack.EMPTY : working);
                }
                if (touchedAnyRigging) {
                    PlayerRiggingRules.notifyAfterRegionChange(player, touchedWeapons ? RiggingRegion.WEAPONS : RiggingRegion.CARGO);
                }
                if (hadRejected) {
                    pushStateAndBroadcast(player, true);
                }
            }
            resetQuickCraft();
            return;
        }
        resetQuickCraft();
    }

    // 服务端受控双击收拢：支持从可见解锁舰装槽按剩余需求部分抽取，同时保持 allowModification=false 阻断收纳袋原地修改。
    private void handleServerPickupAll(ServerPlayer player, int slotId, int button) {
        if (slotId < 0 || slotId >= TOTAL_SLOTS) return;
        ItemStack carried = getCarried();
        if (carried.isEmpty()) return;
        Slot clickedSlot = this.slots.get(slotId);
        if (clickedSlot.hasItem() && clickedSlot.mayPickup(player)) return;
        int start = button == 0 ? 0 : TOTAL_SLOTS - 1;
        int step = button == 0 ? 1 : -1;
        boolean touchedAnyRigging = false;
        boolean touchedWeapons = false;
        for (int pass = 0; pass < 2 && carried.getCount() < carried.getMaxStackSize(); pass++) {
            for (int idx = start; idx >= 0 && idx < TOTAL_SLOTS && carried.getCount() < carried.getMaxStackSize(); idx += step) {
                Slot slot = this.slots.get(idx);
                if (!slot.hasItem() || !canTakeItemForPickAll(carried, slot)) continue;
                ItemStack existing = slot.getItem();
                if (!ItemStack.isSameItemSameComponents(existing, carried)) continue;
                if (pass == 0 && existing.getCount() >= existing.getMaxStackSize()) continue;
                int need = Math.min(carried.getMaxStackSize() - carried.getCount(), existing.getCount());
                if (need <= 0) continue;
                if (slot instanceof RiggingRegionSlot rSlot) {
                    ItemStack taken = PlayerRiggingRules.extractRegionItem(player, rSlot.region, rSlot.localSlot, need, false, false);
                    if (!taken.isEmpty()) {
                        touchedAnyRigging = true;
                        if (rSlot.region == RiggingRegion.WEAPONS) touchedWeapons = true;
                        if (rSlot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                        carried.grow(taken.getCount());
                        rSlot.setChanged();
                    }
                } else if (slot.mayPickup(player)) {
                    ItemStack taken = slot.remove(need);
                    if (!taken.isEmpty()) {
                        carried.grow(taken.getCount());
                        slot.onTake(player, taken);
                    }
                }
            }
        }
        if (touchedAnyRigging) {
            PlayerRiggingRules.notifyAfterRegionChange(player, touchedWeapons ? RiggingRegion.WEAPONS : RiggingRegion.CARGO);
        }
    }

    private void handleServerRiggingPickup(ServerPlayer player, RiggingRegionSlot slot, int button) {
        if (button != 0 && button != 1) return;
        ItemStack carried = getCarried();
        ItemStack existing = slot.getItem();
        if (carried.isEmpty()) {
            if (existing.isEmpty()) return;
            int amount = button == 0 ? existing.getCount() : (existing.getCount() + 1) / 2;
            ItemStack taken = PlayerRiggingRules.extractRegionItem(player, slot.region, slot.localSlot, amount, false, false);
            if (!taken.isEmpty()) {
                if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                setCarried(taken);
                slot.setChanged();
                PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
            } else {
                pushStateAndBroadcast(player, true);
            }
            return;
        }
        if (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, carried)) {
            int toTry = button == 0 ? carried.getCount() : 1;
            ItemStack remainder = PlayerRiggingRules.insertRegionItem(player, slot.region, slot.localSlot, carried.copyWithCount(toTry), false, false);
            int inserted = toTry - remainder.getCount();
            if (inserted > 0) {
                if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                carried.shrink(inserted);
                if (carried.isEmpty()) setCarried(ItemStack.EMPTY);
                slot.setChanged();
                PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
            } else {
                pushStateAndBroadcast(player, true);
            }
            return;
        }
        if (button == 0 && carried.getCount() <= slot.getMaxStackSize(carried)
                && PlayerRiggingRules.setRegionItem(player, slot.region, slot.localSlot, carried, false)) {
            if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
            setCarried(existing);
            slot.setChanged();
            PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
        } else {
            pushStateAndBroadcast(player, true);
        }
    }

    private void handleServerRiggingSwap(ServerPlayer player, RiggingRegionSlot slot, int button) {
        if ((button < 0 || button >= 9) && button != Inventory.SLOT_OFFHAND) return;
        Inventory inv = player.getInventory();
        ItemStack invItem = inv.getItem(button);
        ItemStack slotItem = slot.getItem();
        if (invItem.isEmpty() && slotItem.isEmpty()) return;

        if (invItem.isEmpty()) {
            ItemStack taken = PlayerRiggingRules.extractRegionItem(player, slot.region, slot.localSlot, slotItem.getCount(), false, false);
            if (!taken.isEmpty()) {
                if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                inv.setItem(button, taken);
                inv.setChanged();
                slot.setChanged();
                PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
            } else {
                pushStateAndBroadcast(player, true);
            }
            return;
        }

        if (!slot.mayPlace(invItem)) {
            pushStateAndBroadcast(player, true);
            return;
        }
        int limit = slot.getMaxStackSize(invItem);
        if (slotItem.isEmpty()) {
            int toPlace = Math.min(invItem.getCount(), limit);
            ItemStack remainder = PlayerRiggingRules.insertRegionItem(player, slot.region, slot.localSlot, invItem.copyWithCount(toPlace), false, false);
            int inserted = toPlace - remainder.getCount();
            if (inserted > 0) {
                if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                invItem.shrink(inserted);
                if (invItem.isEmpty()) inv.setItem(button, ItemStack.EMPTY);
                inv.setChanged();
                slot.setChanged();
                PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
            } else {
                pushStateAndBroadcast(player, true);
            }
            return;
        }

        // 双端均有物品时先无通知提交核心，成功后才回写玩家槽位并统一通知，失败时两端严格不变。
        if (invItem.getCount() <= limit) {
            if (PlayerRiggingRules.setRegionItem(player, slot.region, slot.localSlot, invItem, false)) {
                if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                inv.setItem(button, slotItem);
                inv.setChanged();
                slot.setChanged();
                PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
            } else {
                pushStateAndBroadcast(player, true);
            }
        } else {
            ItemStack toPlace = invItem.copyWithCount(limit);
            if (PlayerRiggingRules.setRegionItem(player, slot.region, slot.localSlot, toPlace, false)) {
                if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                invItem.shrink(limit);
                inv.setChanged();
                if (!inv.add(slotItem)) {
                    player.drop(slotItem, true);
                }
                slot.setChanged();
                PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
            } else {
                pushStateAndBroadcast(player, true);
            }
        }
    }

    private void handleServerRiggingThrow(ServerPlayer player, RiggingRegionSlot slot, int button) {
        if (!getCarried().isEmpty()) return;
        ItemStack existing = slot.getItem();
        if (existing.isEmpty()) return;
        int amount = button == 0 ? 1 : existing.getCount();
        ItemStack taken = PlayerRiggingRules.extractRegionItem(player, slot.region, slot.localSlot, amount, false, false);
        if (!taken.isEmpty()) {
            if (slot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
            slot.setChanged();
            player.drop(taken, true);
            PlayerRiggingRules.notifyAfterRegionChange(player, slot.region);
        } else {
            pushStateAndBroadcast(player, true);
        }
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return !(slot instanceof RiggingRegionSlot regionSlot) || regionSlot.canInteractNow();
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return !(slot instanceof RiggingRegionSlot regionSlot) || regionSlot.canInteractNow();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= TOTAL_SLOTS) return ItemStack.EMPTY;
        if (player instanceof ServerPlayer serverPlayer && detectExternalCoreChange(serverPlayer)) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();

        // 舰装区（0..63）Shift 搬出：先精确计算背包剩余可容纳量，仅从核心抽取该数量，彻底消除退回拒写丢物品风险。
        if (index < RIGGING_SLOT_COUNT) {
            RiggingRegionSlot regionSlot = (RiggingRegionSlot) slot;
            if (!regionSlot.canInteractNow()) return ItemStack.EMPTY;
            if (player instanceof ServerPlayer serverPlayer) {
                int receivable = computePlayerInventoryRoom(serverPlayer.getInventory(), stack);
                int toMove = Math.min(stack.getCount(), receivable);
                if (toMove <= 0) return ItemStack.EMPTY;
                ItemStack extracted = PlayerRiggingRules.extractRegionItem(serverPlayer, regionSlot.region, regionSlot.localSlot, toMove, false, false);
                if (extracted.isEmpty()) return ItemStack.EMPTY;
                int extractedCount = extracted.getCount();
                ItemStack moving = extracted.copy();
                moveItemStackTo(moving, PLAYER_MAIN_START, TOTAL_SLOTS, true);
                if (!moving.isEmpty()) {
                    // 理论上已按背包空余精确抽取；若并发异常导致未装完，绝不静默丢弃。
                    serverPlayer.drop(moving, false);
                }
                if (regionSlot.region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                regionSlot.setChanged();
                regionSlot.onTake(player, extracted.copyWithCount(extractedCount));
                PlayerRiggingRules.notifyAfterRegionChange(serverPlayer, regionSlot.region);
                return toMove == original.getCount() ? original : ItemStack.EMPTY;
            }
            ItemStack working = stack.copy();
            if (!moveItemStackTo(working, PLAYER_MAIN_START, TOTAL_SLOTS, true)) return ItemStack.EMPTY;
            int moved = original.getCount() - working.getCount();
            if (moved <= 0) return ItemStack.EMPTY;
            ItemStack taken = regionSlot.remove(moved);
            if (taken.isEmpty()) return ItemStack.EMPTY;
            regionSlot.onTake(player, taken);
            return working.isEmpty() ? original : ItemStack.EMPTY;
        }

        // 玩家背包（64..99）按当前页签分流：绝不跨隐藏页签盲投仓库，且绝不在此把核心塞入核心槽。
        boolean moved = false;
        if (!awaitingCoreAck && isCoreValid()) {
            if (activeTab == Tab.ARMAMENT) {
                if (RiggingSlotRules.accepts(RiggingRegion.WEAPONS, stack)) {
                    moved = mergeIntoRiggingRegion(stack, RiggingRegion.WEAPONS, WEAPONS_START, WEAPONS_COUNT);
                } else if (RiggingSlotRules.accepts(RiggingRegion.EQUIPMENT, stack)) {
                    moved = mergeIntoRiggingRegion(stack, RiggingRegion.EQUIPMENT, EQUIPMENT_START, EQUIPMENT_COUNT);
                } else if (RiggingSlotRules.accepts(RiggingRegion.AMMUNITION, stack)) {
                    moved = mergeIntoRiggingRegion(stack, RiggingRegion.AMMUNITION, AMMO_START, AMMO_COUNT);
                }
            } else if (activeTab == Tab.CARGO && RiggingSlotRules.accepts(RiggingRegion.CARGO, stack)) {
                moved = mergeIntoRiggingRegion(stack, RiggingRegion.CARGO, CARGO_START, CARGO_COUNT);
            }
        }

        // 未进入舰装区（普通杂物、溢出或核心被拒）则在主背包与快捷栏间常规流转。
        if (!moved) {
            if (index < PLAYER_HOTBAR_START) {
                if (!moveItemStackTo(stack, PLAYER_HOTBAR_START, TOTAL_SLOTS, false)) return ItemStack.EMPTY;
            } else if (!moveItemStackTo(stack, PLAYER_MAIN_START, PLAYER_HOTBAR_START, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return moved && !stack.isEmpty() ? ItemStack.EMPTY : original;
    }

    private static int computePlayerInventoryRoom(Inventory inv, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        int maxStack = stack.getMaxStackSize();
        long room = 0L;
        for (int i = 0; i < 36; i++) {
            ItemStack existing = inv.getItem(i);
            if (existing.isEmpty()) {
                room += maxStack;
            } else if (ItemStack.isSameItemSameComponents(existing, stack) && existing.getCount() < maxStack) {
                room += maxStack - existing.getCount();
            }
            if (room >= stack.getCount()) return stack.getCount();
        }
        return (int) room;
    }

    private boolean mergeIntoRiggingRegion(ItemStack source, RiggingRegion region, int start, int count) {
        if (source.isEmpty()) return false;
        int before = source.getCount();
        for (int pass = 0; pass < 2 && !source.isEmpty(); pass++) {
            for (int offset = 0; offset < count && !source.isEmpty(); offset++) {
                RiggingRegionSlot target = (RiggingRegionSlot) this.slots.get(start + offset);
                if (!target.canInteractNow() || !target.mayPlace(source)) continue;
                ItemStack existing = target.getItem();
                if (pass == 0 && (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, source))) continue;
                if (pass == 1 && !existing.isEmpty()) continue;
                target.safeInsert(source, source.getCount());
            }
        }
        return source.getCount() < before;
    }

    @Override
    public void broadcastChanges() {
        if (viewer instanceof ServerPlayer serverPlayer) {
            if (detectExternalCoreChange(serverPlayer)) {
                return;
            }
            super.broadcastChanges();
            RiggingMenuStatePayload currentState = buildStatePayload();
            boolean changed = this.lastSentState == null
                    || !this.lastSentState.sameStateIgnoringClock(currentState);
            boolean timerHeartbeat = !changed && currentState.hasActiveMenuTimers()
                    && (currentState.summary().serverOverworldTick() - this.lastSentState.summary().serverOverworldTick()) >= 5L;
            if (changed || timerHeartbeat) {
                this.lastSentState = currentState;
                RiggingMenuNetworking.sendMenuState(serverPlayer, currentState);
            }
            return;
        }
        super.broadcastChanges();
    }

    private void pushStateAndBroadcast(ServerPlayer player, boolean fullSlots) {
        refreshServerControlState();
        this.observedCoreGeneration = PlayerRiggingRules.coreGeneration(player);
        this.lastCoreSignature = signatureOf(this.summary);
        if (fullSlots) {
            broadcastFullState();
        } else {
            super.broadcastChanges();
        }
        RiggingMenuStatePayload state = buildStatePayload();
        this.lastSentState = state;
        RiggingMenuNetworking.sendMenuState(player, state);
    }

    private void refreshServerControlState() {
        this.summary = PlayerRiggingRules.selfSummary(viewer);
        this.canReplaceOrExtractCore = PlayerRiggingRules.canReplaceOrExtractCore(viewer);
        this.regionWritableMask = PlayerRiggingRules.regionWritableMask(viewer);
        this.canDrainFuel = PlayerRiggingRules.canDrainFuel(viewer);
        this.slotWarmupEndTicks = RiggingMenuStatePayload.fromArray(PlayerRiggingRules.warmupEndTicks(viewer));
        this.minTransformFuelMb = RiggingTransformRules.minTransformFuelMb();
        this.hotSwapWarmupTicks = (int) Math.min(Integer.MAX_VALUE, RiggingTransformRules.hotSwapWarmupTicks());
        this.aircraftRefuelReserveMb = this.summary.shipSize().map(RiggingTransformRules::aircraftRefuelReserveMb).orElse(0);
    }

    private RiggingMenuStatePayload buildStatePayload() {
        return new RiggingMenuStatePayload(containerId, coreRevision, awaitingCoreAck, (byte) activeTab.ordinal(),
                canReplaceOrExtractCore, regionWritableMask, canDrainFuel, summary, slotWarmupEndTicks,
                minTransformFuelMb, hotSwapWarmupTicks, aircraftRefuelReserveMb);
    }

    private static CoreSignature signatureOf(PlayerRiggingSummary.SelfSummary summary) {
        if (summary == null) return new CoreSignature(false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty());
        return new CoreSignature(summary.hasCore(), summary.identityStatus(), summary.shipId());
    }

    @Override
    public boolean stillValid(Player player) {
        return PlayerRiggingRules.isEligiblePlayer(player)
                && player.isAlive()
                && !player.isSpectator()
                && player.level().dimension().equals(openedDimension);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && player instanceof ServerPlayer serverPlayer) {
            sessionListener.onClose(serverPlayer, this, ammoChangedDuringSession, fuelIncreasedDuringSession);
        }
    }

    // 受控舰装区代理槽：服务端直连 PlayerRiggingRules 读写并禁止未经事务的原地修改，客户端承接原版逐格镜像。
    public final class RiggingRegionSlot extends Slot {
        public final RiggingRegion region;
        public final int localSlot;

        public RiggingRegionSlot(RiggingRegion region, int localSlot, int mirrorIndex, int x, int y) {
            super(clientMirror, mirrorIndex, x, y);
            this.region = region;
            this.localSlot = localSlot;
        }

        public Tab owningTab() {
            return region == RiggingRegion.CARGO ? Tab.CARGO : Tab.ARMAMENT;
        }

        public boolean isUnlockedByCore() {
            return isCoreValid() && localSlot < regionCapacity(region);
        }

        public boolean isPolicyLocked() {
            return isUnlockedByCore() && !isRegionPolicyWritable(region);
        }

        public boolean canInteractNow() {
            return !awaitingCoreAck && activeTab == owningTab() && isUnlockedByCore() && isRegionPolicyWritable(region)
                    && !RiggingTransformRules.isSlotLockedByDeployedAircraft(viewer, region, localSlot);
        }

        @Override
        public boolean isActive() {
            return activeTab == owningTab();
        }

        @Override
        public ItemStack getItem() {
            if (viewer instanceof ServerPlayer serverPlayer) {
                return PlayerRiggingRules.readRegionItem(serverPlayer, region, localSlot);
            }
            return isUnlockedByCore() ? super.getItem() : ItemStack.EMPTY;
        }

        @Override
        public void set(ItemStack stack) {
            if (viewer instanceof ServerPlayer serverPlayer) {
                if (!canInteractNow()) return;
                if (PlayerRiggingRules.setRegionItem(serverPlayer, region, localSlot, stack)) {
                    if (region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                    setChanged();
                }
                return;
            }
            super.set(stack);
        }

        @Override
        public ItemStack remove(int amount) {
            if (amount <= 0 || !canInteractNow()) return ItemStack.EMPTY;
            if (viewer instanceof ServerPlayer serverPlayer) {
                ItemStack extracted = PlayerRiggingRules.extractRegionItem(serverPlayer, region, localSlot, amount, false);
                if (!extracted.isEmpty()) {
                    if (region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                    setChanged();
                }
                return extracted;
            }
            return super.remove(amount);
        }

        @Override
        public ItemStack safeInsert(ItemStack stack, int increment) {
            if (stack.isEmpty() || !mayPlace(stack)) return stack;
            if (viewer instanceof ServerPlayer serverPlayer) {
                int toTry = Math.min(Math.min(increment, stack.getCount()), getMaxStackSize(stack));
                if (toTry <= 0) return stack;
                ItemStack attempt = stack.copyWithCount(toTry);
                ItemStack remainder = PlayerRiggingRules.insertRegionItem(serverPlayer, region, localSlot, attempt, false);
                int inserted = toTry - remainder.getCount();
                if (inserted > 0) {
                    if (region == RiggingRegion.AMMUNITION) ammoChangedDuringSession = true;
                    stack.shrink(inserted);
                    setChanged();
                }
                return stack;
            }
            return super.safeInsert(stack, increment);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return canInteractNow() && RiggingSlotRules.accepts(region, stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return canInteractNow();
        }

        @Override
        public boolean allowModification(Player player) {
            // 服务端代理槽返回物品副本，显式禁止收纳袋等未经事务的原地槽内修改。
            return !(viewer instanceof ServerPlayer) && canInteractNow();
        }

        @Override
        public int getMaxStackSize() {
            return region == RiggingRegion.WEAPONS ? 1 : 64;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            int regionLimit = region == RiggingRegion.WEAPONS ? 1
                    : region == RiggingRegion.EQUIPMENT && !stack.is(ModItemTags.EQUIPMENT_CONSUMABLES) ? 1
                    : stack.getMaxStackSize();
            return Math.min(getMaxStackSize(), regionLimit);
        }
    }
}
