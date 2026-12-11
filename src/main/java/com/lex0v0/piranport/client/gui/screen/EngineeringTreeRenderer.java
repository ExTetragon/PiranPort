package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

// 工程局 v2.1 蒲公英辐射科技树绘制器（融合方案）：DynamicTexture 缓存深海蓝图网格罗盘底纹、像素导管脉冲流光、4 种倒角金属框与 1px 分层暗影动态剪影。
final class EngineeringTreeRenderer implements AutoCloseable {
    static final int WIN_W = 316;
    static final int WIN_H = 304;
    static final int VIEW_X = 8;
    static final int VIEW_Y = 24;
    static final int VIEW_W = 300;
    static final int VIEW_H = 224;
    static final int CENTER_OX = 150;
    static final int CENTER_OY = 120;

    static final float R1 = 34.0F;
    static final float R2 = 65.0F;
    static final float R_GATE = 76.0F;
    static final float R3 = 92.0F;
    static final float SPREAD_DEG = 15.5F;

    static final EngineeringBranch[] BRANCH_ORDER = {
            EngineeringBranch.GENERAL_READINESS,
            EngineeringBranch.PORT_LOGISTICS,
            EngineeringBranch.LARGE_SHIP,
            EngineeringBranch.MEDIUM_SHIP,
            EngineeringBranch.SMALL_SHIP
    };

    private static final ResourceLocation ICON_SHEET =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/engineering_node_icons.png");
    private static final int SHEET_W = 64;
    private static final int SHEET_H = 96;

    enum FrameShape {
        ROOT(14),
        TASK(11),
        OCT(11),
        CHALLENGE(12);

        final int span;
        final int size;
        // 0=空 1=外黑描边 2=边框高光 3=边框主色 4=边框暗边 5=内底渐变
        final byte[] mask;

        FrameShape(int span) {
            this.span = span;
            this.size = (span + 1) * 2 + 1;
            this.mask = buildMask(this, span, this.size);
        }

        int pipOffsetY() {
            return this == CHALLENGE ? 14 : 12;
        }
    }

    record NodePalette(int border, int hi, int shade, int innerTop, int innerBot, int iconRgb, float shadowAlpha) {}

    static final NodePalette PAL_ROOT = new NodePalette(0xFFD6A83A, 0xFFFFF0B0, 0xFF8F6218, 0xFF1D3952, 0xFF0F2234, 0xF8E48C, 0.47F);
    static final NodePalette PAL_MAXED = new NodePalette(0xFFD6A83A, 0xFFF8E08E, 0xFF8B5F18, 0xFF332810, 0xFF1F1809, 0xF8E698, 0.47F);
    static final NodePalette PAL_READY = new NodePalette(0xFF29B9E5, 0xFF8EEFFF, 0xFF136D8E, 0xFF13526E, 0xFF0C3246, 0xF4FBFF, 0.45F);
    static final NodePalette PAL_UNAFFORDABLE = new NodePalette(0xFF397FA6, 0xFF5CA2C8, 0xFF1E4D6B, 0xFF123148, 0xFF0C2132, 0xB8CEDF, 0.35F);
    static final NodePalette PAL_LOCKED = new NodePalette(0xFF2E4457, 0xFF415B70, 0xFF1B2B39, 0xFF101E2B, 0xFF0A141E, 0x6C869C, 0.0F);

    private @Nullable DynamicTexture backdropTex;
    private @Nullable ResourceLocation backdropId;
    private int bakedFocusBranch = -2;

    static int branchIconRow(EngineeringBranch branch) {
        return switch (branch) {
            case GENERAL_READINESS -> 0;
            case PORT_LOGISTICS -> 1;
            case SMALL_SHIP -> 2;
            case MEDIUM_SHIP -> 3;
            case LARGE_SHIP -> 4;
        };
    }

    static int branchOrderIndex(@Nullable EngineeringBranch branch) {
        if (branch == null) return -1;
        for (int i = 0; i < BRANCH_ORDER.length; i++) {
            if (BRANCH_ORDER[i] == branch) return i;
        }
        return -1;
    }

