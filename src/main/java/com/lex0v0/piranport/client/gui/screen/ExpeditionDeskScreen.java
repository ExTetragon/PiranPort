package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity.TeamState;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.menu.CargoBridgeHost;
import com.lex0v0.piranport.content.menu.ExpeditionDeskMenu;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionMemberSnapshot;
import com.lex0v0.piranport.domain.expedition.ExpeditionRequirementMath;
import com.lex0v0.piranport.domain.expedition.ExpeditionRequirementMath.RejectReason;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ChanceDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ItemDrop;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload.Action;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.TeamView;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 远征调度台 v1.2 海军蓝三图标页签界面（436×288 + 顶部 26×25 框外斜切图标签 + 船坞式共享底栏 + 居中物品栏/舰舱切换 + 调拨坐标显示）。
public final class ExpeditionDeskScreen extends ScaledContainerScreen<ExpeditionDeskMenu> {
    private static final int WIN_W = 436;
    private static final int WIN_H = 288;
    private static final int TAB_X = 8;
    private static final int TAB_Y = -24;
    private static final int TAB_W = 26;
    private static final int TAB_H = 25;
    private static final int TAB_STRIDE = 28;
    private static final int TITLE_MIN_END = 108;
    private static final int VISIBLE_ROUTES = 4;
    private static final int ROUTE_CARD_H = 34;
    private static final int ROUTE_CARD_STEP = 36;
    private static final int SCROLL_X = 184;
    private static final int SCROLL_Y = 47;
    private static final int SCROLL_H = 142;

    private static final int COLOR_CYAN = 0xFF78D8FF;
    private static final int COLOR_DIM = 0xFF8AA7BC;
    private static final int SUB_DIVIDER = 0x525890B2;
    private static final int COLOR_GOLD = 0xFFF2C96B;
    private static final int COLOR_GOLD_EDGE = 0xFFD4AD4C;
    private static final int COLOR_AMBER = 0xFFEDB05D;
    private static final int COLOR_GREEN = 0xFF8ACB98;
    private static final int COLOR_RED = 0xFFEC7979;
    private static final int COLOR_ABYSS = 0xFFECD6FF;
    private static final int COLOR_WARN_TOP = 0xFF7D3B3F;
    private static final int COLOR_WARN_BOT = 0xFF4F2327;
    private static final int COLOR_WARN_EDGE = 0xFFC66B6F;
    private static final int COLOR_WATERMARK = 0xFF55E0FF;

    private static final int[] CHAPTER_WIDTHS = { 46, 34, 34, 34, 34 };
    private static final String[] CHAPTER_ROMAN = { "", "I", "II", "III", "IV" };
    private static final String[] TAB_KEYS = {
            "gui.piranport.expedition_desk.tab.dispatch",
            "gui.piranport.expedition_desk.tab.supply",
            "gui.piranport.expedition_desk.tab.routing"
    };
    private static final List<RouteCategory> ROUTABLE_CATEGORIES = List.of(
            RouteCategory.CRUDE_OIL,
            RouteCategory.AMMO_MATERIALS,
            RouteCategory.RAW_ORES,
            RouteCategory.BLUEPRINTS_AND_SUPPLIES,
            RouteCategory.SALVAGE_CRATES,
            RouteCategory.OCEAN_AND_MISC,
            RouteCategory.METAL_INGOTS,
            RouteCategory.DEFAULT_OVERFLOW);

    private static final String[] ICON_HELM = {
            "......##......", "......##......", "..#..####..#..", "..##########..",
            "...###..###...", "..##..##..##..", "####.####.####", "####.####.####",
            "..##..##..##..", "...###..###...", "..##########..", "..#..####..#..",
            "......##......", "......##......"
    };
    private static final String[] ICON_SUPPLY = {
            "..##..........", ".######.......", "..####........", ".######.......",
            "..####........", ".######.......", "..####.#######", "..####.#.....#",
            ".#####.##...##", "..####.#.#.#.#", "..####.#..#..#", ".#####.#.#.#.#",
            "..####.#.....#", ".......#######"
    };
    private static final String[] ICON_RADIO = {
            "......##......", "..#..####..#..", ".#..######..#.", "#..#..##..#..#",
            "#..#..##..#..#", ".#..######..#.", "..#..####..#..", ".....####.....",
            "....##..##....", "....######....", "...##....##...", "...########...",
            "..##......##..", ".##........##."
    };
    private static final String[][] TAB_ICONS = { ICON_HELM, ICON_SUPPLY, ICON_RADIO };
    private static final String[] ICON_LOOP = {
            ".#####..", "#....##.", "#...###.", "........",
            "........", ".###...#", ".##....#", "..#####."
    };
    private static final String[] ICON_CHECK = { "....#", "...##", "#.##.", "###..", ".#..." };
    private static final String[] ICON_CROSS = { "#...#", ".#.#.", "..#..", ".#.#.", "#...#" };
    private static final String[] ICON_SHIP = { "....##.....", "...####....", ".##########", "..########." };

    private static final CargoBottomPanelHelper.Geometry CARGO_GEO = new CargoBottomPanelHelper.Geometry(
            ExpeditionDeskMenu.INV_X - 1,
            ExpeditionDeskMenu.INV_Y - 1,
            ExpeditionDeskMenu.INV_X - 1,
            ExpeditionDeskMenu.INV_Y - 1,
            390,
            ExpeditionDeskMenu.INV_Y - 1,
            384,
            170,
            37,
            14,
            true,
            true);

    private final UiFrame ui = new UiFrame().withClickSound();
    private final CargoBottomPanelHelper cargoPanel = new CargoBottomPanelHelper(CARGO_GEO);
    private int activeTab = ExpeditionDeskMenu.TAB_DISPATCH;
    private int selectedTeam;
    private int selectedChapter; // 0=全部, 1..4=I..IV
    private int routeScroll;
    private boolean draggingRouteScroll;
    private final UiFrame.InPlaceConfirm recallConfirm = new UiFrame.InPlaceConfirm();

    private record ReqChip(String label, @Nullable Boolean ok, Component tooltip) {}

    public ExpeditionDeskScreen(ExpeditionDeskMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected void init() {
        initScale(WIN_W, WIN_H + 28);
        super.init();
        this.topPos = (this.height - WIN_H) / 2 + 12;
        syncMenuView();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        cargoPanel.cancelScrollbarIfInvalid(menu);
    }

    private void syncMenuView() {
        menu.setClientView(activeTab, selectedTeam);
    }

    private void sendMenuButton(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private void switchTab(int tab) {
        if (activeTab == tab) return;
        activeTab = tab;
        draggingRouteScroll = false;
        syncMenuView();
        sendMenuButton(ExpeditionDeskMenu.BUTTON_TAB_BASE + tab);
    }

    private void selectTeam(int teamIdx) {
        selectedTeam = teamIdx;
        syncMenuView();
        sendMenuButton(teamIdx);
    }

    private void handleCargoAction(int actionId, CompoundTag data) {
        if (actionId == CargoBridgeHost.ACTION_SET_CARGO_VIEW) {
            boolean cargo = data.getBoolean("CargoView");
            sendMenuButton(cargo ? CargoBridgeHost.BUTTON_SET_CARGO_VIEW_CARGO : CargoBridgeHost.BUTTON_SET_CARGO_VIEW_INVENTORY);
        } else if (actionId == CargoBridgeHost.ACTION_SET_CARGO_ROW) {
            sendMenuButton(CargoBridgeHost.BUTTON_SET_CARGO_ROW_BASE + Math.clamp(data.getByte("Row"), 0, 1));
        }
    }

    private @Nullable ExpeditionDeskSyncPayload sync() {
        ExpeditionDeskSyncPayload s = ExpeditionNetworking.clientDeskSync();
        return (s != null && s.pos().equals(menu.pos())) ? s : null;
    }

    private @Nullable TeamView currentTeamView(@Nullable ExpeditionDeskSyncPayload s) {
        return (s != null && selectedTeam >= 0 && selectedTeam < s.teams().size()) ? s.teams().get(selectedTeam) : null;
    }

    private static TeamState stateOf(TeamView tv) {
        TeamState[] vals = TeamState.values();
        return vals[Math.clamp(tv.stateOrdinal(), 0, vals.length - 1)];
    }

    private List<ExpeditionRouteDefinition> filteredRoutes() {
        List<ExpeditionRouteDefinition> all = ExpeditionCatalog.all();
        if (selectedChapter == 0) return all;
        String prefix = selectedChapter + "-";
        return all.stream().filter(r -> r.code().startsWith(prefix)).toList();
    }

    private int countOutputOccupied() {
        int count = 0;
        for (int i = ExpeditionDeskMenu.OUT_START; i < ExpeditionDeskMenu.OUT_END; i++) {
            if (menu.getSlot(i).hasItem()) count++;
        }
        return count;
    }

    private int firstPendingTeam(@Nullable ExpeditionDeskSyncPayload s) {
        if (s == null) return -1;
        for (int i = 0; i < s.teams().size(); i++) {
            if (stateOf(s.teams().get(i)) == TeamState.PENDING_CLAIM) return i;
        }
        return -1;
    }

    private int countPendingTeams(@Nullable ExpeditionDeskSyncPayload s) {
        if (s == null) return 0;
        int n = 0;
        for (TeamView tv : s.teams()) {
            if (stateOf(tv) == TeamState.PENDING_CLAIM) n++;
        }
        return n;
    }

    private boolean hasRunningTeams(@Nullable ExpeditionDeskSyncPayload s) {
        if (s == null) return false;
        for (TeamView tv : s.teams()) {
            TeamState st = stateOf(tv);
            if (st == TeamState.RUNNING || st == TeamState.PAUSED) return true;
        }
        return false;
    }

    private boolean hasRoutingIssue(@Nullable ExpeditionDeskSyncPayload s) {
        if (s == null || !s.harborOnline()) return false;
        for (RouteCategory cat : ROUTABLE_CATEGORIES) {
            NodeSummary n = findNode(s.routeTarget(cat), s.nodes());
            if (n != null && n.status() != HarborOverlaySyncPayload.STATUS_OK) return true;
        }
        return false;
    }

    private static @Nullable NodeSummary findNode(int nodeId, @Nullable List<NodeSummary> nodes) {
        if (nodeId <= 0 || nodes == null) return null;
        for (NodeSummary n : nodes) {
            if (n.nodeId() == nodeId) return n;
        }
        return null;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        int x = leftPos;
        int y = topPos;
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mx, my);
        ExpeditionDeskSyncPayload s = sync();

        int pendingTeams = countPendingTeams(s);
        int firstPending = firstPendingTeam(s);
        int outputUsed = countOutputOccupied();
        int[] tabDots = {
                pendingTeams > 0 ? COLOR_GREEN : (hasRunningTeams(s) ? COLOR_AMBER : 0),
                outputUsed > 0 ? COLOR_GREEN : 0,
                hasRoutingIssue(s) ? COLOR_AMBER : 0
        };

        for (int i = 0; i < TAB_KEYS.length; i++) {
            if (i != activeTab) drawTopIconTab(g, x, y, i, false, tabDots[i]);
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int titleEnd = NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, TITLE_MIN_END,
                Component.translatable("gui.piranport.expedition_desk.title"));
        drawTopIconTab(g, x, y, activeTab, true, tabDots[activeTab]);

        renderHeaderPills(g, x, y, titleEnd, s, pendingTeams, firstPending);

        if (activeTab == ExpeditionDeskMenu.TAB_DISPATCH) {
            renderDispatchTab(g, x, y, s);
            renderSharedBottom(g, x, y, mx, my, s, true);
        } else if (activeTab == ExpeditionDeskMenu.TAB_SUPPLY) {
            renderSupplyTab(g, x, y, s, pendingTeams, firstPending, outputUsed);
            renderSharedBottom(g, x, y, mx, my, s, false);
        } else {
            renderRoutingTab(g, x, y, s);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        if (activeTab != ExpeditionDeskMenu.TAB_DISPATCH || !menu.isTeamLocked(selectedTeam)) return;
        int base = selectedTeam * ExpeditionDeskBlockEntity.CORES_PER_TEAM;
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 260.0F);
        for (int i = 0; i < ExpeditionDeskBlockEntity.CORES_PER_TEAM; i++) {
            Slot slot = menu.getSlot(base + i);
            if (!slot.hasItem()) continue;
            int sx = slot.x - 1;
            int sy = slot.y - 1;
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x580D1F2E);
            ManufacturingGuiStyle.outline(g, sx + 1, sy + 1, 16, 16, 0xAA7CB6D9);
            g.fill(sx + 10, sy + 10, sx + 17, sy + 17, 0xCC0D1F2E);
            g.fill(sx + 12, sy + 11, sx + 15, sy + 12, 0xFFE2F2FC);
            g.fill(sx + 12, sy + 12, sx + 13, sy + 13, 0xFFE2F2FC);
            g.fill(sx + 14, sy + 12, sx + 15, sy + 13, 0xFFE2F2FC);
            g.fill(sx + 11, sy + 13, sx + 16, sy + 16, 0xFFE2F2FC);
        }
        g.pose().popPose();
    }

