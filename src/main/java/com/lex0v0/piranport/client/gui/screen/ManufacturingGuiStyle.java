package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.PiranPort;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 全站共用分层海军蓝底板与控件样式：无缝 4× 菱纹底纹、暗角、柔菱晕与非对称透明角花，任意尺寸 1:1 无拉伸。
public final class ManufacturingGuiStyle {
    public static final int TEXT = 0xffe3eaf2, MUTED = 0xffa4bacb;
    public static final int SELECTED = 0xff29b9e5, EDGE = 0xff47758f, DIVIDER = 0xff397496;
    public static final int OUTER_EDGE = 0xff397fa6;
    public static final int TITLE_TOP = 0xff2c83b9, TITLE_BOTTOM = 0xff165180;
    public static final int BUTTON_TOP = 0xff496d88, BUTTON_BOTTOM = 0xff294c67;
    public static final int DISABLED_TOP = 0xff233f55, DISABLED_BOTTOM = 0xff162e43;
    public static final int MODAL_TOP = 0xff203f57, MODAL_BOTTOM = 0xff10283c;
    public static final int TAB_HOVER_EDGE = 0xff86b9dc;
    public static final int TAB_BRIDGE = 0xff2575aa;
    private static final int FRAME_WIDTH = 1;
    private static final int PANEL_HEIGHT = 252, TILE_SIZE = 256;
    private static final int CORNER_TR_W = 32, CORNER_TR_H = 18;
    private static final int CORNER_BL_W = 40, CORNER_BL_H = 37;
    private static final int CORNER_BR_W = 50, CORNER_BR_H = 58;
    private static final ResourceLocation BG_TILE = guiTex("textures/gui/naval_bg_tile.png");
    private static final ResourceLocation BG_VIGNETTE = guiTex("textures/gui/naval_bg_vignette.png");
    private static final ResourceLocation BG_WATERMARK = guiTex("textures/gui/naval_bg_watermark.png");
    private static final ResourceLocation CORNER_TR = guiTex("textures/gui/naval_corner_tr.png");
    private static final ResourceLocation CORNER_BL = guiTex("textures/gui/naval_corner_bl.png");
    private static final ResourceLocation CORNER_BR = guiTex("textures/gui/naval_corner_br.png");

