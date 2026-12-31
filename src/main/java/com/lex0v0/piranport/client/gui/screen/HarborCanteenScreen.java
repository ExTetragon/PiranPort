package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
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
import net.minecraft.client.renderer.Rect2i;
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

// 港区餐厅 v1.0（428×256 方案 A，去框化三层封顶）：隐藏底部背包保留跨舰舱统计与扣料；顶部 5 菜系招牌菜外签（远程复用为分店签），
// 右栏上段 10 格裸放快捷食材投料槽、下段单凹框 6 行营业菜单，并支持原地展开可滚轮翻页的 9×4 全量食材视图。
public final class HarborCanteenScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int WIN_W = 428;
    private static final int WIN_H = 256;
    private static final int TAB_X = 8;
    private static final int TAB_Y = -24;
    private static final int TAB_W = 26;
    private static final int TAB_H = 25;
    private static final int TAB_STRIDE = 28;
    private static final int MAX_TABS = 5;

    private static final int PANEL_X = 138;
    private static final int PANEL_Y = 25;
    private static final int PANEL_W = 282;

    private static final int QUICK_SLOTS = 10;
    private static final int VISIBLE_DISH_ROWS = 6;
    private static final int DISH_ROW_H = 21;
    private static final int ING_COLS = 9;
    private static final int ING_VISIBLE_ROWS = 4;

    private enum DishEffectFilter {
        ALL("gui.piranport.harbor_canteen.effect_all"),
        FIREPOWER_RELOAD("gui.piranport.harbor_canteen.effect_firepower"),
        DEFENSE_SUSTAIN("gui.piranport.harbor_canteen.effect_defense"),
        HAZARD_CONTROL("gui.piranport.harbor_canteen.effect_hazard"),
        SUBMARINE_WATER("gui.piranport.harbor_canteen.effect_submarine"),
        MOBILITY_ECONOMY("gui.piranport.harbor_canteen.effect_mobility");

        final String key;
        DishEffectFilter(String key) { this.key = key; }

        boolean matches(Item item) {
            if (this == ALL) return true;
            if (item == null || item == Items.AIR) return false;
            var bonus = item.builtInRegistryHolder().getData(com.lex0v0.piranport.registry.ModDataMaps.FOOD_EFFECTS);
            if (bonus == null || bonus.isEmpty()) return false;
            return switch (this) {
                case ALL -> true;
                case FIREPOWER_RELOAD -> hasAnyEffect(bonus, "piranport:ration_firepower", "piranport:ration_reload", "minecraft:haste");
                case DEFENSE_SUSTAIN -> bonus.transformedBonusHeal() > 0.0F
                        || hasAnyEffect(bonus, "minecraft:resistance", "minecraft:absorption", "minecraft:regeneration");
                case HAZARD_CONTROL -> hasAnyEffect(bonus, "minecraft:fire_resistance", "piranport:ration_damage_control");
                case SUBMARINE_WATER -> bonus.diveRestoreTicks() > 0
                        || hasAnyEffect(bonus, "minecraft:water_breathing", "minecraft:dolphins_grace", "minecraft:conduit_power");
                case MOBILITY_ECONOMY -> hasAnyEffect(bonus, "minecraft:speed", "minecraft:jump_boost", "minecraft:slow_falling",
                        "piranport:ration_economy", "minecraft:night_vision", "minecraft:luck");
            };
        }

        private static boolean hasAnyEffect(com.lex0v0.piranport.domain.food.FoodBonusData bonus, String... ids) {
            for (var entry : bonus.effects()) {
                String idStr = entry.effectId().toString();
                for (String target : ids) {
                    if (target.equals(idStr)) return true;
                }
            }
            return false;
        }
    }

    private static final int COLOR_DIM = 0xFF8AA7BC;
    private static final int SUB_DIVIDER = 0x525890B2;
    private static final int BAND_TINT = 0x9E0A1D2D;
    private static final int COLOR_GOLD_WARM = 0xFFF2C96B;
    private static final int COLOR_AMBER = 0xFFEDB05D;
    private static final int COLOR_MUTED_PTS = 0xFF637E92;
    private static final int COLOR_LOCKED = 0xFF4B6679;
    private static final String NO_LINE_START = "。，！？、：；…~～”）】》.,!?:;)]";

    private static final Map<String, ResourceLocation> SIGNATURE_DISHES = Map.of(
            "chinese", ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "dongpo_pork"),
            "japanese", ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "naval_curry"),
            "anglo_american", ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "american_burger"),
            "continental", ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "schweinshaxe"),
            "mediterranean", ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "salami_pizza")
    );

    private @Nullable String lastRenderedCuisineId;
    private int lastRenderedSlot = -1;
    private int lastTabCount = 0;
    private boolean showAllIngredients = false;
    private int tierFilter = 0;
    private DishEffectFilter effectFilter = DishEffectFilter.ALL;
    private int ingredientFilter = 0;
    private int dishScroll = 0;
    private int ingredientRowScroll = 0;
    private final UiFrame.ThinScrollbarDrag scrollRail = new UiFrame.ThinScrollbarDrag();

    public HarborCanteenScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.harbor_canteen.title");
    }

    @Override
    protected int verticalScalePadding() {
        return 28;
    }

    private String resolveCuisineId(HarborHubSnapshot hub) {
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

    private record TopTabSpec(
            ItemStack icon,
            boolean active,
            int dotColor,
            String indexBadge,
            @Nullable Runnable onClick,
            List<Component> tooltip) {}

    private List<TopTabSpec> buildTopTabs(HarborHubSnapshot hub, String activeCuisineId) {
        List<TopTabSpec> tabs = new ArrayList<>();
        if (menu.remoteMode()) {
            List<CanteenSlotSnapshot> slots = hub.canteens();
            int count = Math.min(MAX_TABS, slots.size());
            Map<String, Integer> totalByCuisine = new HashMap<>();
            for (int i = 0; i < count; i++) {
                totalByCuisine.merge(slots.get(i).activeCuisineId(), 1, Integer::sum);
            }
            Map<String, Integer> seen = new HashMap<>();
            for (int i = 0; i < count; i++) {
                int slotIdx = i;
                CanteenSlotSnapshot slot = slots.get(i);
                String cid = slot.activeCuisineId();
                CanteenCuisineDefinition def = NpcCatalog.canteenCuisine(cid).orElse(null);
                Component base = def == null ? Component.literal(cid)
                        : Component.translatable("gui.piranport.harbor_canteen.chef", Component.translatable(def.chefNameKey()), Component.translatable(def.titleKey()));
                int total = totalByCuisine.getOrDefault(cid, 1);
                int ordinal = seen.merge(cid, 1, Integer::sum);
                Component label = total > 1
                        ? Component.translatable("gui.piranport.harbor_canteen.slot_label", base, ordinal)
                        : base;
                String badge = total > 1 ? Integer.toString(ordinal) : "";
                boolean active = i == hub.selectedCanteenIndex();
                int slotLv = CanteenMath.cuisineLevel(slot.activeCuisineXp());
                List<Component> tip = List.of(
                        Component.translatable("gui.piranport.harbor_canteen.tooltip_remote_pos",
                                label, slot.pos().getX(), slot.pos().getY(), slot.pos().getZ()).withStyle(ChatFormatting.WHITE),
                        (slot.loaded()
                                ? Component.translatable("gui.piranport.harbor_canteen.tooltip_remote_online", slot.supplyPoints(), slotLv)
                                        .withStyle(ChatFormatting.GOLD)
                                : Component.translatable("gui.piranport.harbor_canteen.tooltip_remote_offline", slot.supplyPoints())
                                        .withStyle(ChatFormatting.GOLD)),
                        Component.translatable("gui.piranport.harbor_canteen.remote_no_switch").withStyle(ChatFormatting.YELLOW)
                );
                tabs.add(new TopTabSpec(
                        signatureIcon(cid, def),
                        active,
                        slot.loaded() ? COLOR_GREEN : COLOR_AMBER,
                        badge,
                        active ? null : () -> sendAction(ActionType.SELECT_CANTEEN_SLOT, PortNpcActionPayload.NONE_ID, slotIdx + 1),
                        tip));
            }
            return tabs;
        }
        List<CanteenCuisineDefinition> cuisines = NpcCatalog.canteenCuisines();
        int count = Math.min(MAX_TABS, cuisines.size());
        for (int i = 0; i < count; i++) {
            CanteenCuisineDefinition def = cuisines.get(i);
            boolean active = def.id().equals(activeCuisineId);
            int xp = hub.cuisineXp(def.id());
            int lv = CanteenMath.cuisineLevel(xp);
            Component head = Component.translatable(def.titleKey()).copy()
                    .append(Component.literal(" · "))
                    .append(Component.translatable(def.chefNameKey()))
                    .withStyle(ChatFormatting.WHITE);
            Component lvLine = lv >= 3
                    ? Component.translatable("gui.piranport.harbor_canteen.level_max", lv, xp).withStyle(ChatFormatting.GOLD)
                    : Component.translatable("gui.piranport.harbor_canteen.level_progress",
                            lv, xp, CanteenMath.nextLevelThreshold(xp)).withStyle(ChatFormatting.AQUA);
            ResourceLocation target = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, def.id());
            tabs.add(new TopTabSpec(
                    signatureIcon(def.id(), def),
                    active,
                    0,
                    "",
                    active ? null : () -> sendAction(ActionType.SELECT_CUISINE, target),
                    List.of(head, lvLine)));
        }
        return tabs;
    }

    private static ItemStack signatureIcon(String cuisineId, @Nullable CanteenCuisineDefinition def) {
        ResourceLocation preferred = SIGNATURE_DISHES.get(cuisineId);
        if (preferred != null) {
            Item item = BuiltInRegistries.ITEM.getOptional(preferred).orElse(Items.AIR);
            if (item != Items.AIR) return new ItemStack(item);
        }
        if (def != null && !def.dishes().isEmpty()) {
            Item fallback = BuiltInRegistries.ITEM.getOptional(def.dishes().getLast().itemId()).orElse(Items.AIR);
            if (fallback != Items.AIR) return new ItemStack(fallback);
        }
        return new ItemStack(Items.BREAD);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        HarborHubSnapshot hub = snap.harbor();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean canteenLoaded = hub.activeCanteenLoaded() && !isRemoteReadOnly(snap);
        boolean actionsAllowed = liveCooldownSec == 0 && canteenLoaded;
        int supplyPoints = hub.activeCanteenSupplyPoints();
        int freeSlots = freeDeliverySlots();
        String cuisineId = resolveCuisineId(hub);
        CanteenCuisineDefinition cuisine = NpcCatalog.canteenCuisine(cuisineId).orElse(null);

        List<TopTabSpec> tabs = buildTopTabs(hub, cuisineId);
        lastTabCount = tabs.size();
        int activeIdx = -1;
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).active()) {
                activeIdx = i;
            } else {
                drawTopDishTab(g, x, y, i, tabs.get(i));
            }
        }

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int rightClusterLeft = renderHeaderControls(g, x, y, snap, liveCooldownSec, supplyPoints, freeSlots);
        Component fullTitle = menu.remoteMode()
                ? windowTitle().copy().append(Component.literal(" "))
                        .append(Component.translatable("gui.piranport.harbor.remote_badge"))
                : windowTitle();
        int minEnd = Math.max(92, TAB_X + tabs.size() * TAB_STRIDE + 20);
        int maxTitleW = Math.max(48, rightClusterLeft - (x + 28));
        Component clampedTitle = Component.literal(shorten(fullTitle.getString(), maxTitleW));
        NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, minEnd, clampedTitle);
        if (activeIdx >= 0) {
            drawTopDishTab(g, x, y, activeIdx, tabs.get(activeIdx));
        }

        int xp = hub.cuisineXp(cuisineId);
        int lv = CanteenMath.cuisineLevel(xp);
        renderChefSidebar(g, x + 8, y + 25, cuisineId, cuisine, xp, lv, canteenLoaded);
        g.fill(x + 134, y + 27, x + 135, y + WIN_H - 9, NavalGuiTheme.DIVIDER);

        int px = x + PANEL_X;
        int py = y + PANEL_Y;
        if (showAllIngredients) {
            renderAllIngredientsView(g, px, py, freeSlots, canteenLoaded, actionsAllowed);
        } else {
            renderMenuView(g, px, py, supplyPoints, cuisine, lv, freeSlots, canteenLoaded, actionsAllowed);
        }
    }

    private void drawTopDishTab(GuiGraphics g, int wx, int wy, int idx, TopTabSpec tab) {
        drawTopIconTab(g, wx + TAB_X + idx * TAB_STRIDE, wy + TAB_Y, TAB_W, TAB_H,
                tab.icon(), tab.active(), true, tab.dotColor(), tab.indexBadge(), tab.onClick(), tab::tooltip);
    }

    private int renderHeaderControls(
            GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap,
            int liveCooldownSec, int supplyPoints, int freeSlots) {
        return renderHarborHeader(g, x, y, snap, liveCooldownSec, rightEdge -> {
            String ptsTxt = Integer.toString(supplyPoints);
            int pw = Math.max(34, 18 + font.width(ptsTxt));
            int px = rightEdge - pw;
            int py = y + NavalGuiTheme.HEADER_BTN_Y;
            boolean hov = ui.hovered(px, py, pw, NavalGuiTheme.HEADER_BTN_H);
            NavalGuiTheme.drawAnchorPill(g, font, px, py, pw, NavalGuiTheme.HEADER_BTN_H,
                    ptsTxt, NavalGuiTheme.PILL_BG, 0xFF8C7438, COLOR_GOLD_WARM, COLOR_GOLD_WARM, hov);
            renderScaledItem(g, new ItemStack(Items.WHEAT), px + 2.5F, py + 1.4F, 0.6875F, false);
            ui.tooltip(px, py, pw, NavalGuiTheme.HEADER_BTN_H, () -> List.of(spaceTip(freeSlots)));
            return px;
        });
    }

    private void renderChefSidebar(
            GuiGraphics g, int lx, int ly, String cuisineId,
            @Nullable CanteenCuisineDefinition cuisine, int xp, int lv, boolean canteenLoaded) {
        int bx = lx + 5;
        int by = ly + 5;
        int bw = 114;
        int bh = 118;
        ManufacturingGuiStyle.frame(g, bx, by, bw, bh);
        for (int gx = bx + 6; gx < bx + bw - 2; gx += 8) {
            g.fill(gx, by + 2, gx + 1, by + bh - 15, 0xFF18364A);
        }
        for (int gy = by + 6; gy < by + bh - 15; gy += 8) {
            g.fill(bx + 2, gy, bx + bw - 2, gy + 1, 0xFF18364A);
        }
        g.fill(bx + 18, by + 97, bx + bw - 18, by + 101, 0x55E4B949);
        g.fill(bx + 28, by + 95, bx + bw - 28, by + 97, 0x88F6DA80);

        LivingEntity chefEntity = ClientNpcPreviewCache.chef(cuisineId);
        Component chefName = cuisine != null
                ? Component.translatable(cuisine.chefNameKey())
                : Component.translatable("entity.piranport.port_canteen_chef");
        if (chefEntity != null) {
            renderFullChefPortrait(g, bx + 2, by + 2, bx + bw - 2, by + bh - 16, chefEntity);
        } else {
            drawCentered(g, shorten(chefName.getString(), bw - 8), bx + bw / 2, by + 48, NavalGuiTheme.TEXT_MUTED);
        }

        g.fill(bx + 1, by + bh - 15, bx + bw - 1, by + bh - 1, 0xCC0A1B2A);
        g.fill(bx + 1, by + bh - 15, bx + bw - 1, by + bh - 14, 0x883A7EA6);
        String nameplate = cuisine != null
                ? chefName.getString() + " · " + Component.translatable(cuisine.titleKey()).getString()
                : chefName.getString();
        drawCentered(g, shorten(nameplate, bw - 6), bx + bw / 2, by + bh - 11, NavalGuiTheme.TEXT_MAIN);

        int sy = by + bh + 8;
        boolean maxed = lv >= 3;
        g.drawString(font, "Lv." + lv, bx, sy, maxed ? COLOR_GOLD_WARM : COLOR_CYAN, false);
        String progTxt = maxed
                ? Component.translatable("gui.piranport.harbor_canteen.xp_max_short", xp).getString()
                : xp + "/" + CanteenMath.nextLevelThreshold(xp);
        g.drawString(font, progTxt, bx + bw - font.width(progTxt), sy, maxed ? COLOR_GOLD_WARM : NavalGuiTheme.TEXT_MUTED, false);

        int barY = sy + 12;
        g.fill(bx, barY, bx + bw, barY + 4, 0x99071622);
        float frac = maxed ? 1.0F : Mth.clamp(xp / (float) Math.max(1, CanteenMath.nextLevelThreshold(xp)), 0.0F, 1.0F);
        int fillW = frac <= 0.0F ? 0 : Math.max(2, Math.round(bw * frac));
        if (fillW > 0) {
            g.fill(bx, barY, bx + fillW, barY + 4, maxed ? COLOR_GOLD_WARM : COLOR_CYAN);
        }

        int qy = barY + 10;
        if (!canteenLoaded) {
            g.fill(bx, qy + 2, bx + 4, qy + 6, COLOR_AMBER);
            String warn = Component.translatable("gui.piranport.harbor_canteen.remote_unloaded_short").getString();
            g.drawString(font, shorten(warn, bw - 7), bx + 6, qy, COLOR_AMBER, false);
            qy += 12;
        }

        int qh = (ly + 217) - qy;
        g.fill(bx, qy, bx + bw, qy + qh, BAND_TINT);
        g.fill(bx, qy, bx + 2, qy + qh, COLOR_GOLD_WARM);
        Component greeting = (cuisine != null && !cuisine.greetingKey().isBlank())
                ? Component.translatable(cuisine.greetingKey())
                : Component.translatable("npc.piranport.canteen.greeting.default");
        int maxLines = Math.max(1, (qh - 8) / 10);
        String rawGreeting = greeting.getString();
        boolean hasCjk = rawGreeting.codePoints().anyMatch(cp -> cp >= 0x2E80);
        boolean overflow;
        if (hasCjk) {
            List<String> wrapped = wrapWithKinsoku(rawGreeting, bw - 10);
            overflow = wrapped.size() > maxLines;
            for (int i = 0; i < Math.min(maxLines, wrapped.size()); i++) {
                String line = wrapped.get(i);
                if (i == maxLines - 1 && overflow) {
                    line = shorten(line, bw - 10);
                    if (!line.endsWith("…")) line = shorten(line + "……", bw - 10);
                }
                g.drawString(font, line, bx + 6, qy + 5 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
            }
        } else {
            var wrapped = font.split(greeting, bw - 10);
            overflow = wrapped.size() > maxLines;
            for (int i = 0; i < Math.min(maxLines, wrapped.size()); i++) {
                g.drawString(font, wrapped.get(i), bx + 6, qy + 5 + i * 10, NavalGuiTheme.TEXT_MAIN, false);
            }
            if (overflow) {
                g.drawString(font, "…", bx + bw - 9, qy + 5 + (maxLines - 1) * 10, COLOR_DIM, false);
            }
        }
        if (overflow) {
            ui.tooltip(bx, qy, bw, qh, () -> hasCjk ? wrapTooltipLines(rawGreeting, 22) : List.of(greeting));
        }
    }

    private void renderFullChefPortrait(GuiGraphics g, int x1, int y1, int x2, int y2, LivingEntity entity) {
        renderEntityPortrait(g, x1, y1, x2, y2, 42, entity);
    }

    private record IngredientEntry(CanteenIngredientDefinition def, Item item, int have) {}

    private List<IngredientEntry> collectIngredients() {
        List<CanteenIngredientDefinition> all = NpcCatalog.canteenIngredients();
        List<IngredientEntry> out = new ArrayList<>(all.size());
        for (CanteenIngredientDefinition def : all) {
            Item item = BuiltInRegistries.ITEM.getOptional(def.itemId()).orElse(Items.AIR);
            if (item != Items.AIR) {
                out.add(new IngredientEntry(def, item, countPlayerItem(item)));
            }
        }
        return out;
    }

    @Override protected @Nullable Rect2i recipeArea() {
        if (showAllIngredients) return null;
        int width = font.width(Component.translatable("gui.piranport.harbor_canteen.deposit_title"));
        return new Rect2i(PANEL_X + 6, PANEL_Y + 2, width, 12);
    }

    private void renderMenuView(
            GuiGraphics g, int px, int py, int supplyPoints,
            @Nullable CanteenCuisineDefinition cuisine, int lv, int freeSlots,
            boolean canteenLoaded, boolean actionsAllowed) {
        List<IngredientEntry> all = collectIngredients();
        List<IngredientEntry> quick = new ArrayList<>(QUICK_SLOTS);
        for (IngredientEntry e : all) {
            if (e.have() > 0) {
                quick.add(e);
                if (quick.size() >= QUICK_SLOTS) break;
            }
        }
        if (quick.size() < QUICK_SLOTS) {
            for (IngredientEntry e : all) {
                if (e.have() <= 0) {
                    quick.add(e);
                    if (quick.size() >= QUICK_SLOTS) break;
                }
            }
        }

        Component depTitle = Component.translatable("gui.piranport.harbor_canteen.deposit_title");
        g.drawString(font, depTitle, px + 6, py + 4, NavalGuiTheme.TEXT_MAIN, false);
        int trophyHave = countPlayerItem(com.lex0v0.piranport.registry.ModItems.NAVAL_TROPHY.get());
        boolean canBuyPts = actionsAllowed && (isClientCreative() || trophyHave >= 1);
        int buyX = px + 10 + font.width(depTitle);
        String buyLbl = Component.translatable("gui.piranport.harbor_canteen.btn_trophy_points").getString();
        int buyW = Math.max(52, font.width(buyLbl) + 14);
        boolean buyHov = canBuyPts && ui.hovered(buyX, py + 1, buyW, 13);
        g.fillGradient(buyX, py + 1, buyX + buyW, py + 14,
                !canBuyPts ? ManufacturingGuiStyle.DISABLED_TOP : (buyHov ? 0xFF473E23 : 0xFF312A19),
                !canBuyPts ? ManufacturingGuiStyle.DISABLED_BOTTOM : (buyHov ? 0xFF2E2716 : 0xFF201B11));
        ManufacturingGuiStyle.outline(g, buyX, py + 1, buyW, 13,
                !canBuyPts ? 0xFF2B4B60 : (buyHov ? COLOR_GOLD_WARM : 0xFF8C7438));
        renderScaledItem(g, new ItemStack(com.lex0v0.piranport.registry.ModItems.NAVAL_TROPHY.get()),
                buyX + 2.0F, py + 2.5F, 0.5625F, false);
        NavalGuiTheme.drawScaledString(g, font, buyLbl, buyX + 12.5F, py + 4.3F, NavalGuiTheme.FONT_SMALL,
                canBuyPts ? COLOR_GOLD_WARM : COLOR_DIM, false);
        int maxBatch = Screen.hasShiftDown() ? NpcTransactionService.CANTEEN_TROPHY_MAX_BATCH : 1;
        int batch = isClientCreative() ? maxBatch : Math.min(maxBatch, trophyHave);
        ui.onClick(buyX, py + 1, buyW, 13, canBuyPts, true, () ->
                sendAction(ActionType.CANTEEN_BUY_POINTS_TROPHY, PortNpcActionPayload.NONE_ID, batch));
        ui.tooltip(buyX, py + 1, buyW, 13, () -> {
            if (!actionsAllowed) return canteenUnavailableTip(canteenLoaded);
            if (batch == 0) return List.of(UiAmounts.missing(UiAmounts.amount(1, ModItems.NAVAL_TROPHY.get())));
            Component gain = Component.translatable("gui.piranport.harbor_canteen.receive", batch * NpcTransactionService.CANTEEN_POINTS_PER_TROPHY);
            return isClientCreative() ? List.of(gain)
                    : List.of(UiAmounts.cost(UiAmounts.amount(batch, ModItems.NAVAL_TROPHY.get())), gain);
        });

        String allLbl = Component.translatable("gui.piranport.harbor_canteen.btn_all_ingredients", all.size()).getString();
        int linkW = font.width(allLbl) + 6;
        int linkX = px + PANEL_W - 6 - linkW;
        boolean linkHov = ui.hovered(linkX - 2, py + 2, linkW + 4, 12);
        int linkCol = linkHov ? 0xFFB8ECFF : COLOR_CYAN;
        g.drawString(font, allLbl, linkX, py + 4, linkCol, false);
        drawChevronRight(g, px + PANEL_W - 9, py + 5, linkCol);
        ui.onClick(linkX - 2, py + 2, linkW + 4, 12, true, true, () -> {
            showAllIngredients = true;
            ingredientRowScroll = 0;
        });

        int slotY = py + 17;
        for (int i = 0; i < quick.size(); i++) {
            drawIngredientSlot(g, px + 6 + i * 28, slotY, quick.get(i), canteenLoaded, actionsAllowed);
        }
        g.fill(px + 6, py + 48, px + PANEL_W - 6, py + 49, SUB_DIVIDER);

        String[] filterLabels = {
                Component.translatable("gui.piranport.harbor_canteen.filter_all").getString(),
                "Lv.1", "Lv.2", "Lv.3"
        };
        int[] filterWidths = { 30, 27, 27, 27 };
        int fx = px + 6;
        int fy = py + 52;
        for (int i = 0; i < filterLabels.length; i++) {
            int fIdx = i;
            drawSegTab(g, fx, fy, filterWidths[i], 13, filterLabels[i], tierFilter == i, () -> {
                tierFilter = fIdx;
                dishScroll = 0;
            });
            fx += filterWidths[i] + 2;
        }
        String metaRight = Component.translatable("gui.piranport.harbor_canteen.menu_meta_right").getString();
        int metaCol = COLOR_DIM;
        int maxMetaW = Math.max(24, px + PANEL_W - 6 - fx - 4);
        String metaClamped = shorten(metaRight, maxMetaW);
        g.drawString(font, metaClamped, px + PANEL_W - 6 - font.width(metaClamped), fy + 2, metaCol, false);

        // 0.6.5 6 枚功能效果自动筛选芯片（零硬编码，直读 ModDataMaps.FOOD_EFFECTS）
        DishEffectFilter[] efValues = DishEffectFilter.values();
        int[] efWidths = { 28, 46, 46, 46, 47, 47 };
        int efx = px + 6;
        int efy = py + 67;
        for (int i = 0; i < efValues.length; i++) {
            DishEffectFilter ef = efValues[i];
            ui.segTab(efx, efy, efWidths[i], 12, Component.translatable(ef.key).getString(),
                    effectFilter == ef, NavalGuiTheme.FONT_SMALL, () -> {
                        effectFilter = ef;
                        dishScroll = 0;
                    });
            efx += efWidths[i] + 2;
        }

        int listX = px + 6;
        int listY = py + 82;
        int listW = 270;
        int listH = 136;
        ManufacturingGuiStyle.frame(g, listX, listY, listW, listH);

        List<CanteenCuisineDefinition.Dish> dishes = new ArrayList<>();
        if (cuisine != null) {
            for (CanteenCuisineDefinition.Dish d : cuisine.dishes()) {
                if (tierFilter != 0 && d.tier() != tierFilter) continue;
                Item item = BuiltInRegistries.ITEM.getOptional(d.itemId()).orElse(Items.AIR);
                if (!effectFilter.matches(item)) continue;
                dishes.add(d);
            }
        }
        int maxScroll = Math.max(0, dishes.size() - VISIBLE_DISH_ROWS);
        dishScroll = Mth.clamp(dishScroll, 0, maxScroll);
        ui.onScroll(listX, listY, listW, listH,
                dy -> dishScroll = Mth.clamp(dishScroll + (dy < 0 ? 1 : -1), 0, maxScroll));

        if (dishes.isEmpty()) {
            drawCentered(g, Component.translatable("gui.piranport.harbor_canteen.empty_dishes").getString(),
                    listX + listW / 2, listY + listH / 2 - 4, COLOR_DIM);
        } else {
            int rowX = listX + 2;
            int rowW = 258;
            for (int i = 0; i < VISIBLE_DISH_ROWS; i++) {
                int idx = dishScroll + i;
                if (idx >= dishes.size()) break;
                CanteenCuisineDefinition.Dish dish = dishes.get(idx);
                Item item = BuiltInRegistries.ITEM.getOptional(dish.itemId()).orElse(Items.AIR);
                ItemStack icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, dish.count());
                int ry = listY + 2 + i * (DISH_ROW_H + 1);
                boolean unlocked = dish.tier() <= lv;
                boolean affordable = supplyPoints >= dish.costPoints();
                boolean canOrder = actionsAllowed && unlocked && affordable;
                int tCol = tierColor(dish.tier(), unlocked);

                if (unlocked && (i & 1) == 1) {
                    g.fill(rowX, ry, rowX + rowW, ry + DISH_ROW_H, 0x2A1C435E);
                }
                if (i > 0) {
                    g.fill(rowX + 3, ry - 1, rowX + rowW - 3, ry, SUB_DIVIDER);
                }
                g.fill(rowX, ry + 3, rowX + 2, ry + DISH_ROW_H - 3, tCol);

                if (!icon.isEmpty()) {
                    g.renderFakeItem(icon, rowX + 6, ry + 2);
                    if (!unlocked) {
                        fillElevated(g, rowX + 6, ry + 2, rowX + 22, ry + 18, 0x880C1E2E, 200.0F);
                    }
                    if (dish.count() > 1) {
                        drawCornerCount(g, rowX + 22, ry + 11, Integer.toString(dish.count()),
                                unlocked ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);
                    }
                    ui.customTooltip(rowX, ry, 209, DISH_ROW_H, (tg, tf, sx, sy) -> {
                        List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, icon));
                        tg.renderTooltip(tf, lines, icon.getTooltipImage(), icon, sx, sy);
                    });
                }

                String nameStr = icon.isEmpty() ? dish.itemId().getPath() : icon.getHoverName().getString();
                g.drawString(font, shorten(nameStr, 118), rowX + 27, ry + 6,
                        unlocked ? NavalGuiTheme.TEXT_MAIN : COLOR_DIM, false);
                g.drawString(font, "Lv." + dish.tier(), rowX + 148, ry + 6, tCol, false);

            int batches = Screen.hasShiftDown()
                    ? Math.clamp(supplyPoints / Math.max(1, dish.costPoints()), 1, CanteenMath.MAX_ORDER_BATCH) : 1;
            ui.button(rowX + 212, ry + 2, 42, 17, Component.translatable("gui.piranport.harbor_canteen.btn_order"),
                    canOrder, canOrder, canteenLoaded, () -> sendAction(ActionType.CANTEEN_ORDER_DISH, dish.id(), batches));
            ui.tooltip(rowX + 212, ry + 2, 42, 17, () -> {
                if (!actionsAllowed) return canteenUnavailableTip(canteenLoaded);
                if (!unlocked) return List.of(Component.translatable("message.piranport.canteen.tier_locked", dish.tier()));
                if (!affordable) return List.of(Component.translatable("message.piranport.canteen.insufficient_points", dish.costPoints() - supplyPoints));
                return List.of(Component.translatable("gui.piranport.harbor_canteen.pay", (long) dish.costPoints() * batches),
                        UiAmounts.gain((long) dish.count() * batches, item.getDescription()));
            });
            }
        }
        drawThinRail(g, listX + listW - 6, listY + 3, listH - 6, dishes.size(), VISIBLE_DISH_ROWS, dishScroll);
    }

    private void renderAllIngredientsView(
            GuiGraphics g, int px, int py, int freeSlots, boolean canteenLoaded, boolean actionsAllowed) {
        List<IngredientEntry> all = collectIngredients();
        int ownedCount = 0;
        for (IngredientEntry e : all) {
            if (e.have() > 0) ownedCount++;
        }

        Component title = Component.translatable("gui.piranport.harbor_canteen.all_ingredients_title", all.size());
        g.drawString(font, title, px + 6, py + 4, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font, Component.translatable("gui.piranport.harbor_canteen.hint_deposit_short"),
                px + 10 + font.width(title), py + 4, COLOR_DIM, false);

        String backLbl = Component.translatable("gui.piranport.harbor_canteen.btn_back_menu").getString();
        int backW = font.width(backLbl) + 6;
        int backX = px + PANEL_W - 6 - backW;
        boolean backHov = ui.hovered(backX - 2, py + 2, backW + 4, 12);
        int backCol = backHov ? 0xFFB8ECFF : COLOR_CYAN;
        drawChevronLeft(g, backX, py + 5, backCol);
        g.drawString(font, backLbl, backX + 6, py + 4, backCol, false);
        ui.onClick(backX - 2, py + 2, backW + 4, 12, true, true, () -> showAllIngredients = false);

        g.fill(px + 6, py + 17, px + PANEL_W - 6, py + 18, SUB_DIVIDER);

        String ownedLbl = Component.translatable("gui.piranport.harbor_canteen.filter_owned", ownedCount).getString();
        String[] labels = {
                Component.translatable("gui.piranport.harbor_canteen.filter_all").getString(),
                ownedLbl, "+1", "+3", "+6"
        };
        int[] widths = { 28, Math.max(32, font.width(ownedLbl) + 8), 22, 22, 22 };
        int fx = px + 6;
        int fy = py + 23;
        for (int i = 0; i < labels.length; i++) {
            int fIdx = i;
            drawSegTab(g, fx, fy, widths[i], 14, labels[i], ingredientFilter == i, () -> {
                ingredientFilter = fIdx;
                ingredientRowScroll = 0;
            });
            fx += widths[i] + 2;
        }
        String freeTxt = Component.translatable("gui.piranport.harbor_canteen.free_slots", freeSlots).getString();
        int freeCol = freeSlots == 0 ? COLOR_RED : (freeSlots <= 3 ? COLOR_AMBER : COLOR_DIM);
        g.drawString(font, freeTxt, px + PANEL_W - 6 - font.width(freeTxt), fy + 3, freeCol, false);

        List<IngredientEntry> filtered = new ArrayList<>(all.size());
        for (IngredientEntry e : all) {
            int pts = e.def().supplyPoints();
            boolean match = switch (ingredientFilter) {
                case 1 -> e.have() > 0;
                case 2 -> pts <= 1;
                case 3 -> pts >= 2 && pts <= 5;
                case 4 -> pts >= 6;
                default -> true;
            };
            if (match) filtered.add(e);
        }

        int gx = px + 6;
        int gy = py + 42;
        int gw = 270;
        int gh = 175;
        ManufacturingGuiStyle.frame(g, gx, gy, gw, gh);

        int totalRows = (filtered.size() + ING_COLS - 1) / ING_COLS;
        int maxRowScroll = Math.max(0, totalRows - ING_VISIBLE_ROWS);
        ingredientRowScroll = Mth.clamp(ingredientRowScroll, 0, maxRowScroll);
        ui.onScroll(gx, gy, gw, gh,
                dy -> ingredientRowScroll = Mth.clamp(ingredientRowScroll + (dy < 0 ? 1 : -1), 0, maxRowScroll));

        if (filtered.isEmpty()) {
            drawCentered(g, Component.translatable("gui.piranport.harbor_canteen.empty_ingredients").getString(),
                    gx + gw / 2, gy + gh / 2 - 4, COLOR_DIM);
        } else {
            int startIdx = ingredientRowScroll * ING_COLS;
            int endIdx = Math.min(filtered.size(), startIdx + ING_COLS * ING_VISIBLE_ROWS);
            for (int i = startIdx; i < endIdx; i++) {
                int rel = i - startIdx;
                int col = rel % ING_COLS;
                int row = rel / ING_COLS;
                drawIngredientSlot(g, gx + 8 + col * 28, gy + 10 + row * 40, filtered.get(i), canteenLoaded, actionsAllowed);
            }
        }
        drawThinRail(g, gx + gw - 6, gy + 4, gh - 8, totalRows, ING_VISIBLE_ROWS, ingredientRowScroll);
    }

    private List<Component> canteenUnavailableTip(boolean loaded) {
        return List.of(loaded ? Component.translatable("gui.piranport.ui.wait", NpcNetworking.liveClientCooldownSeconds())
                : Component.translatable("gui.piranport.harbor_canteen.unloaded"));
    }

    private void drawIngredientSlot(
            GuiGraphics g, int sx, int sy, IngredientEntry entry, boolean canteenLoaded, boolean actionsAllowed) {
        boolean hasItem = entry.have() > 0;
        boolean clickable = actionsAllowed && hasItem;
        boolean hovered = clickable && ui.hovered(sx, sy, 18, 18);
        ManufacturingGuiStyle.slot(g, sx, sy);
        if (hovered) {
            ManufacturingGuiStyle.outline(g, sx, sy, 18, 18, NavalGuiTheme.ACCENT_CYAN);
        }
        g.renderFakeItem(new ItemStack(entry.item()), sx + 1, sy + 1);
        if (!hasItem || !canteenLoaded) {
            fillElevated(g, sx + 1, sy + 1, sx + 17, sy + 17, 0x990D2030, 200.0F);
        }
        if (hasItem) {
            drawCornerCount(g, sx + 17, sy + 11, formatCompactCount(entry.have()),
                    canteenLoaded ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);
        }
        int pts = entry.def().supplyPoints();
        int pCol = (!hasItem || !canteenLoaded) ? COLOR_MUTED_PTS
                : (pts >= 6 ? COLOR_GOLD_WARM : (pts >= 3 ? COLOR_GREEN : NavalGuiTheme.TEXT_MUTED));
        drawMiniCentered(g, "+" + pts, sx + 9, sy + 20, pCol);

        int amount = Screen.hasShiftDown() ? Math.min(CanteenMath.MAX_DEPOSIT_BATCH, entry.have()) : 1;
        ui.onClick(sx, sy, 18, 18, clickable, true, () ->
                sendAction(ActionType.CANTEEN_DEPOSIT_INGREDIENT, entry.def().itemId(), amount));
        ui.tooltip(sx, sy, 18, 26, () -> {
            if (!actionsAllowed) return canteenUnavailableTip(canteenLoaded);
            if (!hasItem) return List.of(Component.translatable("gui.piranport.harbor_canteen.empty", entry.item().getDescription()));
            List<Component> lines = new ArrayList<>(3);
            lines.add(Component.translatable("gui.piranport.harbor_canteen.input", amount, entry.item().getDescription()));
            lines.add(Component.translatable("gui.piranport.harbor_canteen.receive", (long) pts * amount).withStyle(ChatFormatting.GOLD));
            Item remainder = entry.item().getCraftingRemainingItem();
            if (remainder != null && remainder != Items.AIR) {
                lines.add(Component.translatable("gui.piranport.harbor_canteen.tooltip_ingredient_remainder", amount, remainder.getDescription()));
            }
            return lines;
        });
    }

    private void drawSegTab(GuiGraphics g, int x, int y, int w, int h, String label, boolean active, Runnable onClick) {
        ui.segTab(x, y, w, h, label, active, NavalGuiTheme.FONT_BODY, onClick);
    }

    private void drawCornerCount(GuiGraphics g, int rightX, int topY, String text, int color) {
        NavalGuiTheme.drawCornerBadge(g, font, rightX, topY, text, color);
    }

    private void drawMiniCentered(GuiGraphics g, String text, int cx, int y, int color) {
        NavalGuiTheme.drawScaledCentered(g, font, text, cx, y, NavalGuiTheme.FONT_SMALL, color, false);
    }

    private static void fillElevated(GuiGraphics g, int x1, int y1, int x2, int y2, int color, float z) {
        NavalGuiTheme.fillElevated(g, x1, y1, x2, y2, color, z);
    }

    private static void drawChevronRight(GuiGraphics g, int x, int y, int color) {
        NavalGuiTheme.drawChevronRight(g, x, y, color);
    }

    private static void drawChevronLeft(GuiGraphics g, int x, int y, int color) {
        NavalGuiTheme.drawChevronLeft(g, x, y, color);
    }

    private void drawThinRail(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        scrollRail.sync(x, y, h, visible, total);
        scrollRail.render(g, rawMouseX() / screenScale(), rawMouseY() / screenScale(), scroll);
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        int cur = showAllIngredients ? ingredientRowScroll : dishScroll;
        int next = scrollRail.mouseClicked(smx, smy, button, cur);
        if (next >= 0) {
            if (showAllIngredients) ingredientRowScroll = next; else dishScroll = next;
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseDragged(double smx, double smy, int button, double dx, double dy) {
        int next = scrollRail.mouseDragged(smy, button);
        if (next >= 0) {
            if (showAllIngredients) ingredientRowScroll = next; else dishScroll = next;
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleHarborMouseReleased(double smx, double smy, int button) {
        return scrollRail.mouseReleased(button);
    }

    private static int tierColor(int tier, boolean unlocked) {
        if (!unlocked) return COLOR_LOCKED;
        return tier == 3 ? COLOR_GOLD_WARM : (tier == 2 ? COLOR_CYAN : COLOR_GREEN);
    }

    private static String formatCompactCount(int count) {
        if (count < 1000) return Integer.toString(count);
        return (count / 1000) + "k";
    }

    private List<String> wrapWithKinsoku(String raw, int maxW) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < raw.length(); ) {
            int cp = raw.codePointAt(i);
            int charLen = Character.charCount(cp);
            String ch = raw.substring(i, i + charLen);
            i += charLen;
            if ("\n".equals(ch)) {
                lines.add(cur.toString());
                cur.setLength(0);
                continue;
            }
            if (cur.isEmpty() || font.width(cur + ch) <= maxW) {
                cur.append(ch);
            } else if (NO_LINE_START.contains(ch) && cur.codePointCount(0, cur.length()) >= 2) {
                int lastStart = cur.offsetByCodePoints(cur.length(), -1);
                String tail = cur.substring(lastStart);
                lines.add(cur.substring(0, lastStart));
                cur.setLength(0);
                cur.append(tail).append(ch);
            } else {
                lines.add(cur.toString());
                cur.setLength(0);
                cur.append(ch);
            }
        }
        if (!cur.isEmpty()) {
            lines.add(cur.toString());
        }
        return lines;
    }

    private static List<Component> wrapTooltipLines(String raw, int codePointsPerLine) {
        return NavalGuiTheme.wrapTooltipLines(raw, ChatFormatting.WHITE);
    }

    private void drawCentered(GuiGraphics g, String text, int cx, int y, int color) {
        NavalGuiTheme.drawCentered(g, font, text, cx, y, color);
    }

    private String shorten(String text, int maxW) {
        return NavalGuiTheme.shorten(font, text, maxW);
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        if (lastTabCount <= 0) return false;
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, TAB_X, TAB_Y, lastTabCount, TAB_W, TAB_H, TAB_STRIDE);
    }
}
