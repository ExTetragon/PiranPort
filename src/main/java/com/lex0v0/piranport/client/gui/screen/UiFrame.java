package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

// 即时模式 GUI 绘制与命中区同步录制器：单次声明坐标同时完成绘制、悬浮高亮、点击/滚轮分发与延迟提示渲染。
public final class UiFrame {
    @FunctionalInterface
    public interface TooltipDrawer {
        void draw(GuiGraphics g, Font font, int screenX, int screenY);
    }

    private final UiHitRecorder hits = new UiHitRecorder();
    private boolean playClickSound;
    private GuiGraphics g;
    private Font font;
    private NavalWindowStyle style = NavalWindowStyle.HARBOR_NAVY;
    private GuiGraphics tooltipGraphics;
    private Font tooltipFont;

    public UiFrame withClickSound() {
        this.playClickSound = true;
        return this;
    }

    public void begin(GuiGraphics g, Font font, NavalWindowStyle style, int mouseX, int mouseY) {
        this.g = g;
        this.font = font;
        this.style = style;
        hits.begin(mouseX, mouseY);
    }

    public boolean hovered(int x, int y, int w, int h) {
        return hits.isHovered(x, y, w, h);
    }

    public boolean button(int x, int y, int w, int h, Component label, boolean enabled, boolean accent,
                          @Nullable Runnable onClick) {
        return button(x, y, w, h, label, enabled, accent, true, onClick);
    }

    public boolean button(int x, int y, int w, int h, Component label, boolean enabled, boolean accent,
                          boolean consumeDisabled, @Nullable Runnable onClick) {
        boolean hov = hovered(x, y, w, h);
        NavalGuiTheme.drawButton(g, font, style, x, y, w, h, label, hov, enabled, accent);
        if (onClick != null) {
            onClick(x, y, w, h, enabled, consumeDisabled, onClick);
        }
        return hov;
    }

    public boolean buttonMask(int x, int y, int w, int h, Component label, boolean enabled, boolean accent,
                              int buttonMask, boolean consumeDisabled, @Nullable IntConsumer onClick) {
        boolean hov = hovered(x, y, w, h);
        NavalGuiTheme.drawButton(g, font, style, x, y, w, h, label, hov, enabled, accent);
        if (onClick != null) {
            hits.addClick(x, y, w, h, buttonMask, enabled, consumeDisabled, btn -> {
                if (playClickSound) playClick();
                onClick.accept(btn);
            });
        }
        return hov;
    }

    public boolean tab(int x, int y, int w, int h, Component label, boolean active, boolean enabled,
                       @Nullable Runnable onClick) {
        boolean hov = enabled && hovered(x, y, w, h);
        NavalGuiTheme.drawTab(g, font, style, x, y, w, h, label, active, hov);
        if (onClick != null) {
            onClick(x, y, w, h, enabled, true, onClick);
        }
        return hov;
    }

    public boolean row(int x, int y, int w, int h, boolean available, boolean selected, @Nullable Runnable onClick) {
        return row(x, y, w, h, available, selected, available, false, onClick);
    }

    public boolean row(int x, int y, int w, int h, boolean available, boolean selected,
                       boolean clickEnabled, boolean consumeDisabled, @Nullable Runnable onClick) {
        boolean hov = hovered(x, y, w, h);
        NavalGuiTheme.drawListRow(g, style, x, y, w, h, available, selected, hov);
        if (onClick != null) {
            onClick(x, y, w, h, clickEnabled, consumeDisabled, onClick);
        }
        return hov;
    }

    public void onClick(int x, int y, int w, int h, boolean enabled, boolean consumeDisabled, Runnable onClick) {
        hits.addClick(x, y, w, h, UiHitRecorder.BUTTON_LEFT, enabled, consumeDisabled, btn -> {
            if (playClickSound) playClick();
            onClick.run();
        });
    }

    public void onScroll(int x, int y, int w, int h, DoubleConsumer onScroll) {
        hits.addScroll(x, y, w, h, dy -> {
            onScroll.accept(dy);
            return true;
        });
    }

    public void tooltip(int x, int y, int w, int h, Supplier<List<Component>> linesSupplier) {
        hits.addTooltip(x, y, w, h, (sx, sy) -> {
            List<Component> lines = linesSupplier.get();
            if (lines != null && !lines.isEmpty()) {
                tooltipGraphics.renderComponentTooltip(tooltipFont, lines, sx, sy);
            }
        });
    }

    public void customTooltip(int x, int y, int w, int h, TooltipDrawer drawer) {
        hits.addTooltip(x, y, w, h, (sx, sy) -> drawer.draw(tooltipGraphics, tooltipFont, sx, sy));
    }

    public boolean click(double mx, double my, int button) {
        return hits.dispatchClick(mx, my, button);
    }

    public boolean scroll(double mx, double my, double scrollY) {
        return hits.dispatchScroll(mx, my, scrollY);
    }

    public boolean renderTooltips(GuiGraphics g, Font font, double scaledMouseX, double scaledMouseY,
                                  int screenMouseX, int screenMouseY) {
        this.tooltipGraphics = g;
        this.tooltipFont = font;
        try {
            return hits.dispatchTooltip(scaledMouseX, scaledMouseY, screenMouseX, screenMouseY);
        } finally {
            this.tooltipGraphics = null;
            this.tooltipFont = null;
        }
    }

    public static void drawPlayerInventorySlots(GuiGraphics g, int x, int y, int hotbarY) {
        drawSlotGrid(g, x, y, 9, 3, 18, 18);
        drawSlotGrid(g, x, hotbarY, 9, 1, 18, 18);
    }

    public static void drawSlotGrid(GuiGraphics g, int x, int y, int cols, int rows, int stepX, int stepY) {
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                NavalGuiTheme.drawSlot(g, x + col * stepX, y + row * stepY);
            }
        }
    }

    public static void drawFluidTank(GuiGraphics g, int x, int y, int w, int h,
                                     int amount, int cap, int colBot, int colTop) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x, y, w, h);
        if (amount > 0 && cap > 0) {
            int innerH = h - 4;
            int fillH = Math.max(1, Math.min(innerH, Math.round(innerH * (amount / (float) cap))));
            g.fillGradient(x + 2, y + h - 2 - fillH, x + w - 2, y + h - 2, colTop, colBot);
        }
    }

    public static void drawProgressBar(GuiGraphics g, int x, int y, int w, int h, float ratio, int bgColor, int fillColor) {
        g.fill(x, y, x + w, y + h, bgColor);
        int fillW = Math.round(w * Mth.clamp(ratio, 0.0F, 1.0F));
        if (fillW > 0) g.fill(x, y, x + fillW, y + h, fillColor);
    }

    public static void drawWrappedText(GuiGraphics g, Font font, Component text, int x, int y,
                                       int maxWidth, int maxLines, int lineHeight, int color) {
        List<FormattedCharSequence> lines = font.split(text, maxWidth);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            g.drawString(font, lines.get(i), x, y + i * lineHeight, color, false);
        }
    }

    public static void playClick() {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.playSound(com.lex0v0.piranport.registry.ModSounds.UI_CLICK.get(), 0.55F, 1.05F);
        }
    }
}
