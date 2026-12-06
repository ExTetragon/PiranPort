package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.harbor.ClientHarborOverlayState;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.menu.AdmiraltyMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 提督府主控界面（384×236 等比缩放）：港区中枢一键跳转 + 秘书舰身份投影与 25×25×25 边界开关 + 日常/周常委托 + 调查简报直购。
public final class AdmiraltyScreen extends AbstractHarborScreen<AdmiraltyMenu> {
    private static final int TAB_HUB = 0;
    private static final int TAB_COMMISSIONS = 1;
    private static final int TAB_BRIEFINGS = 2;
    private static final int TAB_INFRA = 3;
    private static final int TAB_COUNT = 4;
    private static final int TAB_W = 62;

    private static final int LIST_X = RIGHT_X + 5;
    private static final int LIST_Y = RIGHT_Y + 23;
    private static final int LIST_W = RIGHT_W - 10;
    private static final int LIST_H = RIGHT_H - 27;
    private static final int ROW_H = 22;
    private static final int VISIBLE_ROWS = 4;

    private static final HarborFacilityType[] HUB_CARDS = {
            HarborFacilityType.SHOP,
            HarborFacilityType.ENGINEERING,
            HarborFacilityType.CANTEEN,
            HarborFacilityType.ACADEMY
    };

    private int activeTab = TAB_HUB;
    private int scrollOffset = 0;
    private ResourceLocation selectedBriefingId = null;
    private EditBox renameBox;
    private String lastSyncedCustomName = null;

