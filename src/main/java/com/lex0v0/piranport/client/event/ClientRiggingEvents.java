package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.attachment.PlayerRiggingSurvivalController;
import com.lex0v0.piranport.attachment.ShipSurfaceNavigation;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.CombatHudProjection;
import com.lex0v0.piranport.client.gui.RiggingHudOverlay;
import com.lex0v0.piranport.client.gui.RiggingZoomController;
import com.lex0v0.piranport.client.render.abyssal.AbyssalShipEntityRenderer;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationManager;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.payload.OpenRiggingMenuPayload;
import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import com.lex0v0.piranport.network.payload.RiggingTransformActionPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

// 客户端快捷键（开舰装/变身/射控）、连发与数字键选槽、3D 投影矩阵采集、本地水面航行物理推进与离场缓存清理。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ClientRiggingEvents {
    private static final int HOLD_FIRE_INTERVAL_TICKS = 4;
    private static boolean lastSentSurfaceSprint;
    private static byte lastSentSubmarineMask;
    private static boolean needSubmarineMaskResync;
    private static boolean clientSubmarinePoseLocked;
    private static boolean attackHeld;
    private static int holdFireTicks;

    private ClientRiggingEvents() {}

    // 在原版 handleKeybinds() 之前截获射控态数字键 1–6，直接切换对应武器槽且不改动物品快捷栏。
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return;
        var self = ClientRiggingCache.self();
        if (!self.fireControlActive()) return;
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

    // 每渲染帧起始推进一次放大状态，保证 FOV 与鼠标转向在同一帧内消费完全一致的倍率。
    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        RiggingZoomController.ensureRegistered();
        RiggingZoomController.onRenderFramePre(Minecraft.getInstance());
    }

    // 射控态第一人称按住右键固定档位平滑 FOV 放大（叠乘在既有速度 FOV 修正之上）。
    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        RiggingZoomController.onComputeFov(event);
    }

    // 零 Mixin 同步放大灵敏度（反解三次方曲线，绝不触碰 options.txt）。
    @SubscribeEvent
    public static void onCalculatePlayerTurn(CalculatePlayerTurnEvent event) {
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
        double sonarRange = EquipmentSurvivalMath.sensorProfile(0, sonars).maxUnderwaterLockRange();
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

        // 变身快捷键（默认 Alt+G）：射控态下先退射控防战斗误解变身，常规态发送显式进入/解除意图。
        boolean sentTransformThisTick = false;
        while (ModClientEvents.TRANSFORM_RIGGING_KEY.consumeClick()) {
            if (canAct && !sentTransformThisTick) {
                sentTransformThisTick = true;
                var self = ClientRiggingCache.self();
                if (self.fireControlActive()) {
                    PacketDistributor.sendToServer(RiggingTransformActionPayload.exitFireControl());
                } else if (self.transformed()) {
                    PacketDistributor.sendToServer(RiggingTransformActionPayload.exitTransform());
                } else {
                    PacketDistributor.sendToServer(RiggingTransformActionPayload.enterTransform());
                }
            }
        }

        // 射控快捷键（默认 R）：仅变身态响应，发送显式切入/退出射控意图。
        boolean sentFireControlThisTick = false;
        while (ModClientEvents.TOGGLE_FIRE_CONTROL_KEY.consumeClick()) {
            if (canAct && !sentFireControlThisTick) {
                sentFireControlThisTick = true;
                var self = ClientRiggingCache.self();
                if (self.transformed()) {
                    PacketDistributor.sendToServer(self.fireControlActive()
                            ? RiggingTransformActionPayload.exitFireControl()
                            : RiggingTransformActionPayload.enterFireControl());
                }
            }
        }

        // 模块 5 战斗快捷键：仅射控态响应切弹、切齐射/轮射与火控锁定；哨戒开关在变身态即可响应。
        while (ModClientEvents.CYCLE_SHELL_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().fireControlActive()) {
                int expectedSlot = ClientRiggingCache.self().combat().selectedSlot();
                PacketDistributor.sendToServer(RiggingCombatActionPayload.cycleShell(expectedSlot));
            }
        }
        while (ModClientEvents.TOGGLE_FIRE_MODE_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().fireControlActive()) {
                int expectedSlot = ClientRiggingCache.self().combat().selectedSlot();
                PacketDistributor.sendToServer(RiggingCombatActionPayload.toggleFireMode(expectedSlot));
            }
        }
        while (ModClientEvents.LOCK_TARGET_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().fireControlActive()) {
                PacketDistributor.sendToServer(RiggingCombatActionPayload.toggleLock());
            }
        }
        while (ModClientEvents.TOGGLE_SENTRY_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().transformed()) {
                PacketDistributor.sendToServer(RiggingCombatActionPayload.toggleSentry());
            }
        }
        while (ModClientEvents.TOGGLE_MISSILE_GUARD_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().transformed()) {
                PacketDistributor.sendToServer(RiggingCombatActionPayload.toggleMissileGuard());
            }
        }

        var self = ClientRiggingCache.self();
        if (attackHeld && canAct && self.fireControlActive() && mc.options.keyAttack.isDown()
                && !isSelectedMissileSlot(mc, self.combat().selectedSlot())) {
            holdFireTicks++;
            if (holdFireTicks >= HOLD_FIRE_INTERVAL_TICKS) {
                holdFireTicks = 0;
                int expectedSlot = self.combat().selectedSlot();
                boolean forceFree = mc.options.keyShift.isDown();
                PacketDistributor.sendToServer(forceFree
                        ? RiggingCombatActionPayload.fireFreeHold(expectedSlot)
                        : RiggingCombatActionPayload.fireHold(expectedSlot));
            }
        } else if (!mc.options.keyAttack.isDown() || !canAct || !self.fireControlActive()
                || isSelectedMissileSlot(mc, self.combat().selectedSlot())) {
            attackHeld = false;
            holdFireTicks = 0;
        }
        RiggingZoomController.tickSafety(mc);
        if (mc.level != null && !mc.isPaused()) {
            RiggingAnimationManager.tickLevel(mc.level);
        }
    }

    // 射控态且无打开界面时截断原版左键（开火）与原版右键（改由 RiggingZoomController 接管）；退射控松手前继续拦截 UseItem 防误掷物品。
    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return;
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
                boolean forceFree = mc.options.keyShift.isDown();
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

    // 射控态且无打开界面时接管鼠标滚轮切换可用武器槽，退出射控立刻归还原版快捷栏。
    private static boolean isSelectedMissileSlot(Minecraft mc, int selectedSlot) {
        if (mc.player == null || selectedSlot < 0) return false;
        var models = ClientRiggingCache.appearance(mc.player.getId()).weaponModels();
        if (selectedSlot >= models.size()) return false;
        return models.get(selectedSlot).flatMap(WeaponCombatCatalog::find)
                .map(WeaponCombatSpec::isMissile).orElse(false);
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return;
        if (!ClientRiggingCache.self().fireControlActive()) return;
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
        if (!self.transformed() || self.shipType().orElse(null) != ShipType.SUBMARINE) return;
        boolean sprintHeld = mc.options.keySprint.isDown() || player.isSprinting();
        byte mask = mc.screen == null ? sampleSubmarineInputMask(mc, sprintHeld) : 0;
        boolean wantDive = (mask & ShipSurfaceNavigation.SUB_INPUT_DIVE) != 0;
        if (!ShipSurfaceNavigation.isSubmarineSubmergedNavigable(player, ShipType.SUBMARINE, wantDive)) {
            return;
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
        clientSubmarinePoseLocked = PlayerRiggingSurvivalController.updateOwnedSubmarinePoseLock(
                player, shipType, diveRem, clientSubmarinePoseLocked);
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
            clientSubmarinePoseLocked = PlayerRiggingSurvivalController.updateOwnedSubmarinePoseLock(
                    player, null, 0, clientSubmarinePoseLocked);
            lastSentSurfaceSprint = false;
            if (lastSentSubmarineMask != 0) {
                lastSentSubmarineMask = 0;
            }
            needSubmarineMaskResync = false;
            return;
        }
        ShipType shipType = self.shipType().get();
        boolean sprintHeld = mc.options.keySprint.isDown() || player.isSprinting();
        if (shipType == ShipType.SUBMARINE) {
            clientSubmarinePoseLocked = PlayerRiggingSurvivalController.updateOwnedSubmarinePoseLock(
                    player, ShipType.SUBMARINE, self.diveTicksRemaining(), clientSubmarinePoseLocked);
            byte mask = mc.screen == null ? sampleSubmarineInputMask(mc, sprintHeld) : 0;
            if (needSubmarineMaskResync || mask != lastSentSubmarineMask) {
                lastSentSubmarineMask = mask;
                needSubmarineMaskResync = false;
                PacketDistributor.sendToServer(RiggingTransformActionPayload.submarineInput(mask));
            }
            boolean wantDive = (mask & ShipSurfaceNavigation.SUB_INPUT_DIVE) != 0;
            if (ShipSurfaceNavigation.isSubmarineSubmergedNavigable(player, shipType, wantDive)) {
                CruiseGear subGear = ShipSurfaceNavigation.applyLocalSubmarineUnderwaterMotion(
                        player, self.totalStats().speed(), mask & 0xFF,
                        self.diveTicksRemaining(), self.overweightLevel());
                boolean nowSprinting = subGear == CruiseGear.SPRINT;
                if (nowSprinting != lastSentSurfaceSprint) {
                    lastSentSurfaceSprint = nowSprinting;
                    PacketDistributor.sendToServer(RiggingTransformActionPayload.surfaceSprint(nowSprinting));
                }
                return;
            }
        } else {
            clientSubmarinePoseLocked = PlayerRiggingSurvivalController.updateOwnedSubmarinePoseLock(
                    player, null, 0, clientSubmarinePoseLocked);
            if (lastSentSubmarineMask != 0 || needSubmarineMaskResync) {
                lastSentSubmarineMask = 0;
                needSubmarineMaskResync = false;
                PacketDistributor.sendToServer(RiggingTransformActionPayload.submarineInput((byte) 0));
            }
        }

        CruiseGear localGear = ShipSurfaceNavigation.applyLocalPlayerSurfaceMotion(
                player, shipType, self.totalStats().speed(), sprintHeld, self.overweightLevel());
        boolean nowSprinting = localGear == CruiseGear.SPRINT;
        if (nowSprinting != lastSentSurfaceSprint) {
            lastSentSurfaceSprint = nowSprinting;
            PacketDistributor.sendToServer(RiggingTransformActionPayload.surfaceSprint(nowSprinting));
        }
    }

    private static byte sampleSubmarineInputMask(Minecraft mc, boolean sprintHeld) {
        int mask = 0;
        if (isSubKeyDown(ModClientEvents.SUB_FORWARD_KEY, mc.options.keyUp)) mask |= ShipSurfaceNavigation.SUB_INPUT_FORWARD;
        if (isSubKeyDown(ModClientEvents.SUB_BACK_KEY, mc.options.keyDown)) mask |= ShipSurfaceNavigation.SUB_INPUT_BACK;
        if (isSubKeyDown(ModClientEvents.SUB_LEFT_KEY, mc.options.keyLeft)) mask |= ShipSurfaceNavigation.SUB_INPUT_LEFT;
        if (isSubKeyDown(ModClientEvents.SUB_RIGHT_KEY, mc.options.keyRight)) mask |= ShipSurfaceNavigation.SUB_INPUT_RIGHT;
        if (isSubKeyDown(ModClientEvents.SUB_ASCEND_KEY, mc.options.keyJump)) mask |= ShipSurfaceNavigation.SUB_INPUT_ASCEND;
        if (!ModClientEvents.SUB_DIVE_KEY.isUnbound() && ModClientEvents.SUB_DIVE_KEY.isDown()) {
            mask |= ShipSurfaceNavigation.SUB_INPUT_DIVE;
        }
        if (sprintHeld) mask |= ShipSurfaceNavigation.SUB_INPUT_SPRINT;
        return (byte) mask;
    }

    // 专属键未绑定时自动复用原版移动/跳跃键，玩家改绑后优先读专属键，零原版按键红字冲突。
    private static boolean isSubKeyDown(KeyMapping dedicated, KeyMapping vanillaFallback) {
        return dedicated.isUnbound() ? vanillaFallback.isDown() : dedicated.isDown();
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            int id = event.getEntity().getId();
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
            clientSubmarinePoseLocked = false;
            attackHeld = false;
            holdFireTicks = 0;
            RiggingZoomController.onClientDimensionOrWorldReset(Minecraft.getInstance());
            CombatHudProjection.clear();
            ClientRiggingCache.clearSensorSnapshot();
            ClientRiggingCache.clearAppearances();
            RiggingAnimationManager.clear();
            AbyssalShipEntityRenderer.clearCache();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        lastSentSurfaceSprint = false;
        lastSentSubmarineMask = 0;
        needSubmarineMaskResync = false;
        clientSubmarinePoseLocked = false;
        attackHeld = false;
        holdFireTicks = 0;
        RiggingZoomController.clearAll();
        CombatHudProjection.clear();
        ClientRiggingCache.clear();
        RiggingAnimationManager.clear();
        AbyssalShipEntityRenderer.clearCache();
    }
}