    private void drawTopIconTab(GuiGraphics g, int wx, int wy, int idx, boolean selected, int dotColor) {
        int tx = wx + TAB_X + idx * TAB_STRIDE;
        int ty = wy + TAB_Y;
        boolean hovered = ui.hovered(tx, ty, TAB_W, TAB_H);
        ManufacturingGuiStyle.drawTabShape(g, tx, ty, TAB_W, TAB_H, selected, hovered, true);
        int iconColor = selected ? 0xFFEAF3FA : (hovered ? 0xFFC8DCEB : 0xFF9FB7C9);
        drawBitmap(g, tx + (TAB_W - 14) / 2 + 1, ty + (TAB_H - 14) / 2, TAB_ICONS[idx], iconColor, 0xAA0C2236);
        if (dotColor != 0) {
            NavalGuiTheme.fillElevated(g, tx + 20, ty + 3, tx + 24, ty + 7, 0xFF132637, 210.0F);
            NavalGuiTheme.fillElevated(g, tx + 21, ty + 4, tx + 24, ty + 7, dotColor, 211.0F);
        }
        int targetTab = idx;
        if (!selected) {
            ui.onClick(tx, ty, TAB_W, TAB_H, true, true, () -> switchTab(targetTab));
        }
        ui.tooltip(tx, ty, TAB_W, TAB_H, () -> List.of(Component.translatable(TAB_KEYS[targetTab])));
    }

    private void renderHeaderPills(GuiGraphics g, int x, int y, int titleEnd, @Nullable ExpeditionDeskSyncPayload s,
                                   int pendingTeams, int firstPending) {
        int btnY = y + NavalGuiTheme.HEADER_BTN_Y;
        int btnH = NavalGuiTheme.HEADER_BTN_H;
        int helpX = x + WIN_W - NavalGuiTheme.HELP_OFFSET_RIGHT;
        GuideHelpButtonSupport.drawHelpButton(ui, font, helpX, btnY, com.lex0v0.piranport.domain.guide.GuideChapterId.HARBOR_LOGISTICS);
        if (s == null) return;
        String quotaTxt = (s.harborOnline()
                ? Component.translatable("gui.piranport.expedition_desk.quota_short", s.activeExpeditions(), s.maxExpeditions())
                : Component.translatable("gui.piranport.expedition_desk.no_harbor_short")).getString();
        int maxRight = helpX - 4;
        int qw = Math.min(Math.max(32, maxRight - (x + titleEnd + 8)), font.width(quotaTxt) + 10);
        int qx = maxRight - qw;
        boolean qHov = ui.hovered(qx, btnY, qw, btnH);
        drawPill(g, qx, btnY, qw, btnH, NavalGuiTheme.shorten(font, quotaTxt, qw - 6),
                s.harborOnline() ? NavalGuiTheme.PILL_BG : 0xCC351E14,
                s.harborOnline() ? (qHov ? COLOR_CYAN : 0xFF2E7BA3) : (qHov ? COLOR_AMBER : 0xFFB86C42),
                s.harborOnline() ? COLOR_CYAN : COLOR_AMBER);
        if (!s.harborOnline()) {
            ui.tooltip(qx, btnY, qw, btnH, () -> List.of(
                    Component.translatable("gui.piranport.expedition_desk.no_harbor").withStyle(ChatFormatting.GOLD)));
        }
        if (pendingTeams > 0) {
            drawPendingPill(g, qx - 4, btnY, pendingTeams, firstPending);
        }
    }

    private void drawPendingPill(GuiGraphics g, int rightEdge, int py, int pendingTeams, int firstPending) {
        String txt = Component.translatable("gui.piranport.expedition_desk.pending_badge", pendingTeams).getString();
        int pw = font.width(txt) + 8;
        int px = rightEdge - pw;
        int btnH = NavalGuiTheme.HEADER_BTN_H;
        boolean hov = ui.hovered(px, py, pw, btnH);
        drawPill(g, px, py, pw, btnH, txt, hov ? 0xDD1A4435 : 0xCC123026, hov ? COLOR_GREEN : 0xFF4C8E64, COLOR_GREEN);
        if (firstPending >= 0) {
            ui.onClick(px, py, pw, btnH, true, true, () -> {
                selectTeam(firstPending);
                switchTab(ExpeditionDeskMenu.TAB_DISPATCH);
            });
        }
    }

    private void renderDispatchTab(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s) {
        // 左栏：齐宽海域分段筛选 + 单凹框 4 行原生 16×16 产出列表
        int lx = x + 10;
        int ly = y + 25;

        int sx = lx;
        for (int ch = 0; ch < CHAPTER_WIDTHS.length; ch++) {
            int sw = CHAPTER_WIDTHS[ch];
            int chapter = ch;
            boolean sel = selectedChapter == ch;
            boolean hov = ui.hovered(sx, ly + 4, sw, NavalGuiTheme.HEADER_BTN_H);
            g.fillGradient(sx, ly + 4, sx + sw, ly + 18,
                    sel ? NavalGuiTheme.TITLE_TOP : (hov ? 0xFF2D506A : ManufacturingGuiStyle.DISABLED_TOP),
                    sel ? NavalGuiTheme.TITLE_BOTTOM : (hov ? 0xFF1C3A52 : ManufacturingGuiStyle.DISABLED_BOTTOM));
            ManufacturingGuiStyle.outline(g, sx, ly + 4, sw, NavalGuiTheme.HEADER_BTN_H, sel ? NavalGuiTheme.ACCENT_CYAN : 0xFF335B74);
            String lbl = ch == 0 ? Component.translatable("gui.piranport.expedition_desk.chapter_all").getString() : CHAPTER_ROMAN[ch];
            int tc = sel ? NavalGuiTheme.TEXT_MAIN : (ch == 4 ? COLOR_ABYSS : NavalGuiTheme.TEXT_MUTED);
            drawCentered(g, lbl, sx + sw / 2, ly + 7, tc);
            ui.onClick(sx, ly + 4, sw, NavalGuiTheme.HEADER_BTN_H, true, true, () -> {
                selectedChapter = chapter;
                routeScroll = 0;
            });
            sx += sw;
        }
        ManufacturingGuiStyle.frame(g, lx, ly + 19, 182, 149);

        List<ExpeditionRouteDefinition> routes = filteredRoutes();
        int maxScroll = Math.max(0, routes.size() - VISIBLE_ROUTES);
        routeScroll = Math.clamp(routeScroll, 0, maxScroll);
        ui.onScroll(lx, ly + 20, 182, 146, dy -> {
            int max = Math.max(0, filteredRoutes().size() - VISIBLE_ROUTES);
            routeScroll = Math.clamp(routeScroll + (dy < 0 ? 1 : -1), 0, max);
        });

        TeamView tv = currentTeamView(s);
        ResourceLocation activeRouteId = tv != null ? tv.routeId() : null;
        boolean teamLocked = menu.isTeamLocked(selectedTeam);

        for (int i = 0; i < VISIBLE_ROUTES; i++) {
            int idx = routeScroll + i;
            if (idx >= routes.size()) break;
            ExpeditionRouteDefinition r = routes.get(idx);
            renderRouteCard(g, lx + 4, ly + 22 + i * ROUTE_CARD_STEP, 168, ROUTE_CARD_H, r,
                    r.id().equals(activeRouteId), !teamLocked, s);
        }

        // 右侧 4px 细滚动条
        int barX = x + SCROLL_X;
        int barY = y + SCROLL_Y;
        g.fill(barX, barY, barX + 4, barY + SCROLL_H, 0x80071622);
        if (maxScroll > 0) {
            int thumbH = Math.max(18, Math.round(SCROLL_H * (VISIBLE_ROUTES / (float) routes.size())));
            int thumbY = barY + Math.round((SCROLL_H - thumbH) * (routeScroll / (float) maxScroll));
            boolean barHov = draggingRouteScroll || ui.hovered(barX - 1, barY, 6, SCROLL_H);
            g.fill(barX + 1, thumbY, barX + 3, thumbY + thumbH, barHov ? 0xFFA5CFE9 : 0xFF6B9BB9);
        } else {
            g.fill(barX + 1, barY + 1, barX + 3, barY + SCROLL_H - 1, 0xFF284C64);
        }
        g.fill(x + 196, y + 26, x + 197, y + 193, NavalGuiTheme.DIVIDER);

        // 右上：6 编队战术页签 + 底部 2px 实时进度条
        for (int t = 0; t < ExpeditionDeskBlockEntity.TEAM_COUNT; t++) {
            renderTeamTab(g, x + 200 + t * 38, y + 25, t, s);
        }

        renderBriefingPanel(g, x + 200, y + 47, s, tv);
    }