    public AdmiraltyScreen(AdmiraltyMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();
        int boxX = leftPos + LIST_X;
        int boxY = topPos + LIST_Y + 38;
        renameBox = new EditBox(font, boxX, boxY, 186, 15,
                Component.translatable("gui.piranport.admiralty.rename_hint"));
        renameBox.setMaxLength(HarborInfrastructureMath.MAX_NAME_LENGTH);
        renameBox.setHint(Component.translatable("gui.piranport.admiralty.rename_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        renameBox.setVisible(activeTab == TAB_INFRA);
        String curName = NpcNetworking.clientSnapshot().harbor().customName();
        renameBox.setValue(curName);
        lastSyncedCustomName = curName;
        addRenderableWidget(renameBox);
    }

    @Override
    protected Component windowTitle() {
        HarborHubSnapshot hub = NpcNetworking.clientSnapshot().harbor();
        Component base = hub.customName().isEmpty()
                ? Component.translatable("gui.piranport.admiralty.title")
                : Component.literal(hub.customName());
        return hub.hasAdmiralty()
                ? base.copy().append(Component.literal(" · Lv." + hub.harborLevel()))
                : base;
    }

    @Override
    protected boolean showSummonButton() {
        return !menu.remoteMode() && NpcNetworking.clientSnapshot().harbor().secretaryShipId() != null;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean actionsAllowed = liveCooldownSec == 0;

        renderHarborChrome(g, style, mouseX, mouseY, snap);

        // 左侧：秘书舰 3D 预览 + 余额/委托统计 + 本地控制按钮 + 5 阶段主线问候台词
        NavalGuiTheme.drawPanel(g, style, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H);
        ResourceLocation secShipId = snap.harbor().secretaryShipId();
        LivingEntity preview = ClientNpcPreviewCache.secretary(secShipId);
        renderScaledPortrait(g, style, x + LEFT_X + 5, y + LEFT_Y + 5, LEFT_W - 10, 74,
                preview, Component.translatable("gui.piranport.admiralty.no_secretary_short"));

        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        int statY = y + LEFT_Y + 82;
        g.fill(x + LEFT_X + 4, statY, x + LEFT_X + LEFT_W - 4, statY + 1, NavalGuiTheme.DIVIDER);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.trophy_balance", trophyCount),
                x + LEFT_X + 6, statY + 4, COLOR_GOLD, false);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.commissions_done", snap.totalCommissionsCompleted()),
                x + LEFT_X + 6, statY + 14, NavalGuiTheme.TEXT_MUTED, false);

        // 秘书舰任命/撤销与 25×25×25 边界开关（远程模式灰态禁用）
        int btnY1 = statY + 26;
        boolean localOnly = !menu.remoteMode();
        NavalGuiTheme.drawButton(g, font, style, x + LEFT_X + 5, btnY1, 56, 13,
                Component.translatable("gui.piranport.admiralty.btn_appoint"),
                inRect(mouseX, mouseY, x + LEFT_X + 5, btnY1, 56, 13), localOnly, false);
        NavalGuiTheme.drawButton(g, font, style, x + LEFT_X + 63, btnY1, 28, 13,
                Component.translatable("gui.piranport.admiralty.btn_clear"),
                inRect(mouseX, mouseY, x + LEFT_X + 63, btnY1, 28, 13), localOnly && secShipId != null, false);

        int btnY2 = btnY1 + 15;
        ClientHarborOverlayState.updateRadiusIfVisible(menu.anchorPos(), snap.harbor().activeRadius());
        boolean boundaryOn = ClientHarborOverlayState.isVisibleFor(menu.anchorPos());
        NavalGuiTheme.drawButton(g, font, style, x + LEFT_X + 5, btnY2, LEFT_W - 10, 13,
                Component.translatable(boundaryOn
                        ? "gui.piranport.admiralty.btn_boundary_on"
                        : "gui.piranport.admiralty.btn_boundary_off"),
                inRect(mouseX, mouseY, x + LEFT_X + 5, btnY2, LEFT_W - 10, 13), localOnly, boundaryOn);

        int speechTop = btnY2 + 16;
        g.fill(x + LEFT_X + 4, speechTop - 2, x + LEFT_X + LEFT_W - 4, speechTop - 1, NavalGuiTheme.DIVIDER);
        Component greeting = resolveGreetingText(snap);
        List<FormattedCharSequence> lines = font.split(greeting, LEFT_W - 12);
        for (int i = 0; i < Math.min(5, lines.size()); i++) {
            g.drawString(font, lines.get(i), x + LEFT_X + 6, speechTop + 1 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }

        // 右侧 4 页签：港区中枢 / 舰队委托 / 调查简报 / 港区基建
        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        String[] tabKeys = {
                "gui.piranport.admiralty.tab.hub",
                "gui.piranport.admiralty.tab.commissions",
                "gui.piranport.admiralty.tab.briefings",
                "gui.piranport.admiralty.tab.infra"
        };
        for (int i = 0; i < TAB_COUNT; i++) {
            int tx = x + RIGHT_X + 5 + i * (TAB_W + 2);
            int ty = y + RIGHT_Y + 4;
            NavalGuiTheme.drawTab(g, font, style, tx, ty, TAB_W, 16,
                    Component.translatable(tabKeys[i]), activeTab == i, inRect(mouseX, mouseY, tx, ty, TAB_W, 16));
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (renameBox != null) {
            boolean showInfra = activeTab == TAB_INFRA;
            renameBox.setVisible(showInfra);
            String curName = snap.harbor().customName();
            if (!renameBox.isFocused() && !curName.equals(lastSyncedCustomName)) {
                renameBox.setValue(curName);
                lastSyncedCustomName = curName;
            }
        }

        if (activeTab == TAB_HUB) {
            renderHubTab(g, style, x, y, mouseX, mouseY, snap);
        } else if (activeTab == TAB_COMMISSIONS) {
            renderCommissionsTab(g, style, x, y, mouseX, mouseY, snap, actionsAllowed);
        } else if (activeTab == TAB_BRIEFINGS) {
            renderBriefingsTab(g, style, x, y, mouseX, mouseY, snap, actionsAllowed, trophyCount);
        } else {
            renderInfraTab(g, style, x, y, mouseX, mouseY, snap);
        }
    }

    private void renderInfraTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap) {
        HarborHubSnapshot hub = snap.harbor();
        int lx = x + LIST_X;
        int ly = y + LIST_Y;
        int lv = hub.harborLevel();
        int maxR = HarborInfrastructureMath.maxRadiusForLevel(lv);
        int maxContainers = HarborInfrastructureMath.maxBoundContainersForLevel(lv);
        int maxExpeditions = HarborInfrastructureMath.maxActiveExpeditionsForLevel(lv);

        Component badge = Component.translatable("gui.piranport.admiralty.level_badge",
                lv, Component.translatable("gui.piranport.admiralty.tier." + lv));
        g.drawString(font, badge, lx, ly + 2, COLOR_GOLD, false);

        Component summary = Component.translatable("gui.piranport.admiralty.infra_summary",
                hub.boundContainerCount(), hub.activeExpeditionCount());
        g.drawString(font, summary, lx + LIST_W - font.width(summary), ly + 2, COLOR_CYAN, false);

        g.drawString(font, Component.translatable("gui.piranport.admiralty.infra_stats",
                maxContainers, maxExpeditions), lx, ly + 14, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font, Component.translatable("gui.piranport.admiralty.infra_history",
                hub.totalExpeditionsCompleted(), hub.totalFuelRefinedMb()), lx, ly + 25, NavalGuiTheme.TEXT_MUTED, false);

        int renX = lx + 190;
        int renY = ly + 38;
        NavalGuiTheme.drawButton(g, font, style, renX, renY, 66, 15,
                Component.translatable("gui.piranport.admiralty.btn_rename"),
                inRect(mouseX, mouseY, renX, renY, 66, 15), hub.hasAdmiralty(), false);

        int radY = ly + 57;
        g.drawString(font, Component.translatable("gui.piranport.admiralty.radius_label",
                hub.activeRadius(), maxR), lx, radY + 3, NavalGuiTheme.TEXT_MAIN, false);
        boolean local = !menu.remoteMode() && hub.hasAdmiralty();
        boolean canDec = local && hub.activeRadius() > HarborInfrastructureMath.DEFAULT_RADIUS;
        boolean canInc = local && hub.activeRadius() < maxR;
        int minusX = lx + LIST_W - 40;
        int plusX = lx + LIST_W - 18;
        NavalGuiTheme.drawButton(g, font, style, minusX, radY, 18, 14,
                Component.literal("-"), inRect(mouseX, mouseY, minusX, radY, 18, 14), canDec, false);
        NavalGuiTheme.drawButton(g, font, style, plusX, radY, 18, 14,
                Component.literal("+"), inRect(mouseX, mouseY, plusX, radY, 18, 14), canInc, false);

        int actY = ly + 75;
        boolean maxed = lv >= HarborInfrastructureMath.MAX_LEVEL;
        boolean canUpgrade = local && !maxed;
        Component upLabel = maxed
                ? Component.translatable("gui.piranport.admiralty.btn_max_level")
                : Component.translatable("gui.piranport.admiralty.btn_upgrade", lv + 1);
        NavalGuiTheme.drawButton(g, font, style, lx, actY, 146, 16,
                upLabel, inRect(mouseX, mouseY, lx, actY, 146, 16), canUpgrade, canUpgrade && canAffordUpgrade(lv));

        boolean canDereg = hub.hasAdmiralty() && hub.isOwner();
        int derX = lx + 152;
        NavalGuiTheme.drawButton(g, font, style, derX, actY, 104, 16,
                Component.translatable("gui.piranport.admiralty.btn_deregister"),
                inRect(mouseX, mouseY, derX, actY, 104, 16), canDereg, false);
    }

    private boolean canAffordUpgrade(int currentLevel) {
        var player = Minecraft.getInstance().player;
        if (player == null) return false;
        if (player.isCreative()) return true;
        for (var c : HarborInfrastructureMath.upgradeCostsForNextLevel(currentLevel)) {
            Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
            if (item == Items.AIR || countPlayerItem(item) < c.count()) return false;
        }
        return true;
    }

    private void renderHubTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap) {
        int mask = snap.harbor().facilitiesMask();
        int cardW = 125;
        int cardH = 42;
        for (int i = 0; i < HUB_CARDS.length; i++) {
            HarborFacilityType type = HUB_CARDS[i];
            int col = i % 2;
            int row = i / 2;
            int cx = x + LIST_X + col * (cardW + 6);
            int cy = y + LIST_Y + 2 + row * (cardH + 6);
            boolean present = type.implemented() && type.isPresentIn(mask);
            boolean hov = inRect(mouseX, mouseY, cx, cy, cardW, cardH);

            NavalGuiTheme.drawListRow(g, style, cx, cy, cardW, cardH, present, present && hov, hov);
            int dotColor = present ? COLOR_GREEN : (type.implemented() ? 0xFF6B7F8F : COLOR_ORANGE);
            g.fill(cx + 6, cy + 7, cx + 10, cy + 11, dotColor);

            Component name = Component.translatable(type.titleKey());
            g.drawString(font, font.plainSubstrByWidth(name.getString(), cardW - 20), cx + 14, cy + 5,
                    present ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            Component sub = !type.implemented()
                    ? Component.translatable("gui.piranport.admiralty.facility_coming_soon")
                    : (present
                            ? Component.translatable("gui.piranport.admiralty.facility_online")
                            : Component.translatable("gui.piranport.admiralty.facility_missing"));
            g.drawString(font, font.plainSubstrByWidth(sub.getString(), cardW - 12), cx + 6, cy + 20,
                    present ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED, false);

            if (present) {
                Component enter = Component.translatable("gui.piranport.admiralty.facility_enter");
                g.drawString(font, enter, cx + cardW - 6 - font.width(enter), cy + 30, COLOR_GOLD, false);
            }
        }
    }

    private void renderCommissionsTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed) {
        List<PlayerNpcLedgerData.CommissionSlotState> all = combinedCommissions(snap);
        int maxScroll = Math.max(0, all.size() - VISIBLE_ROWS);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= all.size()) break;
            PlayerNpcLedgerData.CommissionSlotState slot = all.get(idx);
            NpcCommissionDefinition def = NpcCatalog.commission(slot.commissionId()).orElse(null);
            if (def == null) continue;

            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            boolean rowHover = inRect(mouseX, mouseY, rx, ry, LIST_W, ROW_H);
            int progress = currentCommissionProgress(slot, def);
            boolean ready = actionsAllowed && !slot.claimed() && progress >= def.requiredCount();
            NavalGuiTheme.drawListRow(g, style, rx, ry, LIST_W, ROW_H, !slot.claimed(), ready, rowHover);

