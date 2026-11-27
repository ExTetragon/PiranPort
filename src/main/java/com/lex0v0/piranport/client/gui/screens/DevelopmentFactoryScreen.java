package com.lex0v0.piranport.client.gui.screens;

import static com.lex0v0.piranport.client.gui.ManufacturingGuiStyle.outline;

import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.blockentity.DevelopmentFactoryBlockEntity;
import com.lex0v0.piranport.blockentity.developmentfactory.FactoryFilter;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.client.gui.ManufacturingGuiStyle;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.item.RiggingCoreItem;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.lex0v0.piranport.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.menu.ShipCargoMenuBridge;
import com.lex0v0.piranport.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryCatalog;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryEntry;
import com.lex0v0.piranport.text.ClassificationText;
import com.lex0v0.piranport.text.ManufacturingText;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// 开发工厂界面：支持「装备开发」与「装备维修」双页签（配装勾选镜像 + 3×4 手动维修槽）及底部「物品栏｜舰仓」切换。
public final class DevelopmentFactoryScreen extends ManufacturingScreen<DevelopmentFactoryMenu, FactoryEntry, FactoryFilter, FactoryFilterDialog> {
    private static final Layout LAYOUT = new Layout(36, List.of("tab_build", "tab_repair"), 48, 114, 112);
    private static final int CYAN = 0xff78d8ff, GOLD = 0xfff5c445, RED = 0xffec6868, SUBTLE = 0xff7290a6;
    private static final int GRID_X = 168, GRID_Y = 164;

    private final boolean[] selectedMirror = new boolean[DevelopmentFactoryMenu.MIRROR_TOTAL];
    private final boolean[] knownDamaged = new boolean[DevelopmentFactoryMenu.MIRROR_TOTAL];
    private long trackedCoreGeneration = Long.MIN_VALUE;
    private int lastTrackedTab = -1;
    private boolean dragGestureActive;
    private int dragGestureLayoutKey = Integer.MIN_VALUE;
    private boolean swallowNextRelease;
    private final CargoScrollbarDrag cargoScrollbar = new CargoScrollbarDrag();
    private RepairActionButton selectAllButton;
    private RepairActionButton repairButton;