    static float branchBaseDeg(int orderIndex) {
        return -90.0F + orderIndex * 72.0F;
    }

    static float polarX(float radius, float deg) {
        return (float) (Math.cos(Math.toRadians(deg)) * radius);
    }

    static float polarY(float radius, float deg) {
        return (float) (Math.sin(Math.toRadians(deg)) * radius);
    }

    void drawViewportBackdrop(GuiGraphics g, int vx, int vy, int focusBranch) {
        ensureBackdrop(focusBranch);
        if (backdropId != null) {
            g.blit(backdropId, vx, vy, VIEW_W, VIEW_H, 0, 0, 1, 1, 1, 1);
        } else {
            g.fillGradient(vx, vy, vx + VIEW_W, vy + VIEW_H, 0xFF143A53, 0xFF081827);
        }
    }

    static void drawViewportFrame(GuiGraphics g, int vx, int vy) {
        ManufacturingGuiStyle.outline(g, vx, vy, VIEW_W, VIEW_H, 0xFF345F7A);
        g.fill(vx + 1, vy + 1, vx + VIEW_W - 1, vy + 2, 0xFF071724);
        g.fill(vx + 1, vy + 1, vx + 2, vy + VIEW_H - 1, 0xFF091D2E);
    }

    private void ensureBackdrop(int focusBranch) {
        int clamped = (focusBranch >= 0 && focusBranch < BRANCH_ORDER.length) ? focusBranch : -1;
        if (backdropTex != null && bakedFocusBranch == clamped) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        if (backdropTex == null) {
            backdropTex = new DynamicTexture(VIEW_W, VIEW_H, false);
            backdropId = mc.getTextureManager().register("piranport_engineering_bg", backdropTex);
        }
        NativeImage img = backdropTex.getPixels();
        if (img == null) return;

        double maxD = Math.hypot(VIEW_W * 0.56, VIEW_H * 0.58);
        double focusDeg = -90.0 + clamped * 72.0;
        for (int y = 0; y < VIEW_H; y++) {
            double dy = y - CENTER_OY;
            for (int x = 0; x < VIEW_W; x++) {
                double dx = x - CENTER_OX;
                double dist = Math.hypot(dx, dy);
                double d = Math.min(1.0, dist / maxD);
                double t = 1.0 - d * d;
                int r = (int) (8 + 12 * t);
                int gr = (int) (24 + 34 * t);
                int b = (int) (39 + 44 * t);
                if (clamped >= 0 && dist > 14.0 && dist < 112.0) {
                    double ang = Math.toDegrees(Math.atan2(dy, dx));
                    double diff = Math.abs(((ang - focusDeg + 180.0) % 360.0 + 360.0) % 360.0 - 180.0);
                    if (diff < 31.0) {
                        double fade = Math.max(0.0, (1.0 - diff / 31.0) * (1.0 - Math.abs(dist - 62.0) / 56.0));
                        r = Math.min(255, r + (int) (7 * fade));
                        gr = Math.min(255, gr + (int) (22 * fade));
                        b = Math.min(255, b + (int) (30 * fade));
                    }
                }
                if ((x >= 14 && (x - 14) % 16 == 0) || (y >= 10 && (y - 10) % 16 == 0)) {
                    r = mix(r, 40, 42);
                    gr = mix(gr, 92, 42);
                    b = mix(b, 128, 42);
                }
                img.setPixelRGBA(x, y, FastColor.ABGR32.color(255, b, gr, r));
            }
        }

        for (float rad : new float[]{R1, R2, R3}) {
            int steps = Math.max(60, Math.round(rad * 6.283F));
            for (int i = 0; i < steps; i++) {
                if ((i / 3) % 2 != 0) continue;
                double a = (Math.PI * 2.0 * i) / steps;
                blendPixel(img, CENTER_OX + (int) Math.round(Math.cos(a) * rad),
                        CENTER_OY + (int) Math.round(Math.sin(a) * rad), 64, 134, 174, 48);
            }
        }
        for (int k = 0; k < 5; k++) {
            double a = Math.toRadians(-90.0 + k * 72.0 + 36.0);
            for (int step = 20; step < 108; step += 4) {
                blendPixel(img, CENTER_OX + (int) Math.round(Math.cos(a) * step),
                        CENTER_OY + (int) Math.round(Math.sin(a) * step), 52, 104, 138, 36);
            }
        }
        backdropTex.upload();
        bakedFocusBranch = clamped;
    }

