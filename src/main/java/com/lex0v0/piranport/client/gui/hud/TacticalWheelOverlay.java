package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

// 零 Mixin 纯 HUD 叠层战术轮盘（默认按住 Tab 弹出、松手生效）：
// 注册于 VanillaGuiLayers.TAB_LIST 之上，与原版玩家列表互不干扰且叠层置顶；机动不断档、锁定视角并驱动柔和虚拟游标。
public final class TacticalWheelOverlay {
    private static final float DEADZONE_RADIUS = 22.0F;
    private static final float RING_INNER_RADIUS = 38.0F;
    private static final float RING_OUTER_RADIUS = 96.0F;
    private static final float MAX_CURSOR_RADIUS = 196.0F;
    private static final int CAPSULE_W = 88;
    private static final int CAPSULE_H = 19;
    private static final int CAPSULE_GAP_X = 5;
    private static final int CAPSULE_GAP_Y = 4;
    private static final int CAPSULE_MAX_PER_ROW = 3;
    private static final int CAPSULE_OFFSET_Y = 104;

    private static final int COL_RING_IDLE = 0xCC0B1C32;
    private static final int COL_RING_ACTIVE = 0xD8153E66;
    private static final int COL_RING_HOVER = 0xE81E6898;
    private static final int COL_BORDER_IDLE = 0xDD326A99;
    private static final int COL_BORDER_HOVER = NavalGuiTheme.SELECTED_BRIGHT;
    private static final int COL_OUTER_FRAME = 0xEE29B9E5;
    private static final int COL_CENTER_FILL = 0xE8081526;
    private static final int COL_TEXT_MAIN = NavalGuiTheme.TEXT_MAIN;
    private static final int COL_TEXT_ACTIVE = NavalGuiTheme.SELECTED_BRIGHT;
    private static final int COL_TEXT_DIM = NavalGuiTheme.TEXT_DIM;

    private static final Map<ResourceLocation, ItemStack> ICON_CACHE = new HashMap<>();

    private static boolean active;
    private static double cursorX;
    private static double cursorY;
    private static double lastRawMouseX;
    private static double lastRawMouseY;
    private static boolean rawMouseInitialized;

    private record WheelOption(Component label, boolean currentActive,
                               @Nullable net.minecraft.network.protocol.common.custom.CustomPacketPayload payload,
                               @Nullable Component disabledHint) {
        WheelOption(Component label, boolean currentActive,
                    @Nullable net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
            this(label, currentActive, payload, null);
        }
    }

    private TacticalWheelOverlay() {}

    public static boolean isActive() {
        return active;
    }

    public static void clear() {
        active = false;
        cursorX = 0.0;
        cursorY = 0.0;
        rawMouseInitialized = false;
    }

