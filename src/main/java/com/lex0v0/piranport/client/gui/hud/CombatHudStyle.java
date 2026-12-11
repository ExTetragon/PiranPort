package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

// 战斗 HUD 与战术轮盘共享视觉常量（方案 A：烟熏石墨 × 象牙白 × 信号琥珀）及 RenderType.gui 矢量图元绘制助手。
public final class CombatHudStyle {
    // 核心中性基底与线框（仅潜航余氧与水下声呐保留极少量冷青作水介质物理语义）
    public static final int PANEL_BG = 0xB8141619;
    public static final int PANEL_BG_DARK = 0xD4101215;
    public static final int PANEL_BG_HEADER_L = 0x6E141619;
    public static final int PANEL_BG_HEADER_R = 0xBE141619;
    public static final int TRACK_BG = 0xC80A0B0D;
    public static final int HAIRLINE = 0x2AFFFFFF;
    public static final int HAIRLINE_STRONG = 0x52FFFFFF;
    public static final int OUTLINE_DARK = 0xC60A0C0E;

    // 武器槽基底
    public static final int SLOT_IDLE = 0xA0121418;
    public static final int SLOT_SALVO = 0xB4242018;
    public static final int SLOT_FOCUS = 0xD22E2618;
    public static final int SLOT_BLOCKED = 0xC83A1418;
    public static final int RELOAD_CURTAIN = 0x8C080A0C;
    public static final int NO_AMMO_SHADE = 0x7A000000;

    // 文字与语义色
    public static final int TEXT_MAIN = 0xFFF2F3F5;
    public static final int TEXT_DIM = 0xFFA8AEB6;
    public static final int TEXT_MUTED = 0xFF7B818A;
    public static final int ACCENT = 0xFFF2B84B;
    public static final int ACCENT_SOFT = 0xA8F2B84B;
    public static final int ACCENT_FILL = 0x2CF2B84B;
    public static final int ACCENT_TIP = 0xF5FFF8E0;
    public static final int READY = 0xFF5CE09A;
    public static final int WARN = 0xFFF5A63E;
    public static final int DANGER = 0xFFEF5350;
    public static final int DANGER_TEXT = 0xFFFF8682;
    public static final int DANGER_BG = 0xC82C1012;
    public static final int DANGER_SOFT = 0xB0EF5350;
    public static final int OFF_ANGLE = 0xFFC98BFF;
    public static final int WATER_SEM = 0xFF5ED7E5;
    public static final int WATER_BRACKET = 0xEE5ED7E5;
    public static final int BVR_COLOR = 0xEED6E2EC;
    public static final int SHELL_HE = 0xFFF49E48;
    public static final int SHELL_AP = 0xFFDEE4EC;
    public static final int SHELL_AA = 0xFF76DEA8;
    public static final int SLOT_READY_IDLE = 0xFFAEC0CF;

    // 键帽与轮盘专用
    public static final int KEYCAP_BG = 0x24FFFFFF;
    public static final int KEYCAP_BD = 0x58FFFFFF;
    public static final int WHEEL_IDLE = 0xC2121418;
    public static final int WHEEL_ACTIVE = 0xD62C261A;
    public static final int WHEEL_HOVER = 0xEC46371E;
    public static final int WHEEL_CENTER = 0xDE0F1114;
    public static final int WHEEL_RIM = 0x42FFFFFF;

    public static final float FONT_SMALL = 0.75F;
    public static final float FONT_MICRO = 0.625F;

    private CombatHudStyle() {}

    public static int withAlphaMul(int argb, float mul) {
        int baseA = (argb >>> 24) & 0xFF;
        int outA = Math.clamp(Math.round(baseA * Mth.clamp(mul, 0.0F, 1.0F)), 0, 255);
        return (outA << 24) | (argb & 0x00FFFFFF);
    }

    public static int withAlpha(int argb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    public static void outline(GuiGraphics g, int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + 1, argb);
        if (h > 1) {
            g.fill(x, y + h - 1, x + w, y + h, argb);
        }
        if (h > 2) {
            g.fill(x, y + 1, x + 1, y + h - 1, argb);
            if (w > 1) {
                g.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
            }
        }
    }

