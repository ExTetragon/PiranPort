package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingTacticsData.ActiveTraining;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.rigging.ExperienceMath;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

// 港区学院（教官胜利号）界面（384×236 等比缩放）：页签 1 单核 10 门核心战术研修与自由装卸 + 页签 2 实弹演习速训。
public final class HarborAcademyScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int TAB_TACTICS = 0;
    private static final int TAB_DRILL = 1;

    private static final int GRID_X = RIGHT_X + 5;
    private static final int GRID_Y = RIGHT_Y + 46;
    private static final int CARD_W = 124;
    private static final int CARD_H = 34;
    private static final int CARD_GAP_X = 4;
    private static final int CARD_GAP_Y = 2;
    private static final int VISIBLE_GRID_ROWS = 2;
    private static final String[] TAB_KEYS = {
            "gui.piranport.harbor_academy.tab.tactics",
            "gui.piranport.harbor_academy.tab.drill"
    };

    private int activeTab = TAB_TACTICS;
    private int scrollRow = 0;
    private ResourceLocation pendingOverwriteTacticId = null;

    public HarborAcademyScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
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
        boolean actionsAllowed = menu.remoteMode() || NpcNetworking.liveClientCooldownSeconds() == 0;
        boolean hasValidCore = self.hasCore() && self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID;

        renderHarborChrome(g, style, mouseX, mouseY, snap);

        int infoY = renderPortraitSidebar(g, style, 74, ClientNpcPreviewCache.victory(),
                Component.translatable("entity.piranport.port_victory"));
        if (!hasValidCore) {
            UiFrame.drawWrappedText(g, font, Component.translatable("gui.piranport.harbor_academy.no_core"),
                    x + LEFT_X + 6, infoY + 10, LEFT_W - 12, 5, 11, COLOR_ORANGE);
        } else {
            renderCoreSummary(g, x, y, infoY, self);
        }

        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        int tabW = 126;
        for (int i = 0; i < TAB_KEYS.length; i++) {
            int tabIdx = i;
            ui.tab(x + RIGHT_X + 5 + i * (tabW + 4), y + RIGHT_Y + 4, tabW, 16,
                    Component.translatable(TAB_KEYS[i]), activeTab == i, true, () -> {
                        activeTab = tabIdx;
                        pendingOverwriteTacticId = null;
                    });
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (activeTab == TAB_TACTICS) {
            renderTacticsTab(g, style, x, y, self, hasValidCore, actionsAllowed);
        } else {
            renderDrillTab(g, x, y, self, hasValidCore, actionsAllowed);
        }
    }

    private void renderCoreSummary(GuiGraphics g, int x, int y, int infoY, PlayerRiggingSummary.SelfSummary self) {
        var shipDef = self.shipId().map(ShipDefinitions::byId).orElse(null);
        Component shipName = shipDef != null
                ? Component.translatable(shipDef.translationKey())
                : Component.translatable("item.piranport.rigging_core");
        int nameColor = shipDef != null ? (0xFF000000 | shipDef.tier().colorRgb()) : COLOR_CYAN;
        ResourceLocation coreShipId = self.shipId().orElse(null);
        int nameX = x + LEFT_X + 6;
        int nameMaxW = LEFT_W - 12;
        if (ShipgirlSkinResolver.hasShipListIcon(coreShipId)) {
            g.fill(x + LEFT_X + 5, infoY + 2, x + LEFT_X + 17, infoY + 14, 0xFF1F4258);
            ShipgirlSkinResolver.drawShipListIcon(g, coreShipId, x + LEFT_X + 6, infoY + 3, 10, 1.0F);
            nameX = x + LEFT_X + 19;
            nameMaxW = LEFT_W - 25;
        }
        g.drawString(font, font.plainSubstrByWidth(shipName.getString(), nameMaxW), nameX, infoY + 4, nameColor, false);

        int prof = self.proficiency();
        int pTier = CoreTacticMath.proficiencyTier(prof);
        int slotLimit = CoreTacticMath.slotLimitForProficiency(prof);
        String tierKey = pTier >= 2 ? "gui.piranport.harbor_academy.tier_ace"
                : (pTier == 1 ? "gui.piranport.harbor_academy.tier_elite" : "gui.piranport.harbor_academy.tier_normal");
        int tierColor = pTier >= 2 ? COLOR_GOLD : (pTier == 1 ? COLOR_CYAN : NavalGuiTheme.TEXT_MUTED);
        String profLine = Component.translatable(tierKey).getString() + " " + prof + "/" + CoreTacticMath.PROFICIENCY_MAX;
        g.drawString(font, font.plainSubstrByWidth(profLine, LEFT_W - 12), x + LEFT_X + 6, infoY + 15, tierColor, false);

        int barY = infoY + 26;
        UiFrame.drawProgressBar(g, x + LEFT_X + 6, barY, LEFT_W - 12, 4,
                prof / (float) CoreTacticMath.PROFICIENCY_MAX, 0xFF0A1D2D, pTier >= 2 ? COLOR_GOLD : COLOR_CYAN);

        int slotY = barY + 8;
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.slots",
                self.equippedTactics().size(), slotLimit), x + LEFT_X + 6, slotY, NavalGuiTheme.TEXT_MAIN, false);
        for (int i = 0; i < 3; i++) {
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
            g.drawString(font, font.plainSubstrByWidth(label, LEFT_W - 12), x + LEFT_X + 6, slotY + 11 + i * 12, col, false);
        }
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.xp_points", currentPlayerTotalXp()),
                x + LEFT_X + 6, y + LEFT_Y + LEFT_H - 13, COLOR_GOLD, false);
    }

    private void renderTacticsTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y,
            PlayerRiggingSummary.SelfSummary self, boolean hasValidCore, boolean actionsAllowed) {
        int topX = x + RIGHT_X + 5;
        int topY = y + RIGHT_Y + 23;
        int topW = RIGHT_W - 10;
        NavalGuiTheme.drawPanel(g, style, topX, topY, topW, 20);

        int xpNow = currentPlayerTotalXp();
        boolean creative = isClientCreative();
        Optional<ActiveTraining> activeOpt = hasValidCore ? self.activeTraining() : Optional.empty();
        if (activeOpt.isEmpty()) {
            g.drawString(font, Component.translatable("gui.piranport.harbor_academy.no_active_training"),
                    topX + 5, topY + 6, NavalGuiTheme.TEXT_MUTED, false);
        } else {
            ActiveTraining tr = activeOpt.get();
            String title = Component.translatable("tactic.piranport." + tr.tacticId().getPath()).getString();
            g.drawString(font, font.plainSubstrByWidth(title + " " + Math.round(tr.progress() / 10.0F) + "%", 118),
                    topX + 4, topY + 3, COLOR_GOLD, false);
            UiFrame.drawProgressBar(g, topX + 4, topY + 13, 116, 4, tr.progress() / 1000.0F, 0xFF0A1D2D, COLOR_CYAN);

            int b1X = topX + 124;
            boolean canBoost = actionsAllowed && (creative || xpNow >= CoreTacticMath.XP_BOOST_COST);
            ui.button(b1X, topY + 2, 62, 16,
                    Component.translatable("gui.piranport.harbor_academy.btn_boost", CoreTacticMath.XP_BOOST_COST),
                    canBoost, canBoost, () -> sendAction(ActionType.ACADEMY_XP_BOOST, tr.tacticId(), 1));

            int gradXp = CoreTacticMath.computeInstantGraduateXp(tr.progress());
            int b2X = b1X + 65;
            boolean canGrad = actionsAllowed && (creative || xpNow >= gradXp);
            ui.button(b2X, topY + 2, topW - (b2X - topX) - 3, 16,
                    Component.translatable("gui.piranport.harbor_academy.btn_graduate", gradXp),
                    canGrad, canGrad, () -> sendAction(ActionType.ACADEMY_XP_BOOST, tr.tacticId(), 2));
        }

        List<CoreTacticDefinition> tactics = NpcCatalog.effectiveCoreTactics();
        int totalRows = (tactics.size() + 1) / 2;
        scrollRow = Mth.clamp(scrollRow, 0, Math.max(0, totalRows - VISIBLE_GRID_ROWS));
        ui.onScroll(x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H, dy -> {
            int max = Math.max(0, (NpcCatalog.effectiveCoreTactics().size() + 1) / 2 - VISIBLE_GRID_ROWS);
            scrollRow = Mth.clamp(scrollRow - (dy > 0 ? 1 : -1), 0, max);
        });

        for (int row = 0; row < VISIBLE_GRID_ROWS; row++) {
            for (int col = 0; col < 2; col++) {
                int idx = (scrollRow + row) * 2 + col;
                if (idx >= tactics.size()) break;
                CoreTacticDefinition def = tactics.get(idx);
                int cx = x + GRID_X + col * (CARD_W + CARD_GAP_X);
                int cy = y + GRID_Y + row * (CARD_H + CARD_GAP_Y);

                boolean equipped = hasValidCore && self.hasEquippedTactic(def.id());
                boolean learned = hasValidCore && self.hasLearnedTactic(def.id());
                boolean training = activeOpt.map(t -> t.tacticId().equals(def.id())).orElse(false);
                boolean pendingConfirm = def.id().equals(pendingOverwriteTacticId);

                ui.row(cx, cy, CARD_W, CARD_H, hasValidCore && (learned || training || canAffordEnroll(def)),
                        equipped || training, hasValidCore, false, () -> onTacticCardClicked(self, def));
                ui.tooltip(cx, cy, CARD_W, CARD_H, () -> buildTacticTooltip(self, def));

                int accent = equipped ? COLOR_GREEN : (training ? COLOR_GOLD : (learned ? COLOR_CYAN : 0xFF556A7A));
                g.fill(cx + 1, cy + 1, cx + 3, cy + CARD_H - 1, accent);

                String nameStr = Component.translatable(def.titleKey()).getString();
                String stateTag = Component.translatable(pendingConfirm ? "gui.piranport.harbor_academy.tag_confirm"
                        : (equipped ? "gui.piranport.harbor_academy.tag_equipped"
                        : (training ? "gui.piranport.harbor_academy.tag_training"
                        : (learned ? "gui.piranport.harbor_academy.tag_learned"
                        : "gui.piranport.harbor_academy.tag_enroll")))).getString();
                int tagW = font.width(stateTag);
                g.drawString(font, font.plainSubstrByWidth(nameStr, CARD_W - tagW - 12), cx + 6, cy + 3,
                        equipped ? COLOR_GREEN : (learned ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED), false);
                g.drawString(font, stateTag, cx + CARD_W - tagW - 4, cy + 3, pendingConfirm ? COLOR_ORANGE : accent, false);
                g.drawString(font, font.plainSubstrByWidth(Component.translatable(def.triggerKey()).getString(), CARD_W - 10),
                        cx + 6, cy + 14, COLOR_CYAN, false);
                g.drawString(font, font.plainSubstrByWidth(Component.translatable(def.summaryKey()).getString(), CARD_W - 10),
                        cx + 6, cy + 23, NavalGuiTheme.TEXT_MUTED, false);
            }
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + GRID_Y, VISIBLE_GRID_ROWS * (CARD_H + CARD_GAP_Y) - 2,
                totalRows, VISIBLE_GRID_ROWS, scrollRow);
    }

    private void onTacticCardClicked(PlayerRiggingSummary.SelfSummary self, CoreTacticDefinition def) {
        if (self.hasLearnedTactic(def.id())) {
            pendingOverwriteTacticId = null;
            sendAction(ActionType.ACADEMY_TOGGLE_EQUIP, def.id());
            return;
        }
        if (self.activeTraining().isPresent() && self.activeTraining().get().tacticId().equals(def.id())) return;
        if (self.activeTraining().isPresent() && !def.id().equals(pendingOverwriteTacticId)) {
            // 二次点击防误覆盖正在进行的未结业研修进度
            pendingOverwriteTacticId = def.id();
            return;
        }
        pendingOverwriteTacticId = null;
        sendAction(ActionType.ACADEMY_START_TRAINING, def.id());
    }

    private List<Component> buildTacticTooltip(PlayerRiggingSummary.SelfSummary self, CoreTacticDefinition def) {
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
        return lines;
    }

    private void renderDrillTab(
            GuiGraphics g, int x, int y,
            PlayerRiggingSummary.SelfSummary self, boolean hasValidCore, boolean actionsAllowed) {
        int px = x + RIGHT_X + 8;
        int py = y + RIGHT_Y + 26;
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_title"), px, py, COLOR_GOLD, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_milestones"), px, py + 12, COLOR_CYAN, false);

        int xpNow = currentPlayerTotalXp();
        int fuelNow = hasValidCore ? self.fuelAmount() : 0;
        int ammoInv = countPlayerAmmo();
        boolean creative = isClientCreative();
        boolean maxed = hasValidCore && self.proficiency() >= CoreTacticMath.PROFICIENCY_MAX;
        boolean okXp = creative || xpNow >= CoreTacticMath.DRILL_XP_COST;
        boolean okFuel = creative || fuelNow >= CoreTacticMath.DRILL_FUEL_MB;
        boolean okAmmo = creative || ammoInv >= CoreTacticMath.DRILL_AMMO_COUNT || self.ammunitionOccupied() > 0;

        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_cost_xp",
                CoreTacticMath.DRILL_XP_COST, xpNow), px, py + 28, okXp ? COLOR_GREEN : COLOR_RED, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_cost_fuel",
                CoreTacticMath.DRILL_FUEL_MB, fuelNow), px, py + 40, okFuel ? COLOR_GREEN : COLOR_RED, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_academy.drill_cost_ammo",
                CoreTacticMath.DRILL_AMMO_COUNT, ammoInv), px, py + 52, okAmmo ? COLOR_GREEN : COLOR_ORANGE, false);

        boolean canDrill = actionsAllowed && hasValidCore && !maxed && okXp && okFuel && okAmmo;
        Component btnText = !hasValidCore
                ? Component.translatable("gui.piranport.harbor_academy.no_core_short")
                : (maxed ? Component.translatable("gui.piranport.harbor_academy.drill_maxed")
                : Component.translatable("gui.piranport.harbor_academy.btn_drill", CoreTacticMath.DRILL_PROFICIENCY_GAIN));
        ui.button(px, py + 68, RIGHT_W - 16, 20, btnText, canDrill, canDrill, hasValidCore,
                () -> sendAction(ActionType.ACADEMY_DRILL, PortNpcActionPayload.NONE_ID));
    }

    private boolean canAffordEnroll(CoreTacticDefinition def) {
        if (isClientCreative()) return true;
        for (var cost : def.enrollCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(Items.AIR);
            if (item == Items.AIR || countPlayerItem(item) < cost.count()) return false;
        }
        return true;
    }

    private static int currentPlayerTotalXp() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : ExperienceMath.currentTotalXp(p.experienceLevel, p.experienceProgress);
    }

    private static boolean isClientCreative() {
        var p = Minecraft.getInstance().player;
        return p != null && p.isCreative();
    }

    private static int countPlayerAmmo() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : InventoryUtil.countMatching(p.getInventory(), s -> s.getItem() instanceof AmmunitionItem);
    }
}
