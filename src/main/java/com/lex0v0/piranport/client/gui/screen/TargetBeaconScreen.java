package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.TargetBeaconMenu;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

// 演习靶场信标极简海军蓝配置界面：支持域别（海/潜/空）、机动（静止/巡航）、护甲档位、启停重刷与 30s 实时统计查看。
public final class TargetBeaconScreen extends AbstractContainerScreen<TargetBeaconMenu> {
    private static final int PANEL_W = 248;
    private static final int PANEL_H = 178;

    private static final int COL_BG_TOP = 0xF00B1C32;
    private static final int COL_BG_BOTTOM = 0xF0071222;
    private static final int COL_BORDER = 0xFF3976A8;
    private static final int COL_HEADER = 0xFF13335A;
    private static final int COL_BTN_IDLE = 0xFF122742;
    private static final int COL_BTN_HOVER = 0xFF1C3B61;
    private static final int COL_BTN_ACTIVE = 0xFF1F5D88;
    private static final int COL_BTN_ACTIVE_BORDER = 0xFF5FE2FF;
    private static final int COL_BTN_BORDER = 0xFF2B527A;
    private static final int COL_TEXT_MAIN = 0xFFEAF6FF;
    private static final int COL_TEXT_DIM = 0xFF91B3D1;

    private final UiFrame ui = new UiFrame().withClickSound();

    public TargetBeaconScreen(TargetBeaconMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);

        g.fillGradient(x, y, x + PANEL_W, y + PANEL_H, COL_BG_TOP, COL_BG_BOTTOM);
        g.fill(x, y, x + PANEL_W, y + 22, COL_HEADER);
        g.fill(x, y + 22, x + PANEL_W, y + 23, COL_BTN_ACTIVE_BORDER);
        NavalGuiTheme.drawOutline(g, x, y, PANEL_W, PANEL_H, COL_BORDER);

        g.drawString(font, title, x + 10, y + 7, COL_TEXT_MAIN, false);
        GuideHelpButtonSupport.drawHelpButton(ui, font, x + PANEL_W - 18, y + 4, GuideChapterId.OCEAN_EXPLORATION);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.domain"), x + 14, y + 29, COL_TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.motion"), x + 14, y + 63, COL_TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.armor"), x + 14, y + 97, COL_TEXT_DIM, false);

        String statsText = Component.translatable(
                "gui.piranport.target_beacon.stats_line",
                menu.windowHits(),
                String.format(Locale.ROOT, "%.1f", menu.windowDamage()),
                String.format(Locale.ROOT, "%.1f", menu.windowDps())).getString();
        g.drawString(font, statsText, x + 14, y + 132, 0xFF7BE8FF, false);

        int x0 = x + 14;
        TargetBeaconConfig.Domain d = menu.domain();
        TargetBeaconConfig.ArmorTier a = menu.armorTier();
        boolean cruising = menu.isCruising();
        boolean active = menu.isActive();

        drawBeaconBtn(g, 0, x0, y + 40, 70, "gui.piranport.target_beacon.domain.surface", d == TargetBeaconConfig.Domain.SURFACE);
        drawBeaconBtn(g, 1, x0 + 75, y + 40, 70, "gui.piranport.target_beacon.domain.submerged", d == TargetBeaconConfig.Domain.SUBMERGED);
        drawBeaconBtn(g, 2, x0 + 150, y + 40, 70, "gui.piranport.target_beacon.domain.aerial", d == TargetBeaconConfig.Domain.AERIAL);

        drawBeaconBtn(g, 3, x0, y + 74, 220,
                cruising ? "gui.piranport.target_beacon.motion.cruise" : "gui.piranport.target_beacon.motion.static", cruising);

        drawBeaconBtn(g, 4, x0, y + 108, 70, "gui.piranport.target_beacon.armor.none", a == TargetBeaconConfig.ArmorTier.NONE);
        drawBeaconBtn(g, 5, x0 + 75, y + 108, 70, "gui.piranport.target_beacon.armor.light", a == TargetBeaconConfig.ArmorTier.LIGHT);
        drawBeaconBtn(g, 6, x0 + 150, y + 108, 70, "gui.piranport.target_beacon.armor.heavy", a == TargetBeaconConfig.ArmorTier.HEAVY);

        drawBeaconBtn(g, 7, x0, y + 148, 70,
                active ? "gui.piranport.target_beacon.action.active" : "gui.piranport.target_beacon.action.paused", active);
        drawBeaconBtn(g, 8, x0 + 75, y + 148, 70, "gui.piranport.target_beacon.action.respawn", false);
        drawBeaconBtn(g, 9, x0 + 150, y + 148, 70, "gui.piranport.target_beacon.action.clear_stats", false);
    }

    private void drawBeaconBtn(GuiGraphics g, int id, int bx, int by, int bw, String key, boolean active) {
        boolean hover = ui.hovered(bx, by, bw, 18);
        g.fill(bx, by, bx + bw, by + 18, active ? COL_BTN_ACTIVE : (hover ? COL_BTN_HOVER : COL_BTN_IDLE));
        NavalGuiTheme.drawOutline(g, bx, by, bw, 18, active ? COL_BTN_ACTIVE_BORDER : COL_BTN_BORDER);
        Component label = Component.translatable(key);
        g.drawString(font, label, bx + (bw - font.width(label)) / 2, by + 5, COL_TEXT_MAIN, false);
        ui.onClick(bx, by, bw, 18, true, true, () -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }
        });
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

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
}
