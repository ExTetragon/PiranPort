package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.rigging.PlayerRiggingSurvivalController;
import com.lex0v0.piranport.rigging.ShipSurfaceNavigation;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.hud.CombatHudProjection;
import com.lex0v0.piranport.client.gui.hud.RiggingHudOverlay;
import com.lex0v0.piranport.client.gui.hud.TacticalWheelOverlay;
import com.lex0v0.piranport.client.render.abyssal.AbyssalShipEntityRenderer;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationManager;
import com.lex0v0.piranport.client.render.rigging.RiggingGeoRenderer;
import com.lex0v0.piranport.client.render.rigging.ShipgirlBodyRenderer;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.payload.OpenRiggingMenuPayload;
import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import com.lex0v0.piranport.network.payload.RiggingTransformActionPayload;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

// 客户端快捷键（开舰装/变身/射控）、连发与数字键选槽、3D 投影矩阵采集、本地水面航行物理推进与离场缓存清理。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ClientRiggingEvents {
    private static final int HOLD_FIRE_INTERVAL_TICKS = 4;
    private static final int TRANSFORM_HOLD_TICKS = 16;
    private static boolean lastSentSurfaceSprint;
    private static byte lastSentSubmarineMask;
    private static boolean needSubmarineMaskResync;
    private static boolean attackHeld;
    private static int holdFireTicks;
    private static int rKeyHoldTicks;
    private static boolean rKeyHoldTriggered;
    private static boolean rKeyWasDown;

    private ClientRiggingEvents() {}

    public static boolean isTransformHoldActive() {
        return rKeyWasDown && !rKeyHoldTriggered && rKeyHoldTicks >= 2;
    }

    public static float transformHoldProgress() {
        if (!isTransformHoldActive()) return 0.0F;
        return Math.clamp((float) rKeyHoldTicks / (float) TRANSFORM_HOLD_TICKS, 0.0F, 1.0F);
    }

    // 在原版 handleKeybinds() 之前截获指南快捷键及射控态/Tab 战术轮盘开启时的数字键 1–6。
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) return;
        while (ModClientEvents.OPEN_GUIDE_KEY.consumeClick()) {
            com.lex0v0.piranport.client.gui.screen.HarborGuideScreen.open(null);
        }
        if (!mc.player.isAlive() || mc.player.isSpectator()) return;
        var self = ClientRiggingCache.self();
        if (!self.fireControlActive() && !TacticalWheelOverlay.isActive()) return;
        int visibleSlots = Math.min(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS,
                self.shipSize().map(s -> s.weapons()).orElse(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS));
        for (int i = 0; i < visibleSlots; i++) {
            boolean pressed = false;
            while (mc.options.keyHotbarSlots[i].consumeClick()) {
                pressed = true;
            }
            if (pressed) {
                PacketDistributor.sendToServer(RiggingCombatActionPayload.selectSlot(i));
            }
        }
    }

    // 采集世界渲染末尾的相机与投影矩阵：变身态即更新，供声呐水下框标、BVR 贴边箭头与锁定菱形实时投影。
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (!ClientRiggingCache.self().transformed()) return;
        CombatHudProjection.updateCamera(
                event.getModelViewMatrix(),
                event.getProjectionMatrix(),
                event.getCamera().getPosition());
    }

    // 每渲染帧起始推进战术轮盘与放大状态，保证 FOV、游标与鼠标转向在同一帧内消费一致状态。
    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        TacticalWheelOverlay.onRenderFramePre(mc);
        if (!TacticalWheelOverlay.isActive()) {
            RiggingZoomController.onRenderFramePre(mc);
        }
    }

    // 射控态第一人称按住右键固定档位平滑 FOV 放大（叠乘在既有速度 FOV 修正之上）。
    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        RiggingZoomController.onComputeFov(event);
    }

    // 零 Mixin 视角锁定与放大灵敏度同步：Tab 轮盘开启时反解灵敏度公式使视角纹丝不动，否则走开镜灵敏度曲线。
    @SubscribeEvent
    public static void onCalculatePlayerTurn(CalculatePlayerTurnEvent event) {
        if (TacticalWheelOverlay.isActive()) {
            event.setMouseSensitivity(-1.0 / 3.0);
            event.setCinematicCameraEnabled(false);
            return;
        }
        RiggingZoomController.onCalculatePlayerTurn(event);
    }

    // 装备有效声呐且在水下时，无光影环境下适度放宽水下雾距（上限受声呐档与有效视距共同约束；仅实际放宽时取消事件）。
    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.WATER) return;
        if (!ClientConfig.ENABLE_SONAR_UNDERWATER_FOG_RELAX.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ClientRiggingCache.self().transformed()) return;
        int sonars = ClientRiggingCache.sensorSnapshot().activeSonarCount();
        if (sonars <= 0) return;
        double sonarRange = ClientRiggingCache.sensorSnapshot().maxUnderwaterLockRange();
        if (sonarRange <= 0.0) {
            sonarRange = EquipmentSurvivalMath.sensorProfile(0, sonars).maxUnderwaterLockRange();
        }
        if (sonarRange <= 0.0) return;
        double renderCap = Math.max(16.0, mc.options.getEffectiveRenderDistance() * 16.0);
        float desiredFar = (float) Math.min(sonarRange, renderCap);
        if (desiredFar <= event.getFarPlaneDistance() + 0.5F) return;
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), -4.0F));
        event.setFarPlaneDistance(desiredFar);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean canAct = mc.screen == null && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator();

        while (ModClientEvents.OPEN_RIGGING_KEY.consumeClick()) {
            if (canAct) {
                PacketDistributor.sendToServer(new OpenRiggingMenuPayload(ClientRiggingCache.lastMenuTab()));
            }
        }

        // 共用 R 键（短按切换射控 / 长按 0.8s 变身与解除变身，蓄力满格瞬间立刻触发，绝不误吃 10s 冷却）：
        while (ModClientEvents.TOGGLE_FIRE_CONTROL_KEY.consumeClick()) {
            // 排空原版点击队列，由下方连续物理按住状态机精确区分短按与长按。
        }
        boolean rDown = canAct && !TacticalWheelOverlay.isActive()
                && TacticalWheelOverlay.isKeyPhysicallyDown(mc, ModClientEvents.TOGGLE_FIRE_CONTROL_KEY);
        if (rDown) {
            rKeyWasDown = true;
            if (!rKeyHoldTriggered) {
                rKeyHoldTicks++;
                if (rKeyHoldTicks >= TRANSFORM_HOLD_TICKS) {
                    rKeyHoldTriggered = true;
                    var curSelf = ClientRiggingCache.self();
                    PacketDistributor.sendToServer(curSelf.transformed()
                            ? RiggingTransformActionPayload.exitTransform()
                            : RiggingTransformActionPayload.enterTransform());
                }
            }
        } else {
            if (rKeyWasDown && !rKeyHoldTriggered && canAct && !TacticalWheelOverlay.isActive()) {
                var curSelf = ClientRiggingCache.self();
                if (curSelf.transformed()) {
                    PacketDistributor.sendToServer(curSelf.fireControlActive()
                            ? RiggingTransformActionPayload.exitFireControl()
                            : RiggingTransformActionPayload.enterFireControl());
                } else if (curSelf.hasCore() && mc.player != null) {
                    String keyName = ModClientEvents.TOGGLE_FIRE_CONTROL_KEY.getTranslatedKeyMessage().getString();
                    mc.player.displayClientMessage(
                            net.minecraft.network.chat.Component.translatable("message.piranport.rigging.hold_to_transform", keyName), true);
                }
            }
            rKeyWasDown = false;
            rKeyHoldTicks = 0;
            rKeyHoldTriggered = false;
        }

        while (ModClientEvents.LOCK_TARGET_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().fireControlActive() && !TacticalWheelOverlay.isActive()) {
                PacketDistributor.sendToServer(RiggingCombatActionPayload.toggleLock());
            }
        }

        var self = ClientRiggingCache.self();
        if (attackHeld && canAct && self.fireControlActive() && !TacticalWheelOverlay.isActive()
                && mc.options.keyAttack.isDown()
                && !isSelectedMissileSlot(mc, self.combat().selectedSlot())) {
            holdFireTicks++;
            if (holdFireTicks >= HOLD_FIRE_INTERVAL_TICKS) {
                holdFireTicks = 0;
                int expectedSlot = self.combat().selectedSlot();
                boolean forceFree = isAltPhysicallyDown(mc);
                PacketDistributor.sendToServer(forceFree
                        ? RiggingCombatActionPayload.fireFreeHold(expectedSlot)
                        : RiggingCombatActionPayload.fireHold(expectedSlot));
            }
        } else if (!mc.options.keyAttack.isDown() || !canAct || !self.fireControlActive()
                || TacticalWheelOverlay.isActive()
                || isSelectedMissileSlot(mc, self.combat().selectedSlot())) {
            attackHeld = false;
            holdFireTicks = 0;
        }
        RiggingZoomController.tickSafety(mc);
        if (mc.level != null && !mc.isPaused()) {
            RiggingAnimationManager.tickLevel(mc.level);
        }
    }

    // 射控态或轮盘开启且无打开界面时截断原版左键（开火/防误触）与原版右键（改由 RiggingZoomController 接管）。
    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return;
        if (TacticalWheelOverlay.isActive()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (event.isUseItem() && RiggingZoomController.shouldBlockVanillaUseItem(mc)) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (!ClientRiggingCache.self().fireControlActive()) return;

        if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            int expectedSlot = ClientRiggingCache.self().combat().selectedSlot();
            if (!attackHeld) {
                attackHeld = !isSelectedMissileSlot(mc, expectedSlot);
                holdFireTicks = 0;
                boolean forceFree = isAltPhysicallyDown(mc);
                PacketDistributor.sendToServer(forceFree
                        ? RiggingCombatActionPayload.fireFree(expectedSlot)
                        : RiggingCombatActionPayload.fire(expectedSlot));
            }
            return;
        }
        if (event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (event.isPickBlock() && ModClientEvents.LOCK_TARGET_KEY.same(event.getKeyMapping())) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private static boolean isAltPhysicallyDown(Minecraft mc) {
        long window = mc.getWindow().getWindow();
        return GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS;
    }

    // 射控态且无打开界面时接管鼠标滚轮切换可用武器槽，退出射控立刻归还原版快捷栏。
    private static boolean isSelectedMissileSlot(Minecraft mc, int selectedSlot) {
        if (mc.player == null || selectedSlot < 0) return false;
        var models = ClientRiggingCache.appearance(mc.player.getId()).weaponModels();
        if (selectedSlot >= models.size()) return false;
        return models.get(selectedSlot).flatMap(WeaponCombatCatalog::find)
                .map(spec -> spec.isMissile() || spec.isAircraft()).orElse(false);
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return;
        if (!ClientRiggingCache.self().fireControlActive() && !TacticalWheelOverlay.isActive()) return;
        double delta = event.getScrollDeltaY();
        if (Math.abs(delta) <= 1.0E-4) return;
        event.setCanceled(true);
        PacketDistributor.sendToServer(delta > 0.0
                ? RiggingCombatActionPayload.stepSlotPrev()
                : RiggingCombatActionPayload.stepSlotNext());
    }

    // 潜艇独立潜航预算未耗尽时同步阻止客户端本地氧条扣减，避免服务端同步间隙气泡闪烁或递减。
    @SubscribeEvent
    public static void onLocalLivingBreathe(LivingBreatheEvent event) {
        Minecraft mc = Minecraft.getInstance();
        var entity = event.getEntity();
        if (mc.player != entity || !entity.level().isClientSide) return;
        var self = ClientRiggingCache.self();
        if (self.transformed() && self.shipType().orElse(null) == ShipType.SUBMARINE && self.diveTicksRemaining() > 0) {
            event.setCanBreathe(true);
            event.setConsumeAirAmount(0);
            event.setRefillAirAmount(entity.getMaxAirSupply());
        }
    }

    // 射控态已接管原版左右键，第一人称同步隐藏左右手与手持物品，退出射控立刻恢复。
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator()) return;
        if (ClientRiggingCache.self().fireControlActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderArm(RenderArmEvent event) {
        ShipgirlBodyRenderer.onRenderArm(event);
    }

    // 零反射双缓冲采集当前帧 Boss 血条底边高度，供顶部锚定的锁定条与告警横幅自动下移避让。
    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        RiggingHudOverlay.beginGuiFrame();
    }

    @SubscribeEvent
    public static void onBossEventProgress(CustomizeGuiOverlayEvent.BossEventProgress event) {
        if (!event.isCanceled()) {
            RiggingHudOverlay.recordBossBarBottom(event.getY() + event.getIncrement());
        }
    }

    // 潜艇独立潜航预算未耗尽时隐藏原版水下氧气气泡栏；射控态取消原版快捷栏选中方框（保留栏位与物品）并隐藏选中物品名提示。
    @SubscribeEvent
    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        var self = ClientRiggingCache.self();
        if (VanillaGuiLayers.AIR_LEVEL.equals(event.getName())) {
            if (self.transformed() && self.shipType().orElse(null) == ShipType.SUBMARINE && self.diveTicksRemaining() > 0) {
                event.setCanceled(true);
            }
            return;
        }
        if (!self.fireControlActive() || mc.player.isSpectator() || mc.options.hideGui) {
            return;
        }
        if (VanillaGuiLayers.SELECTED_ITEM_NAME.equals(event.getName())) {
            event.setCanceled(true);
            return;
        }
        if (VanillaGuiLayers.HOTBAR.equals(event.getName())) {
            event.setCanceled(true);
            RiggingHudOverlay.renderHotbarWithoutSelection(event.getGuiGraphics(), mc, event.getPartialTick());
        }
    }

    // 仅在潜艇进入水下潜航态时接管方向、跳跃与潜行分量：水面上保留原版潜行键与所有水面舰一致，水下则独占设定下潜键且杜绝与原版潜行叠加。
    @SubscribeEvent
    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        var player = event.getEntity();
        if (mc.player != player || !player.level().isClientSide) return;
        var self = ClientRiggingCache.self();
        if (!self.transformed() || self.shipType().orElse(null) != ShipType.SUBMARINE) {
            ClientRiggingCache.clearLocalSurfaceNavigationState();
            return;
        }
        boolean sprintHeld = mc.options.keySprint.isDown() || player.isSprinting();
        byte mask = mc.screen == null ? sampleSubmarineInputMask(mc, sprintHeld) : 0;
        boolean wantDive = (mask & ShipSurfaceNavigation.SUB_INPUT_DIVE) != 0;
        ClientRiggingCache.setLocalSubmarineWantDive(wantDive);
        boolean jumpKeyDown = mc.screen == null && mc.options.keyJump.isDown();
        if (!ShipSurfaceNavigation.isSubmarineSubmergedNavigable(player, ShipType.SUBMARINE, wantDive)) {
            if (!jumpKeyDown) {
                ClientRiggingCache.setSuppressLocalSurfaceJumpUntilRelease(false);
            }
            return;
        }
        if (jumpKeyDown) {
            ClientRiggingCache.setSuppressLocalSurfaceJumpUntilRelease(true);
        }
        var input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    // 在原版 Player#tick() 之前落实潜艇姿态锁，阻止本 tick 原版 updateSwimming() 按疾跑切换 0.6 高游泳姿势。
    @SubscribeEvent
    public static void onLocalPlayerTickPre(PlayerTickEvent.Pre event) {
        var player = event.getEntity();
        if (!player.level().isClientSide) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player) return;
        var self = ClientRiggingCache.self();
        ShipType shipType = self.transformed() ? self.shipType().orElse(null) : null;
        int diveRem = shipType == ShipType.SUBMARINE ? self.diveTicksRemaining() : 0;
        PlayerRiggingSurvivalController.syncSubmarinePoseLock(player, shipType, diveRem);
    }

    // 本地玩家水面航行与潜艇六向中性浮力推进：仅在输入状态变化沿或跨维首帧同步服务端，绝不每 tick 刷包。
    @SubscribeEvent
    public static void onLocalPlayerTick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!player.level().isClientSide) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player) return;
        var self = ClientRiggingCache.self();
        if (!self.transformed() || self.shipType().isEmpty()) {
            PlayerRiggingSurvivalController.syncSubmarinePoseLock(player, null, 0);
            ClientRiggingCache.clearLocalSurfaceNavigationState();
            lastSentSurfaceSprint = false;
            if (lastSentSubmarineMask != 0) {
                lastSentSubmarineMask = 0;
            }
            needSubmarineMaskResync = false;
            return;
        }
        ShipType shipType = self.shipType().get();
        double effectiveBaseSpeed = ShipSurfaceNavigation.effectiveWaterBaseSpeed(
                player, self.shipSize().orElse(null), self.totalStats().speed());
        boolean sprintHeld = mc.options.keySprint.isDown() || player.isSprinting();
        var effectiveOverweight = com.lex0v0.piranport.rigging.CoreTacticRuntime.effectiveOverweight(
                player, self.overweightLevel());
        if (shipType == ShipType.SUBMARINE) {
            PlayerRiggingSurvivalController.syncSubmarinePoseLock(player, ShipType.SUBMARINE, self.diveTicksRemaining());
            byte mask = mc.screen == null ? sampleSubmarineInputMask(mc, sprintHeld) : 0;
            if (needSubmarineMaskResync || mask != lastSentSubmarineMask) {
                lastSentSubmarineMask = mask;
                needSubmarineMaskResync = false;
                PacketDistributor.sendToServer(RiggingTransformActionPayload.submarineInput(mask));
            }
            boolean wantDive = (mask & ShipSurfaceNavigation.SUB_INPUT_DIVE) != 0;
            ClientRiggingCache.setLocalSubmarineWantDive(wantDive);
            boolean jumpKeyDown = mc.screen == null && mc.options.keyJump.isDown();
            if (ShipSurfaceNavigation.isSubmarineSubmergedNavigable(player, shipType, wantDive)) {
                if (jumpKeyDown) {
                    ClientRiggingCache.setSuppressLocalSurfaceJumpUntilRelease(true);
                }
                CruiseGear subGear = ShipSurfaceNavigation.applyLocalSubmarineUnderwaterMotion(
                        player, effectiveBaseSpeed, mask & 0xFF,
                        self.diveTicksRemaining(), effectiveOverweight);
                boolean nowSprinting = subGear == CruiseGear.SPRINT;
                if (nowSprinting != lastSentSurfaceSprint) {
                    lastSentSurfaceSprint = nowSprinting;
                    PacketDistributor.sendToServer(RiggingTransformActionPayload.surfaceSprint(nowSprinting));
                }
                return;
            } else if (!jumpKeyDown) {
                ClientRiggingCache.setSuppressLocalSurfaceJumpUntilRelease(false);
            }
        } else {
            PlayerRiggingSurvivalController.syncSubmarinePoseLock(player, null, 0);
            ClientRiggingCache.clearLocalSurfaceNavigationState();
            if (lastSentSubmarineMask != 0 || needSubmarineMaskResync) {
                lastSentSubmarineMask = 0;
                needSubmarineMaskResync = false;
                PacketDistributor.sendToServer(RiggingTransformActionPayload.submarineInput((byte) 0));
            }
        }

        CruiseGear localGear = ShipSurfaceNavigation.applyLocalPlayerSurfaceMotion(
                player, shipType, effectiveBaseSpeed, sprintHeld, effectiveOverweight, self.fireControlActive());
        boolean nowSprinting = localGear == CruiseGear.SPRINT;
        if (nowSprinting != lastSentSurfaceSprint) {
            lastSentSurfaceSprint = nowSprinting;
            PacketDistributor.sendToServer(RiggingTransformActionPayload.surfaceSprint(nowSprinting));
        }
    }

    private static byte sampleSubmarineInputMask(Minecraft mc, boolean sprintHeld) {
        int mask = 0;
        if (mc.options.keyUp.isDown()) mask |= ShipSurfaceNavigation.SUB_INPUT_FORWARD;
        if (mc.options.keyDown.isDown()) mask |= ShipSurfaceNavigation.SUB_INPUT_BACK;
        if (mc.options.keyLeft.isDown()) mask |= ShipSurfaceNavigation.SUB_INPUT_LEFT;
        if (mc.options.keyRight.isDown()) mask |= ShipSurfaceNavigation.SUB_INPUT_RIGHT;
        if (mc.options.keyJump.isDown()) mask |= ShipSurfaceNavigation.SUB_INPUT_ASCEND;
        if (TacticalWheelOverlay.isKeyPhysicallyDown(mc, ModClientEvents.SUB_DIVE_KEY)) {
            mask |= ShipSurfaceNavigation.SUB_INPUT_DIVE;
        }
        if (sprintHeld) mask |= ShipSurfaceNavigation.SUB_INPUT_SPRINT;
        return (byte) mask;
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()
                && event.getEntity() instanceof NavalAircraftEntity plane
                && plane.battleHp() > 0.0F
                && !plane.isReturningToBase()) {
            int carrierId = plane.ownerEntityId();
            var carrier = carrierId >= 0 ? event.getLevel().getEntity(carrierId) : null;
            if (carrier != null && plane.position().distanceToSqr(carrier.position()) <= 64.0) {
                int deckSlot = Math.max(0, plane.deckSlotIndex());
                if (plane.isHostile()) {
                    AbyssalShipEntityRenderer.notifyDeckTakeoff(carrier, deckSlot);
                } else {
                    RiggingAnimationManager.triggerDeckTakeoff(carrierId, deckSlot);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            var entity = event.getEntity();
            if (entity instanceof NavalAircraftEntity plane
                    && plane.flightState() == AircraftFlightState.RTB
                    && plane.battleHp() > 0.0F) {
                int carrierId = plane.ownerEntityId();
                var carrier = carrierId >= 0 ? event.getLevel().getEntity(carrierId) : null;
                if (carrier != null && plane.position().distanceToSqr(carrier.position()) <= 64.0) {
                    int deckSlot = Math.max(0, plane.deckSlotIndex());
                    if (plane.isHostile()) {
                        AbyssalShipEntityRenderer.notifyDeckLanding(carrier, deckSlot, plane.getYRot());
                    } else {
                        RiggingAnimationManager.triggerDeckLanding(carrierId, deckSlot);
                        RiggingGeoRenderer.takeoffAnimator().onLandingTouchdown(carrier, deckSlot, plane.getYRot());
                    }
                }
            }
            int id = entity.getId();
            ClientRiggingCache.removeAppearance(id);
            RiggingAnimationManager.remove(id);
            AbyssalShipEntityRenderer.removeCached(id);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            lastSentSurfaceSprint = false;
            lastSentSubmarineMask = 0;
            needSubmarineMaskResync = true;
            attackHeld = false;
            holdFireTicks = 0;
            rKeyWasDown = false;
            rKeyHoldTicks = 0;
            rKeyHoldTriggered = false;
            RiggingZoomController.onClientDimensionOrWorldReset(Minecraft.getInstance());
            TacticalWheelOverlay.clear();
            RiggingHudOverlay.clearBossBarState();
            CombatHudProjection.clear();
            ClientRiggingCache.clearSensorSnapshot();
            ClientRiggingCache.clearLocalSurfaceNavigationState();
            ClientRiggingCache.clearAppearances();
            RiggingAnimationManager.clear();
            AbyssalShipEntityRenderer.clearCache();
            com.lex0v0.piranport.client.harbor.ClientHarborOverlayState.clear();
            com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache.clear();
            com.lex0v0.piranport.client.render.npc.PortNpcRenderer.clearCache();
            ShipgirlBodyRenderer.clearCache();
        }
    }

    @SubscribeEvent
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        ShipgirlBodyRenderer.onRenderPlayerPre(event);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        com.lex0v0.piranport.client.gui.screen.HarborGuideScreen.endSession();
        lastSentSurfaceSprint = false;
        lastSentSubmarineMask = 0;
        needSubmarineMaskResync = false;
        attackHeld = false;
        holdFireTicks = 0;
        rKeyWasDown = false;
        rKeyHoldTicks = 0;
        rKeyHoldTriggered = false;
        RiggingZoomController.clearAll();
        TacticalWheelOverlay.clear();
        RiggingHudOverlay.clearBossBarState();
        CombatHudProjection.clear();
        ClientRiggingCache.clear();
        RiggingAnimationManager.clear();
        AbyssalShipEntityRenderer.clearCache();
        com.lex0v0.piranport.client.harbor.ClientHarborOverlayState.clear();
        com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache.clear();
        com.lex0v0.piranport.client.render.npc.PortNpcRenderer.clearCache();
        ShipgirlBodyRenderer.clearCache();
        // 仅在真正断开远程多人服时重置本地数据化目录；
        // 单人进入世界时 Minecraft.doWorldLoad() 首行会调用 disconnect()，此时 connection 与 singleplayerServer 均为 null，
        // 若误判为远程登出会清空刚由 WorldOpenFlows 加载完成的单人服务端 NpcCatalog 与全部自定义数据包目录。
        boolean remoteMultiplayer = event.getConnection() != null && !event.getConnection().isMemoryConnection();
        if (remoteMultiplayer) {
            com.lex0v0.piranport.network.DataCatalogNetworking.resetClientToBuiltins();
        }
    }
}
