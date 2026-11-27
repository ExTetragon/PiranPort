package com.lex0v0.piranport.menu;

import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.blockentity.DevelopmentFactoryBlockEntity;
import com.lex0v0.piranport.blockentity.developmentfactory.FactoryBrowseState;
import com.lex0v0.piranport.blockentity.developmentfactory.FactoryFilter;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.item.BlueprintItem;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.lex0v0.piranport.item.rigging.RiggingSlotRules;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryCatalog;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryEntry;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

// 开发工厂菜单：双页签（装备开发 + 纯瞬态装备维修），挂载 3×4 手动维修槽与共享底部「物品栏｜舰仓」桥接。
public final class DevelopmentFactoryMenu extends ManufacturingMenu<DevelopmentFactoryBlockEntity, FactoryBrowseState, FactoryEntry> {
    public static final int TAB_BUILD = 0;
    public static final int TAB_REPAIR = 1;
    public static final int ACTION_SET_TAB = 10;
    public static final int ACTION_SET_CARGO_VIEW = 11;
    public static final int ACTION_SET_CARGO_ROW = 12;
    public static final int ACTION_EXECUTE_REPAIR = 13;
    public static final int ACTION_ACK_LAYOUT = 14;

    public static final int PLAYER_SLOTS_START = MACHINE_SLOTS;
    public static final int PLAYER_SLOTS_END = PLAYER_SLOTS_START + 36;
    public static final int CARGO_SLOTS_START = PLAYER_SLOTS_END;
    public static final int CARGO_SLOTS_END = CARGO_SLOTS_START + ShipCargoMenuBridge.VIEWPORT_SLOTS;
    public static final int MANUAL_REPAIR_COUNT = 12;
    public static final int MANUAL_SLOTS_START = CARGO_SLOTS_END;
    public static final int MANUAL_SLOTS_END = MANUAL_SLOTS_START + MANUAL_REPAIR_COUNT;

    public static final int MIRROR_WEAPON_COUNT = 6;
    public static final int MIRROR_EQUIP_COUNT = 4;
    public static final int MIRROR_TOTAL = MIRROR_WEAPON_COUNT + MIRROR_EQUIP_COUNT;

    private static final String REPAIR_VIEW_TAG = "PiranRepairView";
    private static final int MAX_ISSUED_QUOTES = 8;

    private record RepairQuoteSnapshot(long coreGen, ItemStack[] equipped, ItemStack[] manual) {}

    public final DevelopmentFactoryBlockEntity factory;
    private ShipCargoMenuBridge cargoBridge;
    private SimpleContainer manualRepairContainer;
    private int activeTab = TAB_BUILD;
    private int lastSyncedViewHash = Integer.MIN_VALUE;

    // 服务端报价令牌快照池（跨 JVM 无哈希依赖）：记录最近下发的在装与手动槽完整 ItemStack 快照，按 QuoteId 精确验签。
    private final ItemStack[] lastSentMirrorStacks = new ItemStack[MIRROR_TOTAL];
    private final ItemStack[] lastSentManualStacks = new ItemStack[MANUAL_REPAIR_COUNT];
    private long lastSentMirrorGen = Long.MIN_VALUE;
    private long quoteSeq = 0L;
    private long lastIssuedQuoteId = 0L;
    private final LinkedHashMap<Long, RepairQuoteSnapshot> issuedQuotes = new LinkedHashMap<>();

    // 服务端拖拽会话追踪：布局切换立即作废，且单槽拖拽结束显式转交 clicked() 事务，堵死原版内部 doClick 绕行。
    private int serverDragType = -1;
    private int serverDragLayoutRev = -1;
    private final List<Integer> serverDragSlots = new ArrayList<>();

    // 客户端镜像缓存（只读展示身上 6 武器 + 4 设备，绝不直接写入核心）、报价令牌与待回执布局版本。
    private final ItemStack[] mirrorStacks = new ItemStack[MIRROR_TOTAL];
    private long clientCoreGeneration;
    private long clientRepairQuoteId;
    private @Nullable ResourceLocation clientShipId;
    private int clientWeaponCapacity;
    private int clientEquipCapacity;
    private int pendingLayoutAckRev = -1;

