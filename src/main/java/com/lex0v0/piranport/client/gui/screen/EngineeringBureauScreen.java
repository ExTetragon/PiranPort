package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;

// 工程局科技树界面（384×236 等比缩放）：继承 AbstractHarborScreen，5 条被动科技分支直接顶置并支持远程访问。
public final class EngineeringBureauScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private EngineeringBranch activeBranch = EngineeringBranch.GENERAL_READINESS;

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
        g.drawString(font, Component.translatable("gui.piranport.engineering_bureau.bp_balance", bpCount),
                x + LEFT_X + 6, statY + 6, COLOR_CYAN, false);

        int speechTop = statY + 21;
        if (liveCooldownSec > 0) {
            g.drawString(font, Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec),
                    x + LEFT_X + 6, statY + 19, COLOR_ORANGE, false);
            speechTop = statY + 32;
        }
        renderSpeechBox(g, speechTop,
                resolveProfileGreeting(NpcCatalog.YUBARI_PROFILE_ID, "npc.piranport.yubari.greeting.default", null, null), 8, 2);

        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        renderTechTree(g, x, y, snap, actionsAllowed, bpCount);
    }

    private void renderTechTree(GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap, boolean actionsAllowed, int bpCount) {
        var catalog = NpcCatalog.allEngineeringNodes();
        EngineeringBranch[] branches = EngineeringBranch.values();
        int pillY = y + RIGHT_Y + 5;
        for (int i = 0; i < branches.length; i++) {
            EngineeringBranch branch = branches[i];
            int bx = x + RIGHT_X + 4 + i * 52;
            boolean selected = branch == activeBranch;
            int totalLv = EngineeringTechMath.branchTotalLevel(branch, snap.engineeringLevels(), catalog);
            String label = Component.translatable("gui.piranport.engineering_bureau.branch_short." + branch.id()).getString()
                    + " " + totalLv;
            ui.tab(bx, pillY, 50, 16, Component.literal(label), selected, true,
                    selected ? null : () -> activeBranch = branch);
            ui.tooltip(bx, pillY, 50, 16, () -> List.of(
                    Component.translatable(branch.translationKey()).withStyle(ChatFormatting.AQUA),
                    Component.translatable("gui.piranport.engineering_bureau.branch_progress", totalLv, 12)
                            .withStyle(ChatFormatting.GRAY)));
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 22, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 23, NavalGuiTheme.DIVIDER);

        List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(activeBranch);
        int cardY = y + RIGHT_Y + 30;
        int cardW = 62, cardH = 82;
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
            g.drawString(font, lvLabel, cx + (cardW - font.width(lvLabel)) / 2, cardY + 8,
                    maxed ? COLOR_GOLD : (lv > 0 ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED), false);

            List<FormattedCharSequence> nameLines = font.split(Component.translatable(node.titleKey()), cardW - 6);
            for (int l = 0; l < Math.min(2, nameLines.size()); l++) {
                FormattedCharSequence seq = nameLines.get(l);
                g.drawString(font, seq, cx + (cardW - font.width(seq)) / 2, cardY + 21 + l * 10,
                        (unlocked || maxed || lv > 0) ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            }

            if (maxed) {
                Component done = Component.translatable("gui.piranport.engineering_bureau.node_maxed");
                g.drawString(font, done, cx + (cardW - font.width(done)) / 2, cardY + 46, COLOR_GREEN, false);
            } else if (unlocked) {
                Component costText = Component.translatable("gui.piranport.engineering_bureau.node_cost", cost);
                g.drawString(font, costText, cx + (cardW - font.width(costText)) / 2, cardY + 46,
                        bpCount >= cost ? COLOR_CYAN : COLOR_RED, false);
            } else {
                String lockKey = node.minBranchTotalLevel() > 0
                        && EngineeringTechMath.branchTotalLevel(node.branch(), snap.engineeringLevels(), catalog) < node.minBranchTotalLevel()
                        ? "gui.piranport.engineering_bureau.lock_branch" : "gui.piranport.engineering_bureau.lock_prereq";
                Component lockText = Component.translatable(lockKey, node.minBranchTotalLevel());
                g.drawString(font, lockText, cx + (cardW - font.width(lockText)) / 2, cardY + 46, COLOR_ORANGE, false);
            }

            Component btnLabel = Component.translatable(maxed ? "gui.piranport.engineering_bureau.btn_max"
                    : (unlocked ? "gui.piranport.engineering_bureau.btn_upgrade" : "gui.piranport.engineering_bureau.btn_locked"));
            ui.button(cx + 5, cardY + 61, cardW - 10, 15, btnLabel, canUpgrade, canUpgrade,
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
}
