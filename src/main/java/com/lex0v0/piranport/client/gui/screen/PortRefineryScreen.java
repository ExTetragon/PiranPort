package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.item.harbor.SalvageCrateItem;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.domain.expedition.PortRefineryMath;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload.Action;
import com.lex0v0.piranport.network.payload.PortRefinerySyncPayload;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 港务分选精炼台 364×228 去框化海军蓝双页签界面（分选精炼 / 路由与 6 条精确覆盖规则）。
public final class PortRefineryScreen extends ScaledContainerScreen<PortRefineryMenu> {
    private static final int WIN_W = 364;
    private static final int WIN_H = 228;
    private static final int TAB_W = 26;
    private static final int TAB_H = 25;
    private static final int TAB_STEP = 28;
    private static final List<RouteCategory> ITEM_CATS = RouteCategory.itemCategories();
    private static final String[] TAB_KEYS = {
            "gui.piranport.port_refinery.tab.process",
            "gui.piranport.port_refinery.tab.routing"
    };

    private final UiFrame ui = new UiFrame().withClickSound();
    private int activeTab = PortRefineryMenu.TAB_PROCESS;

    public PortRefineryScreen(PortRefineryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected void init() {
        initScale(WIN_W, WIN_H + TAB_H + 6);
        super.init();
        this.topPos = Math.max(TAB_H + 4, (this.height - WIN_H) / 2 + TAB_H / 2);
        menu.setActiveTab(activeTab);
    }

    @Override protected @Nullable Rect2i recipeArea() {
        return activeTab == PortRefineryMenu.TAB_PROCESS ? new Rect2i(206, 60, 30, 10) : null;
    }

    private @Nullable PortRefinerySyncPayload sync() {
        PortRefinerySyncPayload s = ExpeditionNetworking.clientPortRefinerySync();
        return (s != null && s.pos().equals(menu.pos())) ? s : null;
    }

    private void drawTopTab(GuiGraphics g, int x, int y, int idx, boolean active) {
        int tx = x + 6 + idx * TAB_STEP;
        int ty = y - TAB_H + 1;
        boolean hovered = ui.hovered(tx, ty, TAB_W, TAB_H);
        ManufacturingGuiStyle.drawTabShape(g, tx, ty, TAB_W, TAB_H, active, hovered, true);
        String[] icon = idx == PortRefineryMenu.TAB_PROCESS ? HarborRoutingUi.ICON_SUPPLY : HarborRoutingUi.ICON_RADIO;
        NavalGuiTheme.drawBitmap(g, tx + 7, ty + 5, icon, active ? 0xFFEAF3FA : (hovered ? 0xFFC8DCEB : 0xFF9FB7C9), 0xAA0C2236);
        if (!active) {
            ui.onClick(tx, ty, TAB_W, TAB_H, true, true, () -> {
                activeTab = idx;
                menu.setActiveTab(activeTab);
            });
        }
        ui.tooltip(tx, ty, TAB_W, TAB_H, () -> List.of(Component.translatable(TAB_KEYS[idx])));
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        int x = leftPos;
        int y = topPos;
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mx, my);

        // 先画未选中页签，再绘窗口与斜切标题带，最后绘制选中页签无缝衔接标题带。
        for (int i = 0; i < TAB_KEYS.length; i++) {
            if (i != activeTab) drawTopTab(g, x, y, i, false);
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int minTitleEnd = 96;
        int titleEnd = NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, minTitleEnd,
                Component.translatable("gui.piranport.port_refinery.title"));
        drawTopTab(g, x, y, activeTab, true);

        int helpX = x + WIN_W - GuideHelpButtonSupport.OFFSET_RIGHT;
        GuideHelpButtonSupport.drawHelpButton(ui, helpX, y + GuideHelpButtonSupport.OFFSET_Y,
                GuideHelpButtonSupport.Target.REFINERY);

        PortRefinerySyncPayload s = sync();
        boolean online = s != null && s.harborOnline();
        Component st = Component.translatable(online
                ? "gui.piranport.port_refinery.status_harbor"
                : "gui.piranport.port_refinery.status_wild");
        int maxStW = Math.max(24, helpX - 6 - (x + titleEnd + 8));
        String shortSt = NavalGuiTheme.shorten(font, st.getString(), maxStW);
        int stX = helpX - 6 - font.width(shortSt);
        g.drawString(font, shortSt, stX, y + 6,
                online ? NavalGuiTheme.GREEN : NavalGuiTheme.AMBER, false);
        if (!shortSt.equals(st.getString())) {
            ui.tooltip(stX, y + 4, font.width(shortSt), 12, () -> List.of(st));
        }

        if (activeTab == PortRefineryMenu.TAB_PROCESS) {
            renderProcessTab(g, x, y, s);
        } else {
            renderRoutingTab(g, x, y, s);
        }
    }

