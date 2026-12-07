package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

// 夕张工程局复合界面（384×236 等比缩放）：继承 AbstractHarborScreen，支持科技树升级、T2/T3 定向整备与远程访问。
public final class EngineeringBureauScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int TAB_TECH = 0;
    private static final int TAB_REQUISITION = 1;

    private static final int REQ_LIST_X = RIGHT_X + 5;
    private static final int REQ_LIST_Y = RIGHT_Y + 38;
    private static final int REQ_LIST_W = RIGHT_W - 12;
    private static final int REQ_ROW_H = 24;
    private static final int REQ_VISIBLE_ROWS = 3;
    private static final String[] TAB_KEYS = {
            "gui.piranport.engineering_bureau.tab.tech",
            "gui.piranport.engineering_bureau.tab.requisition"
    };

    private int activeTab = TAB_TECH;
    private EngineeringBranch activeBranch = EngineeringBranch.GENERAL_READINESS;
    private NavalTier requisitionTierFilter = NavalTier.T2;
    private int requisitionScroll = 0;

    public EngineeringBureauScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.engineering_bureau.title");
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

        int statY = renderPortraitSidebar(g, style, 77, ClientNpcPreviewCache.yubari(),
                Component.translatable("entity.piranport.port_yubari"));
        int bpCount = countPlayerItem(ModItems.OUTFITTING_BLUEPRINT.get());
        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        g.drawString(font, Component.translatable("gui.piranport.engineering_bureau.bp_balance", bpCount),
                x + LEFT_X + 6, statY + 5, COLOR_CYAN, false);
        g.drawString(font, Component.translatable("gui.piranport.engineering_bureau.trophy_balance", trophyCount),
                x + LEFT_X + 6, statY + 17, COLOR_GOLD, false);

        int speechTop = statY + 31;
        if (liveCooldownSec > 0) {
            g.drawString(font, Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec),
                    x + LEFT_X + 6, statY + 29, COLOR_ORANGE, false);
            speechTop = statY + 42;
        }
        renderSpeechBox(g, speechTop,
                resolveProfileGreeting(NpcCatalog.YUBARI_PROFILE_ID, "npc.piranport.yubari.greeting.default", null, null), 7, 2);

        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        int tabW = 127;
        for (int i = 0; i < TAB_KEYS.length; i++) {
            int tabIdx = i;
            boolean active = activeTab == i;
            ui.tab(x + RIGHT_X + 5 + i * (tabW + 2), y + RIGHT_Y + 4, tabW, 16,
                    Component.translatable(TAB_KEYS[i]), active, true, active ? null : () -> {
                        activeTab = tabIdx;
                        requisitionScroll = 0;
                    });
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (activeTab == TAB_TECH) {
            renderTechTab(g, x, y, snap, actionsAllowed, bpCount);
        } else {
            renderRequisitionTab(g, x, y, snap, actionsAllowed);
        }
    }

    private void renderTechTab(GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed, int bpCount) {
        var catalog = NpcCatalog.allEngineeringNodes();
        EngineeringBranch[] branches = EngineeringBranch.values();
        int pillY = y + RIGHT_Y + 23;
        for (int i = 0; i < branches.length; i++) {
            EngineeringBranch branch = branches[i];
            int bx = x + RIGHT_X + 4 + i * 52;
            boolean selected = branch == activeBranch;
            int totalLv = EngineeringTechMath.branchTotalLevel(branch, snap.engineeringLevels(), catalog);
            String label = Component.translatable("gui.piranport.engineering_bureau.branch_short." + branch.id()).getString()
                    + " " + totalLv;
            ui.button(bx, pillY, 50, 14, Component.literal(label), true, selected,
                    selected ? null : () -> activeBranch = branch);
            ui.tooltip(bx, pillY, 50, 14, () -> List.of(
                    Component.translatable(branch.translationKey()).withStyle(ChatFormatting.AQUA),
                    Component.translatable("gui.piranport.engineering_bureau.branch_progress", totalLv, 12)
                            .withStyle(ChatFormatting.GRAY)));
        }

        List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(activeBranch);
        int cardY = y + RIGHT_Y + 40;
        int cardW = 62, cardH = 76;
        for (int i = 0; i < Math.min(4, nodes.size()); i++) {
            EngineeringNodeDefinition node = nodes.get(i);
            int cx = x + RIGHT_X + 4 + i * 65;
            int lv = snap.engineeringLevel(node.id());
            boolean maxed = lv >= node.maxLevel();
            boolean unlocked = EngineeringTechMath.canUpgrade(node, snap.engineeringLevels(), catalog);
            int cost = EngineeringTechMath.upgradeCost(node, lv);
            boolean canUpgrade = actionsAllowed && unlocked && cost > 0 && bpCount >= cost;
            boolean cardHover = ui.hovered(cx, cardY, cardW, cardH);

            ui.row(cx, cardY, cardW, cardH, unlocked || maxed, cardHover, null);
            ui.tooltip(cx, cardY, cardW, cardH, () -> buildNodeTooltip(node, lv, snap, catalog));
            g.fill(cx + 1, cardY + 1, cx + cardW - 1, cardY + 3, maxed ? COLOR_GOLD : (unlocked ? COLOR_CYAN : 0xFF39556B));

            String lvLabel = maxed ? "MAX" : ("Lv." + lv + "/" + node.maxLevel());
            g.drawString(font, lvLabel, cx + (cardW - font.width(lvLabel)) / 2, cardY + 6,
                    maxed ? COLOR_GOLD : (lv > 0 ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED), false);

            List<FormattedCharSequence> nameLines = font.split(Component.translatable(node.titleKey()), cardW - 6);
            for (int l = 0; l < Math.min(2, nameLines.size()); l++) {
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
                        ? "gui.piranport.engineering_bureau.lock_branch" : "gui.piranport.engineering_bureau.lock_prereq";
                Component lockText = Component.translatable(lockKey, node.minBranchTotalLevel());
                g.drawString(font, lockText, cx + (cardW - font.width(lockText)) / 2, cardY + 42, COLOR_ORANGE, false);
            }

            Component btnLabel = Component.translatable(maxed ? "gui.piranport.engineering_bureau.btn_max"
                    : (unlocked ? "gui.piranport.engineering_bureau.btn_upgrade" : "gui.piranport.engineering_bureau.btn_locked"));
            ui.button(cx + 5, cardY + 56, cardW - 10, 15, btnLabel, canUpgrade, canUpgrade,
                    () -> sendAction(ActionType.UPGRADE_ENGINEERING_NODE, node.id()));
        }
    }

    private List<Component> buildNodeTooltip(
            EngineeringNodeDefinition node, int lv, PlayerNpcLedgerData.Snapshot snap,
            List<EngineeringNodeDefinition> catalog) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(node.titleKey()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_level", lv, node.maxLevel()).withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(node.descKey()).withStyle(ChatFormatting.WHITE));
        for (ResourceLocation pre : node.prerequisiteNodes()) {
            boolean met = snap.engineeringLevel(pre) > 0;
            Component preName = NpcCatalog.engineeringNode(pre)
                    .map(n -> (Component) Component.translatable(n.titleKey()))
                    .orElse(Component.literal(pre.toString()));
            lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_prereq", met ? "✓" : "✗", preName)
                    .withStyle(met ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        if (node.minBranchTotalLevel() > 0) {
            int totalLv = EngineeringTechMath.branchTotalLevel(node.branch(), snap.engineeringLevels(), catalog);
            lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_branch_req",
                    totalLv, node.minBranchTotalLevel())
                    .withStyle(totalLv >= node.minBranchTotalLevel() ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        int cost = EngineeringTechMath.upgradeCost(node, lv);
        if (cost > 0) {
            int have = countPlayerItem(ModItems.OUTFITTING_BLUEPRINT.get());
            lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_cost", cost, have)
                    .withStyle(have >= cost ? ChatFormatting.AQUA : ChatFormatting.RED));
        } else {
            lines.add(Component.translatable("gui.piranport.engineering_bureau.node_maxed").withStyle(ChatFormatting.GREEN));
        }
        return lines;
    }

    private void renderRequisitionTab(GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed) {
        int filterY = y + RIGHT_Y + 23;
        boolean t2Selected = requisitionTierFilter == NavalTier.T2;
        ui.button(x + RIGHT_X + 5, filterY, 64, 13,
                Component.translatable("gui.piranport.engineering_bureau.filter_t2"), true, t2Selected, () -> {
                    requisitionTierFilter = NavalTier.T2;
                    requisitionScroll = 0;
                });
        ui.button(x + RIGHT_X + 73, filterY, 64, 13,
                Component.translatable("gui.piranport.engineering_bureau.filter_t3"), true, !t2Selected, () -> {
                    requisitionTierFilter = NavalTier.T3;
                    requisitionScroll = 0;
                });

        List<NpcTradeOffer> offers = filteredYubariOffers();
        String countText = Component.translatable("gui.piranport.engineering_bureau.offer_count", offers.size()).getString();
        g.drawString(font, countText, x + RIGHT_X + RIGHT_W - 6 - font.width(countText), filterY + 3,
                NavalGuiTheme.TEXT_MUTED, false);

        requisitionScroll = Mth.clamp(requisitionScroll, 0, Math.max(0, offers.size() - REQ_VISIBLE_ROWS));
        ui.onScroll(x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H, dy -> {
            int max = Math.max(0, filteredYubariOffers().size() - REQ_VISIBLE_ROWS);
            requisitionScroll = Mth.clamp(requisitionScroll + (dy > 0 ? -1 : 1), 0, max);
        });

        for (int i = 0; i < REQ_VISIBLE_ROWS; i++) {
            int idx = requisitionScroll + i;
            if (idx >= offers.size()) break;
            NpcTradeOffer offer = offers.get(idx);
            int rx = x + REQ_LIST_X;
            int ry = y + REQ_LIST_Y + i * (REQ_ROW_H + 2);

            boolean canLimit = NpcLedgerMath.canPurchaseOffer(
                    offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                    snap.dailyTradeCounts(), snap.weeklyTradeCounts(), snap.totalCommissionsCompleted());
            boolean canBuy = actionsAllowed && canLimit && canAffordOffer(offer);

            ui.row(rx, ry, REQ_LIST_W, REQ_ROW_H, canLimit, false, null);
            ItemStack preview = previewStackForOffer(offer);
            if (!preview.isEmpty()) {
                g.renderItem(preview, rx + 3, ry + 4);
                ui.customTooltip(rx, ry, REQ_LIST_W - 44, REQ_ROW_H, (tg, tf, sx, sy) -> {
                    List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, preview));
                    lines.add(Component.empty());
                    lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_req_costs").withStyle(ChatFormatting.GOLD));
                    for (var entry : aggregateOfferCosts(offer).entrySet()) {
                        int have = countPlayerItem(entry.getKey());
                        int need = entry.getValue();
                        lines.add(Component.literal("  ").append(entry.getKey().getDescription())
                                .append(Component.literal(" ×" + need + " (" + have + ")"))
                                .withStyle(have >= need ? ChatFormatting.AQUA : ChatFormatting.RED));
                    }
                    tg.renderTooltip(tf, lines, preview.getTooltipImage(), preview, sx, sy);
                });
            }

            EquipmentDefinition equip = EquipmentDefinitions.find(offer.rewardTarget()).orElse(null);
            int nameColor = equip != null ? equip.tier().colorRgb() : NavalGuiTheme.TEXT_MAIN;
            Component name = offer.titleKey().isBlank() ? preview.getHoverName() : Component.translatable(offer.titleKey());
            g.drawString(font, font.plainSubstrByWidth(name.getString(), 176), rx + 22, ry + 3,
                    canLimit ? nameColor : NavalGuiTheme.TEXT_MUTED, false);

            int curX = rx + 22;
            for (var entry : aggregateOfferCosts(offer).entrySet()) {
                Item item = entry.getKey();
                int need = entry.getValue();
                String label = shortCostLabel(item, need);
                int color = countPlayerItem(item) >= need
                        ? (item == ModItems.OUTFITTING_BLUEPRINT.get() ? COLOR_CYAN : COLOR_GOLD) : COLOR_RED;
                g.drawString(font, label, curX, ry + 13, color, false);
                curX += font.width(label) + 6;
            }

            Component btnLabel = Component.translatable(canLimit
                    ? "gui.piranport.engineering_bureau.btn_requisition" : "gui.piranport.port_ella.sold_out");
            ui.button(rx + REQ_LIST_W - 42, ry + 4, 38, 16, btnLabel, canBuy, canBuy,
                    () -> sendAction(ActionType.BUY_OFFER, offer.id()));
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 5, y + REQ_LIST_Y, 76, offers.size(), REQ_VISIBLE_ROWS, requisitionScroll);
    }

    private static String shortCostLabel(Item item, int count) {
        if (item == ModItems.OUTFITTING_BLUEPRINT.get()) {
            return Component.translatable("gui.piranport.engineering_bureau.cost_bp_short", count).getString();
        }
        if (item == ModItems.NAVAL_TROPHY.get()) {
            return Component.translatable("gui.piranport.engineering_bureau.cost_trophy_short", count).getString();
        }
        return item.getDescription().getString() + "×" + count;
    }

    private List<NpcTradeOffer> filteredYubariOffers() {
        List<NpcTradeOffer> result = new ArrayList<>();
        for (NpcTradeOffer offer : NpcCatalog.tradesForProfile(NpcCatalog.YUBARI_PROFILE_ID)) {
            var equipOpt = EquipmentDefinitions.find(offer.rewardTarget());
            if (equipOpt.isPresent() ? equipOpt.get().tier() == requisitionTierFilter : requisitionTierFilter == NavalTier.T2) {
                result.add(offer);
            }
        }
        result.sort(Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
        return result;
    }

    private static Map<Item, Integer> aggregateOfferCosts(NpcTradeOffer offer) {
        Map<Item, Integer> map = new LinkedHashMap<>();
        for (var extra : offer.extraItemCosts()) {
            BuiltInRegistries.ITEM.getOptional(extra.itemId()).ifPresent(item -> map.merge(item, extra.count(), Integer::sum));
        }
        if (offer.costTrophy() > 0) map.merge(ModItems.NAVAL_TROPHY.get(), offer.costTrophy(), Integer::sum);
        return map;
    }

    private static boolean canAffordOffer(NpcTradeOffer offer) {
        var costs = aggregateOfferCosts(offer);
        if (costs.isEmpty()) return false;
        for (var entry : costs.entrySet()) {
            if (countPlayerItem(entry.getKey()) < entry.getValue()) return false;
        }
        return true;
    }

    private static ItemStack previewStackForOffer(NpcTradeOffer offer) {
        if (EquipmentDefinitions.find(offer.rewardTarget()).isPresent()) {
            return EquipmentRules.create(offer.rewardTarget());
        }
        return BuiltInRegistries.ITEM.getOptional(offer.rewardTarget())
                .map(i -> new ItemStack(i, offer.rewardCount())).orElse(ItemStack.EMPTY);
    }
}
