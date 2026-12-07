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
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 港区商店（艾拉）多币种兑换界面（384×236 等比缩放）：开放战利品商店，数据驱动预留功勋/战备券分页（有数据即自动亮起）。
public final class HarborShopScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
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
    private static final String[] TAB_KEYS = {
            "gui.piranport.harbor_shop.tab.trophy",
            "gui.piranport.harbor_shop.tab.merit",
            "gui.piranport.harbor_shop.tab.requisition"
    };

    private NpcTradeOffer.CurrencyType activeCurrency = NpcTradeOffer.CurrencyType.TROPHY;
    private int scrollOffset = 0;

    public HarborShopScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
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

        int statY = renderPortraitSidebar(g, style, 77, ClientNpcPreviewCache.ella(),
                Component.translatable("entity.piranport.port_ella"));
        int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
        int ticketCount = countPlayerItem(ModItems.REQUISITION_TICKET.get());
        int meritCount = countPlayerItem(ModItems.MERIT_MEDAL.get());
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
        renderSpeechBox(g, speechTop,
                resolveProfileGreeting(NpcCatalog.ELLA_PROFILE_ID, "npc.piranport.ella.shop.default", snap, null), 5, 2);

        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        ui.onScroll(x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H,
                dy -> scrollOffset = Math.max(0, scrollOffset - (dy > 0 ? 1 : -1)));

        int tabW = 84;
        for (int i = 0; i < CURRENCIES.length; i++) {
            NpcTradeOffer.CurrencyType cur = CURRENCIES[i];
            int tx = x + RIGHT_X + 5 + i * (tabW + 2);
            int ty = y + RIGHT_Y + 4;
            boolean empty = NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, cur).isEmpty();
            boolean hasOffers = i == 0 || !empty;
            ui.tab(tx, ty, tabW, 16, Component.translatable(TAB_KEYS[i]), activeCurrency == cur, hasOffers, () -> {
                activeCurrency = cur;
                scrollOffset = 0;
            });
            if (!hasOffers) {
                g.fill(tx + 3, ty + 1, tx + tabW - 1, ty + 15, 0x66061320);
            }
            if (i >= 1) {
                if (empty) {
                    ui.tooltip(tx, ty, tabW, 16, () -> List.of(
                            Component.translatable("gui.piranport.harbor_shop.currency_reserved").withStyle(ChatFormatting.GRAY)));
                } else if (cur == NpcTradeOffer.CurrencyType.REQUISITION_TICKET && Config.areAllCampaignSitesDisabled()) {
                    ui.tooltip(tx, ty, tabW, 16, () -> List.of(
                            Component.translatable("gui.piranport.harbor_shop.campaigns_disabled").withStyle(ChatFormatting.YELLOW)));
                }
            }
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        List<NpcTradeOffer> offers = NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, activeCurrency);
        scrollOffset = Mth.clamp(scrollOffset, 0, Math.max(0, offers.size() - VISIBLE_ROWS));

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= offers.size()) break;
            NpcTradeOffer offer = offers.get(idx);
            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);

            boolean relayLocked = "abyssal_relay_unlock".equals(offer.category()) && !snap.abyssalCampaignRelayClaimed();
            boolean canLimit = !relayLocked && NpcLedgerMath.canPurchaseOffer(
                    offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                    snap.dailyTradeCounts(), snap.weeklyTradeCounts(), snap.totalCommissionsCompleted());
            boolean affordable = canAffordOffer(offer, trophyCount, ticketCount, meritCount);
            boolean canBuy = actionsAllowed && canLimit && affordable;

            ui.row(rx, ry, LIST_W, ROW_H, canLimit, false, null);
            if (!offer.extraItemCosts().isEmpty()) {
                ui.tooltip(rx, ry, LIST_W - 46, ROW_H, () -> buildOfferCostTooltip(offer));
            }

            ItemStack icon = previewStackForOffer(offer);
            if (!icon.isEmpty()) g.renderItem(icon, rx + 3, ry + 3);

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
            if (currencyIconItem != null) g.renderItem(new ItemStack(currencyIconItem), rx + LIST_W - 62, ry + 3);

            Component btnLabel = relayLocked
                    ? Component.translatable("gui.piranport.harbor_shop.locked")
                    : Component.translatable(canLimit ? "gui.piranport.port_ella.buy" : "gui.piranport.port_ella.sold_out");
            ui.button(rx + LIST_W - 44, ry + 3, 40, 16, btnLabel, canBuy, canBuy,
                    () -> sendAction(ActionType.BUY_OFFER, offer.id()));
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 4, y + LIST_Y, LIST_H - 2, offers.size(), VISIBLE_ROWS, scrollOffset);
    }

    private static List<Component> buildOfferCostTooltip(NpcTradeOffer offer) {
        List<Component> lines = new ArrayList<>();
        Item currencyItem = NpcTransactionService.resolveCurrencyItem(offer.currencyType());
        if (offer.costTrophy() > 0 && currencyItem != null) {
            lines.add(Component.literal(offer.costTrophy() + "× ")
                    .append(currencyItem.getDescription()).withStyle(ChatFormatting.GOLD));
        }
        for (var cost : offer.extraItemCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(Items.AIR);
            if (item != Items.AIR) {
                lines.add(Component.literal(cost.count() + "× ")
                        .append(item.getDescription()).withStyle(ChatFormatting.AQUA));
            }
        }
        return lines;
    }

    private boolean canAffordOffer(NpcTradeOffer offer, int trophyCount, int ticketCount, int meritCount) {
        Map<Item, Integer> needed = new LinkedHashMap<>();
        Item currencyItem = NpcTransactionService.resolveCurrencyItem(offer.currencyType());
        if (offer.costTrophy() > 0) {
            if (currencyItem == null) return false;
            needed.merge(currencyItem, offer.costTrophy(), Integer::sum);
        }
        for (var extra : offer.extraItemCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) return false;
            needed.merge(item, extra.count(), Integer::sum);
        }
        for (var entry : needed.entrySet()) {
            int have = entry.getKey() == ModItems.NAVAL_TROPHY.get() ? trophyCount
                    : (entry.getKey() == ModItems.REQUISITION_TICKET.get() ? ticketCount
                    : (entry.getKey() == ModItems.MERIT_MEDAL.get() ? meritCount : countPlayerItem(entry.getKey())));
            if (have < entry.getValue()) return false;
        }
        return true;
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
                                ? BlueprintFamily.SHIP : BlueprintFamily.EQUIPMENT, types);
            }
            case RIGGING_CORE -> ShipDefinitions.byId(offer.rewardTarget()) != null
                    ? RiggingCoreRules.create(offer.rewardTarget())
                    : new ItemStack(ModItems.RIGGING_CORE.get());
        };
    }

    private static String formatOfferLimit(NpcTradeOffer offer, PlayerNpcLedgerData.Snapshot snap) {
        return switch (offer.limitType()) {
            case NONE -> "";
            case ONE_TIME -> formatLimitLine("once", snap.lifetimeCounts(), offer);
            case PER_DAILY -> formatLimitLine("daily", snap.dailyTradeCounts(), offer);
            case PER_WEEKLY -> formatLimitLine("weekly", snap.weeklyTradeCounts(), offer);
        };
    }

    private static String formatLimitLine(String suffix, Map<ResourceLocation, Integer> counts, NpcTradeOffer offer) {
        int cap = Math.max(1, offer.limitCount());
        int used = counts.getOrDefault(offer.id(), 0);
        return Component.translatable("gui.piranport.port_ella.limit." + suffix, Math.max(0, cap - used), cap).getString();
    }
}