    private void renderProcessTab(GuiGraphics g, int x, int y, @Nullable PortRefinerySyncPayload s) {
        int fuel = s != null ? s.fuelMb() : 0;
        int prog = s != null ? s.progress() : 0;
        int total = s != null ? s.jobTicks() : 1;

        Component fuelComp = Component.translatable("gui.piranport.port_refinery.fuel",
                fuel, PortRefineryMath.FUEL_TANK_CAPACITY);
        ManufacturingGuiStyle.verticalFuel(g, x + 14, y + 32, 26, 90, fuel, PortRefineryMath.FUEL_TANK_CAPACITY);
        ui.tooltip(x + 14, y + 32, 26, 90, () -> List.of(fuelComp));

        // 槽位与油罐自带 3D 凹凸边，直接裸放于海军蓝底板，不再外套 306×92 整块凹框。
        NavalGuiTheme.drawSlot(g, x + 55, y + 47);
        g.fill(x + 84, y + 42, x + 85, y + 84, NavalGuiTheme.SUB_DIVIDER);
        UiFrame.drawSlotGrid(g, x + 95, y + 47, 6, 2, 18, 18);
        UiFrame.drawSlotGrid(g, x + 239, y + 47, 6, 2, 18, 18);

        float ratio = prog / (float) Math.max(1, total);
        ManufacturingGuiStyle.drawGradientProgressBar(g, x + 207, y + 61, 28, 8, ratio);
        NavalGuiTheme.drawOutline(g, x + 206, y + 60, 30, 10,
                prog > 0 ? NavalGuiTheme.ACCENT_CYAN : NavalGuiTheme.DIVIDER);

        g.drawString(font, NavalGuiTheme.shorten(font, fuelComp.getString(), 296),
                x + 56, y + 92, NavalGuiTheme.GOLD, false);
        boolean hasDuty = s != null && s.hasDutyCore();
        Component dutyText = hasDuty
                ? Component.translatable("gui.piranport.port_refinery.duty_active",
                        String.format(Locale.ROOT, "%.2f", PortRefineryMath.speedMultiplier(s.dutyProficiency(), true)),
                        Math.round(PortRefineryMath.bonusRatio(s.dutyProficiency(), true) * 100))
                : Component.translatable("gui.piranport.port_refinery.duty_none");
        g.drawString(font, NavalGuiTheme.shorten(font, dutyText.getString(), 296),
                x + 56, y + 106, hasDuty ? NavalGuiTheme.CYAN : NavalGuiTheme.TEXT_MUTED, false);

        if (s != null && prog == 0 && total == 1) {
            int missing = missingCrateOutputSlots();
            if (missing > 0) {
                g.drawString(font, Component.translatable("gui.piranport.port_refinery.slots_needed", missing),
                        x + 56, y + 117, NavalGuiTheme.AMBER, false);
            }
        }
        g.fill(x + 8, y + 127, x + WIN_W - 8, y + 128, NavalGuiTheme.DIVIDER);
        g.drawString(font, playerInventoryTitle, x + 100, y + 129, NavalGuiTheme.TEXT_MUTED, false);
        UiFrame.drawPlayerInventorySlots(g, x + 100, y + 139, y + 197);
    }

    private int missingCrateOutputSlots() {
        for (int i = PortRefineryMenu.IN_START; i < PortRefineryMenu.IN_END; i++) {
            if (!(menu.getSlot(i).getItem().getItem() instanceof SalvageCrateItem)) continue;
            int missing = PortRefineryMath.UNPACK_OUTPUT_SLOTS;
            for (int out = PortRefineryMenu.OUT_START; out < PortRefineryMenu.OUT_END && missing > 0; out++) {
                if (!menu.getSlot(out).hasItem()) missing--;
            }
            return missing;
        }
        return 0;
    }

    private void renderRoutingTab(GuiGraphics g, int x, int y, @Nullable PortRefinerySyncPayload s) {
        boolean online = s != null && s.harborOnline();
        HarborRoutingUi.renderCategoryRows(g, ui, font, x + 14, y + 32, 25, 68, x + 84, 88,
                ITEM_CATS, cat -> s != null ? s.routeTarget(cat) : 0,
                s != null ? s.itemNodes() : null, menu.pos(), online, false,
                (cat, next) -> ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_ROUTE, cat.ordinal(), next, null));

