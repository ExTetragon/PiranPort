package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.harbor.ClientHarborOverlayState;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 提督府 v1.0 母港指挥大厅（428×256 + 顶部 4 枚 26×25 框外图标页签，无底部背包；含全身 3D 秘书舰展台、昼夜执勤台词与快捷点选浮层）。
public final class AdmiraltyScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int WIN_W = 428;
    private static final int WIN_H = 256;
    private static final int TAB_X = 8;
    private static final int TAB_Y = -24;
    private static final int TAB_W = 26;
    private static final int TAB_H = 25;
    private static final int TAB_STRIDE = 28;
    private static final int TITLE_MIN_END = 136;

    private static final int TAB_HUB = 0;
    private static final int TAB_COMMISSIONS = 1;
    private static final int TAB_BRIEFINGS = 2;
    private static final int TAB_INFRA = 3;

    private static final int PANEL_X = 138;
    private static final int PANEL_Y = 25;
    private static final int PANEL_W = 282;
    private static final int PANEL_H = 222;
    private static final int VISIBLE_COMMISSIONS = 5;
    private static final int VISIBLE_PICKER_ROWS = 6;
    private static final int QUOTES_PER_PERIOD = 3;

    private static final int COLOR_WARN_TOP = NavalGuiTheme.WARN_TOP;
    private static final int COLOR_WARN_BOT = NavalGuiTheme.WARN_BOTTOM;
    private static final int COLOR_WARN_EDGE = NavalGuiTheme.WARN_EDGE;

    private static final HarborFacilityType[] HUB_CARDS = {
            HarborFacilityType.SHOP,
            HarborFacilityType.ENGINEERING,
            HarborFacilityType.CANTEEN,
            HarborFacilityType.ACADEMY
    };
    private static final String[] TAB_KEYS = {
            "gui.piranport.admiralty.tab.hub",
            "gui.piranport.admiralty.tab.commissions",
            "gui.piranport.admiralty.tab.briefings",
            "gui.piranport.admiralty.tab.infra"
    };

    private static final String[] ICON_ANCHOR = {
            ".....####.....", "....##..##....", ".....####.....", "..##########..",
            "......##......", "......##......", "......##......", ".##...##...##.",
            "###...##...###", ".###..##..###.", "..###.##.###..", "...########...",
            "....######....", "......##......"
    };
    private static final String[] ICON_ORDERS = {
            "....######....", "..##########..", "..##......##..", "..##.####.##..",
            "..##......##..", "..##.####.##..", "..##......##..", "..##.###..##..",
            "..##......##..", "..##.####.##..", "..##......##..", "..##......##..",
            "..##########..", ".............."
    };
    private static final String[] ICON_FOLDER = {
            "..............", ".#####........", ".#######......", ".############.",
            ".##........##.", ".##..####..##.", ".##.##..##.##.", ".##.##.##..##.",
            ".##.##..##.##.", ".##..####..##.", ".##........##.", ".############.",
            "..............", ".............."
    };
    private static final String[] ICON_INFRA = {
            ".........####.", "...........##.", "....##...####.", "...####.##..#.",
            "...####.#.....", "..######......", "..##..##..###.", "..######..###.",
            ".############.", ".###..##..###.", ".###..##..###.", ".############.",
            "##############", ".............."
    };
    private static final String[][] TAB_ICONS = { ICON_ANCHOR, ICON_ORDERS, ICON_FOLDER, ICON_INFRA };
    private static final String[] ICON_LOCK = { ".####.", "##..##", "##..##", "######", "##..##", "######", "######" };
    private static final String[] ICON_SUN = { "..#..", ".###.", "#####", ".###.", "..#.." };
    private static final String[] ICON_MOON = { "..##.", ".##..", "##...", ".##..", "..##." };

    private record SecretaryCandidate(ShipDefinition def, ItemStack icon, boolean equipped) {}
    private record StyledLine(FormattedCharSequence text, int color) {}

    private int activeTab = TAB_HUB;
    private int commissionFilter = 0; // 0=全部, 1=每日, 2=每周
    private int scrollOffset = 0;
    private int briefingListScroll = 0;
    private @Nullable ResourceLocation selectedBriefingId;
    private EditBox renameBox;
    private @Nullable String lastSyncedCustomName;

    private boolean pickerOpen;
    private int pickerScroll;
    private @Nullable ResourceLocation lastQuoteShipId;
    private @Nullable Boolean lastQuoteNight;
    private int quoteIndex;
    private final UiFrame.InPlaceConfirm actionConfirm = new UiFrame.InPlaceConfirm();
    private final UiFrame.ThinScrollbarDrag scrollRail = new UiFrame.ThinScrollbarDrag();
    private final UiFrame.ThinScrollbarDrag pickerRail = new UiFrame.ThinScrollbarDrag();
    private int lastMouseX;
    private int lastMouseY;

    public AdmiraltyScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected int verticalScalePadding() {
        return 28;
    }

    @Override
    protected void init() {
        super.init();
        renameBox = new EditBox(font, leftPos + PANEL_X + 6, topPos + PANEL_Y + 70, 210, 17,
                Component.translatable("gui.piranport.admiralty.rename_hint"));
        renameBox.setMaxLength(HarborInfrastructureMath.MAX_NAME_LENGTH);
        renameBox.setHint(Component.translatable("gui.piranport.admiralty.rename_hint").withStyle(ChatFormatting.DARK_GRAY));
        renameBox.setVisible(activeTab == TAB_INFRA && !pickerOpen);
        String curName = NpcNetworking.clientSnapshot().harbor().customName();
        renameBox.setValue(curName);
        lastSyncedCustomName = curName;
        addRenderableWidget(renameBox);
    }

    @Override
    protected Component windowTitle() {
        HarborHubSnapshot hub = NpcNetworking.clientSnapshot().harbor();
        Component base = hub.customName().isEmpty()
                ? Component.translatable("gui.piranport.admiralty.title") : Component.literal(hub.customName());
        return hub.hasAdmiralty() ? base.copy().append(Component.literal(" · Lv." + hub.harborLevel())) : base;
    }

    @Override
    protected boolean showSummonButton() {
        return !menu.remoteMode() && NpcNetworking.clientSnapshot().harbor().secretaryShipId() != null;
    }

    private void switchTab(int tab, String customName) {
        if (activeTab == tab) return;
        activeTab = tab;
        scrollOffset = 0;
        scrollRail.cancel();
        actionConfirm.clear();
        syncRenameBox(customName, true);
    }

    private void syncRenameBox(String customName, boolean resetValue) {
        if (renameBox == null) return;
        boolean show = activeTab == TAB_INFRA && !pickerOpen;
        renameBox.setVisible(show);
        if (!show) {
            renameBox.setFocused(false);
        } else if (resetValue || (!renameBox.isFocused() && !customName.equals(lastSyncedCustomName))) {
            renameBox.setValue(customName);
            lastSyncedCustomName = customName;
        }
    }

    private boolean isNightTime() {
        return minecraft != null && minecraft.level != null && (minecraft.level.getDayTime() % 24000L) >= 13000L;
    }

    private @Nullable Component resolveSecretaryQuote(@Nullable ResourceLocation shipId, boolean night) {
        if (shipId == null) return null;
        if (!Objects.equals(shipId, lastQuoteShipId) || lastQuoteNight == null || lastQuoteNight != night) {
            lastQuoteShipId = shipId;
            lastQuoteNight = night;
            quoteIndex = ThreadLocalRandom.current().nextInt(QUOTES_PER_PERIOD);
        }
        String rawPath = shipId.getPath();
        String slug = rawPath.contains("/") ? rawPath.substring(rawPath.lastIndexOf('/') + 1) : rawPath;
        String period = night ? "night" : "day";
        String key = "npc." + shipId.getNamespace() + ".secretary." + slug + "." + period + "." + (quoteIndex + 1);
        if (!Language.getInstance().has(key)) {
            return null;
        }
        return Component.translatable(key);
    }

    private int countReadyCommissions(PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed) {
        if (!actionsAllowed) return 0;
        int ready = 0;
        for (var slot : combinedCommissions(snap)) {
            if (slot.claimed()) continue;
            var def = NpcCatalog.commission(slot.commissionId()).orElse(null);
            if (def != null && currentCommissionProgress(slot, def) >= def.requiredCount()) ready++;
        }
        return ready;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        HarborHubSnapshot hub = snap.harbor();
        boolean remoteReadOnly = isRemoteReadOnly(snap);
        boolean actionsAllowed = !remoteReadOnly && (menu.remoteMode() || NpcNetworking.liveClientCooldownSeconds() == 0);
        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        int readyCommissions = countReadyCommissions(snap, actionsAllowed);
        boolean canUpgradeNow = !menu.remoteMode() && hub.hasAdmiralty()
                && hub.harborLevel() < HarborInfrastructureMath.MAX_LEVEL
                && canAffordUpgrade(hub.harborLevel());

        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, pickerOpen ? -9999 : mouseX, pickerOpen ? -9999 : mouseY);
        syncRenameBox(hub.customName(), false);

        int[] tabDots = {
                0,
                readyCommissions > 0 ? COLOR_GREEN : 0,
                0,
                canUpgradeNow ? COLOR_GREEN : 0
        };
        for (int i = 0; i < TAB_KEYS.length; i++) {
            if (i != activeTab) drawTopIconTab(g, x, y, i, false, tabDots[i], hub.customName());
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        Component fullTitle = menu.remoteMode()
                ? windowTitle().copy().append(Component.literal(" "))
                        .append(Component.translatable("gui.piranport.harbor.remote_badge"))
                : windowTitle();
        int rightClusterLeft = renderHeaderControls(g, x, y, snap, trophyCount);
        Component clampedTitle = Component.literal(shorten(fullTitle.getString(), Math.max(48, rightClusterLeft - (x + 28))));
        NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, TITLE_MIN_END, clampedTitle);
        drawTopIconTab(g, x, y, activeTab, true, tabDots[activeTab], hub.customName());

        renderSecretarySidebar(g, x + 8, y + 25, snap, hub);
        g.fill(x + 134, y + 27, x + 135, y + WIN_H - 9, NavalGuiTheme.DIVIDER);

        int px = x + PANEL_X;
        int py = y + PANEL_Y;
        switch (activeTab) {
            case TAB_HUB -> renderHubTab(g, px, py, snap, hub);
            case TAB_COMMISSIONS -> renderCommissionsTab(g, px, py, snap, actionsAllowed, readyCommissions);
            case TAB_BRIEFINGS -> renderBriefingsTab(g, px, py, snap, actionsAllowed, trophyCount);
            default -> renderInfraTab(g, px, py, hub);
        }

        if (pickerOpen) {
            // 浮层激活时重置 UiFrame 录制器，彻底隔离底层的点击、滚轮与悬浮提示。
            ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);
            renderSecretaryPickerModal(g, x, y, hub.secretaryShipId());
        }
    }

    private void drawTopIconTab(GuiGraphics g, int wx, int wy, int idx, boolean selected, int dotColor, String customName) {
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
        if (!selected) {
            ui.onClick(tx, ty, TAB_W, TAB_H, true, true, () -> switchTab(idx, customName));
        }
        ui.tooltip(tx, ty, TAB_W, TAB_H, () -> List.of(Component.translatable(TAB_KEYS[idx])));
    }

    private int renderHeaderControls(GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap, int trophyCount) {
        int cd = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        return renderHarborHeader(g, x, y, snap, cd, rightEdge -> {
            String trophyTxt = Integer.toString(trophyCount);
            int pw = Math.max(34, 18 + font.width(trophyTxt));
            int px = rightEdge - pw;
            int py = y + NavalGuiTheme.HEADER_BTN_Y;
            boolean hov = ui.hovered(px, py, pw, NavalGuiTheme.HEADER_BTN_H);
            NavalGuiTheme.drawAnchorPill(g, font, px, py, pw, NavalGuiTheme.HEADER_BTN_H,
                    trophyTxt, NavalGuiTheme.PILL_BG, 0xFF8C7438, COLOR_GOLD, COLOR_GOLD, hov);
            renderScaledItem(g, new ItemStack(ModItems.NAVAL_TROPHY.get()), px + 2.5F, py + 1.4F, 0.6875F, false);
            ui.tooltip(px, py, pw, NavalGuiTheme.HEADER_BTN_H, () -> List.of(
                    Component.translatable("gui.piranport.admiralty.trophy_have", trophyCount).withStyle(ChatFormatting.GOLD)));
            return px;
        });
    }

    private void renderSecretarySidebar(GuiGraphics g, int lx, int ly, PlayerNpcLedgerData.Snapshot snap, HarborHubSnapshot hub) {
        int bx = lx + 5;
        int by = ly + 5;
        int bw = 114;
        int bh = 126;
        ManufacturingGuiStyle.frame(g, bx, by, bw, bh);
        for (int gx = bx + 6; gx < bx + bw - 2; gx += 8) {
            g.fill(gx, by + 2, gx + 1, by + bh - 16, 0xFF18364A);
        }
        for (int gy = by + 6; gy < by + bh - 16; gy += 8) {
            g.fill(bx + 2, gy, bx + bw - 2, gy + 1, 0xFF18364A);
        }
        g.fill(bx + 18, by + 104, bx + bw - 18, by + 108, 0x553693C4);
        g.fill(bx + 28, by + 102, bx + bw - 28, by + 104, 0x885CC9F5);

        ResourceLocation secShipId = hub.secretaryShipId();
        var previewEntity = ClientNpcPreviewCache.secretary(secShipId);
        if (previewEntity != null) {
            renderFullSecretaryPortrait(g, bx + 2, by + 2, bx + bw - 2, by + bh - 17, previewEntity);
        } else {
            drawBitmap(g, bx + (bw - 14) / 2, by + 46, ICON_ANCHOR, 0x554E7C99, 0);
        }

        boolean night = isNightTime();
        Component secQuote = resolveSecretaryQuote(secShipId, night);
        if (secQuote != null) {
            g.fill(bx + bw - 11, by + 4, bx + bw - 4, by + 11, 0x990A1A28);
            drawBitmap(g, bx + bw - 10, by + 5, night ? ICON_MOON : ICON_SUN, night ? COLOR_CYAN : COLOR_GOLD, 0);
        }

        g.fill(bx + 1, by + bh - 15, bx + bw - 1, by + bh - 1, 0xCC0A1B2A);
        g.fill(bx + 1, by + bh - 15, bx + bw - 1, by + bh - 14, 0x883A7EA6);
        ShipDefinition secDef = ShipDefinitions.byId(secShipId);
        String nameplate = secDef != null
                ? Component.translatable(secDef.translationKey()).getString() + " · "
                        + Component.translatable(secDef.type().translationKey()).getString()
                : Component.translatable("gui.piranport.admiralty.no_secretary_short").getString();
        drawCentered(g, shorten(nameplate, bw - 6), bx + bw / 2, by + bh - 11,
                secDef != null ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);

        boolean localOnly = !menu.remoteMode();
        Component appointLbl = Component.translatable(secShipId != null
                ? "gui.piranport.admiralty.btn_change"
                : "gui.piranport.admiralty.btn_appoint");
        ui.button(lx + 5, ly + 135, 79, 15, appointLbl, localOnly, false, false, () -> {
            pickerScroll = 0;
            pickerOpen = true;
            syncRenameBox(hub.customName(), false);
        });
        long nowMs = net.minecraft.Util.getMillis();
        boolean canClearSec = localOnly && secShipId != null;
        if (canClearSec && actionConfirm.isArmed("clear_sec", nowMs)) {
            String cLbl = Component.translatable("gui.piranport.ui.confirm_short", actionConfirm.secondsLeft(nowMs)).getString();
            ui.confirmButton(lx + 87, ly + 135, 32, 15, cLbl, NavalGuiTheme.FONT_SMALL, () -> {
                actionConfirm.clear();
                sendAction(ActionType.CLEAR_SECRETARY, PortNpcActionPayload.NONE_ID);
            });
        } else {
            ui.button(lx + 87, ly + 135, 32, 15, Component.translatable("gui.piranport.admiralty.btn_clear"),
                    canClearSec, false, false, () -> actionConfirm.arm("clear_sec", nowMs));
        }

        ClientHarborOverlayState.updateRadiusIfVisible(menu.anchorPos(), hub.activeRadius());
        boolean boundaryOn = ClientHarborOverlayState.isVisibleFor(menu.anchorPos());
        ui.button(lx + 5, ly + 153, 114, 15,
                Component.translatable(boundaryOn ? "gui.piranport.admiralty.btn_boundary_on" : "gui.piranport.admiralty.btn_boundary_off"),
                localOnly, boundaryOn, false,
                () -> ClientHarborOverlayState.toggle(menu.anchorPos(), hub.activeRadius()));
        if (menu.remoteMode()) {
            ui.tooltip(lx + 5, ly + 135, 114, 33, () -> List.of(
                    Component.translatable("message.piranport.admiralty.local_only").withStyle(ChatFormatting.YELLOW)));
        }

        // 左下角台词框：有秘书舰时展示舰R百科昼夜执勤台词，点击立绘或文本框可循环切换；空岗回退主线引导文案
        int qx = lx + 5;
        int qy = ly + 172;
        int qw = 114;
        int qh = 45;
        g.fill(qx, qy, qx + qw, qy + qh, BAND_TINT);
        g.fill(qx, qy, qx + 2, qy + qh, secQuote != null ? (night ? COLOR_CYAN : COLOR_GOLD) : NavalGuiTheme.DIVIDER);

        boolean hasCore = ClientRiggingCache.self().hasCore() || countPlayerItem(ModItems.RIGGING_CORE.get()) > 0;
        Component body = secQuote != null ? secQuote
                : resolveProfileGreeting(NpcCatalog.ADMIRALTY_PROFILE_ID, "npc.piranport.admiralty.greeting.no_core", snap, hasCore);
        List<FormattedCharSequence> wrapped = font.split(body, qw - 9);
        int maxLines = 4;
        for (int i = 0; i < Math.min(maxLines, wrapped.size()); i++) {
            g.drawString(font, wrapped.get(i), qx + 5, qy + 4 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }
        if (wrapped.size() > maxLines) {
            g.drawString(font, "…", qx + qw - 9, qy + 4 + (maxLines - 1) * 10, COLOR_DIM, false);
        }

        if (secQuote != null) {
            Runnable cycle = () -> quoteIndex = (quoteIndex + 1) % QUOTES_PER_PERIOD;
            ui.onClick(bx, by, bw, bh, true, false, cycle);
            ui.onClick(qx, qy, qw, qh, true, true, cycle);
            Component tipQuote = secQuote;
            boolean tipNight = night;
            ui.tooltip(qx, qy, qw, qh, () -> buildWrappedQuoteTooltip(tipQuote, tipNight));
        } else if (wrapped.size() > maxLines) {
            ui.tooltip(qx, qy, qw, qh, () -> List.of(body));
        }
    }

    private void renderFullSecretaryPortrait(GuiGraphics g, int x1, int y1, int x2, int y2,
                                             net.minecraft.world.entity.LivingEntity entity) {
        renderEntityPortrait(g, x1, y1, x2, y2, 44, entity);
    }

    private List<Component> buildWrappedQuoteTooltip(Component quote, boolean night) {
        List<Component> lines = NavalGuiTheme.wrapTooltipLines(quote.getString(), ChatFormatting.WHITE);
        lines.add(Component.translatable(night
                ? "gui.piranport.admiralty.quote_night_tip"
                : "gui.piranport.admiralty.quote_day_tip").withStyle(night ? ChatFormatting.AQUA : ChatFormatting.GOLD));
        return lines;
    }

    private void renderHubTab(GuiGraphics g, int px, int py, PlayerNpcLedgerData.Snapshot snap, HarborHubSnapshot hub) {
        int bx = px + 6;
        int by = py + 6;
        int bw = PANEL_W - 12;
        int bh = 46;
        g.fill(bx, by + 7, bx + 2, by + bh - 7, COLOR_GOLD);
        g.fill(bx, by + bh + 1, bx + bw, by + bh + 2, SUB_DIVIDER);

        int lv = hub.harborLevel();
        String lvTxt = "Lv." + lv;
        g.drawString(font, lvTxt, bx + 7, by + 9, COLOR_GOLD, false);
        String tier = Component.translatable("gui.piranport.admiralty.tier." + lv).getString();
        int tierX = bx + 12 + font.width(lvTxt);
        g.drawString(font, shorten(tier, Math.max(24, bx + 127 - tierX)), tierX, by + 9, NavalGuiTheme.TEXT_MAIN, false);
        String coordTxt = Component.translatable("gui.piranport.admiralty.hub_coord_radius",
                hub.admiraltyPos().getX(), hub.admiraltyPos().getY(), hub.admiraltyPos().getZ(), hub.activeRadius()).getString();
        g.drawString(font, shorten(coordTxt, 120), bx + 7, by + 27, NavalGuiTheme.TEXT_MUTED, false);

        drawKpiColumn(g, bx + 131, by + 8, 44, 30, true,
                "gui.piranport.admiralty.kpi_containers",
                hub.boundContainerCount() + "/" + HarborInfrastructureMath.maxBoundContainersForLevel(lv), COLOR_CYAN);
        drawKpiColumn(g, bx + 177, by + 8, 44, 30, true,
                "gui.piranport.admiralty.kpi_expeditions",
                Component.translatable("gui.piranport.admiralty.unit_fleet_short",
                        hub.activeExpeditionCount(), HarborInfrastructureMath.maxActiveExpeditionsForLevel(lv)).getString(),
                COLOR_AMBER);
        drawKpiColumn(g, bx + 223, by + 8, 44, 30, true,
                "gui.piranport.admiralty.kpi_commissions",
                Component.translatable("gui.piranport.admiralty.unit_count_short", snap.totalCommissionsCompleted()).getString(),
                COLOR_GREEN);

        int mask = hub.facilitiesMask();
        for (int i = 0; i < HUB_CARDS.length; i++) {
            HarborFacilityType type = HUB_CARDS[i];
            int cx = px + 6 + (i % 2) * 138;
            int cy = py + 58 + (i / 2) * 66;
            int cw = 132;
            int ch = 62;
            boolean present = type.implemented() && type.isPresentIn(mask);
            boolean hov = present && ui.hovered(cx, cy, cw, ch);
            g.fillGradient(cx, cy, cx + cw, cy + ch,
                    present ? (hov ? 0xFF2D5B7B : 0xFF244963) : 0xB81E364A,
                    present ? (hov ? 0xFF1A3E59 : 0xFF153248) : 0xB8132636);
            ManufacturingGuiStyle.outline(g, cx, cy, cw, ch,
                    hov ? NavalGuiTheme.ACCENT_CYAN : (present ? 0xFF4781A3 : 0x8833536B));
            if (present) g.fill(cx + 1, cy + 1, cx + cw - 1, cy + 2, hov ? 0xFF79AED0 : 0xFF5D96B8);

            g.renderFakeItem(facilityIcon(type), cx + 10, cy + 8);
            if (!present) {
                g.fill(cx + 10, cy + 8, cx + 26, cy + 24, 0x77122230);
            }

            String title = Component.translatable(type.titleKey()).getString();
            g.drawString(font, shorten(title, cw - 38), cx + 32, cy + 7,
                    present ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            g.fill(cx + 32, cy + 19, cx + 36, cy + 23, present ? COLOR_GREEN : COLOR_DIM);
            String stTxt = Component.translatable(present
                    ? "gui.piranport.admiralty.facility_online"
                    : "gui.piranport.admiralty.facility_missing").getString();
            g.drawString(font, shorten(stTxt, cw - 44), cx + 39, cy + 17, present ? COLOR_CYAN : COLOR_DIM, false);

            g.fill(cx + 8, cy + 31, cx + cw - 8, cy + 32, SUB_DIVIDER);
            String desc = facilityDescription(type, present, hub);
            g.drawString(font, shorten(desc, cw - 16), cx + 8, cy + 36,
                    present ? NavalGuiTheme.TEXT_MUTED : COLOR_DIM, false);
            if (present) {
                String enter = Component.translatable("gui.piranport.admiralty.enter_short").getString();
                g.drawString(font, enter, cx + cw - 8 - font.width(enter), cy + 49, COLOR_GOLD, false);
            }
            ui.onClick(cx, cy, cw, ch, present, false, () -> sendAction(ActionType.SWITCH_FACILITY, type.actionId()));
        }

        // 0.6.5 底部双项即时币种服务条（左：战利品一键无料满修满油；右：功勋旗舰出击加护）
        int srvY = py + 194;
        boolean remoteReadOnly = isRemoteReadOnly(snap);
        boolean actionsAllowed = !remoteReadOnly && (menu.remoteMode() || NpcNetworking.liveClientCooldownSeconds() == 0);
        boolean creative = isClientCreative();
        int trophyHave = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        int meritHave = countPlayerItem(ModItems.MERIT_MEDAL.get());
        boolean hasCore = ClientRiggingCache.self().hasCore()
                && ClientRiggingCache.self().identityStatus() == RiggingCoreRules.IdentityStatus.VALID;
        int refitCost = hub.equippedRefitCount();
        boolean canRefit = actionsAllowed && hasCore && refitCost > 0 && (creative || trophyHave >= refitCost);
        Component refitLbl = refitCost > 0
                ? Component.translatable("gui.piranport.admiralty.btn_trophy_refit_cost", refitCost)
                : Component.translatable("gui.piranport.admiralty.btn_trophy_refit_full");
        ui.button(px + 6, srvY, 132, 20,
                refitLbl,
                canRefit, false, false,
                () -> sendAction(ActionType.TROPHY_FULL_REFIT, PortNpcActionPayload.NONE_ID));
        ui.tooltip(px + 6, srvY, 132, 20, () -> {
            List<Component> lines = new ArrayList<>(4);
            lines.add(Component.translatable("gui.piranport.development_factory.repair.trophy_refit_tip_title").withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("gui.piranport.development_factory.repair.trophy_refit_tip_desc").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("gui.piranport.admiralty.trophy_have", trophyHave).withStyle(ChatFormatting.GRAY));
            if (remoteReadOnly) {
                lines.add(Component.translatable("message.piranport.harbor.remote_readonly_need_chunkload").withStyle(ChatFormatting.YELLOW));
            }
            return lines;
        });

        int blessCost = com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect.MERIT_COST;
        boolean canBless = actionsAllowed && (creative || meritHave >= blessCost);
        ui.button(px + 144, srvY, 132, 20,
                Component.translatable("gui.piranport.flagship_blessing.btn_full", blessCost),
                canBless, false, false,
                () -> sendAction(ActionType.ACTIVATE_FLAGSHIP_BLESSING, PortNpcActionPayload.NONE_ID));
        ui.tooltip(px + 144, srvY, 132, 20, () -> {
            List<Component> lines = new ArrayList<>(4);
            lines.add(Component.translatable("gui.piranport.flagship_blessing.tip_title").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("gui.piranport.flagship_blessing.tip_effect").withStyle(ChatFormatting.WHITE));
            lines.add(Component.translatable("gui.piranport.flagship_blessing.tip_cost", blessCost, meritHave)
                    .withStyle(meritHave >= blessCost ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.RED));
            if (remoteReadOnly) {
                lines.add(Component.translatable("message.piranport.harbor.remote_readonly_need_chunkload").withStyle(ChatFormatting.YELLOW));
            }
            return lines;
        });
    }

    private void renderCommissionsTab(GuiGraphics g, int px, int py, PlayerNpcLedgerData.Snapshot snap,
                                      boolean actionsAllowed, int readyCount) {
        String[] filterKeys = {
                "gui.piranport.admiralty.filter_all",
                "gui.piranport.admiralty.filter_daily",
                "gui.piranport.admiralty.filter_weekly"
        };
        int fx = px + 6;
        for (int i = 0; i < filterKeys.length; i++) {
            int fIdx = i;
            int fw = 34;
            ui.segTab(fx, py + 6, fw, NavalGuiTheme.HEADER_BTN_H,
                    Component.translatable(filterKeys[i]).getString(), commissionFilter == i, NavalGuiTheme.FONT_BODY, () -> {
                        commissionFilter = fIdx;
                        scrollOffset = 0;
                    });
            fx += fw + 2;
        }
        String sum = Component.translatable("gui.piranport.admiralty.commissions_summary",
                readyCount, snap.totalCommissionsCompleted()).getString();
        g.drawString(font, shorten(sum, PANEL_W - (fx - px) - 10), px + PANEL_W - 8 - Math.min(font.width(sum), PANEL_W - (fx - px) - 10),
                py + 9, readyCount > 0 ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED, false);
        g.fill(px + 6, py + 23, px + PANEL_W - 6, py + 24, SUB_DIVIDER);
        ManufacturingGuiStyle.frame(g, px + 6, py + 26, PANEL_W - 12, 190);

        List<PlayerNpcLedgerData.CommissionSlotState> list = filteredSortedCommissions(snap, actionsAllowed);
        int maxScroll = Math.max(0, list.size() - VISIBLE_COMMISSIONS);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
        ui.onScroll(px + 6, py + 26, PANEL_W - 12, 190,
                dy -> scrollOffset = Mth.clamp(scrollOffset + (dy < 0 ? 1 : -1), 0, maxScroll));

        ItemStack trophyIcon = new ItemStack(ModItems.NAVAL_TROPHY.get());
        ItemStack ticketIcon = new ItemStack(ModItems.REQUISITION_TICKET.get());
        for (int i = 0; i < VISIBLE_COMMISSIONS; i++) {
            int idx = scrollOffset + i;
            if (idx >= list.size()) break;
            var slot = list.get(idx);
            var def = NpcCatalog.commission(slot.commissionId()).orElse(null);
            if (def == null) continue;

            int cx = px + 8;
            int cy = py + 28 + i * 37;
            int cw = 259;
            int ch = 36;
            int progress = currentCommissionProgress(slot, def);
            boolean claimed = slot.claimed();
            boolean ready = actionsAllowed && !claimed && progress >= def.requiredCount();
            boolean weekly = def.cycleType() == NpcCommissionDefinition.CycleType.WEEKLY;

            if (ready) {
                g.fill(cx, cy, cx + cw, cy + ch, 0x5A1E5B48);
            } else if (!claimed && (i & 1) == 1) {
                g.fill(cx, cy, cx + cw, cy + ch, 0x2E1C435E);
            }
            g.fill(cx, cy + 3, cx + 2, cy + ch - 3,
                    ready ? COLOR_GREEN : (claimed ? 0xFF3E596C : (weekly ? COLOR_GOLD : COLOR_CYAN)));
            if (i > 0) {
                g.fill(cx + 3, cy - 1, cx + cw - 3, cy, SUB_DIVIDER);
            }

            String tagTxt = Component.translatable(weekly
                    ? "gui.piranport.admiralty.tag_short.weekly"
                    : "gui.piranport.admiralty.tag_short.daily").getString();
            int tagW = font.width(tagTxt);
            g.drawString(font, tagTxt, cx + 6, cy + 6,
                    claimed ? COLOR_DIM : (weekly ? COLOR_GOLD : COLOR_CYAN), false);

            int rewardRightX = cx + cw - 51;
            if (def.rewardTrophy() > 0) {
                String rew = "+" + def.rewardTrophy();
                int rewX = rewardRightX - font.width(rew);
                g.pose().pushPose();
                g.pose().translate(rewX - 11.0F, cy + 4.0F, 0.0F);
                g.pose().scale(0.625F, 0.625F, 1.0F);
                g.renderFakeItem(trophyIcon, 0, 0);
                g.pose().popPose();
                g.drawString(font, rew, rewX, cy + 6, claimed ? NavalGuiTheme.TEXT_MUTED : COLOR_GOLD, false);
                rewardRightX = rewX - 14;
            }
            if (def.rewardTicket() > 0) {
                String rewT = "+" + def.rewardTicket();
                int rewTX = rewardRightX - font.width(rewT);
                g.pose().pushPose();
                g.pose().translate(rewTX - 11.0F, cy + 4.0F, 0.0F);
                g.pose().scale(0.625F, 0.625F, 1.0F);
                g.renderFakeItem(ticketIcon, 0, 0);
                g.pose().popPose();
                g.drawString(font, rewT, rewTX, cy + 6, claimed ? NavalGuiTheme.TEXT_MUTED : COLOR_CYAN, false);
                rewardRightX = rewTX - 14;
            }

            int titleX = cx + 10 + tagW;
            String title = Component.translatable(def.titleKey()).getString();
            g.drawString(font, shorten(title, Math.max(24, rewardRightX - 2 - titleX)), titleX, cy + 6,
                    claimed ? NavalGuiTheme.TEXT_MUTED : (weekly ? COLOR_GOLD : NavalGuiTheme.TEXT_MAIN), false);

            boolean needBp = !claimed && !ready && def.objectiveType() == NpcCommissionDefinition.ObjectiveType.DELIVER_BLUEPRINT;
            int barW = needBp ? 94 : 138;
            int barX = cx + 6;
            int barY = cy + 23;
            g.fill(barX, barY, barX + barW, barY + 5, 0xFF071622);
            float ratio = Mth.clamp(progress / (float) Math.max(1, def.requiredCount()), 0.0F, 1.0F);
            if (ratio > 0.0F) {
                int fillW = Math.max(2, Math.round(barW * ratio));
                g.fill(barX, barY, barX + fillW, barY + 5,
                        ready ? COLOR_GREEN : (claimed ? 0xFF476478 : NavalGuiTheme.ACCENT_CYAN));
            }
            g.drawString(font, progress + "/" + def.requiredCount(), barX + barW + 4, cy + 21,
                    ready ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED, false);
            if (needBp) {
                String bpHint = Component.translatable("gui.piranport.admiralty.need_bp_mainhand").getString();
                g.drawString(font, shorten(bpHint, 76), cx + cw - 50 - Math.min(76, font.width(bpHint)), cy + 21, COLOR_AMBER, false);
            }

            String btnLbl = Component.translatable(claimed ? "gui.piranport.port_ella.claimed"
                    : (isDeliveryType(def.objectiveType()) ? "gui.piranport.port_ella.deliver" : "gui.piranport.port_ella.claim")).getString();
            drawStyledButton(g, cx + cw - 46, cy + 8, 40, 19, btnLbl, ready, ready, false, false);
            ResourceLocation cid = slot.commissionId();
            ui.onClick(cx + cw - 46, cy + 8, 40, 19, ready, true, () -> sendAction(ActionType.CLAIM_COMMISSION, cid));
            ui.tooltip(cx, cy, cw - 48, ch, () -> {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable(def.titleKey()).withStyle(ChatFormatting.GOLD));
                if (!def.descKey().isBlank()) lines.add(Component.translatable(def.descKey()).withStyle(ChatFormatting.WHITE));
                if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.DELIVER_BLUEPRINT) {
                    lines.add(Component.translatable("gui.piranport.commission.hold_blueprint_hint").withStyle(ChatFormatting.AQUA));
                }
                return lines;
            });
        }
        drawThinRail(g, px + PANEL_W - 12, py + 29, 184, list.size(), VISIBLE_COMMISSIONS, scrollOffset);
    }

    private void renderBriefingsTab(GuiGraphics g, int px, int py, PlayerNpcLedgerData.Snapshot snap,
                                    boolean actionsAllowed, int trophyCount) {
        List<NpcBriefingDefinition> briefings = NpcCatalog.briefingsForProfile(NpcCatalog.ADMIRALTY_PROFILE_ID);
        if (briefings.isEmpty()) return;
        if (selectedBriefingId == null || NpcCatalog.briefing(selectedBriefingId).isEmpty()) {
            selectedBriefingId = briefings.getFirst().id();
        }

        int dx = px + 6;
        int dy = py + 6;
        int dw = 88;
        int dh = 210;
        ManufacturingGuiStyle.frame(g, dx, dy, PANEL_W - 12, dh);
        g.fill(dx + dw, dy + 2, dx + dw + 1, dy + dh - 2, SUB_DIVIDER);
        int visibleDocs = 6;
        briefingListScroll = Mth.clamp(briefingListScroll, 0, Math.max(0, briefings.size() - visibleDocs));
        ui.onScroll(dx, dy, dw, dh,
                d -> briefingListScroll = Mth.clamp(briefingListScroll + (d < 0 ? 1 : -1), 0, Math.max(0, briefings.size() - visibleDocs)));

        for (int i = 0; i < Math.min(visibleDocs, briefings.size() - briefingListScroll); i++) {
            int realIdx = briefingListScroll + i;
            NpcBriefingDefinition b = briefings.get(realIdx);
            int iy = dy + 4 + i * 32;
            boolean unlocked = snap.unlockedBriefings().contains(b.id());
            boolean sel = b.id().equals(selectedBriefingId);
            boolean hov = ui.hovered(dx + 2, iy, dw - 2, 29);
            if (sel) {
                g.fill(dx + 2, iy, dx + dw, iy + 29, 0x9E1E5B86);
                g.fill(dx + 2, iy + 1, dx + 4, iy + 28, NavalGuiTheme.ACCENT_CYAN);
            } else if (hov) {
                g.fill(dx + 2, iy, dx + dw, iy + 29, 0x45356B8E);
            }
            if (i > 0 && !sel) {
                g.fill(dx + 5, iy - 2, dx + dw - 3, iy - 1, 0x364E83A3);
            }
            if (unlocked) {
                g.fill(dx + 7, iy + 7, dx + 11, iy + 11, sel ? COLOR_GREEN : COLOR_CYAN);
            } else {
                drawBitmap(g, dx + 6, iy + 5, ICON_LOCK, COLOR_DIM, 0);
            }
            String title = Component.translatable(b.titleKey()).getString();
            g.drawString(font, shorten(title, dw - 19), dx + 15, iy + 6,
                    unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            String sub = unlocked
                    ? Component.translatable("gui.piranport.admiralty.briefing_code", String.format(Locale.ROOT, "%02d", realIdx + 1)).getString()
                    : Component.translatable("gui.piranport.admiralty.briefing_locked_cost", b.unlockCostTrophy()).getString();
            g.drawString(font, shorten(sub, dw - 11), dx + 7, iy + 18, sel ? COLOR_CYAN : COLOR_DIM, false);
            ui.onClick(dx + 2, iy, dw - 2, 29, true, true, () -> {
                selectedBriefingId = b.id();
                scrollOffset = 0;
            });
        }

        int rx = dx + dw + 1;
        int ry = dy;
        int rw = PANEL_W - 14 - dw;
        int rh = dh;
        NpcBriefingDefinition active = NpcCatalog.briefing(selectedBriefingId).orElse(briefings.getFirst());
        boolean unlocked = snap.unlockedBriefings().contains(active.id());

        g.fill(rx, ry + 2, rx + rw, ry + 23, unlocked ? 0x66163B57 : 0x551F3040);
        g.fill(rx + 4, ry + 23, rx + rw - 4, ry + 24, SUB_DIVIDER);
        String stamp = Component.translatable(unlocked
                ? "gui.piranport.admiralty.briefing_archived"
                : "gui.piranport.admiralty.briefing_locked").getString();
        int sw = font.width(stamp);
        int stCol = unlocked ? COLOR_GREEN : COLOR_AMBER;
        int stampX = rx + rw - 6 - sw;
        g.fill(stampX - 6, ry + 10, stampX - 2, ry + 14, stCol);
        g.drawString(font, stamp, stampX, ry + 8, stCol, false);
        String docTitle = Component.translatable(active.titleKey()).getString();
        g.drawString(font, shorten(docTitle, rw - sw - 22), rx + 7, ry + 8,
                unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

        if (!unlocked) {
            int lbx = rx + rw / 2 - 6;
            int lby = ry + 49;
            for (int r = 0; r < ICON_LOCK.length; r++) {
                for (int c = 0; c < ICON_LOCK[r].length(); c++) {
                    if (ICON_LOCK[r].charAt(c) == '#') {
                        g.fill(lbx + c * 2, lby + r * 2, lbx + 2 + c * 2, lby + 2 + r * 2, COLOR_AMBER);
                    }
                }
            }
            UiFrame.drawWrappedText(g, font, Component.translatable("gui.piranport.admiralty.briefing_locked_hint"),
                    rx + 16, ry + 78, rw - 32, 4, 11, NavalGuiTheme.TEXT_MUTED);
            String haveTxt = Component.translatable("gui.piranport.admiralty.trophy_have", trophyCount).getString();
            drawCentered(g, haveTxt, rx + rw / 2, ry + 132, trophyCount >= active.unlockCostTrophy() ? COLOR_GOLD : COLOR_RED);
            boolean canUnlock = actionsAllowed && trophyCount >= active.unlockCostTrophy();
            ui.button(rx + 16, ry + 148, rw - 32, 20,
                    Component.translatable("gui.piranport.admiralty.unlock_briefing", active.unlockCostTrophy()),
                    canUnlock, canUnlock, () -> sendAction(ActionType.UNLOCK_BRIEFING, active.id()));
            return;
        }

        List<StyledLine> lines = new ArrayList<>();
        int textW = rw - 18;
        for (int sIdx = 0; sIdx < active.sectionKeys().size(); sIdx++) {
            String raw = Component.translatable(active.sectionKeys().get(sIdx)).getString();
            if (raw.startsWith("【") && raw.indexOf('】') > 0) {
                int split = raw.indexOf('】') + 1;
                lines.add(new StyledLine(FormattedCharSequence.forward(raw.substring(0, split), net.minecraft.network.chat.Style.EMPTY), COLOR_CYAN));
                String rest = raw.substring(split).stripLeading();
                if (!rest.isEmpty()) {
                    for (var seq : font.split(Component.literal(rest), textW - 4)) {
                        lines.add(new StyledLine(seq, NavalGuiTheme.TEXT_MAIN));
                    }
                }
            } else {
                for (var seq : font.split(Component.literal(raw), textW)) {
                    lines.add(new StyledLine(seq, NavalGuiTheme.TEXT_MAIN));
                }
            }
            if (sIdx + 1 < active.sectionKeys().size()) {
                lines.add(new StyledLine(FormattedCharSequence.EMPTY, NavalGuiTheme.TEXT_MAIN));
            }
        }
        int visibleLines = 17;
        int maxScroll = Math.max(0, lines.size() - visibleLines);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
        ui.onScroll(rx, ry + 24, rw, rh - 24,
                d -> scrollOffset = Mth.clamp(scrollOffset + (d < 0 ? 1 : -1), 0, maxScroll));
        for (int i = 0; i < visibleLines && (scrollOffset + i) < lines.size(); i++) {
            StyledLine sl = lines.get(scrollOffset + i);
            int indent = sl.color() == COLOR_CYAN ? 7 : 10;
            g.drawString(font, sl.text(), rx + indent, ry + 30 + i * 10, sl.color(), false);
        }
        drawThinRail(g, rx + rw - 6, ry + 28, rh - 34, lines.size(), visibleLines, scrollOffset);
    }

    private void renderInfraTab(GuiGraphics g, int px, int py, HarborHubSnapshot hub) {
        int lv = hub.harborLevel();
        int minR = HarborInfrastructureMath.DEFAULT_RADIUS;
        int maxR = HarborInfrastructureMath.maxRadiusForLevel(lv);
        int capR = HarborInfrastructureMath.maxRadiusForLevel(HarborInfrastructureMath.MAX_LEVEL);
        boolean local = !menu.remoteMode() && hub.hasAdmiralty();

        int tx = px + 6;
        int ty = py + 6;
        int tw = PANEL_W - 12;
        g.drawString(font, Component.translatable("gui.piranport.admiralty.level_badge",
                lv, Component.translatable("gui.piranport.admiralty.tier." + lv)), tx + 2, ty + 6, COLOR_GOLD, false);
        for (int step = 0; step <= HarborInfrastructureMath.MAX_LEVEL; step++) {
            int sx = tx + 136 + step * 33;
            boolean filled = step <= lv;
            g.fill(sx, ty + 8, sx + 29, ty + 13, filled ? COLOR_GOLD : 0x8C102638);
            if (step == lv) {
                g.fill(sx, ty + 8, sx + 29, ty + 9, 0xFFF7DA88);
            }
        }

        drawKpiColumn(g, tx + 2, ty + 22, 66, 29, false, "gui.piranport.admiralty.kpi_radius",
                "±" + hub.activeRadius() + "/" + maxR + "m", COLOR_CYAN);
        drawKpiColumn(g, tx + 69, ty + 22, 66, 29, true, "gui.piranport.admiralty.kpi_container_cap",
                hub.boundContainerCount() + "/" + HarborInfrastructureMath.maxBoundContainersForLevel(lv), NavalGuiTheme.TEXT_MAIN);
        drawKpiColumn(g, tx + 136, ty + 22, 66, 29, true, "gui.piranport.admiralty.kpi_expedition_cap",
                Component.translatable("gui.piranport.admiralty.unit_fleet_short",
                        hub.activeExpeditionCount(), HarborInfrastructureMath.maxActiveExpeditionsForLevel(lv)).getString(), COLOR_AMBER);
        drawKpiColumn(g, tx + 203, ty + 22, 65, 29, true, "gui.piranport.admiralty.kpi_history",
                hub.totalExpeditionsCompleted() + "·" + formatCompactMb(hub.totalFuelRefinedMb()), NavalGuiTheme.TEXT_MUTED);
        ui.tooltip(tx + 203, ty + 22, 65, 29, () -> List.of(
                Component.translatable("gui.piranport.admiralty.infra_history",
                        hub.totalExpeditionsCompleted(), hub.totalFuelRefinedMb()).withStyle(ChatFormatting.GRAY)));
        g.fill(tx, ty + 56, tx + tw, ty + 57, SUB_DIVIDER);

        // 改名按钮（EditBox 位于 px+6, py+70, 210×17）
        boolean renameAllowed = hub.hasAdmiralty() && (!menu.remoteMode() || hub.harborLoaded());
        ui.button(px + 220, py + 70, 56, 17, Component.translatable("gui.piranport.admiralty.btn_rename"),
                renameAllowed, false, false, () -> {
                    if (renameBox != null) {
                        NpcNetworking.sendRenameHarbor(menu.containerId, renameBox.getValue());
                        renameBox.setFocused(false);
                    }
                });

        // 领地半径可视化标尺
        int gy = py + 93;
        String rLbl = Component.translatable("gui.piranport.admiralty.radius_title").getString();
        g.drawString(font, rLbl, px + 6, gy + 1, NavalGuiTheme.TEXT_MUTED, false);
        g.drawString(font, "±" + hub.activeRadius() + "m", px + 10 + font.width(rLbl), gy + 1, COLOR_CYAN, false);
        String capHint = Component.translatable("gui.piranport.admiralty.radius_cap_hint", maxR, capR).getString();
        g.drawString(font, shorten(capHint, 150), px + PANEL_W - 6 - Math.min(150, font.width(capHint)), gy + 1, COLOR_DIM, false);

        int by = gy + 12;
        ui.button(px + 6, by, 21, 15, Component.literal("-4"), local && hub.activeRadius() > minR, false, false,
                () -> sendAction(ActionType.ADJUST_HARBOR_RADIUS, PortNpcActionPayload.NONE_ID, Math.max(minR, hub.activeRadius() - 4)));
        ui.button(px + 29, by, 21, 15, Component.literal("-1"), local && hub.activeRadius() > minR, false, false,
                () -> sendAction(ActionType.ADJUST_HARBOR_RADIUS, PortNpcActionPayload.NONE_ID, Math.max(minR, hub.activeRadius() - 1)));

        int barX = px + 55;
        int barY = by + 3;
        int barW = 172;
        int barH = 9;
        int span = Math.max(1, capR - minR);
        int activeW = Math.round((barW - 2) * Mth.clamp((hub.activeRadius() - minR) / (float) span, 0.0F, 1.0F));
        int unlockedW = Math.round((barW - 2) * Mth.clamp((maxR - minR) / (float) span, 0.0F, 1.0F));
        g.fill(barX, barY, barX + barW, barY + barH, 0xFF0A1B29);
        if (activeW > 0) {
            g.fillGradient(barX + 1, barY + 1, barX + 1 + activeW, barY + barH - 1, 0xFF4BD2EF, 0xFF158FBD);
        }
        for (int hx = barX + 1 + unlockedW; hx < barX + barW - 1; hx += 5) {
            g.fill(hx, barY + 1, Math.min(hx + 2, barX + barW - 1), barY + barH - 1, 0xFF1D3344);
        }
        for (int s = 1; s < HarborInfrastructureMath.MAX_LEVEL; s++) {
            int tickX = barX + Math.round(barW * (s / (float) HarborInfrastructureMath.MAX_LEVEL));
            g.fill(tickX, barY, tickX + 1, barY + barH, 0xFFBBD0DB);
        }
        ManufacturingGuiStyle.outline(g, barX, barY, barW, barH, NavalGuiTheme.DIVIDER);

        ui.button(px + 232, by, 21, 15, Component.literal("+1"), local && hub.activeRadius() < maxR, false, false,
                () -> sendAction(ActionType.ADJUST_HARBOR_RADIUS, PortNpcActionPayload.NONE_ID, Math.min(maxR, hub.activeRadius() + 1)));
        ui.button(px + 255, by, 21, 15, Component.literal("+4"), local && hub.activeRadius() < maxR, false, false,
                () -> sendAction(ActionType.ADJUST_HARBOR_RADIUS, PortNpcActionPayload.NONE_ID, Math.min(maxR, hub.activeRadius() + 4)));

        // 直出式 3×2 扩建建材托盘（对齐船坞：单凹框直排，缺料仅铺无边暗红底 #50313B）
        int my = py + 127;
        ManufacturingGuiStyle.frame(g, px + 6, my, PANEL_W - 12, 61);
        boolean maxed = lv >= HarborInfrastructureMath.MAX_LEVEL;
        if (maxed) {
            drawCentered(g, Component.translatable("gui.piranport.admiralty.max_tier_banner").getString(),
                    px + PANEL_W / 2, my + 27, COLOR_GOLD);
        } else {
            g.drawString(font, Component.translatable("gui.piranport.admiralty.upgrade_cost_for", lv + 1),
                    px + 11, my + 4, COLOR_GOLD, false);
            String deduct = Component.translatable("gui.piranport.admiralty.upgrade_deduct_hint").getString();
            g.drawString(font, shorten(deduct, 120), px + PANEL_W - 11 - Math.min(120, font.width(deduct)), my + 4, COLOR_DIM, false);
            g.fill(px + 10, my + 15, px + PANEL_W - 10, my + 16, SUB_DIVIDER);

            var costs = HarborInfrastructureMath.upgradeCostsForNextLevel(lv);
            boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
            for (int i = 0; i < Math.min(6, costs.size()); i++) {
                var c = costs.get(i);
                Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
                ItemStack stack = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
                int have = item == Items.AIR ? 0 : countPlayerItem(item);
                boolean ok = creative || have >= c.count();
                int mx = px + 11 + (i % 3) * 87;
                int mY = my + 19 + (i / 3) * 20;
                if (!ok) {
                    g.fill(mx, mY, mx + 83, mY + 18, 0xFF50313B);
                }
                if (!stack.isEmpty()) g.renderFakeItem(stack, mx + 2, mY + 1);
                String cnt = have + "/" + c.count();
                g.drawString(font, shorten(cnt, 60), mx + 21, mY + 5, ok ? COLOR_GREEN : COLOR_RED, false);
                Component itemName = item == Items.AIR ? Component.literal(c.itemId().toString()) : item.getDescription();
                ui.tooltip(mx, mY, 83, 18, () -> List.of(
                        itemName.copy().append(" " + have + "/" + c.count()).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED)));
            }
        }

        // 底栏操作：扩建、港区常载开关与红褐警示注销三段分离
        boolean affordable = !maxed && canAffordUpgrade(lv);
        boolean canUpgrade = local && affordable;
        String upLabel = Component.translatable(maxed
                ? "gui.piranport.admiralty.btn_max_level"
                : "gui.piranport.admiralty.btn_upgrade", lv + 1).getString();
        drawStyledButton(g, px + 6, py + 195, 110, 20, upLabel, canUpgrade, canUpgrade, !maxed && local && affordable, false);
        ui.onClick(px + 6, py + 195, 110, 20, canUpgrade, true,
                () -> sendAction(ActionType.UPGRADE_HARBOR, PortNpcActionPayload.NONE_ID));
        if (!maxed && !canUpgrade) {
            ui.tooltip(px + 6, py + 195, 110, 20, () -> buildUpgradeTooltip(lv));
        }

        boolean chunkOn = hub.chunkLoadingEnabled();
        boolean serverAllowed = hub.serverChunkLoadingAllowed();
        boolean canToggleChunk = hub.hasAdmiralty() && !hub.unowned()
                && (hub.isOwner() || isClientOp()) && (chunkOn || serverAllowed);
        String chunkLabel = Component.translatable(chunkOn
                ? "gui.piranport.admiralty.btn_chunkload_on"
                : "gui.piranport.admiralty.btn_chunkload_off").getString();
        drawStyledButton(g, px + 120, py + 195, 90, 20, chunkLabel, canToggleChunk, chunkOn, !chunkOn && canToggleChunk, false);
        ui.onClick(px + 120, py + 195, 90, 20, canToggleChunk, true,
                () -> sendAction(ActionType.TOGGLE_HARBOR_CHUNK_LOADING, PortNpcActionPayload.NONE_ID));
        int coveredChunks = com.lex0v0.piranport.content.harbor.HarborChunkLoadManager
                .countCoveredChunks(hub.admiraltyPos(), hub.activeRadius());
        ui.tooltip(px + 120, py + 195, 90, 20, () -> {
            List<Component> lines = new ArrayList<>(4);
            lines.add(Component.translatable(chunkOn
                    ? "gui.piranport.harbor.chunkload_tip_title_on"
                    : "gui.piranport.harbor.chunkload_tip_title_off")
                    .withStyle(chunkOn ? ChatFormatting.GREEN : ChatFormatting.GOLD));
            lines.add(Component.translatable("gui.piranport.harbor.chunkload_tip_chunks", coveredChunks)
                    .withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("gui.piranport.harbor.chunkload_tip_online_only")
                    .withStyle(ChatFormatting.GRAY));
            if (!serverAllowed && !chunkOn) {
                lines.add(Component.translatable("message.piranport.harbor.chunkload_disabled_by_server").withStyle(ChatFormatting.RED));
            } else if (hub.unowned()) {
                lines.add(Component.translatable("message.piranport.harbor.chunkload_requires_owner").withStyle(ChatFormatting.RED));
            } else if (!hub.isOwner() && !isClientOp()) {
                lines.add(Component.translatable("message.piranport.admiralty.owner_only").withStyle(ChatFormatting.RED));
            }
            return lines;
        });

        boolean canDeregister = hub.hasAdmiralty() && hub.isOwner();
        long nowMs = net.minecraft.Util.getMillis();
        if (canDeregister && actionConfirm.isArmed("deregister", nowMs)) {
            String cLbl = Component.translatable("gui.piranport.ui.confirm_deregister", actionConfirm.secondsLeft(nowMs)).getString();
            ui.confirmButton(px + 214, py + 195, 62, 20, cLbl, NavalGuiTheme.FONT_SMALL, () -> {
                actionConfirm.clear();
                sendAction(ActionType.DEREGISTER_HARBOR, PortNpcActionPayload.NONE_ID);
            });
        } else {
            String deregLabel = Component.translatable("gui.piranport.admiralty.btn_deregister").getString();
            drawStyledButton(g, px + 214, py + 195, 62, 20, deregLabel, canDeregister, false, false, true);
            ui.onClick(px + 214, py + 195, 62, 20, canDeregister, true, () -> actionConfirm.arm("deregister", nowMs));
        }
        if (!hub.isOwner()) {
            ui.tooltip(px + 214, py + 195, 62, 20, () -> List.of(
                    Component.translatable("message.piranport.admiralty.deregister_forbidden").withStyle(ChatFormatting.YELLOW)));
        }
    }

    private void renderSecretaryPickerModal(GuiGraphics g, int x, int y, @Nullable ResourceLocation currentShipId) {
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 260.0F);
        g.fill(x + 1, y + 1, x + WIN_W - 1, y + WIN_H - 1, 0xA807111A);

        int mw = 204;
        int mh = 180;
        int mx = x + (WIN_W - mw) / 2;
        int my = y + (WIN_H - mh) / 2;
        // UiHitRecorder 逆序命中：先注册最底层全屏关闭区，再注册弹窗拦截底板，最后注册行按钮与返回钮。
        ui.onClick(0, 0, this.width, this.height, true, true, () -> pickerOpen = false);
        ui.onClick(mx, my, mw, mh, true, true, () -> {});
        ManufacturingGuiStyle.modal(g, mx, my, mw, mh);
        ManufacturingGuiStyle.outline(g, mx, my, mw, mh, NavalGuiTheme.ACCENT_CYAN);
        g.drawString(font, Component.translatable("gui.piranport.admiralty.picker_title"), mx + 8, my + 7, NavalGuiTheme.TEXT_MAIN, false);
        g.fill(mx + 6, my + 19, mx + mw - 6, my + 20, 0xFF326485);

        List<SecretaryCandidate> candidates = collectSecretaryCandidates();
        if (candidates.isEmpty()) {
            UiFrame.drawWrappedText(g, font, Component.translatable("gui.piranport.admiralty.picker_empty"),
                    mx + 14, my + 68, mw - 28, 3, 11, NavalGuiTheme.TEXT_MUTED);
        } else {
            int maxScroll = Math.max(0, candidates.size() - VISIBLE_PICKER_ROWS);
            pickerScroll = Mth.clamp(pickerScroll, 0, maxScroll);
            ui.onScroll(mx, my + 20, mw, mh - 46,
                    d -> pickerScroll = Mth.clamp(pickerScroll + (d < 0 ? 1 : -1), 0, maxScroll));
            int rowW = maxScroll > 0 ? mw - 20 : mw - 14;
            for (int i = 0; i < Math.min(VISIBLE_PICKER_ROWS, candidates.size() - pickerScroll); i++) {
                SecretaryCandidate cand = candidates.get(pickerScroll + i);
                int ry = my + 24 + i * 21;
                boolean current = cand.def().id().equals(currentShipId);
                boolean hov = ui.hovered(mx + 7, ry, rowW, 19);
                g.fillGradient(mx + 7, ry, mx + 7 + rowW, ry + 19,
                        current ? NavalGuiTheme.TITLE_TOP : (hov ? NavalGuiTheme.BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP),
                        current ? NavalGuiTheme.TITLE_BOTTOM : (hov ? NavalGuiTheme.BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM));
                ManufacturingGuiStyle.outline(g, mx + 7, ry, rowW, 19,
                        (current || hov) ? NavalGuiTheme.ACCENT_CYAN : ManufacturingGuiStyle.EDGE);
                g.renderFakeItem(cand.icon(), mx + 9, ry + 1);
                String typeName = Component.translatable(cand.def().type().translationKey()).getString();
                String tag = current ? Component.translatable("gui.piranport.admiralty.picker_current").getString()
                        : (cand.equipped() ? Component.translatable("gui.piranport.admiralty.picker_equipped").getString() : "");
                String meta = tag.isEmpty() ? typeName : (typeName + " · " + tag);
                int metaW = font.width(meta);
                String name = Component.translatable(cand.def().translationKey()).getString();
                g.drawString(font, shorten(name, Math.max(24, rowW - metaW - 28)), mx + 28, ry + 5, NavalGuiTheme.TEXT_MAIN, false);
                g.drawString(font, meta, mx + 7 + rowW - 5 - metaW, ry + 5,
                        current ? COLOR_GOLD : (cand.equipped() ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED), false);
                ResourceLocation shipId = cand.def().id();
                ui.onClick(mx + 7, ry, rowW, 19, true, true, () -> {
                    sendAction(ActionType.SET_SECRETARY, shipId);
                    pickerOpen = false;
                });
            }
            if (maxScroll > 0) {
                drawThinRail(g, mx + mw - 10, my + 24, 124, candidates.size(), VISIBLE_PICKER_ROWS, pickerScroll);
            }
        }

        ui.button(mx + (mw - 76) / 2, my + mh - 23, 76, 16,
                Component.translatable("gui.piranport.admiralty.picker_back"), true, false, () -> pickerOpen = false);
        g.pose().popPose();
    }

    private List<SecretaryCandidate> collectSecretaryCandidates() {
        Map<ResourceLocation, SecretaryCandidate> map = new LinkedHashMap<>();
        var self = ClientRiggingCache.self();
        if (self.hasCore() && self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID && self.shipId().isPresent()) {
            ResourceLocation id = self.shipId().get();
            ShipDefinition def = ShipDefinitions.byId(id);
            if (def != null) {
                map.put(id, new SecretaryCandidate(def, RiggingCoreRules.create(id), true));
            }
        }
        var player = minecraft != null ? minecraft.player : null;
        if (player != null) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (RiggingCoreRules.status(stack) != RiggingCoreRules.IdentityStatus.VALID) continue;
                ShipDefinition def = RiggingCoreRules.definition(stack).orElse(null);
                if (def != null && !map.containsKey(def.id())) {
                    map.put(def.id(), new SecretaryCandidate(def, stack.copyWithCount(1), false));
                }
            }
        }
        return List.copyOf(map.values());
    }

    private List<PlayerNpcLedgerData.CommissionSlotState> filteredSortedCommissions(
            PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed) {
        List<PlayerNpcLedgerData.CommissionSlotState> base = switch (commissionFilter) {
            case 1 -> new ArrayList<>(snap.dailyCommissions());
            case 2 -> new ArrayList<>(snap.weeklyCommissions());
            default -> combinedCommissions(snap);
        };
        base.sort(Comparator.comparingInt(slot -> {
            if (slot.claimed()) return 2;
            var def = NpcCatalog.commission(slot.commissionId()).orElse(null);
            return (actionsAllowed && def != null && currentCommissionProgress(slot, def) >= def.requiredCount()) ? 0 : 1;
        }));
        return base;
    }

    private static ItemStack facilityIcon(HarborFacilityType type) {
        return switch (type) {
            case SHOP -> new ItemStack(ModBlocks.HARBOR_SHOP.get());
            case ENGINEERING -> new ItemStack(ModBlocks.ENGINEERING_BUREAU.get());
            case CANTEEN -> new ItemStack(ModBlocks.HARBOR_CANTEEN.get());
            case ACADEMY -> new ItemStack(ModBlocks.HARBOR_ACADEMY.get());
            case ADMIRALTY -> new ItemStack(ModBlocks.ADMIRALTY.get());
        };
    }

    private static String facilityDescription(HarborFacilityType type, boolean present, HarborHubSnapshot hub) {
        if (type == HarborFacilityType.CANTEEN && present) {
            var cuisine = NpcCatalog.canteenCuisine(hub.activeCuisineId()).orElse(null);
            if (cuisine != null && !cuisine.titleKey().isBlank()) {
                return Component.translatable("gui.piranport.admiralty.hub_canteen_desc",
                        Component.translatable(cuisine.titleKey()), hub.activeCanteenSupplyPoints()).getString();
            }
        }
        return Component.translatable("gui.piranport.admiralty.hub_desc." + type.id()).getString();
    }

    private void drawKpiColumn(GuiGraphics g, int x, int y, int w, int h, boolean leftSeparator,
                               String labelKey, String value, int valCol) {
        if (leftSeparator) {
            g.fill(x - 1, y + 5, x, y + h - 5, SUB_DIVIDER);
        }
        drawCentered(g, shorten(Component.translatable(labelKey).getString(), w - 4), x + w / 2, y + 4, COLOR_DIM);
        drawCentered(g, shorten(value, w - 4), x + w / 2, y + h - 12, valCol);
    }

    private void drawStyledButton(GuiGraphics g, int x, int y, int w, int h, String label,
                                  boolean enabled, boolean greenAccent, boolean blueAccent, boolean warn) {
        boolean hov = enabled && ui.hovered(x, y, w, h);
        int top = !enabled ? ManufacturingGuiStyle.DISABLED_TOP
                : (warn ? (hov ? 0xFF93464B : COLOR_WARN_TOP)
                : (greenAccent ? (hov ? 0xFF358761 : 0xFF2B6F50)
                : (blueAccent ? (hov ? 0xFF3594CC : NavalGuiTheme.TITLE_TOP)
                : (hov ? NavalGuiTheme.BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP))));
        int bot = !enabled ? ManufacturingGuiStyle.DISABLED_BOTTOM
                : (warn ? (hov ? 0xFF5F2B30 : COLOR_WARN_BOT)
                : (greenAccent ? (hov ? 0xFF215D42 : 0xFF1A4B35)
                : (blueAccent ? (hov ? 0xFF1D6296 : NavalGuiTheme.TITLE_BOTTOM)
                : (hov ? NavalGuiTheme.BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM))));
        int bd = !enabled ? 0xFF2A465C
                : (warn ? COLOR_WARN_EDGE : (greenAccent ? COLOR_GREEN
                : ((blueAccent || hov) ? NavalGuiTheme.ACCENT_CYAN : ManufacturingGuiStyle.EDGE)));
        int tc = !enabled ? 0xFF6F879A : (warn ? 0xFFF7DADA : (greenAccent ? 0xFFE9FAEE : NavalGuiTheme.TEXT_MAIN));
        g.fillGradient(x, y, x + w, y + h, top, bot);
        ManufacturingGuiStyle.outline(g, x, y, w, h, bd);
        if (enabled) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2,
                    warn ? 0xFFA95A5F : (greenAccent ? 0xFF5FB88C : (blueAccent ? 0xFF56B4E6 : 0xFF658BA5)));
        }
        drawCentered(g, shorten(label, w - 6), x + w / 2, y + (h - 8) / 2, tc);
    }

    private void drawThinRail(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        UiFrame.ThinScrollbarDrag rail = pickerOpen ? pickerRail : scrollRail;
        rail.sync(x, y, h, visible, total);
        rail.render(g, rawMouseX() / screenScale(), rawMouseY() / screenScale(), scroll);
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        UiFrame.ThinScrollbarDrag rail = pickerOpen ? pickerRail : scrollRail;
        int cur = pickerOpen ? pickerScroll : scrollOffset;
        int next = rail.mouseClicked(smx, smy, button, cur);
        if (next >= 0) {
            if (pickerOpen) pickerScroll = next; else scrollOffset = next;
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseDragged(double smx, double smy, int button, double dx, double dy) {
        UiFrame.ThinScrollbarDrag rail = pickerOpen ? pickerRail : scrollRail;
        int next = rail.mouseDragged(smy, button);
        if (next >= 0) {
            if (pickerOpen) pickerScroll = next; else scrollOffset = next;
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseReleased(double smx, double smy, int button) {
        return pickerRail.mouseReleased(button) || scrollRail.mouseReleased(button);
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

    private String shorten(String text, int maxW) {
        if (maxW <= 0) return "";
        if (font.width(text) <= maxW) return text;
        return font.plainSubstrByWidth(text, Math.max(0, maxW - font.width("…"))) + "…";
    }

    private static String formatCompactMb(long mb) {
        long safe = Math.max(0L, mb);
        if (safe < 1000L) return safe + "";
        if (safe < 1_000_000L) return (safe / 1000L) + "k";
        return String.format(Locale.ROOT, "%.1fM", safe / 1_000_000.0);
    }

    private List<Component> buildUpgradeTooltip(int lv) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.piranport.admiralty.upgrade_cost_header").withStyle(ChatFormatting.GOLD));
        for (var c : HarborInfrastructureMath.upgradeCostsForNextLevel(lv)) {
            Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
            int have = item == Items.AIR ? 0 : countPlayerItem(item);
            Component name = item == Items.AIR ? Component.literal(c.itemId().toString()) : item.getDescription();
            lines.add(Component.literal(" · ").append(name).append(have + "/" + c.count())
                    .withStyle(have >= c.count() ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        if (menu.remoteMode()) {
            lines.add(Component.translatable("message.piranport.admiralty.local_only").withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }

    private static boolean canAffordUpgrade(int currentLevel) {
        var player = Minecraft.getInstance().player;
        if (player == null) return false;
        if (player.isCreative()) return true;
        for (var c : HarborInfrastructureMath.upgradeCostsForNextLevel(currentLevel)) {
            Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
            if (item == Items.AIR || countPlayerItem(item) < c.count()) return false;
        }
        return true;
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, TAB_X, TAB_Y, TAB_KEYS.length, TAB_W, TAB_H, TAB_STRIDE);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (pickerOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            pickerOpen = false;
            return true;
        }
        if (activeTab == TAB_INFRA && !pickerOpen && renameBox != null && renameBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                playClick();
                NpcNetworking.sendRenameHarbor(menu.containerId, renameBox.getValue());
                renameBox.setFocused(false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                renameBox.setFocused(false);
                return true;
            }
            if (renameBox.keyPressed(keyCode, scanCode, modifiers) || renameBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static int currentCommissionProgress(PlayerNpcLedgerData.CommissionSlotState slot, NpcCommissionDefinition def) {
        if (slot.claimed()) return def.requiredCount();
        var player = Minecraft.getInstance().player;
        if (player == null) return slot.progress();
        return switch (def.objectiveType()) {
            case DELIVER_ITEM -> {
                Item target = BuiltInRegistries.ITEM.getOptional(def.target()).orElse(Items.AIR);
                yield target == Items.AIR ? 0 : Math.min(def.requiredCount(), countPlayerItem(target));
            }
            case DELIVER_ITEM_TAG -> {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, def.target());
                yield Math.min(def.requiredCount(),
                        countPlayerMatching(s -> s.is(tag), item -> item.builtInRegistryHolder().is(tag)));
            }
            case DELIVER_BLUEPRINT -> {
                ItemStack main = player.getMainHandItem();
                yield BlueprintRules.isValid(main) ? Math.min(def.requiredCount(), main.getCount()) : 0;
            }
            default -> slot.progress();
        };
    }

    private static boolean isDeliveryType(NpcCommissionDefinition.ObjectiveType type) {
        return type == NpcCommissionDefinition.ObjectiveType.DELIVER_ITEM
                || type == NpcCommissionDefinition.ObjectiveType.DELIVER_ITEM_TAG
                || type == NpcCommissionDefinition.ObjectiveType.DELIVER_BLUEPRINT;
    }

    private static List<PlayerNpcLedgerData.CommissionSlotState> combinedCommissions(PlayerNpcLedgerData.Snapshot snap) {
        List<PlayerNpcLedgerData.CommissionSlotState> list = new ArrayList<>();
        list.addAll(snap.dailyCommissions());
        list.addAll(snap.weeklyCommissions());
        return list;
    }
}
