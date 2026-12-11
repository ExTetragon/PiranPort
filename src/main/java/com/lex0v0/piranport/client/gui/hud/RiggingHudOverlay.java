package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.event.ClientRiggingEvents;
import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.client.event.RiggingZoomController;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.DetectionAlertState;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.SensorMedium;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.FactionDisposition;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.MuzzleResolver;
import com.lex0v0.piranport.rigging.PlayerRiggingData.MawsThreatSnapshot;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.EnumMap;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 战斗 HUD 叠层（方案 A：烟熏石墨 × 象牙白 × 信号琥珀；L1 视域分离布局）：
// 5 个独立模块通过九宫格相对锚点 + 偏移 + 缩放渲染并复用给 HudLayoutConfigScreen，准星与世界投影标尺严格绑定视域。
public final class RiggingHudOverlay {
    static final int HULL_W = 168;
    static final int HULL_H = 26;
    static final int HULL_DIVE_H = 35;
    static final int SLOT_SIZE = 28;
    static final int SLOT_GAP = 3;
    static final int RACK_PAD_X = 6;
    static final int RACK_HEADER_H = 20;
    static final int RACK_LIFT = 2;
    static final int RACK_BOTTOM_PAD = 6;
    static final int RACK_H = RACK_HEADER_H + 3 + RACK_LIFT + SLOT_SIZE + RACK_BOTTOM_PAD;
    static final int LOCK_W = 186;
    static final int LOCK_H = 21;
    static final int ALERT_DEFAULT_W = 122;
    static final int ALERT_H = 15;
    static final int SENSOR_H = 13;

    private static final float MIN_EFFECTIVE_SCALE = 0.35F;
    private static final float MAX_EFFECTIVE_SCALE = 2.60F;
    private static final double OPTICAL_RANGEFINDER_MAX_RANGE = 128.0;
    private static final int DEPTH_CHARGE_PREDICT_STEPS = 60;
    private static final int NEUTRAL_BRACKET_COLOR = 0xE0F2C14E;
    private static final int FRIENDLY_BRACKET_COLOR = 0xCC5CE09A;
    private static final int PASSIVE_BRACKET_COLOR = 0xAAA4AEB8;

    private static final ResourceLocation HOTBAR_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar");
    private static final ResourceLocation HOTBAR_OFFHAND_LEFT_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final ResourceLocation HOTBAR_OFFHAND_RIGHT_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_right");
    private static final Map<ResourceLocation, ItemStack> WEAPON_ICON_CACHE = new HashMap<>();
    private static final Map<AmmunitionType, ItemStack> AMMO_ICON_CACHE = new EnumMap<>(AmmunitionType.class);

    private static int activeBossBarBottomY;
    private static int pendingBossBarBottomY;
    private static long cachedDepthChargeTick = Long.MIN_VALUE;
    private static int cachedDepthChargeSlot = -1;
    private static @Nullable Vec3 cachedDepthChargeImpact;
    private static boolean cachedDepthChargeWater;
    private static long cachedOpticalRangeTick = Long.MIN_VALUE;
    private static int cachedOpticalRangeMeters = -1;

    private record Placement(int x, int y, float scale, HudAnchor anchor, int configOffsetY) {}

    private RiggingHudOverlay() {}

    // 在每帧 RenderGuiEvent.Pre 翻转 Boss 血条底边双缓冲，避免受图层先后顺序影响。
    public static void beginGuiFrame() {
        activeBossBarBottomY = pendingBossBarBottomY;
        pendingBossBarBottomY = 0;
    }

    public static void recordBossBarBottom(int bottomY) {
        if (bottomY > pendingBossBarBottomY) {
            pendingBossBarBottomY = bottomY;
        }
    }

    public static void clearBossBarState() {
        activeBossBarBottomY = 0;
        pendingBossBarBottomY = 0;
    }

