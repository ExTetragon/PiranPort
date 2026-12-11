package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.client.event.RiggingZoomController;
import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.MuzzleResolver;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.event.ClientRiggingEvents;
import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.DetectionAlertState;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.SensorMedium;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 轻量舰娘状态与战斗 HUD：左上角显示油量/姿态/射控模式与实时快捷键提示、装填条与火控锁定读数，避开原版血条与快捷栏。
public final class RiggingHudOverlay {
    private static final int HUD_X = 8;
    private static final int HUD_Y = 8;
    private static final int HUD_W = 172;
    private static final int HUD_H = 38;
    private static final int BG_FILL = 0xcc0d2233;
    private static final int BORDER_NORMAL = 0xff3b7396;
    private static final int BORDER_FIRE_CONTROL = 0xffe4b949;
    private static final int BORDER_CHANNEL = 0xff8cc8e8;
    private static final int BORDER_LOW_FUEL = 0xffd9534f;
    private static final int TEXT_WHITE = ManufacturingGuiStyle.TEXT;
    private static final int TEXT_MUTED = ManufacturingGuiStyle.MUTED;
    private static final int TEXT_GOLD = 0xffe4b949;
    private static final int TEXT_AMBER = 0xfff0a030;
    private static final int TEXT_OFF_ANGLE = 0xffc87dff;
    private static final int TEXT_CYAN = 0xff78d8ff;
    private static final int TEXT_GREEN = 0xff7be08a;
    private static final int SLOT_BLOCKED_BG = 0xff3b1418;
    private static final int SLOT_BLOCKED_FILL = 0xffc94a4a;
    private static final int SONAR_BRACKET_COLOR = 0xee4ee2ec;
    private static final int RADAR_BRACKET_COLOR = 0xeef2c96b;
    private static final int BVR_ARROW_COLOR = 0xee78d8ff;
    private static final double OPTICAL_RANGEFINDER_MAX_RANGE = 128.0;
    private static final int DEPTH_CHARGE_PREDICT_STEPS = 60;
    private static final ResourceLocation HOTBAR_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar");
    private static final ResourceLocation HOTBAR_OFFHAND_LEFT_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final ResourceLocation HOTBAR_OFFHAND_RIGHT_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_right");
    private static final Map<ResourceLocation, ItemStack> WEAPON_ICON_CACHE = new HashMap<>();
    private static long cachedDepthChargeTick = Long.MIN_VALUE;
    private static int cachedDepthChargeSlot = -1;
    private static @Nullable Vec3 cachedDepthChargeImpact;
    private static boolean cachedDepthChargeWater;
    private static long cachedOpticalRangeTick = Long.MIN_VALUE;
    private static int cachedOpticalRangeMeters = -1;

    private RiggingHudOverlay() {}

