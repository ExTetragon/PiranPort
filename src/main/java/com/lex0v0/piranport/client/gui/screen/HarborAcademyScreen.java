package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.HarborAcademyMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.rigging.ExperienceMath;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

// 港区学院（教官胜利号）界面（384×236 等比缩放）：页签 1 单核 10 门核心战术研修与自由装卸 + 页签 2 实弹演习速训。
public final class HarborAcademyScreen extends AbstractHarborScreen<HarborAcademyMenu> {
    private static final int TAB_TACTICS = 0;
    private static final int TAB_DRILL = 1;

    private static final int GRID_X = RIGHT_X + 5;
    private static final int GRID_Y = RIGHT_Y + 46;
    private static final int CARD_W = 124;
    private static final int CARD_H = 34;
    private static final int CARD_GAP_X = 4;
    private static final int CARD_GAP_Y = 2;
    private static final int VISIBLE_GRID_ROWS = 2;

    private int activeTab = TAB_TACTICS;
    private int scrollRow = 0;
    private ResourceLocation pendingOverwriteTacticId = null;

    public HarborAcademyScreen(HarborAcademyMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.harbor_academy.title");
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean actionsAllowed = liveCooldownSec == 0;
        boolean hasValidCore = self.hasCore() && self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID;

        renderHarborChrome(g, style, mouseX, mouseY, snap);

        // 左侧栏：教官胜利号 3D 预览 + 当前穿戴核心熟练度进度与槽位概览
        NavalGuiTheme.drawPanel(g, style, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H);
        renderScaledPortrait(g, style, x + LEFT_X + 5, y + LEFT_Y + 5, LEFT_W - 10, 74,
                ClientNpcPreviewCache.victory(), Component.translatable("entity.piranport.port_victory"));

        int infoY = y + LEFT_Y + 82;
        g.fill(x + LEFT_X + 4, infoY, x + LEFT_X + LEFT_W - 4, infoY + 1, NavalGuiTheme.DIVIDER);
        if (!hasValidCore) {
            List<FormattedCharSequence> noCore = font.split(
                    Component.translatable("gui.piranport.harbor_academy.no_core"), LEFT_W - 12);
            for (int i = 0; i < Math.min(5, noCore.size()); i++) {
                g.drawString(font, noCore.get(i), x + LEFT_X + 6, infoY + 10 + i * 11, COLOR_ORANGE, false);
            }
        } else {
            var shipDef = self.shipId().map(ShipDefinitions::byId).orElse(null);
            Component shipName = shipDef != null
                    ? Component.translatable(shipDef.translationKey())
                    : Component.translatable("item.piranport.rigging_core");
            int nameColor = shipDef != null ? (0xFF000000 | shipDef.tier().colorRgb()) : COLOR_CYAN;
            ResourceLocation coreSkin = self.shipId().map(ShipgirlSkinResolver::resolveShipSkin).orElse(null);
            int nameX = x + LEFT_X + 6;
            int nameMaxW = LEFT_W - 12;
            if (coreSkin != null) {
                g.fill(x + LEFT_X + 5, infoY + 2, x + LEFT_X + 17, infoY + 14, 0xFF1F4258);
                ShipgirlSkinResolver.drawShipFace(g, coreSkin, x + LEFT_X + 6, infoY + 3, 10, 1.0F);
                nameX = x + LEFT_X + 19;
                nameMaxW = LEFT_W - 25;
            }
            g.drawString(font, font.plainSubstrByWidth(shipName.getString(), nameMaxW),
                    nameX, infoY + 4, nameColor, false);

            int prof = self.proficiency();
            int pTier = CoreTacticMath.proficiencyTier(prof);
            int slotLimit = CoreTacticMath.slotLimitForProficiency(prof);
            String tierKey = pTier >= 2 ? "gui.piranport.harbor_academy.tier_ace"
                    : (pTier == 1 ? "gui.piranport.harbor_academy.tier_elite" : "gui.piranport.harbor_academy.tier_normal");
            int tierColor = pTier >= 2 ? COLOR_GOLD : (pTier == 1 ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED);
            String profLine = Component.translatable(tierKey).getString() + " " + prof + "/" + CoreTacticMath.PROFICIENCY_MAX;
            g.drawString(font, font.plainSubstrByWidth(profLine, LEFT_W - 12), x + LEFT_X + 6, infoY + 15, tierColor, false);

            int barX = x + LEFT_X + 6;
            int barY = infoY + 26;
            int barW = LEFT_W - 12;
            g.fill(barX, barY, barX + barW, barY + 4, 0xFF0A1D2D);
            int fillW = Math.round(barW * Mth.clamp(prof / (float) CoreTacticMath.PROFICIENCY_MAX, 0.0F, 1.0F));
            g.fill(barX, barY, barX + fillW, barY + 4, pTier >= 2 ? COLOR_GOLD : COLOR_CYAN);

            // 槽位装配概览
            int slotY = barY + 8;
            g.drawString(font, Component.translatable("gui.piranport.harbor_academy.slots",
                    self.equippedTactics().size(), slotLimit), x + LEFT_X + 6, slotY, NavalGuiTheme.TEXT_MAIN, false);
            for (int i = 0; i < 3; i++) {
                int sy = slotY + 11 + i * 12;
                boolean unlocked = i < slotLimit;
                ResourceLocation eqId = i < self.equippedTactics().size() ? self.equippedTactics().get(i) : null;
                String label;
                int col;
                if (!unlocked) {
                    label = Component.translatable("gui.piranport.harbor_academy.slot_locked", i == 1 ? 100 : 200).getString();
                    col = 0xFF6B7F8F;
                } else if (eqId != null) {
                    label = "● " + Component.translatable("tactic.piranport." + eqId.getPath()).getString();
                    col = COLOR_GREEN;
                } else {
                    label = Component.translatable("gui.piranport.harbor_academy.slot_empty").getString();
                    col = NavalGuiTheme.TEXT_MUTED;
                }
                g.drawString(font, font.plainSubstrByWidth(label, LEFT_W - 12), x + LEFT_X + 6, sy, col, false);
            }

            // 底部玩家当前固定 XP 点数
            int xpNow = currentPlayerTotalXp();
            g.drawString(font, Component.translatable("gui.piranport.harbor_academy.xp_points", xpNow),
                    x + LEFT_X + 6, y + LEFT_Y + LEFT_H - 13, COLOR_GOLD, false);
        }

        // 右侧主面板与双页签
        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        int tabW = 126;
        String[] tabKeys = {
                "gui.piranport.harbor_academy.tab.tactics",
                "gui.piranport.harbor_academy.tab.drill"
        };
        for (int i = 0; i < 2; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 4);
            int ty = y + RIGHT_Y + 4;
            NavalGuiTheme.drawTab(g, font, style, tx, ty, tabW, 16,
                    Component.translatable(tabKeys[i]), activeTab == i, inRect(mouseX, mouseY, tx, ty, tabW, 16));
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (activeTab == TAB_TACTICS) {
            renderTacticsTab(g, style, x, y, mouseX, mouseY, self, hasValidCore, actionsAllowed);
        } else {
            renderDrillTab(g, style, x, y, mouseX, mouseY, self, hasValidCore, actionsAllowed);
        }
    }

