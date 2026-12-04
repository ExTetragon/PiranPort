package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.entity.npc.PortEllaEntity;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.menu.PortNpcMenu;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 港务官「艾拉」海军蓝复合界面（384×236，高精底纹 + 实时倒计时 + 战利品兑换/港务委托/调查简报）。
public final class PortNpcScreen extends AbstractContainerScreen<PortNpcMenu> {
    private static final int TAB_SHOP = 0;
    private static final int TAB_COMMISSIONS = 1;
    private static final int TAB_BRIEFINGS = 2;

    private static final int LEFT_X = 8;
    private static final int LEFT_Y = 25;
    private static final int LEFT_W = 96;
    private static final int LEFT_H = 203;

    private static final int RIGHT_X = 110;
    private static final int RIGHT_Y = 25;
    private static final int RIGHT_W = 266;
    private static final int RIGHT_H = 120;

    private static final int LIST_X = RIGHT_X + 5;
    private static final int LIST_Y = RIGHT_Y + 23;
    private static final int LIST_W = RIGHT_W - 10;
    private static final int LIST_H = RIGHT_H - 27;
    private static final int ROW_H = 22;
    private static final int VISIBLE_ROWS = 4;

    private int activeTab = TAB_SHOP;
    private int scrollOffset = 0;
    private ResourceLocation selectedBriefingId = null;

    public PortNpcScreen(PortNpcMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PortNpcMenu.GUI_WIDTH;
        this.imageHeight = PortNpcMenu.GUI_HEIGHT;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        int liveCooldownSec = NpcNetworking.liveClientCooldownSeconds();

        // 1. 高精 9-slice 窗口背景 + 开发工厂风格蓝色斜切标题带 + 右上角「传召」与「×」
        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, Component.translatable("gui.piranport.port_ella.title"));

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

        // 2. 左侧艾拉档案区（船坞同款 8px 战术网格预览框 + 胖次余额 + 委托计数 + 节点条件台词）
        NavalGuiTheme.drawPanel(g, style, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H);
        renderEllaPortrait(g, style, x + LEFT_X, y + LEFT_Y, mouseX, mouseY, snap);