    // 射控态替代渲染原版快捷栏：完整保留栏位、物品、副手与资源包贴图，仅移除原版选中方框，与屏蔽左右键交互语义统一。
    public static void renderHotbarWithoutSelection(GuiGraphics g, Minecraft mc, DeltaTracker deltaTracker) {
        if (!(mc.getCameraEntity() instanceof Player player)) return;
        ItemStack offhand = player.getOffhandItem();
        HumanoidArm offhandArm = player.getMainArm().getOpposite();
        int halfW = g.guiWidth() / 2;
        int guiH = g.guiHeight();
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, -90.0F);
        g.blitSprite(HOTBAR_SPRITE, halfW - 91, guiH - 22, 182, 22);
        if (!offhand.isEmpty()) {
            if (offhandArm == HumanoidArm.LEFT) {
                g.blitSprite(HOTBAR_OFFHAND_LEFT_SPRITE, halfW - 91 - 29, guiH - 23, 29, 24);
            } else {
                g.blitSprite(HOTBAR_OFFHAND_RIGHT_SPRITE, halfW + 91, guiH - 23, 29, 24);
            }
        }
        g.pose().popPose();

        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
        int seed = 1;
        for (int slot = 0; slot < 9; slot++) {
            int sx = halfW - 90 + slot * 20 + 2;
            int sy = guiH - 16 - 3;
            renderHotbarItemSlot(g, mc, player, sx, sy, player.getInventory().items.get(slot), partialTick, seed++);
        }
        if (!offhand.isEmpty()) {
            int oy = guiH - 16 - 3;
            int ox = offhandArm == HumanoidArm.LEFT ? halfW - 91 - 26 : halfW + 91 + 10;
            renderHotbarItemSlot(g, mc, player, ox, oy, offhand, partialTick, seed);
        }
        RenderSystem.disableBlend();
    }

    private static void renderHotbarItemSlot(GuiGraphics g, Minecraft mc, Player player,
                                             int x, int y, ItemStack stack, float partialTick, int seed) {
        if (stack.isEmpty()) return;
        float pop = stack.getPopTime() - partialTick;
        if (pop > 0.0F) {
            float scale = 1.0F + pop / 5.0F;
            g.pose().pushPose();
            g.pose().translate(x + 8.0F, y + 12.0F, 0.0F);
            g.pose().scale(1.0F / scale, (scale + 1.0F) / 2.0F, 1.0F);
            g.pose().translate(-(x + 8.0F), -(y + 12.0F), 0.0F);
        }
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            g.renderItem(player, stack, x, y, seed);
        }
        if (pop > 0.0F) {
            g.pose().popPose();
        }
        g.renderItemDecorations(mc.font, stack, x, y);
    }

    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator() || mc.level == null) return;
        long localNow = mc.level.getGameTime();
        if (mc.screen == null) {
            renderHitmarker(g, mc, localNow);
        }

        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        RiggingSensorSnapshotPayload sensorSnap = ClientRiggingCache.sensorSnapshot();
        // 使用主世界校准刻比对冷却/装填戳，避免进入下界/末地时 HUD 倒计时漂移。
        long now = ClientRiggingCache.calibratedOverworldTick(localNow);
        long remainingCd = Math.max(0L, self.cooldownEndTick() - now);
        boolean showPanel = self.transformed() || (self.hasCore() && remainingCd > 0L);
        Font font = mc.font;

        int offsetX = ClientConfig.HUD_ANCHOR_OFFSET_X.get();
        int offsetY = ClientConfig.HUD_ANCHOR_OFFSET_Y.get();
        float hudScale = ClientConfig.HUD_SCALE.get().floatValue();

        if (!showPanel) {
            if (sensorSnap.selfAlertState() != DetectionAlertState.NONE) {
                g.pose().pushPose();
                g.pose().translate(offsetX + HUD_X * (1.0F - hudScale), offsetY + HUD_Y * (1.0F - hudScale), 0.0F);
                g.pose().scale(hudScale, hudScale, 1.0F);
                renderDetectionAlertBadge(g, font, sensorSnap.selfAlertState(), HUD_X, HUD_Y, now);
                g.pose().popPose();
            }
            return;
        }

        boolean lowFuel = self.transformed() && self.fuelCapacity() > 0 && self.fuelAmount() * 5 < self.fuelCapacity();
        boolean flashWarn = lowFuel && ((now / 10L) % 2L == 0L);
        int border = flashWarn ? BORDER_LOW_FUEL : self.fireControlActive() ? BORDER_FIRE_CONTROL : BORDER_NORMAL;

        boolean showDiveBar = self.transformed()
                && self.shipType().filter(t -> t == ShipType.SUBMARINE).isPresent()
                && (mc.player.isInWater() || self.diveTicksRemaining() < self.maxDiveTicks());
        int panelH = showDiveBar ? HUD_H + 12 : HUD_H;

        g.pose().pushPose();
        g.pose().translate(offsetX + HUD_X * (1.0F - hudScale), offsetY + HUD_Y * (1.0F - hudScale), 0.0F);
        g.pose().scale(hudScale, hudScale, 1.0F);

        g.fill(HUD_X, HUD_Y, HUD_X + HUD_W, HUD_Y + panelH, BG_FILL);
        ManufacturingGuiStyle.outline(g, HUD_X, HUD_Y, HUD_W, panelH, border);

        // 第一行：舰名 + 姿态徽标（或冷却读秒）。
        String shipName = self.shipId().map(ShipDefinitions::byId)
                .map(ship -> Component.translatable(ship.translationKey()).getString())
                .orElseGet(() -> self.shipId().map(ResourceLocation::toString).orElse("?"));
        Component badge;
        int badgeColor;
        if (self.fireControlActive()) {
            badge = Component.translatable("hud.piranport.rigging.fire_control");
            badgeColor = TEXT_GOLD;
        } else if (self.transformed()) {
            badge = Component.literal(Component.translatable("hud.piranport.rigging.transformed").getString()
                    + " [" + shortKeyName(ModClientEvents.TOGGLE_FIRE_CONTROL_KEY) + "]");
            badgeColor = TEXT_CYAN;
        } else {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            badge = Component.translatable("hud.piranport.rigging.cooldown", sec);
            badgeColor = TEXT_MUTED;
        }
        String badgeStr = badge.getString();
        int badgeW = font.width(badgeStr);
        int maxNameW = Math.max(24, HUD_W - 14 - badgeW);
        String clippedName = font.width(shipName) <= maxNameW ? shipName
                : font.plainSubstrByWidth(shipName, Math.max(0, maxNameW - font.width("…"))) + "…";
        g.drawString(font, clippedName, HUD_X + 5, HUD_Y + 4,
                self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID ? RiggingCoreItem.NAME_COLOR : TEXT_MUTED, false);
        g.drawString(font, badgeStr, HUD_X + HUD_W - 5 - badgeW, HUD_Y + 4, badgeColor, false);

        // 第二行：横向带刻度暖金燃油条。
        ManufacturingGuiStyle.horizontalFuel(g, HUD_X + 5, HUD_Y + 15, HUD_W - 10, 9, self.fuelAmount(), self.fuelCapacity());

        // 第三行：当前航行油耗档位与副炮/哨戒徽标（左）+ 燃油数值与冷却提示（右）。
        String fuelStr = self.fuelAmount() + "/" + self.fuelCapacity() + "mB";
        if (self.transformed() && remainingCd > 0L) {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            fuelStr = "CD" + sec + "s  " + self.fuelAmount() + "mB";
        }
        int fuelW = font.width(fuelStr);
        if (self.transformed()) {
            CruiseGear gear = self.cruiseGear();
            Component gearText = Component.translatable("hud.piranport.rigging.gear." + gear.name().toLowerCase(java.util.Locale.ROOT));
            int gearColor = gear == CruiseGear.SPRINT ? TEXT_GOLD : gear == CruiseGear.CRUISE ? TEXT_CYAN : TEXT_MUTED;
            String gearStr = gearText.getString();
            g.drawString(font, gearStr, HUD_X + 5, HUD_Y + 26, gearColor, false);
            int nextX = HUD_X + 5 + font.width(gearStr) + 4;
            int maxTagRight = HUD_X + HUD_W - 8 - fuelW;
            if (self.combat().hasSecondaryGun()) {
                if (self.fireControlActive()) {
                    boolean paused = self.combat().fireControlSecondaryPaused();
                    String secStr = Component.translatable(paused
                            ? "hud.piranport.combat.secondary_off"
                            : "hud.piranport.combat.secondary_on").getString();
                    if (nextX + font.width(secStr) <= maxTagRight) {
                        g.drawString(font, secStr, nextX, HUD_Y + 26, paused ? TEXT_AMBER : TEXT_GREEN, false);
                    }
                } else if (self.combat().sentryEnabled()) {
                    String sentryStr = Component.translatable("hud.piranport.combat.sentry_badge").getString();
                    if (nextX + font.width(sentryStr) <= maxTagRight) {
                        g.drawString(font, sentryStr, nextX, HUD_Y + 26, TEXT_GREEN, false);
                    }
                }
            }
        } else if (remainingCd > 0L) {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            g.drawString(font, Component.translatable("hud.piranport.rigging.cooldown", sec), HUD_X + 5, HUD_Y + 26, TEXT_MUTED, false);
        }
        g.drawString(font, fuelStr, HUD_X + HUD_W - 5 - fuelW, HUD_Y + 26, lowFuel ? BORDER_LOW_FUEL : TEXT_WHITE, false);

        if (showDiveBar) {
            renderSubmarineDiveBar(g, font, self, HUD_Y + HUD_H - 1, now);
        }

        int alertY = HUD_Y + panelH + 3;
        if (self.fireControlActive()) {
            int combatPanelH = renderCombatPanel(g, mc, font, self, sensorSnap, alertY, now, localNow);
            alertY += combatPanelH + 3;
        }
        if (sensorSnap.selfAlertState() != DetectionAlertState.NONE) {
            renderDetectionAlertBadge(g, font, sensorSnap.selfAlertState(), HUD_X, alertY, now);
        }
        g.pose().popPose();

        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        // 变身态即按客户端配置渲染被动探测四角框标（声呐默认变身态显示、雷达默认仅射控态显示）。
        if (self.transformed() && mc.screen == null) {
            renderPassiveContactBrackets(g, mc, font, self, sensorSnap, partialTick);
        }

        // 射控态世界投影与准星括号保持严格贴合准星与世界实体，不跟随左上角 HUD 偏移。
        if (self.fireControlActive() && mc.screen == null) {
            renderWorldProjectedMarkers(g, mc, font, self, sensorSnap, partialTick, localNow);
            renderCrosshairBrackets(g, mc, font, self.combat(), partialTick);
        }
        if (mc.screen == null && self.transformed()
                && self.shipType().filter(t -> t == ShipType.SUBMARINE).isPresent()
                && self.isStealthBrokenAt(now)) {
            renderStealthBrokenBanner(g, mc, font, self.stealthBrokenEndTick() - now, now);
        }
        if (mc.screen == null && self.transformed() && ClientConfig.SHOW_MAWS_HUD_ALERT.get()
                && ClientRiggingCache.isMawsThreatFresh(localNow)) {
            var maws = self.mawsThreat();
            if (maws != null) {
                renderMawsAlertBannerAndArrow(g, mc, font, maws, now);
            }
        }
        if (mc.screen == null && ClientRiggingEvents.isTransformHoldActive() && self.hasCore()) {
            renderTransformHoldBar(g, mc, font, self.transformed(), ClientRiggingEvents.transformHoldProgress());
        }
    }

    // 长按 R 变身 / 解除变身蓄力进度条（准星下方居中，满格瞬间触发）。
    private static void renderTransformHoldBar(GuiGraphics g, Minecraft mc, Font font, boolean transformed, float progress) {
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2 + 24;
        String label = Component.translatable(transformed
                ? "hud.piranport.rigging.holding_detransform"
                : "hud.piranport.rigging.holding_transform").getString();
        int barW = Math.max(78, font.width(label) + 12);
        int bx = cx - barW / 2;
        g.fill(bx, cy, bx + barW, cy + 16, 0xd408182a);
        ManufacturingGuiStyle.outline(g, bx, cy, barW, 16, BORDER_FIRE_CONTROL);
        g.drawString(font, label, cx - font.width(label) / 2, cy + 2, TEXT_WHITE, false);
        int fillW = Math.round((barW - 4) * Math.clamp(progress, 0.0F, 1.0F));
        g.fill(bx + 2, cy + 12, bx + barW - 2, cy + 14, 0xff0a1e30);
        if (fillW > 0) {
            g.fill(bx + 2, cy + 12, bx + 2 + fillW, cy + 14, transformed ? TEXT_AMBER : TEXT_CYAN);
        }
    }

    // 来袭反舰导弹逼近告警条（顶部安全区）+ 贴边来袭方位红色箭头。
    private static void renderMawsAlertBannerAndArrow(GuiGraphics g, Minecraft mc, Font font,
                                                      com.lex0v0.piranport.rigging.PlayerRiggingData.MawsThreatSnapshot maws,
                                                      long now) {
        int guiW = mc.getWindow().getGuiScaledWidth();
        int guiH = mc.getWindow().getGuiScaledHeight();
        boolean pulse = ((now / 4L) % 2L == 0L);
        int alertColor = pulse ? 0xffff5048 : 0xffffa63b;
        String text = Component.translatable("hud.piranport.combat.maws_alert", maws.distanceMeters()).getString();
        int w = font.width(text) + 12;
        int bx = guiW / 2 - w / 2;
        int by = 16;
        g.fill(bx, by, bx + w, by + 13, 0xcc2c0a10);
        ManufacturingGuiStyle.outline(g, bx, by, w, 13, alertColor);
        g.drawString(font, text, bx + 6, by + 3, alertColor, true);

        CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(
                new Vec3(maws.x(), maws.y(), maws.z()), guiW, guiH);
        if (marker != null) {
            drawEdgeBearingArrow(g, font, marker.edgeX(), marker.edgeY(), marker.edgeAngleRad(),
                    maws.distanceMeters(), alertColor, false, guiW, guiH);
        }
    }

    private static void renderSubmarineDiveBar(GuiGraphics g, Font font, PlayerRiggingSummary.SelfSummary self, int y, long now) {
        int max = Math.max(20, self.maxDiveTicks());
        int cur = Math.clamp(self.diveTicksRemaining(), 0, max);
        float ratio = (float) cur / max;
        boolean lowDive = ratio < 0.20F;
        boolean blink = lowDive && ((now / 6L) % 2L == 0L);
        int sec = (int) Math.ceil(cur / 20.0);
        boolean stealthBroken = self.isStealthBrokenAt(now);
        String label = Component.translatable("hud.piranport.submarine.dive_seconds", sec).getString();
        int labelW = font.width(label);
        int barX = HUD_X + 5;
        int barW = Math.max(40, HUD_W - 14 - labelW);
        int barY = y + 2;
        g.fill(barX, barY, barX + barW, barY + 6, 0xff091622);
        int fillW = Math.round((barW - 2) * ratio);
        if (fillW > 0) {
            int fillColor = blink ? TEXT_AMBER : lowDive ? BORDER_LOW_FUEL : 0xff46d4e6;
            g.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + 5, fillColor);
        }
        ManufacturingGuiStyle.outline(g, barX, barY, barW, 6, blink ? TEXT_AMBER : BORDER_NORMAL);
        g.drawString(font, label, HUD_X + HUD_W - 5 - labelW, y + 1,
                stealthBroken ? TEXT_AMBER : (lowDive ? BORDER_LOW_FUEL : TEXT_CYAN), false);
    }

    // 潜艇水下开火破隐期间在屏幕中上方醒目提示「隐身失效」并附带剩余破隐进度条。
    private static void renderStealthBrokenBanner(GuiGraphics g, Minecraft mc, Font font, long remainingTicks, long now) {
        String text = Component.translatable("hud.piranport.submarine.stealth_broken").getString();
        int textW = font.width(text);
        int boxW = Math.max(64, textW + 16);
        int boxH = 16;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        int bx = cx - boxW / 2;
        int by = Math.max(36, cy - 42);
        boolean pulse = ((now / 5L) % 2L == 0L);
        int border = pulse ? 0xffff5c4d : TEXT_AMBER;
        g.fill(bx, by, bx + boxW, by + boxH, 0xcc260e12);
        ManufacturingGuiStyle.outline(g, bx, by, boxW, boxH, border);
        g.drawString(font, text, cx - textW / 2, by + 3, pulse ? 0xffff7a6e : TEXT_AMBER, true);
        float frac = Math.clamp((float) remainingTicks / (float) com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS, 0.0F, 1.0F);
        int barW = Math.round((boxW - 4) * frac);
        if (barW > 0) {
            g.fill(bx + 2, by + boxH - 3, bx + 2 + barW, by + boxH - 1, border);
        }
    }

    private static int renderCombatPanel(GuiGraphics g, Minecraft mc, Font font,
                                         PlayerRiggingSummary.SelfSummary self,
                                         RiggingSensorSnapshotPayload sensorSnap, int panelY, long now, long localNow) {
        var combat = self.combat();
        var appearance = ClientRiggingCache.appearance(mc.player.getId());
        WeaponCombatSpec selectedSpec = resolveSlotSpec(appearance, combat.selectedSlot());
        boolean depthChannel = selectedSpec != null && selectedSpec.isDepthCharge();
        boolean torpedoChannel = selectedSpec != null && selectedSpec.isTorpedo();
        boolean antiShipMissileChannel = selectedSpec != null && selectedSpec.isAntiShipMissile();
        boolean antiAirMissileChannel = selectedSpec != null && selectedSpec.isAntiAirMissile();
        boolean aircraftChannel = selectedSpec != null && selectedSpec.isAircraft();

        Entity lockedEntity = combat.lockedEntityId() >= 0 && mc.level != null
                ? mc.level.getEntity(combat.lockedEntityId()) : null;
        RiggingSensorSnapshotPayload.BvrLockSnapshot bvrLock = resolveActiveBvrLock(combat, sensorSnap, localNow);
        boolean hasLockDisplay = lockedEntity != null || bvrLock != null;
        int slotExtraH = 18;
        int panelH = (hasLockDisplay ? 55 : 37) + slotExtraH;

        g.fill(HUD_X, panelY, HUD_X + HUD_W, panelY + panelH, BG_FILL);
        ManufacturingGuiStyle.outline(g, HUD_X, panelY, HUD_W, panelH, BORDER_FIRE_CONTROL);

        // 第 1 行：带 Tab 战术轮盘键位提示的发射模式 + 弹种/鱼雷/深弹/导弹余量与警戒开关 + 本轮就绪通道数。
        String wheelKey = shortKeyName(ModClientEvents.TACTICAL_WHEEL_KEY);
        String modeStr;
        String ammoLabel;
        if (aircraftChannel && ClientConfig.SHOW_AIRCRAFT_STATUS_HUD.get()) {
            int sel = combat.selectedSlot();
            boolean airborne = combat.isAircraftSlotLocked(sel);
            var flightState = combat.aircraftFlightState(sel);
            if (selectedSpec.category() == com.lex0v0.piranport.domain.equipment.EquipmentCategory.FIGHTER) {
                modeStr = "[" + wheelKey + "]" + Component.translatable(combat.aircraftTacticalMode(sel).translationKey()).getString();
            } else {
                modeStr = Component.translatable(flightState.translationKey()).getString();
            }
            if (airborne) {
                int fuelCap = com.lex0v0.piranport.domain.equipment.EquipmentDefinitions.find(selectedSpec.equipmentId())
                        .map(com.lex0v0.piranport.domain.equipment.EquipmentDefinition::fuelCapacity)
                        .filter(c -> c > 0)
                        .orElse(com.lex0v0.piranport.domain.combat.AircraftCombatSpec.FUEL_CAPACITY_MB);
                int fuelPct = Math.clamp(Math.round(combat.aircraftLiveFuelMb(sel) * 100.0F / fuelCap), 0, 100);
                ammoLabel = Component.translatable(flightState.translationKey()).getString() + fuelPct + "%";
            } else {
                ammoLabel = selectedSpec.category() == com.lex0v0.piranport.domain.equipment.EquipmentCategory.RECONNAISSANCE_AIRCRAFT
                        ? Component.translatable("hud.piranport.aircraft.recon_ready").getString()
                        : Component.translatable("hud.piranport.aircraft.ammo").getString();
            }
        } else if (antiAirMissileChannel) {
            modeStr = "[" + wheelKey + "]" + Component.translatable(combat.missileAutoGuardEnabled()
                    ? "hud.piranport.combat.mk10_guard_on"
                    : "hud.piranport.combat.mk10_guard_off").getString();
            ammoLabel = Component.translatable("hud.piranport.combat.ammo.anti_aircraft_missile").getString();
        } else if (antiShipMissileChannel) {
            modeStr = "[" + wheelKey + "]" + Component.translatable(combat.missileFireMode().translationKey()).getString();
            ammoLabel = Component.translatable("hud.piranport.combat.ammo.anti_ship_missile").getString();
        } else {
            modeStr = "[" + wheelKey + "]" + Component.translatable(combat.fireMode().translationKey()).getString();
            ammoLabel = depthChannel
                    ? Component.translatable("hud.piranport.combat.shell.dc").getString()
                    : (torpedoChannel
                    ? Component.translatable(combat.selectedTorpedo().translationKey()).getString()
                    : Component.translatable(combat.selectedShell().translationKey()).getString());
        }
        String readyStr = combat.readySalvoCount() + "/" + combat.totalChannelCount();
        int readyW = font.width(readyStr);
        String leftLine = modeStr + " " + ammoLabel + " " + combat.selectedAmmoCount();
        int maxLeftW = Math.max(40, HUD_W - 14 - readyW);
        if (font.width(leftLine) > maxLeftW) {
            leftLine = font.plainSubstrByWidth(leftLine, Math.max(0, maxLeftW - font.width("…"))) + "…";
        }
        int ammoColor = combat.selectedAmmoCount() > 0 ? TEXT_WHITE : BORDER_LOW_FUEL;
        g.drawString(font, leftLine, HUD_X + 5, panelY + 4, ammoColor, false);

        int readyColor = combat.readySalvoCount() > 0 ? TEXT_GREEN : TEXT_MUTED;
        g.drawString(font, readyStr, HUD_X + HUD_W - 5 - readyW, panelY + 4, readyColor, false);

        // 第 2 行：最多 6 格带高清武器图标与装填/余油条的武器槽（选中槽亮金框，齐射参与槽青蓝框）。
        int visibleSlots = self.shipSize().map(s -> s.weapons()).orElse(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
        int slotGap = 3;
        int innerW = HUD_W - 10;
        int slotW = Math.max(20, (innerW - slotGap * (visibleSlots - 1)) / visibleSlots);
        int slotTop = panelY + 15;
        int slotH = 24;
        int barY = slotTop + slotH - 5;
        boolean salvoHighlight = selectedSpec != null && !antiAirMissileChannel
                && (antiShipMissileChannel ? combat.missileFireMode() == FireMode.SALVO : combat.fireMode() == FireMode.SALVO);
        for (int i = 0; i < visibleSlots; i++) {
            int sx = HUD_X + 5 + i * (slotW + slotGap);
            WeaponCombatSpec spec = resolveSlotSpec(appearance, i);
            ItemStack iconStack = resolveWeaponIcon(appearance, i);
            boolean selected = i == combat.selectedSlot();
            boolean inSalvoChannel = salvoHighlight && spec != null && spec.combatChannel() == selectedSpec.combatChannel();
            boolean blocked = spec != null && combat.isSlotBlocked(i);
            boolean airborneAircraft = spec != null && spec.isAircraft() && combat.isAircraftSlotLocked(i);
            boolean noAmmo = spec != null && !airborneAircraft && !mc.player.getAbilities().instabuild && combat.isSlotNoAmmo(i);
            // 齐射模式下所有能参与本次齐射的同通道可用武器槽均进入高亮选中态，方便一眼确认全齐射编组。
            boolean salvoSelected = inSalvoChannel && !blocked && !noAmmo && !airborneAircraft;
            boolean highlighted = selected || salvoSelected;
            int slotBg = blocked ? SLOT_BLOCKED_BG : (highlighted ? 0xd0183a58 : 0xb8091622);
            g.fill(sx, slotTop, sx + slotW, slotTop + slotH, slotBg);

            // 居中渲染 16x16 原生装备图标，直观识别每个武器槽装备型号。
            if (!iconStack.isEmpty()) {
                int iconX = sx + (slotW - 16) / 2;
                int iconY = slotTop + 2;
                try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                    g.renderItem(iconStack, iconX, iconY);
                }
                if (noAmmo) {
                    g.fill(sx + 1, slotTop + 1, sx + slotW - 1, barY, 0x70000000);
                }
            }
            // 左上角槽号微标
            g.drawString(font, String.valueOf(i + 1), sx + 2, slotTop + 1,
                    highlighted ? TEXT_GOLD : (spec != null ? TEXT_WHITE : TEXT_MUTED), true);

            // 底部 4px 装填 / 在空余油进度条
            g.fill(sx + 1, barY, sx + slotW - 1, barY + 4, 0xff06101a);
            if (airborneAircraft) {
                int fuelCap = com.lex0v0.piranport.domain.equipment.EquipmentDefinitions.find(spec.equipmentId())
                        .map(com.lex0v0.piranport.domain.equipment.EquipmentDefinition::fuelCapacity)
                        .filter(c -> c > 0)
                        .orElse(com.lex0v0.piranport.domain.combat.AircraftCombatSpec.FUEL_CAPACITY_MB);
                float fuelRatio = Math.clamp(combat.aircraftLiveFuelMb(i) / (float) fuelCap, 0.0F, 1.0F);
                int fillW = Math.max(1, Math.round((slotW - 2) * fuelRatio));
                var st = combat.aircraftFlightState(i);
                int airColor = st == com.lex0v0.piranport.domain.combat.AircraftFlightState.RTB
                        ? TEXT_AMBER
                        : (st == com.lex0v0.piranport.domain.combat.AircraftFlightState.REGROUP ? TEXT_GOLD : 0xff6bffb8);
                g.fill(sx + 1, barY + 1, sx + 1 + fillW, barY + 3, airColor);
            } else if (spec != null && !noAmmo) {
                long end = combat.reloadEndTick(i);
                int totalReload = combat.reloadDurationTicks(i) > 0 ? combat.reloadDurationTicks(i) : Math.max(1, spec.reloadTicks());
                float ratio = end <= now ? 1.0F : 1.0F - Math.clamp((float) (end - now) / totalReload, 0.0F, 1.0F);
                int fillW = Math.round((slotW - 2) * ratio);
                int readyColorSlot = spec.isAircraft() ? 0xff7ce3ff
                        : (spec.isAntiShipMissile() ? 0xffff8f40
                        : (spec.isAntiAirMissile() ? 0xff62b6ff
                        : (spec.isDepthCharge() ? 0xff49c6e4 : (spec.isTorpedo() ? 0xff46e0b8 : TEXT_CYAN))));
                int fillColor = blocked
                        ? SLOT_BLOCKED_FILL
                        : (end <= now ? readyColorSlot : TEXT_GOLD);
                if (fillW > 0) {
                    g.fill(sx + 1, barY + 1, sx + 1 + fillW, barY + 3, fillColor);
                }
            }
            int frameColor = highlighted ? TEXT_GOLD : blocked ? BORDER_LOW_FUEL : noAmmo ? TEXT_MUTED : inSalvoChannel ? BORDER_CHANNEL : BORDER_NORMAL;
            ManufacturingGuiStyle.outline(g, sx, slotTop, slotW, slotH, frameColor);
            if (selected && salvoHighlight) {
                // 主焦点槽顶部增加 1px 亮青焦标，与同齐射编组金框区分焦点。
                g.fill(sx + 1, slotTop + 1, sx + slotW - 1, slotTop + 2, TEXT_CYAN);
            }
        }

        // 第 3–4 行（存在锁定目标或有效 BVR 快照时）：目标名/距离 + 收敛条 + 预估命中档位/遮挡/偏离视界提示。
        int hintY = panelY + 25 + slotExtraH;
        if (hasLockDisplay) {
            LockStatus lockStatus = lockedEntity != null ? combat.lockStatus() : bvrLock.status();
            boolean occluded = lockStatus == LockStatus.OCCLUDED
                    || ClientRiggingCache.isLockedEntityOccluded(combat.lockedEntityId());
            if (occluded) {
                lockStatus = LockStatus.OCCLUDED;
            }
            double dist = occluded ? 0.0 : (lockedEntity != null
                    ? mc.player.getEyePosition().distanceTo(lockedEntity.getBoundingBox().getCenter())
                    : bvrLock.distanceMeters());
            boolean flagshipLocked = (lockedEntity instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity ship
                    && ship.isFlagship())
                    || (lockedEntity == null && bvrLock != null && bvrLock.flagship());
            String baseTargetName;
            if (lockedEntity != null) {
                baseTargetName = lockedEntity.getDisplayName().getString();
            } else if (bvrLock != null && !bvrLock.displayNameKey().isBlank()) {
                baseTargetName = Component.translatable(bvrLock.displayNameKey()).getString();
            } else {
                baseTargetName = Component.translatable("hud.piranport.combat.bvr_target").getString();
            }
            String targetName = flagshipLocked
                    ? ("★ " + baseTargetName + " [" + Component.translatable("hud.piranport.abyssal.flagship").getString() + "]")
                    : baseTargetName;
            // OCCLUDED 期间绝不刷新墙后实时距离，改显占位符 —。
            String distStr = occluded ? "—" : (Math.round(dist) + "m");
            int distW = font.width(distStr);
            int maxTargetW = Math.max(24, HUD_W - 14 - distW);
            String clipped = font.width(targetName) <= maxTargetW ? targetName
                    : font.plainSubstrByWidth(targetName, Math.max(0, maxTargetW - font.width("…"))) + "…";
            int targetColor = lockStatus == LockStatus.TRACKING ? (lockedEntity != null ? TEXT_GOLD : BVR_ARROW_COLOR)
                    : lockStatus == LockStatus.OFF_ANGLE ? TEXT_OFF_ANGLE : BORDER_LOW_FUEL;
            g.drawString(font, clipped, HUD_X + 5, panelY + 25 + slotExtraH, targetColor, false);
            g.drawString(font, distStr, HUD_X + HUD_W - 5 - distW, panelY + 25 + slotExtraH, TEXT_WHITE, false);

            WeaponCombatSpec refSpec = selectedSpec != null && (selectedSpec.isMainGun() || selectedSpec.isMissile())
                    ? selectedSpec : firstMainGun(appearance);
            LockSensorProfile hudSensor = new LockSensorProfile(
                    LockSensorProfile.OPTICAL_MAX_LOCK_RANGE, combat.sensorConvergeMultiplier(), false);
            float progress = refSpec != null
                    ? refSpec.lockProgress(combat.accumulatedLockTicks(), hudSensor)
                    : 1.0F;
            int convW = HUD_W - 56;
            int convY = panelY + 36 + slotExtraH;
            g.fill(HUD_X + 5, convY, HUD_X + 5 + convW, convY + 4, 0xff091622);
            int filled = Math.round((convW - 2) * progress);
            if (filled > 0) {
                int barColor = lockStatus == LockStatus.OCCLUDED ? BORDER_LOW_FUEL
                        : lockStatus == LockStatus.OFF_ANGLE ? TEXT_OFF_ANGLE
                        : (progress >= 0.99F ? TEXT_GREEN : TEXT_GOLD);
                g.fill(HUD_X + 6, convY + 1, HUD_X + 6 + filled, convY + 3, barColor);
            }
            ManufacturingGuiStyle.outline(g, HUD_X + 5, convY, convW, 4, BORDER_NORMAL);

            Component statusText;
            int statusColor;
            if (lockStatus == LockStatus.OCCLUDED) {
                statusText = Component.translatable("hud.piranport.combat.lock_occluded");
                statusColor = BORDER_LOW_FUEL;
            } else if (lockStatus == LockStatus.OFF_ANGLE) {
                statusText = Component.translatable("hud.piranport.combat.lock_off_angle");
                statusColor = TEXT_OFF_ANGLE;
            } else if (refSpec != null && !refSpec.isMissile()) {
                float sigma = refSpec.effectiveSigmaDeg(combat.accumulatedLockTicks(), hudSensor, 1.0F);
                var tier = BallisticFcsSolver.estimateHitTier(dist, sigma, refSpec.heSplashRadius(), combat.selectedShell() == ShellType.HE);
                statusText = Component.translatable(tier.translationKey());
                statusColor = tier == BallisticFcsSolver.HitTier.HIGH ? TEXT_GREEN
                        : tier == BallisticFcsSolver.HitTier.MEDIUM ? TEXT_GOLD : BORDER_LOW_FUEL;
            } else {
                statusText = Component.translatable("hud.piranport.combat.locked");
                statusColor = progress >= 0.99F ? TEXT_GREEN : TEXT_GOLD;
            }
            String sStr = statusText.getString();
            g.drawString(font, sStr, HUD_X + HUD_W - 5 - font.width(sStr), panelY + 34 + slotExtraH, statusColor, false);
            hintY = panelY + 44 + slotExtraH;
        }

        // 底行动态快捷键提示（锁定、右键瞄准放大与退射控键，明确提示射控态右键已转瞄准）。
        String lockKey = shortKeyName(ModClientEvents.LOCK_TARGET_KEY);
        String zoomKey = shortKeyName(mc.options.keyUse);
        String fcKey = shortKeyName(ModClientEvents.TOGGLE_FIRE_CONTROL_KEY);
        String hintLine = Component.translatable("hud.piranport.combat.hint.bar_zoom", lockKey, zoomKey, fcKey).getString();
        int maxHintW = HUD_W - 10;
        if (font.width(hintLine) > maxHintW) {
            hintLine = font.plainSubstrByWidth(hintLine, Math.max(0, maxHintW - font.width("…"))) + "…";
        }
        g.drawString(font, hintLine, HUD_X + 5, hintY, TEXT_MUTED, false);
        return panelH;
    }

    private static void renderCrosshairBrackets(GuiGraphics g, Minecraft mc, Font font,
                                                PlayerRiggingSummary.CombatSnapshot combat, float partialTick) {
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        boolean locked = combat.lockedEntityId() >= 0;
        int r = locked ? 11 : 9;
        int len = 3;
        int c;
        if (!locked) {
            c = 0xdce4b949;
        } else if (combat.lockStatus() == LockStatus.OCCLUDED) {
            c = 0xeed9534f;
        } else if (combat.lockStatus() == LockStatus.OFF_ANGLE) {
            c = 0xeec87dff;
        } else {
            c = 0xee7be08a;
        }
        // 四角射控外框（固定屏幕像素，绝不随 FOV 缩放抖动）。
        g.fill(cx - r, cy - r, cx - r + len, cy - r + 1, c);
        g.fill(cx - r, cy - r, cx - r + 1, cy - r + len, c);
        g.fill(cx + r - len + 1, cy - r, cx + r + 1, cy - r + 1, c);
        g.fill(cx + r, cy - r, cx + r + 1, cy - r + len, c);
        g.fill(cx - r, cy + r, cx - r + len, cy + r + 1, c);
        g.fill(cx - r, cy + r - len + 1, cx - r + 1, cy + r + 1, c);
        g.fill(cx + r - len + 1, cy + r, cx + r + 1, cy + r + 1, c);
        g.fill(cx + r, cy + r - len + 1, cx + r + 1, cy + r + 1, c);

        // 射控右键放大中：在准星下方独立显示实时倍率与客户端本地光学测距（按客户端 tick 缓存，绝不泄漏服务端 BVR 距离）。
        if (RiggingZoomController.isZooming()) {
            String zoomStr = String.format(Locale.ROOT, "%.1fx", RiggingZoomController.currentMultiplier());
            int optDist = cachedClientOpticalRangeMeters(mc, partialTick);
            String optStr = optDist >= 0
                    ? Component.translatable("hud.piranport.combat.optical_range", optDist).getString()
                    : Component.translatable("hud.piranport.combat.optical_range_none").getString();
            String line = zoomStr + "  " + optStr;
            int lineW = font.width(line);
            int lx = cx - lineW / 2;
            int ly = cy + r + 5;
            g.fill(lx - 3, ly - 1, lx + lineW + 3, ly + 9, 0x990b1b29);
            g.drawString(font, line, lx, ly, TEXT_CYAN, false);
        }
    }

    // 3D->HUD 空间投影标尺：锁定目标菱形框/出屏与 BVR 贴边方位箭头 + 移动提前点 + 深弹落水预测环。
    private static void renderWorldProjectedMarkers(GuiGraphics g, Minecraft mc, Font font,
                                                    PlayerRiggingSummary.SelfSummary self,
                                                    RiggingSensorSnapshotPayload sensorSnap,
                                                    float partialTick, long localNow) {
        int guiW = mc.getWindow().getGuiScaledWidth();
        int guiH = mc.getWindow().getGuiScaledHeight();
        var combat = self.combat();
        var appearance = ClientRiggingCache.appearance(mc.player.getId());
        WeaponCombatSpec selectedSpec = resolveSlotSpec(appearance, combat.selectedSlot());

        // 1. 锁定目标 3D 菱形框（屏内）、贴边方位箭头（出屏或未跟踪 BVR）与正前方未跟踪文字提示。
        // OCCLUDED 期间（含传感器 BVR 立即清除通道信号）彻底停止绘制随实体移动的空间菱形、箭头与实时距离。
        boolean lockedOccluded = combat.lockStatus() == LockStatus.OCCLUDED
                || ClientRiggingCache.isLockedEntityOccluded(combat.lockedEntityId());
        Entity locked = combat.lockedEntityId() >= 0 && mc.level != null
                ? mc.level.getEntity(combat.lockedEntityId()) : null;
        if (locked != null && locked.isAlive() && !lockedOccluded) {
            Vec3 center = locked.getPosition(partialTick).add(0.0, locked.getBbHeight() * 0.5, 0.0);
            CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(center, guiW, guiH);
            if (marker != null) {
                WeaponCombatSpec refSpec = selectedSpec != null && selectedSpec.isMainGun()
                        ? selectedSpec : firstMainGun(appearance);
                LockSensorProfile hudSensor = new LockSensorProfile(
                        LockSensorProfile.OPTICAL_MAX_LOCK_RANGE, combat.sensorConvergeMultiplier(), false);
                float progress = refSpec != null
                        ? refSpec.lockProgress(combat.accumulatedLockTicks(), hudSensor)
                        : 1.0F;
                LockStatus status = combat.lockStatus();
                int diamondColor = status == LockStatus.OFF_ANGLE ? 0xeec87dff
                        : (progress >= 0.99F ? 0xee7be08a : 0xeef2cf4e);
                int distMeters = (int) Math.round(mc.player.getEyePosition(partialTick).distanceTo(center));
                if (marker.inScreen()) {
                    int ix = Math.round(marker.screenX());
                    int iy = Math.round(marker.screenY());
                    drawDiamond(g, ix, iy, 8, diamondColor, status == LockStatus.OFF_ANGLE);
                    String distStr = distMeters + "m";
                    g.drawString(font, distStr, ix - font.width(distStr) / 2, iy + 11, diamondColor, true);

                    // 仅在主炮通道绘制低伸炮弹提前量点（选中鱼雷槽时严禁误显示主炮初速/重力提前点）。
                    if (status == LockStatus.TRACKING && selectedSpec != null && selectedSpec.isMainGun()) {
                        Vec3 obsVel = new Vec3(locked.getX() - locked.xo, locked.getY() - locked.yo, locked.getZ() - locked.zo);
                        if (obsVel.horizontalDistanceSqr() > 0.0016) {
                            var solved = BallisticFcsSolver.solveLowArcLead(
                                    mc.player.getEyePosition(partialTick), center, obsVel,
                                    selectedSpec.muzzleSpeed(), selectedSpec.gravity());
                            if (solved.solvable() && solved.aimPoint().distanceToSqr(center) > 0.25) {
                                CombatHudProjection.ScreenPos lead = CombatHudProjection.project(solved.aimPoint(), guiW, guiH);
                                if (lead != null) {
                                    int lx = Math.round(lead.x());
                                    int ly = Math.round(lead.y());
                                    g.fill(lx - 2, ly, lx + 3, ly + 1, 0xdd78d8ff);
                                    g.fill(lx, ly - 2, lx + 1, ly + 3, 0xdd78d8ff);
                                }
                            }
                        }
                    }
                } else {
                    drawEdgeBearingArrow(g, font, marker.edgeX(), marker.edgeY(), marker.edgeAngleRad(),
                            distMeters, diamondColor, false, guiW, guiH);
                }
            }
        } else if (locked == null) {
            RiggingSensorSnapshotPayload.BvrLockSnapshot bvr = resolveActiveBvrLock(combat, sensorSnap, localNow);
            if (bvr != null) {
                Vec3 bvrPos = new Vec3(bvr.x(), bvr.y(), bvr.z());
                CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(bvrPos, guiW, guiH);
                if (marker != null) {
                    int color = bvr.status() == LockStatus.OFF_ANGLE ? 0xeec87dff : BVR_ARROW_COLOR;
                    if (marker.inFront() && marker.inScreen()) {
                        // 客户端未跟踪但目标恰在正前方：顶部安全区显示独立文字提示，绝不画假 3D 菱形。
                        String ahead = Component.translatable("hud.piranport.combat.bvr_ahead", bvr.distanceMeters()).getString();
                        int w = font.width(ahead);
                        int bx = guiW / 2 - w / 2;
                        int by = 38;
                        g.fill(bx - 5, by - 2, bx + w + 5, by + 10, 0xbb0d2233);
                        ManufacturingGuiStyle.outline(g, bx - 5, by - 2, w + 10, 12, color);
                        g.drawString(font, ahead, bx, by, color, false);
                    } else {
                        drawEdgeBearingArrow(g, font, marker.edgeX(), marker.edgeY(), marker.edgeAngleRad(),
                                bvr.distanceMeters(), color, true, guiW, guiH);
                    }
                }
            }
        }

        // 2. 深水炸弹落水/触地预测环（与服务端投射倾角与步进重力完全同源，按客户端 tick 缓存射线避免高刷屏每帧 60 次 clip）。
        if (selectedSpec != null && selectedSpec.isDepthCharge()) {
            long worldTick = mc.level != null ? mc.level.getGameTime() : Long.MIN_VALUE;
            if (worldTick != cachedDepthChargeTick || combat.selectedSlot() != cachedDepthChargeSlot) {
                ShipDefinition ship = self.shipId().map(ShipDefinitions::byId).orElse(null);
                MuzzleResolver.MuzzlePose pose = MuzzleResolver.resolve(mc.player, ship, combat.selectedSlot(), partialTick);
                Vec3 look = mc.player.getViewVector(partialTick);
                Vec3 dir = new Vec3(look.x, Math.clamp(look.y + 0.18, -0.5, 0.85), look.z).normalize();
                Vec3 simPos = pose.worldPos();
                Vec3 simVel = dir.scale(selectedSpec.muzzleSpeed());
                Vec3 impactPos = null;
                boolean waterImpact = false;
                for (int step = 0; step < DEPTH_CHARGE_PREDICT_STEPS; step++) {
                    Vec3 nextPos = simPos.add(simVel);
                    var hit = mc.level.clip(new ClipContext(simPos, nextPos,
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, mc.player));
                    if (hit.getType() != HitResult.Type.MISS) {
                        impactPos = hit.getLocation();
                        waterImpact = mc.level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER);
                        break;
                    }
                    simPos = nextPos;
                    simVel = new Vec3(simVel.x, simVel.y - selectedSpec.gravity(), simVel.z);
                }
                cachedDepthChargeTick = worldTick;
                cachedDepthChargeSlot = combat.selectedSlot();
                cachedDepthChargeImpact = impactPos;
                cachedDepthChargeWater = waterImpact;
            }
            if (cachedDepthChargeImpact != null) {
                CombatHudProjection.ScreenPos screen = CombatHudProjection.project(cachedDepthChargeImpact, guiW, guiH);
                if (screen != null) {
                    int sx = Math.round(screen.x());
                    int sy = Math.round(screen.y());
                    int ringColor = cachedDepthChargeWater ? 0xee49c6e4 : 0xddf0a030;
                    drawOctagonRing(g, sx, sy, 7, ringColor);
                    g.fill(sx - 1, sy, sx + 2, sy + 1, ringColor);
                    g.fill(sx, sy - 1, sx + 1, sy + 2, ringColor);
                    String rangeStr = Math.round(mc.player.position().distanceTo(cachedDepthChargeImpact)) + "m";
                    g.drawString(font, rangeStr, sx - font.width(rangeStr) / 2, sy + 10, ringColor, true);
                }
            }
        }

        // 3. 选中 MK-10 防空导弹槽时，对服务端裁定的 72 格内高威胁空中/来袭导弹绘制高亮防空锁框。
        if (ClientConfig.SHOW_MK10_THREAT_HIGHLIGHT.get() && mc.level != null
                && selectedSpec != null && selectedSpec.isAntiAirMissile()
                && combat.mk10ThreatEntityId() >= 0 && combat.mk10ThreatEntityId() != combat.lockedEntityId()) {
            Entity threat = mc.level.getEntity(combat.mk10ThreatEntityId());
            if (threat != null && threat.isAlive()) {
                Vec3 center = threat.getPosition(partialTick).add(0.0, threat.getBbHeight() * 0.5, 0.0);
                CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(center, guiW, guiH);
                if (marker != null && marker.inScreen()) {
                    int tx = Math.round(marker.screenX());
                    int ty = Math.round(marker.screenY());
                    int distMeters = (int) Math.round(mc.player.getEyePosition(partialTick).distanceTo(center));
                    int color = 0xee40d5ff;
                    drawRectCornerBrackets(g, tx, ty, 10, 10, 4, color);
                    String tag = Component.translatable("hud.piranport.combat.mk10_threat", distMeters).getString();
                    g.drawString(font, tag, tx - font.width(tag) / 2, ty + 13, color, true);
                }
            }
        }
    }

    // 被动探测四角括号框标（仅对客户端已跟踪且在屏内的有效接触绘制，绝不使用原版全局 Glowing）。
    private static void renderPassiveContactBrackets(GuiGraphics g, Minecraft mc, Font font,
                                                     PlayerRiggingSummary.SelfSummary self,
                                                     RiggingSensorSnapshotPayload sensorSnap, float partialTick) {
        if (sensorSnap.contacts().isEmpty() || mc.level == null) return;
        boolean showSonar = ClientConfig.SHOW_SONAR_UNDERWATER_CONTACTS.get()
                && (!ClientConfig.SONAR_CONTACTS_REQUIRE_FIRE_CONTROL.get() || self.fireControlActive());
        boolean showRadar = ClientConfig.SHOW_RADAR_SURFACE_CONTACTS.get()
                && (!ClientConfig.RADAR_CONTACTS_REQUIRE_FIRE_CONTROL.get() || self.fireControlActive());
        if (!showSonar && !showRadar) return;

        int lockedId = self.fireControlActive() ? self.combat().lockedEntityId() : -1;
        int guiW = mc.getWindow().getGuiScaledWidth();
        int guiH = mc.getWindow().getGuiScaledHeight();

        for (var contact : sensorSnap.contacts()) {
            if (contact.entityId() == lockedId) continue;
            boolean sonar = contact.medium() == SensorMedium.SONAR_UNDERWATER;
            if (sonar && !showSonar) continue;
            if (!sonar && !showRadar) continue;
            com.lex0v0.piranport.domain.npc.FactionDisposition disp = contact.disposition();
            if (disp == com.lex0v0.piranport.domain.npc.FactionDisposition.NEUTRAL
                    && !ClientConfig.SHOW_NEUTRAL_CONTACTS.get()) continue;
            if (disp == com.lex0v0.piranport.domain.npc.FactionDisposition.FRIENDLY
                    && !ClientConfig.SHOW_FRIENDLY_CONTACTS.get()) continue;
            if (disp == com.lex0v0.piranport.domain.npc.FactionDisposition.PASSIVE
                    && !ClientConfig.SHOW_PASSIVE_WILDLIFE_CONTACTS.get()) continue;

            Entity entity = mc.level.getEntity(contact.entityId());
            if (entity == null || !entity.isAlive()) continue;
            // 严格使用服务端上次 LOS 验证通过时的坐标与距离，绝不读取本地实时位置泄漏墙后移动。
            Vec3 verifiedCenter = new Vec3(contact.x(), contact.y(), contact.z());
            CombatHudProjection.ScreenPos pos = CombatHudProjection.project(verifiedCenter, guiW, guiH);
            if (pos == null) continue;

            int ix = Math.round(pos.x());
            int iy = Math.round(pos.y());
            // 按目标包围盒在验证点处的投影尺寸动态定框半径（带最小/最大像素边距），区分近大远小目标。
            float halfH = Math.max(0.45F, entity.getBbHeight() * 0.5F);
            float halfW = Math.max(0.35F, entity.getBbWidth() * 0.5F);
            int halfBoxH = 8;
            int halfBoxW = 8;
            CombatHudProjection.ScreenPos topPos = CombatHudProjection.project(verifiedCenter.add(0.0, halfH, 0.0), guiW, guiH);
            CombatHudProjection.ScreenPos botPos = CombatHudProjection.project(verifiedCenter.add(0.0, -halfH, 0.0), guiW, guiH);
            if (topPos != null && botPos != null) {
                halfBoxH = Math.clamp(Math.round(Math.abs(botPos.y() - topPos.y()) * 0.55F), 7, 26);
                halfBoxW = Math.clamp(Math.round(halfBoxH * (halfW / halfH)), 6, 24);
            }
            int color = switch (disp) {
                case HOSTILE -> {
                    if (sonar) yield SONAR_BRACKET_COLOR;
                    com.lex0v0.piranport.domain.abyssal.AbyssalTier tier =
                            com.lex0v0.piranport.domain.abyssal.AbyssalTier.fromByte(contact.abyssalTier());
                    yield tier != null ? tier.radarBracketColor() : RADAR_BRACKET_COLOR;
                }
                case NEUTRAL -> 0xE0F2C14E;
                case FRIENDLY -> 0xCC4FE0B6;
                case PASSIVE -> 0xAA98AABB;
            };
            drawRectCornerBrackets(g, ix, iy, halfBoxW, halfBoxH, 3, color);
            if (contact.flagship()) {
                String star = "★";
                g.drawString(font, star, ix - font.width(star) / 2, iy - halfBoxH - 9, TEXT_GOLD, true);
            }
            String distStr = contact.distanceMeters() + "m";
            g.drawString(font, distStr, ix - font.width(distStr) / 2, iy + halfBoxH + 3, color, true);
        }
    }

    // 自身被敌方传感器探测/锁定时的轻量告警徽标（不附探测者坐标）。
    private static void renderDetectionAlertBadge(GuiGraphics g, Font font, DetectionAlertState state,
                                                  int x, int y, long now) {
        boolean locked = state == DetectionAlertState.LOCKED;
        boolean pulse = locked && ((now / 6L) % 2L == 0L);
        int border = locked ? (pulse ? 0xffff4b4b : BORDER_LOW_FUEL) : TEXT_AMBER;
        int textCol = locked ? 0xffff7070 : TEXT_AMBER;
        String text = Component.translatable(locked
                ? "hud.piranport.sensor.alert_locked"
                : "hud.piranport.sensor.alert_detected").getString();
        int w = font.width(text) + 10;
        g.fill(x, y, x + w, y + 13, BG_FILL);
        ManufacturingGuiStyle.outline(g, x, y, w, 13, border);
        g.drawString(font, text, x + 5, y + 3, textCol, false);
    }

    private static RiggingSensorSnapshotPayload.BvrLockSnapshot resolveActiveBvrLock(
            PlayerRiggingSummary.CombatSnapshot combat,
            RiggingSensorSnapshotPayload sensorSnap,
            long localNow) {
        if (combat.lockedEntityId() < 0 || combat.lockStatus() == LockStatus.OCCLUDED) return null;
        if (!ClientRiggingCache.isBvrLockFresh(localNow)) return null;
        var bvr = sensorSnap.bvrLock();
        if (bvr == null || bvr.status() == LockStatus.OCCLUDED) return null;
        if (bvr.entityId() != combat.lockedEntityId()) return null;
        return bvr;
    }

    private static int cachedClientOpticalRangeMeters(Minecraft mc, float partialTick) {
        if (mc.player == null || mc.level == null) return -1;
        long worldTick = mc.level.getGameTime();
        if (worldTick != cachedOpticalRangeTick) {
            cachedOpticalRangeTick = worldTick;
            cachedOpticalRangeMeters = computeClientOpticalRangeMeters(mc, partialTick);
        }
        return cachedOpticalRangeMeters;
    }

    // 客户端本地光学测距：在客户端首个未加载区块边界截断射线，实体取真实包围盒交点（非实体原点），绝不泄漏服务端超视距信息。
    private static int computeClientOpticalRangeMeters(Minecraft mc, float partialTick) {
        if (mc.player == null || mc.level == null) return -1;
        Vec3 eye = mc.player.getEyePosition(partialTick);
        Vec3 look = mc.player.getViewVector(partialTick);
        Vec3 rawEnd = eye.add(look.scale(OPTICAL_RANGEFINDER_MAX_RANGE));
        var chunkSource = mc.level.getChunkSource();
        double loadedFraction = ZoomBallisticsMath.maxLoadedSegmentFraction(
                eye.x, eye.z, rawEnd.x, rawEnd.z,
                (cx, cz) -> chunkSource.getChunkNow(cx, cz) != null);
        if (loadedFraction <= 1.0E-4) return -1;
        Vec3 end = eye.lerp(rawEnd, loadedFraction);

        HitResult blockHit = mc.level.clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        Vec3 searchEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        double bestDistSqr = blockHit.getType() == HitResult.Type.MISS
                ? Double.POSITIVE_INFINITY : eye.distanceToSqr(searchEnd);
        boolean foundHit = blockHit.getType() != HitResult.Type.MISS;

        AABB sweep = new AABB(eye, searchEnd).inflate(1.0);
        for (Entity candidate : mc.level.getEntities(mc.player, sweep,
                e -> e instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && !living.isInvisibleTo(mc.player))) {
            var hitOpt = candidate.getBoundingBox().inflate(candidate.getPickRadius()).clip(eye, searchEnd);
            if (hitOpt.isPresent()) {
                double d2 = eye.distanceToSqr(hitOpt.get());
                if (d2 < bestDistSqr) {
                    bestDistSqr = d2;
                    foundHit = true;
                }
            }
        }
        return foundHit && Double.isFinite(bestDistSqr) ? (int) Math.round(Math.sqrt(bestDistSqr)) : -1;
    }

    // 贴边方位箭头（固定屏幕像素绘制）：hollow=true 表示未跟踪 BVR 兜底方位，实心表示已跟踪但出屏目标。
    private static void drawEdgeBearingArrow(GuiGraphics g, Font font, float edgeX, float edgeY, float angleRad,
                                             int distanceMeters, int color, boolean hollow, int guiW, int guiH) {
        int ix = Math.round(edgeX);
        int iy = Math.round(edgeY);
        double cos = Math.cos(angleRad);
        double sin = Math.sin(angleRad);
        double tipX = ix + cos * 6.0;
        double tipY = iy + sin * 6.0;
        double leftX = ix - cos * 4.0 - sin * 4.5;
        double leftY = iy - sin * 4.0 + cos * 4.5;
        double rightX = ix - cos * 4.0 + sin * 4.5;
        double rightY = iy - sin * 4.0 - cos * 4.5;

        drawPixelLine(g, tipX, tipY, leftX, leftY, color);
        drawPixelLine(g, tipX, tipY, rightX, rightY, color);
        drawPixelLine(g, leftX, leftY, rightX, rightY, hollow ? (color & 0x00ffffff) | 0x88000000 : color);
        if (!hollow) {
            drawPixelLine(g, ix + cos * 3.0, iy + sin * 3.0, ix - cos * 2.0, iy - sin * 2.0, color);
        }

        String distStr = distanceMeters + "m";
        int dw = font.width(distStr);
        int tx = Math.clamp((int) Math.round(ix - cos * 15.0) - dw / 2, 4, Math.max(4, guiW - dw - 4));
        int ty = Math.clamp((int) Math.round(iy - sin * 14.0) - 4, 4, Math.max(4, guiH - 12));
        g.drawString(font, distStr, tx, ty, color, true);
    }

    private static void drawPixelLine(GuiGraphics g, double x0, double y0, double x1, double y1, int color) {
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(x1 - x0, y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / (double) steps;
            int px = (int) Math.round(x0 + (x1 - x0) * t);
            int py = (int) Math.round(y0 + (y1 - y0) * t);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    private static void drawRectCornerBrackets(GuiGraphics g, int cx, int cy, int rx, int ry, int len, int color) {
        g.fill(cx - rx, cy - ry, cx - rx + len, cy - ry + 1, color);
        g.fill(cx - rx, cy - ry, cx - rx + 1, cy - ry + len, color);
        g.fill(cx + rx - len + 1, cy - ry, cx + rx + 1, cy - ry + 1, color);
        g.fill(cx + rx, cy - ry, cx + rx + 1, cy - ry + len, color);
        g.fill(cx - rx, cy + ry, cx - rx + len, cy + ry + 1, color);
        g.fill(cx - rx, cy + ry - len + 1, cx - rx + 1, cy + ry + 1, color);
        g.fill(cx + rx - len + 1, cy + ry, cx + rx + 1, cy + ry + 1, color);
        g.fill(cx + rx, cy + ry - len + 1, cx + rx + 1, cy + ry + 1, color);
    }

    // 准星命中确认反馈：白=普通命中、金=AP 穿甲、红=击沉，6 tick 内平滑淡出。
    private static void renderHitmarker(GuiGraphics g, Minecraft mc, long localGameTime) {
        byte kind = CombatHudProjection.activeHitKind(localGameTime);
        if (kind < 0) return;
        float alpha = CombatHudProjection.hitAlpha(localGameTime);
        int a = Math.clamp(Math.round(alpha * 255.0F), 0, 255) << 24;
        int rgb = kind == RiggingHitFeedbackPayload.HIT_KILL ? 0xff3b3b
                : kind == RiggingHitFeedbackPayload.HIT_AP_PENETRATION ? 0xffd04a
                : kind == RiggingHitFeedbackPayload.HIT_OVERPENETRATION ? 0x9eb8cc
                : 0xffffff;
        int color = a | rgb;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        int start = 4;
        int end = kind == RiggingHitFeedbackPayload.HIT_KILL ? 9 : 7;
        for (int d = start; d <= end; d++) {
            g.fill(cx - d, cy - d, cx - d + 1, cy - d + 1, color);
            g.fill(cx + d, cy - d, cx + d + 1, cy - d + 1, color);
            g.fill(cx - d, cy + d, cx - d + 1, cy + d + 1, color);
            g.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, color);
        }
    }

    // 绘制锁定菱形框：偏离视界（dashed=true）时镂空中段仅保留四角端段，颜色与形态双重区分。
    private static void drawDiamond(GuiGraphics g, int cx, int cy, int r, int color, boolean dashed) {
        for (int i = 0; i <= r; i++) {
            if (dashed && i >= 3 && i <= r - 3) continue;
            g.fill(cx + i, cy - r + i, cx + i + 1, cy - r + i + 1, color);
            g.fill(cx - i, cy - r + i, cx - i + 1, cy - r + i + 1, color);
            g.fill(cx + i, cy + r - i, cx + i + 1, cy + r - i + 1, color);
            g.fill(cx - i, cy + r - i, cx - i + 1, cy + r - i + 1, color);
        }
    }

    private static void drawOctagonRing(GuiGraphics g, int cx, int cy, int r, int color) {
        int flat = Math.max(2, r / 2);
        g.fill(cx - flat, cy - r, cx + flat + 1, cy - r + 1, color);
        g.fill(cx - flat, cy + r, cx + flat + 1, cy + r + 1, color);
        g.fill(cx - r, cy - flat, cx - r + 1, cy + flat + 1, color);
        g.fill(cx + r, cy - flat, cx + r + 1, cy + flat + 1, color);
        int steps = r - flat;
        for (int i = 1; i < steps; i++) {
            g.fill(cx - flat - i, cy - r + i, cx - flat - i + 1, cy - r + i + 1, color);
            g.fill(cx + flat + i, cy - r + i, cx + flat + i + 1, cy - r + i + 1, color);
            g.fill(cx - flat - i, cy + r - i, cx - flat - i + 1, cy + r - i + 1, color);
            g.fill(cx + flat + i, cy + r - i, cx + flat + i + 1, cy + r - i + 1, color);
        }
    }

    private static String shortKeyName(KeyMapping mapping) {
        if (mapping.isUnbound()) return "-";
        InputConstants.Key key = mapping.getKey();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return switch (key.getValue()) {
                case GLFW.GLFW_MOUSE_BUTTON_LEFT -> Component.translatable("hud.piranport.combat.key.lmb").getString();
                case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> Component.translatable("hud.piranport.combat.key.rmb").getString();
                case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> Component.translatable("hud.piranport.combat.key.mmb").getString();
                default -> "M" + (key.getValue() + 1);
            };
        }
        String raw = mapping.getTranslatedKeyMessage().getString().trim();
        return raw.isEmpty() ? "?" : raw;
    }

    private static WeaponCombatSpec resolveSlotSpec(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return null;
        Optional<ResourceLocation> id = appearance.weaponModels().get(slot);
        return id.flatMap(WeaponCombatCatalog::find).orElse(null);
    }

    private static ItemStack resolveWeaponIcon(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return ItemStack.EMPTY;
        Optional<ResourceLocation> id = appearance.weaponModels().get(slot);
        return id.map(model -> WEAPON_ICON_CACHE.computeIfAbsent(model, EquipmentRules::create)).orElse(ItemStack.EMPTY);
    }

    private static WeaponCombatSpec firstMainGun(PlayerRiggingSummary.AppearanceSnapshot appearance) {
        for (Optional<ResourceLocation> id : appearance.weaponModels()) {
            WeaponCombatSpec spec = id.flatMap(WeaponCombatCatalog::find).orElse(null);
            if (spec != null && spec.isMainGun()) return spec;
        }
        return null;
    }
}