    static void drawConduit(GuiGraphics g, float x0, float y0, float x1, float y1,
                            int coreColor, int pulseColor, boolean dashed, float pulsePhase, boolean outlinePass) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1.0F) return;
        float angle = (float) Math.atan2(dy, dx);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x0, y0, 0.0F);
        pose.mulPose(Axis.ZP.rotation(angle));
        if (outlinePass) {
            fillSegmentRun(g, len, dashed, -1.6F, 3.2F, 0xEB050D16);
        } else {
            fillSegmentRun(g, len, dashed, -0.8F, 1.6F, coreColor);
            if (!dashed && pulseColor != 0) {
                pose.pushPose();
                pose.translate(0.0F, -0.75F, 0.0F);
                pose.scale(1.0F, 1.5F, 1.0F);
                for (float p = (pulsePhase % 14.0F); p < len; p += 14.0F) {
                    int s = Math.max(0, Math.round(p));
                    int e = Math.min(Math.round(len), Math.round(p + 2.5F));
                    if (e > s) g.fill(s, 0, e, 1, pulseColor);
                }
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static void fillSegmentRun(GuiGraphics g, float len, boolean dashed, float yOff, float thickness, int color) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, yOff, 0.0F);
        pose.scale(1.0F, thickness, 1.0F);
        int total = Math.round(len);
        if (!dashed) {
            g.fill(0, 0, total, 1, color);
        } else {
            for (int p = 0; p < total; p += 7) {
                g.fill(p, 0, Math.min(total, p + 4), 1, color);
            }
        }
        pose.popPose();
    }

    static void drawGateJewel(GuiGraphics g, int gx, int gy, boolean met, boolean maxed) {
        int bdr = maxed ? 0xFFF8E08E : (met ? 0xFF52E2FF : 0xFF466278);
        int core = maxed ? 0xFF4A3712 : (met ? 0xFF0E4D66 : 0xFF132230);
        int hi = maxed ? 0xFFFFF7CC : (met ? 0xFFB8F6FF : 0xFF283E52);
        for (int dy = -4; dy <= 4; dy++) {
            int rem = 4 - Math.abs(dy);
            g.fill(gx - rem, gy + dy, gx + rem + 1, gy + dy + 1, 0xF0050D16);
            if (rem >= 1) {
                int br = rem - 1;
                g.fill(gx - br, gy + dy, gx + br + 1, gy + dy + 1, bdr);
                if (br >= 1) {
                    int cr = br - 1;
                    g.fill(gx - cr, gy + dy, gx + cr + 1, gy + dy + 1, core);
                }
            }
        }
        g.fill(gx, gy - 1, gx + 1, gy, hi);
    }

    static void drawNodeFrame(GuiGraphics g, int cx, int cy, FrameShape shape, NodePalette pal) {
        int pad = shape.span + 1;
        int size = shape.size;
        byte[] mask = shape.mask;
        for (int row = 0; row < size; row++) {
            int dy = row - pad;
            float t = Mth.clamp((dy + shape.span) / (float) (shape.span * 2), 0.0F, 1.0F);
            int innerCol = lerpColor(pal.innerTop, pal.innerBot, t);
            int rowOff = row * size;
            int col = 0;
            while (col < size) {
                byte code = mask[rowOff + col];
                if (code == 0) {
                    col++;
                    continue;
                }
                int start = col;
                while (col < size && mask[rowOff + col] == code) col++;
                int color = switch (code) {
                    case 1 -> 0xEC050D16;
                    case 2 -> pal.hi;
                    case 3 -> pal.border;
                    case 4 -> pal.shade;
                    default -> innerCol;
                };
                g.fill(cx + start - pad, cy + dy, cx + col - pad, cy + dy + 1, color);
            }
        }
    }

    static void drawIcon(GuiGraphics g, int iconCol, int iconRow, int dstX, int dstY,
                         boolean fullTile, int rgb, float shadowAlpha) {
        int u = iconCol * 16 + (fullTile ? 0 : 1);
        int v = iconRow * 16 + (fullTile ? 0 : 1);
        int sz = fullTile ? 16 : 14;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (shadowAlpha > 0.0F) {
            RenderSystem.setShaderColor(4.0F / 255.0F, 10.0F / 255.0F, 18.0F / 255.0F, shadowAlpha);
            g.blit(ICON_SHEET, dstX + 1, dstY + 1, sz, sz, u, v, sz, sz, SHEET_W, SHEET_H);
        }
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float gr = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        RenderSystem.setShaderColor(r, gr, b, 1.0F);
        g.blit(ICON_SHEET, dstX, dstY, sz, sz, u, v, sz, sz, SHEET_W, SHEET_H);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    static void drawPips(GuiGraphics g, int cx, int topY, int level, int maxLevel) {
        int count = Math.clamp(maxLevel, 1, 6);
        int totalW = count * 3 + (count - 1) * 2;
        int x0 = cx - totalW / 2;
        int y0 = topY + 1;
        g.fill(x0 - 1, y0 - 1, x0 + totalW + 1, y0 + 3, 0xEB050D16);
        boolean maxed = level >= maxLevel;
        for (int i = 0; i < count; i++) {
            int px = x0 + i * 5;
            int col = i < level ? (maxed ? 0xFFF6DA80 : 0xFF4BD2EF) : 0xFF0E1F2E;
            g.fill(px, y0, px + 3, y0 + 2, col);
        }
    }

    static void drawUpgradeBadge(GuiGraphics g, int nx, int ny) {
        int bx = nx + 5;
        int by = ny - 11;
        g.fill(bx, by, bx + 7, by + 7, 0xE1050D16);
        int gold = 0xFFF6DA80;
        g.fill(bx + 3, by + 1, bx + 4, by + 6, gold);
        g.fill(bx + 2, by + 2, bx + 5, by + 3, gold);
        g.fill(bx + 1, by + 3, bx + 6, by + 4, gold);
    }

    static void drawLockBadge(GuiGraphics g, int nx, int ny) {
        int lx = nx + 6;
        int ly = ny - 11;
        drawLockShape(g, lx + 1, ly + 1, 0xF0050D16);
        drawLockShape(g, lx, ly, 0xFF90A8BE);
    }

    private static void drawLockShape(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 1, y, x + 4, y + 1, col);
        g.fill(x + 1, y + 1, x + 2, y + 2, col);
        g.fill(x + 3, y + 1, x + 4, y + 2, col);
        g.fill(x, y + 2, x + 5, y + 3, col);
        g.fill(x, y + 3, x + 2, y + 4, col);
        g.fill(x + 3, y + 3, x + 5, y + 4, col);
        g.fill(x, y + 4, x + 5, y + 5, col);
        g.fill(x + 1, y + 5, x + 4, y + 6, col);
    }

    static void drawCornerBrackets(GuiGraphics g, int cx, int cy, int half, int color) {
        int arm = 4;
        int x1 = cx - half, y1 = cy - half;
        int x2 = cx + half, y2 = cy + half;
        g.fill(x1, y1, x1 + arm, y1 + 1, color);
        g.fill(x1, y1, x1 + 1, y1 + arm, color);
        g.fill(x2 - arm + 1, y1, x2 + 1, y1 + 1, color);
        g.fill(x2, y1, x2 + 1, y1 + arm, color);
        g.fill(x1, y2, x1 + arm, y2 + 1, color);
        g.fill(x1, y2 - arm + 1, x1 + 1, y2 + 1, color);
        g.fill(x2 - arm + 1, y2, x2 + 1, y2 + 1, color);
        g.fill(x2, y2 - arm + 1, x2 + 1, y2 + 1, color);
    }

    @Override
    public void close() {
        if (backdropId != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.getTextureManager().release(backdropId);
            }
            backdropId = null;
            backdropTex = null;
        } else if (backdropTex != null) {
            backdropTex.close();
            backdropTex = null;
        }
        bakedFocusBranch = -2;
    }

    private static byte[] buildMask(FrameShape shape, int span, int size) {
        int pad = span + 1;
        byte[] out = new byte[size * size];
        for (int row = 0; row < size; row++) {
            int dy = row - pad;
            for (int col = 0; col < size; col++) {
                int dx = col - pad;
                if (!inside(shape, dx, dy)) {
                    if (inside(shape, dx + 1, dy) || inside(shape, dx - 1, dy)
                            || inside(shape, dx, dy + 1) || inside(shape, dx, dy - 1)) {
                        out[row * size + col] = 1;
                    }
                    continue;
                }
                boolean up = inside(shape, dx, dy - 1);
                boolean down = inside(shape, dx, dy + 1);
                boolean left = inside(shape, dx - 1, dy);
                boolean right = inside(shape, dx + 1, dy);
                boolean edge1 = !(up && down && left && right);
                boolean edge2 = !(inside(shape, dx, dy - 2) && inside(shape, dx, dy + 2)
                        && inside(shape, dx - 2, dy) && inside(shape, dx + 2, dy));
                if (edge1) {
                    if (!up || !left) out[row * size + col] = (!down || !right) ? (byte) 3 : (byte) 2;
                    else out[row * size + col] = 4;
                } else if (shape == FrameShape.ROOT && edge2) {
                    out[row * size + col] = 3;
                } else {
                    out[row * size + col] = 5;
                }
            }
        }
        return out;
    }

    private static boolean inside(FrameShape shape, int dx, int dy) {
        int ax = Math.abs(dx);
        int ay = Math.abs(dy);
        return switch (shape) {
            case ROOT -> ax <= 13 && ay <= 13 && (ax + ay) <= 20;
            case TASK -> ax <= 10 && ay <= 10 && !(ax == 10 && ay == 10);
            case OCT -> ax <= 10 && ay <= 10 && (ax + ay) <= 16;
            case CHALLENGE -> (ax <= 10 && ay <= 10 && (ax + ay) <= 17)
                    || (ax == 11 && (ay == 0 || ay == 1 || ay == 4 || ay == 5))
                    || (ay == 11 && (ax == 0 || ax == 1 || ax == 4 || ax == 5))
                    || (ax == 9 && ay == 9);
        };
    }

    private static int mix(int dst, int src, int alpha) {
        return (src * alpha + dst * (255 - alpha)) / 255;
    }

    private static void blendPixel(NativeImage img, int x, int y, int sr, int sg, int sb, int alpha) {
        if (x < 2 || x >= VIEW_W - 2 || y < 2 || y >= VIEW_H - 2) return;
        int prev = img.getPixelRGBA(x, y);
        int r = mix(FastColor.ABGR32.red(prev), sr, alpha);
        int g = mix(FastColor.ABGR32.green(prev), sg, alpha);
        int b = mix(FastColor.ABGR32.blue(prev), sb, alpha);
        img.setPixelRGBA(x, y, FastColor.ABGR32.color(255, b, g, r));
    }

    private static int lerpColor(int c1, int c2, float t) {
        int r = Mth.lerpInt(t, (c1 >> 16) & 0xFF, (c2 >> 16) & 0xFF);
        int g = Mth.lerpInt(t, (c1 >> 8) & 0xFF, (c2 >> 8) & 0xFF);
        int b = Mth.lerpInt(t, c1 & 0xFF, c2 & 0xFF);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