    public static void fillHGradient(GuiGraphics g, float x, float y, float w, float h, int leftArgb, int rightArgb) {
        if (w <= 0.0F || h <= 0.0F) return;
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int la = (leftArgb >>> 24) & 0xFF, lr = (leftArgb >>> 16) & 0xFF, lg = (leftArgb >>> 8) & 0xFF, lb = leftArgb & 0xFF;
        int ra = (rightArgb >>> 24) & 0xFF, rr = (rightArgb >>> 16) & 0xFF, rg = (rightArgb >>> 8) & 0xFF, rb = rightArgb & 0xFF;
        // 屏幕坐标系 +Y 向下，保持正面缠绕避免背面剔除。
        vc.addVertex(mat, x, y, 0.0F).setColor(lr, lg, lb, la);
        vc.addVertex(mat, x, y + h, 0.0F).setColor(lr, lg, lb, la);
        vc.addVertex(mat, x + w, y + h, 0.0F).setColor(rr, rg, rb, ra);
        vc.addVertex(mat, x + w, y, 0.0F).setColor(rr, rg, rb, ra);
    }

    public static void drawArcSector(GuiGraphics g, float cx, float cy, float innerR, float outerR,
                                     double startRad, double endRad, int argb) {
        if (outerR <= innerR || Math.abs(endRad - startRad) < 1.0E-4 || (argb >>> 24) == 0) return;
        double a0 = Math.min(startRad, endRad);
        double a1 = Math.max(startRad, endRad);
        int segs = Math.max(8, (int) Math.ceil((a1 - a0) / 0.11));
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int a = (argb >>> 24) & 0xFF, r = (argb >>> 16) & 0xFF, gr = (argb >>> 8) & 0xFF, b = argb & 0xFF;
        for (int i = 0; i < segs; i++) {
            double t0 = Mth.lerp((double) i / segs, a0, a1);
            double t1 = Mth.lerp((double) (i + 1) / segs, a0, a1);
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0);
            float c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            vc.addVertex(mat, cx + c0 * innerR, cy + s0 * innerR, 0.0F).setColor(r, gr, b, a);
            vc.addVertex(mat, cx + c1 * innerR, cy + s1 * innerR, 0.0F).setColor(r, gr, b, a);
            vc.addVertex(mat, cx + c1 * outerR, cy + s1 * outerR, 0.0F).setColor(r, gr, b, a);
            vc.addVertex(mat, cx + c0 * outerR, cy + s0 * outerR, 0.0F).setColor(r, gr, b, a);
        }
    }

    public static void drawLine(GuiGraphics g, float x0, float y0, float x1, float y1, float halfWidth, int argb) {
        if ((argb >>> 24) == 0) return;
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1.0E-3F) return;
        float nx = -dy / len * halfWidth;
        float ny = dx / len * halfWidth;
        emitQuad(g, x0 - nx, y0 - ny, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, argb);
    }

    public static void drawOutlinedLine(GuiGraphics g, float x0, float y0, float x1, float y1,
                                        float halfWidth, int color, int outlineColor) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1.0E-3F) return;
        float ex = dx / len * 0.7F;
        float ey = dy / len * 0.7F;
        drawLine(g, x0 - ex, y0 - ey, x1 + ex, y1 + ey, halfWidth + 0.75F, outlineColor);
        drawLine(g, x0, y0, x1, y1, halfWidth, color);
    }

    public static void drawTriangle(GuiGraphics g, float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
        if ((argb >>> 24) == 0) return;
        // 统一转为 +Y 向下屏幕空间的正面缠绕顺序（叉积 < 0）。
        float cross = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
        if (cross > 0.0F) {
            float tx = x1, ty = y1;
            x1 = x2;
            y1 = y2;
            x2 = tx;
            y2 = ty;
        }
        emitQuad(g, x0, y0, x1, y1, x2, y2, x2, y2, argb);
    }

    public static void emitQuad(GuiGraphics g, float x0, float y0, float x1, float y1,
                                float x2, float y2, float x3, float y3, int argb) {
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int a = (argb >>> 24) & 0xFF, r = (argb >>> 16) & 0xFF, gr = (argb >>> 8) & 0xFF, b = argb & 0xFF;
        vc.addVertex(mat, x0, y0, 0.0F).setColor(r, gr, b, a);
        vc.addVertex(mat, x1, y1, 0.0F).setColor(r, gr, b, a);
        vc.addVertex(mat, x2, y2, 0.0F).setColor(r, gr, b, a);
        vc.addVertex(mat, x3, y3, 0.0F).setColor(r, gr, b, a);
    }

    public static void drawOutlinedDiamond(GuiGraphics g, float cx, float cy, float r, int color, boolean dashed) {
        float[][] corners = {{cx, cy - r}, {cx + r, cy}, {cx, cy + r}, {cx - r, cy}};
        for (int i = 0; i < 4; i++) {
            float[] a = corners[i];
            float[] b = corners[(i + 1) & 3];
            if (dashed) {
                float mx1 = Mth.lerp(0.32F, a[0], b[0]), my1 = Mth.lerp(0.32F, a[1], b[1]);
                float mx2 = Mth.lerp(0.68F, a[0], b[0]), my2 = Mth.lerp(0.68F, a[1], b[1]);
                drawOutlinedLine(g, a[0], a[1], mx1, my1, 0.65F, color, OUTLINE_DARK);
                drawOutlinedLine(g, mx2, my2, b[0], b[1], 0.65F, color, OUTLINE_DARK);
            } else {
                drawOutlinedLine(g, a[0], a[1], b[0], b[1], 0.65F, color, OUTLINE_DARK);
            }
        }
    }

    public static void drawCornerBrackets(GuiGraphics g, float cx, float cy, float rx, float ry, float len, int color) {
        int dark = withAlphaMul(OUTLINE_DARK, ((color >>> 24) & 0xFF) / 255.0F);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                float px = cx + sx * rx;
                float py = cy + sy * ry;
                drawOutlinedLine(g, px, py, px - sx * len, py, 0.55F, color, dark);
                drawOutlinedLine(g, px, py, px, py - sy * len, 0.55F, color, dark);
            }
        }
    }

    // 实心锐角燕尾箭标（hollow=true 时绘空心双翼 V 标用于未跟踪 BVR 兜底方位）。
    public static void drawBearingArrow(GuiGraphics g, float cx, float cy, float angleRad, int color, boolean hollow) {
        float cos = (float) Math.cos(angleRad);
        float sin = (float) Math.sin(angleRad);
        float tipX = cx + cos * 6.5F, tipY = cy + sin * 6.5F;
        float leftX = cx - cos * 4.2F - sin * 4.8F, leftY = cy - sin * 4.2F + cos * 4.8F;
        float rightX = cx - cos * 4.2F + sin * 4.8F, rightY = cy - sin * 4.2F - cos * 4.8F;
        float notchX = cx - cos * 1.8F, notchY = cy - sin * 1.8F;
        if (hollow) {
            drawOutlinedLine(g, tipX, tipY, leftX, leftY, 0.7F, color, OUTLINE_DARK);
            drawOutlinedLine(g, tipX, tipY, rightX, rightY, 0.7F, color, OUTLINE_DARK);
            drawLine(g, leftX, leftY, notchX, notchY, 0.45F, withAlphaMul(color, 0.55F));
            drawLine(g, rightX, rightY, notchX, notchY, 0.45F, withAlphaMul(color, 0.55F));
        } else {
            drawOutlinedLine(g, tipX, tipY, leftX, leftY, 0.85F, OUTLINE_DARK, OUTLINE_DARK);
            drawOutlinedLine(g, tipX, tipY, rightX, rightY, 0.85F, OUTLINE_DARK, OUTLINE_DARK);
            drawTriangle(g, tipX, tipY, leftX, leftY, notchX, notchY, color);
            drawTriangle(g, tipX, tipY, notchX, notchY, rightX, rightY, color);
        }
    }

    public static void drawFireModeGlyph(GuiGraphics g, float cx, float cy, FireMode mode, int color, float s) {
        switch (mode) {
            case SALVO -> {
                for (float dx : new float[]{-4.5F * s, 0.0F, 4.5F * s}) {
                    drawMiniUpArrow(g, cx + dx, cy, 4.2F * s, 2.0F * s, 0.65F * s, color);
                }
            }
            case RIPPLE -> {
                drawMiniUpArrow(g, cx - 4.5F * s, cy + 2.2F * s, 3.2F * s, 1.9F * s, 0.65F * s, color);
                drawMiniUpArrow(g, cx, cy, 3.2F * s, 1.9F * s, 0.65F * s, color);
                drawMiniUpArrow(g, cx + 4.5F * s, cy - 2.2F * s, 3.2F * s, 1.9F * s, 0.65F * s, color);
            }
            case SINGLE -> drawMiniUpArrow(g, cx, cy, 4.8F * s, 2.6F * s, 0.85F * s, color);
        }
    }

    public static void drawFighterModeGlyph(GuiGraphics g, float cx, float cy, AircraftTacticalMode mode, int color, float s) {
        switch (mode) {
            case CAP -> {
                // 巡航制空：双翼圆弧 + 中心点
                drawArcSector(g, cx, cy, 3.8F * s, 5.0F * s, -Math.PI * 0.85, -Math.PI * 0.15, color);
                drawArcSector(g, cx, cy, 3.8F * s, 5.0F * s, Math.PI * 0.15, Math.PI * 0.85, color);
                drawArcSector(g, cx, cy, 0.0F, 1.5F * s, 0.0, Math.PI * 2.0, color);
            }
            case ESCORT -> drawGuardShieldGlyph(g, cx, cy, color, s);
            case STRAFE -> {
                // 俯冲扫射：向下斜掠双轨箭
                drawLine(g, cx - 3.6F * s, cy - 3.6F * s, cx + 2.4F * s, cy + 2.4F * s, 0.7F * s, color);
                drawTriangle(g, cx + 4.4F * s, cy + 4.4F * s, cx + 0.6F * s, cy + 3.6F * s, cx + 3.6F * s, cy + 0.6F * s, color);
                drawLine(g, cx + 0.2F * s, cy - 4.4F * s, cx + 4.2F * s, cy - 0.4F * s, 0.55F * s, withAlphaMul(color, 0.75F));
            }
        }
    }

    public static void drawGuardShieldGlyph(GuiGraphics g, float cx, float cy, int color, float s) {
        float[][] pts = {
                {cx, cy - 5.2F * s},
                {cx + 4.4F * s, cy - 2.8F * s},
                {cx + 3.4F * s, cy + 2.0F * s},
                {cx, cy + 5.2F * s},
                {cx - 3.4F * s, cy + 2.0F * s},
                {cx - 4.4F * s, cy - 2.8F * s}
        };
        int fill = withAlphaMul(color, 0.26F);
        for (int i = 0; i < pts.length; i++) {
            float[] a = pts[i];
            float[] b = pts[(i + 1) % pts.length];
            drawTriangle(g, cx, cy, a[0], a[1], b[0], b[1], fill);
            drawLine(g, a[0], a[1], b[0], b[1], 0.65F * s, color);
        }
    }

    public static void drawRecallGlyph(GuiGraphics g, float cx, float cy, int color, float s) {
        drawArcSector(g, cx, cy, 3.2F * s, 4.5F * s, -Math.PI * 0.4, Math.PI * 1.1, color);
        drawTriangle(g, cx - 4.8F * s, cy - 0.2F * s, cx - 1.6F * s, cy - 2.2F * s, cx - 2.0F * s, cy + 1.8F * s, color);
    }

    private static void drawMiniUpArrow(GuiGraphics g, float x, float cy, float halfStem, float headHalfW, float halfW, int color) {
        float shaftTop = cy - halfStem + headHalfW * 0.9F;
        drawLine(g, x, cy + halfStem, x, shaftTop, halfW, color);
        drawTriangle(g, x, cy - halfStem - headHalfW * 0.6F, x - headHalfW, shaftTop + 0.4F, x + headHalfW, shaftTop + 0.4F, color);
    }

    public static int drawKeycap(GuiGraphics g, Font font, int x, int y, String label) {
        int textW = Math.ceilDiv(Math.round(font.width(label) * FONT_MICRO), 1);
        int w = textW + 6;
        int h = 9;
        g.fill(x, y, x + w, y + h, KEYCAP_BG);
        outline(g, x, y, w, h, KEYCAP_BD);
        drawScaledString(g, font, label, x + (w - textW) * 0.5F, y + 2.0F, FONT_MICRO, TEXT_MAIN, false);
        return w;
    }

    public static void drawScaledString(GuiGraphics g, Font font, String text, float x, float y,
                                        float scale, int color, boolean shadow) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(font, text, 0, 0, color, shadow);
        g.pose().popPose();
    }

    public static void drawCenteredScaledString(GuiGraphics g, Font font, String text, float cx, float y,
                                                float scale, int color, boolean shadow) {
        float w = font.width(text) * scale;
        drawScaledString(g, font, text, cx - w * 0.5F, y, scale, color, shadow);
    }

    public static void renderHudItem(GuiGraphics g, ItemStack stack, float x, float y, float scale, boolean bare) {
        if (stack.isEmpty()) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        if (Math.abs(scale - 1.0F) > 0.005F) {
            g.pose().scale(scale, scale, 1.0F);
        }
        if (bare) {
            g.renderItem(stack, 0, 0);
        } else {
            try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                g.renderItem(stack, 0, 0);
            }
        }
        g.pose().popPose();
    }

    public static void drawDashedOutline(GuiGraphics g, int x, int y, int w, int h, int color, int dash) {
        if (w <= 0 || h <= 0) return;
        for (int px = x; px < x + w; px += dash * 2) {
            int end = Math.min(x + w, px + dash);
            g.fill(px, y, end, y + 1, color);
            g.fill(px, y + h - 1, end, y + h, color);
        }
        for (int py = y; py < y + h; py += dash * 2) {
            int end = Math.min(y + h, py + dash);
            g.fill(x, py, x + 1, end, color);
            g.fill(x + w - 1, py, x + w, end, color);
        }
    }
}
