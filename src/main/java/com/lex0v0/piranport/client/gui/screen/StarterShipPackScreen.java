package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.StarterShipPackMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// 进服初始舰礼包四选一海军蓝窗口（288×176，高精底纹 + 船坞网格预览卡片 + 预装配置说明框）。
public final class StarterShipPackScreen extends ScaledContainerScreen<StarterShipPackMenu> {
    public static final int GUI_WIDTH = 288;
    public static final int GUI_HEIGHT = 176;

    private final UiFrame ui = new UiFrame().withClickSound();
    private String selectedOptionId = "glowworm";

    public StarterShipPackScreen(StarterShipPackMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = GUI_WIDTH;
        this.imageHeight = GUI_HEIGHT;
    }

    @Override
    protected void init() {
        initScale(GUI_WIDTH, GUI_HEIGHT);
        super.init();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        ui.begin(g, font, style, mouseX, mouseY);

        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, Component.translatable("gui.piranport.starter_pack.title"));
        GuideHelpButtonSupport.drawHelpButton(ui,
                x + imageWidth - GuideHelpButtonSupport.OFFSET_RIGHT,
                y + GuideHelpButtonSupport.OFFSET_Y,
                GuideHelpButtonSupport.Target.STARTER);

        List<StarterPackDefinition.Option> options = NpcCatalog.defaultStarterPack()
                .map(StarterPackDefinition::options)
                .orElse(List.of());

        int cardW = 63, cardH = 88, gap = 6;
        int shown = Math.min(4, options.size());
        int totalW = shown * cardW + Math.max(0, shown - 1) * gap;
        int startX = x + (imageWidth - totalW) / 2;
        int cardY = y + 28;

        StarterPackDefinition.Option activeOpt = null;
        for (int i = 0; i < shown; i++) {
            StarterPackDefinition.Option opt = options.get(i);
            int cx = startX + i * (cardW + gap);
            boolean selected = opt.optionId().equals(selectedOptionId);
            if (selected) activeOpt = opt;

            boolean available = opt.enabled() && ShipDefinitions.byId(opt.shipId()) != null;
            ui.row(cx, cardY, cardW, cardH, available, selected && available, available, true,
                    () -> selectedOptionId = opt.optionId());
            int px = cx + 5, py = cardY + 4, pw = cardW - 10, ph = 48;
            NavalGuiTheme.drawPreviewPanel(g, style, px, py, pw, ph);

            LivingEntity previewEntity = opt.enabled()
                    && (NpcCatalog.hasCuteShipModel(opt.shipId()) || ShipgirlSkinResolver.resolveShipSkin(opt.shipId()) != null)
                    ? ClientNpcPreviewCache.shipPreview(opt.shipId()) : null;
            if (previewEntity != null) {
                EntityPortrait.render(g, px + 1, py + 1, px + pw - 1, py + ph - 1, 20,
                        previewEntity, screenScale(), rawMouseX(), rawMouseY(), false);
            } else {
                ItemStack icon = ShipDefinitions.byId(opt.shipId()) != null
                        ? RiggingCoreRules.create(opt.shipId()) : new ItemStack(ModItems.RIGGING_CORE.get());
                try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                    g.renderItem(icon, cx + (cardW - 16) / 2, py + (ph - 16) / 2);
                }
            }

            Component fullName = Component.translatable(opt.displayNameKey());
            String nameStr = NavalGuiTheme.shorten(font, fullName.getString(), cardW - 6);
            g.drawString(font, nameStr, cx + (cardW - font.width(nameStr)) / 2, cardY + 56,
                    available ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
            if (!available) {
                Component status = Component.translatable("gui.piranport.starter_pack.soon");
                String shortened = NavalGuiTheme.shorten(font, status.getString(), cardW - 6);
                g.drawString(font, shortened, cx + (cardW - font.width(shortened)) / 2, cardY + 72,
                        NavalGuiTheme.TEXT_DISABLED, false);
                ui.tooltip(cx, cardY, cardW, cardH, () -> List.of(fullName, status));
            } else if (!nameStr.equals(fullName.getString())) {
                ui.tooltip(cx, cardY, cardW, cardH, () -> List.of(fullName));
            }
        }