        // 单道竖向分隔线划分左右两栏，避免两块整栏不透明凹框糊死底板。
        g.fill(x + 181, y + 26, x + 182, y + WIN_H - 10, NavalGuiTheme.DIVIDER);

        g.fill(x + 188, y + 28, x + 352, y + 42, NavalGuiTheme.BAND_TINT);
        g.fill(x + 188, y + 28, x + 190, y + 42, NavalGuiTheme.ACCENT_CYAN);
        Component ovTitle = Component.translatable("gui.piranport.port_refinery.overrides_title");
        String shortOvTitle = NavalGuiTheme.shorten(font, ovTitle.getString(), 156);
        g.drawString(font, shortOvTitle, x + 194, y + 31, NavalGuiTheme.CYAN, false);
        if (!shortOvTitle.equals(ovTitle.getString())) {
            ui.tooltip(x + 188, y + 28, 164, 14, () -> List.of(ovTitle));
        }

        for (int i = 0; i < PortRefineryMath.MAX_OVERRIDE_RULES; i++) {
            int slotIdx = i;
            int ry = y + 48 + i * 27;
            RouteOverrideRule r = (s != null && i < s.overrides().size())
                    ? s.overrides().get(i) : new RouteOverrideRule(false, null, 0);
            Component label;
            if (r.targetId() == null) {
                label = Component.translatable("gui.piranport.port_refinery.override_empty");
            } else {
                String nodeStr = HarborRoutingUi.formatNodeLabel(r.nodeId(), s != null ? s.itemNodes() : null,
                        "gui.piranport.expedition_desk.route_none").getString();
                label = Component.translatable(
                        r.isTag() ? "gui.piranport.port_refinery.override_tag" : "gui.piranport.port_refinery.override_item",
                        r.targetId().getPath(), nodeStr);
            }
            ui.buttonMask(x + 190, ry, 160, 21, label,
                    online || r.targetId() != null || (s != null && !menu.getCarried().isEmpty()),
                    r.isActive(), UiHitRecorder.BUTTON_ALL, false, button -> {
                        if (s != null) handleOverrideClick(slotIdx, r, s, button);
                    });
            if (r.targetId() != null) {
                HarborRoutingUi.drawNodeStatusStripe(g, x + 190, ry, 21, r.nodeId(), s != null ? s.itemNodes() : null);
                ui.tooltip(x + 190, ry, 160, 21, () -> HarborRoutingUi.buildNodeTooltip(
                        r.nodeId(), s != null ? s.itemNodes() : null, menu.pos(), label));
            } else if (font.width(label) > 156) {
                ui.tooltip(x + 190, ry, 160, 21, () -> List.of(label));
            }
        }
    }

    private void handleOverrideClick(int idx, RouteOverrideRule cur, PortRefinerySyncPayload s, int button) {
        if (button == 1) {
            ExpeditionNetworking.sendAction(menu.containerId, Action.CLEAR_PORT_REFINERY_OVERRIDE, idx, 0, null);
            return;
        }
        ItemStack carried = menu.getCarried();
        if (!carried.isEmpty()) {
            ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_OVERRIDE_SPEC, idx, 0,
                    BuiltInRegistries.ITEM.getKey(carried.getItem()));
            return;
        }
        if (button == 2 && cur.targetId() != null) {
            if (!cur.isTag()) {
                ResourceLocation tagId = firstCommonTag(BuiltInRegistries.ITEM.get(cur.targetId()));
                if (tagId != null) {
                    ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_OVERRIDE_SPEC, idx, 1, tagId);
                }
            } else {
                ExpeditionNetworking.sendAction(menu.containerId, Action.CLEAR_PORT_REFINERY_OVERRIDE, idx, 0, null);
            }
            return;
        }
        if (button == 0 && s.harborOnline() && cur.targetId() != null) {
            int next = HarborRoutingUi.nextNodeId(cur.nodeId(), s.itemNodes(), true);
            ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_OVERRIDE_TARGET, idx, next, null);
        }
    }

    private static @Nullable ResourceLocation firstCommonTag(Item item) {
        for (TagKey<Item> tag : new ItemStack(item).getTags().toList()) {
            if ("c".equals(tag.location().getNamespace()) && tag.location().getPath().contains("/")) {
                return tag.location();
            }
        }
        return null;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        renderScaled(g, mouseX, mouseY, partialTick, () -> ui.renderTooltips(g, font, smx, smy, mouseX, mouseY));
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, 6, -TAB_H + 1, TAB_KEYS.length, TAB_W, TAB_H, TAB_STEP);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        return ui.click(smx, smy, button) || superMouseClickedScaled(smx, smy, button);
    }
}