    public DevelopmentFactoryScreen(DevelopmentFactoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LAYOUT);
    }

    @Override protected ManufacturingBlockEntity<DevelopmentFactoryRecipe, ?> machine() { return menu.factory; }
    @Override protected FactoryEntry entry(ResourceLocation id) { return FactoryCatalog.byId(id); }
    @Override protected FactoryEntry outputEntry() { return FactoryCatalog.definition(menu.factory.stack(DevelopmentFactoryBlockEntity.OUTPUT_SLOT)).orElse(null); }
    @Override protected String translationKey(FactoryEntry entry) { return entry.translationKey(); }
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

    @Override protected boolean isTabUnlocked(int tabIndex) { return tabIndex == DevelopmentFactoryMenu.TAB_BUILD || tabIndex == DevelopmentFactoryMenu.TAB_REPAIR; }
    @Override protected int activeTabIndex() { return menu.activeTab(); }
    @Override protected boolean isCustomBottomRightActive() { return menu.cargoBridge().cargoViewActive(); }

    @Override
    protected Component activeHeaderTitle() {
        return menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR ? tr("repair.title") : title;
    }

    @Override
    protected void onTabSelected(int tabIndex) {
        if (menu.activeTab() == tabIndex) return;
        cancelClientDragGesture(true);
        CompoundTag data = new CompoundTag();
        data.putByte("Tab", (byte) tabIndex);
        action(DevelopmentFactoryMenu.ACTION_SET_TAB, data);
        playClickSound();
    }

    private int currentLayoutKey() {
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        return java.util.Objects.hash(menu.activeTab(), bridge.cargoViewActive(), bridge.rowOffset(),
                bridge.layoutRevision(), menu.mirrorCoreGeneration());
    }

    // 布局/页签/舰仓行变更立即作废在途客户端拖拽手势，并吞掉对应松手事件，防止释放时整组发包写入新行。
    private void cancelClientDragGesture(boolean swallowReleaseIfActive) {
        boolean wasBar = this.cargoScrollbar.cancel();
        if (swallowReleaseIfActive && wasBar) {
            this.swallowNextRelease = true;
        }
        cancelItemSlotDrag(swallowReleaseIfActive);
    }

    private void cancelItemSlotDrag(boolean swallowReleaseIfActive) {
        boolean active = this.dragGestureActive || this.isQuickCrafting || !this.quickCraftSlots.isEmpty();
        this.isQuickCrafting = false;
        this.quickCraftSlots.clear();
        clearDraggingState();
        this.dragGestureActive = false;
        this.dragGestureLayoutKey = Integer.MIN_VALUE;
        if (swallowReleaseIfActive && active) {
            this.swallowNextRelease = true;
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (this.cargoScrollbar.cancelIfContextInvalid(
                menu.cargoBridge().cargoViewActive(),
                menu.cargoBridge().maxRowOffset(),
                menu.mirrorCoreGeneration())) {
            this.swallowNextRelease = true;
        }
        if (this.dragGestureActive && currentLayoutKey() != this.dragGestureLayoutKey) {
            cancelItemSlotDrag(true);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (this.cargoScrollbar.blockButtonWhileDragging(button)) {
            return true;
        }
        this.swallowNextRelease = false;
        boolean handled = super.mouseClicked(x, y, button);
        if (this.isQuickCrafting || !this.quickCraftSlots.isEmpty()) {
            this.dragGestureActive = true;
            this.dragGestureLayoutKey = currentLayoutKey();
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (this.cargoScrollbar.isDragging()) {
            if (button == 0) {
                updateCargoDragRow(y / screenScale());
            }
            return true;
        }
        if (this.cargoScrollbar.isButtonBlocked(button)) return true;
        if (this.swallowNextRelease) return true;
        if (this.dragGestureActive && currentLayoutKey() != this.dragGestureLayoutKey) {
            cancelItemSlotDrag(true);
            return true;
        }
        boolean handled = super.mouseDragged(x, y, button, dx, dy);
        if (this.isQuickCrafting && !this.dragGestureActive) {
            this.dragGestureActive = true;
            this.dragGestureLayoutKey = currentLayoutKey();
        }
        return handled;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (this.cargoScrollbar.consumeBlockedButtonRelease(button)) {
            return true;
        }
        if (this.cargoScrollbar.isDragging()) {
            if (button != 0) return true;
            ShipCargoMenuBridge bridge = menu.cargoBridge();
            if (this.cargoScrollbar.cancelIfContextInvalid(
                    bridge.cargoViewActive(), bridge.maxRowOffset(), menu.mirrorCoreGeneration())) {
                return true;
            }
            int finalRow = this.cargoScrollbar.finish(y / screenScale() - (topPos + GRID_Y),
                    bridge.cargoCapacity(), bridge.maxRowOffset());
            if (finalRow >= 0) sendCargoRow(finalRow, false);
            return true;
        }
        if (this.swallowNextRelease || (this.dragGestureActive && currentLayoutKey() != this.dragGestureLayoutKey)) {
            cancelItemSlotDrag(false);
            this.swallowNextRelease = false;
            return true;
        }
        boolean handled = super.mouseReleased(x, y, button);
        this.dragGestureActive = false;
        this.dragGestureLayoutKey = Integer.MIN_VALUE;
        return handled;
    }

    @Override
    protected void initCustomWidgets() {
        selectAllButton = addRenderableWidget(new RepairActionButton(leftPos + 104, topPos + 27, 28, 11, tr("repair.select_all"), b -> toggleSelectAllEquipped(), false));
        repairButton = addRenderableWidget(new RepairActionButton(leftPos + 240, topPos + 92, 136, 18, tr("repair.action", 0), b -> submitRepair(), true));
    }

    @Override
    protected void refreshCustomWidgets(boolean modal) {
        syncMirrorSelectionState();
        boolean repairTab = menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR;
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
            repairButton.setMessage(tr("repair.action", summary.totalCount));
            repairButton.active = repairTab && !modal && minecraft != null && minecraft.player != null
                    && !minecraft.player.isSpectator() && summary.totalCount > 0 && affordable;
        }
    }

    private void syncMirrorSelectionState() {
        long gen = menu.mirrorCoreGeneration();
        int tab = menu.activeTab();
        boolean resetAll = gen != trackedCoreGeneration || (tab == DevelopmentFactoryMenu.TAB_REPAIR && lastTrackedTab != DevelopmentFactoryMenu.TAB_REPAIR);
        trackedCoreGeneration = gen;
        lastTrackedTab = tab;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            boolean dmg = DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i));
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
            selectedMirror[i] = selectAll && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i));
        }
        playClickSound();
    }

    private void submitRepair() {
        CompoundTag payload = new CompoundTag();
        payload.putLong("QuoteId", menu.clientRepairQuoteId());
        payload.putLong("CoreGen", menu.mirrorCoreGeneration());
        ListTag equippedList = new ListTag();
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (!selectedMirror[i]) continue;
            ItemStack stack = menu.mirrorStack(i);
            if (!DevelopmentFactoryMenu.isRepairableEquipment(stack)) continue;
            var defOpt = EquipmentRules.definition(stack);
            if (defOpt.isEmpty()) continue;
            CompoundTag item = new CompoundTag();
            boolean weapon = i < DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT;
            item.putByte("Region", (byte) (weapon ? RiggingRegion.WEAPONS.ordinal() : RiggingRegion.EQUIPMENT.ordinal()));
            item.putByte("Slot", (byte) (weapon ? i : i - DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT));
            item.putString("Model", defOpt.get().id().toString());
            item.putInt("Damage", stack.getDamageValue());
            equippedList.add(item);
        }
        payload.put("Equipped", equippedList);

        ListTag manualList = new ListTag();
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            ItemStack stack = menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem();
            if (!DevelopmentFactoryMenu.isRepairableEquipment(stack)) continue;
            var defOpt = EquipmentRules.definition(stack);
            if (defOpt.isEmpty()) continue;
            CompoundTag item = new CompoundTag();
            item.putByte("Slot", (byte) i);
            item.putString("Model", defOpt.get().id().toString());
            item.putInt("Damage", stack.getDamageValue());
            manualList.add(item);
        }
        payload.put("Manual", manualList);
        if (equippedList.isEmpty() && manualList.isEmpty()) return;
        action(DevelopmentFactoryMenu.ACTION_EXECUTE_REPAIR, payload);
        playClickSound();
    }

    private record RepairSummary(int equippedCount, int manualCount, int totalCount, EquipmentSurvivalMath.RepairCost cost) {}

    private RepairSummary computeRepairSummary() {
        int eqCount = 0;
        int manCount = 0;
        EquipmentSurvivalMath.RepairCost total = EquipmentSurvivalMath.RepairCost.ZERO;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (!selectedMirror[i]) continue;
            ItemStack stack = menu.mirrorStack(i);
            if (DevelopmentFactoryMenu.isRepairableEquipment(stack)) {
                eqCount++;
                total = total.add(menu.factory.repairCostFor(stack));
            }
        }
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            ItemStack stack = menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i).getItem();
            if (DevelopmentFactoryMenu.isRepairableEquipment(stack)) {
                manCount++;
                total = total.add(menu.factory.repairCostFor(stack));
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
            if (DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i))) count++;
        }
        return count;
    }

    private int countSelectedEquipped() {
        int count = 0;
        for (int i = 0; i < DevelopmentFactoryMenu.MIRROR_TOTAL; i++) {
            if (selectedMirror[i] && DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i))) count++;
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
        g.renderItem(preview.create(1), 0, 0);
        g.pose().popPose();
        center(g, name(preview, "", 96), 56, 80, WHITE);
        var definition = EquipmentDefinitions.find(preview.id());
        center(g, Component.literal(shorten(classification(preview).getString(), 96)), 56, 94, MUTED);
        var recipe = menu.factory.recipe(preview.id());
        if (definition.isPresent()) {
            var value = definition.get(); center(g, tr("durability", value.maxDurability()), 56, 108, MUTED);
            if (value.fuelCapacity() > 0) center(g, tr("fuel_capacity", value.fuelCapacity()), 56, 122, MUTED);
        } else if (recipe != null && recipe.count() > 1) center(g, tr("output_count", recipe.count()), 56, 108, MUTED);
        if (recipe == null) center(g, Component.literal(shorten(tr("no_recipe").getString(), 96)), 56, 122, MUTED);
    }

    @Override protected void drawListIcon(GuiGraphics g, FactoryEntry entry, int x, int y, boolean available) {
        g.renderItem(entry.create(1), x + 2, y + 3);
    }

    @Override protected void drawBuildTab(GuiGraphics g, int x, int y) {
        g.fill(x + 7, y + 17, x + 20, y + 20, 0xffccdfeb); g.fill(x + 10, y + 14, x + 17, y + 17, 0xffb1cadc);
        g.fill(x + 6, y + 11, x + 21, y + 14, 0xffccdfeb); g.fill(x + 5, y + 10, x + 12, y + 12, WHITE);
        for (int row = 0; row < 7; row++) g.fill(x + 12 + row / 2, y + 5 + row, x + 14 + row / 2, y + 6 + row, 0xffb1cadc);
        g.fill(x + 10, y + 4, x + 17, y + 7, WHITE);
    }

    @Override protected void drawCustomTab(GuiGraphics g, int tabIndex, int x, int y) {
        if (tabIndex != DevelopmentFactoryMenu.TAB_REPAIR) return;
        // 扳手图标：解锁后的装备维修页签。
        g.fill(x + 10, y + 11, x + 14, y + 20, WHITE);
        g.fill(x + 8, y + 6, x + 16, y + 11, WHITE);
        g.fill(x + 10, y + 6, x + 14, y + 9, 0xff2474a8);
        g.fill(x + 15, y + 15, x + 19, y + 19, CYAN);
    }

    // 维修页上半区三栏绘制（严格对齐 v3 预览：左 6+4 配装勾选镜像，中 3×4 手动槽，右总消耗与主按钮）。
    @Override
    protected void renderCustomUpper(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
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
        String manCountStr = countManualDamaged() + " / " + DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT;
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
        String ingotUnit = tr("unit_ingots").getString();
        drawRepairCostRow(g, 53, tr("fuel"), summary.cost.fuelMb() + " / " + haveFuel + " mB", !creative && haveFuel < summary.cost.fuelMb());
        drawRepairCostRow(g, 64, tr("steel"), ManufacturingText.metal(summary.cost.steelNuggets()) + " / " + ManufacturingText.metal(haveSteel) + " " + ingotUnit, !creative && haveSteel < summary.cost.steelNuggets());
        drawRepairCostRow(g, 75, tr("aluminum"), ManufacturingText.metal(summary.cost.aluminumNuggets()) + " / " + ManufacturingText.metal(haveAlum) + " " + ingotUnit, !creative && haveAlum < summary.cost.aluminumNuggets());

        ManufacturingGuiStyle.frame(g, leftPos + 240, topPos + 114, 136, 24);
        center(g, Component.literal(shorten(tr("repair.note_instant").getString(), 128)), 308, 117, GREEN);
        center(g, Component.literal(shorten(tr("repair.note_preserve").getString(), 128)), 308, 127, MUTED);
    }

    @Override
    protected void renderCustomForeground(GuiGraphics g, int mouseX, int mouseY) {
        if (menu.activeTab() != DevelopmentFactoryMenu.TAB_REPAIR) return;
        // 在手动维修槽物品图标上方描青色细框，直观提示已纳入本次待修。
        g.pose().pushPose();
        g.pose().translate(0, 0, 260);
        for (int i = 0; i < DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT; i++) {
            var slot = menu.getSlot(DevelopmentFactoryMenu.MANUAL_SLOTS_START + i);
            if (slot.isActive() && DevelopmentFactoryMenu.isRepairableEquipment(slot.getItem())) {
                outline(g, slot.x - 1, slot.y - 1, 18, 18, ManufacturingGuiStyle.SELECTED);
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
            if (DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(i))) {
                damaged++;
                if (selectedMirror[i]) checked++;
            }
        }
        if (damaged == 0) return tr("repair.section_intact").getString();
        if (checked == 0) return tr("repair.section_damaged", damaged).getString();
        return checked + " / " + damaged;
    }

    private String formatNuggets(int nuggets) {
        return ManufacturingText.metal(nuggets) + " " + tr("unit_ingots").getString();
    }

    private void drawMirrorSlot(GuiGraphics g, int x, int y, int mirrorIndex, boolean unlocked) {
        if (!unlocked) {
            ManufacturingGuiStyle.unavailableSlot(g, x, y);
            return;
        }
        ManufacturingGuiStyle.slot(g, x, y);
        ItemStack stack = menu.mirrorStack(mirrorIndex);
        if (stack.isEmpty()) return;
        g.renderItem(stack, x + 1, y + 1);
        g.renderItemDecorations(font, stack, x + 1, y + 1);
        boolean repairable = DevelopmentFactoryMenu.isRepairableEquipment(stack);
        if (!repairable) {
            // 满耐久或不可修件压暗不可勾选。
            g.pose().pushPose();
            g.pose().translate(0, 0, 260);
            g.fill(x + 1, y + 1, x + 17, y + 17, 0x8c0a1826);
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

    // 底部共享区叠加：「物品栏｜舰仓」分段钮 + 舰仓 4×9 槽位与大船右侧 11px 翻行控件（无冗余文字）。
    @Override
    protected void renderCustomBottom(GuiGraphics g, int mouseX, int mouseY) {
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        boolean cargoActive = bridge.cargoViewActive();
        boolean canCargo = bridge.canUseCargoView();

        if (cargoActive) {
            int cap = bridge.cargoCapacity();
            Component titleComp = cap > ShipCargoMenuBridge.VIEWPORT_SLOTS
                    ? tr(bridge.rowOffset() == 0 ? "cargo.title_rows_1_4" : "cargo.title_rows_2_5")
                    : tr("cargo.title_fixed", cap);
            g.drawString(font, shorten(titleComp.getString(), 84), leftPos + GRID_X, topPos + 151, CYAN, false);

            for (int row = 0; row < ShipCargoMenuBridge.VIEWPORT_ROWS; row++) {
                for (int col = 0; col < ShipCargoMenuBridge.COLS; col++) {
                    int backing = (bridge.rowOffset() + row) * ShipCargoMenuBridge.COLS + col;
                    int sx = leftPos + GRID_X + col * 18;
                    int sy = topPos + GRID_Y + row * 18;
                    if (backing < cap) ManufacturingGuiStyle.slot(g, sx, sy);
                    else ManufacturingGuiStyle.unavailableSlot(g, sx, sy);
                }
            }
            // 大型船 45 格右侧 5px 滚动条（与开发页列表滚动条风格一致，支持点击定位与拖拽）。
            if (cap > ShipCargoMenuBridge.VIEWPORT_SLOTS) {
                int px = leftPos + 334, py = topPos + GRID_Y;
                int maxOff = bridge.maxRowOffset();
                int visualRow = cargoScrollbar.visualRow(bridge.rowOffset(), maxOff);
                int thumbH = CargoScrollbarDrag.thumbHeight(cap);
                int thumbTop = CargoScrollbarDrag.thumbTop(cap, visualRow, maxOff);
                boolean hoverBar = cargoScrollbar.isDragging() || inside(mouseX, mouseY, 333, GRID_Y, 7, CargoScrollbarDrag.TRACK_HEIGHT);
                g.fill(px, py, px + 5, py + CargoScrollbarDrag.TRACK_HEIGHT, 0xff142737);
                g.fill(px + 1, py + thumbTop, px + 4, py + thumbTop + thumbH, hoverBar ? 0xff7fa2ba : 0xff617d91);
            }
        }

        // 右对齐分段切换钮 [ 物品栏 | 舰仓 ]（x=258..330, y=149..161）。
        drawSegmentHalf(g, leftPos + 258, topPos + 149, 36, 12, !cargoActive, true, tr("bottom_toggle.inventory"));
        drawSegmentHalf(g, leftPos + 294, topPos + 149, 36, 12, cargoActive, canCargo, tr("bottom_toggle.cargo"));
    }

    private void drawSegmentHalf(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean enabled, Component label) {
        if (selected) {
            g.fillGradient(x, y, x + w, y + h, 0xff2e86bd, 0xff195889);
            outline(g, x, y, w, h, 0xff52c8ff);
        } else {
            g.fillGradient(x, y, x + w, y + h, enabled ? 0xff1b384e : 0xff142838, enabled ? 0xff12283a : 0xff0e1e2b);
            outline(g, x, y, w, h, enabled ? 0xff3b6480 : 0xff254257);
        }
        String text = shorten(label.getString(), w - 4);
        int col = selected ? WHITE : (enabled ? MUTED : 0xff536e82);
        g.drawString(font, text, x + (w - font.width(text)) / 2, y + 2, col, false);
    }

    @Override
    protected boolean handleCustomMouseClicked(double x, double y, int button) {
        if (button != 0) return false;
        // 底部 [ 物品栏 | 舰仓 ] 分段切换钮。
        if (inside(x, y, 258, 149, 36, 12)) {
            if (menu.cargoBridge().cargoViewActive()) sendCargoView(false);
            return true;
        }
        if (inside(x, y, 294, 149, 36, 12)) {
            if (menu.cargoBridge().canUseCargoView() && !menu.cargoBridge().cargoViewActive()) sendCargoView(true);
            return true;
        }
        // 大型船舰仓滚动条点击与拖拽定位：一旦左键接管滚动条即刻取消在途物品拖拽（即使未触发换行），防止与原版分摊并存。
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        if (bridge.cargoViewActive() && bridge.maxRowOffset() > 0 && inside(x, y, 333, GRID_Y, 7, CargoScrollbarDrag.TRACK_HEIGHT)) {
            cancelItemSlotDrag(true);
            int next = cargoScrollbar.beginPress(y - (topPos + GRID_Y), bridge.rowOffset(),
                    bridge.cargoCapacity(), bridge.maxRowOffset(), menu.mirrorCoreGeneration());
            if (next >= 0) sendCargoRow(next, true);
            return true;
        }
        // 维修页左栏配装镜像格点击勾选/取消。
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR) {
            int mirrorIdx = hoveredMirrorSlot(x, y);
            if (mirrorIdx >= 0) {
                if (DevelopmentFactoryMenu.isRepairableEquipment(menu.mirrorStack(mirrorIdx))) {
                    selectedMirror[mirrorIdx] = !selectedMirror[mirrorIdx];
                    playClickSound();
                }
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean handleCustomMouseScrolled(double x, double y, double vertical) {
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        // 仅当光标位于底部 4×9 舰仓视口或滚动条内且为大船时响应滚轮翻行，绝不抢开发页列表滚轮。
        if (bridge.cargoViewActive() && bridge.maxRowOffset() > 0 && inside(x, y, GRID_X, GRID_Y, 172, 72)) {
            int next = Math.clamp(bridge.rowOffset() + (vertical < 0 ? 1 : -1), 0, bridge.maxRowOffset());
            if (next != bridge.rowOffset()) sendCargoRow(next, true);
            return true;
        }
        return false;
    }

    @Override
    protected boolean hasCustomHoverTooltip(int mx, int my) {
        if (inside(mx, my, 294, 149, 36, 12) && !menu.cargoBridge().canUseCargoView()) return true;
        if (menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR && inside(mx, my, 240, 114, 136, 24)) return true;
        return menu.activeTab() == DevelopmentFactoryMenu.TAB_REPAIR && hoveredMirrorSlot(mx, my) >= 0;
    }

    @Override
    protected void drawCustomTooltips(GuiGraphics g, int mx, int my, int screenX, int screenY) {
        if (inside(mx, my, 294, 149, 36, 12) && !menu.cargoBridge().canUseCargoView()) {
            g.renderComponentTooltip(font, List.of(tr("cargo.no_core_tooltip").copy().withStyle(ChatFormatting.GRAY)), screenX, screenY);
            return;
        }
        if (menu.activeTab() != DevelopmentFactoryMenu.TAB_REPAIR) return;
        if (inside(mx, my, 240, 114, 136, 24)) {
            g.renderComponentTooltip(font, List.of(
                    tr("repair.note_instant").copy().withStyle(ChatFormatting.GREEN),
                    tr("repair.note_preserve_tooltip").copy().withStyle(ChatFormatting.GRAY)), screenX, screenY);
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
            EquipmentSurvivalMath.RepairCost cost = menu.factory.repairCostFor(stack);
            lines.add(tr("repair.tooltip_cost", cost.fuelMb(), formatNuggets(cost.steelNuggets()), formatNuggets(cost.aluminumNuggets()))
                    .copy().withStyle(ChatFormatting.AQUA));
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

    private void sendCargoView(boolean cargo) {
        cancelClientDragGesture(true);
        CompoundTag data = new CompoundTag();
        data.putBoolean("CargoView", cargo);
        action(DevelopmentFactoryMenu.ACTION_SET_CARGO_VIEW, data);
        playClickSound();
    }

    private void updateCargoDragRow(double localY) {
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        if (cargoScrollbar.cancelIfContextInvalid(
                bridge.cargoViewActive(), bridge.maxRowOffset(), menu.mirrorCoreGeneration())) {
            this.swallowNextRelease = true;
            return;
        }
        int next = cargoScrollbar.dragTo(localY - (topPos + GRID_Y), bridge.cargoCapacity(), bridge.maxRowOffset());
        if (next >= 0) sendCargoRow(next, false);
    }

    private void sendCargoRow(int row, boolean playSound) {
        cancelItemSlotDrag(true);
        CompoundTag data = new CompoundTag();
        data.putByte("Row", (byte) row);
        action(DevelopmentFactoryMenu.ACTION_SET_CARGO_ROW, data);
        if (playSound) playClickSound();
    }

    private void playClickSound() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    // 需求区逐行悬浮显示所需与现有数量，弹药行另附扣料规划。
    @Override protected void requirementTooltip(List<Component> lines, int x, int y) {
        if (!inside(x, y, 252, 41, 120, 40)) return;
        int row = Math.clamp((y - topPos - 41) / 10, 0, 3); var cache = menu.factory.materials(); var value = recipe();
        String[] keys = {"fuel", "ammunition", "steel", "aluminum"};
        long have = switch (row) { case 0 -> menu.factory.fuel().getAmount(); case 1 -> ManufacturingMaterials.ammunition(cache); default -> ManufacturingMaterials.available(cache, keys[row]) / 9; };
        int need = switch (row) { case 0 -> value.fuel(); case 1 -> value.ammunition(); case 2 -> value.steel(); default -> value.aluminum(); };
        lines.add(tr(keys[row]).copy().append(": " + need + " / " + have + " ").append(row == 0 ? Component.literal("mB") : tr(row == 1 ? "unit_points" : "unit_ingots")));
        if (row == 1) ammunitionPlan(lines, value);
    }

    private final class RepairActionButton extends Button {
        private final boolean chevrons;

        private RepairActionButton(int x, int y, int w, int h, Component label, OnPress onPress, boolean chevrons) {
            super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
            this.chevrons = chevrons;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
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
