package com.lex0v0.piranport.client.gui.hud;

// 九宫格相对锚点：保证战斗 HUD 模块在不同窗口分辨率与 GUI Scale 下稳定贴边并钳制在视口安全区内。
public enum HudAnchor {
    TOP_LEFT(0.0F, 0.0F, "top_left"),
    TOP_CENTER(0.5F, 0.0F, "top_center"),
    TOP_RIGHT(1.0F, 0.0F, "top_right"),
    MIDDLE_LEFT(0.0F, 0.5F, "middle_left"),
    CENTER(0.5F, 0.5F, "center"),
    MIDDLE_RIGHT(1.0F, 0.5F, "middle_right"),
    BOTTOM_LEFT(0.0F, 1.0F, "bottom_left"),
    BOTTOM_CENTER(0.5F, 1.0F, "bottom_center"),
    BOTTOM_RIGHT(1.0F, 1.0F, "bottom_right");

    public static final int VIEWPORT_MARGIN = 2;
    public static final int MAX_OFFSET = 600;

    private final float ax;
    private final float ay;
    private final String keySuffix;

    HudAnchor(float ax, float ay, String keySuffix) {
        this.ax = ax;
        this.ay = ay;
        this.keySuffix = keySuffix;
    }

    public float ax() {
        return ax;
    }

    public float ay() {
        return ay;
    }

    public String translationKey() {
        return "gui.piranport.hud_layout.anchor." + keySuffix;
    }

    public int resolveX(int guiWidth, float scaledWidth, int offsetX) {
        return resolveAxis(guiWidth, scaledWidth, ax, offsetX);
    }

    public int resolveY(int guiHeight, float scaledHeight, int offsetY) {
        return resolveAxis(guiHeight, scaledHeight, ay, offsetY);
    }

    public int offsetXFromTopLeft(int topLeftX, int guiWidth, float scaledWidth) {
        return offsetAxis(topLeftX, guiWidth, scaledWidth, ax);
    }

    public int offsetYFromTopLeft(int topLeftY, int guiHeight, float scaledHeight) {
        return offsetAxis(topLeftY, guiHeight, scaledHeight, ay);
    }

    public static HudAnchor nearestForCenter(float centerX, float centerY, int guiWidth, int guiHeight) {
        float nx = guiWidth > 0 ? centerX / guiWidth : 0.5F;
        float ny = guiHeight > 0 ? centerY / guiHeight : 0.5F;
        int col = nx < (1.0F / 3.0F) ? 0 : (nx > (2.0F / 3.0F) ? 2 : 1);
        int row = ny < (1.0F / 3.0F) ? 0 : (ny > (2.0F / 3.0F) ? 2 : 1);
        return values()[row * 3 + col];
    }

    private static int resolveAxis(int viewport, float scaledSize, float factor, int offset) {
        int raw = Math.round((viewport - scaledSize) * factor) + offset;
        int max = Math.max(VIEWPORT_MARGIN, Math.round(viewport - scaledSize) - VIEWPORT_MARGIN);
        return Math.clamp(raw, VIEWPORT_MARGIN, max);
    }

    private static int offsetAxis(int topLeft, int viewport, float scaledSize, float factor) {
        int base = Math.round((viewport - scaledSize) * factor);
        return Math.clamp(topLeft - base, -MAX_OFFSET, MAX_OFFSET);
    }
}
