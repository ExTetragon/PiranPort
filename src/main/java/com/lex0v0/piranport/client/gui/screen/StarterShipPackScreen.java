package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.StarterShipPackMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// 进服初始舰礼包四选一海军蓝窗口（288×176，高精底纹 + 船坞网格预览卡片 + 预装配置说明框）。
public final class StarterShipPackScreen extends AbstractContainerScreen<StarterShipPackMenu> {
    public static final int GUI_WIDTH = 288;
    public static final int GUI_HEIGHT = 176;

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

        // 1. 高精 9-slice 窗口背景 + 开发工厂风格蓝色斜切标题带
        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, Component.translatable("gui.piranport.starter_pack.title"));

        boolean closeHover = inRect(mouseX, mouseY, x + imageWidth - 18, y + 3, 14, 14);
        NavalGuiTheme.drawButton(g, font, style, x + imageWidth - 18, y + 3, 14, 14,
                Component.literal("×"), closeHover, true, false);

        List<StarterPackDefinition.Option> options = NpcCatalog.defaultStarterPack()
                .map(StarterPackDefinition::options)
                .orElse(List.of());

        // 2. 四选一初始舰凹框与战术网格图标槽
        int cardW = 63;
        int cardH = 88;
        int gap = 6;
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
            boolean hovered = inRect(mouseX, mouseY, cx, cardY, cardW, cardH);

            NavalGuiTheme.drawListRow(g, style, cx, cardY, cardW, cardH, opt.enabled(), selected && opt.enabled(), hovered);
            // 卡片上部内嵌船坞风格战术网格小预览框：已开放且有皮肤的初始舰渲染 3D 舰娘，未开放槽位维持核心图标。
            int px = cx + 5;
            int py = cardY + 4;
            int pw = cardW - 10;
            int ph = 48;
            NavalGuiTheme.drawPreviewPanel(g, style, px, py, pw, ph);

            LivingEntity previewEntity = opt.enabled()
                    && (NpcCatalog.hasCuteShipModel(opt.shipId()) || ShipgirlSkinResolver.resolveShipSkin(opt.shipId()) != null)
                    ? ClientNpcPreviewCache.shipPreview(opt.shipId())
                    : null;
            if (previewEntity != null) {
                InventoryScreen.renderEntityInInventoryFollowsMouse(
                        g, px + 1, py + 1, px + pw - 1, py + ph - 1, 20, 0.0625F, mouseX, mouseY, previewEntity);
            } else {
                ItemStack icon = ShipDefinitions.byId(opt.shipId()) != null
                        ? RiggingCoreRules.create(opt.shipId())
                        : new ItemStack(ModItems.RIGGING_CORE.get());
                g.renderItem(icon, cx + (cardW - 16) / 2, py + (ph - 16) / 2);
            }

            Component name = Component.translatable(opt.displayNameKey());
            String nameStr = font.plainSubstrByWidth(name.getString(), cardW - 6);
            g.drawString(font, nameStr, cx + (cardW - font.width(nameStr)) / 2, cardY + 56,
                    opt.enabled() ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            Component status = opt.enabled()
                    ? Component.translatable("gui.piranport.starter_pack.ready")
                    : Component.translatable("gui.piranport.starter_pack.soon");
            String stStr = font.plainSubstrByWidth(status.getString(), cardW - 6);
            g.drawString(font, stStr, cx + (cardW - font.width(stStr)) / 2, cardY + 72,
                    opt.enabled() ? NavalGuiTheme.ACCENT_CYAN : 0xFF6F879A, false);
        }

        // 3. 底部说明凹框 + 确认按钮
        NavalGuiTheme.drawPanel(g, style, x + 8, y + 122, imageWidth - 16, 22);
        Component footer = activeOpt != null && !activeOpt.descKey().isBlank()
                ? Component.translatable(activeOpt.descKey())
                : Component.translatable("tooltip.piranport.starter_ship_pack.contents");
        g.drawString(font, font.plainSubstrByWidth(footer.getString(), imageWidth - 26),
                x + 13, y + 129, NavalGuiTheme.TEXT_MAIN, false);

        boolean canConfirm = activeOpt != null && activeOpt.enabled();
        int btnW = 104;
        int btnX = x + (imageWidth - btnW) / 2;
        int btnY = y + 150;
        boolean btnHover = inRect(mouseX, mouseY, btnX, btnY, btnW, 18);
        NavalGuiTheme.drawButton(g, font, style, btnX, btnY, btnW, 18,
                Component.translatable("gui.piranport.starter_pack.confirm"), btnHover, canConfirm, canConfirm);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = leftPos;
            int y = topPos;
            if (inRect(mouseX, mouseY, x + imageWidth - 18, y + 3, 14, 14)) {
                playClick();
                onClose();
                return true;
            }
            List<StarterPackDefinition.Option> options = NpcCatalog.defaultStarterPack()
                    .map(StarterPackDefinition::options)
                    .orElse(List.of());
            int cardW = 63;
            int cardH = 88;
            int gap = 6;
            int shown = Math.min(4, options.size());
            int totalW = shown * cardW + Math.max(0, shown - 1) * gap;
            int startX = x + (imageWidth - totalW) / 2;
            int cardY = y + 28;
            StarterPackDefinition.Option activeOpt = null;
            for (int i = 0; i < shown; i++) {
                StarterPackDefinition.Option opt = options.get(i);
                if (opt.optionId().equals(selectedOptionId)) activeOpt = opt;
                int cx = startX + i * (cardW + gap);
                if (inRect(mouseX, mouseY, cx, cardY, cardW, cardH)) {
                    selectedOptionId = opt.optionId();
                    playClick();
                    return true;
                }
            }
            int btnW = 104;
            int btnX = x + (imageWidth - btnW) / 2;
            int btnY = y + 150;
            if (activeOpt != null && activeOpt.enabled() && inRect(mouseX, mouseY, btnX, btnY, btnW, 18)) {
                playClick();
                NpcNetworking.sendStarterPackSelect(menu.hand(), activeOpt.optionId());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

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
