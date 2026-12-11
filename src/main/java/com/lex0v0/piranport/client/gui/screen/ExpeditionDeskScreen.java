package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity.TeamState;
import com.lex0v0.piranport.content.menu.ExpeditionDeskMenu;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload.Action;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.TeamView;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 远征调度台 364×228 海军蓝三页签界面（顶部框外页签 + UiFrame 单源命中区录制 + ScaledContainerScreen 适配）。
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

    private static final String[] TAB_KEYS = {
            "gui.piranport.expedition_desk.tab.dispatch",
            "gui.piranport.expedition_desk.tab.supply",
            "gui.piranport.expedition_desk.tab.routing"
    };

    private final UiFrame ui = new UiFrame();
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
        return String.format("%d:%02d", safe / 60, safe % 60);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        int x = leftPos;
        int y = topPos;
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mx, my);

        // 顶部框外 3 页签
        for (int i = 0; i < TAB_KEYS.length; i++) {
            int tabIdx = i;
            ui.tab(x + 6 + i * 74, y - TAB_H + 1, 70, TAB_H,
                    Component.translatable(TAB_KEYS[i]), activeTab == i, true, () -> {
                        activeTab = tabIdx;
                        menu.setClientView(activeTab, selectedTeam);
                    });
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
            g.drawString(font, quota, Math.max(x + titleEnd + 8, x + WIN_W - font.width(quota) - 10), y + 6, qColor, false);
        }

        if (activeTab == ExpeditionDeskMenu.TAB_DISPATCH) {
            renderDispatchTab(g, x, y, s);
        } else if (activeTab == ExpeditionDeskMenu.TAB_SUPPLY) {
            renderSupplyTab(g, x, y, s);
        } else {
            renderRoutingTab(g, x, y, s);
        }
    }

    private void renderDispatchTab(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 8, y + 26, 170, 194);
        List<ExpeditionRouteDefinition> routes = ExpeditionCatalog.all();
        int maxScroll = Math.max(0, routes.size() - VISIBLE_ROUTES);
        routeScroll = Math.clamp(routeScroll, 0, maxScroll);
        ui.onScroll(x + 8, y + 26, 170, 194,
                dy -> routeScroll = Math.clamp(routeScroll + (dy < 0 ? 1 : -1), 0, Math.max(0, ExpeditionCatalog.all().size() - VISIBLE_ROUTES)));

        TeamView tv = currentTeamView(s);
        ResourceLocation activeRouteId = tv != null ? tv.routeId() : null;
        for (int i = 0; i < VISIBLE_ROUTES; i++) {
            int idx = routeScroll + i;
            if (idx >= routes.size()) break;
            ExpeditionRouteDefinition r = routes.get(idx);
            int rx = x + 12;
            int ry = y + 30 + i * (ROUTE_ROW_H + 2);
            ui.row(rx, ry, 162, ROUTE_ROW_H, true, r.id().equals(activeRouteId),
                    () -> ExpeditionNetworking.sendAction(menu.containerId, Action.SELECT_ROUTE, selectedTeam, 0, r.id()));
            String label = r.code() + " " + Component.translatable(r.titleKey()).getString();
            g.drawString(font, font.plainSubstrByWidth(label, 120), rx + 5, ry + 4,
                    r.requireAbyssalWill() ? 0xFFD9A6FF : NavalGuiTheme.TEXT_MAIN, false);
            String dur = formatDuration(r.durationSeconds());
            g.drawString(font, dur, rx + 157 - font.width(dur), ry + 4, NavalGuiTheme.TEXT_MUTED, false);
            String sub = Component.translatable("gui.piranport.expedition_desk.route_brief",
                    r.fuelCostMb(), r.ammoPointsCost(), r.requirements().minShips()).getString();
            g.drawString(font, sub, rx + 5, ry + 14, NavalGuiTheme.TEXT_MUTED, false);
        }

        // 右上：6 编队页签 + 4 舰装核心槽 + 状态与操作按钮
        for (int t = 0; t < ExpeditionDeskBlockEntity.TEAM_COUNT; t++) {
            int teamIdx = t;
            int bx = x + 184 + t * 29;
            int by = y + 26;
            ui.button(bx, by, 27, 16, Component.literal("#" + (t + 1)), true, t == selectedTeam, () -> {
                selectedTeam = teamIdx;
                menu.setClientView(activeTab, selectedTeam);
                if (minecraft != null && minecraft.gameMode != null) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, teamIdx);
                }
            });
            if (s != null && t < s.teams().size()) {
                int dot = stateDotColor(s.teams().get(t).stateOrdinal());
                if (dot != 0) g.fill(bx + 21, by + 2, bx + 25, by + 6, dot);
            }
        }

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 182, y + 46, 174, 88);
        UiFrame.drawSlotGrid(g, x + 185, y + 55, ExpeditionDeskBlockEntity.CORES_PER_TEAM, 1, 22, 18);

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

            Component mainLabel = state == TeamState.IDLE
                    ? Component.translatable("gui.piranport.expedition_desk.btn_launch")
                    : (state == TeamState.PENDING_CLAIM
                    ? Component.translatable("gui.piranport.expedition_desk.btn_claim")
                    : Component.translatable("gui.piranport.expedition_desk.btn_recall"));
            Action act = state == TeamState.IDLE ? Action.LAUNCH
                    : (state == TeamState.PENDING_CLAIM ? Action.CLAIM : Action.RECALL);
            boolean mainEnabled = state != TeamState.IDLE || (s != null && s.harborOnline());
            ui.button(x + 186, y + 112, 86, 17, mainLabel, mainEnabled,
                    state == TeamState.IDLE || state == TeamState.PENDING_CLAIM,
                    () -> ExpeditionNetworking.sendAction(menu.containerId, act, selectedTeam, 0, tv.routeId()));

            Component repLabel = Component.translatable(tv.autoRepeat()
                    ? "gui.piranport.expedition_desk.btn_repeat_on"
                    : "gui.piranport.expedition_desk.btn_repeat_off");
            ui.button(x + 278, y + 112, 74, 17, repLabel, true, tv.autoRepeat(),
                    () -> ExpeditionNetworking.sendAction(menu.containerId, Action.TOGGLE_REPEAT, selectedTeam, 0, tv.routeId()));
        }

        UiFrame.drawPlayerInventorySlots(g, x + 185, y + 139, y + 197);
    }

    private void renderSupplyTab(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s) {
        int fuel = s != null ? s.fuelMb() : 0;
        int crude = s != null ? s.crudeMb() : 0;
        int watermark = s != null ? s.fuelWatermarkMb() : ExpeditionDeskBlockEntity.DEFAULT_WATERMARK;

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 10, y + 28, 108, 190);
        UiFrame.drawFluidTank(g, x + 24, y + 40, 26, 106, fuel, ExpeditionDeskBlockEntity.FUEL_CAPACITY, 0xFFD99528, 0xFFF2BE54);
        int wmY = y + 40 + 104 - Math.round(102 * (watermark / (float) ExpeditionDeskBlockEntity.FUEL_CAPACITY));
        g.fill(x + 22, wmY, x + 52, wmY + 1, 0xFF55E0FF);
        UiFrame.drawFluidTank(g, x + 68, y + 40, 26, 106, crude, ExpeditionDeskBlockEntity.CRUDE_CAPACITY, 0xFF282D38, 0xFF4C576C);

        g.drawString(font, Component.translatable("gui.piranport.expedition_desk.tank_fuel_short", fuel / 1000).getString(),
                x + 20, y + 150, 0xFFF2C96B, false);
        g.drawString(font, Component.translatable("gui.piranport.expedition_desk.tank_crude_short", crude / 1000).getString(),
                x + 64, y + 150, NavalGuiTheme.TEXT_MUTED, false);
        String wmTxt = Component.translatable("gui.piranport.expedition_desk.watermark", watermark).getString();
        g.drawString(font, font.plainSubstrByWidth(wmTxt, 98), x + 15, y + 168, 0xFF7CE0FF, false);
        ui.button(x + 18, y + 184, 38, 16, Component.literal("-1000"), s != null && watermark > 0, false,
                () -> ExpeditionNetworking.sendAction(menu.containerId, Action.SET_WATERMARK, 0, Math.max(0, watermark - 1000), null));
        ui.button(x + 64, y + 184, 38, 16, Component.literal("+1000"),
                s != null && watermark < ExpeditionDeskBlockEntity.FUEL_CAPACITY, false,
                () -> ExpeditionNetworking.sendAction(menu.containerId, Action.SET_WATERMARK, 0,
                        Math.min(ExpeditionDeskBlockEntity.FUEL_CAPACITY, watermark + 1000), null));

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 122, y + 28, 234, 102);
        UiFrame.drawSlotGrid(g, x + 127, y + 45, ExpeditionDeskBlockEntity.AMMO_SLOTS, 1, 20, 18);
        String ammoTxt = Component.translatable("gui.piranport.expedition_desk.ammo_points",
                s != null ? s.totalAmmoPoints() : 0, s != null ? s.residualAmmoPoints() : 0).getString();
        g.drawString(font, font.plainSubstrByWidth(ammoTxt, 102), x + 127, y + 70, NavalGuiTheme.TEXT_MAIN, false);
        UiFrame.drawSlotGrid(g, x + 235, y + 45, 6, 3, 18, 18);

        UiFrame.drawPlayerInventorySlots(g, x + 185, y + 139, y + 197);
    }

    private void renderRoutingTab(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 10, y + 28, 344, 190);
        HarborRoutingUi.renderCategoryRows(g, ui, font, x + 18, y + 34, 22, 0, x + 150, 196,
                ROUTABLE_CATEGORIES, cat -> s != null ? s.routeTarget(cat) : 0,
                s != null ? s.nodes() : null, s != null && s.harborOnline(), true,
                (cat, next) -> ExpeditionNetworking.sendAction(menu.containerId, Action.SET_ROUTE_TARGET, cat.ordinal(), next, null));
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

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderScaledInside(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        return ui.scroll(smx, smy, scrollY) || superMouseScrolledScaled(smx, smy, scrollX, scrollY);
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, 6, -TAB_H + 1, TAB_KEYS.length, 70, TAB_H, 74);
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