    private void renderRouteCard(GuiGraphics g, int rx, int ry, int rw, int rh, ExpeditionRouteDefinition r,
                                 boolean selected, boolean canSelect, @Nullable ExpeditionDeskSyncPayload s) {
        boolean hov = ui.hovered(rx, ry, rw, rh);
        int top = selected ? 0xFF346284 : (hov ? NavalGuiTheme.BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP);
        int bot = selected ? 0xFF1C415E : (hov ? NavalGuiTheme.BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM);
        g.fillGradient(rx, ry, rx + rw, ry + rh, top, bot);
        g.fill(rx, ry, rx + rw, ry + 1, selected ? 0xFF79AED0 : 0xFF6B8CA3);
        g.fill(rx, ry, rx + 1, ry + rh, selected ? 0xFF5D92B6 : 0xFF587E98);
        if (selected) {
            ManufacturingGuiStyle.outline(g, rx, ry, rw, rh, NavalGuiTheme.ACCENT_CYAN);
            g.fill(rx + 1, ry + 1, rx + 3, ry + rh - 1, NavalGuiTheme.ACCENT_CYAN);
        } else if (hov) {
            ManufacturingGuiStyle.outline(g, rx, ry, rw, rh, 0xFF58A6C8);
        }

        drawRouteCodeLabel(g, rx + 4, ry + 4, r, selected);
        String dur = formatDuration(r.durationSeconds());
        int durW = font.width(dur);
        int rightBound = rx + rw - 4 - durW;
        g.drawString(font, dur, rightBound, ry + 4, selected ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

        int assignedTeam = findActiveTeamForRoute(r.id(), s);
        if (assignedTeam >= 0 && s != null) {
            TeamState st = stateOf(s.teams().get(assignedTeam));
            int tCol = stateColor(st);
            String tLbl = "#" + (assignedTeam + 1);
            int tw = font.width(tLbl) + 5;
            rightBound -= tw + 3;
            g.fill(rightBound, ry + 6, rightBound + 3, ry + 9, tCol);
            g.drawString(font, tLbl, rightBound + 4, ry + 4, tCol, false);
        }

        int titleX = rx + 28;
        String title = Component.translatable(r.titleKey()).getString();
        int titleCol = r.requireAbyssalWill() ? COLOR_ABYSS : NavalGuiTheme.TEXT_MAIN;
        g.drawString(font, shorten(title, Math.max(20, rightBound - titleX - 3)), titleX, ry + 4, titleCol, false);

        String cost = formatRouteCost(r);
        int costW = font.width(cost);
        int costX = rx + rw - 4 - costW;
        boolean lowRes = s != null && (s.fuelMb() < r.fuelCostMb() || s.totalAmmoPoints() < r.ammoPointsCost());
        g.drawString(font, cost, costX, ry + 21, lowRes ? COLOR_RED : COLOR_GOLD, false);

        List<ItemStack> previews = routePreviewIcons(r);
        int iconX = rx + 4;
        for (ItemStack icon : previews) {
            if (iconX + 16 > costX - 3) break;
            g.renderFakeItem(icon, iconX, ry + 16);
            iconX += 17;
        }

        ui.onClick(rx, ry, rw, rh, canSelect, false,
                () -> ExpeditionNetworking.sendAction(menu.containerId, Action.SELECT_ROUTE, selectedTeam, 0, r.id()));
        ui.tooltip(rx, ry, rw, rh, () -> buildRouteTooltip(r, s));
    }

    private int findActiveTeamForRoute(ResourceLocation routeId, @Nullable ExpeditionDeskSyncPayload s) {
        if (s == null) return -1;
        int fallback = -1;
        for (int i = 0; i < s.teams().size(); i++) {
            TeamView tv = s.teams().get(i);
            if (!routeId.equals(tv.routeId())) continue;
            TeamState st = stateOf(tv);
            if (st == TeamState.PENDING_CLAIM) return i;
            if ((st == TeamState.RUNNING || st == TeamState.PAUSED) && fallback < 0) fallback = i;
        }
        return fallback;
    }

    private void renderTeamTab(GuiGraphics g, int bx, int by, int teamIdx, @Nullable ExpeditionDeskSyncPayload s) {
        int bw = 36;
        int bh = 19;
        boolean sel = teamIdx == selectedTeam;
        boolean hov = ui.hovered(bx, by, bw, bh);
        g.fillGradient(bx, by, bx + bw, by + bh,
                sel ? NavalGuiTheme.TITLE_TOP : (hov ? NavalGuiTheme.BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP),
                sel ? NavalGuiTheme.TITLE_BOTTOM : (hov ? NavalGuiTheme.BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM));
        g.fill(bx + 1, by + 1, bx + bw - 1, by + 2, sel ? 0xFF56B4E6 : 0xFF658BA5);
        ManufacturingGuiStyle.outline(g, bx, by, bw, bh, sel ? NavalGuiTheme.ACCENT_CYAN : ManufacturingGuiStyle.EDGE);

        TeamView tv = (s != null && teamIdx < s.teams().size()) ? s.teams().get(teamIdx) : null;
        TeamState st = tv != null ? stateOf(tv) : TeamState.IDLE;
        int dot = stateColor(st);
        drawCentered(g, "#" + (teamIdx + 1), bx + bw / 2 - (dot != 0 ? 2 : 0), by + 5,
                sel ? NavalGuiTheme.TEXT_MAIN : 0xFFD0DFEB);
        if (dot != 0) {
            g.fill(bx + bw - 6, by + 3, bx + bw - 3, by + 6, dot);
        }
        float prog = teamProgress(tv, st);
        if (prog > 0.0F && dot != 0) {
            g.fill(bx + 2, by + bh - 3, bx + bw - 2, by + bh - 1, 0xFF0B1F30);
            int pw = Math.max(1, Math.round((bw - 4) * prog));
            g.fill(bx + 2, by + bh - 3, bx + 2 + pw, by + bh - 1, dot);
        }

        ui.onClick(bx, by, bw, bh, true, true, () -> selectTeam(teamIdx));
        if (tv != null) {
            TeamView snap = tv;
            ui.tooltip(bx, by, bw, bh, () -> buildTeamTooltip(teamIdx, snap, st));
        }
    }

    private void renderBriefingPanel(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s, @Nullable TeamView tv) {
        int w = 226;

        TeamState state = tv != null ? stateOf(tv) : TeamState.IDLE;
        ExpeditionRouteDefinition route = tv != null ? ExpeditionCatalog.find(tv.routeId()).orElse(null) : null;
        boolean locked = menu.isTeamLocked(selectedTeam);

        // 1. 无四边框半透明微海图航迹进度头（刻度竖线严格裁剪在下层航迹带内）
        int hx = x;
        int hy = y + 1;
        int hw = w;
        g.fill(hx, hy, hx + hw, hy + 15, 0x9E0A2033);
        g.fill(hx, hy + 15, hx + hw, hy + 26, 0xAD081A2A);
        for (int gx = hx + 14; gx < hx + hw - 4; gx += 18) {
            g.fill(gx, hy + 16, gx + 1, hy + 26, 0x45396E8F);
        }
        g.fill(hx, hy + 26, hx + hw, hy + 27, SUB_DIVIDER);

        List<ExpeditionMemberSnapshot> members = new ArrayList<>(ExpeditionDeskBlockEntity.CORES_PER_TEAM);
        boolean hasCorruptCore = collectTeamMembers(selectedTeam, members);
        boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
        RejectReason reqReason = (route == null || hasCorruptCore)
                ? RejectReason.EMPTY_FLEET
                : ExpeditionRequirementMath.check(route, members, true);
        boolean missingAbyssHint = route != null && route.requireAbyssalWill() && !creative;

        if (route != null && tv != null) {
            drawRouteCodeLabel(g, hx + 4, hy + 4, route, true);
            String stTxt = switch (state) {
                case IDLE -> Component.translatable("gui.piranport.expedition_desk.eta_short",
                        formatDuration((tv.durationTicks() + 19) / 20)).getString();
                case RUNNING -> Component.translatable("gui.piranport.expedition_desk.remaining_short",
                        formatDuration(tv.remainingSeconds())).getString();
                case PENDING_CLAIM -> Component.translatable("gui.piranport.expedition_desk.pending_short",
                        tv.pendingCount()).getString();
                case PAUSED -> Component.translatable("gui.piranport.expedition_desk.paused_short").getString();
            };
            int stCol = state == TeamState.IDLE
                    ? (reqReason == RejectReason.OK ? COLOR_CYAN : COLOR_AMBER)
                    : stateColor(state);
            int stW = font.width(stTxt);
            g.drawString(font, stTxt, hx + hw - 4 - stW, hy + 4, stCol, false);
            String rTitle = Component.translatable(route.titleKey()).getString();
            g.drawString(font, shorten(rTitle, Math.max(20, hw - stW - 34)), hx + 28, hy + 4,
                    route.requireAbyssalWill() ? COLOR_ABYSS : NavalGuiTheme.TEXT_MAIN, route.requireAbyssalWill());
        }
        drawRouteTrack(g, hx + 12, hx + hw - 12, hy + 21, state, teamProgress(tv, state), route != null && route.requireAbyssalWill());

        // 2. 4 格裸放标准核心槽（推荐舰种用金色槽边与右上角星标提示）+ 协同四项读数
        int cy = y + 33;
        int baseSlot = selectedTeam * ExpeditionDeskBlockEntity.CORES_PER_TEAM;
        for (int i = 0; i < ExpeditionDeskBlockEntity.CORES_PER_TEAM; i++) {
            int cx = x + 6 + i * ExpeditionDeskMenu.CORE_STEP_X;
            int cw = 29;
            ItemStack core = menu.getSlot(baseSlot + i).getItem();
            ExpeditionMemberSnapshot snap = core.isEmpty() ? null : ExpeditionDeskBlockEntity.snapshotCore(core);
            boolean bonus = snap != null && route != null && route.bonusShipTypes().contains(snap.shipType());
            int slotX = cx + 5;
            int slotY = cy + 4;
            if (core.isEmpty() && locked) {
                ManufacturingGuiStyle.unavailableSlot(g, slotX, slotY);
            } else {
                ManufacturingGuiStyle.slot(g, slotX, slotY);
                if (core.isEmpty()) {
                    g.fill(slotX + 8, slotY + 6, slotX + 10, slotY + 12, 0x556D95B0);
                    g.fill(slotX + 6, slotY + 8, slotX + 12, slotY + 10, 0x556D95B0);
                }
            }
            if (bonus) {
                ManufacturingGuiStyle.outline(g, slotX, slotY, 18, 18, COLOR_GOLD_EDGE);
                g.fill(slotX + 16, slotY - 1, slotX + 17, slotY + 2, COLOR_GOLD);
                g.fill(slotX + 15, slotY, slotX + 18, slotY + 1, COLOR_GOLD);
            }
            String sub = snap != null ? Component.translatable(snap.shipType().translationKey()).getString()
                    : Component.translatable(locked ? "gui.piranport.expedition_desk.slot_locked" : "gui.piranport.expedition_desk.slot_empty").getString();
            int subCol = bonus ? COLOR_GOLD : ((snap == null || locked) ? COLOR_DIM : NavalGuiTheme.TEXT_MUTED);
            drawCentered(g, shorten(sub, cw - 2), slotX + 9, cy + 25, subCol);
        }

        g.fill(x + 136, cy + 2, x + 137, cy + 34, SUB_DIVIDER);
        int rx = x + 141;
        int rEdge = x + w - 2;
        if (tv != null) {
            long great = Math.round(tv.greatSuccessChance() * 100.0);
            long sonar = Math.round(tv.sonarBonus() * 100.0);
            long radar = Math.round(tv.radarBonus() * 100.0);
            long prop = Math.round(tv.propulsionReduction() * 100.0);
            drawStatLine(g, rx, rEdge, cy, "gui.piranport.expedition_desk.stat_great", great + "%",
                    NavalGuiTheme.TEXT_MUTED, great > 15 ? COLOR_GOLD : NavalGuiTheme.TEXT_MAIN);
            drawStatLine(g, rx, rEdge, cy + 9, "gui.piranport.expedition_desk.stat_sonar", "+" + sonar + "%",
                    COLOR_DIM, sonar > 0 ? COLOR_CYAN : 0xFF6B889E);
            drawStatLine(g, rx, rEdge, cy + 18, "gui.piranport.expedition_desk.stat_radar", "+" + radar + "%",
                    COLOR_DIM, radar > 0 ? COLOR_CYAN : 0xFF6B889E);
            drawStatLine(g, rx, rEdge, cy + 27, "gui.piranport.expedition_desk.stat_prop", "-" + prop + "%",
                    COLOR_DIM, prop > 0 ? COLOR_GREEN : 0xFF6B889E);
            ExpeditionRouteDefinition tooltipRoute = route;
            TeamView snapTv = tv;
            ui.tooltip(rx - 2, cy, rEdge - rx + 4, 36, () -> buildSynergyTooltip(snapTv, tooltipRoute));
        }

        // 3. 去框化门槛实时校验行（像素 5×5 对勾/叉号 + 彩色文字）
        int reqY = y + 74;
        String reqHead = Component.translatable("gui.piranport.expedition_desk.req_label").getString();
        g.drawString(font, reqHead, x + 2, reqY + 3, COLOR_DIM, false);
        List<ReqChip> chips = route != null
                ? buildRequirementChips(route, members, hasCorruptCore, missingAbyssHint)
                : List.of();
        int chipX = x + 6 + font.width(reqHead);
        int chipMaxX = x + w - 2;
        for (int i = 0; i < chips.size(); i++) {
            ReqChip chip = chips.get(i);
            int cw = font.width(chip.label()) + (chip.ok() != null ? 8 : 6);
            int remaining = chips.size() - i - 1;
            int reserve = remaining > 0 ? 18 : 0;
            if (chipX + cw > chipMaxX - reserve) {
                boolean anyFail = false;
                for (int j = i; j < chips.size(); j++) {
                    if (Boolean.FALSE.equals(chips.get(j).ok())) anyFail = true;
                }
                String more = "+" + (chips.size() - i);
                g.drawString(font, more, chipX, reqY + 3, anyFail ? COLOR_RED : NavalGuiTheme.TEXT_MUTED, false);
                break;
            }
            drawReqItem(g, chipX, reqY + 1, chip);
            chipX += cw + 6;
        }
        if (!chips.isEmpty()) {
            ui.tooltip(x + 2, reqY, w - 4, 15, () -> chips.stream().map(ReqChip::tooltip).toList());
        }

        // 4. 轻质半透明 16×16 产物预览行（上下弱细线，无四边闭合框）
        int dy = y + 92;
        g.fill(x, dy, x + w, dy + 22, 0x480A1D2D);
        g.fill(x, dy, x + w, dy + 1, SUB_DIVIDER);
        g.fill(x, dy + 21, x + w, dy + 22, SUB_DIVIDER);
        if (route != null) {
            renderDropTray(g, x, dy, w, route, s);
        }

        // 5. 操作按钮
        if (tv != null) {
            int ay = y + 120;
            Component mainLabel = switch (state) {
                case IDLE -> Component.translatable("gui.piranport.expedition_desk.btn_launch");
                case PENDING_CLAIM -> Component.translatable("gui.piranport.expedition_desk.btn_claim");
                case RUNNING, PAUSED -> Component.translatable("gui.piranport.expedition_desk.btn_recall");
            };
            Action act = switch (state) {
                case IDLE -> Action.LAUNCH;
                case PENDING_CLAIM -> Action.CLAIM;
                case RUNNING, PAUSED -> Action.RECALL;
            };
            List<Component> blockers = state == TeamState.IDLE
                    ? collectLaunchBlockers(s, route, hasCorruptCore, reqReason)
                    : List.of();
            boolean mainEnabled = state != TeamState.IDLE || blockers.isEmpty();
            boolean warn = state == TeamState.RUNNING || state == TeamState.PAUSED;
            ResourceLocation routeId = tv.routeId();
            long nowMs = net.minecraft.Util.getMillis();
            if (warn && mainEnabled && recallConfirm.isArmed(selectedTeam, nowMs)) {
                String cLbl = Component.translatable("gui.piranport.ui.confirm_recall", recallConfirm.secondsLeft(nowMs)).getString();
                ui.confirmButton(x + 6, ay, 134, 20, cLbl, NavalGuiTheme.FONT_BODY, () -> {
                    recallConfirm.clear();
                    ExpeditionNetworking.sendAction(menu.containerId, act, selectedTeam, 0, routeId);
                });
            } else {
                drawActionButton(g, x + 6, ay, 134, 20, mainLabel.getString(), mainEnabled, !warn, warn, true);
                ui.onClick(x + 6, ay, 134, 20, mainEnabled, true, () -> {
                    if (warn) {
                        recallConfirm.arm(selectedTeam, nowMs);
                    } else {
                        recallConfirm.clear();
                        ExpeditionNetworking.sendAction(menu.containerId, act, selectedTeam, 0, routeId);
                    }
                });
            }
            if (state == TeamState.IDLE && !blockers.isEmpty()) {
                ui.tooltip(x + 6, ay, 134, 20, () -> blockers);
            } else if (warn) {
                ui.tooltip(x + 6, ay, 134, 20, () -> List.of(
                        Component.translatable("gui.piranport.expedition_desk.recall_hint").withStyle(ChatFormatting.RED)));
            } else if (state == TeamState.PENDING_CLAIM && (tv.pendingCount() > 0 || tv.pendingCrudeMb() > 0)) {
                int pItems = tv.pendingCount();
                int pCrude = tv.pendingCrudeMb();
                ui.tooltip(x + 6, ay, 134, 20, () -> List.of(
                        Component.translatable("gui.piranport.expedition_desk.pending_detail", pItems, pCrude)
                                .withStyle(ChatFormatting.GREEN)));
            }

            String repTxt = Component.translatable(tv.autoRepeat()
                    ? "gui.piranport.expedition_desk.btn_repeat_on"
                    : "gui.piranport.expedition_desk.btn_repeat_off").getString();
            drawActionButton(g, x + 146, ay, 74, 20, "", true, tv.autoRepeat(), false, false);
            drawBitmap(g, x + 151, ay + 6, ICON_LOOP, tv.autoRepeat() ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED, 0);
            drawCentered(g, shorten(repTxt, 56), x + 189, ay + 6, NavalGuiTheme.TEXT_MAIN);
            ui.onClick(x + 146, ay, 74, 20, true, true,
                    () -> ExpeditionNetworking.sendAction(menu.containerId, Action.TOGGLE_REPEAT, selectedTeam, 0, routeId));
        }
    }

    private void renderDropTray(GuiGraphics g, int tx, int ty, int tw, ExpeditionRouteDefinition r,
                                @Nullable ExpeditionDeskSyncPayload s) {
        String cost = formatRouteCost(r);
        int costW = font.width(cost);
        int limitX = tx + tw - 5 - costW;
        boolean lowRes = s != null && (s.fuelMb() < r.fuelCostMb() || s.totalAmmoPoints() < r.ammoPointsCost());
        g.drawString(font, cost, limitX + 1, ty + 7, lowRes ? COLOR_RED : COLOR_GOLD, false);

        int cx = tx + 4;
        String baseLbl = Component.translatable("gui.piranport.expedition_desk.drop_guaranteed").getString();
        g.drawString(font, baseLbl, cx, ty + 7, COLOR_DIM, false);
        cx += font.width(baseLbl) + 2;

        boolean clipped = false;
        if (r.guaranteedCrudeOilMb() > 0 && cx + 16 <= limitX - 4) {
            g.renderFakeItem(new ItemStack(ModItems.CRUDE_OIL_BUCKET.get()), cx, ty + 3);
            cx += 17;
            String oilShort = formatBucketsCompact(r.guaranteedCrudeOilMb());
            int ow = font.width(oilShort);
            if (cx + ow <= limitX - 4 && r.guaranteedItems().size() <= 2) {
                g.drawString(font, oilShort, cx, ty + 7, NavalGuiTheme.TEXT_MUTED, false);
                cx += ow + 3;
            }
        }
        for (ItemDrop d : r.guaranteedItems()) {
            if (cx + 16 > limitX - 8) { clipped = true; break; }
            g.renderFakeItem(itemStackOf(d.itemId()), cx, ty + 3);
            cx += 17;
        }
        if (!clipped && (!r.bonusDrops().isEmpty() || r.foreignRawOre() != null) && cx + 32 <= limitX - 4) {
            g.fill(cx + 1, ty + 4, cx + 2, ty + 18, SUB_DIVIDER);
            cx += 5;
            String bonusLbl = Component.translatable("gui.piranport.expedition_desk.drop_bonus").getString();
            g.drawString(font, bonusLbl, cx, ty + 7, COLOR_DIM, false);
            cx += font.width(bonusLbl) + 2;
            if (r.foreignRawOre() != null && cx + 16 <= limitX - 8) {
                g.renderFakeItem(new ItemStack(Items.RAW_GOLD), cx, ty + 3);
                cx += 17;
            }
            for (ChanceDrop cd : r.bonusDrops()) {
                if (cx + 16 > limitX - 8) { clipped = true; break; }
                g.renderFakeItem(chanceDropIcon(cd), cx, ty + 3);
                cx += 17;
            }
        }
        if (clipped) {
            g.drawString(font, "…", Math.min(cx, limitX - 7), ty + 7, COLOR_DIM, false);
        }
        ui.tooltip(tx, ty, tw, 22, () -> buildRouteTooltip(r, s));
    }

    private void renderSupplyTab(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s,
                                 int pendingTeams, int firstPending, int outputUsed) {
        int fuel = s != null ? s.fuelMb() : 0;
        int crude = s != null ? s.crudeMb() : 0;
        int watermark = s != null ? s.fuelWatermarkMb() : ExpeditionDeskBlockEntity.DEFAULT_WATERMARK;

        int lx = x + 10;
        int ly = y + 25;
        int lw = 182;
        g.drawString(font, Component.translatable("gui.piranport.expedition_desk.tanks_title"), lx + 2, ly + 6, NavalGuiTheme.TEXT_MAIN, false);
        String hint = Component.translatable("gui.piranport.expedition_desk.tanks_hint").getString();
        g.drawString(font, hint, lx + lw - 2 - font.width(hint), ly + 6, COLOR_DIM, false);
        g.fill(lx, ly + 18, lx + lw, ly + 19, SUB_DIVIDER);

        drawCentered(g, Component.translatable("gui.piranport.expedition_desk.fuel_label").getString(), lx + 52, ly + 24, COLOR_GOLD);
        drawVerticalTank(g, lx + 34, ly + 36, 36, 98, fuel, ExpeditionDeskBlockEntity.FUEL_CAPACITY,
                0xFFE4B949, 0xFF9A681B, 0xFFF6DA80, 0xFFECC763, watermark);
        drawCentered(g, formatBucketsCompact(fuel) + "/" + formatBucketsCompact(ExpeditionDeskBlockEntity.FUEL_CAPACITY),
                lx + 52, ly + 137, COLOR_GOLD);
        ui.tooltip(lx + 34, ly + 36, 36, 98, () -> buildFuelTankTooltip(fuel, watermark));

        drawCentered(g, Component.translatable("gui.piranport.expedition_desk.crude_label").getString(), lx + 130, ly + 24, 0xFFC0CFE0);
        drawVerticalTank(g, lx + 112, ly + 36, 36, 98, crude, ExpeditionDeskBlockEntity.CRUDE_CAPACITY,
                0xFF4C576C, 0xFF1F2531, 0xFF7283A0, 0xFF5C6982, -1);
        drawCentered(g, formatBucketsCompact(crude) + "/" + formatBucketsCompact(ExpeditionDeskBlockEntity.CRUDE_CAPACITY),
                lx + 130, ly + 137, NavalGuiTheme.TEXT_MUTED);
        ui.tooltip(lx + 112, ly + 36, 36, 98, () -> buildCrudeTankTooltip(crude));

        int sy = ly + 147;
        ui.button(lx + 5, sy, 24, 16, Component.literal("-5k"), s != null && watermark > 0, false,
                () -> sendWatermark(Math.max(0, watermark - 5000)));
        ui.button(lx + 31, sy, 24, 16, Component.literal("-1k"), s != null && watermark > 0, false,
                () -> sendWatermark(Math.max(0, watermark - 1000)));
        g.fill(lx + 57, sy, lx + 125, sy + 16, 0x9E0A1D2D);
        ManufacturingGuiStyle.outline(g, lx + 57, sy, 68, 16, SUB_DIVIDER);
        drawCentered(g, watermark + "mB", lx + 91, sy + 4, COLOR_CYAN);
        ui.tooltip(lx + 57, sy, 68, 16, () -> List.of(
                Component.translatable("gui.piranport.expedition_desk.watermark", watermark).withStyle(ChatFormatting.AQUA)));
        ui.button(lx + 127, sy, 24, 16, Component.literal("+1k"), s != null && watermark < ExpeditionDeskBlockEntity.FUEL_CAPACITY, false,
                () -> sendWatermark(Math.min(ExpeditionDeskBlockEntity.FUEL_CAPACITY, watermark + 1000)));
        ui.button(lx + 153, sy, 24, 16, Component.literal("+5k"), s != null && watermark < ExpeditionDeskBlockEntity.FUEL_CAPACITY, false,
                () -> sendWatermark(Math.min(ExpeditionDeskBlockEntity.FUEL_CAPACITY, watermark + 5000)));

        // 中缝竖分割线与右上 3×6 裸放输出仓（与下方底栏保持同一通透层级）
        g.fill(x + 196, y + 26, x + 197, y + 193, NavalGuiTheme.DIVIDER);
        int rx = x + 200;
        int ry = y + 25;
        int rw = 226;
        g.drawString(font, Component.translatable("gui.piranport.expedition_desk.output_title",
                outputUsed, ExpeditionDeskBlockEntity.OUTPUT_SLOTS), rx + 2, ry + 6, NavalGuiTheme.TEXT_MAIN, false);
        if (pendingTeams > 0) {
            drawPendingPill(g, rx + rw - 2, ry + 5, pendingTeams, firstPending);
        }
        g.fill(rx, ry + 18, rx + rw, ry + 19, SUB_DIVIDER);

        int ox = x + ExpeditionDeskMenu.OUT_X - 1;
        int oy = y + ExpeditionDeskMenu.OUT_Y - 1;
        UiFrame.drawSlotGrid(g, ox, oy, 6, 3, 18, 18);

        int nx = rx + 6;
        int ny = ry + 122;
        int nw = rw - 12;
        g.fill(nx, ny + 1, nx + nw, ny + 2, SUB_DIVIDER);
        if (pendingTeams > 0 && s != null) {
            int totalItems = 0;
            int totalCrude = 0;
            for (TeamView tv : s.teams()) {
                if (stateOf(tv) == TeamState.PENDING_CLAIM) {
                    totalItems += tv.pendingCount();
                    totalCrude += tv.pendingCrudeMb();
                }
            }
            g.fill(nx + 7, ny + 9, nx + 11, ny + 13, COLOR_GREEN);
            String pLine = Component.translatable("gui.piranport.expedition_desk.output_pending_line",
                    pendingTeams, totalItems, totalCrude).getString();
            g.drawString(font, shorten(pLine, nw - 22), nx + 15, ny + 7, COLOR_GREEN, false);
        } else {
            g.fill(nx + 7, ny + 9, nx + 11, ny + 13, COLOR_CYAN);
            String okLine = Component.translatable("gui.piranport.expedition_desk.output_clear_line").getString();
            g.drawString(font, shorten(okLine, nw - 22), nx + 15, ny + 7, NavalGuiTheme.TEXT_MUTED, false);
        }
        String subLine = Component.translatable("gui.piranport.expedition_desk.output_hint").getString();
        g.drawString(font, shorten(subLine, nw - 22), nx + 15, ny + 20, COLOR_DIM, false);
    }

    private void renderSharedBottom(GuiGraphics g, int x, int y, int mx, int my,
                                    @Nullable ExpeditionDeskSyncPayload s, boolean showMiniFuel) {
        g.fill(x + 10, y + 199, x + WIN_W - 10, y + 200, NavalGuiTheme.DIVIDER);
        g.fill(x + 172, y + 204, x + 173, y + 280, NavalGuiTheme.DIVIDER);

        int fuel = s != null ? s.fuelMb() : 0;
        int watermark = s != null ? s.fuelWatermarkMb() : ExpeditionDeskBlockEntity.DEFAULT_WATERMARK;
        if (showMiniFuel) {
            drawCentered(g, Component.translatable("gui.piranport.expedition_desk.fuel_label").getString(),
                    x + 29, y + 203, COLOR_GOLD);
            drawVerticalTank(g, x + 20, y + 213, 18, 55, fuel, ExpeditionDeskBlockEntity.FUEL_CAPACITY,
                    0xFFE4B949, 0xFF9A681B, 0xFFF6DA80, 0xFFECC763, watermark);
            drawCentered(g, formatBucketsCompact(fuel), x + 29, y + 271, COLOR_GOLD);
            ui.tooltip(x + 20, y + 213, 18, 55, () -> buildFuelTankTooltip(fuel, watermark));
        } else {
            g.fill(x + 30, y + 202, x + 31, y + 256, 0x554D8BAE);
            for (int d = 0; d < 4; d++) {
                g.fill(x + 30 - d, y + 205 + d, x + 31 + d, y + 206 + d, 0x8856B4E6);
            }
            drawCentered(g, Component.translatable("gui.piranport.expedition_desk.fuel_label").getString(),
                    x + 30, y + 259, COLOR_DIM);
            drawCentered(g, Component.translatable("gui.piranport.expedition_desk.fuel_above").getString(),
                    x + 30, y + 269, COLOR_DIM);
        }

        int ax = x + ExpeditionDeskMenu.AMMO_X - 1;
        int ay = y + ExpeditionDeskMenu.AMMO_Y - 1;
        g.drawString(font, Component.translatable("gui.piranport.expedition_desk.ammo_label"), ax, y + 210, NavalGuiTheme.TEXT_MUTED, false);
        UiFrame.drawSlotGrid(g, ax, ay, 2, 2, 18, 18);

        int totalAmmo = s != null ? s.totalAmmoPoints() : 0;
        int residualAmmo = s != null ? s.residualAmmoPoints() : 0;
        int rx = x + 95;
        int maxW = 73;
        g.drawString(font, shorten(Component.translatable("gui.piranport.expedition_desk.ammo_total_short", totalAmmo).getString(), maxW),
                rx, y + 223, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font, shorten(Component.translatable("gui.piranport.expedition_desk.ammo_residual_short", residualAmmo).getString(), maxW),
                rx, y + 236, NavalGuiTheme.TEXT_MUTED, false);
        String dockHint = Component.translatable(showMiniFuel
                ? "gui.piranport.expedition_desk.dock_fuel_hint"
                : "gui.piranport.expedition_desk.dock_sync_hint").getString();
        g.drawString(font, shorten(dockHint, maxW), rx, y + 250, COLOR_DIM, false);

        if (!menu.cargoBridge().cargoViewActive()) {
            UiFrame.drawPlayerInventorySlots(g, x + ExpeditionDeskMenu.INV_X - 1,
                    y + ExpeditionDeskMenu.INV_Y - 1, y + ExpeditionDeskMenu.HOTBAR_Y - 1);
        }
        cargoPanel.render(g, font, x, y, mx, my, menu, Component.empty(), false);
    }

    private void renderRoutingTab(GuiGraphics g, int x, int y, @Nullable ExpeditionDeskSyncPayload s) {
        int px = x + 10;
        int py = y + 25;
        int pw = 416;

        boolean online = s != null && s.harborOnline();
        List<NodeSummary> nodes = s != null ? s.nodes() : List.of();
        int okCnt = 0;
        int offCnt = 0;
        int oorCnt = 0;
        for (NodeSummary n : nodes) {
            if (n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE) offCnt++;
            else if (n.status() == HarborOverlaySyncPayload.STATUS_OOR) oorCnt++;
            else okCnt++;
        }
        g.fill(px + 9, py + 9, px + 13, py + 13, online ? COLOR_GREEN : COLOR_AMBER);
        int curX = px + 17;
        String headTxt = (online
                ? Component.translatable("gui.piranport.expedition_desk.nodes_online", okCnt)
                : Component.translatable("gui.piranport.expedition_desk.no_harbor_short")).getString();
        g.drawString(font, headTxt, curX, py + 7, online ? NavalGuiTheme.TEXT_MAIN : COLOR_AMBER, false);
        curX += font.width(headTxt);
        if (online && (offCnt > 0 || oorCnt > 0)) {
            StringBuilder extra = new StringBuilder();
            if (offCnt > 0) extra.append(" · ").append(Component.translatable("gui.piranport.expedition_desk.nodes_offline", offCnt).getString());
            if (oorCnt > 0) extra.append(" · ").append(Component.translatable("gui.piranport.expedition_desk.nodes_oor", oorCnt).getString());
            g.drawString(font, extra.toString(), curX, py + 7, NavalGuiTheme.TEXT_MUTED, false);
        }
        String usage = Component.translatable("gui.piranport.expedition_desk.routing_hint").getString();
        g.drawString(font, usage, px + pw - 9 - font.width(usage), py + 7, COLOR_DIM, false);
        g.fill(px + 2, py + 21, px + pw - 2, py + 22, SUB_DIVIDER);

        for (int i = 0; i < ROUTABLE_CATEGORIES.size(); i++) {
            RouteCategory cat = ROUTABLE_CATEGORIES.get(i);
            int cx = px + 8 + (i % 2) * 205;
            int cy = py + 27 + (i / 2) * 55;
            renderRoutingCard(g, cx, cy, 195, 51, cat, s != null ? s.routeTarget(cat) : 0, nodes, online);
        }
    }

    private void renderRoutingCard(GuiGraphics g, int cx, int cy, int cw, int ch, RouteCategory cat,
                                   int targetId, List<NodeSummary> nodes, boolean online) {
        boolean fluid = cat.isFluid();
        g.fill(cx, cy, cx + cw, cy + ch, 0x820D2436);
        g.fill(cx, cy, cx + 2, cy + ch, fluid ? COLOR_GOLD : COLOR_CYAN);

        String kindTxt = Component.translatable(fluid
                ? "gui.piranport.expedition_desk.kind_fluid"
                : "gui.piranport.expedition_desk.kind_item").getString();
        int kw = font.width(kindTxt);
        g.drawString(font, kindTxt, cx + 7, cy + 5, fluid ? COLOR_GOLD : COLOR_CYAN, false);

        NodeSummary node = findNode(targetId, nodes);
        boolean isOffline = node != null && node.status() == HarborOverlaySyncPayload.STATUS_OFFLINE;
        boolean isOor = node != null && node.status() == HarborOverlaySyncPayload.STATUS_OOR;
        boolean bound = targetId > 0;
        String stTxt = Component.translatable(!bound ? "gui.piranport.expedition_desk.node_state_default"
                : (isOffline ? "gui.piranport.expedition_desk.node_state_offline"
                : (isOor ? "gui.piranport.expedition_desk.node_state_oor"
                : (node != null ? "gui.piranport.expedition_desk.node_state_online"
                : "gui.piranport.expedition_desk.node_state_missing")))).getString();
        int stCol = !bound ? COLOR_DIM : (isOffline ? COLOR_AMBER : ((isOor || node == null) ? COLOR_RED : COLOR_GREEN));
        int stW = font.width(stTxt);
        g.drawString(font, stTxt, cx + cw - 14 - stW, cy + 5, stCol, false);
        g.fill(cx + cw - 11, cy + 7, cx + cw - 7, cy + 11, stCol);

        int nameX = cx + 11 + kw;
        String catName = Component.translatable(cat.translationKey()).getString();
        g.drawString(font, shorten(catName, Math.max(24, cx + cw - 17 - stW - nameX)), nameX, cy + 5, NavalGuiTheme.TEXT_MAIN, false);

        int bx = cx + 7;
        int by = cy + 18;
        int bw = cw - 14;
        int bh = 18;
        boolean hov = online && ui.hovered(bx, by, bw, bh);
        boolean accent = bound && node != null && !isOffline && !isOor;
        int top = !online ? ManufacturingGuiStyle.DISABLED_TOP
                : (accent ? (hov ? 0xFF3594CC : NavalGuiTheme.TITLE_TOP) : (hov ? NavalGuiTheme.BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP));
        int bot = !online ? ManufacturingGuiStyle.DISABLED_BOTTOM
                : (accent ? (hov ? 0xFF1D6296 : NavalGuiTheme.TITLE_BOTTOM) : (hov ? NavalGuiTheme.BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM));
        int border = !online ? 0xFF2A465C
                : (isOffline ? COLOR_AMBER : ((isOor || (bound && node == null)) ? COLOR_RED
                : ((accent || hov) ? NavalGuiTheme.ACCENT_CYAN : ManufacturingGuiStyle.EDGE)));
        int textCol = !online ? 0xFF6F879A
                : (isOffline ? COLOR_AMBER : ((isOor || (bound && node == null)) ? COLOR_RED
                : (bound ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED)));
        String btnTxt = !bound
                ? Component.translatable(cat == RouteCategory.CRUDE_OIL
                        ? "gui.piranport.expedition_desk.route_auto_oil"
                        : "gui.piranport.expedition_desk.route_none").getString()
                : (node != null ? "#" + node.nodeId() + " " + node.label() : "#" + targetId);

        ui.buttonMask(bx, by, bw, bh, Component.empty(), online, accent, UiHitRecorder.BUTTON_LEFT_RIGHT, false, button -> {
            int next = button == 1 ? 0 : HarborRoutingUi.nextCompatibleNodeId(cat, targetId, nodes);
            ExpeditionNetworking.sendAction(menu.containerId, Action.SET_ROUTE_TARGET, cat.ordinal(), next, null);
        });
        g.fillGradient(bx, by, bx + bw, by + bh, top, bot);
        ManufacturingGuiStyle.outline(g, bx, by, bw, bh, border);
        if (online) g.fill(bx + 1, by + 1, bx + bw - 1, by + 2, accent ? 0xFF56B4E6 : 0xFF658BA5);
        drawCentered(g, shorten(btnTxt, bw - 8), bx + bw / 2, by + 5, textCol);

        // 底行：接入仓储方块坐标与本机直线距离
        if (node != null) {
            String coord = "X" + node.pos().getX() + " Y" + node.pos().getY() + " Z" + node.pos().getZ();
            String dist = Math.round(Math.sqrt(menu.pos().distSqr(node.pos()))) + "m";
            int distW = font.width(dist);
            int coordCol = (isOffline || isOor) ? stCol : 0xFF8EB7D1;
            int distCol = isOor ? COLOR_RED : (isOffline ? COLOR_AMBER : 0xFF729AB5);
            g.drawString(font, shorten(coord, cw - 20 - distW), cx + 8, cy + 39, coordCol, false);
            g.drawString(font, dist, cx + cw - 8 - distW, cy + 39, distCol, false);
        } else {
            String fallback = Component.translatable(!bound
                    ? (cat == RouteCategory.CRUDE_OIL
                            ? "gui.piranport.expedition_desk.coord_auto_refinery"
                            : "gui.piranport.expedition_desk.coord_local_output")
                    : "gui.piranport.expedition_desk.coord_missing").getString();
            g.drawString(font, shorten(fallback, cw - 16), cx + 8, cy + 39, bound ? COLOR_RED : COLOR_DIM, false);
        }

        if (node != null) {
            NodeSummary snap = node;
            String stateCopy = stTxt;
            ui.tooltip(cx, cy, cw, ch, () -> {
                String nKind = Component.translatable(
                        snap.kindOrdinal() == NodeKind.FLUID.ordinal() ? "gui.piranport.expedition_desk.kind_fluid"
                                : (snap.kindOrdinal() == NodeKind.BOTH.ordinal() ? "gui.piranport.expedition_desk.kind_both"
                                : "gui.piranport.expedition_desk.kind_item")).getString();
                long dist = Math.round(Math.sqrt(menu.pos().distSqr(snap.pos())));
                return List.of(
                        Component.literal("#" + snap.nodeId() + " " + snap.label()).withStyle(ChatFormatting.WHITE),
                        Component.translatable("gui.piranport.expedition_desk.node_tooltip_pos",
                                snap.pos().getX(), snap.pos().getY(), snap.pos().getZ(), dist).withStyle(ChatFormatting.AQUA),
                        Component.translatable("gui.piranport.expedition_desk.node_tooltip_meta", nKind, stateCopy)
                                .withStyle(isOor ? ChatFormatting.RED : (isOffline ? ChatFormatting.GOLD : ChatFormatting.GREEN)));
            });
        }
    }

    private void drawVerticalTank(GuiGraphics g, int x, int y, int w, int h, int amount, int cap,
                                  int top, int bot, int rim, int gleam, int watermark) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x, y, w, h);
        int ix = x + 2;
        int iy = y + 2;
        int iw = w - 4;
        int ih = h - 4;
        if (amount > 0 && cap > 0) {
            int fh = Math.clamp(Math.round(ih * (amount / (float) cap)), 1, ih);
            int fy = iy + ih - fh;
            g.fillGradient(ix, fy, ix + iw, iy + ih, top, bot);
            g.fill(ix, fy, ix + iw, fy + 1, rim);
            g.fill(ix, fy + 1, ix + 1, iy + ih, gleam);
        }
        for (int i = 1; i < 8; i++) {
            int ty = iy + Math.round(i * ih / 8.0F);
            int tw = i == 4 ? 5 : (i % 2 == 0 ? 4 : 3);
            g.fill(ix + iw - tw, ty, ix + iw, ty + 1, 0xC8BBD0DB);
        }
        if (watermark >= 0 && cap > 0) {
            int wy = iy + ih - Math.round(ih * Mth.clamp(watermark / (float) cap, 0.0F, 1.0F));
            g.fill(x - 2, wy, x + w + 2, wy + 1, COLOR_WATERMARK);
            g.fill(x - 3, wy - 1, x - 2, wy + 2, COLOR_WATERMARK);
            g.fill(x + w + 2, wy - 1, x + w + 3, wy + 2, COLOR_WATERMARK);
        }
    }

    private void drawRouteTrack(GuiGraphics g, int x0, int x1, int y, TeamState state, float prog, boolean abyss) {
        if (state == TeamState.RUNNING || state == TeamState.PAUSED) {
            int col = state == TeamState.RUNNING ? COLOR_AMBER : COLOR_RED;
            int mid = x0 + Math.round((x1 - x0) * Mth.clamp(prog, 0.0F, 1.0F));
            for (int dx = mid + 6; dx < x1 - 4; dx += 6) {
                g.fill(dx, y, dx + 3, y + 1, 0x774B7A96);
            }
            if (mid - 5 > x0 + 2) {
                g.fill(x0 + 2, y - 1, mid - 5, y + 2, col);
            }
            drawBitmap(g, Math.clamp(mid - 6, x0 + 2, x1 - 12), y - 3, ICON_SHIP,
                    state == TeamState.RUNNING ? 0xFFFCE2A6 : 0xFFF7B8B8, 0xAA081522);
            g.fill(x0 - 2, y - 2, x0 + 3, y + 3, col);
            ManufacturingGuiStyle.outline(g, x1 - 2, y - 2, 5, 5, col);
        } else if (state == TeamState.PENDING_CLAIM) {
            g.fill(x0 + 2, y - 1, x1 - 2, y + 2, COLOR_GREEN);
            g.fill(x0 - 2, y - 2, x0 + 3, y + 3, COLOR_GREEN);
            g.fill(x1 - 2, y - 2, x1 + 3, y + 3, COLOR_GREEN);
        } else {
            int dash = abyss ? 0x779E6BB3 : 0x99528EB0;
            for (int dx = x0 + 4; dx < x1 - 4; dx += 6) {
                g.fill(dx, y, dx + 3, y + 1, dash);
            }
            ManufacturingGuiStyle.outline(g, x0 - 2, y - 2, 5, 5, abyss ? COLOR_ABYSS : COLOR_CYAN);
            ManufacturingGuiStyle.outline(g, x1 - 2, y - 2, 5, 5, abyss ? 0xFF9C6EC2 : 0xFF7CA6C0);
        }
    }

    private void drawRouteCodeLabel(GuiGraphics g, int x, int y, ExpeditionRouteDefinition r, boolean bright) {
        boolean abyss = r.requireAbyssalWill();
        int color = abyss ? COLOR_ABYSS : (bright ? COLOR_CYAN : 0xFFD4E8F5);
        g.drawString(font, r.code(), x + 1, y, color, abyss);
    }

    private void drawReqItem(GuiGraphics g, int x, int y, ReqChip chip) {
        int tc = Boolean.TRUE.equals(chip.ok()) ? COLOR_GREEN : (Boolean.FALSE.equals(chip.ok()) ? COLOR_RED : COLOR_ABYSS);
        if (chip.ok() != null) {
            drawBitmap(g, x, y + 3, chip.ok() ? ICON_CHECK : ICON_CROSS, tc, 0);
            g.drawString(font, chip.label(), x + 7, y + 2, tc, false);
        } else {
            g.fill(x + 1, y + 4, x + 4, y + 7, tc);
            g.drawString(font, chip.label(), x + 6, y + 2, tc, false);
        }
    }

    private void drawActionButton(GuiGraphics g, int x, int y, int w, int h, String label,
                                  boolean enabled, boolean accent, boolean warn, boolean chevrons) {
        boolean hov = enabled && ui.hovered(x, y, w, h);
        int top = !enabled ? ManufacturingGuiStyle.DISABLED_TOP
                : (warn ? (hov ? 0xFF93464B : COLOR_WARN_TOP)
                : (accent ? (hov ? 0xFF3594CC : NavalGuiTheme.TITLE_TOP)
                : (hov ? NavalGuiTheme.BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP)));
        int bot = !enabled ? ManufacturingGuiStyle.DISABLED_BOTTOM
                : (warn ? (hov ? 0xFF5F2B30 : COLOR_WARN_BOT)
                : (accent ? (hov ? 0xFF1D6296 : NavalGuiTheme.TITLE_BOTTOM)
                : (hov ? NavalGuiTheme.BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM)));
        int bd = !enabled ? 0xFF2A465C
                : (warn ? COLOR_WARN_EDGE : ((accent || hov) ? NavalGuiTheme.ACCENT_CYAN : ManufacturingGuiStyle.EDGE));
        g.fillGradient(x, y, x + w, y + h, top, bot);
        ManufacturingGuiStyle.outline(g, x, y, w, h, bd);
        if (enabled) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, warn ? 0xFFA95A5F : (accent ? 0xFF56B4E6 : 0xFF658BA5));
        }
        if (chevrons && enabled) {
            int hc = warn ? 0x60E0888C : (accent ? 0x706CC4F2 : 0x704884AD);
            for (int base = 0; base < 2; base++) {
                for (int row = 0; row < 8; row++) {
                    int cx = x + w - 13 + base * 5 - row / 2;
                    int cy = y + (h - 8) / 2 + row;
                    g.fill(cx, cy, cx + 3, cy + 1, hc);
                }
            }
        }
        if (!label.isEmpty()) {
            drawCentered(g, label, x + w / 2, y + (h - 8) / 2,
                    !enabled ? 0xFF6F879A : (warn ? 0xFFF7DADA : NavalGuiTheme.TEXT_MAIN));
        }
    }

    private void drawPill(GuiGraphics g, int x, int y, int w, int h, String text, int bg, int bd, int tc) {
        g.fill(x, y, x + w, y + h, bg);
        ManufacturingGuiStyle.outline(g, x, y, w, h, bd);
        drawCentered(g, text, x + w / 2, y + (h - 7) / 2, tc);
    }

    private void drawStatLine(GuiGraphics g, int lx, int rx, int y, String key, String val, int kCol, int vCol) {
        g.drawString(font, Component.translatable(key), lx, y, kCol, false);
        g.drawString(font, val, rx - font.width(val), y, vCol, false);
    }

    private void drawCentered(GuiGraphics g, String text, int cx, int y, int color) {
        g.drawString(font, text, cx - font.width(text) / 2, y, color, false);
    }

    private static void drawBitmap(GuiGraphics g, int x, int y, String[] rows, int color, int shadow) {
        if (shadow != 0) {
            for (int r = 0; r < rows.length; r++) {
                String line = rows[r];
                for (int c = 0; c < line.length(); c++) {
                    if (line.charAt(c) == '#') g.fill(x + c + 1, y + r + 1, x + c + 2, y + r + 2, shadow);
                }
            }
        }
        for (int r = 0; r < rows.length; r++) {
            String line = rows[r];
            for (int c = 0; c < line.length(); c++) {
                if (line.charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    private boolean collectTeamMembers(int teamIdx, List<ExpeditionMemberSnapshot> out) {
        int base = teamIdx * ExpeditionDeskBlockEntity.CORES_PER_TEAM;
        boolean corrupt = false;
        for (int i = 0; i < ExpeditionDeskBlockEntity.CORES_PER_TEAM; i++) {
            ItemStack core = menu.getSlot(base + i).getItem();
            if (core.isEmpty()) continue;
            ExpeditionMemberSnapshot snap = ExpeditionDeskBlockEntity.snapshotCore(core);
            if (snap == null) corrupt = true;
            else out.add(snap);
        }
        return corrupt;
    }

    private List<ReqChip> buildRequirementChips(ExpeditionRouteDefinition r, List<ExpeditionMemberSnapshot> members,
                                                boolean hasCorrupt, boolean abyssHint) {
        List<ReqChip> list = new ArrayList<>();
        Set<ResourceLocation> ids = new HashSet<>();
        boolean dup = false;
        Set<ShipType> types = EnumSet.noneOf(ShipType.class);
        int small = 0;
        int medium = 0;
        int large = 0;
        int weapons = 0;
        int armor = 0;
        for (ExpeditionMemberSnapshot m : members) {
            if (!ids.add(m.shipId())) dup = true;
            types.add(m.shipType());
            switch (m.shipType().size()) {
                case SMALL -> small++;
                case MEDIUM -> medium++;
                case LARGE -> large++;
            }
            weapons += m.weaponCount();
            armor += m.armorCount();
        }
        if (hasCorrupt) {
            String lbl = Component.translatable("gui.piranport.expedition_desk.req_corrupt").getString();
            list.add(new ReqChip(lbl, false, Component.literal(lbl).withStyle(ChatFormatting.RED)));
        }
        if (dup) {
            String lbl = Component.translatable("gui.piranport.expedition_desk.req_dup").getString();
            list.add(new ReqChip(lbl, false, Component.translatable("message.piranport.expedition.reject.duplicate_ship_id").withStyle(ChatFormatting.RED)));
        }
        var req = r.requirements();
        addCountChip(list, "gui.piranport.expedition_desk.req_ships", members.size(), req.minShips());
        if (req.minSmall() > 0) addCountChip(list, "gui.piranport.expedition_desk.req_small", small, req.minSmall());
        if (req.minMedium() > 0) addCountChip(list, "gui.piranport.expedition_desk.req_medium", medium, req.minMedium());
        if (req.minLarge() > 0) addCountChip(list, "gui.piranport.expedition_desk.req_large", large, req.minLarge());
        if (req.minMediumOrLarge() > 0) addCountChip(list, "gui.piranport.expedition_desk.req_med_large", medium + large, req.minMediumOrLarge());
        for (Set<ShipType> group : req.requiredAnyOfTypes()) {
            boolean ok = !Collections.disjoint(types, group);
            String joined = group.stream()
                    .map(t -> Component.translatable(t.translationKey()).getString())
                    .sorted()
                    .reduce((a, b) -> a + "/" + b).orElse("");
            list.add(new ReqChip(joined, ok, Component.literal(joined).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED)));
        }
        if (req.minWeapons() > 0) addCountChip(list, "gui.piranport.expedition_desk.req_weapons", weapons, req.minWeapons());
        if (req.minArmor() > 0) addCountChip(list, "gui.piranport.expedition_desk.req_armor", armor, req.minArmor());
        if (abyssHint) {
            list.add(new ReqChip(Component.translatable("gui.piranport.expedition_desk.req_abyss").getString(), null,
                    Component.translatable("message.piranport.expedition.reject.need_abyssal_will").withStyle(ChatFormatting.LIGHT_PURPLE)));
        }
        return list;
    }

    private void addCountChip(List<ReqChip> list, String key, int have, int need) {
        boolean ok = have >= need;
        String lbl = Component.translatable(key, have, need).getString();
        list.add(new ReqChip(lbl, ok, Component.literal(lbl).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED)));
    }

    private List<Component> collectLaunchBlockers(@Nullable ExpeditionDeskSyncPayload s, @Nullable ExpeditionRouteDefinition r,
                                                  boolean hasCorrupt, RejectReason reqReason) {
        List<Component> out = new ArrayList<>();
        if (s == null || r == null) return out;
        if (!s.harborOnline()) {
            out.add(Component.translatable("message.piranport.expedition.need_harbor").withStyle(ChatFormatting.RED));
        } else if (s.activeExpeditions() >= s.maxExpeditions()) {
            out.add(Component.translatable("message.piranport.expedition.quota_full", s.activeExpeditions(), s.maxExpeditions()).withStyle(ChatFormatting.RED));
        }
        if (hasCorrupt) {
            out.add(Component.translatable("message.piranport.expedition.reject.empty_fleet").withStyle(ChatFormatting.RED));
        } else if (reqReason != RejectReason.OK) {
            out.add(Component.translatable("message.piranport.expedition.reject." + reqReason.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.RED));
        }
        if (s.fuelMb() < r.fuelCostMb()) {
            out.add(Component.translatable("message.piranport.expedition.insufficient_fuel", r.fuelCostMb()).withStyle(ChatFormatting.RED));
        }
        if (s.totalAmmoPoints() < r.ammoPointsCost()) {
            out.add(Component.translatable("message.piranport.expedition.insufficient_ammo", r.ammoPointsCost()).withStyle(ChatFormatting.RED));
        }
        return out;
    }

    private List<Component> buildRouteTooltip(ExpeditionRouteDefinition r, @Nullable ExpeditionDeskSyncPayload s) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(r.code() + " ").append(Component.translatable(r.titleKey()))
                .withStyle(r.requireAbyssalWill() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA));
        lines.add(Component.translatable(r.descKey()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.piranport.expedition_desk.cost_meta",
                r.fuelCostMb(), r.ammoPointsCost(), formatDuration(r.durationSeconds())).withStyle(ChatFormatting.YELLOW));
        if (!r.bonusShipTypes().isEmpty()) {
            String bonus = r.bonusShipTypes().stream()
                    .map(t -> Component.translatable(t.translationKey()).getString())
                    .sorted()
                    .reduce((a, b) -> a + "·" + b).orElse("");
            lines.add(Component.translatable("gui.piranport.expedition_desk.tooltip_bonus_types", bonus).withStyle(ChatFormatting.GOLD));
        }
        if (r.guaranteedCrudeOilMb() > 0 || !r.guaranteedItems().isEmpty()) {
            lines.add(Component.translatable("gui.piranport.expedition_desk.drop_guaranteed").withStyle(ChatFormatting.GREEN));
            if (r.guaranteedCrudeOilMb() > 0) {
                lines.add(Component.literal(" · ").append(Component.translatable("gui.piranport.expedition_desk.crude_label"))
                        .append(r.guaranteedCrudeOilMb() + "mB").withStyle(ChatFormatting.GRAY));
            }
            for (ItemDrop d : r.guaranteedItems()) {
                lines.add(Component.literal(" · ").append(itemStackOf(d.itemId()).getHoverName())
                        .append("×" + formatRange(d.minCount(), d.maxCount())).withStyle(ChatFormatting.WHITE));
            }
        }
        if (r.foreignRawOre() != null || !r.bonusDrops().isEmpty()) {
            lines.add(Component.translatable("gui.piranport.expedition_desk.drop_bonus").withStyle(ChatFormatting.AQUA));
            if (r.foreignRawOre() != null) {
                var f = r.foreignRawOre();
                lines.add(Component.literal(" · ").append(Component.translatable("gui.piranport.expedition_desk.pool_foreign_ore"))
                        .append("×" + formatRange(f.minCount(), f.maxCount())).withStyle(ChatFormatting.GRAY));
            }
            for (ChanceDrop cd : r.bonusDrops()) {
                int pct = (int) Math.round(cd.chance() * 100.0);
                Component name = "item".equals(cd.poolKind())
                        ? itemStackOf(cd.itemId()).getHoverName()
                        : Component.translatable("gui.piranport.expedition_desk.pool." + cd.poolKind());
                lines.add(Component.literal(" · ").append(name)
                        .append("×" + formatRange(cd.minCount(), cd.maxCount()) + " · " + pct + "%")
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (s != null && (s.fuelMb() < r.fuelCostMb() || s.totalAmmoPoints() < r.ammoPointsCost())) {
            if (s.fuelMb() < r.fuelCostMb()) {
                lines.add(Component.translatable("message.piranport.expedition.insufficient_fuel", r.fuelCostMb()).withStyle(ChatFormatting.RED));
            }
            if (s.totalAmmoPoints() < r.ammoPointsCost()) {
                lines.add(Component.translatable("message.piranport.expedition.insufficient_ammo", r.ammoPointsCost()).withStyle(ChatFormatting.RED));
            }
        }
        return lines;
    }

    private List<Component> buildTeamTooltip(int idx, TeamView tv, TeamState st) {
        List<Component> lines = new ArrayList<>();
        ExpeditionRouteDefinition r = ExpeditionCatalog.find(tv.routeId()).orElse(null);
        Component head = r != null
                ? Component.literal("#" + (idx + 1) + " " + r.code() + " ").append(Component.translatable(r.titleKey()))
                : Component.literal("#" + (idx + 1));
        lines.add(head.copy().withStyle(ChatFormatting.WHITE));
        lines.add(switch (st) {
            case IDLE -> Component.translatable("gui.piranport.expedition_desk.status_idle").withStyle(ChatFormatting.GRAY);
            case RUNNING -> Component.translatable("gui.piranport.expedition_desk.status_running", formatDuration(tv.remainingSeconds())).withStyle(ChatFormatting.GOLD);
            case PENDING_CLAIM -> Component.translatable("gui.piranport.expedition_desk.pending_detail", tv.pendingCount(), tv.pendingCrudeMb()).withStyle(ChatFormatting.GREEN);
            case PAUSED -> Component.translatable("gui.piranport.expedition_desk.status_paused").withStyle(ChatFormatting.RED);
        });
        return lines;
    }

    private List<Component> buildSynergyTooltip(TeamView tv, @Nullable ExpeditionRouteDefinition r) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.piranport.expedition_desk.synergy_meta",
                Math.round(tv.greatSuccessChance() * 100.0),
                Math.round(tv.sonarBonus() * 100.0),
                Math.round(tv.radarBonus() * 100.0),
                Math.round(tv.propulsionReduction() * 100.0)).withStyle(ChatFormatting.AQUA));
        if (r != null && !r.bonusShipTypes().isEmpty()) {
            String bonus = r.bonusShipTypes().stream()
                    .map(t -> Component.translatable(t.translationKey()).getString())
                    .sorted()
                    .reduce((a, b) -> a + "·" + b).orElse("");
            lines.add(Component.translatable("gui.piranport.expedition_desk.tooltip_bonus_types", bonus).withStyle(ChatFormatting.GOLD));
        }
        return lines;
    }

    private List<Component> buildFuelTankTooltip(int fuel, int watermark) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.amount",
                fuel, ExpeditionDeskBlockEntity.FUEL_CAPACITY).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("gui.piranport.expedition_desk.watermark", watermark).withStyle(ChatFormatting.AQUA));
        if (EquipmentRules.isAircraft(menu.getCarried())) {
            lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.aircraft_blocked").withStyle(ChatFormatting.RED));
        } else {
            lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.left_fill").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.right_drain").withStyle(ChatFormatting.GRAY));
            if (minecraft != null && minecraft.player != null && minecraft.player.hasInfiniteMaterials()) {
                lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.creative_fill").withStyle(ChatFormatting.AQUA));
            }
        }
        return lines;
    }

    private List<Component> buildCrudeTankTooltip(int crude) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.piranport.expedition_desk.crude_tooltip_amount",
                crude, ExpeditionDeskBlockEntity.CRUDE_CAPACITY).withStyle(ChatFormatting.WHITE));
        lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.right_drain").withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private void sendWatermark(int next) {
        ExpeditionNetworking.sendAction(menu.containerId, Action.SET_WATERMARK, 0, next, null);
    }

    private boolean handleTankClick(double smx, double smy, int button) {
        if ((button != 0 && button != 1) || menu.getCarried().isEmpty()) return false;
        int tankIndex = -1;
        if (activeTab == ExpeditionDeskMenu.TAB_DISPATCH && inside(smx, smy, leftPos + 20, topPos + 213, 18, 55)) {
            tankIndex = 0;
        } else if (activeTab == ExpeditionDeskMenu.TAB_SUPPLY && inside(smx, smy, leftPos + 44, topPos + 61, 36, 98)) {
            tankIndex = 0;
        } else if (activeTab == ExpeditionDeskMenu.TAB_SUPPLY && button == 1 && inside(smx, smy, leftPos + 122, topPos + 61, 36, 98)) {
            tankIndex = 1;
        }
        if (tankIndex < 0) return false;
        boolean inject = button == 0;
        int flags = (inject ? 1 : 0) | (inject && Screen.hasShiftDown() ? 2 : 0);
        ExpeditionNetworking.sendAction(menu.containerId, Action.TRANSFER_FUEL, tankIndex, flags, null);
        return true;
    }

    private void updateRouteScrollFromMouse(double smy) {
        int maxScroll = Math.max(0, filteredRoutes().size() - VISIBLE_ROUTES);
        if (maxScroll <= 0) {
            routeScroll = 0;
            return;
        }
        float ratio = Mth.clamp((float) (smy - (topPos + SCROLL_Y)) / SCROLL_H, 0.0F, 1.0F);
        routeScroll = Math.round(ratio * maxScroll);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float teamProgress(@Nullable TeamView tv, TeamState st) {
        if (tv == null) return 0.0F;
        if (st == TeamState.PENDING_CLAIM) return 1.0F;
        if (st != TeamState.RUNNING && st != TeamState.PAUSED) return 0.0F;
        int totalSec = Math.max(1, (tv.durationTicks() + 19) / 20);
        return Mth.clamp(1.0F - tv.remainingSeconds() / (float) totalSec, 0.0F, 1.0F);
    }

    private static int stateColor(TeamState st) {
        return switch (st) {
            case IDLE -> 0;
            case RUNNING -> COLOR_AMBER;
            case PENDING_CLAIM -> COLOR_GREEN;
            case PAUSED -> COLOR_RED;
        };
    }

    private static List<ItemStack> routePreviewIcons(ExpeditionRouteDefinition r) {
        List<ItemStack> list = new ArrayList<>();
        if (r.guaranteedCrudeOilMb() > 0) list.add(new ItemStack(ModItems.CRUDE_OIL_BUCKET.get()));
        for (ItemDrop d : r.guaranteedItems()) list.add(itemStackOf(d.itemId()));
        if (r.foreignRawOre() != null) list.add(new ItemStack(Items.RAW_GOLD));
        for (ChanceDrop cd : r.bonusDrops()) list.add(chanceDropIcon(cd));
        return list;
    }

    private static ItemStack itemStackOf(@Nullable ResourceLocation id) {
        if (id == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static ItemStack chanceDropIcon(ChanceDrop cd) {
        if ("item".equals(cd.poolKind())) return itemStackOf(cd.itemId());
        return switch (cd.poolKind()) {
            case "blueprint_small_ship", "blueprint_any_ship" -> new ItemStack(ModItems.SHIP_BLUEPRINT.get());
            default -> new ItemStack(ModItems.EQUIPMENT_BLUEPRINT.get());
        };
    }

    private static String formatRouteCost(ExpeditionRouteDefinition r) {
        if (r.ammoPointsCost() > 0) {
            return Component.translatable("gui.piranport.expedition_desk.cost_oil_ammo", r.fuelCostMb(), r.ammoPointsCost()).getString();
        }
        return Component.translatable("gui.piranport.expedition_desk.cost_oil_only", r.fuelCostMb()).getString();
    }

    private static String formatDuration(int seconds) {
        int safe = Math.max(0, seconds);
        return String.format("%d:%02d", safe / 60, safe % 60);
    }

    private static String formatBucketsCompact(int mb) {
        int safe = Math.max(0, mb);
        if (safe < 1000) return safe + "mB";
        if (safe % 1000 == 0) return (safe / 1000) + "k";
        return String.format(Locale.ROOT, "%.1fk", safe / 1000.0);
    }

    private static String formatRange(int min, int max) {
        return min == max ? Integer.toString(min) : (min + "-" + max);
    }

    private String shorten(String text, int maxW) {
        if (maxW <= 0) return "";
        if (font.width(text) <= maxW) return text;
        int ellW = font.width("…");
        return font.plainSubstrByWidth(text, Math.max(0, maxW - ellW)) + "…";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        renderScaled(g, mouseX, mouseY, partialTick, () -> {
            if (hoveredSlot == null || !hoveredSlot.hasItem()) {
                if (activeTab != ExpeditionDeskMenu.TAB_ROUTING
                        && cargoPanel.hasDisabledCargoTooltip(smx, smy, leftPos, topPos, menu)) {
                    cargoPanel.renderDisabledCargoTooltip(g, font, mouseX, mouseY);
                } else {
                    ui.renderTooltips(g, font, smx, smy, mouseX, mouseY);
                }
            }
        });
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, TAB_X, TAB_Y, TAB_KEYS.length, TAB_W, TAB_H, TAB_STRIDE);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (activeTab != ExpeditionDeskMenu.TAB_ROUTING
                && cargoPanel.handleMouseScrolled(smx, smy, scrollY, leftPos, topPos, menu, this::handleCargoAction)) {
            return true;
        }
        return ui.scroll(smx, smy, scrollY) || superMouseScrolledScaled(smx, smy, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (handleTankClick(smx, smy, button)) {
            return true;
        }
        if (activeTab != ExpeditionDeskMenu.TAB_ROUTING
                && cargoPanel.handleMouseClicked(smx, smy, button, leftPos, topPos, menu, null, this::handleCargoAction)) {
            return true;
        }
        if (button == 0 && activeTab == ExpeditionDeskMenu.TAB_DISPATCH
                && filteredRoutes().size() > VISIBLE_ROUTES
                && inside(smx, smy, leftPos + SCROLL_X - 1, topPos + SCROLL_Y, 6, SCROLL_H)) {
            draggingRouteScroll = true;
            updateRouteScrollFromMouse(smy);
            return true;
        }
        return ui.click(smx, smy, button) || superMouseClickedScaled(smx, smy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        double smy = mouseY / screenScale;
        if (draggingRouteScroll && button == 0) {
            updateRouteScrollFromMouse(smy);
            return true;
        }
        if (activeTab != ExpeditionDeskMenu.TAB_ROUTING
                && cargoPanel.handleMouseDragged(smy, button, topPos, menu, this::handleCargoAction)) {
            return true;
        }
        return superMouseDraggedScaled(mouseX / screenScale, smy, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double smy = mouseY / screenScale;
        if (draggingRouteScroll && button == 0) {
            draggingRouteScroll = false;
            return true;
        }
        if (activeTab != ExpeditionDeskMenu.TAB_ROUTING
                && cargoPanel.handleMouseReleased(smy, button, topPos, menu, this::handleCargoAction)) {
            return true;
        }
        return superMouseReleasedScaled(mouseX / screenScale, smy, button);
    }
}
