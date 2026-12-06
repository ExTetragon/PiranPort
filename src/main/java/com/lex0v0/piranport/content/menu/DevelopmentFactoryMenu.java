package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.DevelopmentFactoryBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryFilter;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingSlotRules;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.content.recipe.FactoryEntry;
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

// 开发工厂菜单：三页签（装备开发 + 瞬态装备维修 + 瞬态装备解体），挂载 3×4 瞬态装备槽与共享底部「物品栏｜舰仓」桥接。
public final class DevelopmentFactoryMenu extends ManufacturingMenu<DevelopmentFactoryBlockEntity, FactoryBrowseState, FactoryEntry> {
    public static final int TAB_BUILD = 0;
    public static final int TAB_REPAIR = 1;
    public static final int TAB_DISMANTLE = 2;
    public static final int ACTION_SET_TAB = 10;
    public static final int ACTION_SET_CARGO_VIEW = CargoBridgeHost.ACTION_SET_CARGO_VIEW;
    public static final int ACTION_SET_CARGO_ROW = CargoBridgeHost.ACTION_SET_CARGO_ROW;
    public static final int ACTION_EXECUTE_REPAIR = 13;
    public static final int ACTION_EXECUTE_DISMANTLE = 15;

    public static final int MANUAL_REPAIR_COUNT = 12;
    public static final int MANUAL_SLOTS_START = CARGO_SLOTS_END;
    public static final int MANUAL_SLOTS_END = MANUAL_SLOTS_START + MANUAL_REPAIR_COUNT;

    public static final int MIRROR_WEAPON_COUNT = 6;
    public static final int MIRROR_EQUIP_COUNT = 4;
    public static final int MIRROR_TOTAL = MIRROR_WEAPON_COUNT + MIRROR_EQUIP_COUNT;

    private static final String REPAIR_VIEW_TAG = "PiranRepairView";

    public final DevelopmentFactoryBlockEntity factory;
    private SimpleContainer manualRepairContainer;
    private int activeTab = TAB_BUILD;

    // 客户端镜像缓存（只读展示身上 6 武器 + 4 设备，绝不直接写入核心）与现行工程效果快照。
    private final ItemStack[] mirrorStacks = new ItemStack[MIRROR_TOTAL];
    private @Nullable ResourceLocation clientShipId;
    private int clientWeaponCapacity;
    private int clientEquipCapacity;
    private byte clientLockedAircraftMask;
    private int clientPrecisionLevel;
    private int clientDismantleLevel;
    private double clientRepairCostDelta;
    private double clientSalvageMetalBonus;
    private double clientSalvageBpT2;
    private double clientSalvageBpT3;
    private double clientSalvageBpT4;

