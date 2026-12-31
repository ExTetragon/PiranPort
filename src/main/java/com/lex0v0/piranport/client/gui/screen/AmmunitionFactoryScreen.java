package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity.AutoMode;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionJob;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionMaterials;
import com.lex0v0.piranport.content.menu.AmmunitionFactoryMenu;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.domain.ammunition.AmmunitionCategory;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.network.payload.AmmunitionFactoryActionPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ManufacturingText;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

// 弹药生产线界面：复用海军蓝底板与控件规范，使用 renderFakeItem 渲染图标、暖琥珀 3s 原地中断确认与真实视口 Tooltip。
public final class AmmunitionFactoryScreen extends ScaledContainerScreen<AmmunitionFactoryMenu> {
    private static final int TEXT = NavalGuiTheme.TEXT_MAIN;
    private static final int MUTED = NavalGuiTheme.TEXT_MUTED;
    private static final int ORANGE = NavalGuiTheme.AMBER;
    private static final CargoBottomPanelHelper.Geometry CARGO_GEO =
            new CargoBottomPanelHelper.Geometry(93, 170, 93, 157, 183, 155, 259, 172);
    private static final Map<AmmunitionCategory, List<AmmunitionType>> ENTRIES_BY_CATEGORY = buildEntriesByCategory();

    private final CargoBottomPanelHelper cargoPanel = new CargoBottomPanelHelper(CARGO_GEO);
    private final UiFrame.InPlaceConfirm interruptConfirm = new UiFrame.InPlaceConfirm();
    private final List<LineButton> categories = new ArrayList<>();
    private final List<LineButton> types = new ArrayList<>();
    private Item[] materialIcons;
    private LineButton run;
    private LineButton modeBtn;
    private LineButton wirelessBtn;
    private Button helpBtn;
    private EditBox quantity;
    private boolean dragging;
    private boolean dirty;
    private boolean settingText;

    public AmmunitionFactoryScreen(AmmunitionFactoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 348;
        this.imageHeight = 252;
    }

    private static Map<AmmunitionCategory, List<AmmunitionType>> buildEntriesByCategory() {
        EnumMap<AmmunitionCategory, List<AmmunitionType>> map = new EnumMap<>(AmmunitionCategory.class);
        for (AmmunitionCategory category : AmmunitionCategory.values()) {
            map.put(category, Arrays.stream(AmmunitionType.values()).filter(t -> t.category() == category).toList());
        }
        return map;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.piranport.ammunition_factory." + key, args);
    }

    private AmmunitionFactoryRecipe recipe() {
        return menu.factory.recipe(menu.browse.selected.id());
    }

    private AmmunitionJob job() {
        return menu.factory.job();
    }

    private List<AmmunitionType> entries() {
        return ENTRIES_BY_CATEGORY.getOrDefault(menu.browse.category(), List.of());
    }

    private void action(int kind, CompoundTag data) {
        PacketDistributor.sendToServer(new AmmunitionFactoryActionPayload(menu.containerId, kind, data));
    }

    private void browseChanged() {
        action(0, menu.browse.save());
    }

