package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

// 即时模式 GUI 绘制与命中区同步录制器：单次声明坐标同时完成绘制、悬浮高亮、点击/滚轮分发与延迟提示渲染，
// 并内置全站复用的 InPlaceConfirm（暖琥珀 3s 原地二次确认）与 ThinScrollbarDrag（4px 细轨抓取拖拽）。
public final class UiFrame {
    @FunctionalInterface
    public interface TooltipDrawer {
        void draw(GuiGraphics g, Font font, int screenX, int screenY);
    }

    // 原地 3s 倒计时二次确认状态器：超时或切换目标自动复位。
    public static final class InPlaceConfirm {
        private @Nullable Object armedKey;
        private long expireMs;

        public void expireIfNeeded(long nowMs) {
            if (armedKey != null && nowMs >= expireMs) {
                clear();
            }
        }

        public void clear() {
            armedKey = null;
            expireMs = 0L;
        }

        public void arm(Object key, long nowMs) {
            this.armedKey = key;
            this.expireMs = nowMs + NavalGuiTheme.CONFIRM_WINDOW_MS;
        }

        public boolean isArmed(@Nullable Object key, long nowMs) {
            expireIfNeeded(nowMs);
            return key != null && Objects.equals(armedKey, key);
        }

        public int secondsLeft(long nowMs) {
            return Mth.clamp((int) Math.ceil((expireMs - nowMs) / 1000.0), 1, 3);
        }
    }

    // 统一 4px 细轨（6px 命中宽）滚动条拖拽器：支持精确 grabOffsetY 与悬浮/拖拽高亮 #A5CFE9。
    public static final class ThinScrollbarDrag {
        private boolean dragging;
        private double dragStartY;
        private int dragStartScroll;
        private int x, y, h, visible, total, maxScroll;

        public void sync(int x, int y, int h, int visible, int total) {
            this.x = x;
            this.y = y;
            this.h = h;
            this.visible = Math.max(1, visible);
            this.total = Math.max(0, total);
            this.maxScroll = Math.max(0, this.total - this.visible);
            if (this.maxScroll <= 0) {
                this.dragging = false;
            }
        }

        public void cancel() {
            this.dragging = false;
        }

        public boolean isDragging() {
            return dragging;
        }

        public void render(GuiGraphics g, double mouseX, double mouseY, int scroll) {
            boolean hov = maxScroll > 0 && (dragging || UiHitRecorder.contains(mouseX, mouseY, x - 1, y, 6, h));
            NavalGuiTheme.drawThinRail(g, x, y, h, Math.max(visible, total), visible, scroll, hov);
        }

        public int mouseClicked(double smx, double smy, int button, int currentScroll) {
            if (button != 0 || maxScroll <= 0 || !UiHitRecorder.contains(smx, smy, x - 1, y, 6, h)) {
                return -1;
            }
            int thumbH = NavalGuiTheme.thinRailThumbHeight(h, total, visible);
            int track = Math.max(1, h - thumbH);
            int thumbY = y + NavalGuiTheme.thinRailThumbOffset(h, thumbH, maxScroll, currentScroll);
            int next = Mth.clamp(currentScroll, 0, maxScroll);
            if (smy < thumbY || smy > thumbY + thumbH) {
                float ratio = Mth.clamp((float) ((smy - y - thumbH / 2.0) / track), 0.0F, 1.0F);
                next = Math.round(ratio * maxScroll);
            }
            dragging = true;
            dragStartY = smy;
            dragStartScroll = next;
            return next;
        }

        public int mouseDragged(double smy, int button) {
            if (!dragging || button != 0 || maxScroll <= 0) return -1;
            int thumbH = NavalGuiTheme.thinRailThumbHeight(h, total, visible);
            int track = Math.max(1, h - thumbH);
            int delta = Math.round((float) ((smy - dragStartY) * maxScroll / track));
            return Mth.clamp(dragStartScroll + delta, 0, maxScroll);
        }

        public boolean mouseReleased(int button) {
            if (dragging && button == 0) {
                dragging = false;
                return true;
            }
            return false;
        }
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

    public boolean confirmButton(int x, int y, int w, int h, String label, float scale, Runnable onConfirm) {
        boolean hov = hovered(x, y, w, h);
        NavalGuiTheme.drawConfirmButton(g, font, x, y, w, h, label, hov, scale);
        onClick(x, y, w, h, true, true, onConfirm);
        return hov;
    }

    public boolean warnButton(int x, int y, int w, int h, String label, boolean enabled, @Nullable Runnable onClick) {
        boolean hov = enabled && hovered(x, y, w, h);
        NavalGuiTheme.drawWarnButton(g, font, x, y, w, h, label, hov, enabled);
        if (onClick != null) {
            onClick(x, y, w, h, enabled, true, onClick);
        }
        return hov;
    }

    public boolean segTab(int x, int y, int w, int h, String label, boolean active, float scale, Runnable onClick) {
        boolean hov = hovered(x, y, w, h);
        NavalGuiTheme.drawSegTab(g, font, x, y, w, h, label, active, hov, scale);
        onClick(x, y, w, h, true, true, onClick);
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
            int topY = y + h - 2 - fillH;
            g.fillGradient(x + 2, topY, x + w - 2, y + h - 2, colTop, colBot);
            g.fill(x + 2, topY, x + w - 2, topY + 1, 0xFFF6DA80);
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