    public DevelopmentFactoryMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer, DevelopmentFactoryBlockEntity.class));
        readClientBrowse(buffer);
    }

    public DevelopmentFactoryMenu(int id, Inventory inventory, DevelopmentFactoryBlockEntity factory) {
        super(ModMenus.DEVELOPMENT_FACTORY.get(), id, inventory, factory, 36);
        this.factory = factory;
        Arrays.fill(this.mirrorStacks, ItemStack.EMPTY);
        Arrays.fill(this.lastSentMirrorStacks, ItemStack.EMPTY);
        Arrays.fill(this.lastSentManualStacks, ItemStack.EMPTY);
        normalizeBrowse();
    }

    @Override
    protected boolean isBuildTabActive() {
        return activeTab == TAB_BUILD;
    }

    @Override
    protected void addPlayerInventorySlots(Inventory inventory, int offsetX) {
        this.cargoBridge = new ShipCargoMenuBridge(viewer);
        this.manualRepairContainer = new SimpleContainer(MANUAL_REPAIR_COUNT);
        int lower = offsetX / 2;
        this.cargoBridge.addPlayerAndCargoSlots(this::addSlot, inventory, 151 + lower, 165, 223);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) {
                int idx = row * 4 + col;
                addSlot(new ManualRepairSlot(manualRepairContainer, idx, 153 + col * 18, 53 + row * 18));
            }
        }
    }

    public int activeTab() { return activeTab; }
    public ShipCargoMenuBridge cargoBridge() { return cargoBridge; }
    public SimpleContainer manualRepairContainer() { return manualRepairContainer; }
    public long mirrorCoreGeneration() { return viewer.level().isClientSide ? clientCoreGeneration : PlayerRiggingRules.coreGeneration(viewer); }
    public long clientRepairQuoteId() { return viewer.level().isClientSide ? clientRepairQuoteId : lastIssuedQuoteId; }
    public @Nullable ResourceLocation mirrorShipId() { return clientShipId; }
    public int mirrorWeaponCapacity() { return clientWeaponCapacity; }
    public int mirrorEquipCapacity() { return clientEquipCapacity; }

    public ItemStack mirrorStack(int mirrorIndex) {
        if (mirrorIndex < 0 || mirrorIndex >= MIRROR_TOTAL) return ItemStack.EMPTY;
        return mirrorStacks[mirrorIndex];
    }

    public int pollPendingLayoutAckRevision() {
        int rev = pendingLayoutAckRev;
        pendingLayoutAckRev = -1;
        return rev;
    }

    public List<FactoryEntry> visibleEntries() { return visibleEntries(browse.filter); }

    public List<FactoryEntry> visibleEntries(FactoryFilter filter) {
        return FactoryCatalog.ALL.stream().filter(entry -> browse.all || machine.permitted(entry.id()))
                .filter(filter::matches).toList();
    }

    @Override protected FactoryBrowseState loadBrowse(CompoundTag tag) { return FactoryBrowseState.load(tag); }
    @Override public List<FactoryEntry> visible() { return visibleEntries(); }
    @Override public ResourceLocation entryId(FactoryEntry entry) { return entry.id(); }
    @Override public String targetKey() { return "Target"; }
    @Override public String translationPrefix() { return "gui.piranport.development_factory."; }
    @Override protected CustomPacketPayload syncPayload(CompoundTag data) { return new ManufacturingSyncPayload(containerId, data); }

    public static boolean isRepairableEquipment(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && EquipmentRules.definition(stack).isPresent()
                && stack.getMaxDamage() > 0
                && stack.getDamageValue() > 0;
    }

    private ItemStack[] readLiveMirrorStacks(ServerPlayer serverPlayer) {
        ItemStack[] live = new ItemStack[MIRROR_TOTAL];
        Arrays.fill(live, ItemStack.EMPTY);
        ItemStack core = PlayerRiggingRules.coreCopy(serverPlayer);
        if (core.isEmpty() || RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) return live;
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return live;
        var ship = shipOpt.get();
        for (int i = 0; i < ship.size().weapons() && i < MIRROR_WEAPON_COUNT; i++) {
            live[i] = PlayerRiggingRules.readRegionItem(serverPlayer, RiggingRegion.WEAPONS, i);
        }
        for (int i = 0; i < ship.size().equipment() && i < MIRROR_EQUIP_COUNT; i++) {
            live[MIRROR_WEAPON_COUNT + i] = PlayerRiggingRules.readRegionItem(serverPlayer, RiggingRegion.EQUIPMENT, i);
        }
        return live;
    }

    private ItemStack[] readLiveManualStacks() {
        ItemStack[] live = new ItemStack[MANUAL_REPAIR_COUNT];
        for (int i = 0; i < MANUAL_REPAIR_COUNT; i++) {
            live[i] = manualRepairContainer.getItem(i).copy();
        }
        return live;
    }

    private CompoundTag buildViewSyncTag(ServerPlayer serverPlayer, ItemStack[] liveMirror, long quoteId) {
        CompoundTag tag = new CompoundTag();
        tag.putByte("Tab", (byte) activeTab);
        tag.putBoolean("CargoView", cargoBridge.cargoViewActive());
        tag.putByte("CargoRow", (byte) cargoBridge.rowOffset());
        tag.putInt("CargoCap", cargoBridge.cargoCapacity());
        tag.putInt("LayoutRev", cargoBridge.layoutRevision());
        tag.putBoolean("AwaitingAck", cargoBridge.isAwaitingLayoutAck());
        tag.putLong("CoreGen", PlayerRiggingRules.coreGeneration(serverPlayer));
        if (activeTab == TAB_REPAIR && quoteId > 0L) {
            tag.putLong("QuoteId", quoteId);
        }
        ItemStack core = PlayerRiggingRules.coreCopy(serverPlayer);
        var shipOpt = !core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID
                ? RiggingCoreRules.definition(core) : java.util.Optional.<com.lex0v0.piranport.domain.ship.ShipDefinition>empty();
        if (shipOpt.isPresent()) {
            var ship = shipOpt.get();
            tag.putString("ShipId", ship.id().toString());
            tag.putInt("WeaponCap", ship.size().weapons());
            tag.putInt("EquipCap", ship.size().equipment());
            if (activeTab == TAB_REPAIR) {
                ListTag list = new ListTag();
                for (int i = 0; i < MIRROR_TOTAL; i++) {
                    ItemStack stack = liveMirror[i];
                    if (!stack.isEmpty()) {
                        CompoundTag entry = new CompoundTag();
                        entry.putByte("Slot", (byte) i);
                        entry.put("Item", stack.save(serverPlayer.registryAccess()));
                        list.add(entry);
                    }
                }
                tag.put("Mirror", list);
            }
        }
        return tag;
    }

    private int computeViewHash(ServerPlayer serverPlayer) {
        return Objects.hash(activeTab, cargoBridge.cargoViewActive(), cargoBridge.rowOffset(),
                cargoBridge.cargoCapacity(), cargoBridge.layoutRevision(), cargoBridge.isAwaitingLayoutAck(),
                PlayerRiggingRules.coreGeneration(serverPlayer));
    }

    private boolean repairTargetsDifferFromLastSent(ServerPlayer serverPlayer) {
        if (activeTab != TAB_REPAIR) return false;
        if (PlayerRiggingRules.coreGeneration(serverPlayer) != lastSentMirrorGen) return true;
        ItemStack[] live = readLiveMirrorStacks(serverPlayer);
        for (int i = 0; i < MIRROR_TOTAL; i++) {
            if (!ItemStack.matches(live[i], lastSentMirrorStacks[i])) return true;
        }
        for (int i = 0; i < MANUAL_REPAIR_COUNT; i++) {
            if (!ItemStack.matches(manualRepairContainer.getItem(i), lastSentManualStacks[i])) return true;
        }
        return false;
    }

    @Override
    protected boolean shouldForceSync(ServerPlayer server) {
        boolean cargoReconciled = cargoBridge.reconcileServerCore();
        if (cargoReconciled) {
            resetQuickCraft();
        }
        int viewHash = computeViewHash(server);
        return cargoReconciled || viewHash != lastSyncedViewHash || repairTargetsDifferFromLastSent(server);
    }

    @Override
    protected CompoundTag buildSyncTag(ServerPlayer server) {
        if (cargoBridge.reconcileServerCore()) {
            resetQuickCraft();
        }
        ItemStack[] liveMirror = activeTab == TAB_REPAIR ? readLiveMirrorStacks(server) : null;
        long issuedId = 0L;
        if (liveMirror != null) {
            long liveGen = PlayerRiggingRules.coreGeneration(server);
            ItemStack[] liveManual = readLiveManualStacks();
            ItemStack[] mirrorCopies = new ItemStack[MIRROR_TOTAL];
            for (int i = 0; i < MIRROR_TOTAL; i++) {
                mirrorCopies[i] = liveMirror[i].copy();
                lastSentMirrorStacks[i] = liveMirror[i].copy();
            }
            for (int i = 0; i < MANUAL_REPAIR_COUNT; i++) {
                lastSentManualStacks[i] = liveManual[i].copy();
            }
            lastSentMirrorGen = liveGen;
            issuedId = ++quoteSeq;
            lastIssuedQuoteId = issuedId;
            issuedQuotes.put(issuedId, new RepairQuoteSnapshot(liveGen, mirrorCopies, liveManual));
            while (issuedQuotes.size() > MAX_ISSUED_QUOTES) {
                var oldest = issuedQuotes.keySet().iterator().next();
                issuedQuotes.remove(oldest);
            }
        } else {
            lastSentMirrorGen = Long.MIN_VALUE;
            lastIssuedQuoteId = 0L;
            issuedQuotes.clear();
            Arrays.fill(lastSentMirrorStacks, ItemStack.EMPTY);
            Arrays.fill(lastSentManualStacks, ItemStack.EMPTY);
        }
        lastSyncedViewHash = computeViewHash(server);
        CompoundTag data = super.buildSyncTag(server);
        data.put(REPAIR_VIEW_TAG, buildViewSyncTag(server, liveMirror == null ? new ItemStack[MIRROR_TOTAL] : liveMirror, issuedId));
        return data;
    }

    @Override
    public void receiveState(CompoundTag data) {
        super.receiveState(data);
        if (!data.contains(REPAIR_VIEW_TAG, Tag.TAG_COMPOUND)) return;
        CompoundTag view = data.getCompound(REPAIR_VIEW_TAG);
        this.activeTab = view.getByte("Tab") == TAB_REPAIR ? TAB_REPAIR : TAB_BUILD;
        long coreGen = view.getLong("CoreGen");
        int cargoCap = view.getInt("CargoCap");
        int layoutRev = view.getInt("LayoutRev");
        this.cargoBridge.applyClientState(view.getBoolean("CargoView"), view.getByte("CargoRow"), cargoCap, coreGen, layoutRev);
        if (view.getBoolean("AwaitingAck")) {
            this.pendingLayoutAckRev = layoutRev;
        }
        this.clientCoreGeneration = coreGen;
        this.clientRepairQuoteId = view.contains("QuoteId", Tag.TAG_LONG) ? view.getLong("QuoteId") : 0L;
        this.clientShipId = view.contains("ShipId", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(view.getString("ShipId")) : null;
        this.clientWeaponCapacity = view.getInt("WeaponCap");
        this.clientEquipCapacity = view.getInt("EquipCap");
        Arrays.fill(this.mirrorStacks, ItemStack.EMPTY);
        if (view.contains("Mirror", Tag.TAG_LIST)) {
            ListTag list = view.getList("Mirror", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                int slot = entry.getByte("Slot") & 0xFF;
                if (slot < MIRROR_TOTAL && entry.contains("Item", Tag.TAG_COMPOUND)) {
                    this.mirrorStacks[slot] = ItemStack.parseOptional(viewer.registryAccess(), entry.getCompound("Item"));
                }
            }
        }
    }

    @Override
    protected void resetQuickCraft() {
        super.resetQuickCraft();
        serverDragType = -1;
        serverDragLayoutRev = -1;
        serverDragSlots.clear();
    }

    @Override
    public void handleAction(int action, CompoundTag data) {
        if (!stillValid(viewer) || viewer.level().isClientSide) return;
        if (action == ACTION_SET_TAB) {
            int nextTab = data.getByte("Tab") == TAB_REPAIR ? TAB_REPAIR : TAB_BUILD;
            resetQuickCraft();
            if (activeTab == TAB_REPAIR && nextTab == TAB_BUILD) {
                // 离页与关窗统一走原版工作台退回保底：优先退背包，背包装不下原地掉落，绝不阻止切页。
                clearContainer(viewer, manualRepairContainer);
            }
            activeTab = nextTab;
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
            return;
        }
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
        if (action == ACTION_EXECUTE_REPAIR) {
            if (!viewer.isSpectator() && activeTab == TAB_REPAIR && viewer instanceof ServerPlayer serverPlayer) {
                handleRepairAction(serverPlayer, data);
            }
            lastSyncedViewHash = Integer.MIN_VALUE;
            sentRevision = Long.MIN_VALUE;
            broadcastChanges();
            return;
        }
        super.handleAction(action, data);
    }

    private void handleRepairAction(ServerPlayer player, CompoundTag data) {
        long quoteId = data.getLong("QuoteId");
        RepairQuoteSnapshot quote = issuedQuotes.get(quoteId);
        if (quote == null) return;
        long expectedGen = data.getLong("CoreGen");
        List<PlayerRiggingRules.EquippedRepairTarget> eqTargets = new ArrayList<>();
        if (data.contains("Equipped", Tag.TAG_LIST)) {
            ListTag list = data.getList("Equipped", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag item = list.getCompound(i);
                int regOrd = item.getByte("Region") & 0xFF;
                RiggingRegion region = regOrd == RiggingRegion.WEAPONS.ordinal() ? RiggingRegion.WEAPONS
                        : regOrd == RiggingRegion.EQUIPMENT.ordinal() ? RiggingRegion.EQUIPMENT : null;
                int slotIdx = item.getByte("Slot") & 0xFF;
                ResourceLocation modelId = ResourceLocation.tryParse(item.getString("Model"));
                if (region == null || modelId == null) return;
                int mirrorIdx = region == RiggingRegion.WEAPONS ? slotIdx : MIRROR_WEAPON_COUNT + slotIdx;
                if (mirrorIdx < 0 || mirrorIdx >= MIRROR_TOTAL) return;
                ItemStack quoted = quote.equipped()[mirrorIdx];
                if (quoted == null || quoted.isEmpty()) return;
                eqTargets.add(new PlayerRiggingRules.EquippedRepairTarget(
                        region, slotIdx, modelId, item.getInt("Damage"), quoted));
            }
        }
        if (!eqTargets.isEmpty() && expectedGen != quote.coreGen()) return;
        List<DevelopmentFactoryBlockEntity.ManualRepairTarget> manTargets = new ArrayList<>();
        if (data.contains("Manual", Tag.TAG_LIST)) {
            ListTag list = data.getList("Manual", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag item = list.getCompound(i);
                int slotIdx = item.getByte("Slot") & 0xFF;
                ResourceLocation modelId = ResourceLocation.tryParse(item.getString("Model"));
                if (modelId == null || slotIdx < 0 || slotIdx >= MANUAL_REPAIR_COUNT) return;
                ItemStack quoted = quote.manual()[slotIdx];
                if (quoted == null || quoted.isEmpty()) return;
                manTargets.add(new DevelopmentFactoryBlockEntity.ManualRepairTarget(
                        slotIdx, modelId, item.getInt("Damage"), quoted));
            }
        }
        if (factory.executeAtomicRepair(player, expectedGen, eqTargets, manualRepairContainer, manTargets)) {
            issuedQuotes.remove(quoteId);
        }
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!player.level().isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (cargoBridge.reconcileServerCore()) {
                resetQuickCraft();
                lastSyncedViewHash = Integer.MIN_VALUE;
                broadcastChanges();
                sendAllDataToRemote();
                if (index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END) return;
            }
            // 布局切换/翻页等待客户端确认期间拦截视口相关旧包，杜绝翻页瞬间的错槽读写。
            if (cargoBridge.isAwaitingLayoutAck()) {
                boolean touchesViewport = (index >= PLAYER_SLOTS_START && index < CARGO_SLOTS_END)
                        || type == ClickType.PICKUP_ALL
                        || type == ClickType.QUICK_CRAFT
                        || type == ClickType.QUICK_MOVE;
                if (touchesViewport) {
                    if (type == ClickType.QUICK_CRAFT) resetQuickCraft();
                    sendAllDataToRemote();
                    return;
                }
            }
            // 拦截拖拽状态机：绑定当前布局版本并在单槽拖拽释放时显式重入 clicked()，禁止原版 private doClick 绕过舰仓事务。
            if (type == ClickType.QUICK_CRAFT) {
                int header = getQuickcraftHeader(button);
                if (header == 0) {
                    resetQuickCraft();
                    int dragType = getQuickcraftType(button);
                    boolean validStart = !getCarried().isEmpty() && isValidQuickcraftType(dragType, player);
                    super.clicked(index, button, type, player);
                    if (validStart) {
                        serverDragType = dragType;
                        serverDragLayoutRev = cargoBridge.layoutRevision();
                    }
                    return;
                }
                if (header == 1) {
                    if (serverDragType < 0 || serverDragLayoutRev != cargoBridge.layoutRevision()
                            || index < 0 || index >= slots.size() || !slots.get(index).isActive()) {
                        resetQuickCraft();
                        sendAllDataToRemote();
                        return;
                    }
                    Slot targetSlot = slots.get(index);
                    ItemStack carried = getCarried();
                    boolean eligible = !carried.isEmpty()
                            && canItemQuickReplace(targetSlot, carried, true)
                            && targetSlot.mayPlace(carried)
                            && (serverDragType == 2 || carried.getCount() > serverDragSlots.size())
                            && canDragTo(targetSlot);
                    super.clicked(index, button, type, player);
                    if (eligible && !serverDragSlots.contains(index)) {
                        serverDragSlots.add(index);
                    }
                    return;
                }
                if (header == 2) {
                    if (serverDragType < 0 || serverDragLayoutRev != cargoBridge.layoutRevision() || getCarried().isEmpty()) {
                        resetQuickCraft();
                        sendAllDataToRemote();
                        return;
                    }
                    if (serverDragSlots.size() == 1) {
                        int targetIdx = serverDragSlots.getFirst();
                        int dragBtn = serverDragType;
                        resetQuickCraft();
                        this.clicked(targetIdx, dragBtn, ClickType.PICKUP, player);
                        return;
                    }
                    for (int slotIdx : serverDragSlots) {
                        if (slotIdx < 0 || slotIdx >= slots.size() || !slots.get(slotIdx).isActive()) {
                            resetQuickCraft();
                            sendAllDataToRemote();
                            return;
                        }
                    }
                    super.clicked(index, button, type, player);
                    return;
                }
                resetQuickCraft();
                return;
            }
            // 严禁对任何当前隐藏（非活跃）槽位执行点击、拖拽、数字键交换或 Shift-点击，彻底封堵旧包操作隐藏槽。
            if (index >= 0 && index < slots.size() && !slots.get(index).isActive()) {
                sendAllDataToRemote();
                return;
            }
            // 舰仓视口槽单次点击事务：兼容 Bundle 等原地改组件物品并防套娃核心，校验失败整笔回滚光标/交换槽。
            if ((type == ClickType.PICKUP || type == ClickType.SWAP)
                    && index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END
                    && slots.get(index) instanceof ShipCargoMenuBridge.ViewportCargoSlot cargoSlot) {
                long beforeGen = PlayerRiggingRules.coreGeneration(serverPlayer);
                int beforeBacking = cargoSlot.backingSlot();
                ItemStack beforeSlot = cargoSlot.getItem().copy();
                ItemStack beforeCarried = getCarried().copy();
                int swapSlot = (type == ClickType.SWAP && button >= 0 && button < player.getInventory().getContainerSize()) ? button : -1;
                ItemStack beforeSwapStack = swapSlot >= 0 ? player.getInventory().getItem(swapSlot).copy() : ItemStack.EMPTY;
                cargoSlot.beginTransaction(beforeSlot);
                ItemStack afterSlot;
                try {
                    super.clicked(index, button, type, player);
                    afterSlot = cargoSlot.finishTransaction();
                } catch (RuntimeException ex) {
                    cargoSlot.finishTransaction();
                    setCarried(beforeCarried);
                    if (swapSlot >= 0) {
                        player.getInventory().setItem(swapSlot, beforeSwapStack);
                        player.getInventory().setChanged();
                    }
                    sendAllDataToRemote();
                    throw ex;
                }
                if (!ItemStack.matches(beforeSlot, afterSlot)) {
                    boolean committed = PlayerRiggingRules.coreGeneration(serverPlayer) == beforeGen
                            && (afterSlot.isEmpty() || (RiggingSlotRules.accepts(RiggingRegion.CARGO, afterSlot)
                                    && afterSlot.getCount() <= cargoSlot.getMaxStackSize(afterSlot)))
                            && PlayerRiggingRules.setRegionItem(serverPlayer, RiggingRegion.CARGO, beforeBacking, afterSlot, true);
                    if (!committed) {
                        setCarried(beforeCarried);
                        if (swapSlot >= 0) {
                            player.getInventory().setItem(swapSlot, beforeSwapStack);
                            player.getInventory().setChanged();
                        }
                        sendAllDataToRemote();
                    }
                }
                return;
            }
        } else if (index >= 0 && index < slots.size() && !slots.get(index).isActive()) {
            return;
        }
        super.clicked(index, button, type, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && !cargoBridge.isAwaitingLayoutAck() && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.isActive() && !cargoBridge.isAwaitingLayoutAck() && super.canDragTo(slot);
    }

    @Override
    public void removed(Player player) {
        if (!player.level().isClientSide) {
            clearContainer(player, manualRepairContainer);
        }
        super.removed(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!player.level().isClientSide && cargoBridge.isAwaitingLayoutAck()) return ItemStack.EMPTY;
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.isActive()) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) return ItemStack.EMPTY;

        // 1. 从机器槽（0..13）或手动维修槽（86..97）Shift-点击：送往当前可见视图（背包或整座舰仓），绝不跨面板串栏。
        if (index < MACHINE_SLOTS || (index >= MANUAL_SLOTS_START && index < MANUAL_SLOTS_END)) {
            int count = index < MACHINE_SLOTS ? Math.min(original.getCount(), machine.extractable(index)) : original.getCount();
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

        // 2. 从当前可见的玩家背包（14..49）或舰仓视口（50..85）Shift-点击进入设施目标槽。
        boolean fromCargo = index >= CARGO_SLOTS_START && index < CARGO_SLOTS_END;
        ItemStack remaining = original.copy();
        if (activeTab == TAB_REPAIR) {
            if (isRepairableEquipment(remaining)) {
                moveItemStackTo(remaining, MANUAL_SLOTS_START, MANUAL_SLOTS_END, false);
            } else if (ManufacturingMaterials.accepts(remaining)) {
                for (int i = ManufacturingBlockEntity.CACHE_START; i < MACHINE_SLOTS && !remaining.isEmpty(); i++) {
                    remaining = machine.menuInventory().insertItem(i, remaining, false);
                }
            } else if (!fromCargo) {
                if (index < PLAYER_SLOTS_START + 27) moveItemStackTo(remaining, PLAYER_SLOTS_START + 27, PLAYER_SLOTS_END, false);
                else moveItemStackTo(remaining, PLAYER_SLOTS_START, PLAYER_SLOTS_START + 27, false);
            }
        } else {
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
        }

        if (remaining.getCount() == original.getCount()) return ItemStack.EMPTY;
        source.set(remaining);
        source.setChanged();
        source.onTake(player, original);
        return original;
    }

    // 瞬态手动维修槽：仅在维修页签激活，且严格只接受不满耐久的合法装备。
    private final class ManualRepairSlot extends Slot {
        ManualRepairSlot(SimpleContainer container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean isActive() {
            return activeTab == TAB_REPAIR;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return activeTab == TAB_REPAIR && isRepairableEquipment(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
