package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.menu.HarborCanteenMenu;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.rigging.npc.CanteenSlotSnapshot;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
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
import net.minecraft.world.item.Items;

// 港区餐厅界面（384×236 等比缩放）：顶部 5 大菜系切换对应舰娘主厨、快捷原版食材投料条（Shift 单包整组）与 3 档营养菜单点单（Shift 单包批量）。
public final class HarborCanteenScreen extends AbstractHarborScreen<HarborCanteenMenu> {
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

    public HarborCanteenScreen(HarborCanteenMenu menu, Inventory playerInventory, Component title) {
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
            if (total > 1) {
                int idx = seen.merge(cid, 1, Integer::sum);
                labels.add(Component.translatable("gui.piranport.harbor_canteen.slot_label", base, idx));
            } else {
                labels.add(base);
            }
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
        boolean canteenLoaded = !menu.remoteMode() || hub.activeCanteenLoaded();
        boolean actionsAllowed = liveCooldownSec == 0 && hub.activeCanteenLoaded();
        String cuisineId = resolveCuisineId(snap);
        CanteenCuisineDefinition cuisine = NpcCatalog.canteenCuisine(cuisineId).orElse(null);

        renderHarborChrome(g, style, mouseX, mouseY, snap);

        // 左侧：值班舰娘主厨 3D 预览 + 餐厅实体独立食材储备点 + 菜系营业等级与进度 + 问候台词
        NavalGuiTheme.drawPanel(g, style, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H);
        Component fallbackChef = cuisine != null
                ? Component.translatable(cuisine.chefNameKey())
                : Component.translatable("entity.piranport.port_canteen_chef");
        renderScaledPortrait(g, style, x + LEFT_X + 5, y + LEFT_Y + 5, LEFT_W - 10, 74,
                ClientNpcPreviewCache.chef(cuisineId), fallbackChef);

        int statY = y + LEFT_Y + 82;
        g.fill(x + LEFT_X + 4, statY, x + LEFT_X + LEFT_W - 4, statY + 1, NavalGuiTheme.DIVIDER);
        g.drawString(font, Component.translatable("gui.piranport.harbor_canteen.supply_points", hub.activeCanteenSupplyPoints()),
                x + LEFT_X + 6, statY + 4, COLOR_GOLD, false);

        int xp = hub.cuisineXp(cuisineId);
        int lv = CanteenMath.cuisineLevel(xp);
        int nextThreshold = CanteenMath.nextLevelThreshold(xp);
        String lvText = lv >= 3
                ? Component.translatable("gui.piranport.harbor_canteen.level_max", lv, xp).getString()
                : Component.translatable("gui.piranport.harbor_canteen.level_progress", lv, xp, nextThreshold).getString();
        g.drawString(font, font.plainSubstrByWidth(lvText, LEFT_W - 12), x + LEFT_X + 6, statY + 15, COLOR_CYAN, false);

        // 营业等级进度条
        int barX = x + LEFT_X + 6;
        int barY = statY + 26;
        int barW = LEFT_W - 12;
        g.fill(barX, barY, barX + barW, barY + 4, 0xFF0A1D2D);
        float frac = lv >= 3 ? 1.0F : Mth.clamp(xp / (float) Math.max(1, nextThreshold), 0.0F, 1.0F);
        g.fill(barX, barY, barX + Math.round(barW * frac), barY + 4, lv >= 3 ? COLOR_GOLD : COLOR_CYAN);

        int speechTop = barY + 9;
        if (!canteenLoaded || !hub.activeCanteenLoaded()) {
            Component warn = Component.translatable("gui.piranport.harbor_canteen.remote_unloaded");
            g.drawString(font, font.plainSubstrByWidth(warn.getString(), LEFT_W - 12),
                    x + LEFT_X + 6, barY + 7, COLOR_ORANGE, false);
            speechTop = barY + 19;
        }
        g.fill(x + LEFT_X + 4, speechTop - 2, x + LEFT_X + LEFT_W - 4, speechTop - 1, NavalGuiTheme.DIVIDER);
        Component greeting = (cuisine != null && !cuisine.greetingKey().isBlank())
                ? Component.translatable(cuisine.greetingKey())
                : Component.translatable("npc.piranport.canteen.greeting.default");
        List<FormattedCharSequence> lines = font.split(greeting, LEFT_W - 12);
        int maxLines = hub.activeCanteenLoaded() ? 7 : 6;
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            g.drawString(font, lines.get(i), x + LEFT_X + 6, speechTop + 2 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
        }

        // 右侧顶部：本地模式显示 5 菜系切厨页签；远程模式显示港内前 5 已绑餐厅槽位（同名菜系以 #1/#2 区分，禁切菜系）。
        NavalGuiTheme.drawPanel(g, style, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H);
        if (menu.remoteMode()) {
            List<CanteenSlotSnapshot> slots = hub.canteens();
            int tabCount = Math.min(5, slots.size());
            if (tabCount > 0) {
                List<Component> labels = buildRemoteSlotLabels(slots.subList(0, tabCount));
                int tabW = Math.max(40, (RIGHT_W - 10 - (tabCount - 1) * 2) / tabCount);
                for (int i = 0; i < tabCount; i++) {
                    int tx = x + RIGHT_X + 5 + i * (tabW + 2);
                    int ty = y + RIGHT_Y + 4;
                    boolean active = i == hub.selectedCanteenIndex();
                    boolean hov = inRect(mouseX, mouseY, tx, ty, tabW, 16);
                    NavalGuiTheme.drawTab(g, font, style, tx, ty, tabW, 16, labels.get(i), active, hov);
                }
            }
        } else {
            List<CanteenCuisineDefinition> cuisines = NpcCatalog.canteenCuisines();
            int tabCount = Math.min(5, cuisines.size());
            int tabW = tabCount > 0 ? Math.max(40, (RIGHT_W - 10 - (tabCount - 1) * 2) / tabCount) : 50;
            for (int i = 0; i < tabCount; i++) {
                CanteenCuisineDefinition c = cuisines.get(i);
                int tx = x + RIGHT_X + 5 + i * (tabW + 2);
                int ty = y + RIGHT_Y + 4;
                boolean active = c.id().equals(cuisineId);
                boolean hov = inRect(mouseX, mouseY, tx, ty, tabW, 16);
                NavalGuiTheme.drawTab(g, font, style, tx, ty, tabW, 16,
                        Component.translatable(c.titleKey()), active, hov);
            }
        }
        g.fill(x + RIGHT_X + 4, y + RIGHT_Y + 20, x + RIGHT_X + RIGHT_W - 4, y + RIGHT_Y + 21, NavalGuiTheme.DIVIDER);

        // 右侧上方：快捷食材入库条
        renderDepositStrip(g, style, x, y, mouseX, mouseY, actionsAllowed);

        // 右侧下方：当前菜系 3 档菜品点单列表
        if (cuisine != null) {
            renderDishList(g, style, x, y, mouseX, mouseY, snap, cuisine, lv, actionsAllowed);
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
        if (owned.isEmpty()) {
            return all.subList(0, Math.min(DEPOSIT_MAX_SLOTS, all.size()));
        }
        return owned;
    }

    private void renderDepositStrip(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY, boolean actionsAllowed) {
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
            int sy = labelY;
            boolean hov = inRect(mouseX, mouseY, sx, sy, DEPOSIT_SLOT_W, 20);
            NavalGuiTheme.drawListRow(g, style, sx, sy, DEPOSIT_SLOT_W, 20, actionsAllowed && have > 0, false, hov);
            g.renderItem(new ItemStack(item), sx + 4, sy + 2);
            String pts = "+" + def.supplyPoints();
            g.drawString(font, pts, sx + DEPOSIT_SLOT_W - font.width(pts) - 1, sy + 12,
                    have > 0 ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED, false);
        }
        g.fill(x + RIGHT_X + 4, y + DEPOSIT_Y + 21, x + RIGHT_X + RIGHT_W - 4, y + DEPOSIT_Y + 22, NavalGuiTheme.DIVIDER);
    }