        int trophyCount = countPlayerTrophies();
        int statY = y + LEFT_Y + 86;
        g.fill(x + LEFT_X + 4, statY, x + LEFT_X + LEFT_W - 4, statY + 1, NavalGuiTheme.DIVIDER);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.trophy_balance", trophyCount),
                x + LEFT_X + 6, statY + 5, 0xFFF2C85B, false);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.commissions_done", snap.totalCommissionsCompleted()),
                x + LEFT_X + 6, statY + 17, NavalGuiTheme.TEXT_MUTED, false);

        int speechTop = statY + 31;
        if (!snap.npcAlive()) {
            Component status = liveCooldownSec > 0
                    ? Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec)
                    : Component.translatable("gui.piranport.port_ella.status_absent");
            g.drawString(font, status, x + LEFT_X + 6, statY + 29, 0xFFEDB05D, false);
            speechTop = statY + 42;
        }

        // 节点条件台词
        g.fill(x + LEFT_X + 4, speechTop - 2, x + LEFT_X + LEFT_W - 4, speechTop - 1, NavalGuiTheme.DIVIDER);
        Component greeting = resolveGreetingText(snap);
        List<FormattedCharSequence> lines = font.split(greeting, LEFT_W - 12);
        int maxLines = Math.min(7, lines.size());
        for (int i = 0; i < maxLines; i++) {
            g.drawString(font, lines.get(i), x + LEFT_X + 6, speechTop + 2 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }

        // 3. 右侧复合业务区（3 斜切页签 + 内容凹框）
        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        int tabW = 84;
        String[] tabKeys = {
                "gui.piranport.port_ella.tab.shop",
                "gui.piranport.port_ella.tab.commissions",
                "gui.piranport.port_ella.tab.briefings"
        };
        for (int i = 0; i < 3; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 2);
            int ty = y + RIGHT_Y + 4;
            boolean hovered = inRect(mouseX, mouseY, tx, ty, tabW, 16);
            NavalGuiTheme.drawTab(g, font, style, tx, ty, tabW, 16,
                    Component.translatable(tabKeys[i]), activeTab == i, hovered);
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        if (activeTab == TAB_SHOP) {
            renderShopTab(g, style, x, y, mouseX, mouseY, snap, trophyCount);
        } else if (activeTab == TAB_COMMISSIONS) {
            renderCommissionsTab(g, style, x, y, mouseX, mouseY, snap);
        } else {
            renderBriefingsTab(g, style, x, y, mouseX, mouseY, snap);
        }

        // 4. 上下分隔线 + 底部原版玩家物品栏凹槽（3×9 + 1×9）
        g.fill(x + RIGHT_X, y + 148, x + RIGHT_X + RIGHT_W, y + 149, NavalGuiTheme.DIVIDER);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                NavalGuiTheme.drawSlot(g, x + PortNpcMenu.INV_X - 1 + col * 18, y + PortNpcMenu.INV_Y - 1 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            NavalGuiTheme.drawSlot(g, x + PortNpcMenu.INV_X - 1 + col * 18, y + PortNpcMenu.HOTBAR_Y - 1);
        }
    }

    private void renderEllaPortrait(
            GuiGraphics g, NavalWindowStyle style, int px, int py, int mouseX, int mouseY, PlayerNpcLedgerData.Snapshot snap) {
        NavalGuiTheme.drawPreviewPanel(g, style, px + 5, py + 5, LEFT_W - 10, 77);
        Minecraft mc = Minecraft.getInstance();
        PortEllaEntity ella = null;
        if (mc.level != null && snap.npcAlive()) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof PortEllaEntity pe && pe.getUUID().equals(snap.npcInstanceUuid())) {
                    ella = pe;
                    break;
                }
            }
        }
        if (ella != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, px + 7, py + 7, px + LEFT_W - 7, py + 80,
                    30, 0.0625F, mouseX, mouseY, ella);
        } else {
            Component label = Component.translatable("entity.piranport.port_ella");
            g.drawString(font, label, px + (LEFT_W - font.width(label)) / 2, py + 40, NavalGuiTheme.TEXT_MUTED, false);
        }
    }

    private void renderShopTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, int trophyCount) {
        List<NpcTradeOffer> offers = NpcCatalog.tradesForProfile(NpcCatalog.ELLA_PROFILE_ID);
        int maxScroll = Math.max(0, offers.size() - VISIBLE_ROWS);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= offers.size()) break;
            NpcTradeOffer offer = offers.get(idx);
            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            boolean rowHover = inRect(mouseX, mouseY, rx, ry, LIST_W, ROW_H);

            boolean canLimit = NpcLedgerMath.canPurchaseOffer(
                    offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                    snap.dailyTradeCounts(), snap.weeklyTradeCounts(),
                    snap.unlockedBriefings(), snap.totalCommissionsCompleted());
            boolean canBuy = snap.npcAlive() && canLimit && trophyCount >= offer.costTrophy();

            NavalGuiTheme.drawListRow(g, style, rx, ry, LIST_W, ROW_H, canLimit, false, rowHover);

            ItemStack icon = previewStackForOffer(offer);
            if (!icon.isEmpty()) {
                g.renderItem(icon, rx + 3, ry + 3);
            }

            Component name = offer.titleKey().isBlank()
                    ? icon.getHoverName()
                    : Component.translatable(offer.titleKey());
            String trimmed = font.plainSubstrByWidth(name.getString(), 118);
            g.drawString(font, trimmed, rx + 23, ry + 3, canLimit ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            g.drawString(font, formatOfferLimit(offer, snap), rx + 23, ry + 13, NavalGuiTheme.TEXT_MUTED, false);

            String priceStr = offer.costTrophy() + "×";
            g.drawString(font, priceStr, rx + LIST_W - 76, ry + 7,
                    trophyCount >= offer.costTrophy() ? 0xFFF2C85B : 0xFFEC7979, false);
            g.renderItem(new ItemStack(ModItems.NAVAL_TROPHY.get()), rx + LIST_W - 62, ry + 3);

            int btnX = rx + LIST_W - 44;
            int btnY = ry + 3;
            boolean btnHover = inRect(mouseX, mouseY, btnX, btnY, 40, 16);
            Component btnLabel = canLimit
                    ? Component.translatable("gui.piranport.port_ella.buy")
                    : Component.translatable("gui.piranport.port_ella.sold_out");
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, 40, 16, btnLabel, btnHover, canBuy, canBuy);
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + LIST_Y, LIST_H - 2, offers.size(), VISIBLE_ROWS, scrollOffset);
    }

    private void renderCommissionsTab(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap) {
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
            boolean ready = snap.npcAlive() && !slot.claimed() && progress >= def.requiredCount();
            NavalGuiTheme.drawListRow(g, style, rx, ry, LIST_W, ROW_H, !slot.claimed(), ready, rowHover);

            String tag = def.cycleType() == NpcCommissionDefinition.CycleType.WEEKLY ? "[周]" : "[日]";
            String titleStr = tag + " " + Component.translatable(def.titleKey()).getString();
            g.drawString(font, font.plainSubstrByWidth(titleStr, 154), rx + 5, ry + 3,
                    slot.claimed() ? NavalGuiTheme.TEXT_MUTED
                            : (def.cycleType() == NpcCommissionDefinition.CycleType.WEEKLY ? 0xFFF2C85B : NavalGuiTheme.TEXT_MAIN),
                    false);

            String progStr = progress + "/" + def.requiredCount() + "  → +" + def.rewardTrophy();
            g.drawString(font, progStr, rx + 5, ry + 13, ready ? 0xFF8ACB98 : NavalGuiTheme.TEXT_MUTED, false);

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
            PlayerNpcLedgerData.Snapshot snap) {
        List<NpcBriefingDefinition> briefings = NpcCatalog.briefingsForProfile(NpcCatalog.ELLA_PROFILE_ID);
        if (briefings.isEmpty()) return;
        if (selectedBriefingId == null) {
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
                    Component.translatable("gui.piranport.port_ella.briefing_locked"), docW - 10);
            for (int i = 0; i < Math.min(7, locked.size()); i++) {
                g.drawString(font, locked.get(i), docX + 5, docY + 8 + i * 10, 0xFFEDB05D, false);
            }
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

    private static void drawScrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        if (total <= visible || h <= 6) return;
        g.fill(x, y, x + 2, y + h, 0xFF0A1D2D);
        int maxScroll = total - visible;
        int thumbH = Math.max(12, h * visible / total);
        int thumbY = y + (h - thumbH) * scroll / Math.max(1, maxScroll);
        g.fill(x, thumbY, x + 2, thumbY + thumbH, NavalGuiTheme.ACCENT_CYAN);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = leftPos;
            int y = topPos;
            PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
            int liveCooldownSec = NpcNetworking.liveClientCooldownSeconds();

            if (inRect(mouseX, mouseY, x + imageWidth - 64, y + 3, 42, 14) && liveCooldownSec == 0) {
                playClick();
                NpcNetworking.sendAction(menu.containerId,
                        PortNpcActionPayload.ActionType.SUMMON_NPC, NpcCatalog.ELLA_PROFILE_ID);
                return true;
            }
            if (inRect(mouseX, mouseY, x + imageWidth - 18, y + 3, 14, 14)) {
                playClick();
                onClose();
                return true;
            }

            int tabW = 84;
            for (int i = 0; i < 3; i++) {
                int tx = x + RIGHT_X + 5 + i * (tabW + 2);
                int ty = y + RIGHT_Y + 4;
                if (inRect(mouseX, mouseY, tx, ty, tabW, 16)) {
                    activeTab = i;
                    scrollOffset = 0;
                    playClick();
                    return true;
                }
            }

            if (activeTab == TAB_SHOP) {
                List<NpcTradeOffer> offers = NpcCatalog.tradesForProfile(NpcCatalog.ELLA_PROFILE_ID);
                for (int i = 0; i < VISIBLE_ROWS; i++) {
                    int idx = scrollOffset + i;
                    if (idx >= offers.size()) break;
                    int rx = x + LIST_X;
                    int ry = y + LIST_Y + i * (ROW_H + 1);
                    if (inRect(mouseX, mouseY, rx + LIST_W - 44, ry + 3, 40, 16)) {
                        playClick();
                        NpcNetworking.sendAction(menu.containerId,
                                PortNpcActionPayload.ActionType.BUY_OFFER, offers.get(idx).id());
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
                    if (inRect(mouseX, mouseY, rx + LIST_W - 48, ry + 3, 44, 16)) {
                        playClick();
                        NpcNetworking.sendAction(menu.containerId,
                                PortNpcActionPayload.ActionType.CLAIM_COMMISSION, all.get(idx).commissionId());
                        return true;
                    }
                }
            } else if (activeTab == TAB_BRIEFINGS) {
                List<NpcBriefingDefinition> briefings = NpcCatalog.briefingsForProfile(NpcCatalog.ELLA_PROFILE_ID);
                for (int i = 0; i < Math.min(4, briefings.size()); i++) {
                    int bx = x + LIST_X;
                    int by = y + LIST_Y + i * 23;
                    if (inRect(mouseX, mouseY, bx, by, 84, 21)) {
                        selectedBriefingId = briefings.get(i).id();
                        scrollOffset = 0;
                        playClick();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (inRect(mouseX, mouseY, leftPos + RIGHT_X, topPos + RIGHT_Y, RIGHT_W, RIGHT_H)) {
            scrollOffset = Math.max(0, scrollOffset - (scrollY > 0 ? 1 : -1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    private Component resolveGreetingText(PlayerNpcLedgerData.Snapshot snap) {
        NpcProfileDefinition profile = NpcCatalog.profile(NpcCatalog.ELLA_PROFILE_ID).orElse(null);
        if (profile == null || profile.greetingStages().isEmpty()) {
            return Component.translatable("npc.piranport.ella.greeting.no_core");
        }
        boolean hasCore = ClientRiggingCache.self().hasCore() || playerHasItem(ModItems.RIGGING_CORE.get());
        for (var stage : profile.greetingStages()) {
            if (stage.requireHasCore() != null && stage.requireHasCore() != hasCore) continue;
            if (stage.requireItemId() != null) {
                Item req = BuiltInRegistries.ITEM.getOptional(stage.requireItemId()).orElse(Items.AIR);
                if (req == Items.AIR || !playerHasItem(req)) continue;
            }
            if (stage.requireUnlockedBriefing() != null
                    && !snap.unlockedBriefings().contains(stage.requireUnlockedBriefing())) {
                continue;
            }
            if (snap.totalCommissionsCompleted() < stage.minCommissionsCompleted()) continue;
            return Component.translatable(stage.textKey());
        }
        return Component.translatable("npc.piranport.ella.greeting.no_core");
    }

    private boolean playerHasItem(Item item) {
        var player = Minecraft.getInstance().player;
        return player != null && NpcTransactionService.countMatching(player.getInventory(), s -> s.is(item)) > 0;
    }

    private int countPlayerTrophies() {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        return NpcTransactionService.countMatching(player.getInventory(), s -> s.is(ModItems.NAVAL_TROPHY.get()));
    }

    private int currentCommissionProgress(PlayerNpcLedgerData.CommissionSlotState slot, NpcCommissionDefinition def) {
        if (slot.claimed()) return def.requiredCount();
        var player = Minecraft.getInstance().player;
        if (player == null) return slot.progress();
        return switch (def.objectiveType()) {
            case DELIVER_ITEM -> {
                Item target = BuiltInRegistries.ITEM.getOptional(def.target()).orElse(Items.AIR);
                yield target == Items.AIR ? 0 : Math.min(def.requiredCount(),
                        NpcTransactionService.countMatching(player.getInventory(), s -> s.is(target)));
            }
            case DELIVER_ITEM_TAG -> {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, def.target());
                yield Math.min(def.requiredCount(),
                        NpcTransactionService.countMatching(player.getInventory(), s -> s.is(tag)));
            }
            case DELIVER_BLUEPRINT -> Math.min(def.requiredCount(),
                    NpcTransactionService.countMatching(player.getInventory(), BlueprintRules::isValid));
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

    private static ItemStack previewStackForOffer(NpcTradeOffer offer) {
        return switch (offer.rewardType()) {
            case ITEM -> BuiltInRegistries.ITEM.getOptional(offer.rewardTarget())
                    .map(i -> new ItemStack(i, offer.rewardCount())).orElse(ItemStack.EMPTY);
            case EQUIPMENT -> com.lex0v0.piranport.domain.equipment.EquipmentDefinitions.find(offer.rewardTarget()).isPresent()
                    ? com.lex0v0.piranport.content.item.equipment.EquipmentRules.create(offer.rewardTarget())
                    : ItemStack.EMPTY;
            case SHIP_BLUEPRINT, EQUIPMENT_BLUEPRINT -> {
                List<BlueprintType> types = new ArrayList<>();
                for (ResourceLocation p : offer.blueprintPermits()) {
                    BlueprintType bt = BlueprintType.byId(p);
                    if (bt != null) types.add(bt);
                }
                if (types.isEmpty()) yield new ItemStack(ModItems.SHIP_BLUEPRINT.get());
                yield BlueprintRules.create(
                        offer.rewardType() == NpcTradeOffer.RewardType.SHIP_BLUEPRINT
                                ? BlueprintFamily.SHIP : BlueprintFamily.EQUIPMENT,
                        types);
            }
            case BRIEFING -> new ItemStack(Items.WRITABLE_BOOK);
            case RIGGING_CORE -> new ItemStack(ModItems.RIGGING_CORE.get());
        };
    }

    private static String formatOfferLimit(NpcTradeOffer offer, PlayerNpcLedgerData.Snapshot snap) {
        if (offer.rewardType() == NpcTradeOffer.RewardType.BRIEFING
                && snap.unlockedBriefings().contains(offer.rewardTarget())) {
            return Component.translatable("gui.piranport.port_ella.limit.unlocked").getString();
        }
        return switch (offer.limitType()) {
            case NONE -> "";
            case ONE_TIME -> {
                int used = snap.lifetimeCounts().getOrDefault(offer.id(), 0);
                int cap = Math.max(1, offer.limitCount());
                yield Component.translatable("gui.piranport.port_ella.limit.once", Math.max(0, cap - used), cap).getString();
            }
            case PER_DAILY -> {
                int used = snap.dailyTradeCounts().getOrDefault(offer.id(), 0);
                int cap = Math.max(1, offer.limitCount());
                yield Component.translatable("gui.piranport.port_ella.limit.daily", Math.max(0, cap - used), cap).getString();
            }
            case PER_WEEKLY -> {
                int used = snap.weeklyTradeCounts().getOrDefault(offer.id(), 0);
                int cap = Math.max(1, offer.limitCount());
                yield Component.translatable("gui.piranport.port_ella.limit.weekly", Math.max(0, cap - used), cap).getString();
            }
        };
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
