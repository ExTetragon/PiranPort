package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer.CurrencyType;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer.LimitType;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer.RewardType;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 港区商店 v1.4（326×248 方案 1C 分组混排货架 + 竖展台，去框化三层封顶）：
// 隐藏底部背包保留跨舰舱统计与扣币；顶部 3 枚递进币种外签（战利品→战备券→功勋）与居右单币小框（悬停展开三币汇总）；
// 左栏 200px 单凹框按类型混排（核心/装备/补给 3 列 62×51 交叉格、蓝图 18px 列表行、底部可折叠「已售罄」）；
// 右栏 96px 竖向 96×88 3D 核心 / 2× 物品展台（右上角嵌 18×18 艾拉头像悬停问候）、滚轮步进批量兑换（上限 ×10）与高价原地确认。
public final class HarborShopScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int WIN_W = 326;
    private static final int WIN_H = 248;
    private static final int TAB_X = 8;
    private static final int TAB_Y = -24;
    private static final int TAB_W = 26;
    private static final int TAB_H = 25;
    private static final int TAB_STRIDE = 28;
    private static final int TITLE_MIN_END = 108;

    private static final int CATALOG_X = 10;
    private static final int CATALOG_W = 200;
    private static final int FILTER_Y = 29;
    private static final int SHELF_Y = 48;
    private static final int SHELF_H = 186;
    private static final int BOTTOM_Y = SHELF_Y + SHELF_H; // 234
    private static final int VIEW_W = CATALOG_W - 10;      // 190
    private static final int VIEW_H = SHELF_H - 4;         // 182
    private static final int CELL_W = 62;
    private static final int CELL_H = 51;
    private static final int LIST_ROW_H = 18;
    private static final int SECTION_H = 12;

    private static final int DIV_X = 215;
    private static final int DETAIL_X = 220;
    private static final int DETAIL_Y = 29;
    private static final int DETAIL_W = 96;
    private static final int STAGE_H = 88;
    private static final int CTA_H = 19;
    private static final int CTA_Y = BOTTOM_Y - CTA_H;     // 215

    private static final long DOUBLE_CLICK_MS = NavalGuiTheme.DOUBLE_CLICK_MS;

    private static final int COLOR_MERIT = NavalGuiTheme.MERIT;
    private static final int COLOR_EQUIP_PURPLE = NavalGuiTheme.EQUIP_PURPLE;
    private static final int COLOR_LOCKED_BAR = NavalGuiTheme.LOCKED_BAR;
    private static final int COLOR_SOLD_TAG = 0xFF6B869B;

    private static final ResourceLocation ELLA_AVATAR =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/ella_avatar.png");

    private record CurrencySpec(
            CurrencyType type,
            Supplier<? extends Item> iconItem,
            int color,
            int pillBorder,
            ChatFormatting chatColor,
            String tabKey,
            String balanceKey) {}

    private static final CurrencySpec[] CURRENCIES = {
            new CurrencySpec(CurrencyType.TROPHY, ModItems.NAVAL_TROPHY, COLOR_GOLD_WARM, 0xFF8C7438,
                    ChatFormatting.GOLD, "gui.piranport.harbor_shop.tab.trophy", "gui.piranport.port_ella.trophy_balance"),
            new CurrencySpec(CurrencyType.REQUISITION_TICKET, ModItems.REQUISITION_TICKET, COLOR_CYAN, 0xFF2E7BA3,
                    ChatFormatting.AQUA, "gui.piranport.harbor_shop.tab.requisition", "gui.piranport.port_ella.ticket_balance"),
            new CurrencySpec(CurrencyType.MERIT, ModItems.MERIT_MEDAL, COLOR_MERIT, 0xFF9E5A82,
                    ChatFormatting.LIGHT_PURPLE, "gui.piranport.harbor_shop.tab.merit", "gui.piranport.port_ella.merit_balance")
    };

    private enum FilterKind {
        ALL("gui.piranport.harbor_shop.filter.all"),
        CORE("gui.piranport.harbor_shop.filter.core"),
        EQUIPMENT("gui.piranport.harbor_shop.filter.equipment"),
        SUPPLY("gui.piranport.harbor_shop.filter.supply"),
        BLUEPRINT("gui.piranport.harbor_shop.filter.blueprint");

        final String key;

        FilterKind(String key) {
            this.key = key;
        }

        boolean matches(NpcTradeOffer offer) {
            return switch (this) {
                case ALL -> true;
                case CORE -> offer.rewardType() == RewardType.RIGGING_CORE;
                case EQUIPMENT -> offer.rewardType() == RewardType.EQUIPMENT;
                case SUPPLY -> offer.rewardType() == RewardType.ITEM
                        || offer.rewardType() == RewardType.SALVAGE_CRATE;
                case BLUEPRINT -> offer.rewardType() == RewardType.SHIP_BLUEPRINT
                        || offer.rewardType() == RewardType.EQUIPMENT_BLUEPRINT;
            };
        }
    }

    private enum SectionKind { GRID, LIST, SOLD_GROUP }

    private record OfferEntry(
            NpcTradeOffer offer,
            ItemStack icon,
            String displayName,
            boolean relayLocked,
            boolean commissionLocked,
            int remaining,
            int maxAffordable,
            int accentColor) {
        boolean locked() { return relayLocked || commissionLocked; }
        boolean soldOut() { return !locked() && remaining <= 0; }
        boolean available() { return !locked() && remaining > 0; }
        boolean affordableOne() { return maxAffordable >= 1; }
    }

    private record ShelfSection(SectionKind kind, String title, int accent, List<OfferEntry> items) {}

    private record SpecLine(String label, String value, int valueColor) {}

    private CurrencyType activeCurrency = CurrencyType.TROPHY;
    private FilterKind activeFilter = FilterKind.ALL;
    private @Nullable ResourceLocation selectedOfferId;
    private int selectedQty = 1;
    private int scrollPx = 0;
    private boolean soldOutExpanded = false;

    private @Nullable ResourceLocation lastClickedOfferId;
    private long lastClickMs = 0L;
    private record ConfirmTarget(ResourceLocation offerId, int qty) {}
    private final UiFrame.InPlaceConfirm buyConfirm = new UiFrame.InPlaceConfirm();
    private final UiFrame.ThinScrollbarDrag scrollRail = new UiFrame.ThinScrollbarDrag();

    public HarborShopScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.harbor_shop.title");
    }

    @Override
    protected int verticalScalePadding() {
        return 28;
    }

    private void clearConfirm() {
        buyConfirm.clear();
    }

    private void switchCurrency(CurrencyType next) {
        if (activeCurrency == next) return;
        activeCurrency = next;
        activeFilter = FilterKind.ALL;
        selectedOfferId = null;
        selectedQty = 1;
        scrollPx = 0;
        soldOutExpanded = false;
        lastClickedOfferId = null;
        lastClickMs = 0L;
        scrollRail.cancel();
        clearConfirm();
    }

    private void selectOffer(ResourceLocation id) {
        if (!id.equals(selectedOfferId)) {
            selectedOfferId = id;
            selectedQty = 1;
            clearConfirm();
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean actionsAllowed = liveCooldownSec == 0 && !isRemoteReadOnly(snap);
        long nowMs = Util.getMillis();
        buyConfirm.expireIfNeeded(nowMs);

        int[] balances = {
                countPlayerItem(ModItems.NAVAL_TROPHY.get()),
                countPlayerItem(ModItems.REQUISITION_TICKET.get()),
                countPlayerItem(ModItems.MERIT_MEDAL.get())
        };
        int activeIdx = currencyIndex(activeCurrency);
        CurrencySpec activeSpec = CURRENCIES[activeIdx];
        List<List<NpcTradeOffer>> offersByCurrency = new ArrayList<>(CURRENCIES.length);
        for (CurrencySpec spec : CURRENCIES) {
            offersByCurrency.add(NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, spec.type()));
        }

        for (int i = 0; i < CURRENCIES.length; i++) {
            if (i != activeIdx) {
                drawTopCurrencyTab(g, x, y, i, false, offersByCurrency.get(i), balances[i], snap);
            }
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int rightClusterLeft = renderHeaderControls(g, x, y, snap, liveCooldownSec, activeIdx, balances);
        Component fullTitle = menu.remoteMode()
                ? windowTitle().copy().append(Component.literal(" "))
                        .append(Component.translatable("gui.piranport.harbor.remote_badge"))
                : windowTitle();
        int maxTitleW = Math.max(40, rightClusterLeft - (x + 26));
        Component clampedTitle = Component.literal(shorten(fullTitle.getString(), maxTitleW));
        NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, TITLE_MIN_END, clampedTitle);
        drawTopCurrencyTab(g, x, y, activeIdx, true, offersByCurrency.get(activeIdx), balances[activeIdx], snap);

        g.fill(x + DIV_X, y + 27, x + DIV_X + 1, y + WIN_H - 9, NavalGuiTheme.DIVIDER);

        List<NpcTradeOffer> currencyOffers = offersByCurrency.get(activeIdx);
        List<FilterKind> filters = collectAvailableFilters(currencyOffers);
        if (!filters.contains(activeFilter)) {
            activeFilter = FilterKind.ALL;
            scrollPx = 0;
        }

        List<OfferEntry> filtered = new ArrayList<>();
        int availCount = 0;
        for (NpcTradeOffer offer : currencyOffers) {
            if (!activeFilter.matches(offer)) continue;
            OfferEntry entry = buildEntry(offer, snap, balances);
            if (entry.available()) availCount++;
            filtered.add(entry);
        }

        renderFilterBar(g, x + CATALOG_X, y + FILTER_Y, filters, availCount, filtered.size());

        List<ShelfSection> sections = buildSections(filtered);
        OfferEntry selected = resolveSelectedEntry(filtered, sections);
        renderHybridCatalog(g, x + CATALOG_X, y + SHELF_Y, mouseX, mouseY, activeSpec, sections, selected, actionsAllowed, nowMs);

        int freeSlots = countEmptyMainInventorySlots();
        renderDetailPane(g, x + DETAIL_X, y + DETAIL_Y, mouseX, mouseY, snap, activeSpec, selected, actionsAllowed, liveCooldownSec, freeSlots, nowMs);
    }

    private void drawTopCurrencyTab(
            GuiGraphics g, int wx, int wy, int idx, boolean selected,
            List<NpcTradeOffer> offers, int balance, PlayerNpcLedgerData.Snapshot snap) {
        CurrencySpec spec = CURRENCIES[idx];
        boolean empty = offers.isEmpty();
        boolean clickable = idx == 0 || !empty;
        drawTopIconTab(g, wx + TAB_X + idx * TAB_STRIDE, wy + TAB_Y, TAB_W, TAB_H,
                new ItemStack(spec.iconItem().get()), selected, clickable, 0, "",
                () -> switchCurrency(spec.type()), () -> {
                    List<Component> tip = new ArrayList<>(4);
                    tip.add(Component.translatable(spec.tabKey()).withStyle(ChatFormatting.WHITE));
                    tip.add(Component.translatable(spec.balanceKey(), balance).withStyle(spec.chatColor()));
                    if (empty) {
                        tip.add(Component.translatable("gui.piranport.harbor_shop.currency_reserved").withStyle(ChatFormatting.GRAY));
                    } else {
                        int avail = 0;
                        for (NpcTradeOffer o : offers) {
                            if (!isRelayLocked(o, snap) && remainingFor(o, snap) > 0) avail++;
                        }
                        tip.add(Component.translatable("gui.piranport.harbor_shop.tooltip_tab_avail", avail, offers.size())
                                .withStyle(ChatFormatting.GRAY));
                        if (spec.type() == CurrencyType.REQUISITION_TICKET && Config.areAllCampaignSitesDisabled()) {
                            tip.add(Component.translatable("gui.piranport.harbor_shop.campaigns_disabled").withStyle(ChatFormatting.YELLOW));
                        }
                    }
                    return tip;
                });
    }

    private int renderHeaderControls(
            GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap,
            int liveCooldownSec, int activeIdx, int[] balances) {
        return renderHarborHeader(g, x, y, snap, liveCooldownSec, rightEdge -> {
            CurrencySpec spec = CURRENCIES[activeIdx];
            String balTxt = Integer.toString(balances[activeIdx]);
            int pw = Math.max(34, 18 + font.width(balTxt));
            int px = rightEdge - pw;
            int py = y + NavalGuiTheme.HEADER_BTN_Y;
            boolean hovered = ui.hovered(px, py, pw, NavalGuiTheme.HEADER_BTN_H);
            NavalGuiTheme.drawAnchorPill(g, font, px, py, pw, NavalGuiTheme.HEADER_BTN_H,
                    balTxt, NavalGuiTheme.PILL_BG, spec.pillBorder(), spec.color(), spec.color(), hovered);
            renderScaledItem(g, new ItemStack(spec.iconItem().get()), px + 2.5F, py + 1.4F, 0.6875F, false);
            ui.tooltip(px, py, pw, NavalGuiTheme.HEADER_BTN_H, () -> {
                List<Component> tip = new ArrayList<>(4);
                tip.add(Component.translatable(spec.balanceKey(), balances[activeIdx]).withStyle(spec.chatColor()));
                for (int i = 0; i < CURRENCIES.length; i++) {
                    if (i == activeIdx) continue;
                    CurrencySpec other = CURRENCIES[i];
                    tip.add(Component.translatable(other.balanceKey(), balances[i]).withStyle(ChatFormatting.GRAY));
                }
                tip.add(Component.translatable("gui.piranport.harbor_shop.tooltip_currency_deduct").withStyle(ChatFormatting.GREEN));
                return tip;
            });
            if (spec.type() == CurrencyType.MERIT) {
                int cost = com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect.MERIT_COST;
                boolean canBless = liveCooldownSec == 0 && !isRemoteReadOnly(snap) && (isClientCreative() || balances[2] >= cost);
                String blessLbl = Component.translatable("gui.piranport.flagship_blessing.btn_short").getString();
                int bw = Math.max(42, font.width(blessLbl) + 10);
                int bx = px - 3 - bw;
                drawMiniButton(g, bx, py, bw, NavalGuiTheme.HEADER_BTN_H, blessLbl, canBless, () ->
                        sendAction(ActionType.ACTIVATE_FLAGSHIP_BLESSING, com.lex0v0.piranport.network.payload.PortNpcActionPayload.NONE_ID));
                ui.tooltip(bx, py, bw, NavalGuiTheme.HEADER_BTN_H, () -> List.of(
                        Component.translatable("gui.piranport.flagship_blessing.tip_title").withStyle(ChatFormatting.AQUA),
                        Component.translatable("gui.piranport.flagship_blessing.tip_effect").withStyle(ChatFormatting.WHITE),
                        Component.translatable("gui.piranport.flagship_blessing.tip_cost", cost, balances[2])
                                .withStyle(balances[2] >= cost ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.RED)));
                return bx;
            }
            return px;
        });
    }

    private void renderFilterBar(GuiGraphics g, int fx0, int fy, List<FilterKind> filters, int availCount, int totalCount) {
        String countTxt = Component.translatable("gui.piranport.harbor_shop.avail_count", availCount, totalCount).getString();
        float countScale = NavalGuiTheme.FONT_SMALL;
        int countW = Mth.ceil(font.width(countTxt) * countScale);
        int maxTabsRight = fx0 + CATALOG_W - countW - 3;
        int fx = fx0;
        for (FilterKind kind : filters) {
            String lbl = Component.translatable(kind.key).getString();
            int fw = Math.max(26, Math.min(34, font.width(lbl) + 6));
            if (fx + fw > maxTabsRight && kind != FilterKind.ALL) {
                fw = Math.max(22, maxTabsRight - fx);
            }
            if (fw < 18) break;
            boolean active = kind == activeFilter;
            ui.segTab(fx, fy, fw, NavalGuiTheme.HEADER_BTN_H, lbl, active, NavalGuiTheme.FONT_SMALL, () -> {
                if (activeFilter != kind) {
                    activeFilter = kind;
                    scrollPx = 0;
                    clearConfirm();
                }
            });
            fx += fw + 2;
        }
        drawScaledRight(g, countTxt, fx0 + CATALOG_W, fy + 4.0F, countScale, COLOR_DIM);
    }

    private void renderHybridCatalog(
            GuiGraphics g, int gx, int gy, int mouseX, int mouseY,
            CurrencySpec curSpec, List<ShelfSection> sections, @Nullable OfferEntry selected,
            boolean actionsAllowed, long nowMs) {
        ManufacturingGuiStyle.frame(g, gx, gy, CATALOG_W, SHELF_H);
        int vx = gx + 2;
        int vy = gy + 2;
        int totalH = computeContentHeight(sections);
        int maxScroll = Math.max(0, totalH - VIEW_H);
        scrollPx = Mth.clamp(scrollPx, 0, maxScroll);

        scrollRail.sync(gx + CATALOG_W - 6, gy + 3, SHELF_H - 6, VIEW_H, totalH);

        if (maxScroll > 0) {
            ui.onScroll(gx, gy, CATALOG_W, SHELF_H, dy -> {
                int step = (int) Math.signum(dy) * 24;
                scrollPx = Mth.clamp(scrollPx - step, 0, maxScroll);
            });
        }

        if (sections.isEmpty()) {
            String emptyTxt = Component.translatable("gui.piranport.harbor_shop.empty").getString();
            drawScaledCentered(g, emptyTxt, vx + VIEW_W / 2.0F, vy + VIEW_H / 2.0F - 4.0F, NavalGuiTheme.FONT_SMALL, COLOR_DIM);
            scrollRail.render(g, mouseX, mouseY, 0);
            return;
        }

        boolean pointerInView = inRect(mouseX, mouseY, vx, vy, VIEW_W, VIEW_H);
        float scale = screenScale();
        g.enableScissor(
                Mth.floor(vx * scale),
                Mth.floor(vy * scale),
                Mth.ceil((vx + VIEW_W) * scale),
                Mth.ceil((vy + VIEW_H) * scale));

        ItemStack currencyStack = new ItemStack(curSpec.iconItem().get());
        int curY = vy - scrollPx;
        for (ShelfSection sec : sections) {
            boolean collapsible = sec.kind() == SectionKind.SOLD_GROUP;
            if (curY + SECTION_H > vy && curY < vy + VIEW_H) {
                int hitTop = Math.max(vy, curY);
                int hitH = Math.min(vy + VIEW_H, curY + SECTION_H) - hitTop;
                boolean hdrHover = collapsible && pointerInView && inRect(mouseX, mouseY, vx, hitTop, VIEW_W, hitH);
                drawSectionHeader(g, vx, curY, sec.title(), sec.accent(), collapsible, soldOutExpanded, hdrHover);
                if (collapsible && hitH > 0) {
                    ui.onClick(vx, hitTop, VIEW_W, hitH, true, true, () -> {
                        soldOutExpanded = !soldOutExpanded;
                        scrollRail.cancel();
                    });
                }
            }
            curY += SECTION_H;
            if (collapsible && !soldOutExpanded) {
                curY += 1;
                continue;
            }

            List<OfferEntry> items = sec.items();
            if (sec.kind() == SectionKind.GRID) {
                int rows = (items.size() + 2) / 3;
                int gridH = rows * CELL_H + (rows - 1);
                if (curY + gridH > vy && curY < vy + VIEW_H) {
                    for (int col = 1; col <= 2; col++) {
                        int dx = vx + col * CELL_W + (col - 1);
                        g.fill(dx, curY + 2, dx + 1, curY + gridH - 2, SUB_DIVIDER);
                    }
                    for (int r = 1; r < rows; r++) {
                        int dy = curY + r * CELL_H + (r - 1);
                        g.fill(vx + 3, dy, vx + VIEW_W - 3, dy + 1, SUB_DIVIDER);
                    }
                    for (int i = 0; i < items.size(); i++) {
                        int col = i % 3;
                        int row = i / 3;
                        int cx = vx + col * (CELL_W + 1);
                        int cy = curY + row * (CELL_H + 1);
                        if (cy + CELL_H <= vy || cy >= vy + VIEW_H) continue;
                        drawGridCell(g, cx, cy, vy, mouseX, mouseY, pointerInView, items.get(i),
                                selected, curSpec, currencyStack, actionsAllowed, nowMs);
                    }
                }
                curY += gridH + 2;
            } else {
                for (int i = 0; i < items.size(); i++) {
                    int ry = curY + i * (LIST_ROW_H + 1);
                    if (ry + LIST_ROW_H <= vy || ry >= vy + VIEW_H) continue;
                    boolean prevSelected = i > 0 && selected != null
                            && items.get(i - 1).offer().id().equals(selected.offer().id());
                    drawListRow(g, vx, ry, vy, i, prevSelected, mouseX, mouseY, pointerInView,
                            items.get(i), selected, curSpec, currencyStack, sec.accent(), actionsAllowed, nowMs);
                }
                curY += items.size() * (LIST_ROW_H + 1) + 2;
            }
        }
        g.disableScissor();
        scrollRail.render(g, mouseX, mouseY, scrollPx);
    }

    private void drawGridCell(
            GuiGraphics g, int cx, int cy, int viewTop, int mouseX, int mouseY, boolean pointerInView,
            OfferEntry entry, @Nullable OfferEntry selected, CurrencySpec curSpec, ItemStack currencyStack,
            boolean actionsAllowed, long nowMs) {
        int hitTop = Math.max(viewTop, cy);
        int hitH = Math.min(viewTop + VIEW_H, cy + CELL_H) - hitTop;
        boolean isSel = selected != null && entry.offer().id().equals(selected.offer().id());
        boolean hovered = pointerInView && hitH > 0 && inRect(mouseX, mouseY, cx, hitTop, CELL_W, hitH);
        boolean avail = entry.available();

        if (isSel) {
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, 0x44255B82);
            ManufacturingGuiStyle.outline(g, cx, cy, CELL_W, CELL_H, COLOR_SELECTED);
        } else if (hovered) {
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, 0x28215072);
        }

        String tag = compactLimitTag(entry);
        if (!tag.isEmpty()) {
            int tcol = entry.locked() ? COLOR_AMBER : (entry.soldOut() ? COLOR_SOLD_TAG : COLOR_DIM);
            drawScaledRight(g, tag, cx + CELL_W - 2.0F, cy + 1.8F, NavalGuiTheme.FONT_MICRO, tcol);
        }

        int iconX = cx + (CELL_W - 22) / 2;
        int iconY = cy + 6;
        if (!entry.icon().isEmpty()) {
            renderScaledItem(g, entry.icon(), iconX, iconY, 1.375F, true);
            if (!avail) {
                fillElevated(g, iconX, iconY, iconX + 22, iconY + 22, 0x900C1E2E, 200.0F);
            }
            if (entry.offer().rewardCount() > 1) {
                NavalGuiTheme.drawCornerBadge(g, font, iconX + 21.5F, iconY + 16.0F, "×" + entry.offer().rewardCount(),
                        avail ? NavalGuiTheme.TEXT_MAIN : COLOR_DIM);
            }
        }

        float nameScale = NavalGuiTheme.FONT_SMALL;
        String clampedName = shorten(entry.displayName(), Mth.floor((CELL_W - 6) / nameScale));
        drawScaledCentered(g, clampedName, cx + CELL_W / 2.0F, cy + 30.2F, nameScale,
                avail ? NavalGuiTheme.TEXT_MAIN : COLOR_DIM);

        String priceTxt = formatCompactPrice(entry.offer());
        float priceScale = NavalGuiTheme.FONT_SMALL;
        int priceW = Mth.ceil(font.width(priceTxt) * priceScale);
        float px0 = cx + (CELL_W - (8 + 2 + priceW)) / 2.0F;
        renderScaledItem(g, currencyStack, px0, cy + 40.2F, 0.50F, false);
        if (!avail) {
            fillElevated(g, Mth.floor(px0), cy + 40, Mth.ceil(px0 + 8), cy + 48, 0x800C1E2E, 200.0F);
        }
        int pcol = avail ? (entry.affordableOne() ? curSpec.color() : COLOR_RED) : COLOR_DIM;
        drawScaledString(g, priceTxt, px0 + 10.0F, cy + 40.7F, priceScale, pcol);

        if (hitH > 0) {
            ui.onClick(cx, hitTop, CELL_W, hitH, true, true, () -> handleOfferClick(entry, actionsAllowed, nowMs));
        }
    }

    private void drawListRow(
            GuiGraphics g, int vx, int ry, int viewTop, int rowIdx, boolean prevSelected,
            int mouseX, int mouseY, boolean pointerInView, OfferEntry entry, @Nullable OfferEntry selected,
            CurrencySpec curSpec, ItemStack currencyStack, int accent, boolean actionsAllowed, long nowMs) {
        int hitTop = Math.max(viewTop, ry);
        int hitH = Math.min(viewTop + VIEW_H, ry + LIST_ROW_H) - hitTop;
        boolean isSel = selected != null && entry.offer().id().equals(selected.offer().id());
        boolean hovered = pointerInView && hitH > 0 && inRect(mouseX, mouseY, vx, hitTop, VIEW_W - 1, hitH);
        boolean avail = entry.available();

        if (isSel) {
            g.fill(vx, ry, vx + VIEW_W - 1, ry + LIST_ROW_H, 0x48265C84);
            ManufacturingGuiStyle.outline(g, vx, ry, VIEW_W - 1, LIST_ROW_H, COLOR_SELECTED);
        } else if (hovered) {
            g.fill(vx, ry, vx + VIEW_W - 1, ry + LIST_ROW_H, 0x2A1F4B6B);
        } else if (avail && (rowIdx & 1) == 1) {
            g.fill(vx, ry, vx + VIEW_W - 1, ry + LIST_ROW_H, 0x241C435E);
        }
        if (rowIdx > 0 && !isSel && !prevSelected) {
            g.fill(vx + 3, ry - 1, vx + VIEW_W - 4, ry, SUB_DIVIDER);
        }
        g.fill(vx + (isSel ? 1 : 0), ry + 2, vx + (isSel ? 3 : 2), ry + LIST_ROW_H - 2,
                avail ? accent : COLOR_LOCKED_BAR);

        if (!entry.icon().isEmpty()) {
            renderScaledItem(g, entry.icon(), vx + 5.0F, ry + 2.5F, 0.8125F, true);
            if (!avail) {
                fillElevated(g, vx + 5, ry + 2, vx + 18, ry + 16, 0x900C1E2E, 200.0F);
            }
        }

        float priceScale = NavalGuiTheme.FONT_SMALL;
        String priceTxt = formatCompactPrice(entry.offer());
        int priceW = Mth.ceil(font.width(priceTxt) * priceScale);
        int iconX = vx + VIEW_W - 12;
        renderScaledItem(g, currencyStack, iconX, ry + 4.5F, 0.5625F, false);
        if (!avail) {
            fillElevated(g, iconX, ry + 4, iconX + 9, ry + 14, 0x800C1E2E, 200.0F);
        }
        int pcol = avail ? (entry.affordableOne() ? curSpec.color() : COLOR_RED) : COLOR_DIM;
        drawScaledRight(g, priceTxt, iconX - 1.5F, ry + 5.6F, priceScale, pcol);

        float tagScale = NavalGuiTheme.FONT_MICRO;
        String tag = entry.soldOut()
                ? Component.translatable("gui.piranport.port_ella.sold_out").getString()
                : compactLimitTag(entry);
        float tagRight = Math.min(vx + VIEW_W - 26.0F, iconX - 4.0F - priceW);
        int tagW = tag.isEmpty() ? 0 : Mth.ceil(font.width(tag) * tagScale) + 3;
        if (!tag.isEmpty()) {
            int tcol = entry.soldOut() ? COLOR_SOLD_TAG : (entry.locked() ? COLOR_AMBER : COLOR_DIM);
            drawScaledRight(g, tag, tagRight, ry + 6.3F, tagScale, tcol);
        }

        float nameScale = NavalGuiTheme.FONT_SMALL;
        int availNamePx = Math.max(24, Mth.floor((tagRight - tagW - (vx + 21)) / nameScale));
        drawScaledString(g, shorten(entry.displayName(), availNamePx), vx + 21.0F, ry + 5.7F, nameScale,
                avail ? NavalGuiTheme.TEXT_MAIN : COLOR_DIM);

        if (hitH > 0) {
            ui.onClick(vx, hitTop, VIEW_W - 1, hitH, true, true, () -> handleOfferClick(entry, actionsAllowed, nowMs));
        }
    }

    private void handleOfferClick(OfferEntry entry, boolean actionsAllowed, long nowMs) {
        ResourceLocation id = entry.offer().id();
        boolean isDouble = id.equals(lastClickedOfferId) && id.equals(selectedOfferId) && (nowMs - lastClickMs) <= DOUBLE_CLICK_MS;
        if (isDouble && actionsAllowed && entry.available() && entry.affordableOne()
                && !NpcLedgerMath.requiresPurchaseConfirm(entry.offer(), entry.offer().costTrophy())) {
            lastClickMs = 0L;
            clearConfirm();
            sendAction(ActionType.BUY_OFFER, id, 1);
            return;
        }
        selectOffer(id);
        lastClickedOfferId = id;
        lastClickMs = nowMs;
    }

    private void renderDetailPane(
            GuiGraphics g, int rx, int ry, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, CurrencySpec curSpec, @Nullable OfferEntry entry,
            boolean actionsAllowed, int liveCooldownSec, int freeSlots, long nowMs) {
        ManufacturingGuiStyle.frame(g, rx, ry, DETAIL_W, STAGE_H);
        for (int gx = rx + 6; gx < rx + DETAIL_W - 2; gx += 8) {
            g.fill(gx, ry + 2, gx + 1, ry + STAGE_H - 2, 0xFF18364A);
        }
        for (int gy = ry + 6; gy < ry + STAGE_H - 2; gy += 8) {
            g.fill(rx + 2, gy, rx + DETAIL_W - 2, gy + 1, 0xFF18364A);
        }
        int accent = entry != null ? entry.accentColor() : curSpec.color();
        int rgb = accent & 0x00FFFFFF;
        g.fill(rx + 18, ry + STAGE_H - 9, rx + DETAIL_W - 18, ry + STAGE_H - 5, rgb | 0x48000000);
        g.fill(rx + 26, ry + STAGE_H - 11, rx + DETAIL_W - 26, ry + STAGE_H - 9, rgb | 0x88000000);

        if (entry != null) {
            boolean drewShip = false;
            if (entry.offer().rewardType() == RewardType.RIGGING_CORE
                    && ShipDefinitions.byId(entry.offer().rewardTarget()) != null) {
                LivingEntity shipEntity = ClientNpcPreviewCache.secretary(entry.offer().rewardTarget());
                if (shipEntity != null) {
                    renderShipPortrait(g, rx + 2, ry + 2, rx + DETAIL_W - 2, ry + STAGE_H - 4, shipEntity);
                    drewShip = true;
                }
            }
            if (!drewShip && !entry.icon().isEmpty()) {
                renderScaledItem(g, entry.icon(), rx + (DETAIL_W - 32) / 2.0F, ry + (STAGE_H - 32) / 2.0F - 1.0F, 2.0F, true);
                if (!entry.available()) {
                    fillElevated(g, rx + 32, ry + 27, rx + 64, ry + 59, 0x780C1E2E, 200.0F);
                }
            }
        }

        // 右上角 18×18 边框迷你艾拉头像（复用基类统一底色、悬停边与 Z=250）
        int avX = rx + DETAIL_W - 20;
        int avY = ry + 3;
        boolean avHovered = drawMiniNpcAvatar(g, avX, avY, mouseX, mouseY, ELLA_AVATAR, 64, 64, 0, 0, 64, 64, false);

        if (avHovered) {
            ui.tooltip(avX - 1, avY - 1, 18, 18, () -> buildNpcGreetingTooltip(
                    "entity.piranport.port_ella", NpcCatalog.ELLA_PROFILE_ID,
                    "npc.piranport.ella.shop.default", snap, null, liveCooldownSec));
        }

        if (entry == null) {
            return;
        }

        int maxQty = entry.available()
                ? Math.min(NpcLedgerMath.MAX_PURCHASE_BATCH, Math.min(entry.remaining(), Math.max(1, entry.maxAffordable())))
                : 1;
        selectedQty = Mth.clamp(selectedQty, 1, maxQty);
        int qty = selectedQty;
        ConfirmTarget targetKey = new ConfirmTarget(entry.offer().id(), qty);
        if (!buyConfirm.isArmed(targetKey, nowMs)) {
            buyConfirm.clear();
        }

        if (!avHovered && !entry.icon().isEmpty()) {
            ui.tooltip(rx, ry, DETAIL_W, STAGE_H, () -> buildStageTooltip(entry, qty));
        }

        NpcTradeOffer offer = entry.offer();
        float ty = ry + STAGE_H + 5.0F;
        String tagTxt = fullLimitTag(entry, snap);
        float titleScale = NavalGuiTheme.FONT_SMALL;
        float tagScale = NavalGuiTheme.FONT_MICRO;
        float nameW = font.width(entry.displayName()) * titleScale;
        float tagW = tagTxt.isEmpty() ? 0.0F : font.width(tagTxt) * tagScale;
        int tagCol = entry.locked() ? COLOR_AMBER : (entry.soldOut() ? COLOR_SOLD_TAG : COLOR_DIM);
        float kindY;
        boolean tagOnKindRow = false;
        if (nameW + (tagW > 0 ? tagW + 3.0F : 0.0F) <= DETAIL_W) {
            drawScaledString(g, entry.displayName(), rx, ty, titleScale, NavalGuiTheme.TEXT_MAIN);
            if (!tagTxt.isEmpty()) {
                drawScaledRight(g, tagTxt, rx + DETAIL_W, ty + 1.0F, tagScale, tagCol);
            }
            kindY = ty + 10.5F;
        } else {
            List<String> lines = wrapLines(entry.displayName(), Mth.floor(DETAIL_W / titleScale), 2);
            for (int i = 0; i < lines.size(); i++) {
                drawScaledString(g, lines.get(i), rx, ty + i * 8.2F, titleScale, NavalGuiTheme.TEXT_MAIN);
            }
            kindY = ty + (lines.size() > 1 ? 17.5F : 10.0F);
            if (!tagTxt.isEmpty()) {
                drawScaledRight(g, tagTxt, rx + DETAIL_W, kindY + 0.3F, tagScale, tagCol);
                tagOnKindRow = true;
            }
        }

        float kindScale = NavalGuiTheme.FONT_MICRO;
        int kindMaxPx = Mth.floor((DETAIL_W - (tagOnKindRow ? tagW + 3.0F : 0.0F)) / kindScale);
        drawScaledString(g, shorten(buildKindSubtitle(offer), kindMaxPx), rx, kindY, kindScale, accent);

        int divY = Math.round(kindY + 8.5F);
        g.fill(rx, divY, rx + DETAIL_W, divY + 1, SUB_DIVIDER);

        int btnY = topPos + CTA_Y;
        float sy = divY + 4.0F;
        float specLimit = maxQty > 1 ? (btnY - 32.0F) : (btnY - 15.0F);
        float specScale = NavalGuiTheme.FONT_SMALL;
        if (entry.relayLocked()) {
            String hint = Component.translatable("gui.piranport.harbor_shop.relay_locked_hint").getString();
            int maxLines = Math.max(1, (int) ((specLimit - sy) / 8.5F));
            for (String line : wrapLines(hint, Mth.floor(DETAIL_W / specScale), maxLines)) {
                drawScaledString(g, line, rx, sy, specScale, COLOR_AMBER);
                sy += 8.5F;
            }
        } else if (entry.commissionLocked()) {
            String hint = Component.translatable("gui.piranport.harbor_shop.commissions_locked", offer.minCommissionsCompleted()).getString();
            int maxLines = Math.max(1, (int) ((specLimit - sy) / 8.5F));
            for (String line : wrapLines(hint, Mth.floor(DETAIL_W / specScale), maxLines)) {
                drawScaledString(g, line, rx, sy, specScale, COLOR_AMBER);
                sy += 8.5F;
            }
        } else {
            for (SpecLine line : buildSpecLines(offer, qty, maxQty)) {
                if (sy + 7.5F > specLimit) break;
                int valW = Mth.ceil(font.width(line.value()) * specScale);
                int lblMaxPx = Math.max(16, Mth.floor((DETAIL_W - valW - 3) / specScale));
                drawScaledString(g, shorten(line.label(), lblMaxPx), rx, sy, specScale, COLOR_DIM);
                drawScaledRight(g, line.value(), rx + DETAIL_W, sy, specScale, line.valueColor());
                sy += 9.2F;
            }
        }

        // 96px 紧凑步进条（15 "-" + 2 + 34 "×N" + 2 + 15 "+" + 2 + 26 "最大" = 96）
        if (maxQty > 1) {
            int stepY = btnY - 29;
            ui.button(rx, stepY, 15, 14, Component.literal("-"), qty > 1, false, () -> {
                selectedQty = Screen.hasShiftDown() ? 1 : Math.max(1, selectedQty - 1);
                clearConfirm();
            });
            boolean boxHover = ui.hovered(rx + 17, stepY, 34, 14);
            g.fill(rx + 17, stepY, rx + 51, stepY + 14, BAND_TINT);
            ManufacturingGuiStyle.outline(g, rx + 17, stepY, 34, 14, boxHover ? COLOR_CYAN : SUB_DIVIDER);
            drawScaledCentered(g, "×" + qty, rx + 34.0F, stepY + 4.0F, NavalGuiTheme.FONT_SMALL, NavalGuiTheme.TEXT_MAIN);
            ui.onScroll(rx + 17, stepY, 34, 14, dy -> {
                if (Screen.hasShiftDown()) {
                    selectedQty = dy > 0 ? maxQty : 1;
                } else {
                    selectedQty = Mth.clamp(selectedQty + (dy > 0 ? 1 : -1), 1, maxQty);
                }
                clearConfirm();
            });
            ui.tooltip(rx + 17, stepY, 34, 14, () -> List.of(
                    Component.translatable("gui.piranport.harbor_shop.step.tooltip").withStyle(ChatFormatting.AQUA)));

            ui.button(rx + 53, stepY, 15, 14, Component.literal("+"), qty < maxQty, false, () -> {
                selectedQty = Screen.hasShiftDown() ? maxQty : Math.min(maxQty, selectedQty + 1);
                clearConfirm();
            });
            drawMiniButton(g, rx + 70, stepY, 26, 14,
                    Component.translatable("gui.piranport.harbor_shop.step.max").getString(),
                    qty < maxQty, () -> {
                        selectedQty = maxQty;
                        clearConfirm();
                    });
        }

        long totalPrimary = (long) offer.costTrophy() * qty;
        boolean affordableBatch = entry.maxAffordable() >= qty;
        boolean canBuy = actionsAllowed && entry.available() && affordableBatch;
        float totY = btnY - 12.0F;
        renderScaledItem(g, new ItemStack(curSpec.iconItem().get()), rx, totY, 0.625F, false);
        String totTxt = offer.extraItemCosts().isEmpty()
                ? Long.toString(totalPrimary)
                : (totalPrimary + "+" + offer.extraItemCosts().size());
        drawScaledString(g, totTxt, rx + 12.0F, totY + 1.6F, NavalGuiTheme.FONT_SMALL,
                entry.available() ? (affordableBatch ? curSpec.color() : COLOR_RED) : COLOR_DIM);
        String slotTxt = Component.translatable("gui.piranport.harbor_shop.free_slots", freeSlots).getString();
        drawScaledRight(g, slotTxt, rx + DETAIL_W - 3.0F, totY + 2.2F, NavalGuiTheme.FONT_MICRO, freeSlots <= 2 ? COLOR_AMBER : COLOR_DIM);

        boolean confirming = canBuy && buyConfirm.isArmed(targetKey, nowMs);
        if (confirming) {
            String cTxt = Component.translatable("gui.piranport.harbor_shop.confirm_buy", buyConfirm.secondsLeft(nowMs)).getString();
            ui.confirmButton(rx, btnY, DETAIL_W, CTA_H, cTxt, NavalGuiTheme.FONT_SMALL, () -> {
                clearConfirm();
                sendAction(ActionType.BUY_OFFER, offer.id(), qty);
            });
        } else {
            Component btnLabel = entry.locked()
                    ? Component.translatable("gui.piranport.harbor_shop.locked")
                    : (entry.soldOut()
                            ? Component.translatable("gui.piranport.port_ella.sold_out")
                            : (!actionsAllowed
                                    ? Component.literal(liveCooldownSec + "s")
                                    : Component.translatable("gui.piranport.port_ella.buy")));
            ui.button(rx, btnY, DETAIL_W, CTA_H, btnLabel, canBuy, canBuy, () -> {
                int targetQty = (Screen.hasShiftDown() && qty == 1 && maxQty > 1) ? maxQty : qty;
                selectedQty = targetQty;
                long targetPrimary = (long) offer.costTrophy() * targetQty;
                if (NpcLedgerMath.requiresPurchaseConfirm(offer, targetPrimary)) {
                    buyConfirm.arm(new ConfirmTarget(offer.id(), targetQty), nowMs);
                } else {
                    clearConfirm();
                    sendAction(ActionType.BUY_OFFER, offer.id(), targetQty);
                }
            });
        }
    }

    private List<Component> buildStageTooltip(OfferEntry entry, int qty) {
        List<Component> lines = minecraft != null
                ? new ArrayList<>(Screen.getTooltipFromItem(minecraft, entry.icon()))
                : new ArrayList<>(List.of(entry.icon().getHoverName()));
        NpcTradeOffer offer = entry.offer();
        if (!offer.extraItemCosts().isEmpty()) {
            lines.add(Component.empty());
            lines.add(Component.translatable("gui.piranport.harbor_shop.tooltip_extra_costs").withStyle(ChatFormatting.AQUA));
            for (var extra : offer.extraItemCosts()) {
                Item item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(Items.AIR);
                if (item == Items.AIR) continue;
                int have = countPlayerItem(item);
                long need = (long) extra.count() * qty;
                lines.add(item.getDescription().copy()
                        .append(Component.literal(" " + have + "/" + need))
                        .withStyle(have >= need ? ChatFormatting.GREEN : ChatFormatting.RED));
            }
        }
        return lines;
    }

    private String buildKindSubtitle(NpcTradeOffer offer) {
        return switch (offer.rewardType()) {
            case RIGGING_CORE -> {
                ShipDefinition ship = ShipDefinitions.byId(offer.rewardTarget());
                String typeName = ship != null
                        ? Component.translatable(ship.type().translationKey()).getString()
                        : "";
                yield Component.translatable("gui.piranport.harbor_shop.kind.core", typeName).getString();
            }
            case EQUIPMENT -> equipmentSubtitle(offer.rewardTarget());
            case SHIP_BLUEPRINT -> Component.translatable("gui.piranport.harbor_shop.kind.ship_blueprint").getString();
            case EQUIPMENT_BLUEPRINT -> Component.translatable("gui.piranport.harbor_shop.kind.equipment_blueprint").getString();
            case ITEM, SALVAGE_CRATE -> EquipmentDefinitions.find(offer.rewardTarget()).isPresent()
                    ? equipmentSubtitle(offer.rewardTarget())
                    : Component.translatable(offer.limitType() == LimitType.NONE
                            ? "gui.piranport.harbor_shop.kind.supply_permanent"
                            : "gui.piranport.harbor_shop.kind.supply").getString();
        };
    }

    private static String equipmentSubtitle(ResourceLocation target) {
        EquipmentDefinition eq = EquipmentDefinitions.find(target).orElse(null);
        if (eq == null) {
            return Component.translatable("gui.piranport.harbor_shop.kind.supply").getString();
        }
        return Component.translatable("gui.piranport.harbor_shop.kind.equipment",
                Component.translatable(eq.category().translationKey()),
                tierCode(eq.tier())).getString();
    }

    private static String tierCode(NavalTier tier) {
        return switch (tier) {
            case COMMON_1 -> "T0";
            case UNCOMMON_2 -> "T0";
            case T1 -> "T1";
            case T2 -> "T2";
            case T3 -> "T3";
            case T4 -> "T4";
        };
    }

    private List<SpecLine> buildSpecLines(NpcTradeOffer offer, int qty, int maxQty) {
        List<SpecLine> specs = new ArrayList<>(4);
        for (var extra : offer.extraItemCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) continue;
            int have = countPlayerItem(item);
            long need = (long) extra.count() * qty;
            specs.add(new SpecLine(item.getDescription().getString(), have + "/" + need,
                    have >= need ? COLOR_GREEN : COLOR_RED));
        }
        switch (offer.rewardType()) {
            case RIGGING_CORE -> {
                ShipDefinition ship = ShipDefinitions.byId(offer.rewardTarget());
                if (ship != null) {
                    specs.add(new SpecLine(
                            Component.translatable("gui.piranport.harbor_shop.spec.size").getString(),
                            Component.translatable(ship.size().translationKey()).getString(),
                            NavalGuiTheme.TEXT_MAIN));
                    specs.add(new SpecLine(
                            Component.translatable("gui.piranport.harbor_shop.spec.tier").getString(),
                            Component.translatable(ship.tier().translationKey()).getString(),
                            0xFF000000 | ship.tier().colorRgb()));
                }
            }
            case EQUIPMENT -> {
                appendCycleSpec(specs, offer);
                specs.add(new SpecLine(
                        Component.translatable("gui.piranport.harbor_shop.spec.details").getString(),
                        Component.translatable("gui.piranport.harbor_shop.spec.hover_stage").getString(),
                        COLOR_CYAN));
            }
            case SHIP_BLUEPRINT, EQUIPMENT_BLUEPRINT -> {
                List<BlueprintType> permits = resolvePermits(offer);
                if (!permits.isEmpty()) {
                    String val = permits.size() == 1
                            ? Component.translatable(permits.getFirst().translationKey()).getString()
                            : Component.translatable("gui.piranport.harbor_shop.spec.permit_multi", permits.size()).getString();
                    specs.add(new SpecLine(
                            Component.translatable("gui.piranport.harbor_shop.spec.permit").getString(),
                            val, COLOR_CYAN));
                }
                specs.add(new SpecLine(
                        Component.translatable("gui.piranport.harbor_shop.spec.facility").getString(),
                        Component.translatable(offer.rewardType() == RewardType.SHIP_BLUEPRINT
                                ? "gui.piranport.harbor_shop.facility_shipyard"
                                : "gui.piranport.harbor_shop.facility_factory").getString(),
                        NavalGuiTheme.TEXT_MAIN));
            }
            case ITEM, SALVAGE_CRATE -> {
                specs.add(new SpecLine(
                        Component.translatable("gui.piranport.harbor_shop.spec.batch_gain").getString(),
                        "×" + offer.rewardCount(),
                        NavalGuiTheme.TEXT_MAIN));
                if (maxQty > 1) {
                    specs.add(new SpecLine(
                            Component.translatable("gui.piranport.harbor_shop.spec.wheel_hint_key").getString(),
                            Component.translatable("gui.piranport.harbor_shop.spec.wheel_hint_val").getString(),
                            COLOR_CYAN));
                } else {
                    appendCycleSpec(specs, offer);
                }
            }
        }
        return specs;
    }

    private static void appendCycleSpec(List<SpecLine> specs, NpcTradeOffer offer) {
        if (offer.limitType() == LimitType.PER_DAILY || offer.limitType() == LimitType.PER_WEEKLY) {
            specs.add(new SpecLine(
                    Component.translatable("gui.piranport.harbor_shop.spec.reset").getString(),
                    Component.translatable(offer.limitType() == LimitType.PER_DAILY
                            ? "gui.piranport.harbor_shop.spec.reset_daily"
                            : "gui.piranport.harbor_shop.spec.reset_weekly").getString(),
                    NavalGuiTheme.TEXT_MUTED));
        }
    }

    private OfferEntry buildEntry(NpcTradeOffer offer, PlayerNpcLedgerData.Snapshot snap, int[] balances) {
        ItemStack icon = previewStackForOffer(offer);
        String name = offer.titleKey().isBlank()
                ? icon.getHoverName().getString()
                : Component.translatable(offer.titleKey()).getString();
        boolean relayLocked = isRelayLocked(offer, snap);
        boolean commissionLocked = snap.totalCommissionsCompleted() < offer.minCommissionsCompleted();
        int remaining = relayLocked ? 0 : remainingFor(offer, snap);
        int maxAff = computeMaxAffordable(offer, balances);
        return new OfferEntry(offer, icon, name, relayLocked, commissionLocked, remaining, maxAff, accentFor(offer.rewardType()));
    }

    private static List<FilterKind> collectAvailableFilters(List<NpcTradeOffer> offers) {
        List<FilterKind> out = new ArrayList<>(5);
        out.add(FilterKind.ALL);
        for (FilterKind kind : FilterKind.values()) {
            if (kind == FilterKind.ALL) continue;
            for (NpcTradeOffer o : offers) {
                if (kind.matches(o)) {
                    out.add(kind);
                    break;
                }
            }
        }
        return out;
    }

    private static List<ShelfSection> buildSections(List<OfferEntry> entries) {
        List<OfferEntry> cores = new ArrayList<>();
        List<OfferEntry> equips = new ArrayList<>();
        List<OfferEntry> supplies = new ArrayList<>();
        List<OfferEntry> blueprints = new ArrayList<>();
        List<OfferEntry> soldOut = new ArrayList<>();
        for (OfferEntry e : entries) {
            if (e.soldOut()) {
                soldOut.add(e);
                continue;
            }
            switch (e.offer().rewardType()) {
                case RIGGING_CORE -> cores.add(e);
                case EQUIPMENT -> equips.add(e);
                case ITEM, SALVAGE_CRATE -> supplies.add(e);
                case SHIP_BLUEPRINT, EQUIPMENT_BLUEPRINT -> blueprints.add(e);
            }
        }
        List<ShelfSection> out = new ArrayList<>(5);
        if (!cores.isEmpty()) {
            out.add(new ShelfSection(SectionKind.GRID,
                    Component.translatable("gui.piranport.harbor_shop.section.core", cores.size()).getString(),
                    COLOR_GOLD_WARM, cores));
        }
        if (!equips.isEmpty()) {
            out.add(new ShelfSection(SectionKind.GRID,
                    Component.translatable("gui.piranport.harbor_shop.section.equipment", equips.size()).getString(),
                    COLOR_EQUIP_PURPLE, equips));
        }
        if (!supplies.isEmpty()) {
            out.add(new ShelfSection(SectionKind.GRID,
                    Component.translatable("gui.piranport.harbor_shop.section.supply", supplies.size()).getString(),
                    COLOR_GREEN, supplies));
        }
        if (!blueprints.isEmpty()) {
            out.add(new ShelfSection(SectionKind.LIST,
                    Component.translatable("gui.piranport.harbor_shop.section.blueprint", blueprints.size()).getString(),
                    COLOR_CYAN, blueprints));
        }
        if (!soldOut.isEmpty()) {
            out.add(new ShelfSection(SectionKind.SOLD_GROUP,
                    Component.translatable("gui.piranport.harbor_shop.section.sold_out", soldOut.size()).getString(),
                    COLOR_LOCKED_BAR, soldOut));
        }
        return out;
    }

    private @Nullable OfferEntry resolveSelectedEntry(List<OfferEntry> filtered, List<ShelfSection> sections) {
        if (selectedOfferId != null) {
            for (OfferEntry e : filtered) {
                if (e.offer().id().equals(selectedOfferId)) {
                    return e;
                }
            }
        }
        for (ShelfSection sec : sections) {
            if (!sec.items().isEmpty()) {
                OfferEntry first = sec.items().getFirst();
                selectedOfferId = first.offer().id();
                selectedQty = 1;
                return first;
            }
        }
        selectedOfferId = null;
        return null;
    }

    private int computeContentHeight(List<ShelfSection> sections) {
        int h = 0;
        for (ShelfSection sec : sections) {
            h += SECTION_H;
            if (sec.kind() == SectionKind.SOLD_GROUP && !soldOutExpanded) {
                h += 1;
            } else if (sec.kind() == SectionKind.GRID) {
                int rows = (sec.items().size() + 2) / 3;
                h += rows * CELL_H + Math.max(0, rows - 1) + 2;
            } else {
                h += sec.items().size() * (LIST_ROW_H + 1) + 2;
            }
        }
        return h;
    }

    private int computeMaxAffordable(NpcTradeOffer offer, int[] balances) {
        Map<Item, Long> needed = new LinkedHashMap<>();
        Item currencyItem = NpcTransactionService.resolveCurrencyItem(offer.currencyType());
        if (offer.costTrophy() > 0) {
            if (currencyItem == null) return 0;
            needed.merge(currencyItem, (long) offer.costTrophy(), Long::sum);
        }
        for (var extra : offer.extraItemCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) return 0;
            needed.merge(item, (long) extra.count(), Long::sum);
        }
        if (needed.isEmpty()) return 0;
        long max = NpcLedgerMath.MAX_PURCHASE_BATCH;
        for (var e : needed.entrySet()) {
            long unit = e.getValue();
            if (unit <= 0L) return 0;
            Item item = e.getKey();
            int have = item == ModItems.NAVAL_TROPHY.get() ? balances[0]
                    : (item == ModItems.REQUISITION_TICKET.get() ? balances[1]
                    : (item == ModItems.MERIT_MEDAL.get() ? balances[2] : countPlayerItem(item)));
            max = Math.min(max, Math.max(0, have) / unit);
            if (max == 0L) return 0;
        }
        return (int) max;
    }

    private static boolean isRelayLocked(NpcTradeOffer offer, PlayerNpcLedgerData.Snapshot snap) {
        return "abyssal_relay_unlock".equals(offer.category()) && !snap.abyssalCampaignRelayClaimed();
    }

    private static int remainingFor(NpcTradeOffer offer, PlayerNpcLedgerData.Snapshot snap) {
        return NpcLedgerMath.remainingOfferPurchases(
                offer, snap.lifetimeCounts(), snap.claimedExclusiveGroups(),
                snap.dailyTradeCounts(), snap.weeklyTradeCounts(), snap.totalCommissionsCompleted());
    }

    private static String compactLimitTag(OfferEntry entry) {
        if (entry.locked()) {
            return Component.translatable("gui.piranport.harbor_shop.locked").getString();
        }
        NpcTradeOffer offer = entry.offer();
        int cap = Math.max(1, offer.limitCount());
        int rem = Math.max(0, entry.remaining());
        return switch (offer.limitType()) {
            case NONE -> "∞";
            case ONE_TIME -> rem + "/" + cap;
            case PER_DAILY -> Component.translatable("gui.piranport.harbor_shop.tag.daily", rem).getString();
            case PER_WEEKLY -> Component.translatable("gui.piranport.harbor_shop.tag.weekly", rem).getString();
        };
    }

    private static String fullLimitTag(OfferEntry entry, PlayerNpcLedgerData.Snapshot snap) {
        if (entry.locked()) {
            return Component.translatable("gui.piranport.harbor_shop.locked").getString();
        }
        if (entry.soldOut()) {
            return Component.translatable("gui.piranport.port_ella.sold_out").getString();
        }
        NpcTradeOffer offer = entry.offer();
        int cap = Math.max(1, offer.limitCount());
        return switch (offer.limitType()) {
            case NONE -> Component.translatable("gui.piranport.harbor_shop.tag.permanent").getString();
            case ONE_TIME -> Component.translatable("gui.piranport.port_ella.limit.once",
                    Math.max(0, cap - snap.lifetimeCounts().getOrDefault(offer.id(), 0)), cap).getString();
            case PER_DAILY -> Component.translatable("gui.piranport.port_ella.limit.daily",
                    Math.max(0, cap - snap.dailyTradeCounts().getOrDefault(offer.id(), 0)), cap).getString();
            case PER_WEEKLY -> Component.translatable("gui.piranport.port_ella.limit.weekly",
                    Math.max(0, cap - snap.weeklyTradeCounts().getOrDefault(offer.id(), 0)), cap).getString();
        };
    }

    private static String formatCompactPrice(NpcTradeOffer offer) {
        return offer.extraItemCosts().isEmpty()
                ? Integer.toString(offer.costTrophy())
                : (offer.costTrophy() + "+" + offer.extraItemCosts().size());
    }

    private static int accentFor(RewardType type) {
        return switch (type) {
            case RIGGING_CORE -> COLOR_GOLD_WARM;
            case EQUIPMENT -> COLOR_EQUIP_PURPLE;
            case ITEM, SALVAGE_CRATE -> COLOR_GREEN;
            case SHIP_BLUEPRINT, EQUIPMENT_BLUEPRINT -> COLOR_CYAN;
        };
    }

    private static int currencyIndex(CurrencyType type) {
        for (int i = 0; i < CURRENCIES.length; i++) {
            if (CURRENCIES[i].type() == type) return i;
        }
        return 0;
    }

    private static List<BlueprintType> resolvePermits(NpcTradeOffer offer) {
        List<BlueprintType> types = new ArrayList<>();
        for (ResourceLocation p : offer.blueprintPermits()) {
            BlueprintType bt = BlueprintType.byId(p);
            if (bt != null) types.add(bt);
        }
        return types;
    }

    private static ItemStack previewStackForOffer(NpcTradeOffer offer) {
        return switch (offer.rewardType()) {
            case ITEM -> {
                if (EquipmentDefinitions.find(offer.rewardTarget()).isPresent()) {
                    yield EquipmentRules.create(offer.rewardTarget());
                }
                yield BuiltInRegistries.ITEM.getOptional(offer.rewardTarget())
                        .map(i -> new ItemStack(i, offer.rewardCount())).orElse(ItemStack.EMPTY);
            }
            case EQUIPMENT -> EquipmentDefinitions.find(offer.rewardTarget()).isPresent()
                    ? EquipmentRules.create(offer.rewardTarget()) : ItemStack.EMPTY;
            case SHIP_BLUEPRINT, EQUIPMENT_BLUEPRINT -> {
                List<BlueprintType> types = resolvePermits(offer);
                if (types.isEmpty()) {
                    yield new ItemStack(offer.rewardType() == RewardType.SHIP_BLUEPRINT
                            ? ModItems.SHIP_BLUEPRINT.get() : ModItems.EQUIPMENT_BLUEPRINT.get());
                }
                yield BlueprintRules.create(
                        offer.rewardType() == RewardType.SHIP_BLUEPRINT
                                ? BlueprintFamily.SHIP : BlueprintFamily.EQUIPMENT, types);
            }
            case RIGGING_CORE -> ShipDefinitions.byId(offer.rewardTarget()) != null
                    ? RiggingCoreRules.create(offer.rewardTarget())
                    : new ItemStack(ModItems.RIGGING_CORE.get());
            case SALVAGE_CRATE -> {
                var kind = com.lex0v0.piranport.domain.expedition.SalvageCrateKind.byId(offer.rewardTarget().getPath());
                yield com.lex0v0.piranport.content.item.harbor.SalvageCrateItem.create(
                        kind != null ? kind : com.lex0v0.piranport.domain.expedition.SalvageCrateKind.OCEAN,
                        offer.rewardCount());
            }
        };
    }

    private void renderShipPortrait(GuiGraphics g, int x1, int y1, int x2, int y2, LivingEntity entity) {
        renderEntityPortrait(g, x1, y1, x2, y2, 35, entity);
    }

    private void drawSectionHeader(
            GuiGraphics g, int vx, int y, String title, int accent,
            boolean collapsible, boolean expanded, boolean hovered) {
        int x = vx + 3;
        int tx;
        if (collapsible) {
            if (hovered) {
                g.fill(vx, y, vx + VIEW_W - 1, y + SECTION_H - 1, 0x26214B68);
            }
            int chevCol = hovered ? COLOR_CYAN : accent;
            if (expanded) {
                drawChevronDown(g, x, y + 4, chevCol);
            } else {
                drawChevronRight(g, x + 1, y + 3, chevCol);
            }
            tx = x + 7;
        } else {
            g.fill(x, y + 2, x + 2, y + 9, accent);
            tx = x + 5;
        }
        float scale = NavalGuiTheme.FONT_SMALL;
        int col = collapsible && !expanded ? (hovered ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED) : NavalGuiTheme.TEXT_MAIN;
        drawScaledString(g, title, tx, y + 2.8F, scale, col);
        int lineX = tx + Mth.ceil(font.width(title) * scale) + 4;
        if (lineX < vx + VIEW_W - 3) {
            g.fill(lineX, y + 5, vx + VIEW_W - 3, y + 6, SUB_DIVIDER);
        }
    }

    private void drawSegTab(GuiGraphics g, int x, int y, int w, int h, String label, boolean active, Runnable onClick) {
        boolean hovered = ui.hovered(x, y, w, h);
        g.fillGradient(x, y, x + w, y + h,
                active ? NavalGuiTheme.TITLE_TOP : (hovered ? 0xFF2D506A : ManufacturingGuiStyle.DISABLED_TOP),
                active ? NavalGuiTheme.TITLE_BOTTOM : (hovered ? 0xFF1C3A52 : ManufacturingGuiStyle.DISABLED_BOTTOM));
        ManufacturingGuiStyle.outline(g, x, y, w, h, active ? NavalGuiTheme.ACCENT_CYAN : 0xFF335B74);
        drawScaledCentered(g, label, x + w / 2.0F, y + 3.8F, 0.82F,
                active ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);
        ui.onClick(x, y, w, h, true, true, onClick);
    }

    private void drawMiniButton(GuiGraphics g, int x, int y, int w, int h, String label, boolean enabled, Runnable onClick) {
        boolean hovered = enabled && ui.hovered(x, y, w, h);
        g.fillGradient(x, y, x + w, y + h,
                !enabled ? ManufacturingGuiStyle.DISABLED_TOP : (hovered ? 0xFF2E6385 : 0xFF1D4663),
                !enabled ? ManufacturingGuiStyle.DISABLED_BOTTOM : (hovered ? 0xFF1D4663 : 0xFF133047));
        ManufacturingGuiStyle.outline(g, x, y, w, h,
                !enabled ? 0xFF2B4B60 : (hovered ? COLOR_SELECTED : 0xFF4782A6));
        drawScaledCentered(g, shorten(label, Mth.floor((w - 4) / NavalGuiTheme.FONT_SMALL)),
                x + w / 2.0F, y + 4.0F, NavalGuiTheme.FONT_SMALL,
                enabled ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);
        if (enabled) {
            ui.onClick(x, y, w, h, true, true, onClick);
        }
    }

    private void drawCornerBadge(GuiGraphics g, float rightX, float topY, String text, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(rightX, topY, 220.0F);
        g.pose().scale(scale, scale, 1.0F);
        int tx = -font.width(text);
        g.drawString(font, text, tx - 1, 0, 0xF008101A, false);
        g.drawString(font, text, tx + 1, 0, 0xF008101A, false);
        g.drawString(font, text, tx, -1, 0xF008101A, false);
        g.drawString(font, text, tx, 1, 0xF008101A, false);
        g.drawString(font, text, tx, 0, color, false);
        g.pose().popPose();
    }

    private void drawScaledString(GuiGraphics g, String text, float x, float y, float scale, int color) {
        NavalGuiTheme.drawScaledString(g, font, text, x, y, scale, color, false);
    }

    private void drawScaledRight(GuiGraphics g, String text, float rightX, float y, float scale, int color) {
        NavalGuiTheme.drawScaledRight(g, font, text, rightX, y, scale, color);
    }

    private void drawScaledCentered(GuiGraphics g, String text, float cx, float y, float scale, int color) {
        NavalGuiTheme.drawScaledCentered(g, font, text, cx, y, scale, color, false);
    }

    private static void fillElevated(GuiGraphics g, int x1, int y1, int x2, int y2, int color, float z) {
        NavalGuiTheme.fillElevated(g, x1, y1, x2, y2, color, z);
    }

    private static void drawChevronRight(GuiGraphics g, int x, int y, int color) {
        NavalGuiTheme.drawChevronRight(g, x, y, color);
    }

    private static void drawChevronDown(GuiGraphics g, int x, int y, int color) {
        NavalGuiTheme.drawChevronDown(g, x, y, color);
    }

    private List<String> wrapLines(String raw, int maxW, int maxLines) {
        return NavalGuiTheme.wrapText(font, raw, maxW, maxLines);
    }

    private String shorten(String text, int maxW) {
        return NavalGuiTheme.shorten(font, text, maxW);
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        int next = scrollRail.mouseClicked(smx, smy, button, scrollPx);
        if (next >= 0) {
            scrollPx = next;
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseDragged(double smx, double smy, int button, double dx, double dy) {
        int next = scrollRail.mouseDragged(smy, button);
        if (next >= 0) {
            scrollPx = next;
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseReleased(double smx, double smy, int button) {
        return scrollRail.mouseReleased(button);
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, TAB_X, TAB_Y, CURRENCIES.length, TAB_W, TAB_H, TAB_STRIDE);
    }
}
