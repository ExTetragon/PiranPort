package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.TargetBeaconMenu;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

// 演习靶场信标海军蓝配置界面：复用模块化底板、斜切标题带、统一按钮与小窗等比缩放。
public final class TargetBeaconScreen extends ScaledContainerScreen<TargetBeaconMenu> {
    private static final int PANEL_W = 248;
    private static final int PANEL_H = 178;

    private final UiFrame ui = new UiFrame().withClickSound();

    public TargetBeaconScreen(TargetBeaconMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
    }

    @Override
    protected void init() {
        initScale(PANEL_W, PANEL_H);
        super.init();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
        ui.begin(g, font, style, mouseX, mouseY);

        NavalGuiTheme.drawWindow(g, style, x, y, PANEL_W, PANEL_H);
        String clampedTitle = NavalGuiTheme.shorten(font, title.getString(), PANEL_W - 30);
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, PANEL_W, 68, Component.literal(clampedTitle));

        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.domain"),
                x + 14, y + 29, NavalGuiTheme.TEXT_MUTED, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.motion"),
                x + 14, y + 63, NavalGuiTheme.TEXT_MUTED, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.armor"),
                x + 14, y + 97, NavalGuiTheme.TEXT_MUTED, false);

        g.fill(x + 14, y + 129, x + PANEL_W - 14, y + 130, NavalGuiTheme.SUB_DIVIDER);
        String statsText = Component.translatable(
                "gui.piranport.target_beacon.stats_line",
                menu.windowHits(),
                String.format(Locale.ROOT, "%.1f", menu.windowDamage()),
                String.format(Locale.ROOT, "%.1f", menu.windowDps())).getString();
        String shortStats = NavalGuiTheme.shorten(font, statsText, PANEL_W - 28);
        g.drawString(font, shortStats, x + 14, y + 134, NavalGuiTheme.CYAN, false);
        if (!shortStats.equals(statsText)) {
            ui.tooltip(x + 14, y + 133, PANEL_W - 28, 10, () -> java.util.List.of(Component.literal(statsText)));
        }

        int x0 = x + 14;
        TargetBeaconConfig.Domain d = menu.domain();
        TargetBeaconConfig.ArmorTier a = menu.armorTier();
        boolean cruising = menu.isCruising();
        boolean active = menu.isActive();

        drawBeaconBtn(0, x0, y + 40, 70, "gui.piranport.target_beacon.domain.surface", d == TargetBeaconConfig.Domain.SURFACE);
        drawBeaconBtn(1, x0 + 75, y + 40, 70, "gui.piranport.target_beacon.domain.submerged", d == TargetBeaconConfig.Domain.SUBMERGED);
        drawBeaconBtn(2, x0 + 150, y + 40, 70, "gui.piranport.target_beacon.domain.aerial", d == TargetBeaconConfig.Domain.AERIAL);

        drawBeaconBtn(3, x0, y + 74, 220,
                cruising ? "gui.piranport.target_beacon.motion.cruise"
                        : d == TargetBeaconConfig.Domain.AERIAL ? "gui.piranport.target_beacon.motion.hover"
                        : "gui.piranport.target_beacon.motion.static", cruising);

        drawBeaconBtn(4, x0, y + 108, 70, "gui.piranport.target_beacon.armor.none", a == TargetBeaconConfig.ArmorTier.NONE);
        drawBeaconBtn(5, x0 + 75, y + 108, 70, "gui.piranport.target_beacon.armor.light", a == TargetBeaconConfig.ArmorTier.LIGHT);
        drawBeaconBtn(6, x0 + 150, y + 108, 70, "gui.piranport.target_beacon.armor.heavy", a == TargetBeaconConfig.ArmorTier.HEAVY);

        drawBeaconBtn(7, x0, y + 148, 70,
                active ? "gui.piranport.target_beacon.action.active" : "gui.piranport.target_beacon.action.paused", active);
        drawBeaconBtn(8, x0 + 75, y + 148, 70, "gui.piranport.target_beacon.action.respawn", false);
        drawBeaconBtn(9, x0 + 150, y + 148, 70, "gui.piranport.target_beacon.action.clear_stats", false);
    }

    private void drawBeaconBtn(int id, int bx, int by, int bw, String key, boolean active) {
        ui.button(bx, by, bw, 18, Component.translatable(key), true, active, () -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }
        });
        switch (id) {
            case 1, 2 -> ui.tooltip(bx, by, bw, 18, () -> List.of(Component.translatable(key + ".tooltip",
                    (int) (id == 1 ? TargetBeaconConfig.SUBMERGED_DEPTH : TargetBeaconConfig.AERIAL_ALTITUDE))));
            case 4, 5, 6 -> ui.tooltip(bx, by, bw, 18, () -> {
                var tier = TargetBeaconConfig.ArmorTier.fromOrdinal(id - 4);
                return List.of(Component.translatable("gui.piranport.target_beacon.armor.tooltip",
                        (int) tier.armor(), (int) tier.toughness()));
            });
            case 7, 8, 9 -> ui.tooltip(bx, by, bw, 18, () -> List.of(Component.translatable(key + ".tooltip")));
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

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
}