    private static float computeWheelScale(Minecraft mc) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        return Math.max(0.5F, Math.min(1.0F, Math.min((sw - 16) / 280.0F, (sh - 16) / 276.0F)));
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
                cursorX = 0.0;
                cursorY = 0.0;
                lastRawMouseX = rawX;
                lastRawMouseY = rawY;
                rawMouseInitialized = true;
                return;
            }
            if (rawMouseInitialized) {
                double scale = Math.max(1.0, mc.getWindow().getGuiScale()) * computeWheelScale(mc);
                double dx = (rawX - lastRawMouseX) / scale;
                double dy = (rawY - lastRawMouseY) / scale;
                cursorX += dx;
                cursorY += dy;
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
            // 松开 Tab：仅在条件仍合法时提交当前高亮动作。
            if (eligible) {
                commitHighlightedOption(mc, self);
            }
            clear();
        }
    }

    private static void commitHighlightedOption(Minecraft mc, PlayerRiggingSummary.SelfSummary self) {
        var layout = buildLayout(mc, self);
        WheelOption chosen = resolveHoveredOption(layout);
        if (chosen == null || chosen.payload() == null) {
            return;
        }
        PacketDistributor.sendToServer(chosen.payload());
        if (mc.player != null) {
            mc.player.playSound(com.lex0v0.piranport.registry.ModSounds.TACTICAL_WHEEL_SWITCH.get(), 0.55F, 1.05F);
        }
    }

    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.options.hideGui) return;
        var self = ClientRiggingCache.self();
        if (!self.transformed()) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        float wheelScale = computeWheelScale(mc);
        Font font = mc.font;
        var layout = buildLayout(mc, self);
        int hoveredRingIdx = hitTestRing(layout.ringOptions().size());
        int hoveredCapsuleIdx = hoveredRingIdx >= 0 ? -1 : hitTestCapsule(layout.capsules().size());
        float originX = sw * 0.5F;
        float originY = sh * 0.5F - (layout.capsules().size() > CAPSULE_MAX_PER_ROW ? 26.0F : 16.0F) * wheelScale;
        int cx = 0;
        int cy = 0;

        g.pose().pushPose();
        g.pose().translate(originX, originY, 0.0F);
        if (wheelScale < 1.0F) {
            g.pose().scale(wheelScale, wheelScale, 1.0F);
        }
        try {
            // 0. 绘制利落 1.2px 结构外圈与内圈装饰线（收敛弥散外光晕）
            drawArcSector(g, cx, cy, RING_OUTER_RADIUS + 1.5F, RING_OUTER_RADIUS + 2.7F, 0.0, Math.PI * 2.0, COL_OUTER_FRAME);
            drawArcSector(g, cx, cy, RING_INNER_RADIUS - 1.2F, RING_INNER_RADIUS, 0.0, Math.PI * 2.0, COL_BORDER_IDLE);

            // 1. 绘制主环动态扇区
            int count = layout.ringOptions().size();
            if (count > 0) {
                double stepRad = (Math.PI * 2.0) / count;
                double startOffset = -Math.PI / 2.0 - stepRad / 2.0;
                for (int i = 0; i < count; i++) {
                    WheelOption opt = layout.ringOptions().get(i);
                    double a0 = startOffset + i * stepRad + 0.03;
                    double a1 = startOffset + (i + 1) * stepRad - 0.03;
                    boolean hovered = i == hoveredRingIdx;
                    int fill = hovered ? COL_RING_HOVER : (opt.currentActive() ? COL_RING_ACTIVE : COL_RING_IDLE);
                    int border = hovered ? COL_BORDER_HOVER : (opt.currentActive() ? COL_TEXT_ACTIVE : COL_BORDER_IDLE);
                    drawArcSector(g, cx, cy, RING_INNER_RADIUS, RING_OUTER_RADIUS, a0, a1, fill);
                    drawArcBorder(g, cx, cy, RING_OUTER_RADIUS - 1.5F, RING_OUTER_RADIUS, a0, a1, border);

                    double mid = (a0 + a1) * 0.5;
                    float labelR = (RING_INNER_RADIUS + RING_OUTER_RADIUS) * 0.52F;
                    int lx = cx + Math.round((float) (Math.cos(mid) * labelR));
                    int ly = cy + Math.round((float) (Math.sin(mid) * labelR));
                    String text = opt.label().getString();
                    int tw = font.width(text);
                    int textColor = hovered ? COL_TEXT_MAIN : (opt.currentActive() ? COL_TEXT_ACTIVE : COL_TEXT_MAIN);
                    g.drawString(font, text, lx - tw / 2, ly - 4, textColor, false);
                }
            } else {
                drawArcSector(g, cx, cy, RING_INNER_RADIUS, RING_OUTER_RADIUS, 0.0, Math.PI * 2.0, COL_RING_IDLE);
                String empty = Component.translatable("gui.piranport.tactical_wheel.no_slot_modes").getString();
                g.drawString(font, empty, cx - font.width(empty) / 2, cy - 66, COL_TEXT_DIM, false);
            }

            // 2. 绘制中心圆（取消盲区 + 当前武器高清图标 + 槽号/状态）
            boolean inCancelZone = Math.hypot(cursorX, cursorY) < DEADZONE_RADIUS;
            drawArcSector(g, cx, cy, 0.0F, RING_INNER_RADIUS - 2.0F, 0.0, Math.PI * 2.0, COL_CENTER_FILL);
            drawArcBorder(g, cx, cy, RING_INNER_RADIUS - 3.2F, RING_INNER_RADIUS - 2.0F, 0.0, Math.PI * 2.0,
                    inCancelZone ? COL_BORDER_HOVER : COL_BORDER_IDLE);
            g.flush();

            String header = "[" + (layout.selectedSlot() + 1) + "]" + layout.slotTitle();
            String sub = inCancelZone
                    ? Component.translatable("gui.piranport.tactical_wheel.cancel").getString()
                    : layout.statusSummary();
            if (!layout.slotIcon().isEmpty()) {
                try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                    g.renderItem(layout.slotIcon(), cx - 8, cy - 24);
                }
                g.drawString(font, header, cx - font.width(header) / 2, cy - 4, COL_TEXT_MAIN, false);
                g.drawString(font, sub, cx - font.width(sub) / 2, cy + 7, inCancelZone ? COL_TEXT_DIM : COL_TEXT_ACTIVE, false);
            } else {
                g.drawString(font, header, cx - font.width(header) / 2, cy - 9, COL_TEXT_MAIN, false);
                g.drawString(font, sub, cx - font.width(sub) / 2, cy + 2, inCancelZone ? COL_TEXT_DIM : COL_TEXT_ACTIVE, false);
            }

            // 3. 绘制底部全舰通用胶囊开关（与命中检测共享双排自适应坐标，4–6 枚胶囊全部落入游标半径内）
            List<WheelOption> capsules = layout.capsules();
            int capsuleBottomY = CAPSULE_OFFSET_Y;
            if (!capsules.isEmpty()) {
                for (int i = 0; i < capsules.size(); i++) {
                    WheelOption cap = capsules.get(i);
                    int[] rect = capsuleLocalRect(i, capsules.size());
                    int bx = cx + rect[0];
                    int y = cy + rect[1];
                    capsuleBottomY = Math.max(capsuleBottomY, rect[1] + CAPSULE_H);
                    boolean hovered = i == hoveredCapsuleIdx;
                    int fill = hovered ? COL_RING_HOVER : (cap.currentActive() ? COL_RING_ACTIVE : COL_RING_IDLE);
                    int border = hovered ? COL_BORDER_HOVER : (cap.currentActive() ? COL_TEXT_ACTIVE : COL_BORDER_IDLE);
                    g.fill(bx, y, bx + CAPSULE_W, y + CAPSULE_H, fill);
                    ManufacturingGuiStyle.outline(g, bx, y, CAPSULE_W, CAPSULE_H, border);
                    String text = NavalGuiTheme.shorten(font, cap.label().getString(), CAPSULE_W - 6);
                    int tw = font.width(text);
                    g.drawString(font, text, bx + (CAPSULE_W - tw) / 2, y + 6,
                            hovered || cap.currentActive() ? COL_TEXT_MAIN : COL_TEXT_DIM, false);
                }
            }

            // 4. 底部操作提示行（垫半透明深海底条保证强背景可读性，全盘统一无投影字形）
            String hint = Component.translatable("gui.piranport.tactical_wheel.hint").getString();
            if (hoveredCapsuleIdx >= 0 && hoveredCapsuleIdx < capsules.size()) {
                Component capHint = capsules.get(hoveredCapsuleIdx).disabledHint();
                if (capHint != null) {
                    hint = capHint.getString();
                }
            }
            int hintW = font.width(hint);
            int hintY = cy + (capsules.isEmpty() ? CAPSULE_OFFSET_Y + 4 : capsuleBottomY + 6);
            g.fill(cx - hintW / 2 - 4, hintY - 1, cx + hintW / 2 + 4, hintY + 9, NavalGuiTheme.BAND_TINT);
            g.drawString(font, hint, cx - hintW / 2, hintY, COL_TEXT_DIM, false);

            // 5. 绘制柔和虚拟游标
            int px = cx + Math.round((float) cursorX);
            int py = cy + Math.round((float) cursorY);
            g.fill(px - 3, py - 1, px + 4, py + 2, COL_BORDER_HOVER);
            g.fill(px - 1, py - 3, px + 2, py + 4, COL_BORDER_HOVER);
        } finally {
            g.pose().popPose();
        }
    }

    private record WheelLayout(int selectedSlot, String slotTitle, String statusSummary, ItemStack slotIcon,
                               List<WheelOption> ringOptions, List<WheelOption> capsules) {}

    private static ItemStack resolveIcon(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return ItemStack.EMPTY;
        var idOpt = appearance.weaponModels().get(slot);
        if (idOpt.isEmpty()) return ItemStack.EMPTY;
        return ICON_CACHE.computeIfAbsent(idOpt.get(), EquipmentRules::create);
    }

    private static WheelLayout buildLayout(Minecraft mc, PlayerRiggingSummary.SelfSummary self) {
        var combat = self.combat();
        var appearance = mc.player != null
                ? ClientRiggingCache.appearance(mc.player.getId())
                : PlayerRiggingSummary.AppearanceSnapshot.EMPTY;
        int sel = combat.selectedSlot();
        WeaponCombatSpec spec = resolveSpec(appearance, sel);
        List<WheelOption> ring = new ArrayList<>();
        String title = spec != null ? shortWeaponTitle(spec) : "--";
        String summary = "";

        if (spec != null) {
            if (spec.isMainGun()) {
                for (ShellType st : ShellType.values()) {
                    ring.add(new WheelOption(
                            Component.translatable(st.translationKey()),
                            combat.selectedShell() == st,
                            RiggingCombatActionPayload.setShell(sel, st.ordinal())));
                }
                for (FireMode fm : FireMode.values()) {
                    ring.add(new WheelOption(
                            Component.translatable(fm.translationKey()),
                            combat.fireMode() == fm,
                            RiggingCombatActionPayload.setFireMode(sel, fm.ordinal())));
                }
                summary = Component.translatable(combat.selectedShell().translationKey()).getString()
                        + "·" + Component.translatable(combat.fireMode().translationKey()).getString();
            } else if (spec.isTorpedo()) {
                for (TorpedoType tt : TorpedoType.values()) {
                    ring.add(new WheelOption(
                            Component.translatable(tt.translationKey()),
                            combat.selectedTorpedo() == tt,
                            RiggingCombatActionPayload.setTorpedo(sel, tt.ordinal())));
                }
                for (FireMode fm : FireMode.values()) {
                    ring.add(new WheelOption(
                            Component.translatable(fm.translationKey()),
                            combat.fireMode() == fm,
                            RiggingCombatActionPayload.setFireMode(sel, fm.ordinal())));
                }
                summary = Component.translatable(combat.selectedTorpedo().translationKey()).getString()
                        + "·" + Component.translatable(combat.fireMode().translationKey()).getString();
            } else if (spec.isDepthCharge()) {
                for (FireMode fm : FireMode.values()) {
                    ring.add(new WheelOption(
                            Component.translatable(fm.translationKey()),
                            combat.fireMode() == fm,
                            RiggingCombatActionPayload.setFireMode(sel, fm.ordinal())));
                }
                summary = Component.translatable(combat.fireMode().translationKey()).getString();
            } else if (spec.isAntiShipMissile()) {
                for (FireMode fm : FireMode.values()) {
                    ring.add(new WheelOption(
                            Component.translatable(fm.translationKey()),
                            combat.missileFireMode() == fm,
                            RiggingCombatActionPayload.setFireMode(sel, fm.ordinal())));
                }
                summary = Component.translatable(combat.missileFireMode().translationKey()).getString();
            } else if (spec.isAntiAirMissile()) {
                boolean guardOn = combat.missileAutoGuardEnabled();
                ring.add(new WheelOption(
                        Component.translatable(guardOn ? "gui.piranport.tactical_wheel.mk10_off" : "gui.piranport.tactical_wheel.mk10_on"),
                        guardOn,
                        RiggingCombatActionPayload.toggleMissileGuard()));
                summary = Component.translatable(guardOn
                        ? "hud.piranport.combat.mk10_guard_on"
                        : "hud.piranport.combat.mk10_guard_off").getString();
            } else if (spec.isAircraft()) {
                boolean airborne = combat.isAircraftSlotLocked(sel);
                boolean alreadyRtb = combat.aircraftFlightState(sel) == AircraftFlightState.RTB;
                if (spec.category() == EquipmentCategory.FIGHTER) {
                    AircraftTacticalMode curMode = combat.aircraftTacticalMode(sel);
                    for (AircraftTacticalMode tm : AircraftTacticalMode.values()) {
                        ring.add(new WheelOption(
                                Component.translatable(tm.translationKey()),
                                curMode == tm,
                                RiggingCombatActionPayload.setFighterMode(sel, tm.ordinal())));
                    }
                    summary = Component.translatable(curMode.translationKey()).getString();
                } else {
                    summary = Component.translatable(combat.aircraftFlightState(sel).translationKey()).getString();
                }
                if (airborne && !alreadyRtb) {
                    ring.add(new WheelOption(
                            Component.translatable("gui.piranport.tactical_wheel.recall_slot"),
                            false,
                            RiggingCombatActionPayload.recallAircraft(sel)));
                }
            }
        }

        // 底部全舰通用胶囊开关：仅核心实际装备副炮时显示副炮近防/哨戒；射控态切近防、非射控变身态切常规哨戒。
        List<WheelOption> capsules = new ArrayList<>();
        if (combat.hasSecondaryGun()) {
            if (self.fireControlActive()) {
                boolean secondaryOn = !combat.fireControlSecondaryPaused();
                capsules.add(new WheelOption(
                        Component.translatable(secondaryOn
                                ? "gui.piranport.tactical_wheel.fc_secondary_on"
                                : "gui.piranport.tactical_wheel.fc_secondary_off"),
                        secondaryOn,
                        RiggingCombatActionPayload.toggleFireControlSecondary()));
            } else {
                capsules.add(new WheelOption(
                        Component.translatable(combat.sentryEnabled()
                                ? "gui.piranport.tactical_wheel.sentry_on"
                                : "gui.piranport.tactical_wheel.sentry_off"),
                        combat.sentryEnabled(),
                        RiggingCombatActionPayload.toggleSentry()));
            }
        }

        boolean hasMk10 = hasWeaponOfCategory(appearance, EquipmentCategory.MISSILE_LAUNCHER, true);
        if (hasMk10 && (spec == null || !spec.isAntiAirMissile())) {
            capsules.add(new WheelOption(
                    Component.translatable(combat.missileAutoGuardEnabled()
                            ? "gui.piranport.tactical_wheel.mk10_on"
                            : "gui.piranport.tactical_wheel.mk10_off"),
                    combat.missileAutoGuardEnabled(),
                    RiggingCombatActionPayload.toggleMissileGuard()));
        }

        if (combat.lockedAircraftSlotMask() != 0) {
            capsules.add(new WheelOption(
                    Component.translatable("gui.piranport.tactical_wheel.recall_all"),
                    false,
                    RiggingCombatActionPayload.recallAllAircraft()));
        }

        // 4.1.1 交战保险切换胶囊：默认 IFF 安全（保护友方 NPC/村民免误伤），切换自由交战后可锁定并打击任意存活生物。
        boolean weaponsFree = combat.weaponsFreeMode();
        capsules.add(new WheelOption(
                Component.translatable(weaponsFree
                        ? "gui.piranport.tactical_wheel.iff_weapons_free"
                        : "gui.piranport.tactical_wheel.iff_safe"),
                weaponsFree,
                RiggingCombatActionPayload.toggleWeaponsFree()));

        // 4.1.4 旱地行舟一键临时开关：核心装配 land_navigation 时高亮开/关切换，未装配时灰态提示港区学院获取。
        boolean hasLandNav = self.hasEquippedTactic(com.lex0v0.piranport.domain.rigging.CoreTacticMath.LAND_NAVIGATION);
        if (hasLandNav) {
            boolean landOn = self.landNavigationEnabled();
            capsules.add(new WheelOption(
                    Component.translatable(landOn
                            ? "gui.piranport.tactical_wheel.land_nav_on"
                            : "gui.piranport.tactical_wheel.land_nav_off"),
                    landOn,
                    com.lex0v0.piranport.network.payload.ToggleLandNavigationPayload.INSTANCE));
        } else {
            capsules.add(new WheelOption(
                    Component.translatable("gui.piranport.tactical_wheel.land_nav_locked"),
                    false,
                    null,
                    Component.translatable("gui.piranport.tactical_wheel.land_nav_need_academy")));
        }

        return new WheelLayout(sel, title, summary, resolveIcon(appearance, sel), ring, capsules);
    }

    private static @Nullable WheelOption resolveHoveredOption(WheelLayout layout) {
        int ringIdx = hitTestRing(layout.ringOptions().size());
        if (ringIdx >= 0) return layout.ringOptions().get(ringIdx);
        int capIdx = hitTestCapsule(layout.capsules().size());
        if (capIdx >= 0) return layout.capsules().get(capIdx);
        return null;
    }

    private static int hitTestRing(int count) {
        if (count <= 0) return -1;
        double r = Math.hypot(cursorX, cursorY);
        if (r < DEADZONE_RADIUS || r > RING_OUTER_RADIUS + 8.0) return -1;
        // 向下滑入底部胶囊区域时不抢占胶囊命中。
        if (cursorY >= CAPSULE_OFFSET_Y - 4.0) return -1;
        double angle = Math.atan2(cursorY, cursorX);
        double step = (Math.PI * 2.0) / count;
        double rel = angle - (-Math.PI / 2.0 - step / 2.0);
        while (rel < 0.0) rel += Math.PI * 2.0;
        while (rel >= Math.PI * 2.0) rel -= Math.PI * 2.0;
        int idx = (int) Math.floor(rel / step);
        return Math.clamp(idx, 0, count - 1);
    }

    // 共享胶囊布局计算：超过 3 枚自动折行双排居中，确保 1–6 枚全部处于游标可达半径与 854×480 小屏宽度内。
    private static int[] capsuleLocalRect(int index, int count) {
        int rows = (count + CAPSULE_MAX_PER_ROW - 1) / CAPSULE_MAX_PER_ROW;
        int row = index / CAPSULE_MAX_PER_ROW;
        int col = index % CAPSULE_MAX_PER_ROW;
        int rowCount = (row == rows - 1) ? (count - row * CAPSULE_MAX_PER_ROW) : CAPSULE_MAX_PER_ROW;
        int rowW = rowCount * CAPSULE_W + (rowCount - 1) * CAPSULE_GAP_X;
        int lx = -rowW / 2 + col * (CAPSULE_W + CAPSULE_GAP_X);
        int ly = CAPSULE_OFFSET_Y + row * (CAPSULE_H + CAPSULE_GAP_Y);
        return new int[]{lx, ly};
    }

    private static int hitTestCapsule(int count) {
        if (count <= 0) return -1;
        for (int i = 0; i < count; i++) {
            int[] rect = capsuleLocalRect(i, count);
            if (cursorX >= rect[0] - 2.0 && cursorX <= rect[0] + CAPSULE_W + 2.0
                    && cursorY >= rect[1] - 2.0 && cursorY <= rect[1] + CAPSULE_H + 2.0) {
                return i;
            }
        }
        return -1;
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

    private static void drawArcSector(GuiGraphics g, float cx, float cy, float innerR, float outerR,
                                      double startRad, double endRad, int argb) {
        int segs = Math.max(8, (int) Math.ceil(Math.abs(endRad - startRad) / 0.14));
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int gr = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        for (int i = 0; i < segs; i++) {
            double t0 = Mth.lerp((double) i / segs, startRad, endRad);
            double t1 = Mth.lerp((double) (i + 1) / segs, startRad, endRad);
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0);
            float c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            // 与 GuiGraphics.fill 保持一致的屏幕正面顶点缠绕顺序（+Y 向下坐标系负叉积），避免被 OpenGL 背面剔除。
            vc.addVertex(mat, cx + c0 * innerR, cy + s0 * innerR, 0).setColor(r, gr, b, a);
            vc.addVertex(mat, cx + c1 * innerR, cy + s1 * innerR, 0).setColor(r, gr, b, a);
            vc.addVertex(mat, cx + c1 * outerR, cy + s1 * outerR, 0).setColor(r, gr, b, a);
            vc.addVertex(mat, cx + c0 * outerR, cy + s0 * outerR, 0).setColor(r, gr, b, a);
        }
    }

    private static void drawArcBorder(GuiGraphics g, float cx, float cy, float innerR, float outerR,
                                      double startRad, double endRad, int argb) {
        drawArcSector(g, cx, cy, innerR, outerR, startRad, endRad, argb);
    }
}
