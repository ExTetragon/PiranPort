package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity.TeamState;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind;
import com.lex0v0.piranport.content.menu.ExpeditionDeskMenu;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload.Action;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.TeamView;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 远征调度台 364×228 海军蓝三页签界面（顶部框外页签 + ScaledContainerScreen 适配 854×480）。
public final class ExpeditionDeskScreen extends ScaledContainerScreen<ExpeditionDeskMenu> {
    private static final int WIN_W = 364;
    private static final int WIN_H = 228;
    private static final int TAB_H = 18;
    private static final int VISIBLE_ROUTES = 7;
    private static final int ROUTE_ROW_H = 25;

    private static final List<RouteCategory> ROUTABLE_CATEGORIES = List.of(
            RouteCategory.CRUDE_OIL,
            RouteCategory.RAW_ORES,
            RouteCategory.SALVAGE_CRATES,
            RouteCategory.METAL_INGOTS,
            RouteCategory.AMMO_MATERIALS,
            RouteCategory.BLUEPRINTS_AND_SUPPLIES,
            RouteCategory.OCEAN_AND_MISC,
            RouteCategory.DEFAULT_OVERFLOW);

    private int activeTab = ExpeditionDeskMenu.TAB_DISPATCH;
    private int selectedTeam;
    private int routeScroll;

