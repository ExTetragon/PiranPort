package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.entity.npc.PortYubariEntity;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.menu.EngineeringBureauMenu;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 夕张工程局复合界面（384×236，双页签：「工程局」5分支20节点横排四卡零滚动 + 「定向整备」4★/5★筛选与多材料整备）。
public final class EngineeringBureauScreen extends AbstractContainerScreen<EngineeringBureauMenu> {
    private static final int TAB_TECH = 0;
    private static final int TAB_REQUISITION = 1;

    private static final int LEFT_X = 8;
    private static final int LEFT_Y = 25;
    private static final int LEFT_W = 96;
    private static final int LEFT_H = 203;

    private static final int RIGHT_X = 110;
    private static final int RIGHT_Y = 25;
    private static final int RIGHT_W = 266;
    private static final int RIGHT_H = 120;

    private static final int REQ_LIST_X = RIGHT_X + 5;
    private static final int REQ_LIST_Y = RIGHT_Y + 38;
    private static final int REQ_LIST_W = RIGHT_W - 12;
    private static final int REQ_ROW_H = 24;
    private static final int REQ_VISIBLE_ROWS = 3;

    private static final int COLOR_CYAN = 0xFF78D8FF;
    private static final int COLOR_GOLD = 0xFFF2C85B;
    private static final int COLOR_GREEN = 0xFF8ACB98;
    private static final int COLOR_RED = 0xFFEC7979;
    private static final int COLOR_PURPLE = 0xFFC882F5;
    private static final int COLOR_ORANGE = 0xFFEDB05D;

    private int activeTab = TAB_TECH;
    private EngineeringBranch activeBranch = EngineeringBranch.GENERAL_READINESS;
    private NavalTier requisitionTierFilter = NavalTier.T2;
    private int requisitionScroll = 0;

    public EngineeringBureauScreen(EngineeringBureauMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = EngineeringBureauMenu.GUI_WIDTH;
        this.imageHeight = EngineeringBureauMenu.GUI_HEIGHT;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // 标题与物品栏均由海军蓝主题层统一绘制。
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        boolean yubariSnap = NpcCatalog.YUBARI_PROFILE_ID.equals(snap.anchorProfileId());
        boolean npcAlive = yubariSnap && snap.npcAlive();
        int liveCooldownSec = yubariSnap ? NpcNetworking.liveClientCooldownSeconds() : 0;

        // 1. 高精海军蓝窗口 + 斜切标题带 + 「传召」与「×」
        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth,
                Component.translatable("gui.piranport.engineering_bureau.title"));

        int summonX = x + imageWidth - 64;
        int summonY = y + 3;
        boolean summonHover = inRect(mouseX, mouseY, summonX, summonY, 42, 14);
        String summonText = liveCooldownSec > 0
                ? liveCooldownSec + "s"
                : Component.translatable("gui.piranport.port_ella.summon").getString();
        NavalGuiTheme.drawButton(g, font, style, summonX, summonY, 42, 14,
                Component.literal(summonText), summonHover, liveCooldownSec == 0, false);

        int closeX = x + imageWidth - 18;
        int closeY = y + 3;
        boolean closeHover = inRect(mouseX, mouseY, closeX, closeY, 14, 14);
        NavalGuiTheme.drawButton(g, font, style, closeX, closeY, 14, 14, Component.literal("×"), closeHover, true, false);

        // 2. 左侧夕张档案区（3D 实时立绘 + 三项材料余额 + 状态/台词）
        NavalGuiTheme.drawPanel(g, style, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H);
        renderYubariPortrait(g, style, x + LEFT_X, y + LEFT_Y, mouseX, mouseY, snap, npcAlive);

