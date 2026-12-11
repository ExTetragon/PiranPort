package com.lex0v0.piranport.client.gui.theme;

import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

// 全站权威海军蓝 GUI 主题与共享排版/控件原语：单一色板、三档法定字阶（1.0 / 0.75 / 0.625）、
// 统一斜切标题/页签/按钮/原地确认/胶囊/细轨滚动条/多标点避头尾换行与像素微图标。
public final class NavalGuiTheme {
    // ── 法定三档字阶 ──────────────────────────────────────────────────────────
    public static final float FONT_BODY = 1.0F;
    public static final float FONT_SMALL = 0.75F;
    public static final float FONT_MICRO = 0.625F;

    // ── 统一顶栏与交互常量 ────────────────────────────────────────────────────
    public static final int HELP_OFFSET_RIGHT = 19;
    public static final int HEADER_BTN_Y = 3;
    public static final int HEADER_BTN_H = 14;
    public static final int TOOLTIP_WRAP_CP = 20;
    public static final long DOUBLE_CLICK_MS = 350L;
    public static final long CONFIRM_WINDOW_MS = 3_000L;

    // ── 权威色板 ──────────────────────────────────────────────────────────────
    public static final int TEXT_MAIN = ManufacturingGuiStyle.TEXT;
    public static final int TEXT_MUTED = ManufacturingGuiStyle.MUTED;
    public static final int TEXT_DIM = 0xFF8AA7BC;
    public static final int TEXT_DISABLED = 0xFF6F879A;
    public static final int ACCENT_CYAN = ManufacturingGuiStyle.SELECTED;
    public static final int SELECTED_BRIGHT = 0xFF7FD9FF;
    public static final int CYAN = 0xFF78D8FF;
    public static final int OUTER_EDGE = ManufacturingGuiStyle.OUTER_EDGE;
    public static final int DIVIDER = ManufacturingGuiStyle.DIVIDER;
    public static final int SUB_DIVIDER = 0x525890B2;
    public static final int BAND_TINT = 0x9E0A1D2D;
    public static final int PILL_BG = 0xCC0D283C;
    public static final int TITLE_TOP = ManufacturingGuiStyle.TITLE_TOP;
    public static final int TITLE_BOTTOM = ManufacturingGuiStyle.TITLE_BOTTOM;
    public static final int BTN_HOVER_TOP = 0xFF567F9E;
    public static final int BTN_HOVER_BOTTOM = 0xFF335C7B;
    public static final int GOLD = 0xFFF2C96B;
    public static final int AMBER = 0xFFEDB05D;
    public static final int GREEN = 0xFF8ACB98;
    public static final int RED = 0xFFEC7979;
    public static final int RED_BG = 0xFF50313B;
    public static final int MERIT = 0xFFFF9AD5;
    public static final int EQUIP_PURPLE = 0xFFD19BFF;
    public static final int LOCKED_BAR = 0xFF4B6679;
    public static final int WARN_TOP = 0xFF7D3B3F;
    public static final int WARN_BOTTOM = 0xFF4F2327;
    public static final int WARN_EDGE = 0xFFC66B6F;
    public static final int CONFIRM_TOP = 0xFF9E6E20;
    public static final int CONFIRM_BOTTOM = 0xFF6B4712;
    public static final int CONFIRM_HOVER_TOP = 0xFFB37D26;
    public static final int CONFIRM_HOVER_BOTTOM = 0xFF7D5316;
    public static final int CONFIRM_HILITE = 0xFFE5BE67;
    public static final int CONFIRM_TEXT = 0xFFFFF5D8;

    private static final String NO_LINE_START = "。，！？、：；…~～”）】》.,!?:;)]";
    private static final String[] CHECK_GLYPH = {
            "....#",
            "...##",
            "#.##.",
            "###..",
            ".#..."
    };
    private static final String[] CROSS_GLYPH = {
            "#...#",
            ".#.#.",
            "..#..",
            ".#.#.",
            "#...#"
    };

    private NavalGuiTheme() {}

    public static void drawWindow(GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h) {
        if (w <= 4 || h <= 4) return;
        ManufacturingGuiStyle.backdrop(g, x, y, w, h);
        ManufacturingGuiStyle.outline(g, x, y, w, h, OUTER_EDGE);
    }

    public static int drawTitleBand(GuiGraphics g, Font font, NavalWindowStyle style, int x, int y, int windowWidth, Component title) {
        return drawTitleBand(g, font, style, x, y, windowWidth, 68, title);
    }

    public static int drawTitleBand(GuiGraphics g, Font font, NavalWindowStyle style, int x, int y, int windowWidth, int minEnd, Component title) {
        String text = title.getString();
        int end = ManufacturingGuiStyle.titleBand(g, x, y, windowWidth, Math.max(68, minEnd), font.width(text));
        g.drawString(font, text, x + 9, y + 6, TEXT_MAIN, false);
        return end;
    }

