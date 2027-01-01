package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.blockentity.DevelopmentFactoryBlockEntity.DismantleSummary;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.registry.ModItems;
import static com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle.outline;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.content.blockentity.DevelopmentFactoryBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryFilter;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.content.recipe.FactoryEntry;
import com.lex0v0.piranport.util.ClassificationText;
import com.lex0v0.piranport.util.ManufacturingText;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// 开发工厂界面：支持「装备开发」「装备维修」「装备解体」三页签及底部「物品栏｜舰仓」切换。
public final class DevelopmentFactoryScreen extends ManufacturingScreen<DevelopmentFactoryMenu, FactoryEntry, FactoryFilter, FactoryFilterDialog> {
    private static final Layout LAYOUT = new Layout(36, List.of("tab_build", "tab_repair", "tab_dismantle"), 48, 114, 112,
            GuideHelpButtonSupport.Target.DEVELOPMENT);
    private static final int CYAN = NavalGuiTheme.CYAN, GOLD = NavalGuiTheme.GOLD, RED = NavalGuiTheme.RED, SUBTLE = NavalGuiTheme.TEXT_DIM;
    private final UiFrame.InPlaceConfirm dismantleConfirm = new UiFrame.InPlaceConfirm();

    private final boolean[] selectedMirror = new boolean[DevelopmentFactoryMenu.MIRROR_TOTAL];
    private final boolean[] knownDamaged = new boolean[DevelopmentFactoryMenu.MIRROR_TOTAL];
    private long trackedCoreGeneration = Long.MIN_VALUE;
    private int lastTrackedTab = -1;
    private RepairActionButton selectAllButton;
    private RepairActionButton repairButton;
    private RepairActionButton trophyRefitButton;
    private RepairActionButton dismantleButton;

