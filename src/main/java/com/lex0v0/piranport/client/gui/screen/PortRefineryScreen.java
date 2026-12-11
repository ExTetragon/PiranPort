package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.domain.expedition.PortRefineryMath;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload.Action;
import com.lex0v0.piranport.network.payload.PortRefinerySyncPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 港务分选精炼台 364×228 海军蓝双页签界面（分选精炼 / 路由与 6 条精确覆盖规则）。
public final class PortRefineryScreen extends ScaledContainerScreen<PortRefineryMenu> {
    private static final int WIN_W = 364;
    private static final int WIN_H = 228;
    private static final int TAB_H = 18;
    private static final List<RouteCategory> ITEM_CATS = RouteCategory.itemCategories();
    private static final String[] TAB_KEYS = {
            "gui.piranport.port_refinery.tab.process",
            "gui.piranport.port_refinery.tab.routing"
    };

    private final UiFrame ui = new UiFrame();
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
        this.topPos = (this.height - WIN_H) / 2 + TAB_H / 2;
        menu.setActiveTab(activeTab);
    }

    private @Nullable PortRefinerySyncPayload sync() {
        PortRefinerySyncPayload s = ExpeditionNetworking.clientPortRefinerySync();
        return (s != null && s.pos().equals(menu.pos())) ? s : null;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        int x = leftPos;
        int y = topPos;
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mx, my);

        for (int i = 0; i < TAB_KEYS.length; i++) {
            int tabIdx = i;
            ui.tab(x + 6 + i * 86, y - TAB_H + 1, 82, TAB_H,
                    Component.translatable(TAB_KEYS[i]), activeTab == i, true, () -> {
                        activeTab = tabIdx;
                        menu.setActiveTab(activeTab);
                    });
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int titleEnd = NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W,
                Component.translatable("gui.piranport.port_refinery.title"));

        PortRefinerySyncPayload s = sync();
        boolean online = s != null && s.harborOnline();
        Component st = Component.translatable(online
                ? "gui.piranport.port_refinery.status_harbor"
                : "gui.piranport.port_refinery.status_wild");
        g.drawString(font, st, Math.max(x + titleEnd + 8, x + WIN_W - font.width(st) - 10), y + 6,
                online ? 0xFF66E0A3 : 0xFFE6B85C, false);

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

        UiFrame.drawFluidTank(g, x + 14, y + 32, 26, 92, fuel, PortRefineryMath.FUEL_TANK_CAPACITY, 0xFFD99528, 0xFFF2BE54);
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 48, y + 32, 306, 92);
        NavalGuiTheme.drawSlot(g, x + 55, y + 47);
        UiFrame.drawSlotGrid(g, x + 95, y + 47, 6, 2, 18, 18);
        UiFrame.drawSlotGrid(g, x + 239, y + 47, 6, 2, 18, 18);

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 207, y + 60, 28, 10);
        int fill = Math.round(24 * Math.min(1.0F, prog / (float) Math.max(1, total)));
        if (fill > 0) g.fill(x + 209, y + 62, x + 209 + fill, y + 68, 0xFF55D6FF);

        g.drawString(font, Component.translatable("gui.piranport.port_refinery.fuel", fuel, PortRefineryMath.FUEL_TANK_CAPACITY),
                x + 56, y + 92, 0xFFF2C96B, false);
        boolean hasDuty = s != null && s.hasDutyCore();
        Component dutyText = hasDuty
                ? Component.translatable("gui.piranport.port_refinery.duty_active",
                String.format("%.2f", PortRefineryMath.speedMultiplier(s.dutyProficiency(), true)),
                Math.round(PortRefineryMath.bonusRatio(s.dutyProficiency(), true) * 100))
                : Component.translatable("gui.piranport.port_refinery.duty_none");
        g.drawString(font, dutyText, x + 56, y + 106, hasDuty ? 0xFF7CE0FF : NavalGuiTheme.TEXT_MUTED, false);

        UiFrame.drawPlayerInventorySlots(g, x + 100, y + 139, y + 197);
    }

    private void renderRoutingTab(GuiGraphics g, int x, int y, @Nullable PortRefinerySyncPayload s) {
        boolean online = s != null && s.harborOnline();
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 8, y + 26, 170, 192);
        HarborRoutingUi.renderCategoryRows(g, ui, font, x + 14, y + 32, 25, 68, x + 84, 88,
                ITEM_CATS, cat -> s != null ? s.routeTarget(cat) : 0,
                s != null ? s.itemNodes() : null, online, false,
                (cat, next) -> ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_ROUTE, cat.ordinal(), next, null));

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 184, y + 26, 172, 192);
        g.drawString(font, font.plainSubstrByWidth(
                Component.translatable("gui.piranport.port_refinery.overrides_title").getString(), 162),
                x + 190, y + 32, 0xFF8CD6FF, false);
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
            String clipped = font.plainSubstrByWidth(label.getString(), 152);
            ui.buttonMask(x + 190, ry, 160, 21, Component.literal(clipped),
                    online || r.targetId() != null || (s != null && !menu.getCarried().isEmpty()),
                    r.isActive(), UiHitRecorder.BUTTON_ALL, false, button -> {
                        if (s != null) handleOverrideClick(slotIdx, r, s, button);
                    });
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

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderScaledInside(g, mouseX, mouseY, partialTick);
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, 6, -TAB_H + 1, TAB_KEYS.length, 82, TAB_H, 86);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        return ui.click(smx, smy, button) || superMouseClickedScaled(smx, smy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }
}