        int bpCount = countPlayerItem(ModItems.OUTFITTING_BLUEPRINT.get());
        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        int archiveCount = countPlayerItem(ModItems.ABYSSAL_COMBAT_ARCHIVE.get());
        int statY = y + LEFT_Y + 86;
        g.fill(x + LEFT_X + 4, statY, x + LEFT_X + LEFT_W - 4, statY + 1, NavalGuiTheme.DIVIDER);
        g.drawString(font, Component.translatable("gui.piranport.engineering_bureau.bp_balance", bpCount),
                x + LEFT_X + 6, statY + 4, COLOR_CYAN, false);
        g.drawString(font, Component.translatable("gui.piranport.engineering_bureau.trophy_balance", trophyCount),
                x + LEFT_X + 6, statY + 15, COLOR_GOLD, false);
        g.drawString(font, Component.translatable("gui.piranport.engineering_bureau.archive_balance", archiveCount),
                x + LEFT_X + 6, statY + 26, COLOR_PURPLE, false);

        int speechTop = statY + 39;
        if (!npcAlive) {
            Component status = liveCooldownSec > 0
                    ? Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec)
                    : Component.translatable("gui.piranport.port_ella.status_absent");
            g.drawString(font, status, x + LEFT_X + 6, statY + 38, COLOR_ORANGE, false);
            speechTop = statY + 50;
        }

        g.fill(x + LEFT_X + 4, speechTop - 2, x + LEFT_X + LEFT_W - 4, speechTop - 1, NavalGuiTheme.DIVIDER);
        Component greeting = resolveGreetingText(snap);
        List<FormattedCharSequence> lines = font.split(greeting, LEFT_W - 12);
        int maxLines = Math.min(6, lines.size());
        for (int i = 0; i < maxLines; i++) {
            g.drawString(font, lines.get(i), x + LEFT_X + 6, speechTop + 2 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }

        // 3. 右侧双页签区（工程局 / 定向整备）
        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        int tabW = 127;
        String[] tabKeys = {
                "gui.piranport.engineering_bureau.tab.tech",
                "gui.piranport.engineering_bureau.tab.requisition"
        };
        for (int i = 0; i < 2; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 2);
            int ty = y + RIGHT_Y + 4;
            boolean hovered = inRect(mouseX, mouseY, tx, ty, tabW, 16);
            NavalGuiTheme.drawTab(g, font, style, tx, ty, tabW, 16,
                    Component.translatable(tabKeys[i]), activeTab == i, hovered);
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (activeTab == TAB_TECH) {
            renderTechTab(g, style, x, y, mouseX, mouseY, snap, npcAlive, bpCount);
        } else {
            renderRequisitionTab(g, style, x, y, mouseX, mouseY, snap, npcAlive);
        }

        // 4. 上下分隔线 + 底部原版玩家物品栏凹槽（3×9 + 1×9）
        g.fill(x + RIGHT_X, y + 148, x + RIGHT_X + RIGHT_W, y + 149, NavalGuiTheme.DIVIDER);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                NavalGuiTheme.drawSlot(g, x + EngineeringBureauMenu.INV_X - 1 + col * 18,
                        y + EngineeringBureauMenu.INV_Y - 1 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            NavalGuiTheme.drawSlot(g, x + EngineeringBureauMenu.INV_X - 1 + col * 18,
                    y + EngineeringBureauMenu.HOTBAR_Y - 1);
        }
    }

    private void renderYubariPortrait(
            GuiGraphics g, NavalWindowStyle style, int px, int py, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, boolean npcAlive) {
        NavalGuiTheme.drawPreviewPanel(g, style, px + 5, py + 5, LEFT_W - 10, 77);
        Minecraft mc = Minecraft.getInstance();
        PortYubariEntity yubari = null;
        if (mc.level != null && npcAlive) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof PortYubariEntity pyEnt && pyEnt.getUUID().equals(snap.npcInstanceUuid())) {
                    yubari = pyEnt;
                    break;
                }
            }
        }
        if (yubari != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, px + 7, py + 7, px + LEFT_W - 7, py + 80, 30, 0.0625F, mouseX, mouseY, yubari);
        } else {
            Component label = Component.translatable("entity.piranport.port_yubari");
            g.drawString(font, label, px + (LEFT_W - font.width(label)) / 2, py + 40, NavalGuiTheme.TEXT_MUTED, false);
        }
    }

    private void renderTechTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, boolean npcAlive, int bpCount) {
        var catalog = NpcCatalog.allEngineeringNodes();
        EngineeringBranch[] branches = EngineeringBranch.values();
        int pillY = y + RIGHT_Y + 23;
        for (int i = 0; i < branches.length; i++) {
            EngineeringBranch branch = branches[i];
            int bx = x + RIGHT_X + 4 + i * 52;
            boolean selected = branch == activeBranch;
            boolean hovered = inRect(mouseX, mouseY, bx, pillY, 50, 14);
            int totalLv = EngineeringTechMath.branchTotalLevel(branch, snap.engineeringLevels(), catalog);
            String label = Component.translatable("gui.piranport.engineering_bureau.branch_short." + branch.id()).getString()
                    + " " + totalLv;
            NavalGuiTheme.drawButton(g, font, style, bx, pillY, 50, 14,
                    Component.literal(label), hovered, true, selected);
        }

        List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(activeBranch);
        int cardY = y + RIGHT_Y + 40;
        int cardW = 62;
        int cardH = 76;
        for (int i = 0; i < Math.min(4, nodes.size()); i++) {
            EngineeringNodeDefinition node = nodes.get(i);
            int cx = x + RIGHT_X + 4 + i * 65;
            int lv = snap.engineeringLevel(node.id());
            boolean maxed = lv >= node.maxLevel();
            boolean unlocked = EngineeringTechMath.canUpgrade(node, snap.engineeringLevels(), catalog);
            int cost = EngineeringTechMath.upgradeCost(node, lv);
            boolean canUpgrade = npcAlive && unlocked && cost > 0 && bpCount >= cost;
            boolean cardHover = inRect(mouseX, mouseY, cx, cardY, cardW, cardH);

            NavalGuiTheme.drawListRow(g, style, cx, cardY, cardW, cardH, unlocked || maxed, cardHover, cardHover);
            int stripeColor = maxed ? COLOR_GOLD : (unlocked ? COLOR_CYAN : 0xFF39556B);
            g.fill(cx + 1, cardY + 1, cx + cardW - 1, cardY + 3, stripeColor);

            String lvLabel = maxed ? "MAX" : ("Lv." + lv + "/" + node.maxLevel());
            g.drawString(font, lvLabel, cx + (cardW - font.width(lvLabel)) / 2, cardY + 6,
                    maxed ? COLOR_GOLD : (lv > 0 ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED), false);

            List<FormattedCharSequence> nameLines = font.split(Component.translatable(node.titleKey()), cardW - 6);
            int nameCount = Math.min(2, nameLines.size());
            for (int l = 0; l < nameCount; l++) {
                FormattedCharSequence seq = nameLines.get(l);
                g.drawString(font, seq, cx + (cardW - font.width(seq)) / 2, cardY + 18 + l * 10,
                        (unlocked || maxed || lv > 0) ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            }

            if (maxed) {
                Component done = Component.translatable("gui.piranport.engineering_bureau.node_maxed");
                g.drawString(font, done, cx + (cardW - font.width(done)) / 2, cardY + 42, COLOR_GREEN, false);
            } else if (unlocked) {
                Component costText = Component.translatable("gui.piranport.engineering_bureau.node_cost", cost);
                g.drawString(font, costText, cx + (cardW - font.width(costText)) / 2, cardY + 42,
                        bpCount >= cost ? COLOR_CYAN : COLOR_RED, false);
            } else {
                String lockKey = node.minBranchTotalLevel() > 0
                        && EngineeringTechMath.branchTotalLevel(node.branch(), snap.engineeringLevels(), catalog) < node.minBranchTotalLevel()
                        ? "gui.piranport.engineering_bureau.lock_branch"
                        : "gui.piranport.engineering_bureau.lock_prereq";
                Component lockText = Component.translatable(lockKey, node.minBranchTotalLevel());
                g.drawString(font, lockText, cx + (cardW - font.width(lockText)) / 2, cardY + 42, COLOR_ORANGE, false);
            }

            int btnX = cx + 5;
            int btnY = cardY + 56;
            boolean btnHover = inRect(mouseX, mouseY, btnX, btnY, cardW - 10, 15);
            Component btnLabel = maxed
                    ? Component.translatable("gui.piranport.engineering_bureau.btn_max")
                    : (unlocked
                            ? Component.translatable("gui.piranport.engineering_bureau.btn_upgrade")
                            : Component.translatable("gui.piranport.engineering_bureau.btn_locked"));
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, cardW - 10, 15,
                    btnLabel, btnHover, canUpgrade, canUpgrade);
        }
    }

    private void renderRequisitionTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, boolean npcAlive) {
        int filterY = y + RIGHT_Y + 23;
        boolean t2Selected = requisitionTierFilter == NavalTier.T2;
        boolean t2Hover = inRect(mouseX, mouseY, x + RIGHT_X + 5, filterY, 64, 13);
        boolean t3Hover = inRect(mouseX, mouseY, x + RIGHT_X + 73, filterY, 64, 13);
        NavalGuiTheme.drawButton(g, font, style, x + RIGHT_X + 5, filterY, 64, 13,
                Component.translatable("gui.piranport.engineering_bureau.filter_t2"), t2Hover, true, t2Selected);
        NavalGuiTheme.drawButton(g, font, style, x + RIGHT_X + 73, filterY, 64, 13,
                Component.translatable("gui.piranport.engineering_bureau.filter_t3"), t3Hover, true, !t2Selected);

        List<NpcTradeOffer> offers = filteredYubariOffers();
        String countText = Component.translatable("gui.piranport.engineering_bureau.offer_count", offers.size()).getString();
        g.drawString(font, countText, x + RIGHT_X + RIGHT_W - 6 - font.width(countText), filterY + 3,
                NavalGuiTheme.TEXT_MUTED, false);

        int maxScroll = Math.max(0, offers.size() - REQ_VISIBLE_ROWS);
        requisitionScroll = Mth.clamp(requisitionScroll, 0, maxScroll);

        for (int i = 0; i < REQ_VISIBLE_ROWS; i++) {
            int idx = requisitionScroll + i;
            if (idx >= offers.size()) break;
            NpcTradeOffer offer = offers.get(idx);
            int rx = x + REQ_LIST_X;
            int ry = y + REQ_LIST_Y + i * (REQ_ROW_H + 2);
            boolean rowHover = inRect(mouseX, mouseY, rx, ry, REQ_LIST_W, REQ_ROW_H);

            boolean canLimit = NpcLedgerMath.canPurchaseOffer(
                    offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                    snap.dailyTradeCounts(), snap.weeklyTradeCounts(),
                    snap.unlockedBriefings(), snap.totalCommissionsCompleted());
            boolean affordable = canAffordOffer(offer);
            boolean canBuy = npcAlive && canLimit && affordable;

            NavalGuiTheme.drawListRow(g, style, rx, ry, REQ_LIST_W, REQ_ROW_H, canLimit, false, rowHover);

            ItemStack preview = previewStackForOffer(offer);
            if (!preview.isEmpty()) {
                g.renderItem(preview, rx + 3, ry + 4);
            }

            EquipmentDefinition equip = EquipmentDefinitions.find(offer.rewardTarget()).orElse(null);
            int nameColor = equip != null ? equip.tier().colorRgb() : NavalGuiTheme.TEXT_MAIN;
            Component name = offer.titleKey().isBlank() ? preview.getHoverName() : Component.translatable(offer.titleKey());
            g.drawString(font, font.plainSubstrByWidth(name.getString(), 176), rx + 22, ry + 3,
                    canLimit ? nameColor : NavalGuiTheme.TEXT_MUTED, false);

            renderCompactCostLine(g, offer, rx + 22, ry + 13);

            int btnX = rx + REQ_LIST_W - 42;
            int btnY = ry + 4;
            boolean btnHover = inRect(mouseX, mouseY, btnX, btnY, 38, 16);
            Component btnLabel = canLimit
                    ? Component.translatable("gui.piranport.engineering_bureau.btn_requisition")
                    : Component.translatable("gui.piranport.port_ella.sold_out");
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, 38, 16, btnLabel, btnHover, canBuy, canBuy);
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 5, y + REQ_LIST_Y, 76, offers.size(), REQ_VISIBLE_ROWS, requisitionScroll);
    }

    private void renderCompactCostLine(GuiGraphics g, NpcTradeOffer offer, int startX, int y) {
        int curX = startX;
        for (var entry : aggregateOfferCosts(offer).entrySet()) {
            Item item = entry.getKey();
            int need = entry.getValue();
            int have = countPlayerItem(item);
            String label = shortCostLabel(item, need);
            int color = have >= need
                    ? (item == ModItems.OUTFITTING_BLUEPRINT.get() ? COLOR_CYAN
                            : (item == ModItems.NAVAL_TROPHY.get() ? COLOR_GOLD : COLOR_PURPLE))
                    : COLOR_RED;
            g.drawString(font, label, curX, y, color, false);
            curX += font.width(label) + 6;
        }
    }

    private static String shortCostLabel(Item item, int count) {
        if (item == ModItems.OUTFITTING_BLUEPRINT.get()) {
            return Component.translatable("gui.piranport.engineering_bureau.cost_bp_short", count).getString();
        }
        if (item == ModItems.NAVAL_TROPHY.get()) {
            return Component.translatable("gui.piranport.engineering_bureau.cost_trophy_short", count).getString();
        }
        if (item == ModItems.ABYSSAL_COMBAT_ARCHIVE.get()) {
            return Component.translatable("gui.piranport.engineering_bureau.cost_archive_short", count).getString();
        }
        return item.getDescription().getString() + "×" + count;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        renderCustomTooltips(g, mouseX, mouseY, mouseX, mouseY);
    }

    private void renderCustomTooltips(GuiGraphics g, int mouseX, int mouseY, int screenX, int screenY) {
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        var catalog = NpcCatalog.allEngineeringNodes();

        if (activeTab == TAB_TECH) {
            EngineeringBranch[] branches = EngineeringBranch.values();
            int pillY = y + RIGHT_Y + 23;
            for (int i = 0; i < branches.length; i++) {
                int bx = x + RIGHT_X + 4 + i * 52;
                if (inRect(mouseX, mouseY, bx, pillY, 50, 14)) {
                    EngineeringBranch branch = branches[i];
                    int totalLv = EngineeringTechMath.branchTotalLevel(branch, snap.engineeringLevels(), catalog);
                    g.renderComponentTooltip(font, List.of(
                            Component.translatable(branch.translationKey()).withStyle(ChatFormatting.AQUA),
                            Component.translatable("gui.piranport.engineering_bureau.branch_progress", totalLv, 12)
                                    .withStyle(ChatFormatting.GRAY)), screenX, screenY);
                    return;
                }
            }

            List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(activeBranch);
            int cardY = y + RIGHT_Y + 40;
            for (int i = 0; i < Math.min(4, nodes.size()); i++) {
                int cx = x + RIGHT_X + 4 + i * 65;
                if (!inRect(mouseX, mouseY, cx, cardY, 62, 76)) continue;
                EngineeringNodeDefinition node = nodes.get(i);
                int lv = snap.engineeringLevel(node.id());
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable(node.titleKey()).withStyle(ChatFormatting.GOLD));
                lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_level", lv, node.maxLevel())
                        .withStyle(ChatFormatting.AQUA));
                lines.add(Component.translatable(node.descKey()).withStyle(ChatFormatting.WHITE));
                if (!node.prerequisiteNodes().isEmpty()) {
                    for (ResourceLocation pre : node.prerequisiteNodes()) {
                        boolean met = snap.engineeringLevel(pre) > 0;
                        Component preName = NpcCatalog.engineeringNode(pre)
                                .map(n -> Component.translatable(n.titleKey()))
                                .orElse(Component.literal(pre.toString()));
                        lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_prereq",
                                met ? "✓" : "✗", preName)
                                .withStyle(met ? ChatFormatting.GREEN : ChatFormatting.RED));
                    }
                }
                if (node.minBranchTotalLevel() > 0) {
                    int totalLv = EngineeringTechMath.branchTotalLevel(node.branch(), snap.engineeringLevels(), catalog);
                    boolean met = totalLv >= node.minBranchTotalLevel();
                    lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_branch_req",
                            totalLv, node.minBranchTotalLevel())
                            .withStyle(met ? ChatFormatting.GREEN : ChatFormatting.RED));
                }
                int cost = EngineeringTechMath.upgradeCost(node, lv);
                if (cost > 0) {
                    int have = countPlayerItem(ModItems.OUTFITTING_BLUEPRINT.get());
                    lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_cost", cost, have)
                            .withStyle(have >= cost ? ChatFormatting.AQUA : ChatFormatting.RED));
                } else {
                    lines.add(Component.translatable("gui.piranport.engineering_bureau.node_maxed")
                            .withStyle(ChatFormatting.GREEN));
                }
                g.renderComponentTooltip(font, lines, screenX, screenY);
                return;
            }
            return;
        }

        List<NpcTradeOffer> offers = filteredYubariOffers();
        for (int i = 0; i < REQ_VISIBLE_ROWS; i++) {
            int idx = requisitionScroll + i;
            if (idx >= offers.size()) break;
            int rx = x + REQ_LIST_X;
            int ry = y + REQ_LIST_Y + i * (REQ_ROW_H + 2);
            if (!inRect(mouseX, mouseY, rx, ry, REQ_LIST_W - 44, REQ_ROW_H)) continue;
            NpcTradeOffer offer = offers.get(idx);
            ItemStack preview = previewStackForOffer(offer);
            if (preview.isEmpty()) return;
            List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, preview));
            lines.add(Component.empty());
            lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_req_costs")
                    .withStyle(ChatFormatting.GOLD));
            for (var entry : aggregateOfferCosts(offer).entrySet()) {
                int have = countPlayerItem(entry.getKey());
                int need = entry.getValue();
                lines.add(Component.literal("  ")
                        .append(entry.getKey().getDescription())
                        .append(Component.literal(" ×" + need + " (" + have + ")"))
                        .withStyle(have >= need ? ChatFormatting.AQUA : ChatFormatting.RED));
            }
            g.renderTooltip(font, lines, preview.getTooltipImage(), preview, screenX, screenY);
            return;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = leftPos;
            int y = topPos;
            PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
            boolean yubariSnap = NpcCatalog.YUBARI_PROFILE_ID.equals(snap.anchorProfileId());
            boolean npcAlive = yubariSnap && snap.npcAlive();
            int liveCooldownSec = yubariSnap ? NpcNetworking.liveClientCooldownSeconds() : 0;

            if (inRect(mouseX, mouseY, x + imageWidth - 18, y + 3, 14, 14)) {
                playClick();
                onClose();
                return true;
            }
            if (inRect(mouseX, mouseY, x + imageWidth - 64, y + 3, 42, 14)) {
                if (liveCooldownSec == 0) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.SUMMON_NPC,
                            ResourceLocation.fromNamespaceAndPath("piranport", "summon"));
                }
                return true;
            }

            int tabW = 127;
            for (int i = 0; i < 2; i++) {
                int tx = x + RIGHT_X + 5 + i * (tabW + 2);
                int ty = y + RIGHT_Y + 4;
                if (inRect(mouseX, mouseY, tx, ty, tabW, 16)) {
                    if (activeTab != i) {
                        activeTab = i;
                        requisitionScroll = 0;
                        playClick();
                    }
                    return true;
                }
            }

            if (activeTab == TAB_TECH) {
                EngineeringBranch[] branches = EngineeringBranch.values();
                int pillY = y + RIGHT_Y + 23;
                for (int i = 0; i < branches.length; i++) {
                    int bx = x + RIGHT_X + 4 + i * 52;
                    if (inRect(mouseX, mouseY, bx, pillY, 50, 14)) {
                        if (activeBranch != branches[i]) {
                            activeBranch = branches[i];
                            playClick();
                        }
                        return true;
                    }
                }
                var catalog = NpcCatalog.allEngineeringNodes();
                int bpCount = countPlayerItem(ModItems.OUTFITTING_BLUEPRINT.get());
                List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(activeBranch);
                int cardY = y + RIGHT_Y + 40;
                for (int i = 0; i < Math.min(4, nodes.size()); i++) {
                    int cx = x + RIGHT_X + 4 + i * 65;
                    int btnX = cx + 5;
                    int btnY = cardY + 56;
                    if (inRect(mouseX, mouseY, btnX, btnY, 52, 15)) {
                        EngineeringNodeDefinition node = nodes.get(i);
                        int lv = snap.engineeringLevel(node.id());
                        int cost = EngineeringTechMath.upgradeCost(node, lv);
                        if (npcAlive && cost > 0 && bpCount >= cost
                                && EngineeringTechMath.canUpgrade(node, snap.engineeringLevels(), catalog)) {
                            playClick();
                            NpcNetworking.sendAction(menu.containerId,
                                    PortNpcActionPayload.ActionType.UPGRADE_ENGINEERING_NODE, node.id());
                        }
                        return true;
                    }
                }
            } else {
                int filterY = y + RIGHT_Y + 23;
                if (inRect(mouseX, mouseY, x + RIGHT_X + 5, filterY, 64, 13)) {
                    requisitionTierFilter = NavalTier.T2;
                    requisitionScroll = 0;
                    playClick();
                    return true;
                }
                if (inRect(mouseX, mouseY, x + RIGHT_X + 73, filterY, 64, 13)) {
                    requisitionTierFilter = NavalTier.T3;
                    requisitionScroll = 0;
                    playClick();
                    return true;
                }
                List<NpcTradeOffer> offers = filteredYubariOffers();
                for (int i = 0; i < REQ_VISIBLE_ROWS; i++) {
                    int idx = requisitionScroll + i;
                    if (idx >= offers.size()) break;
                    int rx = x + REQ_LIST_X;
                    int ry = y + REQ_LIST_Y + i * (REQ_ROW_H + 2);
                    if (inRect(mouseX, mouseY, rx + REQ_LIST_W - 42, ry + 4, 38, 16)) {
                        NpcTradeOffer offer = offers.get(idx);
                        boolean canLimit = NpcLedgerMath.canPurchaseOffer(
                                offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                                snap.dailyTradeCounts(), snap.weeklyTradeCounts(),
                                snap.unlockedBriefings(), snap.totalCommissionsCompleted());
                        if (npcAlive && canLimit && canAffordOffer(offer)) {
                            playClick();
                            NpcNetworking.sendAction(menu.containerId,
                                    PortNpcActionPayload.ActionType.BUY_OFFER, offer.id());
                        }
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (activeTab == TAB_REQUISITION && inRect(mouseX, mouseY, leftPos + RIGHT_X, topPos + RIGHT_Y, RIGHT_W, RIGHT_H)) {
            int delta = scrollY > 0 ? -1 : 1;
            int maxScroll = Math.max(0, filteredYubariOffers().size() - REQ_VISIBLE_ROWS);
            requisitionScroll = Mth.clamp(requisitionScroll + delta, 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private List<NpcTradeOffer> filteredYubariOffers() {
        List<NpcTradeOffer> result = new ArrayList<>();
        for (NpcTradeOffer offer : NpcCatalog.tradesForProfile(NpcCatalog.YUBARI_PROFILE_ID)) {
            var equipOpt = EquipmentDefinitions.find(offer.rewardTarget());
            if (equipOpt.isPresent()) {
                if (equipOpt.get().tier() == requisitionTierFilter) {
                    result.add(offer);
                }
            } else if (requisitionTierFilter == NavalTier.T2) {
                result.add(offer);
            }
        }
        result.sort(Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
        return result;
    }

    private Map<Item, Integer> aggregateOfferCosts(NpcTradeOffer offer) {
        Map<Item, Integer> map = new LinkedHashMap<>();
        for (var extra : offer.extraItemCosts()) {
            BuiltInRegistries.ITEM.getOptional(extra.itemId())
                    .ifPresent(item -> map.merge(item, extra.count(), Integer::sum));
        }
        if (offer.costTrophy() > 0) {
            map.merge(ModItems.NAVAL_TROPHY.get(), offer.costTrophy(), Integer::sum);
        }
        return map;
    }

    private boolean canAffordOffer(NpcTradeOffer offer) {
        for (var entry : aggregateOfferCosts(offer).entrySet()) {
            if (countPlayerItem(entry.getKey()) < entry.getValue()) return false;
        }
        return !aggregateOfferCosts(offer).isEmpty();
    }

    private static ItemStack previewStackForOffer(NpcTradeOffer offer) {
        if (EquipmentDefinitions.find(offer.rewardTarget()).isPresent()) {
            return EquipmentRules.create(offer.rewardTarget());
        }
        return BuiltInRegistries.ITEM.getOptional(offer.rewardTarget())
                .map(i -> new ItemStack(i, offer.rewardCount())).orElse(ItemStack.EMPTY);
    }

    private Component resolveGreetingText(PlayerNpcLedgerData.Snapshot snap) {
        NpcProfileDefinition profile = NpcCatalog.profile(NpcCatalog.YUBARI_PROFILE_ID).orElse(null);
        if (profile == null || profile.greetingStages().isEmpty()) {
            return Component.translatable("npc.piranport.yubari.greeting.default");
        }
        for (NpcProfileDefinition.GreetingStage stage : profile.greetingStages()) {
            if (stage.requireItemId() != null) {
                Item req = BuiltInRegistries.ITEM.getOptional(stage.requireItemId()).orElse(Items.AIR);
                if (req == Items.AIR || countPlayerItem(req) <= 0) continue;
            }
            return Component.translatable(stage.textKey());
        }
        return Component.translatable("npc.piranport.yubari.greeting.default");
    }

    private int countPlayerItem(Item item) {
        var player = Minecraft.getInstance().player;
        if (player == null || item == null || item == Items.AIR) return 0;
        return NpcTransactionService.countMatching(player.getInventory(), s -> s.is(item));
    }

    private static void drawScrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        if (total <= visible || h <= 6) return;
        g.fill(x, y, x + 2, y + h, 0xFF0A1D2D);
        int maxScroll = total - visible;
        int thumbH = Math.max(12, h * visible / total);
        int thumbY = y + (h - thumbH) * scroll / Math.max(1, maxScroll);
        g.fill(x, thumbY, x + 2, thumbY + thumbH, NavalGuiTheme.ACCENT_CYAN);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static void playClick() {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45F, 1.15F);
        }
    }
}