    static int rackWidth(int visibleSlots) {
        int slots = Math.clamp(visibleSlots, 1, PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
        return slots * SLOT_SIZE + (slots - 1) * SLOT_GAP + RACK_PAD_X * 2;
    }

    static int[] previewBaseSize(HudModuleId id, Font font) {
        return switch (id) {
            case HULL_STATUS -> new int[]{HULL_W, HULL_H};
            case WEAPON_RACK -> new int[]{rackWidth(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS), RACK_H};
            case LOCK_BAR -> new int[]{LOCK_W, LOCK_H};
            case ALERT_BANNER -> {
                String sample = Component.translatable("hud.piranport.combat.maws_alert", 48).getString();
                yield new int[]{Math.max(ALERT_DEFAULT_W, font.width(sample) + 20), ALERT_H};
            }
            case SENSOR_ALERT -> {
                String sample = Component.translatable("hud.piranport.sensor.alert_detected").getString();
                yield new int[]{font.width(sample) + 17, SENSOR_H};
            }
        };
    }

    static ItemStack ammoIcon(AmmunitionType type) {
        return AMMO_ICON_CACHE.computeIfAbsent(type, t -> new ItemStack(ModItems.ammunition(t)));
    }

    static float effectiveScale(double moduleScale) {
        return Mth.clamp(ClientConfig.HUD_SCALE.get().floatValue() * (float) moduleScale,
                MIN_EFFECTIVE_SCALE, MAX_EFFECTIVE_SCALE);
    }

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
        if (mc.screen instanceof HudLayoutConfigScreen) return;

        int guiW = g.guiWidth();
        int guiH = g.guiHeight();
        long localNow = mc.level.getGameTime();
        Font font = mc.font;

        if (mc.screen == null) {
            renderHitmarker(g, guiW / 2.0F, guiH / 2.0F, localNow);
        }

        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        RiggingSensorSnapshotPayload sensorSnap = ClientRiggingCache.sensorSnapshot();
        long now = ClientRiggingCache.calibratedOverworldTick(localNow);
        long remainingCd = Math.max(0L, self.cooldownEndTick() - now);
        boolean showHull = self.transformed() || (self.hasCore() && remainingCd > 0L);
        boolean bareIcons = ClientConfig.HUD_USE_BARE_ICONS.get();
        boolean avoidBoss = ClientConfig.HUD_AUTO_AVOID_BOSS_BAR.get();

        // 独立自身被探测/锁定徽标（未变身态同样显示，不附探测者坐标）。
        if (sensorSnap.selfAlertState() != DetectionAlertState.NONE) {
            String alertText = sensorAlertText(sensorSnap.selfAlertState());
            int sw = font.width(alertText) + 17;
            Placement sp = resolvePlacement(HudModuleId.SENSOR_ALERT, sw, SENSOR_H, guiW, guiH);
            drawTransformed(g, sp, () -> drawSensorAlertBadge(g, font, sensorSnap.selfAlertState(), alertText, sw, now));
        }

        if (!showHull) {
            return;
        }

        // 1. 舰体状态轻条（默认左下角，避让第三方小地图）。
        boolean showDiveBar = self.transformed()
                && self.shipType().filter(t -> t == ShipType.SUBMARINE).isPresent()
                && (mc.player.isInWater() || self.diveTicksRemaining() < self.maxDiveTicks());
        int hullH = showDiveBar ? HULL_DIVE_H : HULL_H;
        Placement hullPlacement = resolvePlacement(HudModuleId.HULL_STATUS, HULL_W, hullH, guiW, guiH);
        drawTransformed(g, hullPlacement, () -> drawHullStatusPanel(g, font, self, remainingCd, showDiveBar, now));

        var appearance = ClientRiggingCache.appearance(mc.player.getId());
        var combat = self.combat();
        WeaponCombatSpec selectedSpec = resolveSlotSpec(appearance, combat.selectedSlot());

        boolean lockRendered = false;
        int lockLeft = 0;
        int lockRight = 0;
        int lockBottom = 0;
        int lockConfigOffsetY = 0;

        if (self.fireControlActive()) {
            // 2. 射控武装组（默认右下角，避开原版状态条与 ActionBar）。
            int visibleSlots = self.shipSize().map(s -> s.weapons()).orElse(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            int rackW = rackWidth(visibleSlots);
            Placement rackPlacement = resolvePlacement(HudModuleId.WEAPON_RACK, rackW, RACK_H, guiW, guiH);
            drawTransformed(g, rackPlacement, () ->
                    drawWeaponRackPanel(g, mc, font, self, appearance, selectedSpec, visibleSlots, rackW, now, bareIcons));

            // 3. 锁定目标收敛条（默认上中，自动下移避让 Boss 血条）。
            Entity lockedEntity = combat.lockedEntityId() >= 0 ? mc.level.getEntity(combat.lockedEntityId()) : null;
            RiggingSensorSnapshotPayload.BvrLockSnapshot bvrLock = resolveActiveBvrLock(combat, sensorSnap, localNow);
            if (lockedEntity != null || bvrLock != null) {
                boolean bvrAheadHint = false;
                if (lockedEntity == null && bvrLock != null) {
                    CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(
                            new Vec3(bvrLock.x(), bvrLock.y(), bvrLock.z()), guiW, guiH);
                    bvrAheadHint = marker != null && marker.inFront() && marker.inScreen();
                }
                int lockBaseH = bvrAheadHint ? LOCK_H + 12 : LOCK_H;
                Placement lp = resolveTopAvoidPlacement(HudModuleId.LOCK_BAR, LOCK_W, lockBaseH, guiW, guiH, avoidBoss, 0);
                boolean finalBvrAhead = bvrAheadHint;
                drawTransformed(g, lp, () ->
                        drawLockBarPanel(g, mc, font, combat, appearance, selectedSpec, lockedEntity, bvrLock, finalBvrAhead));
                lockRendered = true;
                lockLeft = lp.x();
                lockRight = lp.x() + Math.round(LOCK_W * lp.scale());
                lockBottom = lp.y() + Math.ceilDiv(Math.round(lockBaseH * lp.scale()), 1);
                lockConfigOffsetY = lp.configOffsetY();
            }
        }

        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        if (self.transformed() && mc.screen == null) {
            renderPassiveContactBrackets(g, mc, font, self, sensorSnap);
        }
        if (self.fireControlActive() && mc.screen == null) {
            renderWorldProjectedMarkers(g, mc, font, self, appearance, selectedSpec, sensorSnap, partialTick, localNow, guiW, guiH);
            renderCrosshairSystem(g, mc, font, self, selectedSpec, partialTick, now, guiW / 2.0F, guiH / 2.0F);
        }

        // 4. 紧急告警横幅区（MAWS 导弹逼近 + 潜艇破隐倒计时，顶部叠放避让 Boss 血条与锁定条）。
        if (mc.screen == null && self.transformed()) {
            boolean showStealth = self.shipType().filter(t -> t == ShipType.SUBMARINE).isPresent()
                    && self.isStealthBrokenAt(now);
            MawsThreatSnapshot maws = ClientConfig.SHOW_MAWS_HUD_ALERT.get()
                    && ClientRiggingCache.isMawsThreatFresh(localNow)
                    ? self.mawsThreat() : null;
            if (maws != null || showStealth) {
                renderAlertBannerModule(g, font, maws, showStealth ? self.stealthBrokenEndTick() - now : 0L,
                        now, guiW, guiH, avoidBoss, lockRendered, lockLeft, lockRight, lockBottom, lockConfigOffsetY);
            }
            if (maws != null) {
                boolean pulse = ((now / 4L) % 2L == 0L);
                int alertColor = pulse ? CombatHudStyle.DANGER : CombatHudStyle.WARN;
                CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(
                        new Vec3(maws.x(), maws.y(), maws.z()), guiW, guiH);
                if (marker != null) {
                    drawEdgeBearingArrow(g, font, marker.edgeX(), marker.edgeY(), marker.edgeAngleRad(),
                            maws.distanceMeters(), alertColor, false, guiW, guiH);
                }
            }
        }

        if (mc.screen == null && ClientRiggingEvents.isTransformHoldActive() && self.hasCore()) {
            renderTransformHoldBar(g, font, guiW / 2, guiH / 2 + 28,
                    self.transformed(), ClientRiggingEvents.transformHoldProgress());
        }
    }

    private static Placement resolvePlacement(HudModuleId id, int baseW, int baseH, int guiW, int guiH) {
        ClientConfig.HudModuleConfig cfg = ClientConfig.hudModule(id);
        HudAnchor anchor = cfg.anchor().get();
        float scale = effectiveScale(cfg.scale().get());
        int offY = cfg.offsetY().get();
        int x = anchor.resolveX(guiW, baseW * scale, cfg.offsetX().get());
        int y = anchor.resolveY(guiH, baseH * scale, offY);
        return new Placement(x, y, scale, anchor, offY);
    }

    private static Placement resolveTopAvoidPlacement(HudModuleId id, int baseW, int baseH,
                                                      int guiW, int guiH, boolean avoidBoss, int minTopY) {
        Placement p = resolvePlacement(id, baseW, baseH, guiW, guiH);
        if (!avoidBoss || p.anchor().ay() > 0.01F) {
            return p;
        }
        int floorY = Math.max(minTopY, activeBossBarBottomY > 0 ? activeBossBarBottomY + 4 : 0);
        if (floorY <= p.y()) {
            return p;
        }
        int maxY = Math.max(HudAnchor.VIEWPORT_MARGIN, Math.round(guiH - baseH * p.scale()) - HudAnchor.VIEWPORT_MARGIN);
        return new Placement(p.x(), Math.clamp(floorY, HudAnchor.VIEWPORT_MARGIN, maxY), p.scale(), p.anchor(), p.configOffsetY());
    }

    private static void drawTransformed(GuiGraphics g, Placement p, Runnable painter) {
        g.pose().pushPose();
        g.pose().translate(p.x(), p.y(), 0.0F);
        if (Math.abs(p.scale() - 1.0F) > 0.005F) {
            g.pose().scale(p.scale(), p.scale(), 1.0F);
        }
        try {
            painter.run();
        } finally {
            g.pose().popPose();
        }
    }

    // 供 HudLayoutConfigScreen 按完全一致尺寸与方案 A 视觉绘制拖拽样例。
    static void renderModulePreview(GuiGraphics g, Font font, HudModuleId id, int baseW, int baseH, boolean bareIcons) {
        switch (id) {
            case HULL_STATUS -> {
                String shipName = Component.translatable("gui.piranport.hud_layout.sample_ship").getString();
                String gear = Component.translatable("hud.piranport.rigging.gear.sprint").getString();
                String sec = Component.translatable("hud.piranport.combat.secondary_on").getString();
                drawHullFrame(g, font, shipName, CombatHudStyle.TEXT_MAIN, CombatHudStyle.ACCENT,
                        gear, CombatHudStyle.ACCENT, sec, CombatHudStyle.READY, null,
                        1420, 2000, "1420", "/2000mB", false, false, 0.0F, "", false);
            }
            case WEAPON_RACK -> drawWeaponRackPreview(g, font, baseW, bareIcons);
            case LOCK_BAR -> {
                String name = "★" + Component.translatable("gui.piranport.hud_layout.sample_target").getString();
                String tier = Component.translatable("hud.piranport.combat.hit.medium").getString();
                drawLockBarFrame(g, font, name, "86m", tier, 0.78F, CombatHudStyle.ACCENT);
            }
            case ALERT_BANNER -> {
                String text = Component.translatable("hud.piranport.combat.maws_alert", 48).getString();
                drawMawsBanner(g, font, baseW, text, CombatHudStyle.DANGER);
            }
            case SENSOR_ALERT -> {
                String text = Component.translatable("hud.piranport.sensor.alert_detected").getString();
                drawSensorAlertBadge(g, font, DetectionAlertState.DETECTED, text, baseW, 0L);
            }
        }
    }

    static void renderCrosshairPreview(GuiGraphics g, Font font, float cx, float cy, int guiW,
                                       boolean showArcs, boolean showZoomScale) {
        if (showArcs) {
            drawCrosshairArcs(g, cx, cy, 1.0F, CombatHudStyle.withAlpha(CombatHudStyle.TEXT_MAIN, 180),
                    true, 0.78F, CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 220));
        } else {
            CombatHudStyle.drawCornerBrackets(g, cx, cy, 10.0F, 10.0F, 3.0F, CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 210));
        }
        if (showZoomScale) {
            drawZoomMilScale(g, font, cx, cy, guiW, 2.5D, 92, true);
        }
        g.flush();
    }

    private static void drawHullStatusPanel(GuiGraphics g, Font font, PlayerRiggingSummary.SelfSummary self,
                                            long remainingCd, boolean showDiveBar, long now) {
        boolean lowFuel = self.transformed() && self.fuelCapacity() > 0 && self.fuelAmount() * 5 < self.fuelCapacity();
        boolean flashWarn = lowFuel && ((now / 10L) % 2L == 0L);
        int stripeColor = flashWarn ? CombatHudStyle.DANGER
                : self.fireControlActive() ? CombatHudStyle.ACCENT
                : self.transformed() ? CombatHudStyle.TEXT_MAIN
                : CombatHudStyle.TEXT_MUTED;

        String shipName = self.shipId().map(ShipDefinitions::byId)
                .map(ship -> Component.translatable(ship.translationKey()).getString())
                .orElseGet(() -> self.shipId().map(ResourceLocation::toString).orElse("?"));
        int nameColor = self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID
                ? CombatHudStyle.TEXT_MAIN : CombatHudStyle.TEXT_MUTED;

        String tagStr;
        int tagColor;
        String secStr = null;
        int secDotColor = 0;
        String enterFcKey = null;
        if (self.transformed()) {
            CruiseGear gear = self.cruiseGear();
            tagStr = Component.translatable("hud.piranport.rigging.gear." + gear.name().toLowerCase(Locale.ROOT)).getString();
            tagColor = gear == CruiseGear.SPRINT ? CombatHudStyle.ACCENT
                    : gear == CruiseGear.CRUISE ? CombatHudStyle.TEXT_MAIN : CombatHudStyle.TEXT_DIM;
            if (self.combat().hasSecondaryGun()) {
                if (self.fireControlActive()) {
                    boolean paused = self.combat().fireControlSecondaryPaused();
                    secStr = Component.translatable(paused
                            ? "hud.piranport.combat.secondary_off"
                            : "hud.piranport.combat.secondary_on").getString();
                    secDotColor = paused ? CombatHudStyle.WARN : CombatHudStyle.READY;
                } else if (self.combat().sentryEnabled()) {
                    secStr = Component.translatable("hud.piranport.combat.sentry_badge").getString();
                    secDotColor = CombatHudStyle.READY;
                }
            }
            if (!self.fireControlActive()) {
                enterFcKey = shortKeyName(ModClientEvents.TOGGLE_FIRE_CONTROL_KEY);
            }
        } else {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            tagStr = Component.translatable("hud.piranport.rigging.cooldown", sec).getString();
            tagColor = CombatHudStyle.TEXT_MUTED;
        }

        String fuelPrimary = String.valueOf(self.fuelAmount());
        String fuelSuffix;
        if (self.transformed() && remainingCd > 0L) {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            fuelSuffix = "mB·" + sec + "s";
        } else {
            fuelSuffix = "/" + self.fuelCapacity() + "mB";
        }

        float diveRatio = 0.0F;
        String diveLabel = "";
        boolean diveWarn = false;
        if (showDiveBar) {
            int max = Math.max(20, self.maxDiveTicks());
            int cur = Math.clamp(self.diveTicksRemaining(), 0, max);
            diveRatio = (float) cur / max;
            boolean lowDive = diveRatio < 0.20F;
            diveWarn = lowDive || self.isStealthBrokenAt(now);
            int sec = (int) Math.ceil(cur / 20.0);
            diveLabel = Component.translatable("hud.piranport.submarine.dive_seconds", sec).getString();
        }

        drawHullFrame(g, font, shipName, nameColor, stripeColor, tagStr, tagColor, secStr, secDotColor, enterFcKey,
                self.fuelAmount(), self.fuelCapacity(), fuelPrimary, fuelSuffix, lowFuel,
                showDiveBar, diveRatio, diveLabel, diveWarn);
    }

    private static void drawHullFrame(GuiGraphics g, Font font, String shipName, int nameColor, int stripeColor,
                                      String tagStr, int tagColor, @Nullable String secStr, int secDotColor,
                                      @Nullable String enterFcKey, int fuelAmount, int fuelCapacity,
                                      String fuelPrimary, String fuelSuffix, boolean lowFuel,
                                      boolean showDiveBar, float diveRatio, String diveLabel, boolean diveWarn) {
        int h = showDiveBar ? HULL_DIVE_H : HULL_H;
        g.fill(0, 0, HULL_W, h, CombatHudStyle.PANEL_BG);
        CombatHudStyle.outline(g, 0, 0, HULL_W, h, CombatHudStyle.HAIRLINE);
        g.fill(0, 0, 2, h, stripeColor);

        int suffixW = Math.round(font.width(fuelSuffix) * CombatHudStyle.FONT_SMALL);
        int primaryW = Math.round(font.width(fuelPrimary) * CombatHudStyle.FONT_SMALL);
        int fuelRight = HULL_W - 6;
        int fuelLeft = fuelRight - suffixW - primaryW;
        int fuelCol = lowFuel ? CombatHudStyle.DANGER : CombatHudStyle.TEXT_MAIN;
        CombatHudStyle.drawScaledString(g, font, fuelPrimary, fuelLeft, 6.0F, CombatHudStyle.FONT_SMALL, fuelCol, false);
        CombatHudStyle.drawScaledString(g, font, fuelSuffix, fuelRight - suffixW, 6.0F,
                CombatHudStyle.FONT_SMALL, lowFuel ? CombatHudStyle.DANGER_TEXT : CombatHudStyle.TEXT_DIM, false);

        int tagTextW = Math.round(font.width(tagStr) * CombatHudStyle.FONT_SMALL);
        int tagBoxW = tagTextW + 6;
        int maxNameW = Math.max(24, fuelLeft - 14 - tagBoxW);
        String clippedName = NavalGuiTheme.shorten(font, shipName, maxNameW);
        g.drawString(font, clippedName, 7, 4, nameColor, false);

        int curX = 7 + font.width(clippedName) + 4;
        if (curX + tagBoxW <= fuelLeft - 3) {
            g.fill(curX, 4, curX + tagBoxW, 13, CombatHudStyle.withAlpha(tagColor, 34));
            CombatHudStyle.outline(g, curX, 4, tagBoxW, 9, CombatHudStyle.withAlpha(tagColor, 128));
            CombatHudStyle.drawScaledString(g, font, tagStr, curX + 3.0F, 6.0F, CombatHudStyle.FONT_SMALL, tagColor, false);
            curX += tagBoxW + 4;
        }
        if (secStr != null) {
            int secW = Math.round(font.width(secStr) * CombatHudStyle.FONT_MICRO) + 6;
            if (curX + secW <= fuelLeft - 3) {
                g.fill(curX, 7, curX + 3, 10, secDotColor);
                CombatHudStyle.drawScaledString(g, font, secStr, curX + 5.0F, 6.2F,
                        CombatHudStyle.FONT_MICRO, CombatHudStyle.TEXT_DIM, false);
                curX += secW + 3;
            }
        }
        if (enterFcKey != null) {
            int kw = Math.round(font.width(enterFcKey) * CombatHudStyle.FONT_MICRO) + 6;
            if (curX + kw <= fuelLeft - 3) {
                CombatHudStyle.drawKeycap(g, font, curX, 4, enterFcKey);
            }
        }

        // 无硬框细长燃油条 + 亮白端帽 + 四分刻度线。
        int bx = 7;
        int by = 18;
        int bw = HULL_W - 13;
        int bh = 4;
        g.fill(bx, by, bx + bw, by + bh, CombatHudStyle.TRACK_BG);
        float ratio = fuelCapacity > 0 ? Mth.clamp((float) fuelAmount / fuelCapacity, 0.0F, 1.0F) : 0.0F;
        int fw = Math.round(bw * ratio);
        if (fw > 0) {
            int barBase = lowFuel ? CombatHudStyle.DANGER : CombatHudStyle.ACCENT;
            CombatHudStyle.fillHGradient(g, bx, by, fw, bh,
                    CombatHudStyle.withAlpha(barBase, 198), CombatHudStyle.withAlpha(barBase, 255));
            g.flush();
            g.fill(bx + fw - 1, by, bx + fw, by + bh, CombatHudStyle.ACCENT_TIP);
        }
        for (int q = 1; q <= 3; q++) {
            int tx = bx + (bw * q) / 4;
            g.fill(tx, by, tx + 1, by + bh, 0x990A0B0D);
        }

        if (showDiveBar) {
            int dlw = Math.round(font.width(diveLabel) * CombatHudStyle.FONT_SMALL);
            int dbw = Math.max(36, bw - dlw - 5);
            int dby = 27;
            int dcol = diveWarn ? (diveRatio < 0.20F ? CombatHudStyle.DANGER : CombatHudStyle.WARN) : CombatHudStyle.WATER_SEM;
            g.fill(bx, dby, bx + dbw, dby + 3, CombatHudStyle.TRACK_BG);
            int dfw = Math.round(dbw * Mth.clamp(diveRatio, 0.0F, 1.0F));
            if (dfw > 0) {
                g.fill(bx, dby, bx + dfw, dby + 3, dcol);
            }
            CombatHudStyle.drawScaledString(g, font, diveLabel, HULL_W - 6 - dlw, dby - 1.0F,
                    CombatHudStyle.FONT_SMALL, dcol, false);
        }
    }

    private static void drawWeaponRackPanel(GuiGraphics g, Minecraft mc, Font font,
                                            PlayerRiggingSummary.SelfSummary self,
                                            PlayerRiggingSummary.AppearanceSnapshot appearance,
                                            @Nullable WeaponCombatSpec selectedSpec,
                                            int visibleSlots, int rackW, long now, boolean bareIcons) {
        var combat = self.combat();
        boolean depthChannel = selectedSpec != null && selectedSpec.isDepthCharge();
        boolean torpedoChannel = selectedSpec != null && selectedSpec.isTorpedo();
        boolean asmChannel = selectedSpec != null && selectedSpec.isAntiShipMissile();
        boolean aamChannel = selectedSpec != null && selectedSpec.isAntiAirMissile();
        boolean aircraftChannel = selectedSpec != null && selectedSpec.isAircraft();

        String modeStr;
        String ammoLabel;
        int ammoTint = CombatHudStyle.TEXT_DIM;
        ItemStack ammoStack = ItemStack.EMPTY;
        boolean showAmmoCount = true;
        if (aircraftChannel && ClientConfig.SHOW_AIRCRAFT_STATUS_HUD.get()) {
            int sel = combat.selectedSlot();
            boolean airborne = combat.isAircraftSlotLocked(sel);
            AircraftFlightState flightState = combat.aircraftFlightState(sel);
            modeStr = selectedSpec.category() == EquipmentCategory.FIGHTER
                    ? Component.translatable(combat.aircraftTacticalMode(sel).translationKey()).getString()
                    : Component.translatable(flightState.translationKey()).getString();
            if (airborne) {
                int fuelPct = Math.clamp(Math.round(aircraftFuelRatio(selectedSpec, combat.aircraftLiveFuelMb(sel)) * 100.0F), 0, 100);
                ammoLabel = Component.translatable(flightState.translationKey()).getString() + fuelPct + "%";
                ammoTint = flightState == AircraftFlightState.RTB ? CombatHudStyle.WARN : CombatHudStyle.READY;
                showAmmoCount = false;
            } else {
                ammoLabel = selectedSpec.category() == EquipmentCategory.RECONNAISSANCE_AIRCRAFT
                        ? Component.translatable("hud.piranport.aircraft.recon_ready").getString()
                        : Component.translatable("hud.piranport.aircraft.ammo").getString();
            }
        } else if (aamChannel) {
            boolean guardOn = combat.missileAutoGuardEnabled();
            modeStr = Component.translatable(guardOn
                    ? "hud.piranport.combat.mk10_guard_on"
                    : "hud.piranport.combat.mk10_guard_off").getString();
            ammoLabel = Component.translatable("hud.piranport.combat.ammo.anti_aircraft_missile").getString();
            ammoStack = ammoIcon(AmmunitionType.ANTI_AIRCRAFT_MISSILE);
            ammoTint = CombatHudStyle.SHELL_AP;
        } else if (asmChannel) {
            modeStr = Component.translatable(combat.missileFireMode().translationKey()).getString();
            ammoLabel = Component.translatable("hud.piranport.combat.ammo.anti_ship_missile").getString();
            ammoStack = ammoIcon(AmmunitionType.ANTI_SHIP_MISSILE);
            ammoTint = CombatHudStyle.SHELL_HE;
        } else {
            modeStr = Component.translatable(combat.fireMode().translationKey()).getString();
            if (depthChannel) {
                ammoLabel = Component.translatable("hud.piranport.combat.shell.dc").getString();
                ammoStack = ammoIcon(AmmunitionType.DEPTH_CHARGE);
                ammoTint = CombatHudStyle.WATER_SEM;
            } else if (torpedoChannel) {
                var torp = combat.selectedTorpedo();
                ammoLabel = Component.translatable(torp.translationKey()).getString();
                ammoStack = ammoIcon(torp.ammunitionType());
                ammoTint = CombatHudStyle.WATER_SEM;
            } else {
                ShellType shell = combat.selectedShell();
                ammoLabel = Component.translatable(shell.translationKey()).getString();
                ammoStack = ammoIcon(shell.ammunitionType());
                ammoTint = shellTint(shell);
            }
        }

        String readyStr = combat.readySalvoCount() + "/" + combat.totalChannelCount();
        int readyColor = combat.readySalvoCount() > 0 ? CombatHudStyle.READY : CombatHudStyle.TEXT_MUTED;
        String countStr = showAmmoCount ? String.valueOf(combat.selectedAmmoCount()) : "";
        int countColor = combat.selectedAmmoCount() > 0 || mc.player.getAbilities().instabuild
                ? CombatHudStyle.TEXT_MAIN : CombatHudStyle.DANGER;
        drawWeaponRackHeader(g, font, rackW, shortKeyName(ModClientEvents.TACTICAL_WHEEL_KEY),
                modeStr, readyStr, readyColor, ammoStack, ammoLabel, ammoTint, countStr, countColor, bareIcons);

        int slotBaseY = RACK_HEADER_H + 3 + RACK_LIFT;
        boolean salvoHighlight = selectedSpec != null && !aamChannel
                && (asmChannel ? combat.missileFireMode() == FireMode.SALVO : combat.fireMode() == FireMode.SALVO);
        int salvoMinX = Integer.MAX_VALUE;
        int salvoMaxX = Integer.MIN_VALUE;
        int salvoCount = 0;
        int focusX = -1;

        for (int i = 0; i < visibleSlots; i++) {
            int sx = RACK_PAD_X + i * (SLOT_SIZE + SLOT_GAP);
            WeaponCombatSpec spec = resolveSlotSpec(appearance, i);
            ItemStack icon = resolveWeaponIcon(appearance, i);
            boolean selected = i == combat.selectedSlot();
            boolean inSalvo = salvoHighlight && spec != null && spec.combatChannel() == selectedSpec.combatChannel();
            boolean blocked = spec != null && combat.isSlotBlocked(i);
            boolean airborne = spec != null && spec.isAircraft() && combat.isAircraftSlotLocked(i);
            boolean noAmmo = spec != null && !airborne && !mc.player.getAbilities().instabuild && combat.isSlotNoAmmo(i);
            boolean salvoCompanion = !selected && inSalvo && !blocked && !noAmmo && !airborne;
            int sy = slotBaseY - (selected ? RACK_LIFT : 0);

            if (selected) {
                focusX = sx;
            }
            if (inSalvo && !blocked && !noAmmo && !airborne) {
                salvoMinX = Math.min(salvoMinX, sx);
                salvoMaxX = Math.max(salvoMaxX, sx + SLOT_SIZE);
                salvoCount++;
            }

            float barRatio = 0.0F;
            int barColor = CombatHudStyle.SLOT_READY_IDLE;
            boolean reloading = false;
            String cdLabel = null;
            String cornerTag = null;
            boolean guardDot = spec != null && spec.isAntiAirMissile() && combat.missileAutoGuardEnabled();

            if (airborne) {
                barRatio = aircraftFuelRatio(spec, combat.aircraftLiveFuelMb(i));
                AircraftFlightState st = combat.aircraftFlightState(i);
                barColor = st == AircraftFlightState.RTB ? CombatHudStyle.WARN
                        : (st == AircraftFlightState.REGROUP ? CombatHudStyle.ACCENT : CombatHudStyle.READY);
                cornerTag = firstCodePoint(Component.translatable(st.translationKey()).getString());
            } else if (spec != null && !noAmmo) {
                long end = combat.reloadEndTick(i);
                if (end > now && !blocked) {
                    int total = combat.reloadDurationTicks(i) > 0 ? combat.reloadDurationTicks(i) : Math.max(1, spec.reloadTicks());
                    long rem = end - now;
                    barRatio = 1.0F - Mth.clamp((float) rem / total, 0.0F, 1.0F);
                    barColor = CombatHudStyle.ACCENT;
                    reloading = true;
                    if (rem >= 2L) {
                        cdLabel = String.format(Locale.ROOT, "%.1fs", rem / 20.0F);
                    }
                } else {
                    barRatio = 1.0F;
                    barColor = blocked ? CombatHudStyle.DANGER
                            : (selected ? CombatHudStyle.ACCENT
                            : (salvoCompanion ? CombatHudStyle.ACCENT_SOFT : CombatHudStyle.SLOT_READY_IDLE));
                }
            }

            drawWeaponSlotCard(g, font, sx, sy, i + 1, icon, selected, salvoCompanion, inSalvo,
                    blocked, noAmmo, reloading, barRatio, barColor, cdLabel, guardDot, cornerTag, bareIcons);
        }

        // 齐射编组底边连带：一眼串联同通道参与槽，并在主焦点槽下方点亮焦标。
        if (salvoHighlight && salvoCount >= 2 && salvoMaxX > salvoMinX) {
            int ly = slotBaseY + SLOT_SIZE + 2;
            g.fill(salvoMinX, ly, salvoMaxX, ly + 1, CombatHudStyle.ACCENT_SOFT);
            if (focusX >= 0) {
                g.fill(focusX + 7, ly, focusX + SLOT_SIZE - 7, ly + 2, CombatHudStyle.ACCENT);
            }
        }
    }

    private static void drawWeaponRackPreview(GuiGraphics g, Font font, int rackW, boolean bareIcons) {
        drawWeaponRackHeader(g, font, rackW, shortKeyName(ModClientEvents.TACTICAL_WHEEL_KEY),
                Component.translatable("hud.piranport.combat.mode.salvo").getString(),
                "2/3", CombatHudStyle.READY,
                ammoIcon(AmmunitionType.HIGH_EXPLOSIVE_SHELL),
                Component.translatable("hud.piranport.combat.shell.he").getString(),
                CombatHudStyle.SHELL_HE, "184", CombatHudStyle.TEXT_MAIN, bareIcons);
        ItemStack shell = ammoIcon(AmmunitionType.HIGH_EXPLOSIVE_SHELL);
        ItemStack torp = ammoIcon(AmmunitionType.STRAIGHT_RUNNING_TORPEDO);
        ItemStack aam = ammoIcon(AmmunitionType.ANTI_AIRCRAFT_MISSILE);
        int baseY = RACK_HEADER_H + 3 + RACK_LIFT;
        drawWeaponSlotCard(g, font, RACK_PAD_X, baseY - RACK_LIFT, 1, shell, true, false, true, false, false, false, 1.0F, CombatHudStyle.ACCENT, null, false, null, bareIcons);
        drawWeaponSlotCard(g, font, RACK_PAD_X + (SLOT_SIZE + SLOT_GAP), baseY, 2, shell, false, true, true, false, false, false, 1.0F, CombatHudStyle.ACCENT_SOFT, null, false, null, bareIcons);
        drawWeaponSlotCard(g, font, RACK_PAD_X + 2 * (SLOT_SIZE + SLOT_GAP), baseY, 3, shell, false, false, true, false, false, true, 0.58F, CombatHudStyle.ACCENT, "2.4s", false, null, bareIcons);
        drawWeaponSlotCard(g, font, RACK_PAD_X + 3 * (SLOT_SIZE + SLOT_GAP), baseY, 4, torp, false, false, false, false, false, false, 1.0F, CombatHudStyle.SLOT_READY_IDLE, null, false, null, bareIcons);
        drawWeaponSlotCard(g, font, RACK_PAD_X + 4 * (SLOT_SIZE + SLOT_GAP), baseY, 5, aam, false, false, false, false, false, false, 1.0F, CombatHudStyle.SLOT_READY_IDLE, null, true, null, bareIcons);
        String airTag = firstCodePoint(Component.translatable(AircraftFlightState.ATTACK.translationKey()).getString());
        drawWeaponSlotCard(g, font, RACK_PAD_X + 5 * (SLOT_SIZE + SLOT_GAP), baseY, 6, ItemStack.EMPTY, false, false, false, false, false, false, 0.68F, CombatHudStyle.READY, null, false, airTag, bareIcons);
        int ly = baseY + SLOT_SIZE + 2;
        g.fill(RACK_PAD_X, ly, RACK_PAD_X + 2 * SLOT_SIZE + SLOT_GAP, ly + 1, CombatHudStyle.ACCENT_SOFT);
        g.fill(RACK_PAD_X + 7, ly, RACK_PAD_X + SLOT_SIZE - 7, ly + 2, CombatHudStyle.ACCENT);
    }

    private static void drawWeaponRackHeader(GuiGraphics g, Font font, int rackW, String wheelKey,
                                             String modeStr, String readyStr, int readyColor,
                                             ItemStack ammoStack, String ammoLabel, int ammoTint,
                                             String countStr, int countColor, boolean bareIcons) {
        CombatHudStyle.fillHGradient(g, 0, 0, rackW, RACK_HEADER_H,
                CombatHudStyle.PANEL_BG_HEADER_L, CombatHudStyle.PANEL_BG_HEADER_R);
        g.flush();
        g.fill(RACK_PAD_X, RACK_HEADER_H - 1, rackW, RACK_HEADER_H, CombatHudStyle.HAIRLINE);
        g.fill(rackW - 2, 0, rackW, RACK_HEADER_H, CombatHudStyle.ACCENT);

        int rightX = rackW - RACK_PAD_X;
        if (!countStr.isEmpty()) {
            float countScale = 1.25F;
            int cw = Math.round(font.width(countStr) * countScale);
            rightX -= cw;
            CombatHudStyle.drawScaledString(g, font, countStr, rightX, 5.0F, countScale, countColor, true);
            rightX -= 4;
        }
        int kw = CombatHudStyle.drawKeycap(g, font, RACK_PAD_X, 5, wheelKey.toUpperCase(Locale.ROOT));
        int curX = RACK_PAD_X + kw + 3;
        int modeTextW = Math.round(font.width(modeStr) * CombatHudStyle.FONT_SMALL);
        int modeBoxW = modeTextW + 6;
        g.fill(curX, 4, curX + modeBoxW, 15, CombatHudStyle.ACCENT_FILL);
        CombatHudStyle.outline(g, curX, 4, modeBoxW, 11, CombatHudStyle.ACCENT_SOFT);
        CombatHudStyle.drawScaledString(g, font, modeStr, curX + 3.0F, 7.0F, CombatHudStyle.FONT_SMALL, CombatHudStyle.ACCENT, false);
        curX += modeBoxW + 4;
        int leftLimit;
        int readyW = Math.round(font.width(readyStr) * CombatHudStyle.FONT_SMALL);
        if (curX + readyW < rightX - 18) {
            CombatHudStyle.drawScaledString(g, font, readyStr, curX, 7.0F, CombatHudStyle.FONT_SMALL, readyColor, false);
            leftLimit = curX + readyW + 4;
        } else {
            leftLimit = curX;
        }

        int availAmmoW = rightX - leftLimit;
        if (availAmmoW >= 14) {
            int iconSpace = ammoStack.isEmpty() ? 0 : 12;
            int maxLabelW = Math.max(0, Math.round((availAmmoW - iconSpace) / CombatHudStyle.FONT_SMALL));
            String clippedLabel = maxLabelW >= 8 ? NavalGuiTheme.shorten(font, ammoLabel, maxLabelW) : "";
            int lw = Math.round(font.width(clippedLabel) * CombatHudStyle.FONT_SMALL);
            if (!clippedLabel.isEmpty()) {
                rightX -= lw;
                CombatHudStyle.drawScaledString(g, font, clippedLabel, rightX, 7.5F, CombatHudStyle.FONT_SMALL, ammoTint, false);
            }
            if (!ammoStack.isEmpty() && rightX - 11 >= leftLimit) {
                CombatHudStyle.renderHudItem(g, ammoStack, rightX - 11.5F, 4.5F, 0.625F, bareIcons);
            }
        }
    }

    private static void drawWeaponSlotCard(GuiGraphics g, Font font, int sx, int sy, int index,
                                           ItemStack icon, boolean selected, boolean salvoCompanion, boolean inSalvo,
                                           boolean blocked, boolean noAmmo, boolean reloading,
                                           float barRatio, int barColor, @Nullable String cdLabel,
                                           boolean guardDot, @Nullable String cornerTag, boolean bareIcons) {
        int bg = blocked ? CombatHudStyle.SLOT_BLOCKED
                : selected ? CombatHudStyle.SLOT_FOCUS
                : salvoCompanion ? CombatHudStyle.SLOT_SALVO
                : CombatHudStyle.SLOT_IDLE;
        g.fill(sx, sy, sx + SLOT_SIZE, sy + SLOT_SIZE, bg);

        int barH = 3;
        int barY = sy + SLOT_SIZE - barH;
        if (!icon.isEmpty()) {
            CombatHudStyle.renderHudItem(g, icon, sx + (SLOT_SIZE - 16) * 0.5F, sy + 4.0F, 1.0F, bareIcons);
        }
        if (noAmmo) {
            g.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 1, barY, CombatHudStyle.NO_AMMO_SHADE);
        } else if (reloading) {
            int bodyH = barY - (sy + 1);
            int remH = Math.round(bodyH * (1.0F - Mth.clamp(barRatio, 0.0F, 1.0F)));
            if (remH > 0) {
                g.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 1, sy + 1 + remH, CombatHudStyle.RELOAD_CURTAIN);
                g.fill(sx + 1, sy + remH, sx + SLOT_SIZE - 1, sy + 1 + remH, CombatHudStyle.ACCENT_SOFT);
            }
        }

        // 底部 3px 装填 / 在空余油细条。
        g.fill(sx + 1, barY, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, CombatHudStyle.TRACK_BG);
        int fillW = Math.round((SLOT_SIZE - 2) * Mth.clamp(barRatio, 0.0F, 1.0F));
        if (fillW > 0) {
            g.fill(sx + 1, barY, sx + 1 + fillW, sy + SLOT_SIZE - 1, barColor);
        }

        int frame = selected ? CombatHudStyle.ACCENT
                : blocked ? CombatHudStyle.DANGER
                : noAmmo ? CombatHudStyle.TEXT_MUTED
                : (salvoCompanion || inSalvo) ? CombatHudStyle.ACCENT_SOFT
                : CombatHudStyle.HAIRLINE;
        CombatHudStyle.outline(g, sx, sy, SLOT_SIZE, SLOT_SIZE, frame);
        if (selected) {
            g.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 1, sy + 2, CombatHudStyle.ACCENT);
        }

        // 槽号微标、MK-10 警戒绿点、在空飞机单字状态与装填剩余秒数置于 Z 前层防止被 3D 物品模型遮挡。
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 200.0F);
        CombatHudStyle.drawScaledString(g, font, String.valueOf(index), sx + 2.5F, sy + 2.5F,
                CombatHudStyle.FONT_MICRO, selected ? CombatHudStyle.ACCENT : CombatHudStyle.TEXT_DIM, true);
        if (guardDot) {
            g.fill(sx + SLOT_SIZE - 5, sy + 3, sx + SLOT_SIZE - 2, sy + 6, CombatHudStyle.READY);
        }
        if (cornerTag != null && !cornerTag.isEmpty()) {
            float tw = font.width(cornerTag) * CombatHudStyle.FONT_MICRO;
            CombatHudStyle.drawScaledString(g, font, cornerTag, sx + SLOT_SIZE - 2.0F - tw, sy + 2.5F,
                    CombatHudStyle.FONT_MICRO, barColor, true);
        }
        if (cdLabel != null) {
            CombatHudStyle.drawCenteredScaledString(g, font, cdLabel, sx + SLOT_SIZE * 0.5F,
                    sy + (barY - sy) * 0.5F - 2.5F, CombatHudStyle.FONT_SMALL, CombatHudStyle.TEXT_MAIN, true);
        }
        g.pose().popPose();
    }

    private static void drawLockBarPanel(GuiGraphics g, Minecraft mc, Font font,
                                         PlayerRiggingSummary.CombatSnapshot combat,
                                         PlayerRiggingSummary.AppearanceSnapshot appearance,
                                         @Nullable WeaponCombatSpec selectedSpec,
                                         @Nullable Entity lockedEntity,
                                         @Nullable RiggingSensorSnapshotPayload.BvrLockSnapshot bvrLock,
                                         boolean bvrAheadHint) {
        LockStatus lockStatus = lockedEntity != null ? combat.lockStatus() : bvrLock.status();
        boolean occluded = lockStatus == LockStatus.OCCLUDED
                || ClientRiggingCache.isLockedEntityOccluded(combat.lockedEntityId());
        if (occluded) {
            lockStatus = LockStatus.OCCLUDED;
        }
        double dist = occluded ? 0.0 : (lockedEntity != null
                ? mc.player.getEyePosition().distanceTo(lockedEntity.getBoundingBox().getCenter())
                : bvrLock.distanceMeters());
        boolean flagship = (lockedEntity instanceof AbstractAbyssalShipEntity ship && ship.isFlagship())
                || (lockedEntity == null && bvrLock != null && bvrLock.flagship());
        String baseName = lockedEntity != null
                ? lockedEntity.getDisplayName().getString()
                : (!bvrLock.displayNameKey().isBlank()
                ? Component.translatable(bvrLock.displayNameKey()).getString()
                : Component.translatable("hud.piranport.combat.bvr_target").getString());
        String targetName = flagship
                ? ("★" + baseName + "[" + Component.translatable("hud.piranport.abyssal.flagship").getString() + "]")
                : baseName;
        // OCCLUDED 期间绝不刷新墙后实时距离，严格显示占位符 —。
        String distStr = occluded ? "—" : (Math.round(dist) + "m");

        WeaponCombatSpec refSpec = selectedSpec != null && (selectedSpec.isMainGun() || selectedSpec.isMissile())
                ? selectedSpec : firstMainGun(appearance);
        LockSensorProfile hudSensor = new LockSensorProfile(
                LockSensorProfile.OPTICAL_MAX_LOCK_RANGE, combat.sensorConvergeMultiplier(), false);
        float progress = refSpec != null ? refSpec.lockProgress(combat.accumulatedLockTicks(), hudSensor) : 1.0F;

        String statusStr;
        int accent;
        if (lockStatus == LockStatus.OCCLUDED) {
            statusStr = Component.translatable("hud.piranport.combat.lock_occluded").getString();
            accent = CombatHudStyle.DANGER;
        } else if (lockStatus == LockStatus.OFF_ANGLE) {
            statusStr = Component.translatable("hud.piranport.combat.lock_off_angle").getString();
            accent = CombatHudStyle.OFF_ANGLE;
        } else if (refSpec != null && !refSpec.isMissile()) {
            float sigma = refSpec.effectiveSigmaDeg(combat.accumulatedLockTicks(), hudSensor, 1.0F);
            var tier = BallisticFcsSolver.estimateHitTier(dist, sigma, refSpec.heSplashRadius(), combat.selectedShell() == ShellType.HE);
            statusStr = Component.translatable(tier.translationKey()).getString();
            accent = tier == BallisticFcsSolver.HitTier.HIGH ? CombatHudStyle.READY
                    : tier == BallisticFcsSolver.HitTier.MEDIUM ? CombatHudStyle.ACCENT : CombatHudStyle.DANGER;
        } else {
            statusStr = Component.translatable("hud.piranport.combat.locked").getString();
            accent = lockedEntity == null ? CombatHudStyle.BVR_COLOR
                    : (progress >= 0.99F ? CombatHudStyle.READY : CombatHudStyle.ACCENT);
        }

        drawLockBarFrame(g, font, targetName, distStr, statusStr, progress, accent);

        if (bvrAheadHint && bvrLock != null && !occluded) {
            String ahead = Component.translatable("hud.piranport.combat.bvr_ahead", bvrLock.distanceMeters()).getString();
            int aw = Math.round(font.width(ahead) * CombatHudStyle.FONT_SMALL) + 10;
            int ax = (LOCK_W - aw) / 2;
            int ay = LOCK_H + 2;
            int col = lockStatus == LockStatus.OFF_ANGLE ? CombatHudStyle.OFF_ANGLE : CombatHudStyle.BVR_COLOR;
            g.fill(ax, ay, ax + aw, ay + 10, CombatHudStyle.PANEL_BG);
            CombatHudStyle.outline(g, ax, ay, aw, 10, CombatHudStyle.withAlpha(col, 155));
            CombatHudStyle.drawCenteredScaledString(g, font, ahead, LOCK_W * 0.5F, ay + 2.0F,
                    CombatHudStyle.FONT_SMALL, col, false);
        }
    }

    private static void drawLockBarFrame(GuiGraphics g, Font font, String targetName, String distStr,
                                         String statusStr, float progress, int accent) {
        g.fill(0, 0, LOCK_W, LOCK_H, CombatHudStyle.PANEL_BG);
        CombatHudStyle.outline(g, 0, 0, LOCK_W, LOCK_H, CombatHudStyle.HAIRLINE);
        g.fill(0, 0, LOCK_W, 1, accent);

        int statusW = Math.round(font.width(statusStr) * CombatHudStyle.FONT_SMALL);
        int distW = Math.round(font.width(distStr) * CombatHudStyle.FONT_SMALL);
        int rightX = LOCK_W - 6;
        CombatHudStyle.drawScaledString(g, font, statusStr, rightX - statusW, 4.5F, CombatHudStyle.FONT_SMALL, accent, false);
        CombatHudStyle.drawScaledString(g, font, distStr, rightX - statusW - 5 - distW, 4.5F,
                CombatHudStyle.FONT_SMALL, CombatHudStyle.TEXT_DIM, false);

        int maxNameW = Math.max(30, rightX - statusW - distW - 16);
        String clipped = NavalGuiTheme.shorten(font, targetName, maxNameW);
        int nameX = 6;
        if (clipped.startsWith("★")) {
            g.drawString(font, "★", nameX, 3, CombatHudStyle.ACCENT, false);
            g.drawString(font, clipped.substring(1), nameX + font.width("★") + 1, 3, CombatHudStyle.TEXT_MAIN, false);
        } else {
            g.drawString(font, clipped, nameX, 3, CombatHudStyle.TEXT_MAIN, false);
        }

        int bx = 6;
        int by = 14;
        int bw = LOCK_W - 12;
        g.fill(bx, by, bx + bw, by + 3, CombatHudStyle.TRACK_BG);
        int fw = Math.round(bw * Mth.clamp(progress, 0.0F, 1.0F));
        if (fw > 0) {
            g.fill(bx, by, bx + fw, by + 3, accent);
            g.fill(bx + fw - 1, by, bx + fw, by + 3, CombatHudStyle.ACCENT_TIP);
        }
    }

    private static void renderAlertBannerModule(GuiGraphics g, Font font, @Nullable MawsThreatSnapshot maws,
                                                long stealthRemaining, long now, int guiW, int guiH,
                                                boolean avoidBoss, boolean lockRendered,
                                                int lockLeft, int lockRight, int lockBottom, int lockConfigOffsetY) {
        String mawsText = maws != null
                ? Component.translatable("hud.piranport.combat.maws_alert", maws.distanceMeters()).getString() : null;
        String stealthText = stealthRemaining > 0L
                ? Component.translatable("hud.piranport.submarine.stealth_broken").getString() : null;
        int w = 0;
        int h = 0;
        if (mawsText != null) {
            w = Math.max(w, font.width(mawsText) + 20);
            h += ALERT_H;
        }
        if (stealthText != null) {
            w = Math.max(w, Math.max(76, font.width(stealthText) + 16));
            h += (h > 0 ? 3 : 0) + ALERT_H;
        }
        Placement base = resolvePlacement(HudModuleId.ALERT_BANNER, w, h, guiW, guiH);
        int minTop = 0;
        if (avoidBoss && lockRendered && base.anchor().ay() <= 0.01F && base.configOffsetY() >= lockConfigOffsetY) {
            int aRight = base.x() + Math.round(w * base.scale());
            if (base.x() < lockRight && aRight > lockLeft) {
                minTop = lockBottom + 4;
            }
        }
        Placement ap = resolveTopAvoidPlacement(HudModuleId.ALERT_BANNER, w, h, guiW, guiH, avoidBoss, minTop);
        int finalW = w;
        drawTransformed(g, ap, () -> {
            int cy = 0;
            if (mawsText != null) {
                boolean pulse = ((now / 4L) % 2L == 0L);
                drawMawsBanner(g, font, finalW, mawsText, pulse ? CombatHudStyle.DANGER : CombatHudStyle.WARN);
                cy += ALERT_H + 3;
            }
            if (stealthText != null) {
                boolean pulse = ((now / 5L) % 2L == 0L);
                int border = pulse ? CombatHudStyle.DANGER : CombatHudStyle.WARN;
                g.fill(0, cy, finalW, cy + ALERT_H, CombatHudStyle.DANGER_BG);
                CombatHudStyle.outline(g, 0, cy, finalW, ALERT_H, border);
                g.drawString(font, stealthText, (finalW - font.width(stealthText)) / 2, cy + 3,
                        pulse ? CombatHudStyle.DANGER_TEXT : CombatHudStyle.WARN, false);
                float frac = Mth.clamp((float) stealthRemaining / UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS, 0.0F, 1.0F);
                int fw = Math.round((finalW - 4) * frac);
                if (fw > 0) {
                    g.fill(2, cy + ALERT_H - 3, 2 + fw, cy + ALERT_H - 1, border);
                }
            }
        });
    }

    private static void drawMawsBanner(GuiGraphics g, Font font, int w, String text, int alertColor) {
        g.fill(0, 0, w, ALERT_H, CombatHudStyle.DANGER_BG);
        CombatHudStyle.outline(g, 0, 0, w, ALERT_H, alertColor);
        CombatHudStyle.drawTriangle(g, 9.0F, 4.0F, 6.0F, 10.5F, 12.0F, 10.5F, alertColor);
        g.flush();
        g.drawString(font, text, 15, 3, CombatHudStyle.DANGER_TEXT, false);
    }

    private static String sensorAlertText(DetectionAlertState state) {
        return Component.translatable(state == DetectionAlertState.LOCKED
                ? "hud.piranport.sensor.alert_locked"
                : "hud.piranport.sensor.alert_detected").getString();
    }

    private static void drawSensorAlertBadge(GuiGraphics g, Font font, DetectionAlertState state,
                                             String text, int w, long now) {
        boolean locked = state == DetectionAlertState.LOCKED;
        boolean pulse = locked && ((now / 6L) % 2L == 0L);
        int col = locked ? (pulse ? 0xFFFF5E5A : CombatHudStyle.DANGER) : CombatHudStyle.WARN;
        g.fill(0, 0, w, SENSOR_H, CombatHudStyle.PANEL_BG);
        CombatHudStyle.outline(g, 0, 0, w, SENSOR_H, CombatHudStyle.withAlpha(col, 156));
        g.fill(0, 0, 2, SENSOR_H, col);
        CombatHudStyle.drawTriangle(g, 8.0F, 3.5F, 5.2F, 9.5F, 10.8F, 9.5F, col);
        g.flush();
        g.drawString(font, text, 13, 3, locked ? CombatHudStyle.DANGER_TEXT : CombatHudStyle.WARN, false);
    }

    // 准星系统：左右极细弧条（左=当前槽装填/在空余油，右=锁定收敛）与右键开镜轻量水平光学分划刻尺。
    private static void renderCrosshairSystem(GuiGraphics g, Minecraft mc, Font font,
                                              PlayerRiggingSummary.SelfSummary self,
                                              @Nullable WeaponCombatSpec selectedSpec,
                                              float partialTick, long now, float cx, float cy) {
        var combat = self.combat();
        boolean locked = combat.lockedEntityId() >= 0;
        int lockCol;
        if (!locked) {
            lockCol = CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 200);
        } else if (combat.lockStatus() == LockStatus.OCCLUDED) {
            lockCol = CombatHudStyle.withAlpha(CombatHudStyle.DANGER, 232);
        } else if (combat.lockStatus() == LockStatus.OFF_ANGLE) {
            lockCol = CombatHudStyle.withAlpha(CombatHudStyle.OFF_ANGLE, 232);
        } else {
            lockCol = CombatHudStyle.withAlpha(CombatHudStyle.READY, 226);
        }

        if (ClientConfig.HUD_SHOW_CROSSHAIR_ARCS.get()) {
            int sel = combat.selectedSlot();
            float leftRatio = 0.0F;
            int leftColor = CombatHudStyle.withAlpha(CombatHudStyle.TEXT_DIM, 110);
            if (selectedSpec != null) {
                boolean airborne = selectedSpec.isAircraft() && combat.isAircraftSlotLocked(sel);
                boolean blocked = combat.isSlotBlocked(sel);
                boolean noAmmo = !airborne && !mc.player.getAbilities().instabuild && combat.isSlotNoAmmo(sel);
                if (airborne) {
                    leftRatio = aircraftFuelRatio(selectedSpec, combat.aircraftLiveFuelMb(sel));
                    leftColor = combat.aircraftFlightState(sel) == AircraftFlightState.RTB
                            ? CombatHudStyle.withAlpha(CombatHudStyle.WARN, 215)
                            : CombatHudStyle.withAlpha(CombatHudStyle.READY, 210);
                } else if (blocked || noAmmo) {
                    leftRatio = 1.0F;
                    leftColor = CombatHudStyle.withAlpha(CombatHudStyle.DANGER, 185);
                } else {
                    long end = combat.reloadEndTick(sel);
                    if (end > now) {
                        int total = combat.reloadDurationTicks(sel) > 0 ? combat.reloadDurationTicks(sel) : Math.max(1, selectedSpec.reloadTicks());
                        leftRatio = 1.0F - Mth.clamp((float) (end - now) / total, 0.0F, 1.0F);
                        leftColor = CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 218);
                    } else {
                        leftRatio = 1.0F;
                        leftColor = CombatHudStyle.withAlpha(CombatHudStyle.TEXT_MAIN, 168);
                    }
                }
            }
            float lockProgress = 0.0F;
            if (locked) {
                var appearance = ClientRiggingCache.appearance(mc.player.getId());
                WeaponCombatSpec refSpec = selectedSpec != null && (selectedSpec.isMainGun() || selectedSpec.isMissile())
                        ? selectedSpec : firstMainGun(appearance);
                LockSensorProfile sensor = new LockSensorProfile(
                        LockSensorProfile.OPTICAL_MAX_LOCK_RANGE, combat.sensorConvergeMultiplier(), false);
                lockProgress = refSpec != null ? refSpec.lockProgress(combat.accumulatedLockTicks(), sensor) : 1.0F;
                if (combat.lockStatus() == LockStatus.TRACKING && lockProgress < 0.99F) {
                    lockCol = CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 224);
                }
            }
            drawCrosshairArcs(g, cx, cy, leftRatio, leftColor, locked, lockProgress, lockCol);
        } else {
            float r = locked ? 11.0F : 9.0F;
            CombatHudStyle.drawCornerBrackets(g, cx, cy, r, r, 3.0F, lockCol);
        }

        if (RiggingZoomController.isZooming()) {
            drawZoomMilScale(g, font, cx, cy, g.guiWidth(),
                    RiggingZoomController.currentMultiplier(),
                    cachedClientOpticalRangeMeters(mc, partialTick),
                    ClientConfig.HUD_SHOW_ZOOM_RANGEFINDER_SCALE.get());
        }
        g.flush();
    }

    private static void drawCrosshairArcs(GuiGraphics g, float cx, float cy,
                                          float leftRatio, int leftColor,
                                          boolean showRight, float rightRatio, int rightColor) {
        float rIn = 20.5F;
        float rOut = 22.1F;
        double span = Math.toRadians(76.0);
        // 左侧弧自底（142°）顺时针爬升至顶（218°）。
        double leftBottom = Math.toRadians(142.0);
        CombatHudStyle.drawArcSector(g, cx, cy, rIn - 0.3F, rOut + 0.3F, leftBottom, leftBottom + span, 0x760A0C0E);
        if (leftRatio > 0.01F) {
            CombatHudStyle.drawArcSector(g, cx, cy, rIn, rOut, leftBottom, leftBottom + span * Mth.clamp(leftRatio, 0.0F, 1.0F), leftColor);
        }
        if (showRight) {
            // 右侧弧自底（+38°）逆时针爬升至顶（-38°）。
            double rightBottom = Math.toRadians(38.0);
            double rightTop = Math.toRadians(-38.0);
            CombatHudStyle.drawArcSector(g, cx, cy, rIn - 0.3F, rOut + 0.3F, rightTop, rightBottom, 0x760A0C0E);
            if (rightRatio > 0.01F) {
                double fillTop = rightBottom - span * Mth.clamp(rightRatio, 0.0F, 1.0F);
                CombatHudStyle.drawArcSector(g, cx, cy, rIn, rOut, fillTop, rightBottom, rightColor);
            }
        }
    }

    private static void drawZoomMilScale(GuiGraphics g, Font font, float cx, float cy, int guiW,
                                         double multiplier, int optDist, boolean showScaleLines) {
        if (showScaleLines) {
            float maxReach = Math.min(118.0F, guiW * 0.34F);
            float startX = 26.0F;
            int lineCol = CombatHudStyle.withAlpha(CombatHudStyle.TEXT_MAIN, 182);
            int dimCol = CombatHudStyle.withAlpha(CombatHudStyle.TEXT_MAIN, 112);
            int dark = 0x7E080A0C;
            if (maxReach > startX + 16.0F) {
                CombatHudStyle.drawOutlinedLine(g, cx - maxReach, cy, cx - startX, cy, 0.45F, dimCol, dark);
                CombatHudStyle.drawOutlinedLine(g, cx + startX, cy, cx + maxReach, cy, 0.45F, dimCol, dark);
                for (int i = 1; i <= 6; i++) {
                    float dx = startX + 2.0F + i * 14.5F;
                    if (dx > maxReach - 2.0F) break;
                    boolean major = (i % 2 == 0);
                    float th = major ? 4.8F : 2.5F;
                    int col = major ? lineCol : dimCol;
                    CombatHudStyle.drawOutlinedLine(g, cx - dx, cy - th, cx - dx, cy + th, 0.45F, col, dark);
                    CombatHudStyle.drawOutlinedLine(g, cx + dx, cy - th, cx + dx, cy + th, 0.45F, col, dark);
                }
                CombatHudStyle.drawOutlinedLine(g, cx - 3.2F, cy + 13.0F, cx + 3.2F, cy + 13.0F, 0.42F, dimCol, dark);
                CombatHudStyle.drawOutlinedLine(g, cx - 3.2F, cy + 22.0F, cx + 3.2F, cy + 22.0F, 0.42F, dimCol, dark);
                g.flush();
                for (int i = 2; i <= 6; i += 2) {
                    float dx = startX + 2.0F + i * 14.5F;
                    if (dx > maxReach - 2.0F) break;
                    String tick = String.valueOf(i * 5);
                    CombatHudStyle.drawCenteredScaledString(g, font, tick, cx - dx, cy + 6.5F, CombatHudStyle.FONT_MICRO, lineCol, true);
                    CombatHudStyle.drawCenteredScaledString(g, font, tick, cx + dx, cy + 6.5F, CombatHudStyle.FONT_MICRO, lineCol, true);
                }
            }
        }
        String zoomStr = String.format(Locale.ROOT, "%.1fx", multiplier);
        String optStr = optDist >= 0
                ? Component.translatable("hud.piranport.combat.optical_range", optDist).getString()
                : Component.translatable("hud.piranport.combat.optical_range_none").getString();
        int zw = Math.round(font.width(zoomStr) * CombatHudStyle.FONT_SMALL);
        int ow = Math.round(font.width(optStr) * CombatHudStyle.FONT_SMALL);
        int totalW = zw + 6 + ow;
        int lx = Math.round(cx - totalW * 0.5F);
        int ly = Math.round(cy + (showScaleLines ? 29.0F : 16.0F));
        g.fill(lx - 4, ly - 2, lx + totalW + 4, ly + 8, CombatHudStyle.PANEL_BG);
        CombatHudStyle.outline(g, lx - 4, ly - 2, totalW + 8, 10, CombatHudStyle.HAIRLINE);
        CombatHudStyle.drawScaledString(g, font, zoomStr, lx, ly + 0.5F, CombatHudStyle.FONT_SMALL, CombatHudStyle.ACCENT, false);
        CombatHudStyle.drawScaledString(g, font, optStr, lx + zw + 6, ly + 0.5F, CombatHudStyle.FONT_SMALL, CombatHudStyle.TEXT_MAIN, false);
    }

    // 3D->HUD 空间投影标尺：锁定目标矢量菱形（收敛微缩）、主炮空心提前量环 + 短虚引导线、深弹预测环与 MK-10 防空框。
    private static void renderWorldProjectedMarkers(GuiGraphics g, Minecraft mc, Font font,
                                                    PlayerRiggingSummary.SelfSummary self,
                                                    PlayerRiggingSummary.AppearanceSnapshot appearance,
                                                    @Nullable WeaponCombatSpec selectedSpec,
                                                    RiggingSensorSnapshotPayload sensorSnap,
                                                    float partialTick, long localNow, int guiW, int guiH) {
        var combat = self.combat();
        boolean lockedOccluded = combat.lockStatus() == LockStatus.OCCLUDED
                || ClientRiggingCache.isLockedEntityOccluded(combat.lockedEntityId());
        Entity locked = combat.lockedEntityId() >= 0 ? mc.level.getEntity(combat.lockedEntityId()) : null;

        if (locked != null && locked.isAlive() && !lockedOccluded) {
            Vec3 center = locked.getPosition(partialTick).add(0.0, locked.getBbHeight() * 0.5, 0.0);
            CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(center, guiW, guiH);
            if (marker != null) {
                WeaponCombatSpec refSpec = selectedSpec != null && selectedSpec.isMainGun()
                        ? selectedSpec : firstMainGun(appearance);
                LockSensorProfile hudSensor = new LockSensorProfile(
                        LockSensorProfile.OPTICAL_MAX_LOCK_RANGE, combat.sensorConvergeMultiplier(), false);
                float progress = refSpec != null ? refSpec.lockProgress(combat.accumulatedLockTicks(), hudSensor) : 1.0F;
                LockStatus status = combat.lockStatus();
                int color = status == LockStatus.OFF_ANGLE ? CombatHudStyle.withAlpha(CombatHudStyle.OFF_ANGLE, 238)
                        : (progress >= 0.99F ? CombatHudStyle.withAlpha(CombatHudStyle.READY, 238)
                        : CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 240));
                int distMeters = (int) Math.round(mc.player.getEyePosition(partialTick).distanceTo(center));
                if (marker.inScreen()) {
                    float tx = marker.screenX();
                    float ty = marker.screenY();
                    float diamondR = Mth.lerp(Mth.clamp(progress, 0.0F, 1.0F), 12.0F, 8.0F);
                    CombatHudStyle.drawOutlinedDiamond(g, tx, ty, diamondR, color, status == LockStatus.OFF_ANGLE);

                    // 仅在主炮通道绘制低伸炮弹提前量环（选中鱼雷槽时严禁误显示主炮提前点）。
                    if (status == LockStatus.TRACKING && selectedSpec != null && selectedSpec.isMainGun()) {
                        Vec3 obsVel = new Vec3(locked.getX() - locked.xo, locked.getY() - locked.yo, locked.getZ() - locked.zo);
                        if (obsVel.horizontalDistanceSqr() > 0.0016) {
                            var solved = BallisticFcsSolver.solveLowArcLead(
                                    mc.player.getEyePosition(partialTick), center, obsVel,
                                    selectedSpec.muzzleSpeed(), selectedSpec.gravity());
                            if (solved.solvable() && solved.aimPoint().distanceToSqr(center) > 0.25) {
                                CombatHudProjection.ScreenPos lead = CombatHudProjection.project(solved.aimPoint(), guiW, guiH);
                                if (lead != null) {
                                    float lx = lead.x();
                                    float ly = lead.y();
                                    drawDashedGuide(g, tx, ty, lx, ly, diamondR + 2.0F, 5.5F);
                                    CombatHudStyle.drawArcSector(g, lx, ly, 3.6F, 5.3F, 0.0, Math.PI * 2.0, CombatHudStyle.OUTLINE_DARK);
                                    CombatHudStyle.drawArcSector(g, lx, ly, 4.0F, 4.9F, 0.0, Math.PI * 2.0, CombatHudStyle.TEXT_MAIN);
                                    CombatHudStyle.drawArcSector(g, lx, ly, 0.0F, 1.2F, 0.0, Math.PI * 2.0, CombatHudStyle.ACCENT);
                                }
                            }
                        }
                    }
                    g.flush();
                    String distStr = distMeters + "m";
                    CombatHudStyle.drawCenteredScaledString(g, font, distStr, tx, ty + diamondR + 3.0F,
                            CombatHudStyle.FONT_SMALL, color, true);
                    String lockKey = "[" + shortKeyName(ModClientEvents.LOCK_TARGET_KEY) + "]";
                    float kw = font.width(lockKey) * CombatHudStyle.FONT_MICRO;
                    CombatHudStyle.drawScaledString(g, font, lockKey, tx - diamondR - 2.5F - kw, ty - 2.5F,
                            CombatHudStyle.FONT_MICRO, CombatHudStyle.withAlpha(CombatHudStyle.TEXT_MAIN, 195), true);
                } else {
                    drawEdgeBearingArrow(g, font, marker.edgeX(), marker.edgeY(), marker.edgeAngleRad(),
                            distMeters, color, false, guiW, guiH);
                }
            }
        } else if (locked == null) {
            RiggingSensorSnapshotPayload.BvrLockSnapshot bvr = resolveActiveBvrLock(combat, sensorSnap, localNow);
            if (bvr != null) {
                CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(
                        new Vec3(bvr.x(), bvr.y(), bvr.z()), guiW, guiH);
                if (marker != null && !(marker.inFront() && marker.inScreen())) {
                    int color = bvr.status() == LockStatus.OFF_ANGLE
                            ? CombatHudStyle.withAlpha(CombatHudStyle.OFF_ANGLE, 238) : CombatHudStyle.BVR_COLOR;
                    drawEdgeBearingArrow(g, font, marker.edgeX(), marker.edgeY(), marker.edgeAngleRad(),
                            bvr.distanceMeters(), color, true, guiW, guiH);
                }
            }
        }

        // 深水炸弹落水/触地矢量预测环（按客户端 tick 缓存射线）。
        if (selectedSpec != null && selectedSpec.isDepthCharge()) {
            long worldTick = mc.level.getGameTime();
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
                    float sx = screen.x();
                    float sy = screen.y();
                    int ringColor = cachedDepthChargeWater
                            ? CombatHudStyle.WATER_BRACKET : CombatHudStyle.withAlpha(CombatHudStyle.WARN, 232);
                    CombatHudStyle.drawArcSector(g, sx, sy, 5.9F, 8.1F, 0.0, Math.PI * 2.0, CombatHudStyle.OUTLINE_DARK);
                    CombatHudStyle.drawArcSector(g, sx, sy, 6.4F, 7.6F, 0.0, Math.PI * 2.0, ringColor);
                    CombatHudStyle.drawOutlinedLine(g, sx - 2.0F, sy, sx + 2.0F, sy, 0.45F, ringColor, CombatHudStyle.OUTLINE_DARK);
                    CombatHudStyle.drawOutlinedLine(g, sx, sy - 2.0F, sx, sy + 2.0F, 0.45F, ringColor, CombatHudStyle.OUTLINE_DARK);
                    g.flush();
                    String rangeStr = Math.round(mc.player.position().distanceTo(cachedDepthChargeImpact)) + "m";
                    CombatHudStyle.drawCenteredScaledString(g, font, rangeStr, sx, sy + 10.0F,
                            CombatHudStyle.FONT_SMALL, ringColor, true);
                }
            }
        }

        // MK-10 高威胁空中目标拦截角标。
        if (ClientConfig.SHOW_MK10_THREAT_HIGHLIGHT.get() && selectedSpec != null && selectedSpec.isAntiAirMissile()
                && combat.mk10ThreatEntityId() >= 0 && combat.mk10ThreatEntityId() != combat.lockedEntityId()) {
            Entity threat = mc.level.getEntity(combat.mk10ThreatEntityId());
            if (threat != null && threat.isAlive()) {
                Vec3 center = threat.getPosition(partialTick).add(0.0, threat.getBbHeight() * 0.5, 0.0);
                CombatHudProjection.ProjectedMarker marker = CombatHudProjection.projectAny(center, guiW, guiH);
                if (marker != null && marker.inScreen()) {
                    float tx = marker.screenX();
                    float ty = marker.screenY();
                    int distMeters = (int) Math.round(mc.player.getEyePosition(partialTick).distanceTo(center));
                    int color = CombatHudStyle.withAlpha(CombatHudStyle.READY, 238);
                    CombatHudStyle.drawCornerBrackets(g, tx, ty, 10.0F, 10.0F, 4.0F, color);
                    g.flush();
                    String tag = Component.translatable("hud.piranport.combat.mk10_threat", distMeters).getString();
                    CombatHudStyle.drawCenteredScaledString(g, font, tag, tx, ty + 12.5F,
                            CombatHudStyle.FONT_SMALL, color, true);
                }
            }
        }
    }

    private static void drawDashedGuide(GuiGraphics g, float x0, float y0, float x1, float y1, float trimStart, float trimEnd) {
        float dist = (float) Math.hypot(x1 - x0, y1 - y0);
        if (dist <= trimStart + trimEnd + 3.0F) return;
        float tStart = trimStart / dist;
        float tEnd = 1.0F - trimEnd / dist;
        int dashes = Math.clamp((int) ((dist - trimStart - trimEnd) / 6.0F), 2, 6);
        int lineCol = CombatHudStyle.withAlpha(CombatHudStyle.TEXT_MAIN, 128);
        for (int i = 0; i < dashes; i++) {
            float u0 = Mth.lerp((float) i / dashes, tStart, tEnd);
            float u1 = Mth.lerp((i + 0.55F) / dashes, tStart, tEnd);
            CombatHudStyle.drawOutlinedLine(g, Mth.lerp(u0, x0, x1), Mth.lerp(u0, y0, y1),
                    Mth.lerp(u1, x0, x1), Mth.lerp(u1, y0, y1), 0.4F, lineCol, 0x6A0A0C0E);
        }
    }

    // 被动探测四角括号框标（严格读取服务端上次 LOS 验证通过时的坐标与距离，绝不泄漏墙后移动）。
    private static void renderPassiveContactBrackets(GuiGraphics g, Minecraft mc, Font font,
                                                     PlayerRiggingSummary.SelfSummary self,
                                                     RiggingSensorSnapshotPayload sensorSnap) {
        if (sensorSnap.contacts().isEmpty() || mc.level == null) return;
        boolean showSonar = ClientConfig.SHOW_SONAR_UNDERWATER_CONTACTS.get()
                && (!ClientConfig.SONAR_CONTACTS_REQUIRE_FIRE_CONTROL.get() || self.fireControlActive());
        boolean showRadar = ClientConfig.SHOW_RADAR_SURFACE_CONTACTS.get()
                && (!ClientConfig.RADAR_CONTACTS_REQUIRE_FIRE_CONTROL.get() || self.fireControlActive());
        if (!showSonar && !showRadar) return;

        int lockedId = self.fireControlActive() ? self.combat().lockedEntityId() : -1;
        int guiW = g.guiWidth();
        int guiH = g.guiHeight();

        for (var contact : sensorSnap.contacts()) {
            if (contact.entityId() == lockedId) continue;
            boolean sonar = contact.medium() == SensorMedium.SONAR_UNDERWATER;
            if (sonar && !showSonar) continue;
            if (!sonar && !showRadar) continue;
            FactionDisposition disp = contact.disposition();
            if (disp == FactionDisposition.NEUTRAL && !ClientConfig.SHOW_NEUTRAL_CONTACTS.get()) continue;
            if (disp == FactionDisposition.FRIENDLY && !ClientConfig.SHOW_FRIENDLY_CONTACTS.get()) continue;
            if (disp == FactionDisposition.PASSIVE && !ClientConfig.SHOW_PASSIVE_WILDLIFE_CONTACTS.get()) continue;

            Entity entity = mc.level.getEntity(contact.entityId());
            if (entity == null || !entity.isAlive()) continue;
            Vec3 verifiedCenter = new Vec3(contact.x(), contact.y(), contact.z());
            CombatHudProjection.ScreenPos pos = CombatHudProjection.project(verifiedCenter, guiW, guiH);
            if (pos == null) continue;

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
                    if (sonar) yield CombatHudStyle.WATER_BRACKET;
                    AbyssalTier tier = AbyssalTier.fromByte(contact.abyssalTier());
                    yield tier != null ? tier.radarBracketColor() : CombatHudStyle.withAlpha(CombatHudStyle.ACCENT, 238);
                }
                case NEUTRAL -> NEUTRAL_BRACKET_COLOR;
                case FRIENDLY -> FRIENDLY_BRACKET_COLOR;
                case PASSIVE -> PASSIVE_BRACKET_COLOR;
            };
            float ix = pos.x();
            float iy = pos.y();
            CombatHudStyle.drawCornerBrackets(g, ix, iy, halfBoxW, halfBoxH, 3.2F, color);
            g.flush();
            if (contact.flagship()) {
                CombatHudStyle.drawCenteredScaledString(g, font, "★", ix, iy - halfBoxH - 8.0F,
                        CombatHudStyle.FONT_SMALL, CombatHudStyle.ACCENT, true);
            }
            CombatHudStyle.drawCenteredScaledString(g, font, contact.distanceMeters() + "m",
                    ix, iy + halfBoxH + 2.5F, CombatHudStyle.FONT_SMALL, color, true);
        }
    }

    private static void renderTransformHoldBar(GuiGraphics g, Font font, int cx, int cy, boolean transformed, float progress) {
        String label = Component.translatable(transformed
                ? "hud.piranport.rigging.holding_detransform"
                : "hud.piranport.rigging.holding_transform").getString();
        int barW = Math.max(76, Math.round(font.width(label) * CombatHudStyle.FONT_SMALL) + 14);
        int bx = cx - barW / 2;
        int accent = transformed ? CombatHudStyle.WARN : CombatHudStyle.ACCENT;
        g.fill(bx, cy, bx + barW, cy + 15, CombatHudStyle.PANEL_BG_DARK);
        CombatHudStyle.outline(g, bx, cy, barW, 15, CombatHudStyle.HAIRLINE);
        g.fill(bx, cy, bx + barW, cy + 1, accent);
        CombatHudStyle.drawCenteredScaledString(g, font, label, cx, cy + 3.5F,
                CombatHudStyle.FONT_SMALL, CombatHudStyle.TEXT_MAIN, false);
        g.fill(bx + 3, cy + 11, bx + barW - 3, cy + 13, CombatHudStyle.TRACK_BG);
        int fw = Math.round((barW - 6) * Mth.clamp(progress, 0.0F, 1.0F));
        if (fw > 0) {
            g.fill(bx + 3, cy + 11, bx + 3 + fw, cy + 13, accent);
        }
    }

    private static void drawEdgeBearingArrow(GuiGraphics g, Font font, float edgeX, float edgeY, float angleRad,
                                             int distanceMeters, int color, boolean hollow, int guiW, int guiH) {
        CombatHudStyle.drawBearingArrow(g, edgeX, edgeY, angleRad, color, hollow);
        g.flush();
        String distStr = distanceMeters + "m";
        int dw = Math.round(font.width(distStr) * CombatHudStyle.FONT_SMALL);
        int tx = Math.clamp((int) Math.round(edgeX - Math.cos(angleRad) * 14.5) - dw / 2, 4, Math.max(4, guiW - dw - 4));
        int ty = Math.clamp((int) Math.round(edgeY - Math.sin(angleRad) * 13.5) - 3, 4, Math.max(4, guiH - 10));
        CombatHudStyle.drawScaledString(g, font, distStr, tx, ty, CombatHudStyle.FONT_SMALL, color, true);
    }

    // 准星命中确认反馈：白=普通、灰银=过穿、信号琥珀=AP 穿甲、朱砂红=击沉双叉。
    private static void renderHitmarker(GuiGraphics g, float cx, float cy, long localGameTime) {
        byte kind = CombatHudProjection.activeHitKind(localGameTime);
        if (kind < 0) return;
        float alpha = CombatHudProjection.hitAlpha(localGameTime);
        boolean kill = kind == RiggingHitFeedbackPayload.HIT_KILL;
        int base = kill ? CombatHudStyle.DANGER
                : kind == RiggingHitFeedbackPayload.HIT_AP_PENETRATION ? CombatHudStyle.ACCENT
                : kind == RiggingHitFeedbackPayload.HIT_OVERPENETRATION ? CombatHudStyle.TEXT_DIM
                : CombatHudStyle.TEXT_MAIN;
        int color = CombatHudStyle.withAlphaMul(base, alpha);
        int dark = CombatHudStyle.withAlphaMul(CombatHudStyle.OUTLINE_DARK, alpha);
        float r0 = 4.6F;
        float r1 = kill ? 9.8F : 7.8F;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                CombatHudStyle.drawOutlinedLine(g, cx + sx * r0, cy + sy * r0, cx + sx * r1, cy + sy * r1, 0.58F, color, dark);
                if (kill) {
                    CombatHudStyle.drawOutlinedLine(g, cx + sx * (r0 + 2.2F), cy + sy * (r0 + 0.2F),
                            cx + sx * (r1 + 1.8F), cy + sy * (r1 - 0.2F), 0.45F, color, dark);
                }
            }
        }
        g.flush();
    }

    private static @Nullable RiggingSensorSnapshotPayload.BvrLockSnapshot resolveActiveBvrLock(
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

    // 客户端本地光学测距：在首个未加载区块边界截断射线，实体取真实包围盒交点，绝不泄漏服务端超视距信息。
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

    private static float aircraftFuelRatio(WeaponCombatSpec spec, int liveFuelMb) {
        int cap = EquipmentDefinitions.find(spec.equipmentId())
                .map(EquipmentDefinition::fuelCapacity)
                .filter(c -> c > 0)
                .orElse(AircraftCombatSpec.FUEL_CAPACITY_MB);
        return Mth.clamp(liveFuelMb / (float) cap, 0.0F, 1.0F);
    }

    static int shellTint(ShellType shell) {
        return switch (shell) {
            case HE -> CombatHudStyle.SHELL_HE;
            case AP -> CombatHudStyle.SHELL_AP;
            case AA -> CombatHudStyle.SHELL_AA;
        };
    }

    private static String firstCodePoint(String text) {
        if (text == null || text.isEmpty()) return "";
        return new String(Character.toChars(text.codePointAt(0)));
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

    private static @Nullable WeaponCombatSpec resolveSlotSpec(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return null;
        return appearance.weaponModels().get(slot).flatMap(WeaponCombatCatalog::find).orElse(null);
    }

    private static ItemStack resolveWeaponIcon(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return ItemStack.EMPTY;
        Optional<ResourceLocation> id = appearance.weaponModels().get(slot);
        return id.map(model -> WEAPON_ICON_CACHE.computeIfAbsent(model, EquipmentRules::create)).orElse(ItemStack.EMPTY);
    }

    private static @Nullable WeaponCombatSpec firstMainGun(PlayerRiggingSummary.AppearanceSnapshot appearance) {
        for (Optional<ResourceLocation> id : appearance.weaponModels()) {
            WeaponCombatSpec spec = id.flatMap(WeaponCombatCatalog::find).orElse(null);
            if (spec != null && spec.isMainGun()) return spec;
        }
        return null;
    }
}