    public ExpeditionDeskScreen(ExpeditionDeskMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected void init() {
        initScale(WIN_W, WIN_H + TAB_H + 6);
        super.init();
        this.topPos = (this.height - WIN_H) / 2 + TAB_H / 2;
        menu.setClientView(activeTab, selectedTeam);
    }

    private @Nullable ExpeditionDeskSyncPayload sync() {
        ExpeditionDeskSyncPayload s = ExpeditionNetworking.clientDeskSync();
        return (s != null && s.pos().equals(menu.pos())) ? s : null;
    }

    private @Nullable TeamView currentTeamView(@Nullable ExpeditionDeskSyncPayload s) {
        if (s == null || selectedTeam < 0 || selectedTeam >= s.teams().size()) return null;
        return s.teams().get(selectedTeam);
    }

    private static String formatDuration(int seconds) {
        int safe = Math.max(0, seconds);
        int m = safe / 60;
        int sec = safe % 60;
        return String.format("%d:%02d", m, sec);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        int x = leftPos;
        int y = topPos;

        // 顶部框外 3 页签
        Component[] tabLabels = {
                Component.translatable("gui.piranport.expedition_desk.tab.dispatch"),
                Component.translatable("gui.piranport.expedition_desk.tab.supply"),
                Component.translatable("gui.piranport.expedition_desk.tab.routing")
        };
        for (int i = 0; i < 3; i++) {
            int tx = x + 6 + i * 74;
            int ty = y - TAB_H + 1;
            boolean hov = inRect(mx, my, tx, ty, 70, TAB_H);
            NavalGuiTheme.drawTab(g, font, NavalWindowStyle.HARBOR_NAVY, tx, ty, 70, TAB_H,
                    tabLabels[i], activeTab == i, hov);
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int titleEnd = NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W,
                Component.translatable("gui.piranport.expedition_desk.title"));

        ExpeditionDeskSyncPayload s = sync();
        if (s != null) {
            Component quota = s.harborOnline()
                    ? Component.translatable("gui.piranport.expedition_desk.quota", s.activeExpeditions(), s.maxExpeditions())
                    : Component.translatable("gui.piranport.expedition_desk.no_harbor");
            int qColor = s.harborOnline() ? 0xFF7CE0FF : 0xFFE68A5C;
            int qx = Math.max(x + titleEnd + 8, x + WIN_W - font.width(quota) - 10);
            g.drawString(font, quota, qx, y + 6, qColor, false);
        }

        if (activeTab == ExpeditionDeskMenu.TAB_DISPATCH) {
            renderDispatchTab(g, x, y, mx, my, s);
        } else if (activeTab == ExpeditionDeskMenu.TAB_SUPPLY) {
            renderSupplyTab(g, x, y, mx, my, s);
        } else {
            renderRoutingTab(g, x, y, mx, my, s);
        }
    }

    private void renderDispatchTab(GuiGraphics g, int x, int y, int mx, int my, @Nullable ExpeditionDeskSyncPayload s) {
        // 左侧航线滚动列表
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 8, y + 26, 170, 194);
        List<ExpeditionRouteDefinition> routes = ExpeditionCatalog.all();
        int maxScroll = Math.max(0, routes.size() - VISIBLE_ROUTES);
        routeScroll = Math.clamp(routeScroll, 0, maxScroll);
        TeamView tv = currentTeamView(s);
        ResourceLocation activeRouteId = tv != null ? tv.routeId() : null;

        for (int i = 0; i < VISIBLE_ROUTES; i++) {
            int idx = routeScroll + i;
            if (idx >= routes.size()) break;
            ExpeditionRouteDefinition r = routes.get(idx);
            int rx = x + 12;
            int ry = y + 30 + i * (ROUTE_ROW_H + 2);
            boolean sel = r.id().equals(activeRouteId);
            boolean hov = inRect(mx, my, rx, ry, 162, ROUTE_ROW_H);
            NavalGuiTheme.drawListRow(g, NavalWindowStyle.HARBOR_NAVY, rx, ry, 162, ROUTE_ROW_H, sel, hov);
            String label = r.code() + " " + Component.translatable(r.titleKey()).getString();
            g.drawString(font, font.plainSubstrByWidth(label, 120), rx + 5, ry + 4,
                    r.requireAbyssalWill() ? 0xFFD9A6FF : NavalGuiTheme.TEXT_MAIN, false);
            String dur = formatDuration(r.durationSeconds());
            g.drawString(font, dur, rx + 157 - font.width(dur), ry + 4, NavalGuiTheme.TEXT_MUTED, false);
            String sub = "油" + r.fuelCostMb() + " 弹" + r.ammoPointsCost() + " 舰≥" + r.requirements().minShips();
            g.drawString(font, sub, rx + 5, ry + 14, NavalGuiTheme.TEXT_MUTED, false);
        }

        // 右上：6 编队页签 + 4 舰装核心槽 + 状态与操作按钮
        for (int t = 0; t < ExpeditionDeskBlockEntity.TEAM_COUNT; t++) {
            int bx = x + 184 + t * 29;
            int by = y + 26;
            boolean hov = inRect(mx, my, bx, by, 27, 16);
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, bx, by, 27, 16,
                    Component.literal("#" + (t + 1)), hov, true, t == selectedTeam);
            if (s != null && t < s.teams().size()) {
                int dot = stateDotColor(s.teams().get(t).stateOrdinal());
                if (dot != 0) g.fill(bx + 21, by + 2, bx + 25, by + 6, dot);
            }
        }

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 182, y + 46, 174, 88);
        for (int c = 0; c < ExpeditionDeskBlockEntity.CORES_PER_TEAM; c++) {
            NavalGuiTheme.drawSlot(g, x + 185 + c * 22, y + 55);
        }

        if (tv != null) {
            TeamState state = TeamState.values()[Math.clamp(tv.stateOrdinal(), 0, TeamState.values().length - 1)];
            Component statusComp = switch (state) {
                case IDLE -> Component.translatable("gui.piranport.expedition_desk.status_idle");
                case RUNNING -> Component.translatable("gui.piranport.expedition_desk.status_running", formatDuration(tv.remainingSeconds()));
                case PENDING_CLAIM -> Component.translatable("gui.piranport.expedition_desk.status_pending", tv.pendingCount());
                case PAUSED -> Component.translatable("gui.piranport.expedition_desk.status_paused");
            };
            g.drawString(font, font.plainSubstrByWidth(statusComp.getString(), 164),
                    x + 186, y + 77, stateTextColor(state), false);

            ExpeditionRouteDefinition selRoute = ExpeditionCatalog.find(tv.routeId()).orElse(null);
            if (selRoute != null) {
                String cost = Component.translatable("gui.piranport.expedition_desk.cost_meta",
                        selRoute.fuelCostMb(), selRoute.ammoPointsCost(), formatDuration((tv.durationTicks() + 19) / 20)).getString();
                g.drawString(font, font.plainSubstrByWidth(cost, 164), x + 186, y + 88, NavalGuiTheme.TEXT_MUTED, false);
            }
            String syn = Component.translatable("gui.piranport.expedition_desk.synergy_meta",
                    Math.round(tv.greatSuccessChance() * 100),
                    Math.round(tv.sonarBonus() * 100),
                    Math.round(tv.radarBonus() * 100),
                    Math.round(tv.propulsionReduction() * 100)).getString();
            g.drawString(font, font.plainSubstrByWidth(syn, 164), x + 186, y + 99, 0xFF9AD6F5, false);

            // 主按钮（派遣 / 召回 / 领奖）+ 自动续派
            Component mainLabel = state == TeamState.IDLE
                    ? Component.translatable("gui.piranport.expedition_desk.btn_launch")
                    : (state == TeamState.PENDING_CLAIM
                    ? Component.translatable("gui.piranport.expedition_desk.btn_claim")
                    : Component.translatable("gui.piranport.expedition_desk.btn_recall"));
            boolean mainEnabled = state != TeamState.IDLE || (s != null && s.harborOnline());
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 186, y + 112, 86, 17,
                    mainLabel, inRect(mx, my, x + 186, y + 112, 86, 17), mainEnabled, state == TeamState.IDLE || state == TeamState.PENDING_CLAIM);

            Component repLabel = Component.translatable(tv.autoRepeat()
                    ? "gui.piranport.expedition_desk.btn_repeat_on"
                    : "gui.piranport.expedition_desk.btn_repeat_off");
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 278, y + 112, 74, 17,
                    repLabel, inRect(mx, my, x + 278, y + 112, 74, 17), true, tv.autoRepeat());
        }

        drawPlayerSlots(g, x, y);
    }

    private void renderSupplyTab(GuiGraphics g, int x, int y, int mx, int my, @Nullable ExpeditionDeskSyncPayload s) {
        int fuel = s != null ? s.fuelMb() : 0;
        int crude = s != null ? s.crudeMb() : 0;
        int watermark = s != null ? s.fuelWatermarkMb() : ExpeditionDeskBlockEntity.DEFAULT_WATERMARK;

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 10, y + 28, 108, 190);
        // 燃油罐
        drawTank(g, x + 24, y + 40, 26, 106, fuel, ExpeditionDeskBlockEntity.FUEL_CAPACITY, 0xFFD99528, 0xFFF2BE54);
        int wmY = y + 40 + 104 - Math.round(102 * (watermark / (float) ExpeditionDeskBlockEntity.FUEL_CAPACITY));
        g.fill(x + 22, wmY, x + 52, wmY + 1, 0xFF55E0FF);
        // 原油罐
        drawTank(g, x + 68, y + 40, 26, 106, crude, ExpeditionDeskBlockEntity.CRUDE_CAPACITY, 0xFF282D38, 0xFF4C576C);

        g.drawString(font, "油 " + (fuel / 1000) + "k", x + 20, y + 150, 0xFFF2C96B, false);
        g.drawString(font, "原 " + (crude / 1000) + "k", x + 64, y + 150, NavalGuiTheme.TEXT_MUTED, false);
        String wmTxt = Component.translatable("gui.piranport.expedition_desk.watermark", watermark).getString();
        g.drawString(font, font.plainSubstrByWidth(wmTxt, 98), x + 15, y + 168, 0xFF7CE0FF, false);
        NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 18, y + 184, 38, 16,
                Component.literal("-1000"), inRect(mx, my, x + 18, y + 184, 38, 16), watermark > 0, false);
        NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 64, y + 184, 38, 16,
                Component.literal("+1000"), inRect(mx, my, x + 64, y + 184, 38, 16), watermark < ExpeditionDeskBlockEntity.FUEL_CAPACITY, false);

        // 弹药槽 + 3×6 输出仓
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 122, y + 28, 234, 102);
        for (int i = 0; i < ExpeditionDeskBlockEntity.AMMO_SLOTS; i++) {
            NavalGuiTheme.drawSlot(g, x + 127 + i * 20, y + 45);
        }
        int totalAmmo = s != null ? s.totalAmmoPoints() : 0;
        int resAmmo = s != null ? s.residualAmmoPoints() : 0;
        String ammoTxt = Component.translatable("gui.piranport.expedition_desk.ammo_points", totalAmmo, resAmmo).getString();
        g.drawString(font, font.plainSubstrByWidth(ammoTxt, 102), x + 127, y + 70, NavalGuiTheme.TEXT_MAIN, false);

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 6; col++) {
                NavalGuiTheme.drawSlot(g, x + 235 + col * 18, y + 45 + row * 18);
            }
        }

        drawPlayerSlots(g, x, y);
    }

    private void renderRoutingTab(GuiGraphics g, int x, int y, int mx, int my, @Nullable ExpeditionDeskSyncPayload s) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 10, y + 28, 344, 190);
        for (int i = 0; i < ROUTABLE_CATEGORIES.size(); i++) {
            RouteCategory cat = ROUTABLE_CATEGORIES.get(i);
            int ry = y + 34 + i * 22;
            g.drawString(font, Component.translatable(cat.translationKey()), x + 18, ry + 5, NavalGuiTheme.TEXT_MAIN, false);
            int targetId = s != null ? s.routeTarget(cat) : 0;
            Component btnLabel = formatRouteTarget(cat, targetId, s);
            boolean hov = inRect(mx, my, x + 150, ry, 196, 18);
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x + 150, ry, 196, 18,
                    btnLabel, hov, s != null && s.harborOnline(), targetId > 0);
        }
    }

    private Component formatRouteTarget(RouteCategory cat, int nodeId, @Nullable ExpeditionDeskSyncPayload s) {
        if (nodeId <= 0) {
            return Component.translatable(cat == RouteCategory.CRUDE_OIL
                    ? "gui.piranport.expedition_desk.route_auto_oil"
                    : "gui.piranport.expedition_desk.route_none");
        }
        if (s != null) {
            for (NodeSummary n : s.nodes()) {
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

    private static void drawPlayerSlots(GuiGraphics g, int x, int y) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                NavalGuiTheme.drawSlot(g, x + 185 + col * 18, y + 139 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            NavalGuiTheme.drawSlot(g, x + 185 + col * 18, y + 197);
        }
    }

    private static void drawTank(GuiGraphics g, int x, int y, int w, int h, int amount, int cap, int colBot, int colTop) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x, y, w, h);
        if (amount > 0 && cap > 0) {
            int innerH = h - 4;
            int fillH = Math.max(1, Math.min(innerH, Math.round(innerH * (amount / (float) cap))));
            g.fillGradient(x + 2, y + h - 2 - fillH, x + w - 2, y + h - 2, colTop, colBot);
        }
    }

    private static int stateDotColor(byte ord) {
        if (ord == TeamState.RUNNING.ordinal()) return 0xFF4BE08A;
        if (ord == TeamState.PENDING_CLAIM.ordinal()) return 0xFFF2C94C;
        if (ord == TeamState.PAUSED.ordinal()) return 0xFFE68A47;
        return 0;
    }

    private static int stateTextColor(TeamState state) {
        return switch (state) {
            case IDLE -> NavalGuiTheme.TEXT_MUTED;
            case RUNNING -> 0xFF5EE89A;
            case PENDING_CLAIM -> 0xFFF7D154;
            case PAUSED -> 0xFFF09D58;
        };
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (activeTab == ExpeditionDeskMenu.TAB_DISPATCH && inRect(smx, smy, leftPos + 8, topPos + 26, 170, 194)) {
            int max = Math.max(0, ExpeditionCatalog.all().size() - VISIBLE_ROUTES);
            routeScroll = Math.clamp(routeScroll + (scrollY < 0 ? 1 : -1), 0, max);
            return true;
        }
        return superMouseScrolledScaled(smx, smy, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        int x = leftPos;
        int y = topPos;

        // 顶部 3 页签
        for (int i = 0; i < 3; i++) {
            if (inRect(smx, smy, x + 6 + i * 74, y - TAB_H + 1, 70, TAB_H)) {
                activeTab = i;
                menu.setClientView(activeTab, selectedTeam);
                return true;
            }
        }

        ExpeditionDeskSyncPayload s = sync();
        if (activeTab == ExpeditionDeskMenu.TAB_DISPATCH) {
            for (int t = 0; t < ExpeditionDeskBlockEntity.TEAM_COUNT; t++) {
                if (inRect(smx, smy, x + 184 + t * 29, y + 26, 27, 16)) {
                    selectedTeam = t;
                    menu.setClientView(activeTab, selectedTeam);
                    if (minecraft != null && minecraft.gameMode != null) {
                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, t);
                    }
                    return true;
                }
            }
            List<ExpeditionRouteDefinition> routes = ExpeditionCatalog.all();
            for (int i = 0; i < VISIBLE_ROUTES; i++) {
                int idx = routeScroll + i;
                if (idx >= routes.size()) break;
                int ry = y + 30 + i * (ROUTE_ROW_H + 2);
                if (inRect(smx, smy, x + 12, ry, 162, ROUTE_ROW_H)) {
                    ExpeditionNetworking.sendAction(menu.containerId, Action.SELECT_ROUTE, selectedTeam, 0, routes.get(idx).id());
                    return true;
                }
            }
            TeamView tv = currentTeamView(s);
            if (tv != null) {
                TeamState state = TeamState.values()[Math.clamp(tv.stateOrdinal(), 0, TeamState.values().length - 1)];
                if (inRect(smx, smy, x + 186, y + 112, 86, 17)) {
                    Action act = state == TeamState.IDLE ? Action.LAUNCH
                            : (state == TeamState.PENDING_CLAIM ? Action.CLAIM : Action.RECALL);
                    ExpeditionNetworking.sendAction(menu.containerId, act, selectedTeam, 0, tv.routeId());
                    return true;
                }
                if (inRect(smx, smy, x + 278, y + 112, 74, 17)) {
                    ExpeditionNetworking.sendAction(menu.containerId, Action.TOGGLE_REPEAT, selectedTeam, 0, tv.routeId());
                    return true;
                }
            }
        } else if (activeTab == ExpeditionDeskMenu.TAB_SUPPLY && s != null) {
            if (inRect(smx, smy, x + 18, y + 184, 38, 16)) {
                ExpeditionNetworking.sendAction(menu.containerId, Action.SET_WATERMARK, 0,
                        Math.max(0, s.fuelWatermarkMb() - 1000), null);
                return true;
            }
            if (inRect(smx, smy, x + 64, y + 184, 38, 16)) {
                ExpeditionNetworking.sendAction(menu.containerId, Action.SET_WATERMARK, 0,
                        Math.min(ExpeditionDeskBlockEntity.FUEL_CAPACITY, s.fuelWatermarkMb() + 1000), null);
                return true;
            }
        } else if (activeTab == ExpeditionDeskMenu.TAB_ROUTING && s != null && s.harborOnline()) {
            for (int i = 0; i < ROUTABLE_CATEGORIES.size(); i++) {
                RouteCategory cat = ROUTABLE_CATEGORIES.get(i);
                int ry = y + 34 + i * 22;
                if (inRect(smx, smy, x + 150, ry, 196, 18)) {
                    int next = button == 1 ? 0 : nextCompatibleNodeId(cat, s.routeTarget(cat), s.nodes());
                    ExpeditionNetworking.sendAction(menu.containerId, Action.SET_ROUTE_TARGET, cat.ordinal(), next, null);
                    return true;
                }
            }
        }
        return superMouseClickedScaled(smx, smy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }

    private static int nextCompatibleNodeId(RouteCategory cat, int currentId, List<NodeSummary> nodes) {
        List<NodeSummary> compat = nodes.stream().filter(n -> cat.isFluid()
                ? (n.kindOrdinal() == NodeKind.FLUID.ordinal() || n.kindOrdinal() == NodeKind.BOTH.ordinal())
                : (n.kindOrdinal() == NodeKind.ITEM.ordinal() || n.kindOrdinal() == NodeKind.BOTH.ordinal())).toList();
        if (compat.isEmpty()) return 0;
        if (currentId <= 0) return compat.getFirst().nodeId();
        for (int i = 0; i < compat.size(); i++) {
            if (compat.get(i).nodeId() == currentId) {
                return (i + 1 < compat.size()) ? compat.get(i + 1).nodeId() : 0;
            }
        }
        return compat.getFirst().nodeId();
    }
}
