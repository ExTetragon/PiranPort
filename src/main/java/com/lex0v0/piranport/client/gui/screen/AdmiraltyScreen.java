package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.harbor.ClientHarborOverlayState;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

// 提督府主控界面（384×236 等比缩放）：港区中枢一键跳转 + 秘书舰身份投影与边界开关 + 委托 + 简报 + 港区基建。
public final class AdmiraltyScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int TAB_HUB = 0;
    private static final int TAB_COMMISSIONS = 1;
    private static final int TAB_BRIEFINGS = 2;
    private static final int TAB_INFRA = 3;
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
    private static final String[] TAB_KEYS = {
            "gui.piranport.admiralty.tab.hub",
            "gui.piranport.admiralty.tab.commissions",
            "gui.piranport.admiralty.tab.briefings",
            "gui.piranport.admiralty.tab.infra"
    };

    private int activeTab = TAB_HUB;
    private int scrollOffset = 0;
    private ResourceLocation selectedBriefingId = null;
    private EditBox renameBox;
    private String lastSyncedCustomName = null;

    public AdmiraltyScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();
        renameBox = new EditBox(font, leftPos + LIST_X, topPos + LIST_Y + 38, 186, 15,
                Component.translatable("gui.piranport.admiralty.rename_hint"));
        renameBox.setMaxLength(HarborInfrastructureMath.MAX_NAME_LENGTH);
        renameBox.setHint(Component.translatable("gui.piranport.admiralty.rename_hint").withStyle(ChatFormatting.DARK_GRAY));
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
                ? Component.translatable("gui.piranport.admiralty.title") : Component.literal(hub.customName());
        return hub.hasAdmiralty() ? base.copy().append(Component.literal(" · Lv." + hub.harborLevel())) : base;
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
        boolean actionsAllowed = menu.remoteMode() || NpcNetworking.liveClientCooldownSeconds() == 0;

        renderHarborChrome(g, style, mouseX, mouseY, snap);

        ResourceLocation secShipId = snap.harbor().secretaryShipId();
        int statY = renderPortraitSidebar(g, style, 74, ClientNpcPreviewCache.secretary(secShipId),
                Component.translatable("gui.piranport.admiralty.no_secretary_short"));

        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        g.drawString(font, Component.translatable("gui.piranport.port_ella.trophy_balance", trophyCount),
                x + LEFT_X + 6, statY + 4, COLOR_GOLD, false);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.commissions_done", snap.totalCommissionsCompleted()),
                x + LEFT_X + 6, statY + 14, NavalGuiTheme.TEXT_MUTED, false);

        int btnY1 = statY + 26;
        boolean localOnly = !menu.remoteMode();
        ui.button(x + LEFT_X + 5, btnY1, 56, 13, Component.translatable("gui.piranport.admiralty.btn_appoint"),
                localOnly, false, false, () -> sendAction(ActionType.SET_SECRETARY, NpcTransactionService.EQUIPPED_CORE_SENTINEL));
        ui.button(x + LEFT_X + 63, btnY1, 28, 13, Component.translatable("gui.piranport.admiralty.btn_clear"),
                localOnly && secShipId != null, false, false, () -> sendAction(ActionType.CLEAR_SECRETARY, PortNpcActionPayload.NONE_ID));

        int btnY2 = btnY1 + 15;
        ClientHarborOverlayState.updateRadiusIfVisible(menu.anchorPos(), snap.harbor().activeRadius());
        boolean boundaryOn = ClientHarborOverlayState.isVisibleFor(menu.anchorPos());
        ui.button(x + LEFT_X + 5, btnY2, LEFT_W - 10, 13,
                Component.translatable(boundaryOn ? "gui.piranport.admiralty.btn_boundary_on" : "gui.piranport.admiralty.btn_boundary_off"),
                localOnly, boundaryOn, false, () -> ClientHarborOverlayState.toggle(menu.anchorPos(), snap.harbor().activeRadius()));
        if (menu.remoteMode()) {
            ui.tooltip(x + LEFT_X + 5, btnY1, LEFT_W - 10, 30, () -> List.of(
                    Component.translatable("message.piranport.admiralty.local_only").withStyle(ChatFormatting.YELLOW)));
        }

        boolean hasCore = ClientRiggingCache.self().hasCore() || countPlayerItem(ModItems.RIGGING_CORE.get()) > 0;
        renderSpeechBox(g, btnY2 + 16,
                resolveProfileGreeting(NpcCatalog.ADMIRALTY_PROFILE_ID, "npc.piranport.admiralty.greeting.no_core", snap, hasCore), 5, 1);

        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        ui.onScroll(x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H,
                dy -> scrollOffset = Math.max(0, scrollOffset - (dy > 0 ? 1 : -1)));

        for (int i = 0; i < TAB_KEYS.length; i++) {
            int tabIdx = i;
            ui.tab(x + RIGHT_X + 5 + i * (TAB_W + 2), y + RIGHT_Y + 4, TAB_W, 16,
                    Component.translatable(TAB_KEYS[i]), activeTab == i, true, () -> {
                        activeTab = tabIdx;
                        scrollOffset = 0;
                        syncRenameBoxOnTabSwitch(snap.harbor().customName());
                    });
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (renameBox != null) {
            renameBox.setVisible(activeTab == TAB_INFRA);
            String curName = snap.harbor().customName();
            if (!renameBox.isFocused() && !curName.equals(lastSyncedCustomName)) {
                renameBox.setValue(curName);
                lastSyncedCustomName = curName;
            }
        }

        switch (activeTab) {
            case TAB_HUB -> renderHubTab(g, x, y, snap);
            case TAB_COMMISSIONS -> renderCommissionsTab(g, x, y, snap, actionsAllowed);
            case TAB_BRIEFINGS -> renderBriefingsTab(g, style, x, y, snap, actionsAllowed, trophyCount);
            default -> renderInfraTab(g, x, y, snap.harbor());
        }
    }

    private void syncRenameBoxOnTabSwitch(String curName) {
        if (renameBox == null) return;
        boolean show = activeTab == TAB_INFRA;
        renameBox.setVisible(show);
        if (!show) {
            renameBox.setFocused(false);
        } else {
            renameBox.setValue(curName);
            lastSyncedCustomName = curName;
        }
    }

    private void renderInfraTab(GuiGraphics g, int x, int y, HarborHubSnapshot hub) {
        int lx = x + LIST_X, ly = y + LIST_Y;
        int lv = hub.harborLevel();
        int maxR = HarborInfrastructureMath.maxRadiusForLevel(lv);

        g.drawString(font, Component.translatable("gui.piranport.admiralty.level_badge",
                lv, Component.translatable("gui.piranport.admiralty.tier." + lv)), lx, ly + 2, COLOR_GOLD, false);
        Component summary = Component.translatable("gui.piranport.admiralty.infra_summary",
                hub.boundContainerCount(), hub.activeExpeditionCount());
        g.drawString(font, summary, lx + LIST_W - font.width(summary), ly + 2, COLOR_CYAN, false);

        g.drawString(font, Component.translatable("gui.piranport.admiralty.infra_stats",
                HarborInfrastructureMath.maxBoundContainersForLevel(lv),
                HarborInfrastructureMath.maxActiveExpeditionsForLevel(lv)), lx, ly + 14, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font, Component.translatable("gui.piranport.admiralty.infra_history",
                hub.totalExpeditionsCompleted(), hub.totalFuelRefinedMb()), lx, ly + 25, NavalGuiTheme.TEXT_MUTED, false);

        ui.button(lx + 190, ly + 38, 66, 15, Component.translatable("gui.piranport.admiralty.btn_rename"),
                hub.hasAdmiralty(), false, false, () -> {
                    if (renameBox != null) {
                        NpcNetworking.sendRenameHarbor(menu.containerId, renameBox.getValue());
                        renameBox.setFocused(false);
                    }
                });

        int radY = ly + 57;
        g.drawString(font, Component.translatable("gui.piranport.admiralty.radius_label",
                hub.activeRadius(), maxR), lx, radY + 3, NavalGuiTheme.TEXT_MAIN, false);
        boolean local = !menu.remoteMode() && hub.hasAdmiralty();
        ui.button(lx + LIST_W - 40, radY, 18, 14, Component.literal("-"),
                local && hub.activeRadius() > HarborInfrastructureMath.DEFAULT_RADIUS, false, false,
                () -> sendAction(ActionType.ADJUST_HARBOR_RADIUS, PortNpcActionPayload.NONE_ID, hub.activeRadius() - 1));
        ui.button(lx + LIST_W - 18, radY, 18, 14, Component.literal("+"),
                local && hub.activeRadius() < maxR, false, false,
                () -> sendAction(ActionType.ADJUST_HARBOR_RADIUS, PortNpcActionPayload.NONE_ID, hub.activeRadius() + 1));

        int actY = ly + 75;
        boolean maxed = lv >= HarborInfrastructureMath.MAX_LEVEL;
        boolean canUpgrade = local && !maxed;
        Component upLabel = maxed
                ? Component.translatable("gui.piranport.admiralty.btn_max_level")
                : Component.translatable("gui.piranport.admiralty.btn_upgrade", lv + 1);
        ui.button(lx, actY, 146, 16, upLabel, canUpgrade, canUpgrade && canAffordUpgrade(lv), false,
                () -> sendAction(ActionType.UPGRADE_HARBOR, PortNpcActionPayload.NONE_ID));
        if (!maxed) {
            ui.tooltip(lx, actY, 146, 16, () -> buildUpgradeTooltip(lv));
        }

        ui.button(lx + 152, actY, 104, 16, Component.translatable("gui.piranport.admiralty.btn_deregister"),
                hub.hasAdmiralty() && hub.isOwner(), false, false,
                () -> sendAction(ActionType.DEREGISTER_HARBOR, PortNpcActionPayload.NONE_ID));
        if (!hub.isOwner()) {
            ui.tooltip(lx + 152, actY, 104, 16, () -> List.of(
                    Component.translatable("message.piranport.admiralty.deregister_forbidden").withStyle(ChatFormatting.YELLOW)));
        }
    }

    private List<Component> buildUpgradeTooltip(int lv) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.piranport.admiralty.upgrade_cost_header").withStyle(ChatFormatting.GOLD));
        for (var c : HarborInfrastructureMath.upgradeCostsForNextLevel(lv)) {
            Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
            int have = item == Items.AIR ? 0 : countPlayerItem(item);
            Component name = item == Items.AIR ? Component.literal(c.itemId().toString()) : item.getDescription();
            lines.add(Component.literal(" • ").append(name).append(" " + have + "/" + c.count())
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

    private void renderHubTab(GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap) {
        int mask = snap.harbor().facilitiesMask();
        int cardW = 125, cardH = 42;
        for (int i = 0; i < HUB_CARDS.length; i++) {
            HarborFacilityType type = HUB_CARDS[i];
            int cx = x + LIST_X + (i % 2) * (cardW + 6);
            int cy = y + LIST_Y + 2 + (i / 2) * (cardH + 6);
            boolean present = type.implemented() && type.isPresentIn(mask);
            ui.row(cx, cy, cardW, cardH, present, present && ui.hovered(cx, cy, cardW, cardH), present, false,
                    () -> sendAction(ActionType.SWITCH_FACILITY, type.actionId()));

            int dotColor = present ? COLOR_GREEN : (type.implemented() ? 0xFF6B7F8F : COLOR_ORANGE);
            g.fill(cx + 6, cy + 7, cx + 10, cy + 11, dotColor);
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(type.titleKey()).getString(), cardW - 20),
                    cx + 14, cy + 5, present ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            Component sub = Component.translatable(!type.implemented() ? "gui.piranport.admiralty.facility_coming_soon"
                    : (present ? "gui.piranport.admiralty.facility_online" : "gui.piranport.admiralty.facility_missing"));
            g.drawString(font, font.plainSubstrByWidth(sub.getString(), cardW - 12), cx + 6, cy + 20,
                    present ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED, false);
            if (present) {
                Component enter = Component.translatable("gui.piranport.admiralty.facility_enter");
                g.drawString(font, enter, cx + cardW - 6 - font.width(enter), cy + 30, COLOR_GOLD, false);
            }
        }
    }

    private void renderCommissionsTab(GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed) {
        List<PlayerNpcLedgerData.CommissionSlotState> all = combinedCommissions(snap);
        scrollOffset = Mth.clamp(scrollOffset, 0, Math.max(0, all.size() - VISIBLE_ROWS));

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= all.size()) break;
            PlayerNpcLedgerData.CommissionSlotState slot = all.get(idx);
            NpcCommissionDefinition def = NpcCatalog.commission(slot.commissionId()).orElse(null);
            if (def == null) continue;

            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            int progress = currentCommissionProgress(slot, def);
            boolean ready = actionsAllowed && !slot.claimed() && progress >= def.requiredCount();
            ui.row(rx, ry, LIST_W, ROW_H, !slot.claimed(), ready, null);
            ui.tooltip(rx, ry, LIST_W - 50, ROW_H, () -> {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable(def.titleKey()).withStyle(ChatFormatting.GOLD));
                if (!def.descKey().isBlank()) lines.add(Component.translatable(def.descKey()).withStyle(ChatFormatting.WHITE));
                if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.DELIVER_BLUEPRINT) {
                    lines.add(Component.translatable("gui.piranport.commission.hold_blueprint_hint").withStyle(ChatFormatting.AQUA));
                }
                return lines;
            });

            boolean weekly = def.cycleType() == NpcCommissionDefinition.CycleType.WEEKLY;
            String titleStr = Component.translatable(weekly ? "gui.piranport.admiralty.tag.weekly" : "gui.piranport.admiralty.tag.daily").getString()
                    + " " + Component.translatable(def.titleKey()).getString();
            g.drawString(font, font.plainSubstrByWidth(titleStr, 154), rx + 5, ry + 3,
                    slot.claimed() ? NavalGuiTheme.TEXT_MUTED : (weekly ? COLOR_GOLD : NavalGuiTheme.TEXT_MAIN), false);
            g.drawString(font, progress + "/" + def.requiredCount() + "  → +" + def.rewardTrophy(),
                    rx + 5, ry + 13, ready ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED, false);

            Component btnLabel = Component.translatable(slot.claimed() ? "gui.piranport.port_ella.claimed"
                    : (isDeliveryType(def.objectiveType()) ? "gui.piranport.port_ella.deliver" : "gui.piranport.port_ella.claim"));
            ui.button(rx + LIST_W - 48, ry + 3, 44, 16, btnLabel, ready, ready,
                    () -> sendAction(ActionType.CLAIM_COMMISSION, slot.commissionId()));
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + LIST_Y, LIST_H - 2, all.size(), VISIBLE_ROWS, scrollOffset);
    }

    private void renderBriefingsTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y,
            PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed, int trophyCount) {
        List<NpcBriefingDefinition> briefings = NpcCatalog.briefingsForProfile(NpcCatalog.ADMIRALTY_PROFILE_ID);
        if (briefings.isEmpty()) return;
        if (selectedBriefingId == null || NpcCatalog.briefing(selectedBriefingId).isEmpty()) {
            selectedBriefingId = briefings.getFirst().id();
        }

        int sideW = 84;
        for (int i = 0; i < Math.min(4, briefings.size()); i++) {
            NpcBriefingDefinition b = briefings.get(i);
            int bx = x + LIST_X, by = y + LIST_Y + i * 23;
            boolean unlocked = snap.unlockedBriefings().contains(b.id());
            ui.row(bx, by, sideW, 21, unlocked, b.id().equals(selectedBriefingId), true, true, () -> {
                selectedBriefingId = b.id();
                scrollOffset = 0;
            });
            String name = font.plainSubstrByWidth((unlocked ? "● " : "○ ") + Component.translatable(b.titleKey()).getString(), sideW - 8);
            g.drawString(font, name, bx + 4, by + 7, unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
        }

        int docX = x + LIST_X + sideW + 4, docY = y + LIST_Y;
        int docW = LIST_W - sideW - 4, docH = LIST_H - 2;
        NavalGuiTheme.drawPanel(g, style, docX, docY, docW, docH);

        NpcBriefingDefinition active = NpcCatalog.briefing(selectedBriefingId).orElse(briefings.getFirst());
        if (!snap.unlockedBriefings().contains(active.id())) {
            UiFrame.drawWrappedText(g, font, Component.translatable("gui.piranport.admiralty.briefing_locked_hint"),
                    docX + 5, docY + 8, docW - 10, 5, 10, COLOR_ORANGE);
            boolean canUnlock = actionsAllowed && trophyCount >= active.unlockCostTrophy();
            ui.button(docX + 8, docY + docH - 22, docW - 16, 16,
                    Component.translatable("gui.piranport.admiralty.unlock_briefing", active.unlockCostTrophy()),
                    canUnlock, canUnlock, () -> sendAction(ActionType.UNLOCK_BRIEFING, active.id()));
            return;
        }

        List<FormattedCharSequence> bodyLines = new ArrayList<>();
        for (String secKey : active.sectionKeys()) {
            bodyLines.addAll(font.split(Component.translatable(secKey), docW - 10));
        }
        int visibleLines = (docH - 8) / 10;
        scrollOffset = Mth.clamp(scrollOffset, 0, Math.max(0, bodyLines.size() - visibleLines));
        for (int i = 0; i < visibleLines && (scrollOffset + i) < bodyLines.size(); i++) {
            g.drawString(font, bodyLines.get(scrollOffset + i), docX + 5, docY + 4 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activeTab == TAB_INFRA && renameBox != null && renameBox.isFocused()) {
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
                yield target == Items.AIR ? 0 : Math.min(def.requiredCount(),
                        InventoryUtil.countMatching(player.getInventory(), s -> s.is(target)));
            }
            case DELIVER_ITEM_TAG -> {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, def.target());
                yield Math.min(def.requiredCount(), InventoryUtil.countMatching(player.getInventory(), s -> s.is(tag)));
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
