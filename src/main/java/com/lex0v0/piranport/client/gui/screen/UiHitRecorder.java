package com.lex0v0.piranport.client.gui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoublePredicate;
import java.util.function.IntConsumer;

// 纯 Java 即时模式命中区录制器（零 Minecraft/OpenGL 依赖，支持无头 JUnit 直接验证 z-order、按钮掩码、禁用吞吐与缩放逆变换）。
public final class UiHitRecorder {
    public static final int BUTTON_LEFT = 1 << 0;
    public static final int BUTTON_RIGHT = 1 << 1;
    public static final int BUTTON_MIDDLE = 1 << 2;
    public static final int BUTTON_LEFT_RIGHT = BUTTON_LEFT | BUTTON_RIGHT;
    public static final int BUTTON_ALL = BUTTON_LEFT | BUTTON_RIGHT | BUTTON_MIDDLE;

    @FunctionalInterface
    public interface TooltipHandler {
        void accept(int screenX, int screenY);
    }

    private record ClickRegion(int x, int y, int w, int h, int buttonMask, boolean enabled,
                               boolean consumeDisabled, IntConsumer onClick) {}
    private record ScrollRegion(int x, int y, int w, int h, DoublePredicate onScroll) {}
    private record TooltipRegion(int x, int y, int w, int h, TooltipHandler handler) {}

    private final List<ClickRegion> clicks = new ArrayList<>(32);
    private final List<ScrollRegion> scrolls = new ArrayList<>(4);
    private final List<TooltipRegion> tooltips = new ArrayList<>(16);
    private int mouseX;
    private int mouseY;

    public void begin(int mouseX, int mouseY) {
        clicks.clear();
        scrolls.clear();
        tooltips.clear();
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    public int mouseX() { return mouseX; }
    public int mouseY() { return mouseY; }
    public int clickCount() { return clicks.size(); }
    public int scrollCount() { return scrolls.size(); }
    public int tooltipCount() { return tooltips.size(); }

    public boolean isHovered(int x, int y, int w, int h) {
        return contains(mouseX, mouseY, x, y, w, h);
    }

    public static boolean contains(double mx, double my, int x, int y, int w, int h) {
        return w > 0 && h > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static double unscale(double coord, float scale) {
        return scale > 0.0F && scale < 1.0F ? coord / scale : coord;
    }

    public void addClick(int x, int y, int w, int h, int buttonMask, boolean enabled,
                         boolean consumeDisabled, IntConsumer onClick) {
        if (w > 0 && h > 0 && buttonMask != 0 && onClick != null) {
            clicks.add(new ClickRegion(x, y, w, h, buttonMask, enabled, consumeDisabled, onClick));
        }
    }

    public void addScroll(int x, int y, int w, int h, DoublePredicate onScroll) {
        if (w > 0 && h > 0 && onScroll != null) {
            scrolls.add(new ScrollRegion(x, y, w, h, onScroll));
        }
    }

    public void addTooltip(int x, int y, int w, int h, TooltipHandler handler) {
        if (w > 0 && h > 0 && handler != null) {
            tooltips.add(new TooltipRegion(x, y, w, h, handler));
        }
    }

    // 逆序遍历：后绘制控件位于上层（尊重 z-order）。
    public boolean dispatchClick(double mx, double my, int button) {
        if (button < 0 || button >= 31) return false;
        int bit = 1 << button;
        for (int i = clicks.size() - 1; i >= 0; i--) {
            ClickRegion r = clicks.get(i);
            if ((r.buttonMask & bit) == 0 || !contains(mx, my, r.x, r.y, r.w, r.h)) continue;
            if (r.enabled) {
                r.onClick.accept(button);
                return true;
            }
            if (r.consumeDisabled) return true;
        }
        return false;
    }

    public boolean dispatchScroll(double mx, double my, double scrollY) {
        for (int i = scrolls.size() - 1; i >= 0; i--) {
            ScrollRegion r = scrolls.get(i);
            if (contains(mx, my, r.x, r.y, r.w, r.h) && r.onScroll.test(scrollY)) {
                return true;
            }
        }
        return false;
    }

    public boolean dispatchTooltip(double mx, double my, int screenX, int screenY) {
        for (int i = tooltips.size() - 1; i >= 0; i--) {
            TooltipRegion r = tooltips.get(i);
            if (contains(mx, my, r.x, r.y, r.w, r.h)) {
                r.handler.accept(screenX, screenY);
                return true;
            }
        }
        return false;
    }
}
