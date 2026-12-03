package com.lex0v0.piranport.client.gui.screen;

import static com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle.outline;
import static com.lex0v0.piranport.util.ManufacturingText.metal;
import static com.lex0v0.piranport.util.ManufacturingText.time;

import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingFilter;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingJob;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.menu.ManufacturingMenu;
import com.lex0v0.piranport.content.menu.ShipCargoMenuBridge;
import com.lex0v0.piranport.network.payload.ManufacturingActionPayload;
import com.lex0v0.piranport.content.recipe.ManufacturingRecipe;
import com.lex0v0.piranport.util.ManufacturingText;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

// 船坞与开发工厂共用舰R定稿布局；工厂整体右移36像素，默认字体随整体GUI等比适配小窗口。
public abstract class ManufacturingScreen<M extends ManufacturingMenu<?, ?, E>, E, F extends ManufacturingFilter, D extends ManufacturingFilterDialog<F>>
        extends AbstractContainerScreen<M> {
    protected static final int WHITE = ManufacturingGuiStyle.TEXT, MUTED = ManufacturingGuiStyle.MUTED, ORANGE = 0xffedb05d, GREEN = 0xff8acb98;
    // 两台设施的差异项：右移量、标签页、预览区高度、需求数值可用宽度（0为固定94）和预览悬浮高度。
    protected record Layout(int offset, List<String> tabs, int previewHeight, int countsSpan, int modelHoverHeight) {}
    private final Layout layout;
    private final String prefix;
    protected final CargoBottomPanelHelper cargoPanel;
    private final List<MachineButton> tabs = new ArrayList<>();
    private MachineButton filter, search, build, confirm, back;
    private D filterDialog;
    private UUID confirmation;
    private int confirmationWidth, confirmationButtonY;
    private float screenScale = 1;
    private int rawMouseX, rawMouseY;
    private boolean draggingScrollbar;
    private boolean focusReturnOnNextTick;

    protected ManufacturingScreen(M menu, Inventory inventory, Component title, Layout layout) {
        super(menu, inventory, title); imageWidth = 348 + layout.offset(); imageHeight = 252;
        this.layout = layout; this.prefix = menu.translationPrefix();
        int half = layout.offset() / 2;
        this.cargoPanel = new CargoBottomPanelHelper(new CargoBottomPanelHelper.Geometry(
                150 + half, 164, 150 + half, 151, 240 + half, 149, 316 + half, 172));
    }

    protected abstract ManufacturingBlockEntity<? extends ManufacturingRecipe, ?> machine();
    protected abstract E entry(ResourceLocation id);
    // 产物槽中的完成品对应的条目，用于待取状态与预览。
    protected abstract E outputEntry();
    protected abstract String translationKey(E entry);
    protected abstract Component classification(E entry);
    protected abstract List<E> visible(F filter);
    protected abstract F currentFilter();
    protected abstract void applyFilter(F filter);
    protected abstract F emptyFilter();
    protected abstract D openDialog(F initial);
    // 预览区与列表图标由各设施绘制。
    protected abstract void drawPreview(GuiGraphics g, E preview, int mouseX, int mouseY);
    protected abstract void drawListIcon(GuiGraphics g, E entry, int x, int y, boolean available);
    protected abstract void drawBuildTab(GuiGraphics g, int x, int y);
    // 需求区悬浮内容；工厂按行显示全部资源，船坞只显示弹药规划。
    protected abstract void requirementTooltip(List<Component> lines, int x, int y);

    protected final Component tr(String key, Object... args) { return Component.translatable(prefix + key, args); }
    protected final int dx(int x) { return x + layout.offset(); }
    protected final void action(int kind, CompoundTag data) { PacketDistributor.sendToServer(new ManufacturingActionPayload(menu.containerId, kind, data)); }
    private void browseChanged() { menu.normalizeBrowse(); action(0, menu.browse.save()); }
    protected final ManufacturingJob<? extends ManufacturingRecipe> job() { return machine().job(); }
    protected final E selected() { var id = menu.browse.selected; return id == null ? null : entry(id); }
    protected final ManufacturingRecipe recipe() { var id = menu.browse.selected; return id == null || selected() == null ? null : machine().recipe(id); }
    private ResourceLocation id(E entry) { return menu.entryId(entry); }

    // 子类页签与底部舰仓视图扩展点（船坞保持默认行为零变动）。
    protected boolean isTabUnlocked(int tabIndex) { return tabIndex == 0; }
    protected int activeTabIndex() { return 0; }
    protected void onTabSelected(int tabIndex) {}
    protected void drawCustomTab(GuiGraphics g, int tabIndex, int x, int y) {}
    protected boolean isBuildPageActive() { return activeTabIndex() == 0; }
    protected boolean isCustomBottomRightActive() { return menu.cargoBridge().cargoViewActive(); }
    protected Component activeHeaderTitle() { return title; }
    protected void initCustomWidgets() {}
    protected void refreshCustomWidgets(boolean modal) {}
    protected void renderCustomUpper(GuiGraphics g, float partialTick, int mouseX, int mouseY) {}
    protected void renderCustomBottom(GuiGraphics g, int mouseX, int mouseY) {
        cargoPanel.render(g, font, leftPos, topPos, mouseX, mouseY, menu, playerInventoryTitle, false);
    }
    protected void renderCustomForeground(GuiGraphics g, int mouseX, int mouseY) {}
    protected boolean handleCustomMouseClicked(double x, double y, int button) { return false; }
    protected boolean handleCustomMouseScrolled(double x, double y, double vertical) { return false; }
    protected void drawCustomTooltips(GuiGraphics g, int mx, int my, int screenX, int screenY) {}
    protected boolean hasCustomHoverTooltip(int mx, int my) { return false; }

    protected int currentLayoutKey() {
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        return Objects.hash(activeTabIndex(), bridge.cargoViewActive(), bridge.rowOffset(),
                bridge.layoutRevision(), menu.observedCoreGeneration());
    }

    // 布局/页签/舰仓行变更立即作废在途客户端拖拽手势，并吞掉对应松手事件，防止释放时整组发包写入新行。
    protected final void cancelClientDragGesture(boolean swallowReleaseIfActive) {
        boolean wasBar = cargoPanel.cancelScrollbar();
        if (swallowReleaseIfActive && wasBar) cargoPanel.setSwallowNextRelease();
        cancelItemSlotDrag(swallowReleaseIfActive);
    }

    protected final void cancelItemSlotDrag(boolean swallowReleaseIfActive) {
        boolean active = cargoPanel.isDragGestureActive() || this.isQuickCrafting || !this.quickCraftSlots.isEmpty();
        this.isQuickCrafting = false;
        this.quickCraftSlots.clear();
        clearDraggingState();
        cargoPanel.clearDragGestureTracking();
        if (swallowReleaseIfActive && active) cargoPanel.setSwallowNextRelease();
    }

    @Override protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        return hoveredSlot != null && hoveredSlot.index >= ManufacturingBlockEntity.CACHE_START
                && hoveredSlot.index < ManufacturingBlockEntity.TOTAL_SLOTS
                ? ManufacturingText.ammunitionTooltip(lines, stack) : lines;
    }

    @Override protected void init() {
        F draft = filterDialog == null ? null : filterDialog.value();
        filterDialog = null;
        screenScale = Math.min(1, Math.min((width - 12) / (float) imageWidth, (height - 12) / 280f));
        screenScale = Math.max(.25f, screenScale);
        width = (int) (width / screenScale); height = (int) (height / screenScale);
        super.init(); topPos = Math.max(25, topPos);
        tabs.clear();
        for (int i = 0; i < layout.tabs().size(); i++) {
            final int tabIdx = i;
            tabs.add(addRenderableWidget(new MachineButton(leftPos + 8 + i * 28, topPos - 24, 26, 25,
                    tr(layout.tabs().get(i)), b -> { if (isTabUnlocked(tabIdx)) onTabSelected(tabIdx); }, i)));
        }
        filter = addRenderableWidget(new MachineButton(leftPos + dx(76), topPos + 24, 116, 12, tr("all"), b -> {
            menu.browse.all = !menu.browse.all; menu.browse.scroll = 0; browseChanged();
        }, -3));
        search = addRenderableWidget(new MachineButton(leftPos + dx(192), topPos + 24, 12, 12, tr("search"), b -> openFilter(currentFilter()), -4));
        build = addRenderableWidget(new MachineButton(leftPos + dx(212), topPos + 90, 128, 16, tr("build"), b -> {
            if (job() != null) {
                confirmation = job().id; layoutConfirmation(); refreshButtons(); focusReturnOnNextTick = true;
            } else {
                CompoundTag data = new CompoundTag();
                if (selected() != null) data.putString(menu.targetKey(), id(selected()).toString());
                action(1, data);
            }
        }, -1));
        confirm = addWidget(new MachineButton(0, 0, 64, 18, tr("confirm_cancel"), b -> {
            if (confirmation != null) {
                CompoundTag data = new CompoundTag(); data.putUUID("Job", confirmation);
                action(2, data); dismissConfirmation();
            }
        }, -1));
        back = addWidget(new MachineButton(0, 0, 64, 18, tr("return"), b -> dismissConfirmation(), -1));
        initCustomWidgets();
        refreshButtons();
        if (confirmation != null) { layoutConfirmation(); setFocused(back); }
        else if (draft != null) openFilter(draft);
    }

    private void dismissConfirmation() { confirmation = null; refreshButtons(); setFocused(build); }
    private void openFilter(F initial) {
        draggingScrollbar = false;
        filterDialog = openDialog(initial);
        filterDialog.widgets().forEach(this::addWidget); refreshButtons(); setFocused(filterDialog.input);
    }

    // 弹窗回调：应用后同步浏览状态，返回或应用后关闭。
    protected final void filterApplied(F value) { applyFilter(value); menu.browse.scroll = 0; browseChanged(); closeFilter(); }
    protected final void closeFilter() {
        filterDialog.widgets().forEach(this::removeWidget); filterDialog = null;
        refreshButtons(); setFocused(search);
    }
    protected final int dialogCenterX() { return leftPos + imageWidth / 2; }
    protected final int dialogCenterY() { return topPos + imageHeight / 2; }

    protected final void refreshButtons() {
        boolean modal = confirmation != null || filterDialog != null;
        boolean buildPage = isBuildPageActive();
        tabs.forEach(tab -> tab.active = !modal && isTabUnlocked(tab.kind));
        filter.visible = search.visible = build.visible = buildPage;
        filter.active = search.active = buildPage && !modal;
        boolean output = !machine().stack(ManufacturingBlockEntity.OUTPUT_SLOT).isEmpty();
        build.setMessage(job() == null ? tr("build") : tr("cancel"));
        build.active = buildPage && !modal && !minecraft.player.isSpectator() && (job() != null || output || (selected() != null
                && machine().permitted(id(selected())) && machine().affordable(id(selected()))));
        confirm.visible = back.visible = confirmation != null; confirm.active = back.active = confirmation != null;
        refreshCustomWidgets(modal);
    }

    @Override protected void containerTick() {
        super.containerTick(); menu.normalizeBrowse();
        if (confirmation != null) {
            var actual = job();
            if (actual == null || !actual.id.equals(confirmation)) dismissConfirmation();
        }
        refreshButtons();
        if (focusReturnOnNextTick && confirmation != null) { setFocused(back); focusReturnOnNextTick = false; }
        cargoPanel.cancelScrollbarIfInvalid(menu);
        if (cargoPanel.isDragGestureActive() && currentLayoutKey() != cargoPanel.dragGestureLayoutKey()) {
            cancelItemSlotDrag(true);
        }
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        renderCustomForeground(graphics, mouseX, mouseY);
    }

    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int fuel = machine().fuel().getAmount(), capacity = machine().fuelCapacity();
        Component header = activeHeaderTitle();
        boolean customBottom = isCustomBottomRightActive();
        if (isBuildPageActive()) {
            ManufacturingGuiStyle.background(g, leftPos, topPos, imageWidth, font.width(header), layout.previewHeight(), customBottom);
        } else {
            ManufacturingGuiStyle.shell(g, leftPos, topPos, imageWidth, font.width(header));
            ManufacturingGuiStyle.lowerSharedSection(g, leftPos, topPos, imageWidth, customBottom);
        }
        g.drawString(font, header, leftPos + 8, topPos + 7, WHITE, false);
        if (!customBottom) {
            g.drawString(font, playerInventoryTitle, leftPos + 150 + layout.offset() / 2, topPos + 152, WHITE, false);
        }
        center(g, tr("fuel"), 36 + layout.offset() / 2, 224, MUTED);
        center(g, tr("cache"), 90 + layout.offset() / 2, 224, MUTED);
        center(g, Component.literal(fuel + " / " + capacity + " mB"), 68 + layout.offset() / 2, 236, WHITE);
        ManufacturingGuiStyle.fuel(g, leftPos + 31 + layout.offset() / 2, topPos + 166, Math.clamp((int) (fuel * 50L / capacity), 0, 50));
        if (isBuildPageActive()) {
            E preview = preview();
            drawPreview(g, preview, mouseX, mouseY);
            drawList(g);
            drawRequirements(g);
            drawProgress(g);
        } else {
            renderCustomUpper(g, partialTick, mouseX, mouseY);
        }
        renderCustomBottom(g, mouseX, mouseY);
    }

    protected final void center(GuiGraphics g, Component text, int x, int y, int color) { g.drawString(font, text, leftPos + x - font.width(text) / 2, topPos + y, color, false); }
    protected final String shorten(String value, int width) {
        if (font.width(value) <= width) return value;
        return font.plainSubstrByWidth(value, Math.max(0, width - font.width("…"))) + "…";
    }

    protected final Component name(E entry, String suffix, int width) {
        Component tail = suffix.isEmpty() ? Component.empty() : tr(suffix).copy().withStyle(suffix.equals("building") ? ChatFormatting.GOLD : ChatFormatting.GREEN);
        return Component.literal(shorten(Component.translatable(translationKey(entry)).getString(), Math.max(0, width - font.width(tail)))).append(tail);
    }

    private String stateFor(E entry) {
        if (job() != null && job().recipe.target().equals(id(entry))) return "building";
        E output = outputEntry();
        return output != null && id(output).equals(id(entry)) ? "pending" : "";
    }

    // 未选择时预览产物槽中的完成品；船坞在图纸存在时保留空白预览。
    protected E preview() { E preview = selected(); return preview == null ? outputEntry() : preview; }

    private void drawList(GuiGraphics g) {
        List<E> entries = visible(currentFilter()); int start = menu.browse.scroll;
        if (entries.isEmpty() && currentFilter().active()) center(g, tr("no_matches"), dx(136), 80, MUTED);
        for (int row = 0; row < 4 && start + row < entries.size(); row++) {
            var entry = entries.get(start + row); int x = leftPos + dx(77), y = topPos + 38 + row * 24;
            boolean available = machine().permitted(id(entry)) && machine().affordable(id(entry));
            ManufacturingGuiStyle.listRow(g, x, y, available, id(entry).equals(menu.browse.selected));
            drawListIcon(g, entry, x, y, available);
            g.drawString(font, name(entry, stateFor(entry), 96), x + 19, y + 3, available ? WHITE : MUTED, false);
            var recipe = machine().recipe(id(entry)); String time = recipe == null ? "--:--" : time(recipe.ticks());
            g.drawString(font, shorten(classification(entry).getString(), 92 - font.width(time)), x + 19, y + 13, MUTED, false);
            g.drawString(font, time, x + 115 - font.width(time), y + 13, MUTED, false);
            if (stateFor(entry).equals("building")) g.fill(x, y, x + 1, y + 23, ORANGE);
        }
        g.fill(leftPos + dx(197), topPos + 38, leftPos + dx(202), topPos + 134, 0xff142737);
        int thumb = entries.size() <= 4 ? 96 : Math.max(12, 96 * 4 / entries.size());
        int top = entries.size() <= 4 ? 0 : (96 - thumb) * start / (entries.size() - 4);
        g.fill(leftPos + dx(198), topPos + 38 + top, leftPos + dx(201), topPos + 38 + top + thumb, 0xff617d91);
    }

    private void drawRequirements(GuiGraphics g) {
        g.drawString(font, tr("requirements"), leftPos + dx(217), topPos + 28, MUTED, false);
        g.fill(leftPos + dx(216), topPos + 38, leftPos + dx(336), topPos + 39, 0xff4b6578);
        var recipe = recipe(); if (recipe == null) return;
        var cache = machine().materials();
        long[] available = {machine().fuel().getAmount(), ManufacturingMaterials.ammunition(cache), ManufacturingMaterials.available(cache, "steel"), ManufacturingMaterials.available(cache, "aluminum")};
        int[] required = {recipe.fuel(), recipe.ammunition(), recipe.steel() * 9, recipe.aluminum() * 9};
        String[] keys = {"fuel", "ammunition", "steel", "aluminum"};
        for (int row = 0; row < 4; row++) {
            int y = topPos + 42 + row * 10; boolean missing = available[row] < required[row];
            if (missing) g.fill(leftPos + dx(216), y - 1, leftPos + dx(336), y + 8, 0xff50313b);
            int color = missing ? 0xffec7979 : WHITE;
            g.drawString(font, tr(keys[row]), leftPos + dx(217), y, color, false);
            String need = Long.toString(row >= 2 ? required[row] / 9 : required[row]);
            String have = row >= 2 ? metal(available[row]) : Long.toString(available[row]);
            String unit = row == 0 ? "mB" : tr(row == 1 ? "unit_points" : "unit_ingots").getString();
            int room = layout.countsSpan() == 0 ? 94 : Math.min(94, layout.countsSpan() - font.width(tr(keys[row])) - 5);
            String counts = shorten(need + " / " + have + " " + unit, room);
            g.drawString(font, counts, leftPos + dx(336) - font.width(counts), y, color, false);
        }
    }

    private void drawProgress(GuiGraphics g) {
        int x = leftPos + dx(236), y = topPos + 124;
        int fill = job() == null ? 0 : (int) (68L * job().elapsed() / job().recipe.ticks());
        g.fill(x, y + 4, x + 69, y + 9, 0xff1b425d);
        if (fill > 0) g.fillGradient(x, y + 4, x + fill, y + 9, 0xff4bd2ef, 0xff158fbd);
        g.fill(x, y + 3, x + 69, y + 4, ManufacturingGuiStyle.SELECTED); g.fill(x, y + 9, x + 69, y + 10, ManufacturingGuiStyle.SELECTED);
        for (int row = 0; row < 15; row++) {
            int right = 78 - Math.abs(row - 7);
            g.fill(x + 68, y + row - 1, x + right, y + row, ManufacturingGuiStyle.SELECTED);
            if (right > 70) g.fill(x + 69, y + row - 1, x + right - 1, y + row, 0xff1b425d);
        }
        E task = job() != null ? entry(job().recipe.target()) : outputEntry();
        if (task != null) center(g, name(task, job() != null ? "building" : "pending", 128), dx(276), 110, WHITE);
    }

    protected final float screenScale() { return screenScale; }
    protected final int rawMouseX() { return rawMouseX; }
    protected final int rawMouseY() { return rawMouseY; }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.rawMouseX = mouseX;
        this.rawMouseY = mouseY;
        int mx = (int) (mouseX / screenScale), my = (int) (mouseY / screenScale);
        g.pose().pushPose(); g.pose().scale(screenScale, screenScale, 1);
        super.render(g, mx, my, partialTick);
        if (confirmation != null) {
            g.pose().pushPose(); g.pose().translate(0, 0, 400);
            drawConfirmation(g, mx, my, partialTick); g.pose().popPose();
        } else if (filterDialog != null) {
            g.pose().pushPose(); g.pose().translate(0, 0, 400);
            g.fill(0, 0, width, height, 0xb0000000); filterDialog.render(g, mx, my, partialTick); g.pose().popPose();
        }
        g.pose().popPose();
        if (filterDialog != null) {
            var lines = filterDialog.tooltip(mx, my);
            if (!lines.isEmpty()) g.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (confirmation == null) {
            if (hoveredSlot != null && hoveredSlot.index == ManufacturingBlockEntity.BLUEPRINT_SLOT && job() != null) {
                var stack = hoveredSlot.getItem();
                var lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, stack));
                lines.add(tr("reserved")); lines.add(tr("refill"));
                g.renderTooltip(font, lines, stack.getTooltipImage(), stack, mouseX, mouseY);
            } else if (cargoPanel.hasDisabledCargoTooltip(mx, my, leftPos, topPos, menu)) {
                cargoPanel.renderDisabledCargoTooltip(g, font, mouseX, mouseY);
            } else if (hasCustomHoverTooltip(mx, my)) {
                drawCustomTooltips(g, mx, my, mouseX, mouseY);
            } else { renderTooltip(g, mouseX, mouseY); drawTooltips(g, mx, my, mouseX, mouseY); }
        }
    }

    protected final boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= leftPos + left && x < leftPos + left + width && y >= topPos + top && y < topPos + top + height;
    }

    private void drawTooltips(GuiGraphics g, int x, int y, int screenX, int screenY) {
        List<Component> lines = new ArrayList<>();
        if (inside(x, y, 8, -24, 28 * tabs.size() - 2, 24)) {
            int index = (x - leftPos - 8) / 28;
            if (index < tabs.size()) { lines.add(tabs.get(index).getMessage()); if (!isTabUnlocked(index)) lines.add(tr("locked")); }
        } else if (inside(x, y, 29 + layout.offset() / 2, 164, 14, 54)) lines.add(tr("fuel_controls"));
        else if (!isBuildPageActive()) {
            drawCustomTooltips(g, x, y, screenX, screenY);
            return;
        } else if (inside(x, y, dx(192), 24, 12, 12)) {
            lines.add(tr(currentFilter().active() ? "filter_active" : "search"));
            lines.add(tr("filter_left"));
            if (currentFilter().active()) lines.add(tr("filter_right"));
        } else if (inside(x, y, dx(236), 122, 80, 18) && job() != null) {
            var task = job(); var entry = entry(task.recipe.target());
            if (entry != null) { lines.add(Component.translatable(translationKey(entry)).append(tr("building"))); lines.add(classification(entry)); }
            lines.add(tr("progress", time(task.elapsed()), time(task.recipe.ticks()), time(task.recipe.ticks() - task.elapsed())));
            lines.add(tr("spent")); lines.add(tr("refund_metals", task.recipe.steel(), task.recipe.aluminum()));
            lines.add(Component.literal(task.fuel.getAmount() + " mB"));
            task.ammunition.forEach(stack -> lines.add(stack.getHoverName().copy().append(" ×" + stack.getCount())));
        } else if (inside(x, y, dx(212), 108, 128, 12)) {
            var entry = job() == null ? outputEntry() : entry(job().recipe.target());
            if (entry != null) { lines.add(Component.translatable(translationKey(entry)).append(tr(job() == null ? "pending" : "building"))); lines.add(classification(entry)); }
        } else if (inside(x, y, 8, 24, 60 + layout.offset(), layout.modelHoverHeight()) && preview() != null) {
            lines.add(Component.translatable(translationKey(preview()))); lines.add(classification(preview()));
        }
        else if (inside(x, y, dx(77), 38, 119, 96)) {
            int row = (y - topPos - 38) / 24 + menu.browse.scroll; var entries = visible(currentFilter());
            if (row < entries.size()) { var entry = entries.get(row); MutableComponent line = Component.translatable(translationKey(entry)); String state = stateFor(entry); if (!state.isEmpty()) line.append(tr(state)); lines.add(line); lines.add(classification(entry)); }
        } else if (recipe() != null) requirementTooltip(lines, x, y);
        if (!lines.isEmpty()) g.renderComponentTooltip(font, lines, screenX, screenY);
    }

    // 当前缓存下的弹药扣料规划，供需求区悬浮显示。
    protected final void ammunitionPlan(List<Component> lines, ManufacturingRecipe value) {
        var plan = ManufacturingMaterials.plan(machine().materials(), value);
        if (plan == null) return;
        int points = plan.ammunition().stream().mapToInt(stack -> AmmunitionItem.points(stack) * stack.getCount()).sum();
        lines.add(tr("ammo_budget", value.ammunition(), points));
        plan.ammunition().forEach(stack -> lines.add(stack.getHoverName().copy().append(" ×" + stack.getCount())));
    }

    private List<FormattedCharSequence> confirmationLines(int width) {
        List<Component> lines = new ArrayList<>(); var task = job();
        if (task == null) return List.of();
        var entry = entry(task.recipe.target());
        lines.add(entry == null ? Component.literal(task.recipe.target().toString()) : Component.translatable(translationKey(entry)));
        lines.add(tr("refund_metals", task.recipe.steel(), task.recipe.aluminum()));
        MutableComponent ammo = Component.empty();
        for (var stack : task.ammunition) { if (!ammo.getString().isEmpty()) ammo.append(", "); ammo.append(stack.getHoverName()).append(" ×" + stack.getCount()); }
        lines.add(tr("refund_ammo", ammo));
        int loss = machine().destroyedFuelOnCancel();
        lines.add(tr("refund_fuel", task.fuel.getAmount() - loss));
        if (loss > 0) lines.add(tr("fuel_loss", loss).copy().withStyle(ChatFormatting.RED));
        return lines.stream().flatMap(line -> font.split(line, width).stream()).toList();
    }

    private void layoutConfirmation() {
        int buttonWidth = Math.max(56, Math.max(font.width(tr("confirm_cancel")), font.width(tr("return"))) + 16);
        confirm.setWidth(buttonWidth); back.setWidth(buttonWidth);
        int contentWidth = Math.max(font.width(tr("confirm")), confirmationLines(216).stream().mapToInt(font::width).max().orElse(0));
        confirmationWidth = Math.max(2 * buttonWidth + 8 + 24, Math.min(240, contentWidth + 24));
        int height = confirmationHeight();
        confirmationButtonY = topPos + (imageHeight - height) / 2 + height - 28;
        confirm.setPosition(leftPos + (imageWidth - 8) / 2 - buttonWidth, confirmationButtonY);
        back.setPosition(leftPos + (imageWidth + 8) / 2, confirmationButtonY);
    }

    private int confirmationHeight() {
        return 10 + font.split(tr("confirm"), confirmationWidth - 24).size() * 11 + 8 + confirmationLines(confirmationWidth - 24).size() * 11 + 10 + 18 + 10;
    }

    private void drawConfirmation(GuiGraphics g, int mx, int my, float tick) {
        g.fill(0, 0, width, height, 0xb0000000);
        int h = confirmationHeight(), x = leftPos + (imageWidth - confirmationWidth) / 2, y = confirmationButtonY + 28 - h;
        ManufacturingGuiStyle.modal(g, x, y, confirmationWidth, h);
        int at = y + 10;
        for (var line : font.split(tr("confirm"), confirmationWidth - 24)) { g.drawString(font, line, x + (confirmationWidth - font.width(line)) / 2, at, WHITE, false); at += 11; }
        at += 8;
        for (var line : confirmationLines(confirmationWidth - 24)) { g.drawString(font, line, x + (confirmationWidth - font.width(line)) / 2, at, WHITE, false); at += 11; }
        confirm.render(g, mx, my, tick); back.render(g, mx, my, tick);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (cargoPanel.blockButtonWhileDragging(button)) return true;
        cargoPanel.clearSwallowNextRelease();
        x /= screenScale; y /= screenScale;
        if (filterDialog != null) {
            for (AbstractWidget widget : filterDialog.widgets()) if (widget.mouseClicked(x, y, button)) {
                if (filterDialog != null) setFocused(widget);
                return true;
            }
            return true;
        }
        if (confirmation != null) { if (!confirm.mouseClicked(x, y, button)) back.mouseClicked(x, y, button); return true; }
        if ((button == 0 || button == 1) && inside(x, y, 29 + layout.offset() / 2, 164, 14, 54) && !menu.getCarried().isEmpty()) {
            CompoundTag data = new CompoundTag(); data.putBoolean("Inject", button == 0); action(3, data); return true;
        }
        if (cargoPanel.handleMouseClicked(x, y, button, leftPos, topPos, menu,
                null, () -> cancelItemSlotDrag(true), () -> cancelClientDragGesture(true), this::action)) {
            return true;
        }
        if (handleCustomMouseClicked(x, y, button)) return true;
        if (isBuildPageActive()) {
            if (button == 1 && inside(x, y, dx(192), 24, 12, 12)) {
                if (currentFilter().active()) {
                    applyFilter(emptyFilter()); menu.browse.scroll = 0; browseChanged(); refreshButtons();
                    search.playDownSound(minecraft.getSoundManager());
                }
                return true;
            }
            if (button == 0 && inside(x, y, dx(197), 38, 5, 96)) { draggingScrollbar = true; scrollTo(y); return true; }
            if (button == 0 && inside(x, y, dx(77), 38, 119, 96)) {
                int row = (int) (y - topPos - 38) / 24 + menu.browse.scroll; var entries = visible(currentFilter());
                if (row < entries.size()) { menu.browse.selected = id(entries.get(row)); browseChanged(); refreshButtons(); }
                return true;
            }
        }
        boolean handled = super.mouseClicked(x, y, button);
        // 点击搜索按钮打开弹窗后，默认处理会把焦点设回按钮，需要交还输入框。
        if (filterDialog != null) setFocused(filterDialog.input);
        if (this.isQuickCrafting || !this.quickCraftSlots.isEmpty()) {
            cargoPanel.markDragGesture(currentLayoutKey());
        }
        return handled;
    }

    private void scrollTo(double y) { int max = Math.max(0, visible(currentFilter()).size() - 4); menu.browse.scroll = Math.clamp((int) Math.round((y - topPos - 38) / 96 * max), 0, max); browseChanged(); }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (cargoPanel.handleMouseDragged(y / screenScale, button, topPos, menu, () -> cancelItemSlotDrag(true), this::action)) {
            return true;
        }
        if (cargoPanel.isButtonBlocked(button) || cargoPanel.isSwallowNextRelease()) return true;
        if (cargoPanel.isDragGestureActive() && currentLayoutKey() != cargoPanel.dragGestureLayoutKey()) {
            cancelItemSlotDrag(true);
            return true;
        }
        if (filterDialog != null) { filterDialog.input.mouseDragged(x / screenScale, y / screenScale, button, dx / screenScale, dy / screenScale); return true; }
        if (confirmation != null) return true;
        if (draggingScrollbar) { scrollTo(y / screenScale); return true; }
        boolean handled = super.mouseDragged(x / screenScale, y / screenScale, button, dx / screenScale, dy / screenScale);
        if (this.isQuickCrafting && !cargoPanel.isDragGestureActive()) {
            cargoPanel.markDragGesture(currentLayoutKey());
        }
        return handled;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        draggingScrollbar = false;
        if (cargoPanel.handleMouseReleased(y / screenScale, button, topPos, menu, () -> cancelItemSlotDrag(true), this::action)) {
            return true;
        }
        if (cargoPanel.isSwallowNextRelease()
                || (cargoPanel.isDragGestureActive() && currentLayoutKey() != cargoPanel.dragGestureLayoutKey())) {
            cancelItemSlotDrag(false);
            cargoPanel.clearSwallowNextRelease();
            return true;
        }
        boolean handled = filterDialog != null || confirmation != null || super.mouseReleased(x / screenScale, y / screenScale, button);
        cargoPanel.clearDragGestureTracking();
        return handled;
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (filterDialog != null || confirmation != null) return true;
        double lx = x / screenScale, ly = y / screenScale;
        if (cargoPanel.handleMouseScrolled(lx, ly, vertical, leftPos, topPos, menu, () -> cancelItemSlotDrag(true), this::action)) return true;
        if (handleCustomMouseScrolled(lx, ly, vertical)) return true;
        if (isBuildPageActive() && inside(lx, ly, dx(76), 24, 128, 112)) { int max = Math.max(0, visible(currentFilter()).size() - 4); menu.browse.scroll = Math.clamp(menu.browse.scroll - (int) Math.signum(vertical), 0, max); browseChanged(); return true; }
        return super.mouseScrolled(x / screenScale, y / screenScale, horizontal, vertical);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (filterDialog != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) closeFilter();
            else if (key == GLFW.GLFW_KEY_TAB) {
                var widgets = filterDialog.widgets(); int at = widgets.indexOf(getFocused());
                setFocused(widgets.get(Math.floorMod(at + (Screen.hasShiftDown() ? -1 : 1), widgets.size())));
            } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (getFocused() instanceof Button button) button.onPress(); else filterDialog.apply.onPress();
            } else if (getFocused() instanceof Button button && key == GLFW.GLFW_KEY_SPACE) button.onPress();
            else if (getFocused() == filterDialog.input) filterDialog.input.keyPressed(key, scan, modifiers);
            return true;
        }
        if (confirmation != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) dismissConfirmation();
            else if (key == GLFW.GLFW_KEY_TAB || key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) setFocused(getFocused() == back ? confirm : back);
            else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) { if (getFocused() == confirm) confirm.onPress(); else back.onPress(); }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean charTyped(char character, int modifiers) {
        if (filterDialog != null) { if (getFocused() == filterDialog.input) filterDialog.input.charTyped(character, modifiers); return true; }
        return confirmation != null || super.charTyped(character, modifiers);
    }

    // kind：0为制造页签，1–2为锁定页签，-3为显示全部，-4为搜索，-1为普通按钮。
    private final class MachineButton extends Button {
        private final int kind;
        private MachineButton(int x, int y, int w, int h, Component label, OnPress pressed, int kind) { super(x, y, w, h, label, pressed, DEFAULT_NARRATION); this.kind = kind; }
        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float tick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            if (kind >= 0) {
                ManufacturingGuiStyle.tab(g, x, y, w, h, kind == activeTabIndex());
                if (kind == 0) {
                    drawBuildTab(g, x, y);
                    var task = job(); boolean pending = !machine().stack(ManufacturingBlockEntity.OUTPUT_SLOT).isEmpty();
                    if (task != null || pending) { g.fill(x + 20, y + 3, x + 24, y + 7, 0xff132637); g.fill(x + 21, y + 4, x + 24, y + 7, task != null ? ORANGE : GREEN); }
                } else if (isTabUnlocked(kind)) {
                    drawCustomTab(g, kind, x, y);
                } else {
                    int color = 0xff8295a4;
                    if (kind == 1) { g.fill(x + 10, y + 10, x + 16, y + 20, color); g.fill(x + 8, y + 10, x + 18, y + 13, color); g.fill(x + 10, y + 8, x + 16, y + 10, color); g.fill(x + 12, y + 6, x + 14, y + 8, color); }
                    else { g.fill(x + 8, y + 7, x + 12, y + 18, color); g.fill(x + 12, y + 14, x + 18, y + 18, color); g.fill(x + 15, y + 8, x + 19, y + 12, color); g.fill(x + 12, y + 10, x + 17, y + 15, color); }
                    g.fill(x + 18, y + 14, x + 25, y + 22, 0xff142737); g.fill(x + 20, y + 12, x + 24, y + 17, 0xff142737);
                    g.fill(x + 20, y + 16, x + 24, y + 20, 0xffa0aeba); g.fill(x + 21, y + 14, x + 23, y + 16, 0xffa0aeba);
                }
                if (isHoveredOrFocused() && active) outline(g, x + 1, y + 1, w - 2, h - 2, 0xff86b9dc);
                return;
            }
            ManufacturingGuiStyle.button(g, x, y, w, h, active, isHoveredOrFocused());
            if (kind == -3) { g.fill(x + 4, y + 3, x + 10, y + 9, 0xff8da9bd); g.fill(x + 5, y + 4, x + 9, y + 8, 0xff19364c); if (menu.browse.all) g.fill(x + 6, y + 5, x + 9, y + 8, 0xff65b5ec); g.drawString(font, getMessage(), x + 15, y + 2, WHITE, false); }
            else if (kind == -4) {
                boolean filtered = currentFilter().active(); int color = filtered ? 0xff83d3ff : WHITE;
                if (filtered) { g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xff245e85); outline(g, x, y, w, h, 0xff65b5ec); }
                outline(g, x + 3, y + 2, 5, 5, color); g.fill(x + 7, y + 7, x + 9, y + 9, color); g.fill(x + 9, y + 9, x + 10, y + 10, color);
                if (filtered) { g.fill(x + 1, y + 7, x + 6, y + 8, color); g.fill(x + 2, y + 8, x + 5, y + 9, color); g.fill(x + 3, y + 9, x + 4, y + 11, color); }
            }
            else { g.drawString(font, getMessage(), x + (w - font.width(getMessage())) / 2, y + (h - 8) / 2, active ? WHITE : MUTED, false);
                for (int base = 0; base < 2; base++) for (int row = 0; row < 8; row++) g.fill(x + w - 13 + base * 5 - row / 2, y + 4 + row, x + w - 10 + base * 5 - row / 2, y + 5 + row, 0x704884ad); }
        }
    }
}