    private void renderDishList(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, CanteenCuisineDefinition cuisine, int cuisineLv, boolean actionsAllowed) {
        List<CanteenCuisineDefinition.Dish> dishes = cuisine.dishes();
        int maxScroll = Math.max(0, dishes.size() - VISIBLE_ROWS);
        dishScroll = Mth.clamp(dishScroll, 0, maxScroll);

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = dishScroll + i;
            if (idx >= dishes.size()) break;
            CanteenCuisineDefinition.Dish dish = dishes.get(idx);
            Item item = BuiltInRegistries.ITEM.getOptional(dish.itemId()).orElse(Items.AIR);
            ItemStack icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, dish.count());

            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            boolean rowHover = inRect(mouseX, mouseY, rx, ry, LIST_W, ROW_H);
            boolean unlocked = dish.tier() <= cuisineLv;
            boolean affordable = snap.harbor().activeCanteenSupplyPoints() >= dish.costPoints();
            boolean canOrder = actionsAllowed && unlocked && affordable;

            NavalGuiTheme.drawListRow(g, style, rx, ry, LIST_W, ROW_H, unlocked, false, rowHover);
            if (!icon.isEmpty()) {
                g.renderItem(icon, rx + 3, ry + 3);
            }

            String tierTag = "Lv." + dish.tier() + " ";
            int tierColor = dish.tier() == 3 ? COLOR_GOLD : (dish.tier() == 2 ? COLOR_CYAN : COLOR_GREEN);
            g.drawString(font, tierTag, rx + 22, ry + 3, unlocked ? tierColor : NavalGuiTheme.TEXT_MUTED, false);
            int nameX = rx + 22 + font.width(tierTag);
            String nameStr = icon.isEmpty() ? dish.itemId().getPath() : icon.getHoverName().getString();
            g.drawString(font, font.plainSubstrByWidth(nameStr, 126 - font.width(tierTag)), nameX, ry + 3,
                    unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            String subStr = Component.translatable("gui.piranport.harbor_canteen.dish_meta",
                    dish.count(), dish.costPoints()).getString();
            g.drawString(font, subStr, rx + 22, ry + 13,
                    unlocked ? (affordable ? COLOR_GOLD : COLOR_RED) : COLOR_ORANGE, false);

            int btnX = rx + LIST_W - 44;
            int btnY = ry + 3;
            Component btnLabel = unlocked
                    ? Component.translatable("gui.piranport.harbor_canteen.btn_order")
                    : Component.translatable("gui.piranport.harbor_canteen.btn_locked", dish.tier());
            NavalGuiTheme.drawButton(g, font, style, btnX, btnY, 40, 16,
                    btnLabel, inRect(mouseX, mouseY, btnX, btnY, 40, 16), canOrder, canOrder);
        }
        drawScrollbar(g, x + RIGHT_X + RIGHT_W - 5, y + LIST_Y, VISIBLE_ROWS * (ROW_H + 1) - 1,
                dishes.size(), VISIBLE_ROWS, dishScroll);
    }

    @Override
    protected void renderHarborTooltips(GuiGraphics g, int smx, int smy, int screenX, int screenY) {
        int x = leftPos;
        int y = topPos;
        int startX = x + DEPOSIT_X + 52;
        List<CanteenIngredientDefinition> shown = visibleIngredients();
        for (int i = 0; i < Math.min(DEPOSIT_MAX_SLOTS, shown.size()); i++) {
            int sx = startX + i * (DEPOSIT_SLOT_W + 1);
            int sy = y + DEPOSIT_Y;
            if (!inRect(smx, smy, sx, sy, DEPOSIT_SLOT_W, 20)) continue;
            CanteenIngredientDefinition def = shown.get(i);
            Item item = BuiltInRegistries.ITEM.getOptional(def.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) return;
            int have = countPlayerItem(item);
            g.renderComponentTooltip(font, List.of(
                    item.getDescription().copy().withStyle(ChatFormatting.WHITE),
                    Component.translatable("gui.piranport.harbor_canteen.tooltip_ingredient_pts", def.supplyPoints(), have)
                            .withStyle(ChatFormatting.GOLD),
                    Component.translatable("gui.piranport.harbor_canteen.tooltip_ingredient_hint")
                            .withStyle(ChatFormatting.AQUA)), screenX, screenY);
            return;
        }

        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        HarborHubSnapshot hub = snap.harbor();
        if (menu.remoteMode() && inRect(smx, smy, x + RIGHT_X + 5, y + RIGHT_Y + 4, RIGHT_W - 10, 16)) {
            List<Component> hint = new ArrayList<>();
            hint.add(Component.translatable("gui.piranport.harbor_canteen.remote_no_switch").withStyle(ChatFormatting.YELLOW));
            if (!hub.activeCanteenLoaded()) {
                hint.add(Component.translatable("gui.piranport.harbor_canteen.remote_unloaded").withStyle(ChatFormatting.GOLD));
            }
            g.renderComponentTooltip(font, hint, screenX, screenY);
            return;
        }
        CanteenCuisineDefinition cuisine = NpcCatalog.canteenCuisine(resolveCuisineId(snap)).orElse(null);
        if (cuisine == null) return;
        List<CanteenCuisineDefinition.Dish> dishes = cuisine.dishes();
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = dishScroll + i;
            if (idx >= dishes.size()) break;
            int rx = x + LIST_X;
            int ry = y + LIST_Y + i * (ROW_H + 1);
            if (!inRect(smx, smy, rx, ry, LIST_W - 46, ROW_H)) continue;
            CanteenCuisineDefinition.Dish dish = dishes.get(idx);
            Item item = BuiltInRegistries.ITEM.getOptional(dish.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) return;
            ItemStack preview = new ItemStack(item, dish.count());
            List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, preview));
            lines.add(Component.translatable("gui.piranport.harbor_canteen.tooltip_dish_hint")
                    .withStyle(ChatFormatting.AQUA));
            g.renderTooltip(font, lines, preview.getTooltipImage(), preview, screenX, screenY);
            return;
        }
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        if (button != 0) return false;
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        HarborHubSnapshot hub = snap.harbor();
        String cuisineId = resolveCuisineId(snap);

        if (menu.remoteMode()) {
            // 远程模式：顶部切换港内前 5 已绑餐厅槽位（不切菜系）。
            List<CanteenSlotSnapshot> slots = hub.canteens();
            int tabCount = Math.min(5, slots.size());
            if (tabCount > 0) {
                int tabW = Math.max(40, (RIGHT_W - 10 - (tabCount - 1) * 2) / tabCount);
                for (int i = 0; i < tabCount; i++) {
                    int tx = x + RIGHT_X + 5 + i * (tabW + 2);
                    int ty = y + RIGHT_Y + 4;
                    if (inRect(smx, smy, tx, ty, tabW, 16)) {
                        if (i != hub.selectedCanteenIndex()) {
                            playClick();
                            NpcNetworking.sendAction(menu.containerId,
                                    PortNpcActionPayload.ActionType.SELECT_CANTEEN_SLOT,
                                    PortNpcActionPayload.NONE_ID, i + 1);
                        }
                        return true;
                    }
                }
            }
        } else {
            // 本地模式：顶部 5 菜系切换
            List<CanteenCuisineDefinition> cuisines = NpcCatalog.canteenCuisines();
            int tabCount = Math.min(5, cuisines.size());
            int tabW = tabCount > 0 ? Math.max(40, (RIGHT_W - 10 - (tabCount - 1) * 2) / tabCount) : 50;
            for (int i = 0; i < tabCount; i++) {
                int tx = x + RIGHT_X + 5 + i * (tabW + 2);
                int ty = y + RIGHT_Y + 4;
                if (inRect(smx, smy, tx, ty, tabW, 16)) {
                    String nextId = cuisines.get(i).id();
                    if (!nextId.equals(cuisineId)) {
                        playClick();
                        NpcNetworking.sendAction(menu.containerId,
                                PortNpcActionPayload.ActionType.SELECT_CUISINE,
                                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, nextId));
                    }
                    return true;
                }
            }
        }

        if (!hub.activeCanteenLoaded()) {
            return false;
        }

        // 快捷食材入库（左键投 1 个，Shift+左键单包投整组）
        int startX = x + DEPOSIT_X + 52;
        List<CanteenIngredientDefinition> shown = visibleIngredients();
        for (int i = 0; i < Math.min(DEPOSIT_MAX_SLOTS, shown.size()); i++) {
            int sx = startX + i * (DEPOSIT_SLOT_W + 1);
            int sy = y + DEPOSIT_Y;
            if (inRect(smx, smy, sx, sy, DEPOSIT_SLOT_W, 20)) {
                CanteenIngredientDefinition def = shown.get(i);
                Item item = BuiltInRegistries.ITEM.getOptional(def.itemId()).orElse(Items.AIR);
                int have = item == Items.AIR ? 0 : countPlayerItem(item);
                if (have > 0) {
                    int amt = Screen.hasShiftDown() ? Math.min(CanteenMath.MAX_DEPOSIT_BATCH, have) : 1;
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.CANTEEN_DEPOSIT_INGREDIENT, def.itemId(), amt);
                }
                return true;
            }
        }

        // 点单（左键点 1 份，Shift+左键单包原子批量点单）
        CanteenCuisineDefinition cuisine = NpcCatalog.canteenCuisine(cuisineId).orElse(null);
        if (cuisine != null) {
            List<CanteenCuisineDefinition.Dish> dishes = cuisine.dishes();
            int cuisineLv = CanteenMath.cuisineLevel(hub.cuisineXp(cuisineId));
            int availPts = hub.activeCanteenSupplyPoints();
            for (int i = 0; i < VISIBLE_ROWS; i++) {
                int idx = dishScroll + i;
                if (idx >= dishes.size()) break;
                int rx = x + LIST_X;
                int ry = y + LIST_Y + i * (ROW_H + 1);
                if (inRect(smx, smy, rx + LIST_W - 44, ry + 3, 40, 16)) {
                    CanteenCuisineDefinition.Dish dish = dishes.get(idx);
                    if (dish.tier() <= cuisineLv && availPts >= dish.costPoints()) {
                        int maxAfford = availPts / dish.costPoints();
                        int batches = Screen.hasShiftDown()
                                ? Math.max(1, Math.min(CanteenMath.MAX_ORDER_BATCH, maxAfford))
                                : 1;
                        playClick();
                        NpcNetworking.sendAction(menu.containerId,
                                PortNpcActionPayload.ActionType.CANTEEN_ORDER_DISH, dish.id(), batches);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        if (inRect(smx, smy, leftPos + RIGHT_X, topPos + LIST_Y, RIGHT_W, RIGHT_H - 42)) {
            dishScroll = Math.max(0, dishScroll - (scrollY > 0 ? 1 : -1));
            return true;
        }
        return false;
    }

    private int countPlayerItem(Item item) {
        var player = Minecraft.getInstance().player;
        if (player == null || item == null || item == Items.AIR) return 0;
        return InventoryUtil.countMatching(player.getInventory(), s -> s.is(item));
    }
}