    private void renderTacticsTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerRiggingSummary.SelfSummary self, boolean hasValidCore, boolean actionsAllowed) {
        // 顶部：正在研修置顶条（含 80 XP 辅导 +25% 与按剩余比例固定 XP 一键结业按钮）
        int topX = x + RIGHT_X + 5;
        int topY = y + RIGHT_Y + 23;
        int topW = RIGHT_W - 10;
        int topH = 20;
        NavalGuiTheme.drawPanel(g, style, topX, topY, topW, topH);

        int xpNow = currentPlayerTotalXp();
        boolean creative = isClientCreative();
        var activeOpt = hasValidCore ? self.activeTraining() : java.util.Optional.<com.lex0v0.piranport.content.item.rigging.RiggingTacticsData.ActiveTraining>empty();
        if (activeOpt.isEmpty()) {
            g.drawString(font, Component.translatable("gui.piranport.harbor_academy.no_active_training"),
                    topX + 5, topY + 6, NavalGuiTheme.TEXT_MUTED, false);
        } else {
            var tr = activeOpt.get();
            int pct = Math.round(tr.progress() / 10.0F);
            String title = Component.translatable("tactic.piranport." + tr.tacticId().getPath()).getString();
            g.drawString(font, font.plainSubstrByWidth(title + " " + pct + "%", 118), topX + 4, topY + 3, COLOR_GOLD, false);
            g.fill(topX + 4, topY + 13, topX + 120, topY + 17, 0xFF0A1D2D);
            g.fill(topX + 4, topY + 13, topX + 4 + Math.round(116 * (tr.progress() / 1000.0F)), topY + 17, COLOR_CYAN);

            int b1X = topX + 124;
            int b1W = 62;
            boolean canBoost = actionsAllowed && (creative || xpNow >= CoreTacticMath.XP_BOOST_COST);
            NavalGuiTheme.drawButton(g, font, style, b1X, topY + 2, b1W, 16,
                    Component.translatable("gui.piranport.harbor_academy.btn_boost", CoreTacticMath.XP_BOOST_COST),
                    inRect(mouseX, mouseY, b1X, topY + 2, b1W, 16), canBoost, canBoost);

            int gradXp = CoreTacticMath.computeInstantGraduateXp(tr.progress());
            int b2X = b1X + b1W + 3;
            int b2W = topW - (b2X - topX) - 3;
            boolean canGrad = actionsAllowed && (creative || xpNow >= gradXp);
            NavalGuiTheme.drawButton(g, font, style, b2X, topY + 2, b2W, 16,
                    Component.translatable("gui.piranport.harbor_academy.btn_graduate", gradXp),
                    inRect(mouseX, mouseY, b2X, topY + 2, b2W, 16), canGrad, canGrad);
        }

        // 下方 2 列滚动网格展示全部核心战术
        List<CoreTacticDefinition> tactics = NpcCatalog.effectiveCoreTactics();
        int totalRows = (tactics.size() + 1) / 2;
        int maxScroll = Math.max(0, totalRows - VISIBLE_GRID_ROWS);
        scrollRow = Mth.clamp(scrollRow, 0, maxScroll);

        int slotLimit = hasValidCore ? CoreTacticMath.slotLimitForProficiency(self.proficiency()) : 0;
        for (int row = 0; row < VISIBLE_GRID_ROWS; row++) {
            for (int col = 0; col < 2; col++) {
                int idx = (scrollRow + row) * 2 + col;
                if (idx >= tactics.size()) break;
                CoreTacticDefinition def = tactics.get(idx);
                int cx = x + GRID_X + col * (CARD_W + CARD_GAP_X);
                int cy = y + GRID_Y + row * (CARD_H + CARD_GAP_Y);
                boolean hov = inRect(mouseX, mouseY, cx, cy, CARD_W, CARD_H);

                boolean equipped = hasValidCore && self.hasEquippedTactic(def.id());
                boolean learned = hasValidCore && self.hasLearnedTactic(def.id());
                boolean training = activeOpt.map(t -> t.tacticId().equals(def.id())).orElse(false);
                boolean pendingConfirm = def.id().equals(pendingOverwriteTacticId);

                NavalGuiTheme.drawListRow(g, style, cx, cy, CARD_W, CARD_H,
                        hasValidCore && (learned || training || canAffordEnroll(def)), equipped || training, hov);
                // 顶部状态色条：绿=已装 / 青=已学 / 金=研修中 / 灰=未学
                int accent = equipped ? COLOR_GREEN : (training ? COLOR_GOLD : (learned ? COLOR_CYAN : 0xFF556A7A));
                g.fill(cx + 1, cy + 1, cx + 3, cy + CARD_H - 1, accent);

                String nameStr = Component.translatable(def.titleKey()).getString();
                String stateTag = pendingConfirm
                        ? Component.translatable("gui.piranport.harbor_academy.tag_confirm").getString()
                        : (equipped ? Component.translatable("gui.piranport.harbor_academy.tag_equipped").getString()
                                : (training ? Component.translatable("gui.piranport.harbor_academy.tag_training").getString()
                                        : (learned ? Component.translatable("gui.piranport.harbor_academy.tag_learned").getString()
                                                : Component.translatable("gui.piranport.harbor_academy.tag_enroll").getString())));
                int tagW = font.width(stateTag);
                g.drawString(font, font.plainSubstrByWidth(nameStr, CARD_W - tagW - 12), cx + 6, cy + 3,
                        equipped ? COLOR_GREEN : (learned ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED), false);
                g.drawString(font, stateTag, cx + CARD_W - tagW - 4, cy + 3,
                        pendingConfirm ? COLOR_ORANGE : accent, false);

                String triggerStr = Component.translatable(def.triggerKey()).getString();
                g.drawString(font, font.plainSubstrByWidth(triggerStr, CARD_W - 10), cx + 6, cy + 14, COLOR_CYAN, false);
                String sumStr = Component.translatable(def.summaryKey()).getString();
                g.drawString(font, font.plainSubstrByWidth(sumStr, CARD_W - 10), cx + 6, cy + 23, NavalGuiTheme.TEXT_MUTED, false);
            }
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + GRID_Y, VISIBLE_GRID_ROWS * (CARD_H + CARD_GAP_Y) - 2,
                totalRows, VISIBLE_GRID_ROWS, scrollRow);
    }

    private void renderDrillTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerRiggingSummary.SelfSummary self, boolean hasValidCore, boolean actionsAllowed) {
        int px = x + RIGHT_X + 8;
        int py = y + RIGHT_Y + 26;
        int pw = RIGHT_W - 16;

        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_title"), px, py, COLOR_GOLD, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_milestones"), px, py + 12, COLOR_CYAN, false);

        int xpNow = currentPlayerTotalXp();
        int fuelNow = hasValidCore ? self.fuelAmount() : 0;
        int ammoInv = countPlayerAmmo();
        boolean creative = isClientCreative();
        int prof = hasValidCore ? self.proficiency() : 0;
        boolean maxed = prof >= CoreTacticMath.PROFICIENCY_MAX;

        boolean okXp = creative || xpNow >= CoreTacticMath.DRILL_XP_COST;
        boolean okFuel = creative || fuelNow >= CoreTacticMath.DRILL_FUEL_MB;
        // 客户端摘要不含核心弹药精确件数，提示背包余量并由服务端统筹背包+核心弹药库扣减
        boolean okAmmo = creative || ammoInv >= CoreTacticMath.DRILL_AMMO_COUNT || self.ammunitionOccupied() > 0;

        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_cost_xp",
                CoreTacticMath.DRILL_XP_COST, xpNow), px, py + 28, okXp ? COLOR_GREEN : COLOR_RED, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_cost_fuel",
                CoreTacticMath.DRILL_FUEL_MB, fuelNow), px, py + 40, okFuel ? COLOR_GREEN : COLOR_RED, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_cost_ammo",
                CoreTacticMath.DRILL_AMMO_COUNT, ammoInv), px, py + 52, okAmmo ? COLOR_GREEN : COLOR_ORANGE, false);

        int btnX = px;
        int btnY = py + 68;
        int btnW = pw;
        int btnH = 20;
        boolean canDrill = actionsAllowed && hasValidCore && !maxed && okXp && okFuel && okAmmo;
        Component btnText = !hasValidCore
                ? Component.translatable("gui.piranport.harbor_academy.no_core_short")
                : (maxed
                        ? Component.translatable("gui.piranport.harbor_academy.drill_maxed")
                        : Component.translatable("gui.piranport.harbor_academy.btn_drill",
                                CoreTacticMath.DRILL_PROFICIENCY_GAIN));
        NavalGuiTheme.drawButton(g, font, style, btnX, btnY, btnW, btnH, btnText,
                inRect(mouseX, mouseY, btnX, btnY, btnW, btnH), canDrill, canDrill);
    }

    @Override
    protected void renderHarborTooltips(GuiGraphics g, int smx, int smy, int screenX, int screenY) {
        if (activeTab != TAB_TACTICS) return;
        int x = leftPos;
        int y = topPos;
        List<CoreTacticDefinition> tactics = NpcCatalog.effectiveCoreTactics();
        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        for (int row = 0; row < VISIBLE_GRID_ROWS; row++) {
            for (int col = 0; col < 2; col++) {
                int idx = (scrollRow + row) * 2 + col;
                if (idx >= tactics.size()) break;
                int cx = x + GRID_X + col * (CARD_W + CARD_GAP_X);
                int cy = y + GRID_Y + row * (CARD_H + CARD_GAP_Y);
                if (!inRect(smx, smy, cx, cy, CARD_W, CARD_H)) continue;

                CoreTacticDefinition def = tactics.get(idx);
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable(def.titleKey()).withStyle(ChatFormatting.GOLD));
                lines.add(Component.translatable(def.category().translationKey()).withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable(def.triggerKey()).withStyle(ChatFormatting.AQUA));
                lines.add(Component.translatable(def.descKey()).withStyle(ChatFormatting.WHITE));
                if (!self.hasLearnedTactic(def.id())) {
                    lines.add(Component.translatable("gui.piranport.harbor_academy.enroll_cost_header").withStyle(ChatFormatting.YELLOW));
                    for (var cost : def.enrollCosts()) {
                        Item item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(Items.AIR);
                        int have = item == Items.AIR ? 0 : countPlayerItem(item);
                        Component name = item == Items.AIR ? Component.literal(cost.itemId().getPath()) : item.getDescription();
                        lines.add(Component.literal(" - ").append(name).append(" x" + cost.count() + " (" + have + ")")
                                .withStyle(have >= cost.count() ? ChatFormatting.GREEN : ChatFormatting.RED));
                    }
                    if (self.activeTraining().isPresent() && !self.activeTraining().get().tacticId().equals(def.id())) {
                        lines.add(Component.translatable("gui.piranport.harbor_academy.overwrite_warn").withStyle(ChatFormatting.RED));
                    }
                } else {
                    lines.add(Component.translatable("gui.piranport.harbor_academy.click_toggle_hint").withStyle(ChatFormatting.GREEN));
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

        int tabW = 126;
        for (int i = 0; i < 2; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 4);
            int ty = y + RIGHT_Y + 4;
            if (inRect(smx, smy, tx, ty, tabW, 16)) {
                activeTab = i;
                pendingOverwriteTacticId = null;
                playClick();
                return true;
            }
        }

        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        boolean hasValidCore = self.hasCore() && self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID;
        if (!hasValidCore) return false;

        if (activeTab == TAB_TACTICS) {
            // 顶部 XP 辅导与一键结业按钮
            if (self.activeTraining().isPresent()) {
                var tr = self.activeTraining().get();
                int topX = x + RIGHT_X + 5;
                int topY = y + RIGHT_Y + 23;
                int topW = RIGHT_W - 10;
                int b1X = topX + 124;
                int b1W = 62;
                int b2X = b1X + b1W + 3;
                int b2W = topW - (b2X - topX) - 3;
                if (inRect(smx, smy, b1X, topY + 2, b1W, 16)) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.ACADEMY_XP_BOOST, tr.tacticId(), 1);
                    return true;
                }
                if (inRect(smx, smy, b2X, topY + 2, b2W, 16)) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.ACADEMY_XP_BOOST, tr.tacticId(), 2);
                    return true;
                }
            }

            List<CoreTacticDefinition> tactics = NpcCatalog.effectiveCoreTactics();
            for (int row = 0; row < VISIBLE_GRID_ROWS; row++) {
                for (int col = 0; col < 2; col++) {
                    int idx = (scrollRow + row) * 2 + col;
                    if (idx >= tactics.size()) break;
                    int cx = x + GRID_X + col * (CARD_W + CARD_GAP_X);
                    int cy = y + GRID_Y + row * (CARD_H + CARD_GAP_Y);
                    if (!inRect(smx, smy, cx, cy, CARD_W, CARD_H)) continue;

                    CoreTacticDefinition def = tactics.get(idx);
                    playClick();
                    if (self.hasLearnedTactic(def.id())) {
                        pendingOverwriteTacticId = null;
                        NpcNetworking.sendAction(menu.containerId,
                                PortNpcActionPayload.ActionType.ACADEMY_TOGGLE_EQUIP, def.id());
                        return true;
                    }
                    if (self.activeTraining().isPresent() && self.activeTraining().get().tacticId().equals(def.id())) {
                        return true;
                    }
                    if (self.activeTraining().isPresent() && !def.id().equals(pendingOverwriteTacticId)) {
                        // 二次点击防误覆盖正在进行的未结业研修进度
                        pendingOverwriteTacticId = def.id();
                        return true;
                    }
                    pendingOverwriteTacticId = null;
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.ACADEMY_START_TRAINING, def.id());
                    return true;
                }
            }
        } else {
            int btnX = x + RIGHT_X + 8;
            int btnY = y + RIGHT_Y + 26 + 68;
            int btnW = RIGHT_W - 16;
            if (inRect(smx, smy, btnX, btnY, btnW, 20)) {
                playClick();
                NpcNetworking.sendAction(menu.containerId,
                        PortNpcActionPayload.ActionType.ACADEMY_DRILL, PortNpcActionPayload.NONE_ID);
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        if (activeTab == TAB_TACTICS && inRect(smx, smy, leftPos + RIGHT_X, topPos + RIGHT_Y, RIGHT_W, RIGHT_H)) {
            int totalRows = (NpcCatalog.effectiveCoreTactics().size() + 1) / 2;
            int maxScroll = Math.max(0, totalRows - VISIBLE_GRID_ROWS);
            scrollRow = Mth.clamp(scrollRow - (scrollY > 0 ? 1 : -1), 0, maxScroll);
            return true;
        }
        return false;
    }

    private boolean canAffordEnroll(CoreTacticDefinition def) {
        if (isClientCreative()) return true;
        for (var cost : def.enrollCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(Items.AIR);
            if (item == Items.AIR || countPlayerItem(item) < cost.count()) return false;
        }
        return true;
    }

    private int currentPlayerTotalXp() {
        var p = Minecraft.getInstance().player;
        if (p == null) return 0;
        return ExperienceMath.currentTotalXp(p.experienceLevel, p.experienceProgress);
    }

    private boolean isClientCreative() {
        var p = Minecraft.getInstance().player;
        return p != null && p.isCreative();
    }

    private int countPlayerItem(Item item) {
        var p = Minecraft.getInstance().player;
        if (p == null || item == null || item == Items.AIR) return 0;
        return InventoryUtil.countMatching(p.getInventory(), s -> s.is(item));
    }

    private int countPlayerAmmo() {
        var p = Minecraft.getInstance().player;
        if (p == null) return 0;
        return InventoryUtil.countMatching(p.getInventory(), s -> s.getItem() instanceof AmmunitionItem);
    }
}
