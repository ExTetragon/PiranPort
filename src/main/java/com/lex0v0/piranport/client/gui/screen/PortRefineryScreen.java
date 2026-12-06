package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.domain.expedition.PortRefineryMath;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload.Action;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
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
        Component[] tabs = {
                Component.translatable("gui.piranport.port_refinery.tab.process"),
                Component.translatable("gui.piranport.port_refinery.tab.routing")
        };
        for (int i = 0; i < 2; i++) {
            int tx = x + 6 + i * 86;
            int ty = y - TAB_H + 1;
            NavalGuiTheme.drawTab(g, font, NavalWindowStyle.HARBOR_NAVY, tx, ty, 82, TAB_H,
                    tabs[i], activeTab == i, inRect(mx, my, tx, ty, 82, TAB_H));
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
            renderRoutingTab(g, x, y, mx, my, s);
        }
    }

    private void renderProcessTab(GuiGraphics g, int x, int y, @Nullable PortRefinerySyncPayload s) {
        int fuel = s != null ? s.fuelMb() : 0;
        int prog = s != null ? s.progress() : 0;
        int total = s != null ? s.jobTicks() : 1;

        // 燃油竖罐
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 14, y + 32, 26, 92);
        if (fuel > 0) {
            int fh = Math.max(1, Math.min(88, Math.round(88 * (fuel / (float) PortRefineryMath.FUEL_TANK_CAPACITY))));
            g.fillGradient(x + 16, y + 122 - fh, x + 38, y + 122, 0xFFF2BE54, 0xFFD99528);
        }

        // 值班舰槽 + 输入 2×6 + 进度条 + 输出 2×6
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 48, y + 32, 306, 92);
        NavalGuiTheme.drawSlot(g, x + 55, y + 47);
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 6; col++) {
                NavalGuiTheme.drawSlot(g, x + 95 + col * 18, y + 47 + row * 18);
                NavalGuiTheme.drawSlot(g, x + 239 + col * 18, y + 47 + row * 18);
            }
        }
        // 中央进度条
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 207, y + 60, 28, 10);
        int fill = Math.round(24 * Math.min(1.0F, prog / (float) Math.max(1, total)));
        if (fill > 0) g.fill(x + 209, y + 62, x + 209 + fill, y + 68, 0xFF55D6FF);

        g.drawString(font, Component.translatable("gui.piranport.port_refinery.fuel", fuel, PortRefineryMath.FUEL_TANK_CAPACITY),
                x + 56, y + 92, 0xFFF2C96B, false);
        Component dutyText = (s != null && s.hasDutyCore())
                ? Component.translatable("gui.piranport.port_refinery.duty_active",
                String.format("%.2f", PortRefineryMath.speedMultiplier(s.dutyProficiency(), true)),
                Math.round(PortRefineryMath.bonusRatio(s.dutyProficiency(), true) * 100))
                : Component.translatable("gui.piranport.port_refinery.duty_none");
        g.drawString(font, dutyText, x + 56, y + 106, s != null && s.hasDutyCore() ? 0xFF7CE0FF : NavalGuiTheme.TEXT_MUTED, false);

        // 玩家物品栏
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                NavalGuiTheme.drawSlot(g, x + 100 + col * 18, y + 139 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            NavalGuiTheme.drawSlot(g, x + 100 + col * 18, y + 197);
        }
    }

    private void renderRoutingTab(GuiGraphics g, int x, int y, int mx, int my, @Nullable PortRefinerySyncPayload s) {
        boolean online = s != null && s.harborOnline();
        // 左栏：7 物品大类路由
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 8, y + 26, 170, 192);
        for (int i = 0; i < ITEM_CATS.size(); i++) {
            RouteCategory cat = ITEM_CATS.get(i);
            int ry = y + 32 + i * 25;
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(cat.translationKey()).getString(), 68),
                    x + 14, ry + 5, NavalGuiTheme.TEXT_MAIN, false);
            int targetId = s != null ? s.routeTarget(cat) : 0;
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 84, ry, 88, 18,
                    formatNode(targetId, s), inRect(mx, my, x + 84, ry, 88, 18), online, targetId > 0);
        }

        // 右栏：6 条精确物品 / 标签覆盖规则
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 184, y + 26, 172, 192);
        g.drawString(font, font.plainSubstrByWidth(
                Component.translatable("gui.piranport.port_refinery.overrides_title").getString(), 162),
                x + 190, y + 32, 0xFF8CD6FF, false);
        for (int i = 0; i < PortRefineryMath.MAX_OVERRIDE_RULES; i++) {
            int ry = y + 48 + i * 27;
            RouteOverrideRule r = (s != null && i < s.overrides().size())
                    ? s.overrides().get(i) : new RouteOverrideRule(false, null, 0);
            Component label;
            if (r.targetId() == null) {
                label = Component.translatable("gui.piranport.port_refinery.override_empty");
            } else {
                String shortId = r.targetId().getPath();
                label = Component.translatable(
                        r.isTag() ? "gui.piranport.port_refinery.override_tag" : "gui.piranport.port_refinery.override_item",
                        shortId, formatNode(r.nodeId(), s).getString());
            }
            String clipped = font.plainSubstrByWidth(label.getString(), 152);
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 190, ry, 160, 21,
                    Component.literal(clipped), inRect(mx, my, x + 190, ry, 160, 21), online || r.targetId() != null, r.isActive());
        }
    }

    private Component formatNode(int nodeId, @Nullable PortRefinerySyncPayload s) {
        if (nodeId <= 0) return Component.translatable("gui.piranport.expedition_desk.route_none");
        if (s != null) {
            for (NodeSummary n : s.itemNodes()) {
                if (n.nodeId() == nodeId) {
                    String suffix = n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE
                            ? " " + Component.translatable("gui.piranport.expedition_desk.route_offline").getString()
                            : (n.status() == HarborOverlaySyncPayload.STATUS_OOR
                            ? " " + Component.translatable("gui.piranport.expedition_desk.route_oor").getString() : "");
                    return Component.literal("#" + n.nodeId() + " " + n.label() + suffix);
                }
            }
        }
        return Component.literal("#" + nodeId);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        rawMouseX = mouseX;
        rawMouseY = mouseY;
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        if (screenScale < 1.0F) {
            g.pose().pushPose();
            g.pose().scale(screenScale, screenScale, 1.0F);
            superRenderScaled(g, smx, smy, partialTick);
            renderTooltip(g, smx, smy);
            g.pose().popPose();
        } else {
            super.render(g, mouseX, mouseY, partialTick);
            renderTooltip(g, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        int x = leftPos;
        int y = topPos;

        for (int i = 0; i < 2; i++) {
            if (inRect(smx, smy, x + 6 + i * 86, y - TAB_H + 1, 82, TAB_H)) {
                activeTab = i;
                menu.setActiveTab(activeTab);
                return true;
            }
        }

        PortRefinerySyncPayload s = sync();
        if (activeTab == PortRefineryMenu.TAB_ROUTING && s != null) {
            if (s.harborOnline()) {
                for (int i = 0; i < ITEM_CATS.size(); i++) {
                    RouteCategory cat = ITEM_CATS.get(i);
                    int ry = y + 32 + i * 25;
                    if (inRect(smx, smy, x + 84, ry, 88, 18)) {
                        int next = button == 1 ? 0 : nextNode(s.routeTarget(cat), s.itemNodes());
                        ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_ROUTE, cat.ordinal(), next, null);
                        return true;
                    }
                }
            }
            for (int i = 0; i < PortRefineryMath.MAX_OVERRIDE_RULES; i++) {
                int ry = y + 48 + i * 27;
                if (inRect(smx, smy, x + 190, ry, 160, 21)) {
                    if (button == 1) {
                        ExpeditionNetworking.sendAction(menu.containerId, Action.CLEAR_PORT_REFINERY_OVERRIDE, i, 0, null);
                        return true;
                    }
                    ItemStack carried = menu.getCarried();
                    if (!carried.isEmpty()) {
                        ResourceLocation id = BuiltInRegistries.ITEM.getKey(carried.getItem());
                        ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_OVERRIDE_SPEC, i, 0, id);
                        return true;
                    }
                    RouteOverrideRule cur = i < s.overrides().size() ? s.overrides().get(i) : new RouteOverrideRule(false, null, 0);
                    if (button == 2 && cur.targetId() != null) {
                        if (!cur.isTag()) {
                            Item item = BuiltInRegistries.ITEM.get(cur.targetId());
                            ResourceLocation tagId = firstCommonTag(item);
                            if (tagId != null) {
                                ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_OVERRIDE_SPEC, i, 1, tagId);
                            }
                        } else {
                            ExpeditionNetworking.sendAction(menu.containerId, Action.CLEAR_PORT_REFINERY_OVERRIDE, i, 0, null);
                        }
                        return true;
                    }
                    if (button == 0 && s.harborOnline() && cur.targetId() != null) {
                        int next = nextNode(cur.nodeId(), s.itemNodes());
                        ExpeditionNetworking.sendAction(menu.containerId, Action.SET_PORT_REFINERY_OVERRIDE_TARGET, i, next, null);
                        return true;
                    }
                }
            }
        }
        return superMouseClickedScaled(smx, smy, button);
    }

    private static @Nullable ResourceLocation firstCommonTag(Item item) {
        ItemStack probe = new ItemStack(item);
        for (TagKey<Item> tag : probe.getTags().toList()) {
            if ("c".equals(tag.location().getNamespace()) && tag.location().getPath().contains("/")) {
                return tag.location();
            }
        }
        return null;
    }

    private static int nextNode(int cur, List<NodeSummary> nodes) {
        if (nodes.isEmpty()) return 0;
        if (cur <= 0) return nodes.getFirst().nodeId();
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).nodeId() == cur) {
                return (i + 1 < nodes.size()) ? nodes.get(i + 1).nodeId() : 0;
            }
        }
        return nodes.getFirst().nodeId();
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