            String tagKey = def.cycleType() == NpcCommissionDefinition.CycleType.WEEKLY
                    ? "gui.piranport.admiralty.tag.weekly" : "gui.piranport.admiralty.tag.daily";
            String titleStr = Component.translatable(tagKey).getString() + " "
                    + Component.translatable(def.titleKey()).getString();
            g.drawString(font, font.plainSubstrByWidth(titleStr, 154), rx + 5, ry + 3,
                    slot.claimed() ? NavalGuiTheme.TEXT_MUTED
                            : (def.cycleType() == NpcCommissionDefinition.CycleType.WEEKLY ? COLOR_GOLD : NavalGuiTheme.TEXT_MAIN),
                    false);

            String progStr = progress + "/" + def.requiredCount() + "  → +" + def.rewardTrophy();
            g.drawString(font, progStr, rx + 5, ry + 13, ready ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED, false);

            int btnX = rx + LIST_W - 48;
            int btnY = ry + 3;
            boolean btnHover = inRect(mouseX, mouseY, btnX, btnY, 44, 16);
            Component btnLabel = slot.claimed()
                    ? Component.translatable("gui.piranport.port_ella.claimed")
                    : (isDeliveryType(def.objectiveType())
                            ? Component.translatable("gui.piranport.port_ella.deliver")
                            : Component.translatable("gui.piranport.port_ella.claim"));
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, 44, 16, btnLabel, btnHover, ready, ready);
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + LIST_Y, LIST_H - 2, all.size(), VISIBLE_ROWS, scrollOffset);
    }

    private void renderBriefingsTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed, int trophyCount) {
        List<NpcBriefingDefinition> briefings = NpcCatalog.briefingsForProfile(NpcCatalog.ADMIRALTY_PROFILE_ID);
        if (briefings.isEmpty()) return;
        if (selectedBriefingId == null || NpcCatalog.briefing(selectedBriefingId).isEmpty()) {
            selectedBriefingId = briefings.getFirst().id();
        }

        int sideW = 84;
        for (int i = 0; i < Math.min(4, briefings.size()); i++) {
            NpcBriefingDefinition b = briefings.get(i);
            int bx = x + LIST_X;
            int by = y + LIST_Y + i * 23;
            boolean sel = b.id().equals(selectedBriefingId);
            boolean hov = inRect(mouseX, mouseY, bx, by, sideW, 21);
            boolean unlocked = snap.unlockedBriefings().contains(b.id());
            NavalGuiTheme.drawListRow(g, style, bx, by, sideW, 21, unlocked, sel, hov);
            String prefix = unlocked ? "● " : "○ ";
            String name = font.plainSubstrByWidth(prefix + Component.translatable(b.titleKey()).getString(), sideW - 8);
            g.drawString(font, name, bx + 4, by + 7, unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
        }

        int docX = x + LIST_X + sideW + 4;
        int docY = y + LIST_Y;
        int docW = LIST_W - sideW - 4;
        int docH = LIST_H - 2;
        NavalGuiTheme.drawPanel(g, style, docX, docY, docW, docH);

        NpcBriefingDefinition active = NpcCatalog.briefing(selectedBriefingId).orElse(briefings.getFirst());
        boolean unlocked = snap.unlockedBriefings().contains(active.id());
        if (!unlocked) {
            List<FormattedCharSequence> locked = font.split(
                    Component.translatable("gui.piranport.admiralty.briefing_locked_hint"), docW - 10);
            for (int i = 0; i < Math.min(5, locked.size()); i++) {
                g.drawString(font, locked.get(i), docX + 5, docY + 8 + i * 10, COLOR_ORANGE, false);
            }
            int btnX = docX + 8;
            int btnY = docY + docH - 22;
            int btnW = docW - 16;
            boolean canUnlock = actionsAllowed && trophyCount >= active.unlockCostTrophy();
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, btnW, 16,
                    Component.translatable("gui.piranport.admiralty.unlock_briefing", active.unlockCostTrophy()),
                    inRect(mouseX, mouseY, btnX, btnY, btnW, 16), canUnlock, canUnlock);
            return;
        }

        List<FormattedCharSequence> bodyLines = new ArrayList<>();
        for (String secKey : active.sectionKeys()) {
            bodyLines.addAll(font.split(Component.translatable(secKey), docW - 10));
        }
        int visibleLines = (docH - 8) / 10;
        int maxScroll = Math.max(0, bodyLines.size() - visibleLines);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
        for (int i = 0; i < visibleLines && (scrollOffset + i) < bodyLines.size(); i++) {
            g.drawString(font, bodyLines.get(scrollOffset + i), docX + 5, docY + 4 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }
    }

    @Override
    protected void renderHarborTooltips(GuiGraphics g, int smx, int smy, int screenX, int screenY) {
        int x = leftPos;
        int y = topPos;
        int btnY1 = y + LEFT_Y + 82 + 26;
        if (menu.remoteMode() && inRect(smx, smy, x + LEFT_X + 5, btnY1, LEFT_W - 10, 30)) {
            g.renderComponentTooltip(font, List.of(
                    Component.translatable("message.piranport.admiralty.local_only").withStyle(ChatFormatting.YELLOW)),
                    screenX, screenY);
            return;
        }
        if (activeTab == TAB_INFRA) {
            HarborHubSnapshot hub = NpcNetworking.clientSnapshot().harbor();
            int lx = x + LIST_X;
            int actY = y + LIST_Y + 75;
            if (inRect(smx, smy, lx, actY, 146, 16) && hub.harborLevel() < HarborInfrastructureMath.MAX_LEVEL) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("gui.piranport.admiralty.upgrade_cost_header").withStyle(ChatFormatting.GOLD));
                for (var c : HarborInfrastructureMath.upgradeCostsForNextLevel(hub.harborLevel())) {
                    Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
                    int have = item == Items.AIR ? 0 : countPlayerItem(item);
                    Component name = item == Items.AIR ? Component.literal(c.itemId().toString()) : item.getDescription();
                    ChatFormatting color = have >= c.count() ? ChatFormatting.GREEN : ChatFormatting.RED;
                    lines.add(Component.literal(" • ").append(name).append(" " + have + "/" + c.count()).withStyle(color));
                }
                if (menu.remoteMode()) {
                    lines.add(Component.translatable("message.piranport.admiralty.local_only").withStyle(ChatFormatting.YELLOW));
                }
                g.renderComponentTooltip(font, lines, screenX, screenY);
                return;
            }
            if (inRect(smx, smy, lx + 152, actY, 104, 16) && !hub.isOwner()) {
                g.renderComponentTooltip(font, List.of(
                        Component.translatable("message.piranport.admiralty.deregister_forbidden").withStyle(ChatFormatting.YELLOW)),
                        screenX, screenY);
                return;
            }
        }
        if (activeTab == TAB_COMMISSIONS) {
            PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
            List<PlayerNpcLedgerData.CommissionSlotState> all = combinedCommissions(snap);
            for (int i = 0; i < VISIBLE_ROWS; i++) {
                int idx = scrollOffset + i;
                if (idx >= all.size()) break;
                int rx = x + LIST_X;
                int ry = y + LIST_Y + i * (ROW_H + 1);
                if (!inRect(smx, smy, rx, ry, LIST_W - 50, ROW_H)) continue;
                NpcCommissionDefinition def = NpcCatalog.commission(all.get(idx).commissionId()).orElse(null);
                if (def == null) return;
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable(def.titleKey()).withStyle(ChatFormatting.GOLD));
                if (!def.descKey().isBlank()) {
                    lines.add(Component.translatable(def.descKey()).withStyle(ChatFormatting.WHITE));
                }
                if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.DELIVER_BLUEPRINT) {
                    lines.add(Component.translatable("gui.piranport.commission.hold_blueprint_hint").withStyle(ChatFormatting.AQUA));
                }
                g.renderComponentTooltip(font, lines, screenX, screenY);
                return;
            }
        }
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        if (button != 0) return false;
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();

        // 左侧本地控制按钮
        int btnY1 = y + LEFT_Y + 82 + 26;
        if (!menu.remoteMode()) {
            if (inRect(smx, smy, x + LEFT_X + 5, btnY1, 56, 13)) {
                playClick();
                NpcNetworking.sendAction(menu.containerId,
                        PortNpcActionPayload.ActionType.SET_SECRETARY, NpcTransactionService.EQUIPPED_CORE_SENTINEL);
                return true;
            }
            if (inRect(smx, smy, x + LEFT_X + 63, btnY1, 28, 13) && snap.harbor().secretaryShipId() != null) {
                playClick();
                NpcNetworking.sendAction(menu.containerId,
                        PortNpcActionPayload.ActionType.CLEAR_SECRETARY, PortNpcActionPayload.NONE_ID);
                return true;
            }
            if (inRect(smx, smy, x + LEFT_X + 5, btnY1 + 15, LEFT_W - 10, 13)) {
                playClick();
                ClientHarborOverlayState.toggle(menu.anchorPos(), snap.harbor().activeRadius());
                return true;
            }
        }

        // 右侧 4 页签
        for (int i = 0; i < TAB_COUNT; i++) {
            int tx = x + RIGHT_X + 5 + i * (TAB_W + 2);
            int ty = y + RIGHT_Y + 4;
            if (inRect(smx, smy, tx, ty, TAB_W, 16)) {
                activeTab = i;
                scrollOffset = 0;
                if (renameBox != null) {
                    renameBox.setVisible(activeTab == TAB_INFRA);
                    if (activeTab != TAB_INFRA) {
                        renameBox.setFocused(false);
                    } else {
                        String curName = snap.harbor().customName();
                        renameBox.setValue(curName);
                        lastSyncedCustomName = curName;
                    }
                }
                playClick();
                return true;
            }
        }

        if (activeTab == TAB_HUB) {
            int mask = snap.harbor().facilitiesMask();
            int cardW = 125;
            int cardH = 42;
            for (int i = 0; i < HUB_CARDS.length; i++) {
                HarborFacilityType type = HUB_CARDS[i];
                int cx = x + LIST_X + (i % 2) * (cardW + 6);
                int cy = y + LIST_Y + 2 + (i / 2) * (cardH + 6);
                if (inRect(smx, smy, cx, cy, cardW, cardH) && type.implemented() && type.isPresentIn(mask)) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.SWITCH_FACILITY, type.actionId());
                    return true;
                }
            }
        } else if (activeTab == TAB_COMMISSIONS) {
            List<PlayerNpcLedgerData.CommissionSlotState> all = combinedCommissions(snap);
            for (int i = 0; i < VISIBLE_ROWS; i++) {
                int idx = scrollOffset + i;
                if (idx >= all.size()) break;
                int rx = x + LIST_X;
                int ry = y + LIST_Y + i * (ROW_H + 1);
                if (inRect(smx, smy, rx + LIST_W - 48, ry + 3, 44, 16)) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.CLAIM_COMMISSION, all.get(idx).commissionId());
                    return true;
                }
            }
        } else if (activeTab == TAB_BRIEFINGS) {
            List<NpcBriefingDefinition> briefings = NpcCatalog.briefingsForProfile(NpcCatalog.ADMIRALTY_PROFILE_ID);
            int sideW = 84;
            for (int i = 0; i < Math.min(4, briefings.size()); i++) {
                int bx = x + LIST_X;
                int by = y + LIST_Y + i * 23;
                if (inRect(smx, smy, bx, by, sideW, 21)) {
                    selectedBriefingId = briefings.get(i).id();
                    scrollOffset = 0;
                    playClick();
                    return true;
                }
            }
            if (selectedBriefingId != null && !snap.unlockedBriefings().contains(selectedBriefingId)) {
                int docX = x + LIST_X + sideW + 4;
                int docY = y + LIST_Y;
                int docW = LIST_W - sideW - 4;
                int docH = LIST_H - 2;
                if (inRect(smx, smy, docX + 8, docY + docH - 22, docW - 16, 16)) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.UNLOCK_BRIEFING, selectedBriefingId);
                    return true;
                }
            }
        } else if (activeTab == TAB_INFRA) {
            HarborHubSnapshot hub = snap.harbor();
            int lx = x + LIST_X;
            int ly = y + LIST_Y;
            if (inRect(smx, smy, lx + 190, ly + 38, 66, 15) && hub.hasAdmiralty() && renameBox != null) {
                playClick();
                NpcNetworking.sendRenameHarbor(menu.containerId, renameBox.getValue());
                renameBox.setFocused(false);
                return true;
            }
            if (!menu.remoteMode() && hub.hasAdmiralty()) {
                int radY = ly + 57;
                int maxR = HarborInfrastructureMath.maxRadiusForLevel(hub.harborLevel());
                if (inRect(smx, smy, lx + LIST_W - 40, radY, 18, 14)
                        && hub.activeRadius() > HarborInfrastructureMath.DEFAULT_RADIUS) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId, PortNpcActionPayload.ActionType.ADJUST_HARBOR_RADIUS,
                            PortNpcActionPayload.NONE_ID, hub.activeRadius() - 1);
                    return true;
                }
                if (inRect(smx, smy, lx + LIST_W - 18, radY, 18, 14) && hub.activeRadius() < maxR) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId, PortNpcActionPayload.ActionType.ADJUST_HARBOR_RADIUS,
                            PortNpcActionPayload.NONE_ID, hub.activeRadius() + 1);
                    return true;
                }
                if (inRect(smx, smy, lx, ly + 75, 146, 16)
                        && hub.harborLevel() < HarborInfrastructureMath.MAX_LEVEL) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId, PortNpcActionPayload.ActionType.UPGRADE_HARBOR,
                            PortNpcActionPayload.NONE_ID);
                    return true;
                }
            }
            if (inRect(smx, smy, lx + 152, ly + 75, 104, 16) && hub.hasAdmiralty() && hub.isOwner()) {
                playClick();
                NpcNetworking.sendAction(menu.containerId, PortNpcActionPayload.ActionType.DEREGISTER_HARBOR,
                        PortNpcActionPayload.NONE_ID);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activeTab == TAB_INFRA && renameBox != null && renameBox.isFocused()) {
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                playClick();
                NpcNetworking.sendRenameHarbor(menu.containerId, renameBox.getValue());
                renameBox.setFocused(false);
                return true;
            }
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                renameBox.setFocused(false);
                return true;
            }
            if (renameBox.keyPressed(keyCode, scanCode, modifiers) || renameBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        if (inRect(smx, smy, leftPos + RIGHT_X, topPos + RIGHT_Y, RIGHT_W, RIGHT_H)) {
            scrollOffset = Math.max(0, scrollOffset - (scrollY > 0 ? 1 : -1));
            return true;
        }
        return false;
    }

    private Component resolveGreetingText(PlayerNpcLedgerData.Snapshot snap) {
        NpcProfileDefinition profile = NpcCatalog.profile(NpcCatalog.ADMIRALTY_PROFILE_ID).orElse(null);
        if (profile == null || profile.greetingStages().isEmpty()) {
            return Component.translatable("npc.piranport.admiralty.greeting.no_core");
        }
        boolean hasCore = ClientRiggingCache.self().hasCore() || countPlayerItem(ModItems.RIGGING_CORE.get()) > 0;
        for (var stage : profile.greetingStages()) {
            if (stage.requireHasCore() != null && stage.requireHasCore() != hasCore) continue;
            if (stage.requireItemId() != null) {
                Item req = BuiltInRegistries.ITEM.getOptional(stage.requireItemId()).orElse(Items.AIR);
                if (req == Items.AIR || countPlayerItem(req) <= 0) continue;
            }
            if (stage.requireUnlockedBriefing() != null
                    && !snap.unlockedBriefings().contains(stage.requireUnlockedBriefing())) {
                continue;
            }
            if (snap.totalCommissionsCompleted() < stage.minCommissionsCompleted()) continue;
            return Component.translatable(stage.textKey());
        }
        return Component.translatable("npc.piranport.admiralty.greeting.no_core");
    }

    private int countPlayerItem(Item item) {
        var player = Minecraft.getInstance().player;
        if (player == null || item == null || item == Items.AIR) return 0;
        return InventoryUtil.countMatching(player.getInventory(), s -> s.is(item));
    }

    private int currentCommissionProgress(PlayerNpcLedgerData.CommissionSlotState slot, NpcCommissionDefinition def) {
        if (slot.claimed()) return def.requiredCount();
        var player = Minecraft.getInstance().player;
        if (player == null) return slot.progress();
        return switch (def.objectiveType()) {
            case DELIVER_ITEM -> {
                Item target = BuiltInRegistries.ITEM.getOptional(def.target()).orElse(Items.AIR);
                yield target == Items.AIR ? 0 : Math.min(def.requiredCount(),
                        InventoryUtil.countMatching(player.getInventory(), s -> s.is(target)));
            }
            case DELIVER_ITEM_TAG -> {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, def.target());
                yield Math.min(def.requiredCount(),
                        InventoryUtil.countMatching(player.getInventory(), s -> s.is(tag)));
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