    public static int drawTitleBand(GuiGraphics g, Font font, NavalWindowStyle style, int x, int y, Component title) {
        return drawTitleBand(g, font, style, x, y, 276, title);
    }

    public static void drawPanel(GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h) {
        ManufacturingGuiStyle.frame(g, x, y, w, h);
    }

    public static void drawPreviewPanel(GuiGraphics g, NavalWindowStyle style, int x, int y, int w, int h) {
        ManufacturingGuiStyle.previewGrid(g, x, y, w, h);
    }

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

    public static void drawTab(
            GuiGraphics g, Font font, NavalWindowStyle style,
            int x, int y, int w, int h, Component label, boolean active, boolean hovered) {
        ManufacturingGuiStyle.drawTabShape(g, x, y, w, h, active, hovered, true);
        String txt = shorten(font, label.getString(), Math.max(0, w - 8));
        int tx = x + (w - font.width(txt)) / 2 + 1;
        int ty = y + (h - 8) / 2;
        g.drawString(font, txt, tx, ty, active ? TEXT_MAIN : TEXT_MUTED, false);
    }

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
        String txt = shorten(font, label.getString(), Math.max(0, w - 4));
        int tx = x + (w - font.width(txt)) / 2;
        int ty = y + (h - 8) / 2;
        g.drawString(font, txt, tx, ty, enabled ? TEXT_MAIN : TEXT_DISABLED, false);
    }

    // 统一暖琥珀色原地 3s 二次确认按钮（用于高价兑换、覆盖研修、注销港区、召回远征、解体/中断）。
    public static void drawConfirmButton(
            GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean hovered, float scale) {
        g.fillGradient(x, y, x + w, y + h,
                hovered ? CONFIRM_HOVER_TOP : CONFIRM_TOP,
                hovered ? CONFIRM_HOVER_BOTTOM : CONFIRM_BOTTOM);
        ManufacturingGuiStyle.outline(g, x, y, w, h, GOLD);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, CONFIRM_HILITE);
        String txt = shorten(font, label, Mth.floor(Math.max(0, w - 6) / scale));
        drawScaledCentered(g, font, txt, x + w / 2.0F, y + (h - 8.0F * scale) / 2.0F, scale, CONFIRM_TEXT, false);
    }

    // 统一高危操作警示按钮（常态红褐、禁用灰化）。
    public static void drawWarnButton(
            GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean hovered, boolean enabled) {
        int top = !enabled ? ManufacturingGuiStyle.DISABLED_TOP : (hovered ? 0xFF93474C : WARN_TOP);
        int bot = !enabled ? ManufacturingGuiStyle.DISABLED_BOTTOM : (hovered ? 0xFF612B30 : WARN_BOTTOM);
        g.fillGradient(x, y, x + w, y + h, top, bot);
        ManufacturingGuiStyle.outline(g, x, y, w, h, !enabled ? 0xFF2A465C : (hovered ? RED : WARN_EDGE));
        if (enabled) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFFD9878B);
        }
        String txt = shorten(font, label, Math.max(0, w - 4));
        drawCentered(g, font, txt, x + w / 2, y + (h - 8) / 2, enabled ? TEXT_MAIN : TEXT_DISABLED);
    }

    // 统一分段筛选签（默认 h=14、间距 2px、带悬浮提亮与亮青激活框）。
    public static void drawSegTab(
            GuiGraphics g, Font font, int x, int y, int w, int h,
            String label, boolean active, boolean hovered, float scale) {
        g.fillGradient(x, y, x + w, y + h,
                active ? TITLE_TOP : (hovered ? 0xFF2D506A : ManufacturingGuiStyle.DISABLED_TOP),
                active ? TITLE_BOTTOM : (hovered ? 0xFF1C3A52 : ManufacturingGuiStyle.DISABLED_BOTTOM));
        ManufacturingGuiStyle.outline(g, x, y, w, h, active ? ACCENT_CYAN : 0xFF335B74);
        String txt = shorten(font, label, Mth.floor(Math.max(0, w - 4) / scale));
        drawScaledCentered(g, font, txt, x + w / 2.0F, y + (h - 8.0F * scale) / 2.0F, scale,
                active ? TEXT_MAIN : TEXT_MUTED, false);
    }

    // 统一顶栏 14px 闭合余额/配额锚点胶囊（含悬停描边提亮）。
    public static void drawAnchorPill(
            GuiGraphics g, Font font, int x, int y, int w, int h,
            String rightText, int bgColor, int borderColor, int hoverBorderColor, int textColor, boolean hovered) {
        g.fill(x, y, x + w, y + h, bgColor);
        ManufacturingGuiStyle.outline(g, x, y, w, h, hovered ? hoverBorderColor : borderColor);
        g.drawString(font, rightText, x + w - 3 - font.width(rightText), y + (h - 8) / 2, textColor, false);
    }

    // 统一 4px 细轨滚动条（2px 滑块、悬浮提亮 #A5CFE9、最小高 16px）。
    public static void drawThinRail(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll, boolean hovered) {
        g.fill(x, y, x + 4, y + h, 0x70061420);
        if (total > visible) {
            int thumbH = thinRailThumbHeight(h, total, visible);
            int thumbY = y + thinRailThumbOffset(h, thumbH, total - visible, scroll);
            g.fill(x + 1, thumbY, x + 3, thumbY + thumbH, hovered ? 0xFFA5CFE9 : 0xFF6B9BB9);
        } else if (h > 2) {
            g.fill(x + 1, y + 1, x + 3, y + h - 1, 0xFF345B75);
        }
    }

    public static int thinRailThumbHeight(int trackH, int total, int visible) {
        if (total <= visible || total <= 0) return trackH;
        return Math.max(16, Math.round(trackH * (visible / (float) total)));
    }

    public static int thinRailThumbOffset(int trackH, int thumbH, int maxScroll, int scroll) {
        if (maxScroll <= 0 || trackH <= thumbH) return 0;
        return Math.round((trackH - thumbH) * (Mth.clamp(scroll, 0, maxScroll) / (float) maxScroll));
    }

    public static void drawSlot(GuiGraphics g, int x, int y) {
        ManufacturingGuiStyle.slot(g, x, y);
    }

    public static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
        ManufacturingGuiStyle.outline(g, x, y, w, h, color);
    }

    public static void fillElevated(GuiGraphics g, int x1, int y1, int x2, int y2, int color, float z) {
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, z);
        g.fill(x1, y1, x2, y2, color);
        g.pose().popPose();
    }

    public static void drawCentered(GuiGraphics g, Font font, String text, int cx, int y, int color) {
        g.drawString(font, text, cx - font.width(text) / 2, y, color, false);
    }

    public static void drawScaledString(GuiGraphics g, Font font, String text, float x, float y, float scale, int color, boolean halo) {
        if (scale == 1.0F && !halo) {
            g.drawString(font, text, Math.round(x), Math.round(y), color, false);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        if (scale != 1.0F) g.pose().scale(scale, scale, 1.0F);
        if (halo) drawTextHalo(g, font, text, 0, 0);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    public static void drawScaledRight(GuiGraphics g, Font font, String text, float rightX, float y, float scale, int color) {
        if (scale == 1.0F) {
            g.drawString(font, text, Math.round(rightX) - font.width(text), Math.round(y), color, false);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(rightX, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(font, text, -font.width(text), 0, color, false);
        g.pose().popPose();
    }

    public static void drawScaledCentered(GuiGraphics g, Font font, String text, float cx, float y, float scale, int color, boolean halo) {
        if (scale == 1.0F && !halo) {
            g.drawString(font, text, Math.round(cx) - font.width(text) / 2, Math.round(y), color, false);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(cx, y, 0.0F);
        if (scale != 1.0F) g.pose().scale(scale, scale, 1.0F);
        int tx = -font.width(text) / 2;
        if (halo) drawTextHalo(g, font, text, tx, 0);
        g.drawString(font, text, tx, 0, color, false);
        g.pose().popPose();
    }

    public static void drawCornerBadge(GuiGraphics g, Font font, float rightX, float topY, String text, int color) {
        g.pose().pushPose();
        g.pose().translate(rightX, topY, 220.0F);
        g.pose().scale(FONT_MICRO, FONT_MICRO, 1.0F);
        int tx = -font.width(text);
        drawTextHalo(g, font, text, tx, 0);
        g.drawString(font, text, tx, 0, color, false);
        g.pose().popPose();
    }

    private static void drawTextHalo(GuiGraphics g, Font font, String text, int x, int y) {
        int bg = 0xE6060F17;
        g.drawString(font, text, x - 1, y, bg, false);
        g.drawString(font, text, x + 1, y, bg, false);
        g.drawString(font, text, x, y - 1, bg, false);
        g.drawString(font, text, x, y + 1, bg, false);
    }

    public static void drawChevronRight(GuiGraphics g, int x, int y, int color) {
        for (int r = 0; r < 5; r++) {
            int w = 3 - Math.abs(r - 2);
            g.fill(x, y + r, x + w, y + r + 1, color);
        }
    }

    public static void drawChevronLeft(GuiGraphics g, int x, int y, int color) {
        for (int r = 0; r < 5; r++) {
            int w = 3 - Math.abs(r - 2);
            g.fill(x + 3 - w, y + r, x + 3, y + r + 1, color);
        }
    }

    public static void drawChevronDown(GuiGraphics g, int x, int y, int color) {
        for (int r = 0; r < 3; r++) {
            g.fill(x + r, y + r, x + 5 - r, y + r + 1, color);
        }
    }

    public static void drawCheck(GuiGraphics g, int x, int y, int color) {
        drawBitmap(g, x, y, CHECK_GLYPH, color);
    }

    public static void drawCross(GuiGraphics g, int x, int y, int color) {
        drawBitmap(g, x, y, CROSS_GLYPH, color);
    }

    public static void drawBitmap(GuiGraphics g, int x, int y, String[] glyph, int color) {
        for (int r = 0; r < glyph.length; r++) {
            String row = glyph[r];
            for (int c = 0; c < row.length(); c++) {
                if (row.charAt(c) == '#') {
                    g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
                }
            }
        }
    }

    public static String shorten(Font font, String text, int maxW) {
        if (text == null || text.isEmpty() || maxW <= 0) return "";
        if (font.width(text) <= maxW) return text;
        int ellipsisW = font.width("…");
        if (maxW <= ellipsisW) return "";
        return font.plainSubstrByWidth(text, maxW - ellipsisW) + "…";
    }

    public static boolean hasCjk(String raw) {
        return raw != null && raw.codePoints().anyMatch(cp -> cp >= 0x2E80);
    }

    // 统一中英文换行：中文严格多标点避头点，英文委派 Font.split 按词折行。
    public static List<String> wrapText(Font font, String raw, int maxW, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (raw == null || raw.isEmpty() || maxW <= 0 || maxLines <= 0) return lines;
        if (!hasCjk(raw)) {
            var split = font.split(Component.literal(raw), maxW);
            for (int i = 0; i < Math.min(maxLines, split.size()); i++) {
                StringBuilder sb = new StringBuilder();
                split.get(i).accept((idx, style, cp) -> {
                    sb.appendCodePoint(cp);
                    return true;
                });
                String line = sb.toString();
                if (i == maxLines - 1 && split.size() > maxLines) {
                    line = shorten(font, line, maxW);
                }
                lines.add(line);
            }
            return lines;
        }
        StringBuilder cur = new StringBuilder();
        boolean truncated = false;
        for (int i = 0; i < raw.length(); ) {
            int cp = raw.codePointAt(i);
            int len = Character.charCount(cp);
            String ch = raw.substring(i, i + len);
            i += len;
            if ("\n".equals(ch)) {
                lines.add(cur.toString());
                cur.setLength(0);
                if (lines.size() == maxLines) {
                    truncated = i < raw.length();
                    break;
                }
                continue;
            }
            if (cur.isEmpty() || font.width(cur + ch) <= maxW) {
                cur.append(ch);
            } else if (NO_LINE_START.contains(ch)) {
                int cut = cur.length();
                while (cut > 0) {
                    int prev = cur.offsetByCodePoints(cut, -1);
                    if (!NO_LINE_START.contains(cur.substring(prev, cut))) break;
                    cut = prev;
                }
                if (cut > 0) {
                    int anchor = cur.offsetByCodePoints(cut, -1);
                    if (anchor > 0) {
                        String carry = cur.substring(anchor) + ch;
                        lines.add(cur.substring(0, anchor));
                        cur.setLength(0);
                        if (lines.size() == maxLines) {
                            truncated = true;
                            break;
                        }
                        cur.append(carry);
                        continue;
                    }
                }
                cur.append(ch);
            } else {
                lines.add(cur.toString());
                cur.setLength(0);
                if (lines.size() == maxLines) {
                    truncated = true;
                    break;
                }
                cur.append(ch);
            }
        }
        if (!cur.isEmpty() && lines.size() < maxLines) {
            lines.add(cur.toString());
        }
        if (truncated && !lines.isEmpty()) {
            int last = lines.size() - 1;
            lines.set(last, shorten(font, lines.get(last) + "…", maxW));
        }
        return lines;
    }

    public static List<Component> wrapTooltipLines(String raw, ChatFormatting color) {
        return wrapTooltipLines(raw, TOOLTIP_WRAP_CP, color);
    }

    public static List<Component> wrapTooltipLines(String raw, int maxCp, ChatFormatting color) {
        List<Component> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        if (!hasCjk(raw)) {
            out.add(Component.literal(raw).withStyle(color));
            return out;
        }
        for (int i = 0; i < raw.length(); ) {
            int take = Math.min(maxCp, raw.codePointCount(i, raw.length()));
            int end = raw.offsetByCodePoints(i, take);
            out.add(Component.literal(raw.substring(i, end)).withStyle(color));
            i = end;
        }
        return out;
    }

    public static int blend(int from, int to, float ratio) {
        return ManufacturingGuiStyle.blend(from, to, ratio);
    }
}