    private long input() {
        try {
            return Long.parseLong(quantity.getValue());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private int normalized() {
        var r = recipe();
        return r == null ? 0 : AmmunitionMaterials.normalize(input(), r.count(), menu.factory.maximum(r));
    }

    private void displayQuantity(int value) {
        settingText = true;
        quantity.setValue(Integer.toString(value));
        settingText = false;
        dirty = false;
    }

    private void commitQuantity() {
        if (quantity == null) return;
        menu.browse.quantity = normalized();
        displayQuantity(menu.browse.quantity);
        browseChanged();
    }

    private void commitQuantityIfDirty() {
        if (dirty) {
            commitQuantity();
        }
    }

    private void select(AmmunitionType type) {
        menu.browse.selected = type;
        menu.normalizeQuantity();
        displayQuantity(menu.browse.quantity);
        browseChanged();
        refresh();
    }

    @Override
    protected void init() {
        initScale(348, 252);
        super.init();
        categories.clear();
        types.clear();
        int catIdx = 0;
        for (AmmunitionCategory category : AmmunitionCategory.values()) {
            List<AmmunitionType> list = ENTRIES_BY_CATEGORY.getOrDefault(category, List.of());
            if (list.isEmpty()) continue;
            AmmunitionType first = list.getFirst();
            LineButton btn = new LineButton(leftPos + 8 + catIdx * 28, topPos + 38, 26, 24,
                    tr("category." + category.path()), b -> select(first));
            btn.category = true;
            btn.iconType = first;
            categories.add(addRenderableWidget(btn));
            catIdx++;
        }
        for (int i = 0; i < 3; i++) {
            final int index = i;
            LineButton btn = new LineButton(leftPos + 8, topPos + 70 + i * 18, 112, 16,
                    Component.empty(), b -> {
                        var list = entries();
                        if (index < list.size()) select(list.get(index));
                    });
            types.add(addRenderableWidget(btn));
        }
        quantity = new QuantityBox(leftPos + 10, topPos + 132, 28, 10);
        quantity.setBordered(false);
        quantity.setMaxLength(10);
        quantity.setFilter(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        quantity.setTextColor(TEXT);
        quantity.setTextColorUneditable(MUTED);
        quantity.setResponder(s -> {
            if (!settingText) dirty = true;
        });
        addRenderableWidget(quantity);
        displayQuantity(menu.browse.quantity);

        run = addRenderableWidget(new LineButton(leftPos + 128, topPos + 103, 116, 18, tr("start"), b -> onRunPressed()));
        run.chevrons = true;

        int btnY = topPos + NavalGuiTheme.HEADER_BTN_Y;
        int btnH = NavalGuiTheme.HEADER_BTN_H;
        helpBtn = addRenderableWidget(GuideHelpButtonSupport.createWidget(
                leftPos + imageWidth - GuideHelpButtonSupport.OFFSET_RIGHT, btnY,
                () -> GuideHelpButtonSupport.Target.AMMUNITION));
        wirelessBtn = addRenderableWidget(new LineButton(helpBtn.getX() - 3 - 76, btnY, 76, btnH,
                tr("wireless.none"), b -> cycleWirelessTarget()));
        modeBtn = addRenderableWidget(new LineButton(wirelessBtn.getX() - 3 - 72, btnY, 72, btnH,
                tr("mode.manual"), b -> cycleAutoMode()));
        refresh();
    }

    private void onRunPressed() {
        AmmunitionJob current = job();
        if (current != null) {
            if (current.stopping) {
                interruptConfirm.clear();
                return;
            }
            long nowMs = Util.getMillis();
            if (!interruptConfirm.isArmed(current.id, nowMs)) {
                interruptConfirm.arm(current.id, nowMs);
                refresh();
                return;
            }
            interruptConfirm.clear();
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Job", current.id);
            action(2, tag);
            return;
        }
        interruptConfirm.clear();
        int startQty = normalized();
        menu.browse.quantity = startQty;
        displayQuantity(startQty);
        CompoundTag tag = new CompoundTag();
        tag.putString("Target", menu.browse.selected.id().toString());
        tag.putInt("Quantity", startQty);
        action(1, tag);
    }

    private void cycleAutoMode() {
        AutoMode[] modes = AutoMode.values();
        int next = (menu.factory.autoMode().ordinal() + 1) % modes.length;
        CompoundTag tag = new CompoundTag();
        tag.putInt("Mode", next);
        action(3, tag);
    }

    private int nextWirelessTarget() {
        int cur = menu.factory.wirelessTarget();
        int[] nodes = menu.clientItemNodeIds();
        int next = 0;
        if (cur == 0) {
            next = -1;
        } else if (cur == -1) {
            next = nodes.length > 0 ? nodes[0] : 0;
        } else {
            for (int i = 0; i < nodes.length; i++) {
                if (nodes[i] == cur) {
                    next = i + 1 < nodes.length ? nodes[i + 1] : 0;
                    break;
                }
            }
        }
        return next;
    }

    private void cycleWirelessTarget() {
        int next = nextWirelessTarget();
        CompoundTag tag = new CompoundTag();
        tag.putInt("Target", next);
        action(4, tag);
    }

    private void refresh() {
        var list = entries();
        for (int i = 0; i < types.size(); i++) {
            LineButton btn = types.get(i);
            btn.visible = i < list.size();
            if (btn.visible) {
                btn.iconType = list.get(i);
                btn.setMessage(Component.translatable(btn.iconType.translationKey()));
                btn.selected = btn.iconType == menu.browse.selected;
            }
        }
        for (LineButton btn : categories) {
            btn.selected = btn.iconType.category() == menu.browse.category();
        }
        if (run == null) return;
        AmmunitionJob current = job();
        boolean stopping = current != null && current.stopping;
        boolean canInteract = minecraft.player != null && !minecraft.player.isSpectator();
        long nowMs = Util.getMillis();
        if (current == null || stopping || !canInteract) {
            interruptConfirm.clear();
        }
        boolean armed = current != null && !stopping && interruptConfirm.isArmed(current.id, nowMs);
        run.confirming = armed;
        run.setMessage(current == null ? tr("start") : current.inFlight
                ? (armed ? Component.translatable("gui.piranport.ui.confirm_interrupt") : tr("interrupt"))
                : tr(armed ? "cancel_confirm" : "cancel_plan"));
        run.active = canInteract && !stopping && (current != null || (normalized() > 0 && menu.factory.canFit(recipe())));
        if (modeBtn != null) {
            AutoMode mode = menu.factory.autoMode();
            modeBtn.setMessage(tr("mode." + mode.name().toLowerCase(Locale.ROOT)));
            modeBtn.selected = mode != AutoMode.MANUAL;
            modeBtn.active = canInteract;
        }
        if (wirelessBtn != null) {
            boolean online = menu.clientHarborOnline();
            wirelessBtn.visible = online;
            int wt = menu.factory.wirelessTarget();
            wirelessBtn.setMessage(wt == 0 ? tr("wireless.none") : wt == -1 ? tr("wireless.desk") : tr("wireless.node", wt));
            wirelessBtn.selected = wt != 0;
            wirelessBtn.active = canInteract && online;
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        cargoPanel.cancelScrollbarIfInvalid(menu);
        if (!quantity.isFocused() && !dirty && !quantity.getValue().equals(Integer.toString(menu.browse.quantity))) {
            displayQuantity(menu.browse.quantity);
        }
        refresh();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int x, int y) {}

    private String shortened(String value, int maximum) {
        return NavalGuiTheme.shorten(font, value, maximum);
    }

    private void center(GuiGraphics g, Component value, int x, int y, int color, int maximum) {
        String s = shortened(value.getString(), maximum);
        g.drawString(font, s, leftPos + x - font.width(s) / 2, topPos + y, color, false);
    }

    private static void drawScaledItem(GuiGraphics g, Item item, int x, int y, int size) {
        float scale = size / 16.0F;
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            g.renderFakeItem(new ItemStack(item), 0, 0);
        }
        g.pose().popPose();
    }

    private static Component materialAmount(String name, long value) {
        return name.equals("gunpowder") ? UiAmounts.amount(value, Items.GUNPOWDER) : UiAmounts.metal(name, value);
    }

    private long demandRuns() {
        var r = recipe();
        if (r == null) return 0L;
        long runs = demandRunsForInput(r);
        return runs > 0 ? runs : 1L;
    }

    private boolean showingUnitPrice() {
        var r = recipe();
        return r != null && demandRunsForInput(r) <= 0;
    }

    // 依据当前语言实际测宽定位滑条起点，避免硬编码语言前缀导致重叠。
    private int sliderStart() {
        return Math.min(100, 43 + font.width(tr("pieces_unit")) + 4);
    }

    @Override
    protected void renderBg(GuiGraphics g, float tick, int mx, int my) {
        int maxTitleW = Math.max(44, (modeBtn != null ? modeBtn.getX() : leftPos + 175) - (leftPos + 26));
        String clampedTitle = shortened(title.getString(), maxTitleW);
        ManufacturingGuiStyle.shell(g, leftPos, topPos, imageWidth, font.width(clampedTitle));
        g.drawString(font, clampedTitle, leftPos + 9, topPos + 6, TEXT, false);
        g.drawString(font, tr("categories"), leftPos + 8, topPos + 26, MUTED, false);

        ManufacturingGuiStyle.frame(g, leftPos + 8, topPos + 128, 32, 16);
        g.drawString(font, tr("pieces_unit"), leftPos + 43, topPos + 132, MUTED, false);
        int startOff = sliderStart();
        int track = leftPos + startOff;
        int length = leftPos + 120 - track;
        g.fill(track, topPos + 134, track + length, topPos + 138, 0xff0a2032);
        ManufacturingGuiStyle.outline(g, track, topPos + 133, length, 6, 0xff345f7a);
        var r = recipe();
        int maximum = menu.factory.maximum(r);
        int offset = maximum == 0 ? 0 : (int) ((length - 7) * (double) Math.min(maximum, Math.max(0L, input())) / maximum);
        g.fill(track + 1, topPos + 134, track + offset + 3, topPos + 138, 0xff24799f);
        boolean sliderHovered = maximum > 0 && (dragging || inside(mx, my, startOff, 128, 120 - startOff, 16));
        ManufacturingGuiStyle.button(g, track + offset, topPos + 129, 7, 14, maximum > 0, sliderHovered);

        ManufacturingGuiStyle.frame(g, leftPos + 128, topPos + 24, 116, 62);
        g.drawString(font, tr(showingUnitPrice() ? "unit_price" : "total"), leftPos + 134, topPos + 28, MUTED, false);
        g.fill(leftPos + 134, topPos + 38, leftPos + 238, topPos + 39, ManufacturingGuiStyle.DIVIDER);
        if (r != null) {
            if (materialIcons == null) {
                materialIcons = new Item[]{Items.COPPER_INGOT, ModItems.STEEL_INGOT.get(), ModItems.ALUMINUM_INGOT.get(), Items.GUNPOWDER};
            }
            long runs = demandRuns();
            int row = 0;
            for (int i = 0; i < 4; i++) {
                String name = AmmunitionMaterials.MATERIALS.get(i);
                long amount = r.cost(name) * runs;
                if (amount == 0) continue;
                int y = topPos + 42 + row * 10;
                drawScaledItem(g, materialIcons[i], leftPos + 134, y, 8);
                String value = materialAmount(name, amount).getString();
                float scale = Math.min(1f, 89f / font.width(value));
                g.pose().pushPose();
                g.pose().translate(leftPos + 238 - font.width(value) * scale, y, 0);
                g.pose().scale(scale, scale, 1);
                g.drawString(font, value, 0, 0, TEXT, false);
                g.pose().popPose();
                row++;
            }
            center(g, tr("batch", r.count(), r.seconds()), 186, 90, MUTED, 116);
        } else {
            center(g, tr("no_recipe"), 186, 90, MUTED, 116);
        }
        drawTask(g);
        drawArrow(g);

        center(g, tr("auto_convert"), 296, 26, MUTED, 88);
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 4; col++) {
                ManufacturingGuiStyle.slot(g, leftPos + 260 + col * 18, topPos + AmmunitionFactoryMenu.INPUT_Y + row * 18);
                ManufacturingGuiStyle.slot(g, leftPos + 260 + col * 18, topPos + AmmunitionFactoryMenu.OUTPUT_Y + row * 18);
            }
        }
        g.fill(leftPos + 8, topPos + 151, leftPos + 340, topPos + 152, ManufacturingGuiStyle.DIVIDER);
        if (!menu.cargoBridge().cargoViewActive()) {
            UiFrame.drawPlayerInventorySlots(g, leftPos + 93, topPos + 170, topPos + 228);
        }
        cargoPanel.render(g, font, leftPos, topPos, mx, my, menu, playerInventoryTitle, true);
    }

    private void drawTask(GuiGraphics g) {
        AmmunitionJob current = job();
        if (current == null) {
            Component suffix = tr("idle_suffix");
            String base = shortened(Component.translatable(menu.browse.selected.translationKey()).getString(),
                    Math.max(0, 116 - font.width(suffix)));
            center(g, Component.literal(base).append(suffix), 186, 126, TEXT, 116);
            var r = recipe();
            center(g, tr("planned", normalized(), r == null ? 0L : demandRunsForInput(r)), 186, 140, MUTED, 116);
            return;
        }
        String state = menu.factory.status();
        Component heading;
        if ("running".equals(state)) {
            Component suffix = tr("running_suffix");
            String base = shortened(Component.translatable(current.recipe.ammunition().translationKey()).getString(),
                    Math.max(0, 116 - font.width(suffix)));
            heading = Component.literal(base).append(suffix);
        } else {
            heading = tr("state." + state);
        }
        center(g, heading, 186, 126, ORANGE, 116);
        Component counts = current.stopping
                ? tr("stop_counts", current.completedPieces(), (current.completedRuns + 1) * current.recipe.count())
                : tr("counts", current.completedPieces(), current.totalPieces(), current.completedRuns + 1, current.totalRuns);
        center(g, counts, 186, 140, MUTED, 116);
    }

    private long demandRunsForInput(AmmunitionFactoryRecipe r) {
        return normalized() / r.count();
    }

    private void drawArrow(GuiGraphics g) {
        AmmunitionJob current = job();
        int fill = current == null || !current.inFlight ? 0 : (int) (20L * current.elapsed / Math.max(1, current.batchTicks()));
        for (int row = 0; row < 20; row++) {
            int w = row < 10 ? 10 : 20 - 2 * (row - 10);
            int x = leftPos + 296 - w / 2;
            int y = topPos + AmmunitionFactoryMenu.ARROW_Y + row;
            g.fill(x, y, x + w, y + 1, ManufacturingGuiStyle.SELECTED);
            if (row > 0 && row < 19 && w > 2) {
                g.fill(x + 1, y, x + w - 1, y + 1, row < fill ? 0xff27b1d5 : 0xff0a2235);
            }
        }
    }

    private boolean inside(double x, double y, int a, int b, int w, int h) {
        return x >= leftPos + a && x < leftPos + a + w && y >= topPos + b && y < topPos + b + h;
    }

    private void slide(double x) {
        var r = recipe();
        if (r == null) return;
        int start = leftPos + sliderStart();
        int span = Math.max(1, leftPos + 120 - start - 7);
        int maximum = menu.factory.maximum(r);
        double ratio = Math.clamp((x - start - 3.5) / span, 0.0, 1.0);
        int wanted = maximum == 0 ? 0 : Math.max(r.count(), (int) Math.round(ratio * maximum));
        int next = AmmunitionMaterials.normalize(wanted, r.count(), maximum);
        displayQuantity(next);
        if (next != menu.browse.quantity) {
            menu.browse.quantity = next;
            browseChanged();
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        double sx = x / screenScale;
        double sy = y / screenScale;
        if (quantity.isFocused() && !quantity.isMouseOver(sx, sy)) {
            quantity.setFocused(false);
            commitQuantityIfDirty();
        }
        if (cargoPanel.handleMouseClicked(sx, sy, button, leftPos, topPos, menu, () -> {
            quantity.setFocused(false);
            commitQuantityIfDirty();
        }, this::action)) {
            dragging = false;
            return true;
        }
        int startOff = sliderStart();
        if (button == 0 && !cargoPanel.isDraggingScrollbar() && inside(sx, sy, startOff, 128, 120 - startOff, 16)) {
            dragging = true;
            slide(sx);
            return true;
        }
        return superMouseClickedScaled(sx, sy, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragging) {
            if (button == 0) slide(x / screenScale);
            return true;
        }
        if (cargoPanel.handleMouseDragged(y / screenScale, button, topPos, menu, this::action)) return true;
        return superMouseDraggedScaled(x / screenScale, y / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (dragging) {
            if (button == 0) dragging = false;
            return true;
        }
        if (cargoPanel.handleMouseReleased(y / screenScale, button, topPos, menu, this::action)) return true;
        return superMouseReleasedScaled(x / screenScale, y / screenScale, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (dragging) return true;
        if (cargoPanel.handleMouseScrolled(x / screenScale, y / screenScale, vertical, leftPos, topPos, menu, this::action)) return true;
        return superMouseScrolledScaled(x / screenScale, y / screenScale, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (quantity.isFocused()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                displayQuantity(menu.browse.quantity);
                quantity.setFocused(false);
                setFocused(null);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitQuantity();
                return true;
            }
            quantity.keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        commitQuantityIfDirty();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float tick) {
        int mx = (int) (mouseX / screenScale);
        int my = (int) (mouseY / screenScale);
        renderScaled(g, mouseX, mouseY, tick, () -> drawTooltips(g, mx, my, mouseX, mouseY));
    }

    private List<Component> runTip() {
        var current = job();
        if (current != null) {
            if (current.stopping) return List.of(tr("pending".equals(menu.factory.status()) ? "free_output" : "stop_batch"));
            long now = Util.getMillis();
            boolean confirming = interruptConfirm.isArmed(current.id, now);
            var lines = new ArrayList<Component>();
            if (!current.inFlight) lines.add(tr("cancel_now"));
            else if (confirming) lines.add(tr("stop_batch"));
            else lines.add(tr("finish_batch", current.recipe.count(), Component.translatable(current.recipe.ammunition().translationKey())));
            if (menu.factory.autoMode() != AutoMode.MANUAL) lines.add(tr("return_manual"));
            if (confirming) lines.add(interruptConfirm.reminder(now));
            return lines;
        }
        var r = recipe();
        if (r == null) return List.of(tr("no_recipe"));
        if (input() <= 0 || input() > Integer.MAX_VALUE) return List.of(tr("enter_quantity"));
        int pieces = normalized();
        List<Component> parts = new ArrayList<>();
        var materials = menu.factory.materials();
        for (String name : AmmunitionMaterials.MATERIALS) {
            long n = r.cost(name);
            if (n <= 0) continue;
            if (pieces == 0) {
                for (ItemStack stack : materials) n -= (long) AmmunitionMaterials.value(stack, name) * stack.getCount();
            } else n *= pieces / r.count();
            if (n > 0) parts.add(materialAmount(name, n));
        }
        Component product = Component.translatable(r.ammunition().translationKey());
        if (pieces == 0) return List.of(tr("short", UiAmounts.join(parts), r.count(), product));
        if (!menu.factory.canFit(r)) return List.of(tr("need_output"));
        return List.of(tr("produce", pieces, product), tr("materials_total", UiAmounts.join(parts)));
    }

    private void drawTooltips(GuiGraphics g, int mx, int my, int screenX, int screenY) {
        if (hoveredSlot != null && hoveredSlot.hasItem()) return;
        if (inside(mx, my, 128, 103, 116, 18)) {
            g.renderComponentTooltip(font, runTip(), screenX, screenY);
            return;
        }
        if (inside(mx, my, 128, 24, 116, 62) && recipe() != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(tr(showingUnitPrice() ? "unit_price" : "total"));
            for (String name : AmmunitionMaterials.MATERIALS) {
                long value = recipe().cost(name) * demandRuns();
                if (value > 0) {
                    lines.add(materialAmount(name, value));
                }
            }
            g.renderComponentTooltip(font, lines, screenX, screenY);
            return;
        }
        if (cargoPanel.hasDisabledCargoTooltip(mx, my, leftPos, topPos, menu)) {
            cargoPanel.renderDisabledCargoTooltip(g, font, screenX, screenY);
            return;
        }
        if (inside(mx, my, 8, 128, 112, 16)) {
            g.renderTooltip(font, tr("maximum", menu.factory.maximum(recipe())), screenX, screenY);
            return;
        }
        for (LineButton btn : categories) {
            if (btn.visible && btn.isMouseOver(mx, my)) {
                g.renderTooltip(font, btn.getMessage(), screenX, screenY);
                return;
            }
        }
        for (LineButton btn : types) {
            if (btn.visible && btn.isMouseOver(mx, my)) {
                g.renderTooltip(font, btn.getMessage(), screenX, screenY);
                return;
            }
        }
        if (modeBtn != null && modeBtn.visible && modeBtn.isMouseOver(mx, my)
                && font.width(modeBtn.getMessage()) > modeBtn.getWidth() - 8) {
            g.renderTooltip(font, modeBtn.getMessage(), screenX, screenY);
        } else if (wirelessBtn != null && wirelessBtn.visible && wirelessBtn.isMouseOver(mx, my)) {
            int next = nextWirelessTarget();
            Component tip = next == 0 ? tr("keep") : next < 0 ? tr("to_desk") : tr("to_node", next);
            g.renderTooltip(font, tip, screenX, screenY);
        }
    }

    // 短数字连同光标和选区居中，长输入保留原版横向滚动与点击定位。
    private final class QuantityBox extends EditBox {
        QuantityBox(int x, int y, int w, int h) {
            super(AmmunitionFactoryScreen.this.font, x, y, w, h, tr("quantity"));
        }

        private int textOffset() {
            return Math.max(0, (getInnerWidth() - font.width(getValue())) / 2);
        }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int offset = textOffset();
            g.pose().pushPose();
            g.pose().translate(offset, 0, 0);
            super.renderWidget(g, mx - offset, my, tick);
            g.pose().popPose();
        }

        @Override
        public void onClick(double x, double y) {
            super.onClick(x - textOffset(), y);
        }
    }

    private final class LineButton extends Button {
        private AmmunitionType iconType;
        private boolean category;
        private boolean selected;
        private boolean chevrons;
        private boolean confirming;

        LineButton(int x, int y, int w, int h, Component text, OnPress press) {
            super(x, y, w, h, text, press, DEFAULT_NARRATION);
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            if ((category || iconType != null) && selected) return;
            UiFrame.playClick();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int x = getX();
            int y = getY();
            if (confirming && active) {
                NavalGuiTheme.drawConfirmButton(g, font, x, y, width, height,
                        getMessage().getString(), isHoveredOrFocused(), NavalGuiTheme.FONT_BODY);
                return;
            }
            ManufacturingGuiStyle.button(g, x, y, width, height, active, selected || isHoveredOrFocused());
            if (category) {
                if (iconType != null) {
                    drawScaledItem(g, ModItems.ammunition(iconType), x + 7, y + 2, 12);
                }
                String s = shortened(getMessage().getString(), width - 2);
                g.drawString(font, s, x + (width - font.width(s)) / 2, y + 15, selected ? TEXT : MUTED, false);
            } else if (iconType != null) {
                drawScaledItem(g, ModItems.ammunition(iconType), x + 2, y + 1, 14);
                g.drawString(font, shortened(getMessage().getString(), width - 24), x + 20, y + 4, TEXT, false);
            } else {
                String s = shortened(getMessage().getString(), width - 8);
                g.drawString(font, s, x + (width - font.width(s)) / 2, y + (height - 8) / 2, active ? TEXT : MUTED, false);
                if (chevrons) {
                    for (int base = 0; base < 2; base++) {
                        for (int row = 0; row < 8; row++) {
                            g.fill(x + width - 13 + base * 5 - row / 2, y + 5 + row,
                                    x + width - 10 + base * 5 - row / 2, y + 6 + row, 0x704884ad);
                        }
                    }
                }
            }
        }
    }
}
