package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.RiggingDisplayMode;
import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import com.lex0v0.piranport.network.payload.ToggleLandNavigationPayload;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 零 Mixin 纯 HUD 叠层战术轮盘（W1 方案 A：左右语义分区扇环 + 少量项对称顶弧收束 + 底部灯点拨片 + 外半径盲甩吸附）：
// 注册于 VanillaGuiLayers.TAB_LIST 之上，按住 Tab 弹出、松手即提交，滚轮 / 1-6 实时切槽。
public final class TacticalWheelOverlay {
    private static final float DEADZONE_RADIUS = 20.0F;
    private static final float RING_INNER_RADIUS = 38.0F;
    private static final float RING_OUTER_RADIUS = 90.0F;
    private static final float HOVER_POP_PX = 4.5F;
    private static final float MAX_CURSOR_RADIUS = 190.0F;
    private static final long OPEN_ANIM_NANOS = 90_000_000L;
    private static final int PILL_H = 17;
    private static final int PILL_GAP_X = 6;
    private static final int PILL_GAP_Y = 5;
    private static final int PILL_MAX_PER_ROW = 3;

    private static final Map<ResourceLocation, ItemStack> ICON_CACHE = new HashMap<>();

    private static boolean active;
    private static long openNanos;
    private static double cursorX;
    private static double cursorY;
    private static double lastRawMouseX;
    private static double lastRawMouseY;
    private static boolean rawMouseInitialized;

    private enum GlyphKind {
        NONE, SALVO, RIPPLE, SINGLE, CAP, ESCORT, STRAFE, GUARD, RECALL
    }

    private enum PillTone {
        TOGGLE_ON, TOGGLE_OFF, NEUTRAL, DANGER
    }

    private record WheelOption(Component label, boolean currentActive,
                               @Nullable CustomPacketPayload payload,
                               @Nullable Runnable clientAction,
                               PillTone tone) {
        WheelOption(Component label, boolean currentActive, @Nullable CustomPacketPayload payload, PillTone tone) {
            this(label, currentActive, payload, null, tone);
        }
    }

    private record RingSlice(WheelOption option, double a0Rad, double a1Rad,
                             ItemStack itemIcon, GlyphKind glyph, int activeTint) {}

    private record RimArc(double a0Rad, double a1Rad) {}

    private record WheelLayout(int selectedSlot, int visibleSlots, String slotTitle, String statusSummary,
                               ItemStack slotIcon, boolean dualSemantic, List<RingSlice> slices,
                               List<RimArc> rimArcs, int capsuleStartY, List<WheelOption> capsules) {}

    private TacticalWheelOverlay() {}

    public static boolean isActive() {
        return active;
    }

    public static void clear() {
        active = false;
        openNanos = 0L;
        cursorX = 0.0;
        cursorY = 0.0;
        rawMouseInitialized = false;
    }