    public DevelopmentFactoryScreen(DevelopmentFactoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LAYOUT);
        menu.manualRepairContainer().addListener(container -> dismantleConfirm.clear());
    }

    @Override protected ManufacturingBlockEntity<DevelopmentFactoryRecipe, ?> machine() { return menu.factory; }
    @Override protected FactoryEntry entry(ResourceLocation id) { return FactoryCatalog.byId(id); }
    @Override protected FactoryEntry outputEntry() { return FactoryCatalog.definition(menu.factory.stack(DevelopmentFactoryBlockEntity.OUTPUT_SLOT)).orElse(null); }
    @Override protected String translationKey(FactoryEntry entry) { return entry.translationKey(); }
    @Override protected @org.jetbrains.annotations.Nullable NavalTier entryTier(FactoryEntry entry) {
        return EquipmentDefinitions.find(entry.id()).map(EquipmentDefinition::tier).orElse(null);
    }
    @Override protected Component classification(FactoryEntry entry) {
        return EquipmentDefinitions.find(entry.id()).map(ClassificationText::equipment)
                .orElseGet(() -> ClassificationText.equipment(entry.category()));
    }
    @Override protected List<FactoryEntry> visible(FactoryFilter filter) { return menu.visibleEntries(filter); }
    @Override protected FactoryFilter currentFilter() { return menu.browse.filter; }
    @Override protected void applyFilter(FactoryFilter filter) { menu.browse.filter = filter; }
    @Override protected FactoryFilter emptyFilter() { return FactoryFilter.NONE; }
    @Override protected FactoryFilterDialog openDialog(FactoryFilter initial) {
        return new FactoryFilterDialog(font, dialogCenterX(), dialogCenterY(), initial, menu.browse.all,
                value -> menu.visibleEntries(value).size(), this::filterApplied, this::closeFilter);
    }

    @Override protected boolean isTabUnlocked(int tabIndex) {
        return tabIndex == DevelopmentFactoryMenu.TAB_BUILD
                || tabIndex == DevelopmentFactoryMenu.TAB_REPAIR
                || tabIndex == DevelopmentFactoryMenu.TAB_DISMANTLE;
    }
    @Override protected int activeTabIndex() { return menu.activeTab(); }

    @Override
    protected Component activeHeaderTitle() {
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR) return tr("repair.title");
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_DISMANTLE) return tr("dismantle.title");
        return title;
    }

    @Override
    protected void onTabSelected(int tabIndex) {
        if (menu.activeTab() == tabIndex) return;
        dismantleConfirm.clear();
        CompoundTag data = new CompoundTag();
        data.putByte("Tab", (byte) tabIndex);
        action(DevelopmentFactoryMenu.ACTION_SET_TAB, data);
    }

    @Override
    protected void initCustomWidgets() {
        selectAllButton = addRenderableWidget(new RepairActionButton(leftPos + 104, topPos + 27, 28, 11, tr("repair.select_all"), b -> toggleSelectAllEquipped(), false));
        repairButton = addRenderableWidget(new RepairActionButton(leftPos + 240, topPos + 92, 136, 18, tr("repair.action"), b -> submitRepair(), true));
        trophyRefitButton = addRenderableWidget(new RepairActionButton(leftPos + 240, topPos + 114, 136, 18, tr("repair.trophy_refit"), b -> submitTrophyRefit(), false));
        dismantleButton = addRenderableWidget(new RepairActionButton(leftPos + 240, topPos + 92, 136, 18, tr("dismantle.action"), b -> submitDismantle(), true));
    }

    @Override
    protected void refreshCustomWidgets(boolean modal) {
        syncMirrorSelectionState();
        boolean repairTab = menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR;
        boolean dismantleTab = menu.activeTab() == DevelopmentFactoryMenu.TAB_DISMANTLE;
        if (selectAllButton != null) {
            int damaged = countDamagedEquipped();
            int selected = countSelectedEquipped();
            selectAllButton.visible = repairTab;
            selectAllButton.active = repairTab && !modal && damaged > 0;
            selectAllButton.setMessage(tr(selected >= damaged && damaged > 0 ? "repair.clear_all" : "repair.select_all"));
        }
        if (repairButton != null) {
            RepairSummary summary = computeRepairSummary();
            boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
            boolean affordable = creative || canAfford(summary.cost);
            repairButton.visible = repairTab;
            repairButton.setMessage(tr("repair.action"));
            repairButton.active = repairTab && !modal && minecraft != null && minecraft.player != null
                    && !minecraft.player.isSpectator() && summary.totalCount > 0 && affordable;
        }
        if (trophyRefitButton != null) {
            int refitCount = totalRefitCount();
            int trophyCost = com.lex0v0.piranport.rigging.PlayerRiggingRules.computeRefitTrophyCost(refitCount);
            boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
            boolean canAffordTrophy = creative || menu.clientTrophyCount() >= trophyCost;
            trophyRefitButton.visible = repairTab;
            trophyRefitButton.setMessage(tr("repair.trophy_refit"));
            trophyRefitButton.active = repairTab && !modal && minecraft != null && minecraft.player != null
                    && !minecraft.player.isSpectator() && refitCount > 0 && canAffordTrophy;
        }
        if (dismantleButton != null) {
            DismantleSummary dSummary = computeDismantleSummary();
            long nowMs = Util.getMillis();
            boolean canDismantle = dismantleTab && !modal && minecraft != null && minecraft.player != null
                    && !minecraft.player.isSpectator() && dSummary.count() > 0 && dSummary.canReturnMetals();
            if (!canDismantle) {
                dismantleConfirm.clear();
            }
            boolean armed = canDismantle && dismantleConfirm.isArmed(dSummary.count(), nowMs);
            dismantleButton.visible = dismantleTab;
            dismantleButton.confirming = armed;
            dismantleButton.setMessage(armed ? Component.translatable("gui.piranport.ui.confirm_dismantle") : tr("dismantle.action"));
            dismantleButton.active = canDismantle;
        }
    }

    private void syncMirrorSelectionState() {
        long gen = menu.mirrorCoreGeneration();
        int tab = menu.activeTab();
        boolean resetAll = gen != trackedCoreGeneration || (tab == DevelopmentFactoryMenu.TAB_REPAIR && lastTrackedTab != DevelopmentFactoryMenu.TAB_REPAIR);
        trackedCoreGeneration = gen;
        lastTrackedTab = tab;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            boolean locked = menu.isMirrorSlotLockedByAircraft(i);
            boolean dmg = !locked && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i));
            if (resetAll) {
                selectedMirror[i] = dmg;
            } else if (!dmg) {
                selectedMirror[i] = false;
            } else if (!knownDamaged[i]) {
                // 新受损件默认自动勾选。
                selectedMirror[i] = true;
            }
            knownDamaged[i] = dmg;
        }
    }

    private void toggleSelectAllEquipped() {
        int damaged = countDamagedEquipped();
        if (damaged <= 0) return;
        boolean selectAll = countSelectedEquipped() < damaged;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            selectedMirror[i] = selectAll && !menu.isMirrorSlotLockedByAircraft(i)
                    && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i));
        }
    }

    private void submitRepair() {
        CompoundTag payload = new CompoundTag();
        payload.putLong("CoreGen", menu.mirrorCoreGeneration());
        ListTag equippedList = new ListTag();
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (!selectedMirror[i] || menu.isMirrorSlotLockedByAircraft(i)) continue;
            ItemStack stack = menu.mirrorStack(i);
            if (!DevelopmentFactoryMenu.isRepairableEquipment(stack)) continue;
            CompoundTag item = new CompoundTag();
            boolean weapon = i < DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT;
            item.putByte("Region", (byte) (weapon ? RiggingRegion.WEAPONS.ordinal() : RiggingRegion.EQUIPMENT.ordinal()));
            item.putByte("Slot", (byte) (weapon ? i : i - DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT));
            equippedList.add(item);
        }
        payload.put("Equipped", equippedList);

        List<Integer> manualSlots = new ArrayList<>();
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            if (DevelopmentFactoryMenu.isRepairableEquipment(menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem())) {
                manualSlots.add(i);
            }
        }
        payload.putIntArray("ManualSlots", manualSlots.stream().mapToInt(Integer::intValue).toArray());
        if (equippedList.isEmpty() && manualSlots.isEmpty()) return;
        action(DevelopmentFactoryMenu.ACTION_EXECUTE_REPAIR, payload);
    }

    private void submitTrophyRefit() {
        if (totalRefitCount() <= 0) return;
        action(DevelopmentFactoryMenu.ACTION_TROPHY_FULL_REFIT, new CompoundTag());
    }

    private int totalRefitCount() {
        int manual = 0;
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            if (com.lex0v0.piranport.rigging.PlayerRiggingRules.needsEquipmentRefit(
                    menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem())) {
                manual++;
            }
        }
        return menu.clientEquippedRefitCount() + manual;
    }

    private void submitDismantle() {
        List<Integer> manualSlots = new ArrayList<>();
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            if (DevelopmentFactoryMenu.isDismantlableEquipment(menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem())) {
                manualSlots.add(i);
            }
        }
        int confirmCount = computeDismantleSummary().count();
        if (manualSlots.isEmpty() || confirmCount <= 0) {
            dismantleConfirm.clear();
            return;
        }
        long nowMs = Util.getMillis();
        if (!dismantleConfirm.isArmed(confirmCount, nowMs)) {
            dismantleConfirm.arm(confirmCount, nowMs, 5000L);
            refreshButtons();
            return;
        }
        dismantleConfirm.clear();
        CompoundTag payload = new CompoundTag();
        payload.putIntArray("ManualSlots", manualSlots.stream().mapToInt(Integer::intValue).toArray());
        action(DevelopmentFactoryMenu.ACTION_EXECUTE_DISMANTLE, payload);
    }

    private record RepairSummary(int equippedCount, int manualCount, int totalCount, EquipmentSurvivalMath.RepairCost cost) {}

    private DismantleSummary computeDismantleSummary() {
        List<ItemStack> targets = new ArrayList<>();
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            var stack = menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem();
            if (DevelopmentFactoryMenu.isDismantlableEquipment(stack)) targets.add(stack);
        }
        return menu.factory.summarizeDismantle(targets);
    }

    private RepairSummary computeRepairSummary() {
        int eqCount = 0;
        int manCount = 0;
        EquipmentSurvivalMath.RepairCost total = EquipmentSurvivalMath.RepairCost.ZERO;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (!selectedMirror[i] || menu.isMirrorSlotLockedByAircraft(i)) continue;
            ItemStack stack = menu.mirrorStack(i);
            if (DevelopmentFactoryMenu.isRepairableEquipment(stack)) {
                eqCount++;
                total = total.add(menu.clientRepairCost(stack));
            }
        }
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            ItemStack stack = menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem();
            if (DevelopmentFactoryMenu.isRepairableEquipment(stack)) {
                manCount++;
                total = total.add(menu.clientRepairCost(stack));
            }
        }
        return new RepairSummary(eqCount, manCount, eqCount + manCount, total);
    }

    private boolean canAfford(EquipmentSurvivalMath.RepairCost cost) {
        var cache = menu.factory.materials();
        return menu.factory.fuel().getAmount() >= cost.fuelMb()
                && ManufacturingMaterials.available(cache, "steel") >= cost.steelNuggets()
                && ManufacturingMaterials.available(cache, "aluminum") >= cost.aluminumNuggets();
    }

    private int countDamagedEquipped() {
        int count = 0;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (!menu.isMirrorSlotLockedByAircraft(i) && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i))) count++;
        }
        return count;
    }

    private int countSelectedEquipped() {
        int count = 0;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (selectedMirror[i] && !menu.isMirrorSlotLockedByAircraft(i) && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i))) count++;
        }
        return count;
    }

    private int countManualDamaged() {
        int count = 0;
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            if (DevelopmentFactoryMenu.isRepairableEquipment(menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem())) count++;
        }
        return count;
    }

    @Override protected void drawPreview(GuiGraphics g, FactoryEntry preview, int mouseX, int mouseY) {
        if (preview == null) return;
        g.pose().pushPose();
        g.pose().translate(leftPos + 40, topPos + 32, 0);
        g.pose().scale(2, 2, 1);
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            g.renderItem(preview.create(1), 0, 0);
        }
        g.pose().popPose();
        var definition = EquipmentDefinitions.find(preview.id());
        int titleColor = definition.map(d -> d.tier().colorRgb()).orElse(WHITE);
        definition.ifPresent(d -> g.drawString(font, d.tier().starString(), leftPos + 11, topPos + 27, d.tier().colorRgb(), false));
        center(g, name(preview, "", 96), 56, 80, titleColor);
        center(g, Component.literal(shorten(classification(preview).getString(), 96)), 56, 94, MUTED);
        var recipe = menu.factory.recipe(preview.id());
        if (definition.isPresent()) {
            var value = definition.get(); center(g, tr("durability", value.maxDurability()), 56, 108, MUTED);
            if (value.fuelCapacity() > 0) center(g, tr("fuel_capacity", value.fuelCapacity()), 56, 122, MUTED);
        } else if (recipe != null && recipe.count() > 1) center(g, tr("output_count", recipe.count()), 56, 108, MUTED);
        if (recipe == null) center(g, Component.literal(shorten(tr("no_recipe").getString(), 96)), 56, 122, MUTED);
    }

    @Override protected void drawListIcon(GuiGraphics g, FactoryEntry entry, int x, int y, boolean available) {
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            g.renderItem(entry.create(1), x + 2, y + 3);
        }
    }

    @Override protected void drawBuildTab(GuiGraphics g, int x, int y) {
        g.fill(x + 7, y + 17, x + 20, y + 20, 0xffccdfeb); g.fill(x + 10, y + 14, x + 17, y + 17, 0xffb1cadc);
        g.fill(x + 6, y + 11, x + 21, y + 14, 0xffccdfeb); g.fill(x + 5, y + 10, x + 12, y + 12, WHITE);
        for (int row = 0; row < 7; row++) g.fill(x + 12 + row / 2, y + 5 + row, x + 14 + row / 2, y + 6 + row, 0xffb1cadc);
        g.fill(x + 10, y + 4, x + 17, y + 7, WHITE);
    }

    @Override protected void drawCustomTab(GuiGraphics g, int tabIndex, int x, int y) {
        if (tabIndex == DevelopmentFactoryMenu.TAB_REPAIR) {
            // 扳手图标：装备维修页签。
            g.fill(x + 10, y + 11, x + 14, y + 20, WHITE);
            g.fill(x + 8, y + 6, x + 16, y + 11, WHITE);
            g.fill(x + 10, y + 6, x + 14, y + 9, 0xff2474a8);
            g.fill(x + 15, y + 15, x + 19, y + 19, CYAN);
        } else if (tabIndex == DevelopmentFactoryMenu.TAB_DISMANTLE) {
            // 拆解角符：装备解体页签（橙金折断与回流）。
            g.fill(x + 6, y + 7, x + 12, y + 13, ORANGE);
            g.fill(x + 14, y + 13, x + 20, y + 19, ORANGE);
            g.fill(x + 14, y + 7, x + 19, y + 11, CYAN);
            g.fill(x + 7, y + 15, x + 12, y + 19, CYAN);
            g.fill(x + 11, y + 11, x + 15, y + 15, WHITE);
        }
    }

    // 维修/解体页上半区三栏绘制。
    @Override
    protected void renderCustomUpper(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_DISMANTLE) {
            renderDismantleUpper(g);
            return;
        }
        syncMirrorSelectionState();
        // 1. 左栏：当前舰装核心格位（6 武器 + 4 设备）
        ManufacturingGuiStyle.frame(g, leftPos + 8, topPos + 24, 128, 114);
        ResourceLocation shipId = menu.mirrorShipId();
        ShipDefinition ship = shipId != null ? ShipDefinitions.byId(shipId) : null;
        if (ship != null) {
            g.fill(leftPos + 13, topPos + 30, leftPos + 17, topPos + 34, ManufacturingGuiStyle.SELECTED);
            String name = Component.translatable(ship.translationKey()).getString();
            g.drawString(font, shorten(name, 80), leftPos + 20, topPos + 28, RiggingCoreItem.NAME_COLOR, false);
        } else {
            g.fill(leftPos + 13, topPos + 30, leftPos + 17, topPos + 34, 0xff537288);
            g.drawString(font, shorten(tr("repair.no_core").getString(), 80), leftPos + 20, topPos + 28, MUTED, false);
        }
        g.fill(leftPos + 12, topPos + 40, leftPos + 132, topPos + 41, 0xff2b526d);

        // 武器栏 6 格
        g.drawString(font, tr("repair.weapons"), leftPos + 14, topPos + 42, WHITE, false);
        String weaponCountStr = formatSectionCount(0, DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT);
        g.drawString(font, weaponCountStr, leftPos + 130 - font.width(weaponCountStr), topPos + 42, CYAN, false);
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT; i++) {
            drawMirrorSlot(g, leftPos + 18 + i * 18, topPos + 52, i, i < menu.mirrorWeaponCapacity());
        }

        // 设备栏 4 格
        g.drawString(font, tr("repair.equipment"), leftPos + 14, topPos + 74, WHITE, false);
        String equipCountStr = formatSectionCount(DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT, DevelopmentFactoryMenu.MIRROR_EQUIP_COUNT);
        g.drawString(font, equipCountStr, leftPos + 130 - font.width(equipCountStr), topPos + 74, CYAN, false);
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_EQUIP_COUNT; i++) {
            drawMirrorSlot(g, leftPos + 18 + i * 18, topPos + 84, DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT + i, i < menu.mirrorEquipCapacity());
        }
        center(g, tr("repair.click_check"), 111, 90, SUBTLE);

        // 图例与底行标题
        g.fill(leftPos + 12, topPos + 108, leftPos + 132, topPos + 109, 0xff23455d);
        g.fill(leftPos + 15, topPos + 113, leftPos + 21, topPos + 119, 0xff162938);
        outline(g, leftPos + 15, topPos + 113, 6, 6, GOLD);
        g.drawString(font, tr("repair.legend_selected"), leftPos + 23, topPos + 112, WHITE, false);
        g.fill(leftPos + 48, topPos + 113, leftPos + 54, topPos + 119, 0xff162938);
        outline(g, leftPos + 48, topPos + 113, 6, 6, RED);
        g.drawString(font, tr("repair.legend_broken"), leftPos + 56, topPos + 112, RED, false);
        center(g, tr("repair.core_slots_footer"), 72, 124, SUBTLE);

        // 2. 中栏：3×4 手动维修槽（12 格）
        ManufacturingGuiStyle.frame(g, leftPos + 142, topPos + 24, 92, 114);
        g.drawString(font, tr("repair.manual_title"), leftPos + 148, topPos + 28, WHITE, false);
        String manCountStr = countManualDamaged() + "/" + DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT;
        g.drawString(font, manCountStr, leftPos + 228 - font.width(manCountStr), topPos + 28, CYAN, false);
        g.fill(leftPos + 146, topPos + 40, leftPos + 230, topPos + 41, 0xff2b526d);
        center(g, tr("repair.manual_hint_top"), 188, 43, MUTED);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) {
                int sx = leftPos + 152 + col * 18;
                int sy = topPos + 52 + row * 18;
                ManufacturingGuiStyle.slot(g, sx, sy);
            }
        }
        g.fill(leftPos + 146, topPos + 109, leftPos + 230, topPos + 110, 0xff23455d);
        center(g, tr("repair.manual_hint_auto"), 188, 113, MUTED);
        center(g, tr("repair.manual_hint_return"), 188, 124, SUBTLE);

        // 3. 右栏：总消耗与主按钮下方状态框
        RepairSummary summary = computeRepairSummary();
        boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
        ManufacturingGuiStyle.frame(g, leftPos + 240, topPos + 24, 136, 64);
        g.drawString(font, tr("repair.cost_title"), leftPos + 246, topPos + 28, WHITE, false);
        String totalStr = tr("repair.total_count", summary.totalCount).getString();
        g.drawString(font, totalStr, leftPos + 370 - font.width(totalStr), topPos + 28, GOLD, false);
        g.fill(leftPos + 244, topPos + 39, leftPos + 372, topPos + 40, 0xff2b526d);
        g.drawString(font, tr("repair.breakdown", summary.equippedCount, summary.manualCount), leftPos + 246, topPos + 42, MUTED, false);

        var cache = menu.factory.materials();
        long haveFuel = menu.factory.fuel().getAmount();
        long haveSteel = ManufacturingMaterials.available(cache, "steel");
        long haveAlum = ManufacturingMaterials.available(cache, "aluminum");
        drawRepairCostRow(g, 53, tr("fuel"), summary.cost.fuelMb() + "/" + haveFuel + " mB", !creative && haveFuel < summary.cost.fuelMb());
        drawRepairCostRow(g, 64, tr("repair.steel_nuggets"), summary.cost.steelNuggets() + "/" + haveSteel, !creative && haveSteel < summary.cost.steelNuggets());
        drawRepairCostRow(g, 75, tr("repair.aluminum_nuggets"), summary.cost.aluminumNuggets() + "/" + haveAlum, !creative && haveAlum < summary.cost.aluminumNuggets());
    }

    private void renderDismantleUpper(GuiGraphics g) {
        DismantleSummary summary = computeDismantleSummary();

        // 1. 左栏：基础金属粒回收说明
        ManufacturingGuiStyle.frame(g, leftPos + 8, topPos + 24, 128, 114);
        g.drawString(font, tr("dismantle.rates_title"), leftPos + 14, topPos + 28, WHITE, false);
        g.fill(leftPos + 12, topPos + 40, leftPos + 132, topPos + 41, 0xff2b526d);
        g.drawWordWrap(font, tr("dismantle.metal_rate_desc"), leftPos + 14, topPos + 48, 116, SUBTLE);
        g.fill(leftPos + 12, topPos + 104, leftPos + 132, topPos + 105, 0xff23455d);
        center(g, Component.literal(shorten(tr("dismantle.route_metal").getString(), 120)), 72, 114, SUBTLE);

        // 2. 中栏：3×4 瞬态待解体槽（12 格）
        ManufacturingGuiStyle.frame(g, leftPos + 142, topPos + 24, 92, 114);
        g.drawString(font, tr("dismantle.manual_title"), leftPos + 148, topPos + 28, WHITE, false);
        String cntStr = summary.count() + "/" + DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT;
        g.drawString(font, cntStr, leftPos + 228 - font.width(cntStr), topPos + 28, ORANGE, false);
        g.fill(leftPos + 146, topPos + 40, leftPos + 230, topPos + 41, 0xff2b526d);
        center(g, tr("dismantle.manual_hint_top"), 188, 43, MUTED);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) {
                ManufacturingGuiStyle.slot(g, leftPos + 152 + col * 18, topPos + 52 + row * 18);
            }
        }
        g.fill(leftPos + 146, topPos + 109, leftPos + 230, topPos + 110, 0xff23455d);
        center(g, tr("repair.manual_hint_return"), 188, 119, SUBTLE);

        // 3. 右栏：预计回收与高危提示
        ManufacturingGuiStyle.frame(g, leftPos + 240, topPos + 24, 136, 64);
        g.drawString(font, tr("dismantle.yield_title"), leftPos + 246, topPos + 28, WHITE, false);
        String totalStr = tr("dismantle.total_count", summary.count()).getString();
        g.drawString(font, totalStr, leftPos + 370 - font.width(totalStr), topPos + 28, GOLD, false);
        g.fill(leftPos + 244, topPos + 39, leftPos + 372, topPos + 40, 0xff2b526d);
        drawRepairCostRow(g, 44, tr("repair.steel_nuggets"), "+" + summary.metals().steelNuggets(), false);
        drawRepairCostRow(g, 54, tr("repair.aluminum_nuggets"), "+" + summary.metals().aluminumNuggets(), false);
        drawRepairCostRow(g, 64, tr("dismantle.xp"), "+" + summary.xp(), false);
        int recovered = recoverableFuel(summary);
        if (recovered > 0) drawRepairCostRow(g, 74, tr("fuel"), "+" + recovered + " mB", false);

        ManufacturingGuiStyle.frame(g, leftPos + 240, topPos + 114, 136, 24);
        center(g, Component.literal(shorten(tr("dismantle.warn_irreversible").getString(), 128)), 308, 117, RED);
        if (recovered < summary.returnedFuelMb()) center(g, tr("fuel_loss", summary.returnedFuelMb() - recovered), 308, 127, RED);
    }

    @Override
    protected void renderCustomForeground(GuiGraphics g, int mouseX, int mouseY) {
        int tab = menu.activeTab();
        if (tab != DevelopmentFactoryMenu.TAB_REPAIR && tab != DevelopmentFactoryMenu.TAB_DISMANTLE) return;
        // 维修页描青框，解体页描橙框，直观区分待修与待解体。
        int frameColor = tab == DevelopmentFactoryMenu.TAB_DISMANTLE ? ORANGE : ManufacturingGuiStyle.SELECTED;
        g.pose().pushPose();
        g.pose().translate(0, 0, 260);
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            var slot = menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i);
            boolean highlight = slot.isActive() && (tab == DevelopmentFactoryMenu.TAB_DISMANTLE
                    ? DevelopmentFactoryMenu.isDismantlableEquipment(slot.getItem())
                    : DevelopmentFactoryMenu.isRepairableEquipment(slot.getItem()));
            if (highlight) {
                outline(g, slot.x - 1, slot.y - 1, 18, 18, frameColor);
            }
        }
        g.pose().popPose();
    }

    private void drawRepairCostRow(GuiGraphics g, int y, Component label, String value, boolean missing) {
        if (missing) g.fill(leftPos + 244, topPos + y - 1, leftPos + 372, topPos + y + 9, 0xff50313b);
        int color = missing ? 0xffec7979 : WHITE;
        g.drawString(font, label, leftPos + 246, topPos + y, missing ? color : MUTED, false);
        String clipped = shorten(value, 122 - font.width(label));
        g.drawString(font, clipped, leftPos + 370 - font.width(clipped), topPos + y, color, false);
    }

    private String formatSectionCount(int start, int length) {
        int damaged = 0, checked = 0;
        for (int i = start; i < start + length; i++) {
            if (!menu.isMirrorSlotLockedByAircraft(i) && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i))) {
                damaged++;
                if (selectedMirror[i]) checked++;
            }
        }
        if (damaged == 0) return tr("repair.section_intact").getString();
        if (checked == 0) return tr("repair.section_damaged", damaged).getString();
        return checked + "/" + damaged;
    }

    private int recoverableFuel(DismantleSummary summary) {
        return Math.min(summary.returnedFuelMb(), menu.factory.fuelCapacity() - menu.factory.fuel().getAmount());
    }

    private List<Component> dismantleTip() {
        var summary = computeDismantleSummary();
        if (summary.count() == 0) return List.of(tr("dismantle.empty"));
        if (!summary.canReturnMetals()) return List.of(tr("dismantle.too_large").copy().withStyle(ChatFormatting.RED));
        List<Component> lines = new ArrayList<>();
        lines.add(tr("dismantle.destroy", summary.count()).copy().withStyle(ChatFormatting.RED));
        int recovered = recoverableFuel(summary);
        if (recovered < summary.returnedFuelMb()) lines.add(tr("fuel_loss", summary.returnedFuelMb() - recovered).copy().withStyle(ChatFormatting.RED));
        List<Component> returned = new ArrayList<>();
        var metals = summary.metals();
        if (metals.steelNuggets() > 0) returned.add(UiAmounts.amount(metals.steelNuggets(), ModItems.STEEL_NUGGET.get()));
        if (metals.aluminumNuggets() > 0) returned.add(UiAmounts.amount(metals.aluminumNuggets(), ModItems.ALUMINUM_NUGGET.get()));
        if (recovered > 0) returned.add(Component.translatable("gui.piranport.ui.fuel", recovered));
        if (!returned.isEmpty()) lines.add(tr("dismantle.recover", UiAmounts.join(returned)));
        if (summary.xp() > 0) lines.add(tr("dismantle.gain", summary.xp()));
        long now = Util.getMillis();
        if (dismantleConfirm.isArmed(summary.count(), now)) lines.add(dismantleConfirm.reminder(now));
        return lines;
    }

    private Component repairMaterials(EquipmentSurvivalMath.RepairCost cost, boolean shortage) {
        var inventory = menu.factory.materials();
        long fuel = cost.fuelMb() - (shortage ? menu.factory.fuel().getAmount() : 0);
        long steel = cost.steelNuggets() - (shortage ? ManufacturingMaterials.available(inventory, "steel") : 0);
        long aluminum = cost.aluminumNuggets() - (shortage ? ManufacturingMaterials.available(inventory, "aluminum") : 0);
        List<Component> parts = new ArrayList<>();
        if (fuel > 0) parts.add(Component.translatable("gui.piranport.ui.fuel", fuel));
        if (steel > 0) parts.add(UiAmounts.metal("steel", steel));
        if (aluminum > 0) parts.add(UiAmounts.metal("aluminum", aluminum));
        return UiAmounts.join(parts);
    }

    private List<Component> repairTip(boolean refit) {
        boolean creative = minecraft.player.isCreative();
        List<Component> lines = new ArrayList<>();
        if (refit) {
            int count = totalRefitCount();
            if (count == 0) return List.of(Component.translatable("gui.piranport.ui.none_refit"));
            int cost = PlayerRiggingRules.computeRefitTrophyCost(count);
            if (!creative) {
                int gap = cost - menu.clientTrophyCount();
                if (gap > 0) return List.of(UiAmounts.missing(UiAmounts.amount(gap, ModItems.NAVAL_TROPHY.get())));
                lines.add(UiAmounts.cost(UiAmounts.amount(cost, ModItems.NAVAL_TROPHY.get())));
            }
        } else {
            var summary = computeRepairSummary();
            if (summary.totalCount == 0) return List.of(tr("repair.empty"));
            if (!creative) {
                if (!canAfford(summary.cost)) return List.of(UiAmounts.missing(repairMaterials(summary.cost, true)));
                lines.add(UiAmounts.cost(repairMaterials(summary.cost, false)));
            }
        }
        int equipped = 0, manual = 0;
        boolean fillEquipped = false, fillManual = false, aircraft = false;
        Component category = Component.empty();
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL + DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            boolean worn = i < DevelopmentFactoryMenu.MIRROR_TOTAL;
            if (worn && (menu.isMirrorSlotLockedByAircraft(i) || !refit && !selectedMirror[i])) continue;
            ItemStack stack = worn ? menu.mirrorStack(i)
                    : menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i - DevelopmentFactoryMenu.MIRROR_TOTAL).getItem();
            if (refit && PlayerRiggingRules.needsEquipmentRefit(stack) && EquipmentRules.isAircraft(stack)
                    && EquipmentRules.fuel(stack).getFluid().getAmount() < EquipmentRules.fuelCapacity(stack)) {
                if (worn) fillEquipped = true;
                else fillManual = true;
            }
            if (!DevelopmentFactoryMenu.isRepairableEquipment(stack)) continue;
            if (worn) equipped++;
            else manual++;
            aircraft |= EquipmentRules.isAircraft(stack);
            category = stack.getItem().getDescription();
        }
        if (equipped + manual == 1 && aircraft) {
            lines.add(tr(refit ? (fillEquipped || fillManual ? "repair.aircraft_both" : "repair.aircraft") : "repair.aircraft_keep"));
        } else {
            if (equipped + manual == 1) lines.add(tr("repair.one", category));
            else if (equipped > 0 && manual > 0) lines.add(tr("repair.both", equipped, manual));
            else if (equipped > 0) lines.add(tr("repair.equipped", equipped));
            else if (manual > 0) lines.add(tr("repair.manual", manual));
            if (fillEquipped) lines.add(tr("repair.fill_equipped"));
            if (fillManual) lines.add(tr("repair.fill_manual"));
            if (!refit && aircraft) lines.add(tr("repair.keep_fuel"));
        }
        return lines;
    }

    private void drawMirrorSlot(GuiGraphics g, int x, int y, int mirrorIndex, boolean unlocked) {
        if (!unlocked) {
            ManufacturingGuiStyle.unavailableSlot(g, x, y);
            return;
        }
        ManufacturingGuiStyle.slot(g, x, y);
        ItemStack stack = menu.mirrorStack(mirrorIndex);
        if (stack.isEmpty()) return;
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            g.renderItem(stack, x + 1, y + 1);
        }
        g.renderItemDecorations(font, stack, x + 1, y + 1);
        boolean locked = menu.isMirrorSlotLockedByAircraft(mirrorIndex);
        boolean repairable = !locked && DevelopmentFactoryMenu.isRepairableEquipment(stack);
        if (!repairable) {
            // 满耐久、不可修件或在空锁槽压暗不可勾选。
            g.pose().pushPose();
            g.pose().translate(0, 0, 260);
            if (locked) {
                ManufacturingGuiStyle.policyLockOverlay(g, x, y);
            } else {
                g.fill(x + 1, y + 1, x + 17, y + 17, 0x8c0a1826);
            }
            g.pose().popPose();
            return;
        }
        if (selectedMirror[mirrorIndex]) {
            boolean broken = EquipmentRules.broken(stack);
            g.pose().pushPose();
            g.pose().translate(0, 0, 260);
            outline(g, x, y, 18, 18, broken ? RED : GOLD);
            // 右上角金色对钩徽标。
            g.fill(x + 11, y + 1, x + 17, y + 7, 0xff162938);
            outline(g, x + 11, y + 1, 6, 6, GOLD);
            g.fill(x + 12, y + 4, x + 13, y + 5, 0xffffe47a);
            g.fill(x + 13, y + 5, x + 14, y + 6, 0xffffe47a);
            g.fill(x + 14, y + 4, x + 15, y + 5, 0xffffe47a);
            g.fill(x + 15, y + 3, x + 16, y + 4, 0xffffe47a);
            g.pose().popPose();
        }
    }

    @Override
    protected boolean handleCustomMouseClicked(double x, double y, int button) {
        if (button != 0) return false;
        // 维修页左栏配装镜像格点击勾选/取消。
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR) {
            int mirrorIdx = hoveredMirrorSlot(x, y);
            if (mirrorIdx >= 0) {
                if (!menu.isMirrorSlotLockedByAircraft(mirrorIdx)
                        && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(mirrorIdx))) {
                    selectedMirror[mirrorIdx] = !selectedMirror[mirrorIdx];
                    UiFrame.playClick();
                }
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean hasCustomHoverTooltip(int mx, int my) {
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_DISMANTLE) {
            return inside(mx, my, 240, 114, 136, 24) || inside(mx, my, 8, 24, 128, 114);
        }
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR && inside(mx, my, 240, 114, 136, 24)) return true;
        return menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR && hoveredMirrorSlot(mx, my) >= 0;
    }

    @Override
    protected void drawCustomTooltips(GuiGraphics g, int mx, int my, int screenX, int screenY) {
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_DISMANTLE) {
            if (inside(mx, my, 240, 92, 136, 18)) g.renderComponentTooltip(font, dismantleTip(), screenX, screenY);
            return;
        }
        if (menu.activeTab() != DevelopmentFactoryMenu.TAB_REPAIR) return;
        if (inside(mx, my, 240, 114, 136, 18) || inside(mx, my, 240, 92, 136, 18)) {
            g.renderComponentTooltip(font, repairTip(my >= topPos + 114), screenX, screenY);
            return;
        }
        if (inside(mx, my, 104, 27, 28, 11)) {
            int count = countDamagedEquipped();
            boolean all = count > 0 && countSelectedEquipped() == count;
            List<Component> tip = new ArrayList<>();
            tip.add(tr(all ? "repair.clear_tip" : "repair.select_tip"));
            if (all && countManualDamaged() > 0) tip.add(tr("repair.keep_manual"));
            g.renderComponentTooltip(font, tip, screenX, screenY);
            return;
        }
        int idx = hoveredMirrorSlot(mx, my);
        if (idx < 0) return;
        boolean unlocked = idx < DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT
                ? idx < menu.mirrorWeaponCapacity()
                : (idx - DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT) < menu.mirrorEquipCapacity();
        if (!unlocked) {
            g.renderComponentTooltip(font, List.of(tr("repair.slot_locked").copy().withStyle(ChatFormatting.GRAY)), screenX, screenY);
            return;
        }
        ItemStack stack = menu.mirrorStack(idx);
        if (stack.isEmpty()) return;
        List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, stack));
        if (DevelopmentFactoryMenu.isRepairableEquipment(stack)) {
            EquipmentSurvivalMath.RepairCost cost = menu.clientRepairCost(stack);
            lines.add(tr("repair.tooltip_cost", repairMaterials(cost, false)).copy().withStyle(ChatFormatting.AQUA));
            lines.add(tr(selectedMirror[idx] ? "repair.tooltip_selected" : "repair.tooltip_unselected")
                    .copy().withStyle(selectedMirror[idx] ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        } else {
            lines.add(tr("repair.tooltip_intact").copy().withStyle(ChatFormatting.GREEN));
        }
        g.renderTooltip(font, lines, stack.getTooltipImage(), stack, screenX, screenY);
    }

    private int hoveredMirrorSlot(double mx, double my) {
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT; i++) {
            if (inside(mx, my, 18 + i * 18, 52, 18, 18)) return i;
        }
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_EQUIP_COUNT; i++) {
            if (inside(mx, my, 18 + i * 18, 84, 18, 18)) return DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT + i;
        }
        return -1;
    }

    // 需求区逐行悬浮显示所需与现有数量，弹药行另附扣料规划。
    @Override protected void requirementTooltip(List<Component> lines, int x, int y) {
        if (!inside(x, y, 252, 41, 120, 40)) return;
        int row = Math.clamp((y - topPos - 41) / 10, 0, 3); var value = recipe();
        String[] keys = {"fuel", "ammunition", "steel", "aluminum"};
        int need = switch (row) { case 0 -> value.fuel(); case 1 -> value.ammunition(); case 2 -> value.steel(); default -> value.aluminum(); };
        if (row == 1) ammunitionPlan(lines, value);
        else if (row == 0) lines.add(Component.translatable("gui.piranport.ui.fuel", need));
        else lines.add(UiAmounts.metal(keys[row], need * 9L));
    }

    private final class RepairActionButton extends Button {
        private final boolean chevrons;
        private boolean confirming;

        private RepairActionButton(int x, int y, int w, int h, Component label, OnPress onPress, boolean chevrons) {
            super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
            this.chevrons = chevrons;
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            UiFrame.playClick();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            if (confirming && active) {
                NavalGuiTheme.drawConfirmButton(g, font, x, y, w, h, getMessage().getString(), isHoveredOrFocused(), NavalGuiTheme.FONT_BODY);
                return;
            }
            ManufacturingGuiStyle.button(g, x, y, w, h, active, isHoveredOrFocused());
            String text = shorten(getMessage().getString(), w - 6);
            g.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, active ? WHITE : MUTED, false);
            if (chevrons) {
                for (int base = 0; base < 2; base++) {
                    for (int row = 0; row < 8; row++) {
                        g.fill(x + w - 13 + base * 5 - row / 2, y + 5 + row, x + w - 10 + base * 5 - row / 2, y + 6 + row, 0x704884ad);
                    }
                }
            }
        }
    }
}
