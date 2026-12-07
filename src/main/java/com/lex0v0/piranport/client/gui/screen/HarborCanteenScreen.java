package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.rigging.npc.CanteenSlotSnapshot;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 港区餐厅界面（384×236 等比缩放）：顶部 5 大菜系切换对应舰娘主厨、快捷原版食材投料条（Shift 单包整组）与 3 档营养菜单点单（Shift 单包批量）。
public final class HarborCanteenScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int DEPOSIT_X = RIGHT_X + 5;
    private static final int DEPOSIT_Y = RIGHT_Y + 23;
    private static final int DEPOSIT_SLOT_W = 24;
    private static final int DEPOSIT_MAX_SLOTS = 8;

    private static final int LIST_X = RIGHT_X + 5;
    private static final int LIST_Y = RIGHT_Y + 46;
    private static final int LIST_W = RIGHT_W - 12;
    private static final int ROW_H = 22;
    private static final int VISIBLE_ROWS = 3;

    private String lastRenderedCuisineId = null;
    private int lastRenderedSlot = -1;
    private int dishScroll = 0;

    public HarborCanteenScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.harbor_canteen.title");
    }

    private String resolveCuisineId(PlayerNpcLedgerData.Snapshot snap) {
        HarborHubSnapshot hub = snap.harbor();
        String serverCuisine = hub.activeCuisineId();
        String resolved = NpcCatalog.canteenCuisine(serverCuisine).isPresent()
                ? serverCuisine
                : (NpcCatalog.canteenCuisines().isEmpty()
                        ? CanteenMath.DEFAULT_CUISINE_ID
                        : NpcCatalog.canteenCuisines().getFirst().id());
        if (!resolved.equals(lastRenderedCuisineId) || hub.selectedCanteenIndex() != lastRenderedSlot) {
            lastRenderedCuisineId = resolved;
            lastRenderedSlot = hub.selectedCanteenIndex();
            dishScroll = 0;
        }
        return resolved;
    }

    private static List<Component> buildRemoteSlotLabels(List<CanteenSlotSnapshot> slots) {
        Map<String, Integer> totalByCuisine = new HashMap<>();
        for (CanteenSlotSnapshot s : slots) {
            totalByCuisine.merge(s.activeCuisineId(), 1, Integer::sum);
        }
        Map<String, Integer> seen = new HashMap<>();
        List<Component> labels = new ArrayList<>(slots.size());
        for (CanteenSlotSnapshot s : slots) {
            String cid = s.activeCuisineId();
            Component base = NpcCatalog.canteenCuisine(cid)
                    .map(c -> (Component) Component.translatable(c.titleKey()))
                    .orElseGet(() -> Component.literal(cid));
            int total = totalByCuisine.getOrDefault(cid, 1);
            labels.add(total > 1
                    ? Component.translatable("gui.piranport.harbor_canteen.slot_label", base, seen.merge(cid, 1, Integer::sum))
                    : base);
        }
        return labels;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        HarborHubSnapshot hub = snap.harbor();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean canteenLoaded = hub.activeCanteenLoaded();
        boolean actionsAllowed = liveCooldownSec == 0 && canteenLoaded;
        String cuisineId = resolveCuisineId(snap);
        CanteenCuisineDefinition cuisine = NpcCatalog.canteenCuisine(cuisineId).orElse(null);

        renderHarborChrome(g, style, mouseX, mouseY, snap);

        Component fallbackChef = cuisine != null
                ? Component.translatable(cuisine.chefNameKey())
                : Component.translatable("entity.piranport.port_canteen_chef");
        int statY = renderPortraitSidebar(g, style, 74, ClientNpcPreviewCache.chef(cuisineId), fallbackChef);
        g.drawString(font, Component.translatable("gui.piranport.harbor_canteen.supply_points", hub.activeCanteenSupplyPoints()),
                x + LEFT_X + 6, statY + 4, COLOR_GOLD, false);

        int xp = hub.cuisineXp(cuisineId);
        int lv = CanteenMath.cuisineLevel(xp);
        int nextThreshold = CanteenMath.nextLevelThreshold(xp);
        String lvText = lv >= 3
                ? Component.translatable("gui.piranport.harbor_canteen.level_max", lv, xp).getString()
                : Component.translatable("gui.piranport.harbor_canteen.level_progress", lv, xp, nextThreshold).getString();
        g.drawString(font, font.plainSubstrByWidth(lvText, LEFT_W - 12), x + LEFT_X + 6, statY + 15, COLOR_CYAN, false);

        int barY = statY + 26;
        float frac = lv >= 3 ? 1.0F : xp / (float) Math.max(1, nextThreshold);
        UiFrame.drawProgressBar(g, x + LEFT_X + 6, barY, LEFT_W - 12, 4, frac, 0xFF0A1D2D, lv >= 3 ? COLOR_GOLD : COLOR_CYAN);

        int speechTop = barY + 9;
        if (!canteenLoaded) {
            Component warn = Component.translatable("gui.piranport.harbor_canteen.remote_unloaded");
            g.drawString(font, font.plainSubstrByWidth(warn.getString(), LEFT_W - 12),
                    x + LEFT_X + 6, barY + 7, COLOR_ORANGE, false);
            speechTop = barY + 19;
        }
        Component greeting = (cuisine != null && !cuisine.greetingKey().isBlank())
                ? Component.translatable(cuisine.greetingKey())
                : Component.translatable("npc.piranport.canteen.greeting.default");
        renderSpeechBox(g, speechTop, greeting, canteenLoaded ? 7 : 6, 2);

        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        renderTopTabs(x, y, hub, cuisineId, canteenLoaded);
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        renderDepositStrip(g, x, y, canteenLoaded, actionsAllowed);
        if (cuisine != null) {
            renderDishList(g, x, y, hub.activeCanteenSupplyPoints(), cuisine, lv, canteenLoaded, actionsAllowed);
        }
    }

    private void renderTopTabs(int x, int y, HarborHubSnapshot hub, String cuisineId, boolean canteenLoaded) {
        if (menu.remoteMode()) {
            List<CanteenSlotSnapshot> slots = hub.canteens();
            int tabCount = Math.min(5, slots.size());
            if (tabCount > 0) {
                List<Component> labels = buildRemoteSlotLabels(slots.subList(0, tabCount));
                int tabW = Math.max(40, (RIGHT_W - 10 - (tabCount - 1) * 2) / tabCount);
                for (int i = 0; i < tabCount; i++) {
                    int slotIdx = i;
                    boolean active = i == hub.selectedCanteenIndex();
                    ui.tab(x + RIGHT_X + 5 + i * (tabW + 2), y + RIGHT_Y + 4, tabW, 16, labels.get(i), active, true,
                            active ? null : () -> sendAction(ActionType.SELECT_CANTEEN_SLOT, PortNpcActionPayload.NONE_ID, slotIdx + 1));
                }
            }
            ui.tooltip(x + RIGHT_X + 5, y + RIGHT_Y + 4, RIGHT_W - 10, 16, () -> {
                List<Component> hint = new ArrayList<>();
                hint.add(Component.translatable("gui.piranport.harbor_canteen.remote_no_switch").withStyle(ChatFormatting.YELLOW));
                if (!canteenLoaded) {
                    hint.add(Component.translatable("gui.piranport.harbor_canteen.remote_unloaded").withStyle(ChatFormatting.GOLD));
                }
                return hint;
            });
            return;
        }
        List<CanteenCuisineDefinition> cuisines = NpcCatalog.canteenCuisines();
        int tabCount = Math.min(5, cuisines.size());
        int tabW = tabCount > 0 ? Math.max(40, (RIGHT_W - 10 - (tabCount - 1) * 2) / tabCount) : 50;
        for (int i = 0; i < tabCount; i++) {
            CanteenCuisineDefinition c = cuisines.get(i);
            boolean active = c.id().equals(cuisineId);
            ui.tab(x + RIGHT_X + 5 + i * (tabW + 2), y + RIGHT_Y + 4, tabW, 16,
                    Component.translatable(c.titleKey()), active, true,
                    active ? null : () -> sendAction(ActionType.SELECT_CUISINE,
                            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, c.id())));
        }
    }

    private List<CanteenIngredientDefinition> visibleIngredients() {
        List<CanteenIngredientDefinition> all = NpcCatalog.canteenIngredients();
        List<CanteenIngredientDefinition> owned = new ArrayList<>();
        for (var def : all) {
            Item item = BuiltInRegistries.ITEM.getOptional(def.itemId()).orElse(Items.AIR);
            if (item != Items.AIR && countPlayerItem(item) > 0) {
                owned.add(def);
                if (owned.size() >= DEPOSIT_MAX_SLOTS) break;
            }
        }
        return owned.isEmpty() ? all.subList(0, Math.min(DEPOSIT_MAX_SLOTS, all.size())) : owned;
    }

    private void renderDepositStrip(GuiGraphics g, int x, int y, boolean canteenLoaded, boolean actionsAllowed) {
        int labelX = x + DEPOSIT_X;
        int labelY = y + DEPOSIT_Y;
        g.drawString(font, Component.translatable("gui.piranport.harbor_canteen.deposit_label"),
                labelX, labelY + 6, NavalGuiTheme.TEXT_MUTED, false);

        int startX = labelX + 52;
        List<CanteenIngredientDefinition> shown = visibleIngredients();
        for (int i = 0; i < Math.min(DEPOSIT_MAX_SLOTS, shown.size()); i++) {
            CanteenIngredientDefinition def = shown.get(i);
            Item item = BuiltInRegistries.ITEM.getOptional(def.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) continue;
            int have = countPlayerItem(item);
            int sx = startX + i * (DEPOSIT_SLOT_W + 1);
            ui.row(sx, labelY, DEPOSIT_SLOT_W, 20, actionsAllowed && have > 0, false,
                    canteenLoaded && have > 0, canteenLoaded, () -> {
                        int amt = Screen.hasShiftDown() ? Math.min(CanteenMath.MAX_DEPOSIT_BATCH, have) : 1;
                        sendAction(ActionType.CANTEEN_DEPOSIT_INGREDIENT, def.itemId(), amt);
                    });
            ui.tooltip(sx, labelY, DEPOSIT_SLOT_W, 20, () -> List.of(
                    item.getDescription().copy().withStyle(ChatFormatting.WHITE),
                    Component.translatable("gui.piranport.harbor_canteen.tooltip_ingredient_pts", def.supplyPoints(), have)
                            .withStyle(ChatFormatting.GOLD),
                    Component.translatable("gui.piranport.harbor_canteen.tooltip_ingredient_hint")
                            .withStyle(ChatFormatting.AQUA)));
            g.renderItem(new ItemStack(item), sx + 4, labelY + 2);
            String pts = "+" + def.supplyPoints();
            g.drawString(font, pts, sx + DEPOSIT_SLOT_W - font.width(pts) - 1, labelY + 12,
                    have > 0 ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED, false);
        }
        g.fill(x + RIGHT_X + 4, y + DEPOSIT_Y + 21, x + RIGHT_X + RIGHT_W - 4, y + DEPOSIT_Y + 22, NavalGuiTheme.DIVIDER);
    }

    private void renderDishList(
            GuiGraphics g, int x, int y, int availPts, CanteenCuisineDefinition cuisine,
            int cuisineLv, boolean canteenLoaded, boolean actionsAllowed) {
        ui.onScroll(x + RIGHT_X, y + LIST_Y, RIGHT_W, RIGHT_H - 42,
                dy -> dishScroll = Math.max(0, dishScroll - (dy > 0 ? 1 : -1)));

        List<CanteenCuisineDefinition.Dish> dishes = cuisine.dishes();
        dishScroll = Mth.clamp(dishScroll, 0, Math.max(0, dishes.size() - VISIBLE_ROWS));

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = dishScroll + i;
            if (idx >= dishes.size()) break;
            CanteenCuisineDefinition.Dish dish = dishes.get(idx);
            Item item = BuiltInRegistries.ITEM.getOptional(dish.itemId()).orElse(Items.AIR);
            ItemStack icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, dish.count());

            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            boolean unlocked = dish.tier() <= cuisineLv;
            boolean affordable = availPts >= dish.costPoints();
            boolean canOrder = actionsAllowed && unlocked && affordable;

            ui.row(rx, ry, LIST_W, ROW_H, unlocked, false, null);
            if (!icon.isEmpty()) {
                g.renderItem(icon, rx + 3, ry + 3);
                ui.customTooltip(rx, ry, LIST_W - 46, ROW_H, (tg, tf, sx, sy) -> {
                    List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, icon));
                    lines.add(Component.translatable("gui.piranport.harbor_canteen.tooltip_dish_hint").withStyle(ChatFormatting.AQUA));
                    tg.renderTooltip(tf, lines, icon.getTooltipImage(), icon, sx, sy);
                });
            }

            String tierTag = "Lv." + dish.tier() + " ";
            int tierColor = dish.tier() == 3 ? COLOR_GOLD : (dish.tier() == 2 ? COLOR_CYAN : COLOR_GREEN);
            g.drawString(font, tierTag, rx + 22, ry + 3, unlocked ? tierColor : NavalGuiTheme.TEXT_MUTED, false);
            String nameStr = icon.isEmpty() ? dish.itemId().getPath() : icon.getHoverName().getString();
            g.drawString(font, font.plainSubstrByWidth(nameStr, 126 - font.width(tierTag)),
                    rx + 22 + font.width(tierTag), ry + 3, unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            String subStr = Component.translatable("gui.piranport.harbor_canteen.dish_meta", dish.count(), dish.costPoints()).getString();
            g.drawString(font, subStr, rx + 22, ry + 13, unlocked ? (affordable ? COLOR_GOLD : COLOR_RED) : COLOR_ORANGE, false);

            Component btnLabel = unlocked
                    ? Component.translatable("gui.piranport.harbor_canteen.btn_order")
                    : Component.translatable("gui.piranport.harbor_canteen.btn_locked", dish.tier());
            ui.button(rx + LIST_W - 44, ry + 3, 40, 16, btnLabel, canOrder, canOrder, canteenLoaded, () -> {
                int maxAfford = availPts / Math.max(1, dish.costPoints());
                int batches = Screen.hasShiftDown() ? Math.max(1, Math.min(CanteenMath.MAX_ORDER_BATCH, maxAfford)) : 1;
                sendAction(ActionType.CANTEEN_ORDER_DISH, dish.id(), batches);
            });
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 5, y + LIST_Y, VISIBLE_ROWS * (ROW_H + 1) - 1,
                dishes.size(), VISIBLE_ROWS, dishScroll);
    }
}
