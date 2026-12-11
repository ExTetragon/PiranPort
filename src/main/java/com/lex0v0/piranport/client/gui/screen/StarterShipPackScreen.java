package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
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
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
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
        GuideHelpButtonSupport.drawHelpButton(ui, font,
                x + imageWidth - GuideHelpButtonSupport.OFFSET_RIGHT,
                y + GuideHelpButtonSupport.OFFSET_Y,
                GuideChapterId.GETTING_STARTED);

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

            ui.row(cx, cardY, cardW, cardH, opt.enabled(), selected && opt.enabled(), opt.enabled(), true,
                    () -> selectedOptionId = opt.optionId());
            int px = cx + 5, py = cardY + 4, pw = cardW - 10, ph = 48;
            NavalGuiTheme.drawPreviewPanel(g, style, px, py, pw, ph);

            LivingEntity previewEntity = opt.enabled()
                    && (NpcCatalog.hasCuteShipModel(opt.shipId()) || ShipgirlSkinResolver.resolveShipSkin(opt.shipId()) != null)
                    ? ClientNpcPreviewCache.shipPreview(opt.shipId()) : null;
            if (previewEntity != null) {
                float sc = screenScale();
                int sx1 = Math.round((px + 1) * sc);
                int sy1 = Math.round((py + 1) * sc);
                int sx2 = Math.round((px + pw - 1) * sc);
                int sy2 = Math.round((py + ph - 1) * sc);
                int size = Math.max(10, Math.round(20 * sc));
                g.pose().pushPose();
                try {
                    if (sc < 1.0F) g.pose().scale(1.0F / sc, 1.0F / sc, 1.0F);
                    InventoryScreen.renderEntityInInventoryFollowsMouse(
                            g, sx1, sy1, sx2, sy2, size, 0.05F, rawMouseX(), rawMouseY(), previewEntity);
                } finally {
                    g.pose().popPose();
                }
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
                    opt.enabled() ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);

            Component status = Component.translatable(opt.enabled()
                    ? "gui.piranport.starter_pack.ready" : "gui.piranport.starter_pack.soon");
            String stStr = NavalGuiTheme.shorten(font, status.getString(), cardW - 6);
            g.drawString(font, stStr, cx + (cardW - font.width(stStr)) / 2, cardY + 72,
                    opt.enabled() ? NavalGuiTheme.ACCENT_CYAN : NavalGuiTheme.TEXT_DISABLED, false);
            if (!nameStr.equals(fullName.getString()) || !stStr.equals(status.getString())) {
                ui.tooltip(cx, cardY, cardW, cardH, () -> List.of(fullName, status));
            }
        }

        // 无边框半透明说明条 + 左侧 2px 亮青强调条，避免静态文本套闭合凹框。
        g.fill(x + 8, y + 122, x + imageWidth - 8, y + 144, NavalGuiTheme.BAND_TINT);
        g.fill(x + 8, y + 122, x + 10, y + 144, NavalGuiTheme.ACCENT_CYAN);
        Component footer = activeOpt != null && !activeOpt.descKey().isBlank()
                ? Component.translatable(activeOpt.descKey())
                : Component.translatable("tooltip.piranport.starter_ship_pack.contents");
        String shortFooter = NavalGuiTheme.shorten(font, footer.getString(), imageWidth - 26);
        g.drawString(font, shortFooter, x + 14, y + 129, NavalGuiTheme.TEXT_MAIN, false);
        if (!shortFooter.equals(footer.getString())) {
            ui.tooltip(x + 8, y + 122, imageWidth - 16, 22, () -> List.of(footer));
        }

        boolean canConfirm = activeOpt != null && activeOpt.enabled();
        String confirmId = activeOpt != null ? activeOpt.optionId() : null;
        int btnW = 104;
        ui.button(x + (imageWidth - btnW) / 2, y + 150, btnW, 18,
                Component.translatable("gui.piranport.starter_pack.confirm"), canConfirm, canConfirm, false,
                () -> NpcNetworking.sendStarterPackSelect(menu.hand(), confirmId));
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

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}
}
