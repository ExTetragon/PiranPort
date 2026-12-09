package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.StarterShipPackMenu;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// 进服初始舰礼包四选一海军蓝窗口（288×176，高精底纹 + 船坞网格预览卡片 + 预装配置说明框）。
public final class StarterShipPackScreen extends AbstractContainerScreen<StarterShipPackMenu> {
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
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        ui.begin(g, font, style, mouseX, mouseY);

        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, Component.translatable("gui.piranport.starter_pack.title"));
        ui.button(x + imageWidth - 18, y + 3, 14, 14, Component.literal("×"), true, false, this::onClose);
        GuideHelpButtonSupport.drawHelpButton(ui, font, x + imageWidth - 36, y + 3, GuideChapterId.GETTING_STARTED);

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

            ui.row(cx, cardY, cardW, cardH, opt.enabled(), selected && opt.enabled(), true, true,
                    () -> selectedOptionId = opt.optionId());
            int px = cx + 5, py = cardY + 4, pw = cardW - 10, ph = 48;
            NavalGuiTheme.drawPreviewPanel(g, style, px, py, pw, ph);

            LivingEntity previewEntity = opt.enabled()
                    && (NpcCatalog.hasCuteShipModel(opt.shipId()) || ShipgirlSkinResolver.resolveShipSkin(opt.shipId()) != null)
                    ? ClientNpcPreviewCache.shipPreview(opt.shipId()) : null;
            if (previewEntity != null) {
                InventoryScreen.renderEntityInInventoryFollowsMouse(
                        g, px + 1, py + 1, px + pw - 1, py + ph - 1, 20, 0.0625F, mouseX, mouseY, previewEntity);
            } else {
                ItemStack icon = ShipDefinitions.byId(opt.shipId()) != null
                        ? RiggingCoreRules.create(opt.shipId()) : new ItemStack(ModItems.RIGGING_CORE.get());
                g.renderItem(icon, cx + (cardW - 16) / 2, py + (ph - 16) / 2);
            }

            String nameStr = font.plainSubstrByWidth(Component.translatable(opt.displayNameKey()).getString(), cardW - 6);
            g.drawString(font, nameStr, cx + (cardW - font.width(nameStr)) / 2, cardY + 56,
                    opt.enabled() ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            Component status = Component.translatable(opt.enabled()
                    ? "gui.piranport.starter_pack.ready" : "gui.piranport.starter_pack.soon");
            String stStr = font.plainSubstrByWidth(status.getString(), cardW - 6);
            g.drawString(font, stStr, cx + (cardW - font.width(stStr)) / 2, cardY + 72,
                    opt.enabled() ? NavalGuiTheme.ACCENT_CYAN : 0xFF6F879A, false);
        }

        NavalGuiTheme.drawPanel(g, style, x + 8, y + 122, imageWidth - 16, 22);
        Component footer = activeOpt != null && !activeOpt.descKey().isBlank()
                ? Component.translatable(activeOpt.descKey())
                : Component.translatable("tooltip.piranport.starter_ship_pack.contents");
        g.drawString(font, font.plainSubstrByWidth(footer.getString(), imageWidth - 26),
                x + 13, y + 129, NavalGuiTheme.TEXT_MAIN, false);

        boolean canConfirm = activeOpt != null && activeOpt.enabled();
        String confirmId = activeOpt != null ? activeOpt.optionId() : null;
        int btnW = 104;
        ui.button(x + (imageWidth - btnW) / 2, y + 150, btnW, 18,
                Component.translatable("gui.piranport.starter_pack.confirm"), canConfirm, canConfirm, false,
                () -> NpcNetworking.sendStarterPackSelect(menu.hand(), confirmId));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        ui.renderTooltips(g, font, mouseX, mouseY, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return ui.click(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}
}