    public DevelopmentFactoryMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer, DevelopmentFactoryBlockEntity.class));
        readClientBrowse(buffer);
    }

    public DevelopmentFactoryMenu(int id, Inventory inventory, DevelopmentFactoryBlockEntity factory) {
        super(ModMenus.DEVELOPMENT_FACTORY.get(), id, inventory, factory, 36);
        this.factory = factory;
        Arrays.fill(this.mirrorStacks, ItemStack.EMPTY);
        normalizeBrowse();
    }

    @Override
    protected boolean isBuildTabActive() {
        return activeTab == TAB_BUILD;
    }

    @Override
    protected void addPlayerInventorySlots(Inventory inventory, int offsetX) {
        super.addPlayerInventorySlots(inventory, offsetX);
        this.manualRepairContainer = new SimpleContainer(MANUAL_REPAIR_COUNT);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) {
                int idx = row * 4 + col;
                addSlot(new ManualRepairSlot(manualRepairContainer, idx, 153 + col * 18, 53 + row * 18));
            }
        }
    }

    public int activeTab() { return activeTab; }
    public SimpleContainer manualRepairContainer() { return manualRepairContainer; }
    public long mirrorCoreGeneration() { return observedCoreGeneration(); }
    public @Nullable ResourceLocation mirrorShipId() { return clientShipId; }
    public int mirrorWeaponCapacity() { return clientWeaponCapacity; }
    public int mirrorEquipCapacity() { return clientEquipCapacity; }
    public int clientPrecisionLevel() { return clientPrecisionLevel; }
    public int clientDismantleLevel() { return clientDismantleLevel; }
    public double clientRepairCostDelta() { return clientRepairCostDelta; }
    public double clientSalvageMetalBonus() { return clientSalvageMetalBonus; }
    public double clientSalvageBlueprintBonus(NavalTier tier) {
        if (tier == null) return 0.0;
        return switch (tier) {
            case T2 -> clientSalvageBpT2;
            case T3 -> clientSalvageBpT3;
            case T4 -> clientSalvageBpT4;
            default -> 0.0;
        };
    }

    public ItemStack mirrorStack(int mirrorIndex) {
        if (mirrorIndex < 0 || mirrorIndex >= MIRROR_TOTAL) return ItemStack.EMPTY;
        return mirrorStacks[mirrorIndex];
    }

    public List<FactoryEntry> visibleEntries() { return visibleEntries(browse.filter); }

    public List<FactoryEntry> visibleEntries(FactoryFilter filter) {
        return FactoryCatalog.ALL.stream()
                .filter(entry -> machine.recipe(entry.id()) != null)
                .filter(entry -> browse.all || machine.permitted(entry.id()))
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

    public static boolean isDismantlableEquipment(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && EquipmentRules.definition(stack).isPresent()
                && stack.getMaxDamage() > 0;
    }

    public boolean isMirrorSlotLockedByAircraft(int mirrorIndex) {
        return mirrorIndex >= 0 && mirrorIndex < MIRROR_WEAPON_COUNT
                && ((clientLockedAircraftMask & (1 << mirrorIndex)) != 0);
    }

    private ItemStack[] readLiveMirrorStacks(ServerPlayer serverPlayer) {
        ItemStack[] live = new ItemStack[MIRROR_TOTAL];
        Arrays.fill(live, ItemStack.EMPTY);
        ItemStack core = PlayerRiggingRules.coreCopy(serverPlayer);
        if (core.isEmpty() || RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) return live;
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return live;
        var ship = shipOpt.get();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int wSlots = Math.min(Math.min(ship.size().weapons(), MIRROR_WEAPON_COUNT), weaponInv.getSlots());
        for (int i = 0; i < wSlots; i++) {
            live[i] = weaponInv.getStackInSlot(i).copy();
        }
        var equipInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        int eSlots = Math.min(Math.min(ship.size().equipment(), MIRROR_EQUIP_COUNT), equipInv.getSlots());
        for (int i = 0; i < eSlots; i++) {
            live[MIRROR_WEAPON_COUNT + i] = equipInv.getStackInSlot(i).copy();
        }
        return live;
    }

    private CompoundTag buildViewSyncTag(ServerPlayer serverPlayer, ItemStack[] liveMirror) {
        CompoundTag tag = new CompoundTag();
        tag.putByte("Tab", (byte) activeTab);
        writeBaseCargoViewFields(tag, serverPlayer);
        var bonuses = EngineeringAttributeApplier.bonusesFor(serverPlayer, null);
        tag.putByte("PrecisionLv", (byte) bonuses.level(EngineeringTechMath.PRECISION_MAINTENANCE));
        tag.putByte("DismantleLv", (byte) bonuses.level(EngineeringTechMath.RIGGING_DISMANTLING));
        tag.putDouble("RepairCostDelta", bonuses.effectValue("repair_cost"));
        tag.putDouble("SalvageMetalBonus", bonuses.effectValue("salvage_metal"));
        tag.putDouble("SalvageBpT2", bonuses.salvageBlueprintBonus(NavalTier.T2));
        tag.putDouble("SalvageBpT3", bonuses.salvageBlueprintBonus(NavalTier.T3));
        tag.putDouble("SalvageBpT4", bonuses.salvageBlueprintBonus(NavalTier.T4));
        ItemStack core = PlayerRiggingRules.coreCopy(serverPlayer);
        var shipOpt = !core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID
                ? RiggingCoreRules.definition(core) : java.util.Optional.<com.lex0v0.piranport.domain.ship.ShipDefinition>empty();
        if (shipOpt.isPresent()) {
            var ship = shipOpt.get();
            tag.putString("ShipId", ship.id().toString());
            tag.putInt("WeaponCap", ship.size().weapons());
            tag.putInt("EquipCap", ship.size().equipment());
            byte lockedMask = 0;
            for (int i = 0; i < MIRROR_WEAPON_COUNT; i++) {
                if (com.lex0v0.piranport.rigging.RiggingTransformRules.isSlotLockedByDeployedAircraft(
                        serverPlayer, RiggingRegion.WEAPONS, i)) {
                    lockedMask |= (byte) (1 << i);
                }
            }
            tag.putByte("LockedMask", lockedMask);
            if (activeTab == TAB_REPAIR && liveMirror != null) {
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

    @Override
    protected int computeViewHash(ServerPlayer serverPlayer) {
        byte lockedMask = 0;
        for (int i = 0; i < MIRROR_WEAPON_COUNT; i++) {
            if (com.lex0v0.piranport.rigging.RiggingTransformRules.isSlotLockedByDeployedAircraft(
                    serverPlayer, RiggingRegion.WEAPONS, i)) {
                lockedMask |= (byte) (1 << i);
            }
        }
        var bonuses = EngineeringAttributeApplier.bonusesFor(serverPlayer, null);
        return Objects.hash(activeTab, super.computeViewHash(serverPlayer), lockedMask,
                NpcCatalog.revision(),
                bonuses.level(EngineeringTechMath.PRECISION_MAINTENANCE),
                bonuses.level(EngineeringTechMath.RIGGING_DISMANTLING),
                Double.hashCode(bonuses.effectValue("repair_cost")),
                Double.hashCode(bonuses.effectValue("salvage_metal")),
                Double.hashCode(bonuses.salvageBlueprintBonus(NavalTier.T2)),
                Double.hashCode(bonuses.salvageBlueprintBonus(NavalTier.T3)),
                Double.hashCode(bonuses.salvageBlueprintBonus(NavalTier.T4)));
    }

    @Override
    protected boolean hasExtraDirtyState(ServerPlayer serverPlayer) {
        return activeTab == TAB_REPAIR && serverPlayer.tickCount % 5 == 0;
    }

    @Override
    protected CompoundTag buildSyncTag(ServerPlayer server) {
        ItemStack[] liveMirror = activeTab == TAB_REPAIR ? readLiveMirrorStacks(server) : null;
        CompoundTag data = super.buildSyncTag(server);
        data.put(REPAIR_VIEW_TAG, buildViewSyncTag(server, liveMirror));
        return data;
    }

    @Override
    public void receiveState(CompoundTag data) {
        super.receiveState(data);
        if (!data.contains(REPAIR_VIEW_TAG, Tag.TAG_COMPOUND)) return;
        CompoundTag view = data.getCompound(REPAIR_VIEW_TAG);
        int rawTab = view.getByte("Tab");
        this.activeTab = (rawTab == TAB_REPAIR || rawTab == TAB_DISMANTLE) ? rawTab : TAB_BUILD;
        applyBaseCargoViewFields(view);
        this.clientPrecisionLevel = view.contains("PrecisionLv", Tag.TAG_BYTE) ? Math.clamp(view.getByte("PrecisionLv"), 0, 3) : 0;
        this.clientDismantleLevel = view.contains("DismantleLv", Tag.TAG_BYTE) ? Math.clamp(view.getByte("DismantleLv"), 0, 3) : 0;
        this.clientRepairCostDelta = view.contains("RepairCostDelta", Tag.TAG_DOUBLE) ? view.getDouble("RepairCostDelta") : -0.10 * this.clientPrecisionLevel;
        this.clientSalvageMetalBonus = view.contains("SalvageMetalBonus", Tag.TAG_DOUBLE) ? view.getDouble("SalvageMetalBonus") : 0.10 * this.clientDismantleLevel;
        this.clientSalvageBpT2 = view.contains("SalvageBpT2", Tag.TAG_DOUBLE) ? view.getDouble("SalvageBpT2") : 0.10 * this.clientDismantleLevel;
        this.clientSalvageBpT3 = view.contains("SalvageBpT3", Tag.TAG_DOUBLE) ? view.getDouble("SalvageBpT3") : (this.clientDismantleLevel == 3 ? 0.50 : 0.15 * this.clientDismantleLevel);
        this.clientSalvageBpT4 = view.contains("SalvageBpT4", Tag.TAG_DOUBLE) ? view.getDouble("SalvageBpT4") : 0.20 * this.clientDismantleLevel;
        this.clientShipId = view.contains("ShipId", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(view.getString("ShipId")) : null;
        this.clientWeaponCapacity = view.getInt("WeaponCap");
        this.clientEquipCapacity = view.getInt("EquipCap");
        this.clientLockedAircraftMask = view.contains("LockedMask", Tag.TAG_BYTE) ? view.getByte("LockedMask") : 0;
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
    public void handleAction(int action, CompoundTag data) {
        if (!stillValid(viewer) || viewer.level().isClientSide) return;
        if (action == ACTION_SET_TAB) {
            int rawTab = data.getByte("Tab");
            int nextTab = (rawTab == TAB_REPAIR || rawTab == TAB_DISMANTLE) ? rawTab : TAB_BUILD;
            resetQuickCraft();
            if (nextTab != activeTab && (activeTab == TAB_REPAIR || activeTab == TAB_DISMANTLE)) {
                clearContainer(viewer, manualRepairContainer);
            }
            activeTab = nextTab;
            lastSyncedViewHash = Integer.MIN_VALUE;
            broadcastChanges();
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
        if (action == ACTION_EXECUTE_DISMANTLE) {
            if (!viewer.isSpectator() && activeTab == TAB_DISMANTLE && viewer instanceof ServerPlayer serverPlayer) {
                handleDismantleAction(serverPlayer, data);
            }
            lastSyncedViewHash = Integer.MIN_VALUE;
            sentRevision = Long.MIN_VALUE;
            broadcastChanges();
            return;
        }
        super.handleAction(action, data);
    }

    private void handleRepairAction(ServerPlayer player, CompoundTag data) {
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
                if (region == null) return;
                eqTargets.add(new PlayerRiggingRules.EquippedRepairTarget(region, slotIdx));
            }
        }
        List<Integer> manSlots = readManualSlots(data);
        factory.executeAtomicRepair(player, expectedGen, eqTargets, manualRepairContainer, manSlots);
    }

    private void handleDismantleAction(ServerPlayer player, CompoundTag data) {
        factory.executeAtomicDismantle(player, manualRepairContainer, readManualSlots(data));
    }

    private static List<Integer> readManualSlots(CompoundTag data) {
        List<Integer> slots = new ArrayList<>();
        if (data.contains("ManualSlots", Tag.TAG_INT_ARRAY)) {
            for (int idx : data.getIntArray("ManualSlots")) slots.add(idx);
        } else if (data.contains("Manual", Tag.TAG_LIST)) {
            ListTag list = data.getList("Manual", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                slots.add(list.getCompound(i).getByte("Slot") & 0xFF);
            }
        }
        return slots;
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
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.isActive()) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) return ItemStack.EMPTY;

        // 1. 从机器槽（0..13）或手动维修槽（86..97）Shift-点击：送往当前可见视图（背包或整座舰仓），绝不跨面板串栏。
        if (index < MACHINE_SLOTS || (index >= MANUAL_SLOTS_START && index < MANUAL_SLOTS_END)) {
            int count = index < MACHINE_SLOTS ? Math.min(original.getCount(), machine.extractable(index)) : original.getCount();
            if (count == 0) return ItemStack.EMPTY;
            return moveToVisibleBottomPanel(player, source, original, count) ? original : ItemStack.EMPTY;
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
        } else if (activeTab == TAB_DISMANTLE) {
            if (isDismantlableEquipment(remaining)) {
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

    // 瞬态装备槽：维修页只接受损耐久装备，解体页接受所有已初始化耐久装备（含满耐久与损毁）。
    private final class ManualRepairSlot extends Slot {
        ManualRepairSlot(SimpleContainer container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean isActive() {
            return activeTab == TAB_REPAIR || activeTab == TAB_DISMANTLE;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (activeTab == TAB_REPAIR) return isRepairableEquipment(stack);
            if (activeTab == TAB_DISMANTLE) return isDismantlableEquipment(stack);
            return false;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