    private static float computeWheelScale(Minecraft mc) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        return Math.max(0.5F, Math.min(1.0F, Math.min((sw - 16) / 270.0F, (sh - 16) / 258.0F)));
    }

    private static float openEase() {
        if (openNanos <= 0L) return 1.0F;
        float t = Mth.clamp((System.nanoTime() - openNanos) / (float) OPEN_ANIM_NANOS, 0.0F, 1.0F);
        float inv = 1.0F - t;
        // 下限 0.08 避开原版 Font.adjustColor 在 alpha<=3 时强制转全不透明的首帧闪烁。
        return Math.max(0.08F, 1.0F - inv * inv * inv);
    }

    // 每渲染帧更新轮盘激活状态与虚拟游标位置（松手瞬间自动提交高亮项）。
    public static void onRenderFramePre(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            clear();
            return;
        }
        var self = ClientRiggingCache.self();
        boolean eligible = mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator()
                && self.transformed() && !mc.options.hideGui;
        boolean keyHeld = eligible && isKeyPhysicallyDown(mc, ModClientEvents.TACTICAL_WHEEL_KEY);

        if (keyHeld) {
            double rawX = mc.mouseHandler.xpos();
            double rawY = mc.mouseHandler.ypos();
            if (!active) {
                active = true;
                openNanos = System.nanoTime();
                cursorX = 0.0;
                cursorY = 0.0;
                lastRawMouseX = rawX;
                lastRawMouseY = rawY;
                rawMouseInitialized = true;
                return;
            }
            if (rawMouseInitialized) {
                double scale = Math.max(1.0, mc.getWindow().getGuiScale()) * computeWheelScale(mc);
                cursorX += (rawX - lastRawMouseX) / scale;
                cursorY += (rawY - lastRawMouseY) / scale;
                double len = Math.hypot(cursorX, cursorY);
                if (len > MAX_CURSOR_RADIUS) {
                    cursorX = cursorX * (MAX_CURSOR_RADIUS / len);
                    cursorY = cursorY * (MAX_CURSOR_RADIUS / len);
                }
            }
            lastRawMouseX = rawX;
            lastRawMouseY = rawY;
            rawMouseInitialized = true;
        } else if (active) {
            if (eligible) {
                commitHighlightedOption(mc, self);
            }
            clear();
        }
    }

    private static void commitHighlightedOption(Minecraft mc, PlayerRiggingSummary.SelfSummary self) {
        WheelLayout layout = buildLayout(mc, self);
        int[][] pillRects = capsuleLocalRects(mc.font, layout.capsules(), layout.capsuleStartY());
        int capIdx = hitTestCapsule(pillRects);
        int sliceIdx = capIdx >= 0 || inCapsuleCorridor(pillRects, layout.capsuleStartY()) ? -1 : hitTestSlice(layout);
        WheelOption chosen = capIdx >= 0 ? layout.capsules().get(capIdx)
                : (sliceIdx >= 0 ? layout.slices().get(sliceIdx).option() : null);
        if (chosen == null || (chosen.payload() == null && chosen.clientAction() == null)) {
            return;
        }
        if (chosen.payload() != null) {
            PacketDistributor.sendToServer(chosen.payload());
        }
        if (chosen.clientAction() != null) {
            chosen.clientAction().run();
        }
        if (mc.player != null) {
            mc.player.playSound(ModSounds.TACTICAL_WHEEL_SWITCH.get(), 0.55F, 1.05F);
        }
    }

    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.options.hideGui) return;
        var self = ClientRiggingCache.self();
        if (!self.transformed()) return;

        int sw = g.guiWidth();
        int sh = g.guiHeight();
        float ease = openEase();
        float wheelScale = computeWheelScale(mc);
        float animScale = wheelScale * (0.88F + 0.12F * ease);
        boolean bareIcons = ClientConfig.HUD_USE_BARE_ICONS.get();
        Font font = mc.font;
        WheelLayout layout = buildLayout(mc, self);
        int[][] pillRects = capsuleLocalRects(font, layout.capsules(), layout.capsuleStartY());
        int hoveredPill = hitTestCapsule(pillRects);
        int hoveredSlice = hoveredPill >= 0 || inCapsuleCorridor(pillRects, layout.capsuleStartY())
                ? -1 : hitTestSlice(layout);

        int rows = layout.capsules().isEmpty() ? 0 : (layout.capsules().size() + PILL_MAX_PER_ROW - 1) / PILL_MAX_PER_ROW;
        float shiftY = layout.slices().isEmpty() ? 6.0F : (rows > 1 ? 22.0F : 12.0F);
        float originX = sw * 0.5F;
        float originY = sh * 0.5F - shiftY * wheelScale;

        g.pose().pushPose();
        g.pose().translate(originX, originY, 0.0F);
        g.pose().scale(animScale, animScale, 1.0F);
        try {
            // 0. 局部柔和同心暗角衬底，避免整屏压暗遮挡海面来袭弹道。
            float maxVeilR = layout.slices().isEmpty() ? 78.0F : 132.0F;
            for (int step = 4; step >= 1; step--) {
                float rr = maxVeilR * (step / 4.0F);
                CombatHudStyle.drawArcSector(g, 0.0F, 0.0F, 0.0F, rr, 0.0, Math.PI * 2.0,
                        CombatHudStyle.withAlphaMul(0x1606080A, ease));
            }

            // 1. 外圈语义分弧细参考线。
            for (RimArc arc : layout.rimArcs()) {
                CombatHudStyle.drawArcSector(g, 0.0F, 0.0F, RING_OUTER_RADIUS + 2.8F, RING_OUTER_RADIUS + 3.9F,
                        arc.a0Rad(), arc.a1Rad(), CombatHudStyle.withAlphaMul(CombatHudStyle.WHEEL_RIM, ease));
            }

            // 2. 主环扇区几何（悬停径向外弹 +4.5px 并亮琥珀外弧，激活项亮内弧语义标）。
            for (int i = 0; i < layout.slices().size(); i++) {
                RingSlice slice = layout.slices().get(i);
                boolean hovered = i == hoveredSlice;
                boolean current = slice.option().currentActive();
                double mid = (slice.a0Rad() + slice.a1Rad()) * 0.5;
                float ox = hovered ? (float) Math.cos(mid) * HOVER_POP_PX : 0.0F;
                float oy = hovered ? (float) Math.sin(mid) * HOVER_POP_PX : 0.0F;
                int fill = hovered ? CombatHudStyle.WHEEL_HOVER
                        : (current ? CombatHudStyle.WHEEL_ACTIVE : CombatHudStyle.WHEEL_IDLE);
                CombatHudStyle.drawArcSector(g, ox, oy, RING_INNER_RADIUS, RING_OUTER_RADIUS,
                        slice.a0Rad(), slice.a1Rad(), CombatHudStyle.withAlphaMul(fill, ease));
                if (hovered) {
                    CombatHudStyle.drawArcSector(g, ox, oy, RING_OUTER_RADIUS - 2.4F, RING_OUTER_RADIUS,
                            slice.a0Rad(), slice.a1Rad(), CombatHudStyle.withAlphaMul(CombatHudStyle.ACCENT, ease));
                    CombatHudStyle.drawArcSector(g, ox, oy, RING_INNER_RADIUS, RING_INNER_RADIUS + 1.4F,
                            slice.a0Rad(), slice.a1Rad(), CombatHudStyle.withAlphaMul(CombatHudStyle.ACCENT_SOFT, ease));
                } else if (current) {
                    CombatHudStyle.drawArcSector(g, ox, oy, RING_INNER_RADIUS, RING_INNER_RADIUS + 2.2F,
                            slice.a0Rad(), slice.a1Rad(), CombatHudStyle.withAlphaMul(slice.activeTint(), ease));
                    CombatHudStyle.drawArcSector(g, ox, oy, RING_OUTER_RADIUS - 1.1F, RING_OUTER_RADIUS,
                            slice.a0Rad(), slice.a1Rad(), CombatHudStyle.withAlphaMul(CombatHudStyle.withAlpha(slice.activeTint(), 165), ease));
                } else {
                    CombatHudStyle.drawArcSector(g, ox, oy, RING_OUTER_RADIUS - 0.9F, RING_OUTER_RADIUS,
                            slice.a0Rad(), slice.a1Rad(), CombatHudStyle.withAlphaMul(CombatHudStyle.HAIRLINE, ease));
                }

                if (slice.glyph() != GlyphKind.NONE) {
                    float gr = (RING_INNER_RADIUS + RING_OUTER_RADIUS) * 0.52F;
                    float gx = ox + (float) Math.cos(mid) * gr;
                    float gy = oy + (float) Math.sin(mid) * gr - 5.5F;
                    int gcol = hovered ? CombatHudStyle.ACCENT
                            : (current ? slice.activeTint() : CombatHudStyle.TEXT_DIM);
                    drawSliceGlyph(g, gx, gy, slice.glyph(), CombatHudStyle.withAlphaMul(gcol, ease));
                }
            }

            // 3. 中心焦核盘 + 随游标平滑旋转的方向指向亮弧与尖标。
            double cursorDist = Math.hypot(cursorX, cursorY);
            boolean inCancel = hoveredSlice < 0 && hoveredPill < 0;
            CombatHudStyle.drawArcSector(g, 0.0F, 0.0F, 0.0F, RING_INNER_RADIUS - 3.5F, 0.0, Math.PI * 2.0,
                    CombatHudStyle.withAlphaMul(CombatHudStyle.WHEEL_CENTER, ease));
            CombatHudStyle.drawArcSector(g, 0.0F, 0.0F, RING_INNER_RADIUS - 4.6F, RING_INNER_RADIUS - 3.5F, 0.0, Math.PI * 2.0,
                    CombatHudStyle.withAlphaMul(inCancel ? CombatHudStyle.HAIRLINE_STRONG : CombatHudStyle.WHEEL_RIM, ease));
            if (cursorDist >= 6.0) {
                double aim = Math.atan2(cursorY, cursorX);
                int ptrCol = CombatHudStyle.withAlphaMul(
                        inCancel ? CombatHudStyle.TEXT_DIM : CombatHudStyle.ACCENT, ease);
                CombatHudStyle.drawArcSector(g, 0.0F, 0.0F, RING_INNER_RADIUS - 5.4F, RING_INNER_RADIUS - 3.2F,
                        aim - 0.34, aim + 0.34, ptrCol);
                float pr = RING_INNER_RADIUS - 0.8F;
                float ca = (float) Math.cos(aim), sa = (float) Math.sin(aim);
                float px = -sa, py = ca;
                CombatHudStyle.drawTriangle(g,
                        ca * (pr + 3.4F), sa * (pr + 3.4F),
                        ca * (pr - 2.6F) + px * 3.2F, sa * (pr - 2.6F) + py * 3.2F,
                        ca * (pr - 2.6F) - px * 3.2F, sa * (pr - 2.6F) - py * 3.2F,
                        ptrCol);
            }

            // 外甩柔和引导细线（仅游标越过主环且吸附扇区时淡显）。
            if (hoveredSlice >= 0 && cursorDist > RING_OUTER_RADIUS + 4.0) {
                double aim = Math.atan2(cursorY, cursorX);
                float sx = (float) Math.cos(aim) * (RING_OUTER_RADIUS + 5.0F);
                float sy = (float) Math.sin(aim) * (RING_OUTER_RADIUS + 5.0F);
                CombatHudStyle.drawLine(g, sx, sy, (float) cursorX, (float) cursorY, 0.5F,
                        CombatHudStyle.withAlphaMul(0x48F2B84B, ease));
            }
            g.flush();

            // 4. 扇区弹药实物贴图与短标签、左右语义微标题。
            if (layout.dualSemantic()) {
                int grpCol = CombatHudStyle.withAlphaMul(CombatHudStyle.TEXT_DIM, ease);
                CombatHudStyle.drawCenteredScaledString(g, font,
                        Component.translatable("gui.piranport.tactical_wheel.group.ammo").getString(),
                        -46.0F, -RING_OUTER_RADIUS - 12.0F, CombatHudStyle.FONT_SMALL, grpCol, true);
                CombatHudStyle.drawCenteredScaledString(g, font,
                        Component.translatable("gui.piranport.tactical_wheel.group.mode").getString(),
                        46.0F, -RING_OUTER_RADIUS - 12.0F, CombatHudStyle.FONT_SMALL, grpCol, true);
            }
            for (int i = 0; i < layout.slices().size(); i++) {
                RingSlice slice = layout.slices().get(i);
                boolean hovered = i == hoveredSlice;
                boolean current = slice.option().currentActive();
                double mid = (slice.a0Rad() + slice.a1Rad()) * 0.5;
                float ox = hovered ? (float) Math.cos(mid) * HOVER_POP_PX : 0.0F;
                float oy = hovered ? (float) Math.sin(mid) * HOVER_POP_PX : 0.0F;
                float lr = (RING_INNER_RADIUS + RING_OUTER_RADIUS) * 0.52F;
                float lx = ox + (float) Math.cos(mid) * lr;
                float ly = oy + (float) Math.sin(mid) * lr;
                if (!slice.itemIcon().isEmpty()) {
                    CombatHudStyle.renderHudItem(g, slice.itemIcon(), lx - 6.8F, ly - 12.5F, 0.85F, bareIcons);
                }
                String label = slice.option().label().getString();
                int tc = CombatHudStyle.withAlphaMul(hovered || current ? CombatHudStyle.TEXT_MAIN : CombatHudStyle.TEXT_DIM, ease);
                CombatHudStyle.drawCenteredScaledString(g, font, label, lx, ly + 4.5F,
                        CombatHudStyle.FONT_SMALL, tc, true);
            }

            // 5. 中心焦核盘图标、标题、悬停预览副行与 1–N 槽位圆点指示器。
            String sub;
            int subCol;
            if (hoveredSlice >= 0) {
                sub = "→" + layout.slices().get(hoveredSlice).option().label().getString();
                subCol = CombatHudStyle.ACCENT;
            } else if (hoveredPill >= 0) {
                sub = "→" + layout.capsules().get(hoveredPill).label().getString();
                subCol = layout.capsules().get(hoveredPill).tone() == PillTone.DANGER
                        ? CombatHudStyle.DANGER_TEXT : CombatHudStyle.ACCENT;
            } else if (cursorDist < DEADZONE_RADIUS) {
                sub = Component.translatable("gui.piranport.tactical_wheel.cancel").getString();
                subCol = CombatHudStyle.TEXT_DIM;
            } else {
                sub = layout.statusSummary();
                subCol = CombatHudStyle.TEXT_DIM;
            }
            if (!layout.slotIcon().isEmpty()) {
                CombatHudStyle.renderHudItem(g, layout.slotIcon(), -8.0F, -22.5F, 1.0F, bareIcons);
                CombatHudStyle.drawCenteredScaledString(g, font, layout.slotTitle(), 0.0F, -1.5F,
                        CombatHudStyle.FONT_SMALL, CombatHudStyle.withAlphaMul(CombatHudStyle.TEXT_MAIN, ease), false);
            } else {
                CombatHudStyle.drawCenteredScaledString(g, font, layout.slotTitle(), 0.0F, -8.5F,
                        CombatHudStyle.FONT_SMALL, CombatHudStyle.withAlphaMul(CombatHudStyle.TEXT_MAIN, ease), false);
            }
            CombatHudStyle.drawCenteredScaledString(g, font, sub, 0.0F, 8.5F,
                    CombatHudStyle.FONT_MICRO, CombatHudStyle.withAlphaMul(subCol, ease), false);
            int dots = Math.clamp(layout.visibleSlots(), 1, PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            int dotSpan = (dots - 1) * 5;
            for (int i = 0; i < dots; i++) {
                int dx = -dotSpan / 2 + i * 5;
                boolean sel = i == layout.selectedSlot();
                int dc = CombatHudStyle.withAlphaMul(sel ? CombatHudStyle.ACCENT : 0x80A8AEB6, ease);
                g.fill(dx - 1, sel ? 18 : 19, dx + (sel ? 2 : 1), sel ? 21 : 21, dc);
            }

            // 6. 底部全舰灯点拨片栏（未装配「旱地行舟」时直接隐藏）。
            int bottomY = layout.capsuleStartY();
            List<WheelOption> capsules = layout.capsules();
            for (int i = 0; i < capsules.size(); i++) {
                WheelOption cap = capsules.get(i);
                int[] r = pillRects[i];
                int bx = r[0], by = r[1], bw = r[2], bh = r[3];
                bottomY = Math.max(bottomY, by + bh);
                boolean hovered = i == hoveredPill;
                boolean danger = cap.tone() == PillTone.DANGER;
                int fill = hovered ? CombatHudStyle.WHEEL_HOVER
                        : (danger ? CombatHudStyle.DANGER_BG : CombatHudStyle.PANEL_BG);
                int border = hovered ? CombatHudStyle.ACCENT
                        : (danger ? CombatHudStyle.DANGER_SOFT : CombatHudStyle.HAIRLINE);
                int dot = switch (cap.tone()) {
                    case TOGGLE_ON -> CombatHudStyle.READY;
                    case TOGGLE_OFF -> CombatHudStyle.TEXT_MUTED;
                    case NEUTRAL -> CombatHudStyle.TEXT_DIM;
                    case DANGER -> CombatHudStyle.DANGER;
                };
                int textCol = hovered ? CombatHudStyle.TEXT_MAIN
                        : (danger ? CombatHudStyle.DANGER_TEXT
                        : (cap.tone() == PillTone.TOGGLE_OFF ? CombatHudStyle.TEXT_DIM : CombatHudStyle.TEXT_MAIN));
                g.fill(bx, by, bx + bw, by + bh, CombatHudStyle.withAlphaMul(fill, ease));
                CombatHudStyle.outline(g, bx, by, bw, bh, CombatHudStyle.withAlphaMul(border, ease));
                g.fill(bx + 6, by + bh / 2 - 2, bx + 10, by + bh / 2 + 2, CombatHudStyle.withAlphaMul(dot, ease));
                CombatHudStyle.drawScaledString(g, font, cap.label().getString(), bx + 14.0F, by + 5.5F,
                        CombatHudStyle.FONT_SMALL, CombatHudStyle.withAlphaMul(textCol, ease), false);
            }

            // 7. 底部精简提示条。
            String hint = Component.translatable(layout.slices().isEmpty()
                    ? "gui.piranport.tactical_wheel.no_slot_modes"
                    : "gui.piranport.tactical_wheel.hint").getString();
            int hintY = (capsules.isEmpty() ? layout.capsuleStartY() + 2 : bottomY + 7);
            CombatHudStyle.drawCenteredScaledString(g, font, hint, 0.0F, hintY,
                    CombatHudStyle.FONT_MICRO, CombatHudStyle.withAlphaMul(CombatHudStyle.TEXT_DIM, ease), true);

            // 8. 轻量虚拟游标圆点（带暗边保持强背景可见）。
            float vx = (float) cursorX;
            float vy = (float) cursorY;
            int vCol = CombatHudStyle.withAlphaMul(inCancel ? CombatHudStyle.TEXT_MAIN : CombatHudStyle.ACCENT, ease);
            CombatHudStyle.drawArcSector(g, vx, vy, 0.0F, 3.2F, 0.0, Math.PI * 2.0,
                    CombatHudStyle.withAlphaMul(CombatHudStyle.OUTLINE_DARK, ease));
            CombatHudStyle.drawArcSector(g, vx, vy, 0.0F, 2.2F, 0.0, Math.PI * 2.0, vCol);
            g.flush();
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawSliceGlyph(GuiGraphics g, float cx, float cy, GlyphKind glyph, int color) {
        switch (glyph) {
            case SALVO -> CombatHudStyle.drawFireModeGlyph(g, cx, cy, FireMode.SALVO, color, 1.0F);
            case RIPPLE -> CombatHudStyle.drawFireModeGlyph(g, cx, cy, FireMode.RIPPLE, color, 1.0F);
            case SINGLE -> CombatHudStyle.drawFireModeGlyph(g, cx, cy, FireMode.SINGLE, color, 1.0F);
            case CAP -> CombatHudStyle.drawFighterModeGlyph(g, cx, cy, AircraftTacticalMode.CAP, color, 1.0F);
            case ESCORT -> CombatHudStyle.drawFighterModeGlyph(g, cx, cy, AircraftTacticalMode.ESCORT, color, 1.0F);
            case STRAFE -> CombatHudStyle.drawFighterModeGlyph(g, cx, cy, AircraftTacticalMode.STRAFE, color, 1.0F);
            case GUARD -> CombatHudStyle.drawGuardShieldGlyph(g, cx, cy, color, 1.0F);
            case RECALL -> CombatHudStyle.drawRecallGlyph(g, cx, cy, color, 1.0F);
            case NONE -> {}
        }
    }

    private static GlyphKind glyphForFireMode(FireMode mode) {
        return switch (mode) {
            case SALVO -> GlyphKind.SALVO;
            case RIPPLE -> GlyphKind.RIPPLE;
            case SINGLE -> GlyphKind.SINGLE;
        };
    }

    private static GlyphKind glyphForFighterMode(AircraftTacticalMode mode) {
        return switch (mode) {
            case CAP -> GlyphKind.CAP;
            case ESCORT -> GlyphKind.ESCORT;
            case STRAFE -> GlyphKind.STRAFE;
        };
    }

    private static WheelLayout buildLayout(Minecraft mc, PlayerRiggingSummary.SelfSummary self) {
        var combat = self.combat();
        var appearance = mc.player != null
                ? ClientRiggingCache.appearance(mc.player.getId())
                : PlayerRiggingSummary.AppearanceSnapshot.EMPTY;
        int sel = combat.selectedSlot();
        int visibleSlots = self.shipSize().map(s -> s.weapons()).orElse(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
        WeaponCombatSpec spec = resolveSpec(appearance, sel);
        List<RingSlice> slices = new ArrayList<>();
        List<RimArc> rimArcs = new ArrayList<>();
        boolean dualSemantic = false;
        String title = spec != null ? shortWeaponTitle(spec) : "--";
        String summary = "";

        if (spec != null) {
            if (spec.isMainGun()) {
                dualSemantic = true;
                ShellType[] shells = ShellType.values();
                List<SliceDraft> left = new ArrayList<>(shells.length);
                for (ShellType st : shells) {
                    left.add(new SliceDraft(
                            new WheelOption(Component.translatable(st.translationKey()), combat.selectedShell() == st,
                                    RiggingCombatActionPayload.setShell(sel, st.ordinal()), PillTone.NEUTRAL),
                            RiggingHudOverlay.ammoIcon(st.ammunitionType()), GlyphKind.NONE, RiggingHudOverlay.shellTint(st)));
                }
                addArcGroup(slices, rimArcs, left, 250.0, 110.0, 4.0);
                addArcGroup(slices, rimArcs, fireModeDrafts(sel, combat.fireMode()), -70.0, 70.0, 4.0);
                summary = Component.translatable(combat.selectedShell().translationKey()).getString()
                        + "·" + Component.translatable(combat.fireMode().translationKey()).getString();
            } else if (spec.isTorpedo()) {
                dualSemantic = true;
                TorpedoType[] torps = TorpedoType.values();
                List<SliceDraft> left = new ArrayList<>(torps.length);
                for (TorpedoType tt : torps) {
                    left.add(new SliceDraft(
                            new WheelOption(Component.translatable(tt.translationKey()), combat.selectedTorpedo() == tt,
                                    RiggingCombatActionPayload.setTorpedo(sel, tt.ordinal()), PillTone.NEUTRAL),
                            RiggingHudOverlay.ammoIcon(tt.ammunitionType()), GlyphKind.NONE, CombatHudStyle.WATER_SEM));
                }
                addArcGroup(slices, rimArcs, left, 248.0, 112.0, 4.0);
                addArcGroup(slices, rimArcs, fireModeDrafts(sel, combat.fireMode()), -70.0, 70.0, 4.0);
                summary = Component.translatable(combat.selectedTorpedo().translationKey()).getString()
                        + "·" + Component.translatable(combat.fireMode().translationKey()).getString();
            } else if (spec.isDepthCharge()) {
                addCollapsedTopArc(slices, rimArcs, fireModeDrafts(sel, combat.fireMode()));
                summary = Component.translatable(combat.fireMode().translationKey()).getString();
            } else if (spec.isAntiShipMissile()) {
                addCollapsedTopArc(slices, rimArcs, fireModeDrafts(sel, combat.missileFireMode()));
                summary = Component.translatable(combat.missileFireMode().translationKey()).getString();
            } else if (spec.isAntiAirMissile()) {
                boolean guardOn = combat.missileAutoGuardEnabled();
                addCollapsedTopArc(slices, rimArcs, List.of(new SliceDraft(
                        new WheelOption(Component.translatable(guardOn
                                ? "gui.piranport.tactical_wheel.mk10_off"
                                : "gui.piranport.tactical_wheel.mk10_on"),
                                guardOn, RiggingCombatActionPayload.toggleMissileGuard(), PillTone.NEUTRAL),
                        ItemStack.EMPTY, GlyphKind.GUARD, CombatHudStyle.READY)));
                summary = Component.translatable(guardOn
                        ? "hud.piranport.combat.mk10_guard_on"
                        : "hud.piranport.combat.mk10_guard_off").getString();
            } else if (spec.isAircraft()) {
                boolean airborne = combat.isAircraftSlotLocked(sel);
                boolean alreadyRtb = combat.aircraftFlightState(sel) == AircraftFlightState.RTB;
                List<SliceDraft> top = new ArrayList<>();
                if (spec.category() == EquipmentCategory.FIGHTER) {
                    AircraftTacticalMode curMode = combat.aircraftTacticalMode(sel);
                    for (AircraftTacticalMode tm : AircraftTacticalMode.values()) {
                        top.add(new SliceDraft(
                                new WheelOption(Component.translatable(tm.translationKey()), curMode == tm,
                                        RiggingCombatActionPayload.setFighterMode(sel, tm.ordinal()), PillTone.NEUTRAL),
                                ItemStack.EMPTY, glyphForFighterMode(tm), CombatHudStyle.ACCENT));
                    }
                    summary = Component.translatable(curMode.translationKey()).getString();
                } else {
                    summary = Component.translatable(combat.aircraftFlightState(sel).translationKey()).getString();
                }
                if (airborne && !alreadyRtb) {
                    top.add(new SliceDraft(
                            new WheelOption(Component.translatable("gui.piranport.tactical_wheel.recall_slot"), false,
                                    RiggingCombatActionPayload.recallAircraft(sel), PillTone.NEUTRAL),
                            ItemStack.EMPTY, GlyphKind.RECALL, CombatHudStyle.WARN));
                }
                if (!top.isEmpty()) {
                    addCollapsedTopArc(slices, rimArcs, top);
                }
            }
        }

        // 底部全舰通用灯点拨片（未装配「旱地行舟」时直接隐藏，保持紧凑无灰片占位）。
        List<WheelOption> capsules = new ArrayList<>();
        if (combat.hasSecondaryGun()) {
            if (self.fireControlActive()) {
                boolean on = !combat.fireControlSecondaryPaused();
                capsules.add(new WheelOption(
                        Component.translatable(on ? "gui.piranport.tactical_wheel.fc_secondary_on" : "gui.piranport.tactical_wheel.fc_secondary_off"),
                        on, RiggingCombatActionPayload.toggleFireControlSecondary(), on ? PillTone.TOGGLE_ON : PillTone.TOGGLE_OFF));
            } else {
                boolean on = combat.sentryEnabled();
                capsules.add(new WheelOption(
                        Component.translatable(on ? "gui.piranport.tactical_wheel.sentry_on" : "gui.piranport.tactical_wheel.sentry_off"),
                        on, RiggingCombatActionPayload.toggleSentry(), on ? PillTone.TOGGLE_ON : PillTone.TOGGLE_OFF));
            }
        }
        boolean hasMk10 = hasWeaponOfCategory(appearance, EquipmentCategory.MISSILE_LAUNCHER, true);
        if (hasMk10 && (spec == null || !spec.isAntiAirMissile())) {
            boolean on = combat.missileAutoGuardEnabled();
            capsules.add(new WheelOption(
                    Component.translatable(on ? "gui.piranport.tactical_wheel.mk10_on" : "gui.piranport.tactical_wheel.mk10_off"),
                    on, RiggingCombatActionPayload.toggleMissileGuard(), on ? PillTone.TOGGLE_ON : PillTone.TOGGLE_OFF));
        }
        if (combat.lockedAircraftSlotMask() != 0) {
            capsules.add(new WheelOption(
                    Component.translatable("gui.piranport.tactical_wheel.recall_all"),
                    false, RiggingCombatActionPayload.recallAllAircraft(), PillTone.NEUTRAL));
        }
        boolean weaponsFree = combat.weaponsFreeMode();
        capsules.add(new WheelOption(
                Component.translatable(weaponsFree ? "gui.piranport.tactical_wheel.iff_weapons_free" : "gui.piranport.tactical_wheel.iff_safe"),
                weaponsFree, RiggingCombatActionPayload.toggleWeaponsFree(), weaponsFree ? PillTone.DANGER : PillTone.TOGGLE_ON));
        var qrMode = self.autoQuickRepairMode();
        boolean unsinkableEquipped = self.hasEquippedTactic(CoreTacticMath.UNSINKABLE_LEGEND);
        PillTone qrTone = switch (qrMode) {
            case BALANCED -> PillTone.TOGGLE_ON;
            case HIGH_SAFETY -> PillTone.NEUTRAL;
            case MANUAL_ONLY -> PillTone.TOGGLE_OFF;
        };
        capsules.add(new WheelOption(
                Component.translatable(qrMode.wheelLabelKey(unsinkableEquipped)),
                qrMode != com.lex0v0.piranport.domain.equipment.AutoQuickRepairMode.MANUAL_ONLY,
                RiggingCombatActionPayload.cycleAutoQuickRepair(), qrTone));
        if (self.hasEquippedTactic(CoreTacticMath.LAND_NAVIGATION)) {
            boolean on = self.landNavigationEnabled();
            capsules.add(new WheelOption(
                    Component.translatable(on ? "gui.piranport.tactical_wheel.land_nav_on" : "gui.piranport.tactical_wheel.land_nav_off"),
                    on, ToggleLandNavigationPayload.INSTANCE, on ? PillTone.TOGGLE_ON : PillTone.TOGGLE_OFF));
        }
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        var displayConfig = firstPerson ? ClientConfig.RENDER_FIRST_PERSON_RIGGING : ClientConfig.RENDER_SELF_RIGGING;
        RiggingDisplayMode displayMode = displayConfig.get();
        PillTone displayTone = switch (displayMode) {
            case ALWAYS -> PillTone.TOGGLE_ON;
            case COMBAT_ONLY -> PillTone.NEUTRAL;
            case OFF -> PillTone.TOGGLE_OFF;
        };
        capsules.add(new WheelOption(
                Component.translatable(firstPerson
                        ? "gui.piranport.tactical_wheel.rigging_display_fp"
                        : "gui.piranport.tactical_wheel.rigging_display_tp",
                        displayMode.getTranslatedName()),
                displayMode != RiggingDisplayMode.OFF,
                null,
                () -> {
                    displayConfig.set(displayConfig.get().next());
                    ClientConfig.SPEC.save();
                },
                displayTone));

        int capsuleStartY = dualSemantic ? (int) (RING_OUTER_RADIUS + 12) : (int) (RING_INNER_RADIUS + 16);
        return new WheelLayout(sel, visibleSlots, title, summary, resolveIcon(appearance, sel),
                dualSemantic, slices, rimArcs, capsuleStartY, capsules);
    }

    private record SliceDraft(WheelOption option, ItemStack itemIcon, GlyphKind glyph, int activeTint) {}

    private static List<SliceDraft> fireModeDrafts(int slot, FireMode activeMode) {
        List<SliceDraft> list = new ArrayList<>(FireMode.values().length);
        for (FireMode fm : FireMode.values()) {
            list.add(new SliceDraft(
                    new WheelOption(Component.translatable(fm.translationKey()), activeMode == fm,
                            RiggingCombatActionPayload.setFireMode(slot, fm.ordinal()), PillTone.NEUTRAL),
                    ItemStack.EMPTY, glyphForFireMode(fm), CombatHudStyle.ACCENT));
        }
        return list;
    }

    private static void addCollapsedTopArc(List<RingSlice> slices, List<RimArc> rimArcs, List<SliceDraft> drafts) {
        int n = drafts.size();
        double perDeg = switch (n) {
            case 1 -> 88.0;
            case 2 -> 58.0;
            case 3 -> 44.0;
            default -> Math.min(40.0, (176.0 - (n - 1) * 4.0) / n);
        };
        double gapDeg = 4.0;
        double total = n * perDeg + (n - 1) * gapDeg;
        addArcGroup(slices, rimArcs, drafts, -90.0 - total * 0.5, -90.0 + total * 0.5, gapDeg);
    }

    private static void addArcGroup(List<RingSlice> slices, List<RimArc> rimArcs, List<SliceDraft> drafts,
                                    double startDeg, double endDeg, double gapDeg) {
        int n = drafts.size();
        if (n <= 0) return;
        double dir = endDeg >= startDeg ? 1.0 : -1.0;
        double total = Math.abs(endDeg - startDeg);
        double step = (total - gapDeg * (n - 1)) / n;
        double minDeg = Math.min(startDeg, endDeg);
        double maxDeg = Math.max(startDeg, endDeg);
        rimArcs.add(new RimArc(Math.toRadians(minDeg - 3.0), Math.toRadians(maxDeg + 3.0)));
        for (int i = 0; i < n; i++) {
            double d0 = startDeg + dir * i * (step + gapDeg);
            double d1 = d0 + dir * step;
            double lo = Math.min(d0, d1);
            double hi = Math.max(d0, d1);
            SliceDraft draft = drafts.get(i);
            slices.add(new RingSlice(draft.option(), Math.toRadians(lo), Math.toRadians(hi),
                    draft.itemIcon(), draft.glyph(), draft.activeTint()));
        }
    }

    // 放开外半径限制实现径向盲甩角度吸附；wrapRad 统一归约至 (-PI, PI] 避免 ±180° 接缝跳变。
    private static int hitTestSlice(WheelLayout layout) {
        if (layout.slices().isEmpty()) return -1;
        if (Math.hypot(cursorX, cursorY) < DEADZONE_RADIUS) return -1;
        double angle = Math.atan2(cursorY, cursorX);
        double slack = Math.toRadians(layout.dualSemantic() ? 6.0 : 12.0);
        int bestIdx = -1;
        double bestDiff = Double.MAX_VALUE;
        for (int i = 0; i < layout.slices().size(); i++) {
            RingSlice s = layout.slices().get(i);
            double mid = (s.a0Rad() + s.a1Rad()) * 0.5;
            double half = (s.a1Rad() - s.a0Rad()) * 0.5;
            double diff = Math.abs(wrapRad(angle - mid));
            if (diff <= half + slack && diff < bestDiff) {
                bestDiff = diff;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static double wrapRad(double rad) {
        double r = rad;
        while (r <= -Math.PI) r += Math.PI * 2.0;
        while (r > Math.PI) r -= Math.PI * 2.0;
        return r;
    }

    private static int[][] capsuleLocalRects(Font font, List<WheelOption> capsules, int startY) {
        int count = capsules.size();
        int[][] rects = new int[count][4];
        if (count == 0) return rects;
        int rows = (count + PILL_MAX_PER_ROW - 1) / PILL_MAX_PER_ROW;
        for (int row = 0; row < rows; row++) {
            int first = row * PILL_MAX_PER_ROW;
            int end = Math.min(count, first + PILL_MAX_PER_ROW);
            int rowW = 0;
            for (int i = first; i < end; i++) {
                int w = Math.max(54, Math.round(font.width(capsules.get(i).label().getString()) * CombatHudStyle.FONT_SMALL) + 21);
                rects[i][2] = w;
                rects[i][3] = PILL_H;
                rowW += w;
                if (i > first) rowW += PILL_GAP_X;
            }
            int x = -rowW / 2;
            int y = startY + row * (PILL_H + PILL_GAP_Y);
            for (int i = first; i < end; i++) {
                rects[i][0] = x;
                rects[i][1] = y;
                x += rects[i][2] + PILL_GAP_X;
            }
        }
        return rects;
    }

    private static boolean inCapsuleCorridor(int[][] rects, int startY) {
        if (rects.length == 0 || cursorY < startY - 6.0) return false;
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        for (int[] r : rects) {
            minX = Math.min(minX, r[0]);
            maxX = Math.max(maxX, r[0] + r[2]);
        }
        return cursorX >= minX - 12.0 && cursorX <= maxX + 12.0;
    }

    private static int hitTestCapsule(int[][] rects) {
        for (int i = 0; i < rects.length; i++) {
            int[] r = rects[i];
            if (cursorX >= r[0] - 2.0 && cursorX <= r[0] + r[2] + 2.0
                    && cursorY >= r[1] - 2.0 && cursorY <= r[1] + r[3] + 2.0) {
                return i;
            }
        }
        return -1;
    }

    private static ItemStack resolveIcon(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return ItemStack.EMPTY;
        var idOpt = appearance.weaponModels().get(slot);
        return idOpt.map(id -> ICON_CACHE.computeIfAbsent(id, EquipmentRules::create)).orElse(ItemStack.EMPTY);
    }

    private static @Nullable WeaponCombatSpec resolveSpec(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return null;
        return appearance.weaponModels().get(slot).flatMap(WeaponCombatCatalog::find).orElse(null);
    }

    private static boolean hasWeaponOfCategory(PlayerRiggingSummary.AppearanceSnapshot appearance,
                                               EquipmentCategory category, boolean onlyAntiAirMissile) {
        for (var opt : appearance.weaponModels()) {
            if (opt.isEmpty()) continue;
            var spec = WeaponCombatCatalog.find(opt.get()).orElse(null);
            if (spec == null || spec.category() != category) continue;
            if (!onlyAntiAirMissile || spec.isAntiAirMissile()) return true;
        }
        return false;
    }

    private static String shortWeaponTitle(WeaponCombatSpec spec) {
        if (spec.isMainGun()) return Component.translatable("gui.piranport.tactical_wheel.slot.main_gun").getString();
        if (spec.isTorpedo()) return Component.translatable("gui.piranport.tactical_wheel.slot.torpedo").getString();
        if (spec.isDepthCharge()) return Component.translatable("gui.piranport.tactical_wheel.slot.depth_charge").getString();
        if (spec.isAntiShipMissile()) return "SY-1";
        if (spec.isAntiAirMissile()) return "MK-10";
        return switch (spec.category()) {
            case FIGHTER -> Component.translatable("gui.piranport.tactical_wheel.slot.fighter").getString();
            case BOMBER -> Component.translatable("gui.piranport.tactical_wheel.slot.bomber").getString();
            case TORPEDO_BOMBER -> Component.translatable("gui.piranport.tactical_wheel.slot.torpedo_bomber").getString();
            case RECONNAISSANCE_AIRCRAFT -> Component.translatable("gui.piranport.tactical_wheel.slot.recon").getString();
            default -> "--";
        };
    }

    // 读取物理键盘或鼠标绑定状态，绝不消费也不拦截原版 keyPlayerList。
    public static boolean isKeyPhysicallyDown(Minecraft mc, KeyMapping mapping) {
        if (mc == null || mapping == null || mapping.isUnbound()) return false;
        long window = mc.getWindow().getWindow();
        InputConstants.Key key = mapping.getKey();
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return GLFW.glfwGetKey(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return false;
    }
}