        // 无边框半透明说明条 + 左侧 2px 亮青强调条，避免静态文本套闭合凹框。
        g.fill(x + 8, y + 122, x + imageWidth - 8, y + 144, NavalGuiTheme.BAND_TINT);
        g.fill(x + 8, y + 122, x + 10, y + 144, NavalGuiTheme.ACCENT_CYAN);
        StarterPackDefinition.Option selected = activeOpt;
        var ship = selected == null ? null : ShipDefinitions.byId(selected.shipId());
        boolean canConfirm = ship != null && selected.enabled();
        int btnW = 104;
        int btnX = x + (imageWidth - btnW) / 2;
        ui.button(btnX, y + 150, btnW, 18,
                Component.translatable("gui.piranport.starter_pack.confirm"), canConfirm, canConfirm, false,
                () -> NpcNetworking.sendStarterPackSelect(menu.hand(), selected.optionId()));
        if (!canConfirm) {
            ui.tooltip(btnX, y + 150, btnW, 18, () -> List.of(Component.translatable("gui.piranport.starter_pack.unavailable")));
            return;
        }
        List<Component> contents = new ArrayList<>();
        contents.add(Component.translatable("gui.piranport.starter_pack.claim",
                Component.translatable(selected.displayNameKey())));
        List<String> weapons = new ArrayList<>();
        for (var weapon : selected.weapons()) {
            EquipmentDefinitions.find(weapon.equipmentModelId()).ifPresent(def -> weapons.add(Component.translatable(
                    def.id().getPath().equals("triple_533mm_torp")
                            ? "gui.piranport.starter_pack.torpedo" : def.translationKey()).getString()));
        }
        String detail = String.join(" · ", weapons);
        if (!detail.isEmpty()) contents.add(Component.literal(detail));
        List<String> supplies = new ArrayList<>();
        int fuel = selected.fuelAmount(ship.size().fuel());
        if (fuel > 0) supplies.add(Component.translatable("gui.piranport.starter_pack.fuel",
                String.format(Locale.ROOT, "%,d", fuel)).getString());
        appendSupplies(supplies, selected.ammoItems());
        appendSupplies(supplies, selected.equipmentItems());
        String supplyLine = String.join(" · ", supplies);
        if (!supplyLine.isEmpty()) contents.add(Component.literal(supplyLine));
        String first = weapons.isEmpty() ? "" : selected.descKey().isBlank()
                ? Component.translatable("tooltip.piranport.starter_ship_pack.contents", detail).getString()
                : Component.translatable(selected.descKey()).getString();
        drawContents(g, x, y + 125, first);
        drawContents(g, x, y + 135, supplyLine);
        if (contents.size() > 1) ui.tooltip(x + 8, y + 122, imageWidth - 16, 22, () -> contents.subList(1, contents.size()));
        ui.tooltip(btnX, y + 150, btnW, 18, () -> contents);
    }

    private void drawContents(GuiGraphics g, int x, int y, String line) {
        if (line.isEmpty()) return;
        int width = imageWidth - 26;
        float scale = Math.min(1.0F, Math.max(NavalGuiTheme.FONT_SMALL, (float) width / font.width(line)));
        NavalGuiTheme.drawScaledString(g, font, NavalGuiTheme.shorten(font, line, (int) (width / scale)),
                x + 14, y, scale, NavalGuiTheme.TEXT_MAIN, false);
    }

    private static void appendSupplies(List<String> lines, List<StarterPackDefinition.ItemEntry> entries) {
        for (var entry : entries) {
            var equipment = EquipmentDefinitions.find(entry.itemId());
            if (equipment.isPresent()) {
                lines.add("1 " + Component.translatable(equipment.get().translationKey()).getString());
                continue;
            }
            BuiltInRegistries.ITEM.getOptional(entry.itemId()).ifPresent(item -> {
                String key = item == ModItems.QUICK_REPAIR.get() ? "equipment_category.piranport.quick_repair"
                        : item == ModItems.STRAIGHT_RUNNING_TORPEDO.get()
                        ? "gui.piranport.starter_pack.straight" : item.getDescriptionId();
                lines.add(entry.count() + " " + Component.translatable(key).getString());
            });
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        renderScaled(g, mouseX, mouseY, partialTick, () -> ui.renderTooltips(g, font, smx, smy, mouseX, mouseY));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        return ui.click(smx, smy, button) || superMouseClickedScaled(smx, smy, button);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}
}
