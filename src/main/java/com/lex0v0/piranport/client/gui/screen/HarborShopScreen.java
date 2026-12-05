package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.HarborShopMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModItems;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 港区商店（艾拉）多币种兑换界面（384×236 等比缩放）：开放战利品商店，数据驱动预留功勋/战备券分页（有数据即自动亮起）。
public final class HarborShopScreen extends AbstractHarborScreen<HarborShopMenu> {
    private static final int LIST_X = RIGHT_X + 5;
    private static final int LIST_Y = RIGHT_Y + 23;
    private static final int LIST_W = RIGHT_W - 10;
    private static final int LIST_H = RIGHT_H - 27;
    private static final int ROW_H = 22;
    private static final int VISIBLE_ROWS = 4;

    private static final NpcTradeOffer.CurrencyType[] CURRENCIES = {
            NpcTradeOffer.CurrencyType.TROPHY,
            NpcTradeOffer.CurrencyType.MERIT,
            NpcTradeOffer.CurrencyType.REQUISITION_TICKET
    };

    private NpcTradeOffer.CurrencyType activeCurrency = NpcTradeOffer.CurrencyType.TROPHY;
    private int scrollOffset = 0;

    public HarborShopScreen(HarborShopMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.harbor_shop.title");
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

        // 左侧：艾拉 3D 预览 + 战利品余额 + 商铺问候台词
        NavalGuiTheme.drawPanel(g, style, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H);
        renderScaledPortrait(g, style, x + LEFT_X + 5, y + LEFT_Y + 5, LEFT_W - 10, 77,
                ClientNpcPreviewCache.ella(), Component.translatable("entity.piranport.port_ella"));

        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        int ticketCount = countPlayerItem(ModItems.REQUISITION_TICKET.get());
        int meritCount = countPlayerItem(ModItems.MERIT_MEDAL.get());
        int statY = y + LEFT_Y + 86;
        g.fill(x + LEFT_X + 4, statY, x + LEFT_X + LEFT_W - 4, statY + 1, NavalGuiTheme.DIVIDER);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.trophy_balance", trophyCount),
                x + LEFT_X + 6, statY + 3, COLOR_GOLD, false);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.ticket_balance", ticketCount),
                x + LEFT_X + 6, statY + 13, 0xFF66D9FF, false);
        g.drawString(font, Component.translatable("gui.piranport.port_ella.merit_balance", meritCount),
                x + LEFT_X + 6, statY + 23, 0xFFFF9AD5, false);

        int speechTop = statY + 36;
        if (liveCooldownSec > 0) {
            g.drawString(font, Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec),
                    x + LEFT_X + 6, statY + 34, COLOR_ORANGE, false);
            speechTop = statY + 46;
        }
        g.fill(x + LEFT_X + 4, speechTop - 2, x + LEFT_X + LEFT_W - 4, speechTop - 1, NavalGuiTheme.DIVIDER);
        List<FormattedCharSequence> lines = font.split(resolveShopGreeting(snap), LEFT_W - 12);
        for (int i = 0; i < Math.min(5, lines.size()); i++) {
            g.drawString(font, lines.get(i), x + LEFT_X + 6, speechTop + 2 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }

        // 右侧多币种分页：战利品 / 功勋（预留）/ 战备券（预留）
        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        int tabW = 84;
        String[] tabKeys = {
                "gui.piranport.harbor_shop.tab.trophy",
                "gui.piranport.harbor_shop.tab.merit",
                "gui.piranport.harbor_shop.tab.requisition"
        };
        for (int i = 0; i < CURRENCIES.length; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 2);
            int ty = y + RIGHT_Y + 4;
            boolean hasOffers = i == 0 || !NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, CURRENCIES[i]).isEmpty();
            boolean hovered = hasOffers && inRect(mouseX, mouseY, tx, ty, tabW, 16);
            NavalGuiTheme.drawTab(g, font, style, tx, ty, tabW, 16,
                    Component.translatable(tabKeys[i]), activeCurrency == CURRENCIES[i], hovered);
            if (!hasOffers) {
                g.fill(tx + 3, ty + 1, tx + tabW - 1, ty + 15, 0x66061320);
            }
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        List<NpcTradeOffer> offers = NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, activeCurrency);
        int maxScroll = Math.max(0, offers.size() - VISIBLE_ROWS);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= offers.size()) break;
            NpcTradeOffer offer = offers.get(idx);
            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            boolean rowHover = inRect(mouseX, mouseY, rx, ry, LIST_W, ROW_H);

            boolean relayLocked = "abyssal_relay_unlock".equals(offer.category()) && !snap.abyssalCampaignRelayClaimed();
            boolean canLimit = !relayLocked && NpcLedgerMath.canPurchaseOffer(
                    offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                    snap.dailyTradeCounts(), snap.weeklyTradeCounts(),
                    snap.totalCommissionsCompleted());
            boolean affordable = canAffordOffer(offer, trophyCount, ticketCount, meritCount);
            boolean canBuy = actionsAllowed && canLimit && affordable;

            NavalGuiTheme.drawListRow(g, style, rx, ry, LIST_W, ROW_H, canLimit, false, rowHover);

            ItemStack icon = previewStackForOffer(offer);
            if (!icon.isEmpty()) {
                g.renderItem(icon, rx + 3, ry + 3);
            }
            Component name = offer.titleKey().isBlank() ? icon.getHoverName() : Component.translatable(offer.titleKey());
            g.drawString(font, font.plainSubstrByWidth(name.getString(), 118), rx + 23, ry + 3,
                    canLimit ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            String limitStr = relayLocked
                    ? Component.translatable("gui.piranport.harbor_shop.relay_locked_hint").getString()
                    : formatOfferLimit(offer, snap);
            g.drawString(font, limitStr, rx + 23, ry + 13, NavalGuiTheme.TEXT_MUTED, false);

            String priceStr = offer.extraItemCosts().isEmpty()
                    ? (offer.costTrophy() + "×")
                    : (offer.costTrophy() + "×+" + offer.extraItemCosts().size());
            g.drawString(font, priceStr, rx + LIST_W - (offer.extraItemCosts().isEmpty() ? 76 : 86), ry + 7,
                    affordable ? COLOR_GOLD : COLOR_RED, false);
            Item currencyIconItem = NpcTransactionService.resolveCurrencyItem(offer.currencyType());
            if (currencyIconItem != null) {
                g.renderItem(new ItemStack(currencyIconItem), rx + LIST_W - 62, ry + 3);
            }

            int btnX = rx + LIST_W - 44;
            int btnY = ry + 3;
            Component btnLabel = relayLocked
                    ? Component.translatable("gui.piranport.harbor_shop.locked")
                    : (canLimit
                    ? Component.translatable("gui.piranport.port_ella.buy")
                    : Component.translatable("gui.piranport.port_ella.sold_out"));
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, 40, 16,
                    btnLabel, inRect(mouseX, mouseY, btnX, btnY, 40, 16), canBuy, canBuy);
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + LIST_Y, LIST_H - 2, offers.size(), VISIBLE_ROWS, scrollOffset);
    }

    @Override
    protected void renderHarborTooltips(GuiGraphics g, int smx, int smy, int screenX, int screenY) {
        int x = leftPos;
        int y = topPos;
        int tabW = 84;
        for (int i = 1; i < CURRENCIES.length; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 2);
            int ty = y + RIGHT_Y + 4;
            if (inRect(smx, smy, tx, ty, tabW, 16)) {
                if (NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, CURRENCIES[i]).isEmpty()) {
                    g.renderComponentTooltip(font, List.of(
                            Component.translatable("gui.piranport.harbor_shop.currency_reserved").withStyle(ChatFormatting.GRAY)),
                            screenX, screenY);
                    return;
                }
                if (CURRENCIES[i] == NpcTradeOffer.CurrencyType.REQUISITION_TICKET && Config.areAllCampaignSitesDisabled()) {
                    g.renderComponentTooltip(font, List.of(
                            Component.translatable("gui.piranport.harbor_shop.campaigns_disabled").withStyle(ChatFormatting.YELLOW)),
                            screenX, screenY);
                    return;
                }
            }
        }
        List<NpcTradeOffer> offers = NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, activeCurrency);
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= offers.size()) break;
            NpcTradeOffer offer = offers.get(idx);
            if (offer.extraItemCosts().isEmpty()) continue;
            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            if (inRect(smx, smy, rx, ry, LIST_W - 46, ROW_H)) {
                java.util.List<Component> lines = new java.util.ArrayList<>();
                Item currencyItem = NpcTransactionService.resolveCurrencyItem(offer.currencyType());
                if (offer.costTrophy() > 0 && currencyItem != null) {
                    lines.add(Component.literal(offer.costTrophy() + "× ")
                            .append(currencyItem.getDescription()).withStyle(ChatFormatting.GOLD));
                }
                for (var cost : offer.extraItemCosts()) {
                    var item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(net.minecraft.world.item.Items.AIR);
                    if (item != net.minecraft.world.item.Items.AIR) {
                        lines.add(Component.literal(cost.count() + "× ")
                                .append(item.getDescription()).withStyle(ChatFormatting.AQUA));
                    }
                }
                g.renderComponentTooltip(font, lines, screenX, screenY);
                return;
            }
        }
    }

    private boolean canAffordOffer(NpcTradeOffer offer, int trophyCount, int ticketCount, int meritCount) {
        java.util.Map<net.minecraft.world.item.Item, Integer> needed = new java.util.LinkedHashMap<>();
        Item currencyItem = NpcTransactionService.resolveCurrencyItem(offer.currencyType());
        if (offer.costTrophy() > 0) {
            if (currencyItem == null) return false;
            needed.merge(currencyItem, offer.costTrophy(), Integer::sum);
        }
        for (var extra : offer.extraItemCosts()) {
            var item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(net.minecraft.world.item.Items.AIR);
            if (item == net.minecraft.world.item.Items.AIR) return false;
            needed.merge(item, extra.count(), Integer::sum);
        }
        for (var entry : needed.entrySet()) {
            int have = entry.getKey() == ModItems.NAVAL_TROPHY.get()
                    ? trophyCount
                    : (entry.getKey() == ModItems.REQUISITION_TICKET.get()
                    ? ticketCount
                    : (entry.getKey() == ModItems.MERIT_MEDAL.get() ? meritCount : countPlayerItem(entry.getKey())));
            if (have < entry.getValue()) return false;
        }
        return true;
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        if (button != 0) return false;
        int x = leftPos;
        int y = topPos;
        int tabW = 84;
        for (int i = 0; i < CURRENCIES.length; i++) {
            int tx = x + RIGHT_X + 5 + i * (tabW + 2);
            int ty = y + RIGHT_Y + 4;
            if (inRect(smx, smy, tx, ty, tabW, 16)) {
                boolean hasOffers = i == 0 || !NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, CURRENCIES[i]).isEmpty();
                if (hasOffers) {
                    activeCurrency = CURRENCIES[i];
                    scrollOffset = 0;
                    playClick();
                }
                return true;
            }
        }

        List<NpcTradeOffer> offers = NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, activeCurrency);
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= offers.size()) break;
            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            if (inRect(smx, smy, rx + LIST_W - 44, ry + 3, 40, 16)) {
                playClick();
                NpcNetworking.sendAction(menu.containerId,
                        PortNpcActionPayload.ActionType.BUY_OFFER, offers.get(idx).id());
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        if (inRect(smx, smy, leftPos + RIGHT_X, topPos + RIGHT_Y, RIGHT_W, RIGHT_H)) {
            scrollOffset = Math.max(0, scrollOffset - (scrollY > 0 ? 1 : -1));
            return true;
        }
        return false;
    }

    private Component resolveShopGreeting(PlayerNpcLedgerData.Snapshot snap) {
        NpcProfileDefinition profile = NpcCatalog.profile(NpcCatalog.ELLA_PROFILE_ID).orElse(null);
        if (profile == null || profile.greetingStages().isEmpty()) {
            return Component.translatable("npc.piranport.ella.shop.default");
        }
        for (var stage : profile.greetingStages()) {
            if (stage.requireItemId() != null) {
                Item req = BuiltInRegistries.ITEM.getOptional(stage.requireItemId()).orElse(Items.AIR);
                if (req == Items.AIR || countPlayerItem(req) <= 0) continue;
            }
            if (snap.totalCommissionsCompleted() < stage.minCommissionsCompleted()) continue;
            return Component.translatable(stage.textKey());
        }
        return Component.translatable("npc.piranport.ella.shop.default");
    }

    private int countPlayerItem(Item item) {
        var player = Minecraft.getInstance().player;
        if (player == null || item == null || item == Items.AIR) return 0;
        return InventoryUtil.countMatching(player.getInventory(), s -> s.is(item));
    }

    private static ItemStack previewStackForOffer(NpcTradeOffer offer) {
        return switch (offer.rewardType()) {
            case ITEM -> BuiltInRegistries.ITEM.getOptional(offer.rewardTarget())
                    .map(i -> new ItemStack(i, offer.rewardCount())).orElse(ItemStack.EMPTY);
            case EQUIPMENT -> EquipmentDefinitions.find(offer.rewardTarget()).isPresent()
                    ? EquipmentRules.create(offer.rewardTarget()) : ItemStack.EMPTY;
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
            case RIGGING_CORE -> ShipDefinitions.byId(offer.rewardTarget()) != null
                    ? RiggingCoreRules.create(offer.rewardTarget())
                    : new ItemStack(ModItems.RIGGING_CORE.get());
        };
    }

    private static String formatOfferLimit(NpcTradeOffer offer, PlayerNpcLedgerData.Snapshot snap) {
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
}
