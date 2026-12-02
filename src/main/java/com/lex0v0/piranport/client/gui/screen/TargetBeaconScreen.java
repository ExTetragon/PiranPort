package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.content.menu.TargetBeaconMenu;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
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

    private record Btn(int id, int x, int y, int w, int h, Component label, boolean active) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public TargetBeaconScreen(TargetBeaconMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
    }

    private Btn[] buildButtons() {
        int x0 = leftPos + 14;
        int y0 = topPos;
        int triW = 70;
        int gap = 5;
        TargetBeaconConfig.Domain d = menu.domain();
        TargetBeaconConfig.ArmorTier a = menu.armorTier();
        boolean cruising = menu.isCruising();
        boolean active = menu.isActive();

        return new Btn[] {
                // 域别：水面 / 水下 / 空中
                new Btn(0, x0, y0 + 40, triW, 18, Component.translatable("gui.piranport.target_beacon.domain.surface"), d == TargetBeaconConfig.Domain.SURFACE),
                new Btn(1, x0 + triW + gap, y0 + 40, triW, 18, Component.translatable("gui.piranport.target_beacon.domain.submerged"), d == TargetBeaconConfig.Domain.SUBMERGED),
                new Btn(2, x0 + (triW + gap) * 2, y0 + 40, triW, 18, Component.translatable("gui.piranport.target_beacon.domain.aerial"), d == TargetBeaconConfig.Domain.AERIAL),

                // 机动：静止 / 巡航
                new Btn(3, x0, y0 + 74, 220, 18,
                        Component.translatable(cruising ? "gui.piranport.target_beacon.motion.cruise" : "gui.piranport.target_beacon.motion.static"),
                        cruising),

                // 护甲：无甲 / 轻甲 / 重甲
                new Btn(4, x0, y0 + 108, triW, 18, Component.translatable("gui.piranport.target_beacon.armor.none"), a == TargetBeaconConfig.ArmorTier.NONE),
                new Btn(5, x0 + triW + gap, y0 + 108, triW, 18, Component.translatable("gui.piranport.target_beacon.armor.light"), a == TargetBeaconConfig.ArmorTier.LIGHT),
                new Btn(6, x0 + (triW + gap) * 2, y0 + 108, triW, 18, Component.translatable("gui.piranport.target_beacon.armor.heavy"), a == TargetBeaconConfig.ArmorTier.HEAVY),

                // 底部功能操作：启停 / 重刷复位 / 清空统计
                new Btn(7, x0, y0 + 148, 70, 18,
                        Component.translatable(active ? "gui.piranport.target_beacon.action.active" : "gui.piranport.target_beacon.action.paused"),
                        active),
                new Btn(8, x0 + 75, y0 + 148, 70, 18, Component.translatable("gui.piranport.target_beacon.action.respawn"), false),
                new Btn(9, x0 + 150, y0 + 148, 70, 18, Component.translatable("gui.piranport.target_beacon.action.clear_stats"), false)
        };
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        g.fillGradient(x, y, x + PANEL_W, y + PANEL_H, COL_BG_TOP, COL_BG_BOTTOM);
        g.fill(x, y, x + PANEL_W, y + 22, COL_HEADER);
        g.fill(x, y + 22, x + PANEL_W, y + 23, COL_BTN_ACTIVE_BORDER);
        drawOutline(g, x, y, PANEL_W, PANEL_H, COL_BORDER);

        // 标题与分组标签
        g.drawString(font, title, x + 10, y + 7, COL_TEXT_MAIN, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.domain"), x + 14, y + 29, COL_TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.motion"), x + 14, y + 63, COL_TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.piranport.target_beacon.section.armor"), x + 14, y + 97, COL_TEXT_DIM, false);

        // 实时 30s 伤害统计摘要条
        String statsText = Component.translatable(
                "gui.piranport.target_beacon.stats_line",
                menu.windowHits(),
                String.format(Locale.ROOT, "%.1f", menu.windowDamage()),
                String.format(Locale.ROOT, "%.1f", menu.windowDps())).getString();
        g.drawString(font, statsText, x + 14, y + 132, 0xFF7BE8FF, false);

        for (Btn btn : buildButtons()) {
            boolean hover = btn.contains(mouseX, mouseY);
            int fill = btn.active ? COL_BTN_ACTIVE : (hover ? COL_BTN_HOVER : COL_BTN_IDLE);
            int border = btn.active ? COL_BTN_ACTIVE_BORDER : COL_BTN_BORDER;
            g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h, fill);
            drawOutline(g, btn.x, btn.y, btn.w, btn.h, border);
            int tw = font.width(btn.label);
            g.drawString(font, btn.label, btn.x + (btn.w - tw) / 2, btn.y + 5, COL_TEXT_MAIN, false);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // 自定义绘制全部标题，避免原版背包文字叠印。
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            for (Btn btn : buildButtons()) {
                if (btn.contains(mouseX, mouseY)) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, btn.id);
                    if (minecraft.player != null) {
                        minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.5F, 1.15F);
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }
}
