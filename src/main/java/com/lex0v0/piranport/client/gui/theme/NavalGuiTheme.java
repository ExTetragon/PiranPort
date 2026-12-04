package com.lex0v0.piranport.client.gui.theme;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 解耦式任意尺寸海军蓝 GUI 渲染引擎：直接复用 1547×1016 高精底图（4× 细节）并以完全 UV 连续的标准九宫格（对齐 ManufacturingGuiStyle.backdrop）绘制，
// 四角保留 45×45 原始比例技术线纹、四边与中央无缝连续衔接，所有标题带、凹框、按钮、页签、列表行与物品槽严格对齐 GUI-风格规范.md。
public final class NavalGuiTheme {
    private static final ResourceLocation HIGHRES_BACKDROP =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/manufacturing_background.png");
    private static final int SRC_W = 384;
    private static final int SRC_H = 252;
    private static final int SRC_TRIM = 3;
    private static final int SRC_SIDE = 48;
    private static final int CORNER_PX = SRC_SIDE - SRC_TRIM; // 45 逻辑像素四角原比例保留
    private static final int FRAME_W = 1;

    public static final int TEXT_MAIN = ManufacturingGuiStyle.TEXT;
    public static final int TEXT_MUTED = ManufacturingGuiStyle.MUTED;
    public static final int ACCENT_CYAN = ManufacturingGuiStyle.SELECTED;
    public static final int OUTER_EDGE = 0xFF397FA6;
    public static final int DIVIDER = ManufacturingGuiStyle.DIVIDER;
    public static final int TITLE_TOP = 0xFF2C83B9;
    public static final int TITLE_BOTTOM = 0xFF165180;
    public static final int BTN_HOVER_TOP = 0xFF567F9E;
    public static final int BTN_HOVER_BOTTOM = 0xFF335C7B;

    private NavalGuiTheme() {}

    // 绘制任意 W × H 高精度海军蓝主窗口：严格复用 ManufacturingGuiStyle.backdrop 的 UV 连续九宫格，
    // 相邻切片 UV 边界首尾重合，彻底消除接缝断层并保留四角 45×45 船坞技术线纹。
    public static void drawWindow(GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h) {
        if (w <= 4 || h <= 4) return;
        int innerW = w - FRAME_W * 2;
        int innerH = h - FRAME_W * 2;
        int sideX = Math.min(CORNER_PX, innerW / 2);
        int sideY = Math.min(CORNER_PX, innerH / 2);

        int[] sourceX = {SRC_TRIM, SRC_TRIM + sideX, SRC_W - SRC_TRIM - sideX, SRC_W - SRC_TRIM};
        int[] sourceY = {SRC_TRIM, SRC_TRIM + sideY, SRC_H - SRC_TRIM - sideY, SRC_H - SRC_TRIM};
        int[] targetX = {FRAME_W, FRAME_W + sideX, w - FRAME_W - sideX, w - FRAME_W};
        int[] targetY = {FRAME_W, FRAME_W + sideY, h - FRAME_W - sideY, h - FRAME_W};

        for (int row = 0; row < 3; row++) {
            int dh = targetY[row + 1] - targetY[row];
            int vh = sourceY[row + 1] - sourceY[row];
            if (dh <= 0 || vh <= 0) continue;
            for (int col = 0; col < 3; col++) {
                int dw = targetX[col + 1] - targetX[col];
                int uw = sourceX[col + 1] - sourceX[col];
                if (dw <= 0 || uw <= 0) continue;
                g.blit(HIGHRES_BACKDROP,
                        x + targetX[col], y + targetY[row],
                        dw, dh,
                        (float) sourceX[col], (float) sourceY[row],
                        uw, vh,
                        SRC_W, SRC_H);
            }
        }

        // 1px 标准外缘结构线
        ManufacturingGuiStyle.outline(g, x, y, w, h, OUTER_EDGE);
    }

    // 严格复用开发工厂蓝色斜切标题带：紧贴外框内侧第 1px、63.435° 右斜切 + 3px 暗边过渡 + 全宽细蓝分割线。
    public static int drawTitleBand(GuiGraphics g, Font font, NavalWindowStyle style, int x, int y, int windowWidth, Component title) {
        String text = title.getString();
        int textWidth = font.width(text);
        int end = Math.clamp(textWidth + 26, 68, Math.max(72, windowWidth - 68));
        for (int row = 0; row < 18; row++) {
            int right = x + end - row / 2;
            g.fill(x + FRAME_W, y + FRAME_W + row, right, y + FRAME_W + row + 1,
                    blend(TITLE_TOP, TITLE_BOTTOM, row / 17.0F));
            g.fill(right, y + FRAME_W + row, right + 3, y + FRAME_W + row + 1, 0xFF102F49);
        }
        g.fill(x + FRAME_W, y + 19, x + windowWidth - FRAME_W, y + 20, 0xFF2888B9);
        g.drawString(font, text, x + 9, y + 6, TEXT_MAIN, false);
        return end;
    }

    public static int drawTitleBand(GuiGraphics g, Font font, NavalWindowStyle style, int x, int y, Component title) {
        return drawTitleBand(g, font, style, x, y, 276, title);
    }

    // 净底凹框（对齐 ManufacturingGuiStyle.frame）。
    public static void drawPanel(GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h) {
        ManufacturingGuiStyle.frame(g, x, y, w, h);
    }