    private static ResourceLocation guiTex(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private ManufacturingGuiStyle() {}

    public static void background(GuiGraphics g, int x, int y, int width, int titleWidth, int previewHeight, boolean skipRightInventorySlots) {
        backdrop(g, x, y, width);
        title(g, x, y, width, titleWidth);
        outline(g, x, y, width, PANEL_HEIGHT, OUTER_EDGE);

        int extra = width - 348;
        previewGrid(g, x + 8, y + 24, 60 + extra, previewHeight);
        frame(g, x + 76 + extra, y + 24, 128, 112);
        frame(g, x + 212 + extra, y + 24, 128, 62);
        slot(g, x + 212 + extra, y + 122);
        slot(g, x + 322 + extra, y + 122);
        lowerSharedSection(g, x, y, width, skipRightInventorySlots);
    }

    // 统一 8px 细青蓝网格预览凹框（船坞/开发工厂/舰装栏/NavalGuiTheme 共用 +4px 起点）。
    public static void previewGrid(GuiGraphics g, int x, int y, int w, int h) {
        frame(g, x, y, w, h);
        for (int col = 4; col < w - 3; col += 8) {
            g.fill(x + col, y + 3, x + col + 1, y + h - 3, 0xff1d3e53);
        }
        for (int row = 4; row < h - 3; row += 8) {
            g.fill(x + 3, y + row, x + w - 3, y + row + 1, 0xff1d3e53);
        }
    }

    // 供开发工厂维修页等自定义上半区复用：仅绘下部分隔线、油条凹框与 12 格材料缓存。
    public static void lowerSharedSection(GuiGraphics g, int x, int y, int width, boolean skipRightInventorySlots) {
        int lower = (width - 348) / 2;
        g.fill(x + 8, y + 143, x + width - 8, y + 144, DIVIDER);
        g.fill(x + 138 + lower, y + 152, x + 139 + lower, y + 240, DIVIDER);
        frame(g, x + 29 + lower, y + 164, 14, 54);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) slot(g, x + 54 + lower + col * 18, y + 164 + row * 18);
            if (!skipRightInventorySlots) {
                for (int col = 0; col < 9; col++) slot(g, x + 150 + lower + col * 18, y + 164 + row * 18);
            }
        }
        if (!skipRightInventorySlots) {
            for (int col = 0; col < 9; col++) slot(g, x + 150 + lower + col * 18, y + 222);
        }
    }

    public static void shell(GuiGraphics g, int x, int y, int width, int textWidth) {
        shell(g, x, y, width, PANEL_HEIGHT, textWidth);
    }

    // 支持任意尺寸窗口复用同一套分层高精度底纹，避免整图九宫格拉伸导致 45° 细线与角花畸变。
    public static void shell(GuiGraphics g, int x, int y, int width, int height, int textWidth) {
        backdrop(g, x, y, width, height);
        title(g, x, y, width, textWidth);
        outline(g, x, y, width, height, OUTER_EDGE);
    }

    public static int titleBand(GuiGraphics g, int x, int y, int width, int minEnd, int textWidth) {
        int low = Math.max(60, minEnd);
        int high = Math.max(low, width - 60);
        int end = Math.clamp(textWidth + 26, low, high);
        for (int row = 0; row < 18; row++) {
            int right = x + end - row / 2;
            g.fill(x + FRAME_WIDTH, y + FRAME_WIDTH + row, right, y + FRAME_WIDTH + row + 1,
                    blend(TITLE_TOP, TITLE_BOTTOM, row / 17.0F));
            g.fill(right, y + FRAME_WIDTH + row, right + 3, y + FRAME_WIDTH + row + 1, 0xff102f49);
        }
        g.fill(x + FRAME_WIDTH, y + 19, x + width - FRAME_WIDTH, y + 20, 0xff2888b9);
        return end;
    }

    private static void title(GuiGraphics g, int x, int y, int width, int textWidth) {
        titleBand(g, x, y, width, 60, textWidth);
    }

    private static void backdrop(GuiGraphics g, int x, int y, int width) {
        backdrop(g, x, y, width, PANEL_HEIGHT);
    }

    public static void backdrop(GuiGraphics g, int x, int y, int width, int height) {
        backdrop(g, x, y, width, height, true);
    }

    public static void backdrop(GuiGraphics g, int x, int y, int width, int height, boolean corners) {
        int innerX = x + FRAME_WIDTH, innerY = y + FRAME_WIDTH;
        int innerW = width - FRAME_WIDTH * 2, innerH = height - FRAME_WIDTH * 2;
        if (innerW <= 0 || innerH <= 0) return;

        float uOff = Math.floorMod(-innerW / 2, TILE_SIZE);
        float vOff = Math.floorMod(-innerH / 2, TILE_SIZE);
        g.blit(BG_TILE, innerX, innerY, innerW, innerH, uOff, vOff, innerW, innerH, TILE_SIZE, TILE_SIZE);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(BG_VIGNETTE, innerX, innerY, innerW, innerH, 0, 0, 1, 1, 1, 1);
        int wmSize = Math.min(innerW, innerH);
        if (wmSize > 16) {
            g.blit(BG_WATERMARK, innerX + (innerW - wmSize) / 2, innerY + (innerH - wmSize) / 2,
                    wmSize, wmSize, 0, 0, 1, 1, 1, 1);
        }
        if (corners) {
            blitCorner(g, CORNER_TR, innerX, innerY, innerW, innerH, CORNER_TR_W, CORNER_TR_H, true, false);
            blitCorner(g, CORNER_BL, innerX, innerY, innerW, innerH, CORNER_BL_W, CORNER_BL_H, false, true);
            blitCorner(g, CORNER_BR, innerX, innerY, innerW, innerH, CORNER_BR_W, CORNER_BR_H, true, true);
        }
        RenderSystem.disableBlend();

        if (innerW > 2 && innerH > 2) outline(g, innerX, innerY, innerW, innerH, 0x402e86ba);
        if (innerW > 4 && innerH > 4) outline(g, innerX + 1, innerY + 1, innerW - 2, innerH - 2, 0x55081c30);
    }

    private static void blitCorner(GuiGraphics g, ResourceLocation tex,
                                   int innerX, int innerY, int innerW, int innerH,
                                   int cw, int ch, boolean right, boolean bottom) {
        int dw = Math.min(cw, innerW), dh = Math.min(ch, innerH);
        float u = right ? cw - dw : 0;
        float v = bottom ? ch - dh : 0;
        int dx = right ? innerX + innerW - dw : innerX;
        int dy = bottom ? innerY + innerH - dh : innerY;
        g.blit(tex, dx, dy, dw, dh, u, v, dw, dh, cw, ch);
    }

    public static void frame(GuiGraphics g, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xff0e2a3e, 0xff0b2032);
        outline(g, x, y, w, h, 0xff345f7a);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xff081b2b);
        g.fill(x + w - 1, y + 1, x + w, y + h, 0xff0a1d2d);
        g.fill(x + 1, y + h - 1, x + w, y + h, 0xff0a1d2d);
    }

    public static void slot(GuiGraphics g, int x, int y) {
        g.fillGradient(x + 1, y + 1, x + 17, y + 17, 0xff193c54, 0xff123148);
        g.fill(x, y, x + 18, y + 1, 0xff081c2c);
        g.fill(x, y + 1, x + 1, y + 18, 0xff0b2234);
        g.fill(x + 1, y + 17, x + 18, y + 18, EDGE);
        g.fill(x + 17, y + 1, x + 18, y + 17, 0xff315e7c);
    }

    // 63.435° 顶部斜切页签：悬停高光避开左上斜切角，选中态无缝衔接蓝色标题带。
    public static void drawTabShape(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean hovered, boolean bridgeBottom) {
        int denom = Math.max(1, h - 1);
        for (int row = 0; row < h; row++) {
            int notch = Math.max(0, 4 - row / 2);
            g.fill(x + notch, y + row, x + w, y + row + 1, OUTER_EDGE);
            if (row > 0 && row < h - 1) {
                int top = selected ? TITLE_TOP : (hovered ? 0xff325d7c : 0xff284b65);
                int bot = selected ? TITLE_BOTTOM : (hovered ? 0xff1d3e58 : 0xff173147);
                g.fill(x + notch + 1, y + row, x + w - 1, y + row + 1, blend(top, bot, row / (float) denom));
            }
        }
        if (selected && bridgeBottom) {
            g.fill(x + 1, y + h - 2, x + w - 1, y + h + 2, TITLE_TOP);
            g.fill(x + 1, y + Math.max(1, h - 5), x + w - 1, y + Math.max(1, h - 2), TAB_BRIDGE);
        }
        if (hovered) {
            g.fill(x + Math.min(5, w - 1), y + 1, x + w - 1, y + 2, TAB_HOVER_EDGE);
            g.fill(x + w - 2, y + 1, x + w - 1, y + h - (selected && bridgeBottom ? 0 : 1), TAB_HOVER_EDGE);
        }
    }

    public static void button(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean highlight) {
        int top = !active ? DISABLED_TOP : (highlight ? 0xff567f9e : BUTTON_TOP);
        int bot = !active ? DISABLED_BOTTOM : (highlight ? 0xff335c7b : BUTTON_BOTTOM);
        g.fillGradient(x, y, x + w, y + h, top, bot);
        outline(g, x, y, w, h, !active ? 0xff2a465c : (highlight ? SELECTED : EDGE));
        if (active) g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xff658ba5);
    }

    public static void listRow(GuiGraphics g, int x, int y, boolean available, boolean selected) {
        g.fillGradient(x, y, x + 119, y + 23, available ? BUTTON_TOP : DISABLED_TOP, available ? BUTTON_BOTTOM : DISABLED_BOTTOM);
        if (available) { g.fill(x, y, x + 119, y + 1, 0xff6b8ca3); g.fill(x, y, x + 1, y + 23, 0xff587e98); }
        if (selected) outline(g, x, y, 119, 23, SELECTED);
    }

    public static void fuel(GuiGraphics g, int x, int y, int height) {
        if (height > 0) {
            int clamped = Math.min(50, height);
            g.fillGradient(x, y + 50 - clamped, x + 10, y + 50, 0xffe4b949, 0xff9a681b);
            g.fill(x, y + 50 - clamped, x + 10, y + 51 - clamped, 0xfff6da80);
            g.fill(x, y + 51 - clamped, x + 1, y + 50, 0xffecc763);
        }
        for (int row = 2; row < 48; row += 7) g.fill(x + 7, y + row, x + 10, y + row + 1, 0xffbbd0db);
    }

    // 任意尺寸竖向带刻度燃油储罐（统一暖金渐变、#F6DA80 液面高光与右侧刻度）。
    public static void verticalFuel(GuiGraphics g, int x, int y, int width, int height, int amount, int capacity) {
        frame(g, x, y, width, height);
        int ix = x + 2, iy = y + 2, iw = Math.max(0, width - 4), ih = Math.max(0, height - 4);
        if (amount > 0 && capacity > 0 && iw > 0 && ih > 0) {
            int fillH = Math.clamp((int) Math.max(1L, amount * (long) ih / capacity), 1, ih);
            int topY = iy + ih - fillH;
            g.fillGradient(ix, topY, ix + iw, iy + ih, 0xffe4b949, 0xff9a681b);
            g.fill(ix, topY, ix + iw, topY + 1, 0xfff6da80);
            g.fill(ix, topY + 1, ix + 1, iy + ih, 0xffecc763);
        }
        int tickW = Math.min(3, Math.max(2, iw / 4));
        for (int i = 1; i < 6; i++) {
            int ty = iy + i * ih / 6;
            g.fill(ix + iw - tickW, ty, ix + iw, ty + 1, 0xffbbd0db);
        }
    }

    // 横向带刻度燃油条（withFrame=false 可避免嵌套于外层凹框内时重复画框）。
    public static void horizontalFuel(GuiGraphics g, int x, int y, int width, int height, int fuel, int capacity) {
        frame(g, x, y, width, height);
        int innerX = x + 2, innerY = y + 2, innerW = Math.max(0, width - 4), innerH = Math.max(0, height - 4);
        int fillW = capacity <= 0 || fuel <= 0 || innerW <= 0 ? 0
                : Math.clamp((int) Math.max(1L, fuel * (long) innerW / capacity), 1, innerW);
        if (fillW > 0 && innerH > 0) {
            g.fillGradient(innerX, innerY, innerX + fillW, innerY + innerH, 0xffe4b949, 0xff9a681b);
            g.fill(innerX, innerY, innerX + fillW, innerY + 1, 0xffecc763);
            g.fill(innerX + fillW - 1, innerY, innerX + fillW, innerY + innerH, 0xfff6da80);
        }
        for (int i = 1; i < 8; i++) {
            int tx = innerX + i * innerW / 8;
            int tickH = i == 4 ? 5 : (i == 2 || i == 6 ? 4 : 3);
            g.fill(tx, innerY + innerH - tickH, tx + 1, innerY + innerH, 0xffbbd0db);
        }
    }

    // 机器和配方预览共用同一套箭头，坐标指向外接矩形左上角。
    public static void manufacturingArrow(GuiGraphics g, int x, int y, int width, float progress) {
        int shaft = width - 10;
        int fill = (int) (shaft * Mth.clamp(progress, 0, 1));
        g.fill(x, y + 5, x + shaft + 1, y + 10, 0xff1b425d);
        if (fill > 0) g.fillGradient(x, y + 5, x + fill, y + 10, 0xff4bd2ef, 0xff158fbd);
        g.fill(x, y + 4, x + shaft + 1, y + 5, SELECTED);
        g.fill(x, y + 10, x + shaft + 1, y + 11, SELECTED);
        for (int row = 0; row < 15; row++) {
            int right = width - Math.abs(row - 7);
            g.fill(x + shaft, y + row, x + right, y + row + 1, SELECTED);
            g.fill(x + shaft + 1, y + row, x + right - 1, y + row + 1, 0xff1b425d);
        }
    }

    public static void ammunitionArrow(GuiGraphics g, int centerX, int y, float progress) {
        int fill = (int) (20 * Mth.clamp(progress, 0, 1));
        for (int row = 0; row < 20; row++) {
            int w = row < 10 ? 10 : 20 - 2 * (row - 10);
            int x = centerX - w / 2;
            g.fill(x, y + row, x + w, y + row + 1, SELECTED);
            if (row > 0 && row < 19 && w > 2) {
                g.fill(x + 1, y + row, x + w - 1, y + row + 1, row < fill ? 0xff27b1d5 : 0xff0a2235);
            }
        }
    }

    // 规范标准进度条：深海暗底 + #4BD2EF → #158FBD 渐变填充。
    public static void drawGradientProgressBar(GuiGraphics g, int x, int y, int w, int h, float ratio) {
        g.fill(x, y, x + w, y + h, 0xff0a1d2d);
        int fillW = Math.round(w * Mth.clamp(ratio, 0.0F, 1.0F));
        if (fillW > 0 && h > 0) {
            g.fillGradient(x, y, x + fillW, y + h, 0xff4bd2ef, 0xff158fbd);
        }
    }

    public static void unavailableSlot(GuiGraphics g, int x, int y) {
        g.fill(x + 1, y + 1, x + 17, y + 17, 0xff0d1b27);
        g.fill(x + 1, y + 3, x + 17, y + 4, 0xff193042);
        g.fill(x + 1, y + 7, x + 17, y + 8, 0xff193042);
        g.fill(x + 1, y + 11, x + 17, y + 12, 0xff193042);
        g.fill(x + 1, y + 15, x + 17, y + 16, 0xff193042);
        g.fill(x, y, x + 18, y + 1, 0xff07121c);
        g.fill(x, y + 1, x + 1, y + 18, 0xff07121c);
        g.fill(x + 1, y + 17, x + 18, y + 18, 0xff2a4559);
        g.fill(x + 17, y + 1, x + 18, y + 17, 0xff2a4559);
        drawPadlock(g, x + 6, y + 5, 0xff537288);
    }

    public static void policyLockOverlay(GuiGraphics g, int x, int y) {
        g.fill(x + 1, y + 1, x + 17, y + 17, 0x7a2c506b);
        outline(g, x + 1, y + 1, 16, 16, 0xa67cb6d9);
        g.fill(x + 12, y + 11, x + 15, y + 12, 0xffcde7f7);
        g.fill(x + 12, y + 12, x + 13, y + 13, 0xffcde7f7);
        g.fill(x + 14, y + 12, x + 15, y + 13, 0xffcde7f7);
        g.fill(x + 11, y + 13, x + 16, y + 16, 0xffcde7f7);
    }

    public static void drawPadlock(GuiGraphics g, int x, int y, int color) {
        g.fill(x + 1, y, x + 5, y + 1, color);
        g.fill(x + 1, y + 1, x + 2, y + 3, color);
        g.fill(x + 4, y + 1, x + 5, y + 3, color);
        g.fill(x, y + 3, x + 6, y + 8, color);
    }

    public static void modal(GuiGraphics g, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, MODAL_TOP, MODAL_BOTTOM);
        outline(g, x, y, w, h, EDGE);
    }

    public static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color); g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color); g.fill(x + w - 1, y, x + w, y + h, color);
    }

    public static int blend(int from, int to, float ratio) {
        ratio = Mth.clamp(ratio, 0.0F, 1.0F);
        int a = Math.round(((from >>> 24) & 255) + (((to >>> 24) & 255) - ((from >>> 24) & 255)) * ratio);
        int r = Math.round(((from >>> 16) & 255) + (((to >>> 16) & 255) - ((from >>> 16) & 255)) * ratio);
        int gr = Math.round(((from >>> 8) & 255) + (((to >>> 8) & 255) - ((from >>> 8) & 255)) * ratio);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * ratio);
        return (a << 24) | (r << 16) | (gr << 8) | b;
    }
}