    // 带船坞同款 8px 细青蓝网格的预览凹框。
    public static void drawPreviewPanel(GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h) {
        ManufacturingGuiStyle.frame(g, x, y, w, h);
        for (int col = 4; col < w - 3; col += 8) {
            g.fill(x + col, y + 3, x + col + 1, y + h - 3, 0xFF1D3E53);
        }
        for (int row = 4; row < h - 3; row += 8) {
            g.fill(x + 3, y + row, x + w - 3, y + row + 1, 0xFF1D3E53);
        }
    }

    // 凸起金属感列表行（对齐 ManufacturingGuiStyle.listRow，任意宽高）。
    public static void drawListRow(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h, boolean selected, boolean hovered) {
        drawListRow(g, style, x, y, w, h, true, selected, hovered);
    }

    public static void drawListRow(
            GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h,
            boolean available, boolean selected, boolean hovered) {
        int top = !available ? ManufacturingGuiStyle.DISABLED_TOP
                : (hovered ? BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP);
        int bot = !available ? ManufacturingGuiStyle.DISABLED_BOTTOM
                : (hovered ? BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM);
        g.fillGradient(x, y, x + w, y + h, top, bot);
        if (available) {
            g.fill(x, y, x + w, y + 1, hovered ? 0xFF7CA4BE : 0xFF6B8CA3);
            g.fill(x, y, x + 1, y + h, 0xFF587E98);
        }
        int edge = selected ? ACCENT_CYAN : (hovered && available ? 0xFF58A6C8 : ManufacturingGuiStyle.EDGE);
        ManufacturingGuiStyle.outline(g, x, y, w, h, edge);
    }

    // 63.435° 顶部斜切页签（对齐 ManufacturingGuiStyle.tab）。
    public static void drawTab(
            GuiGraphics g, Font font, NavalWindowStyle style,
            int x, int y, int w, int h, Component label, boolean active, boolean hovered) {
        for (int row = 0; row < h; row++) {
            int notch = Math.max(0, 4 - row / 2);
            g.fill(x + notch, y + row, x + w, y + row + 1, active ? ACCENT_CYAN : OUTER_EDGE);
            if (row > 0 && row < h - 1) {
                int top = active ? TITLE_TOP : (hovered ? 0xFF325D7C : 0xFF284B65);
                int bot = active ? TITLE_BOTTOM : (hovered ? 0xFF1D3E58 : 0xFF173147);
                g.fill(x + notch + 1, y + row, x + w - 1, y + row + 1, blend(top, bot, row / (float) (h - 1)));
            }
        }
        String txt = label.getString();
        int tx = x + (w - font.width(txt)) / 2 + 1;
        int ty = y + (h - 8) / 2;
        g.drawString(font, txt, tx, ty, active ? TEXT_MAIN : TEXT_MUTED, false);
    }

    // 金属渐变按钮（对齐 ManufacturingGuiStyle.button）。
    public static void drawButton(
            GuiGraphics g, Font font, NavalWindowStyle style,
            int x, int y, int w, int h, Component label, boolean hovered, boolean enabled, boolean accent) {
        int top = !enabled ? ManufacturingGuiStyle.DISABLED_TOP
                : (accent ? (hovered ? 0xFF3594CC : TITLE_TOP) : (hovered ? BTN_HOVER_TOP : ManufacturingGuiStyle.BUTTON_TOP));
        int bot = !enabled ? ManufacturingGuiStyle.DISABLED_BOTTOM
                : (accent ? (hovered ? 0xFF1D6296 : TITLE_BOTTOM) : (hovered ? BTN_HOVER_BOTTOM : ManufacturingGuiStyle.BUTTON_BOTTOM));
        g.fillGradient(x, y, x + w, y + h, top, bot);
        int border = !enabled ? 0xFF2A465C : ((hovered || accent) ? ACCENT_CYAN : ManufacturingGuiStyle.EDGE);
        ManufacturingGuiStyle.outline(g, x, y, w, h, border);
        if (enabled) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, accent ? 0xFF56B4E6 : 0xFF658BA5);
        }
        String txt = label.getString();
        int tx = x + (w - font.width(txt)) / 2;
        int ty = y + (h - 8) / 2;
        g.drawString(font, txt, tx, ty, enabled ? TEXT_MAIN : 0xFF6F879A, false);
    }

    // 标准 3D 凹槽物品格（对齐 ManufacturingGuiStyle.slot）。
    public static void drawSlot(GuiGraphics g, int x, int y) {
        ManufacturingGuiStyle.slot(g, x, y);
    }

    public static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
        ManufacturingGuiStyle.outline(g, x, y, w, h, color);
    }

    private static int blend(int from, int to, float ratio) {
        ratio = Mth.clamp(ratio, 0.0F, 1.0F);
        int a = Math.round(((from >>> 24) & 255) + (((to >>> 24) & 255) - ((from >>> 24) & 255)) * ratio);
        int r = Math.round(((from >>> 16) & 255) + (((to >>> 16) & 255) - ((from >>> 16) & 255)) * ratio);
        int gr = Math.round(((from >>> 8) & 255) + (((to >>> 8) & 255) - ((from >>> 8) & 255)) * ratio);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * ratio);
        return (a << 24) | (r << 16) | (gr << 8) | b;
    }
}
