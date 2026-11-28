package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.attachment.ShipSurfaceNavigation;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.CombatHudProjection;
import com.lex0v0.piranport.client.gui.RiggingZoomController;
import com.lex0v0.piranport.client.render.abyssal.AbyssalShipEntityRenderer;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationManager;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.network.payload.OpenRiggingMenuPayload;
import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import com.lex0v0.piranport.network.payload.RiggingTransformActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

// 客户端快捷键（开舰装/变身/射控）、连发与数字键选槽、3D 投影矩阵采集、本地水面航行物理推进与离场缓存清理。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ClientRiggingEvents {
    private static final int HOLD_FIRE_INTERVAL_TICKS = 4;
    private static boolean lastSentSurfaceSprint;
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
                PacketDistributor.sendToServer(RiggingCombatActionPayload.cycleShell());
            }
        }
        while (ModClientEvents.TOGGLE_FIRE_MODE_KEY.consumeClick()) {
            if (canAct && ClientRiggingCache.self().fireControlActive()) {
                PacketDistributor.sendToServer(RiggingCombatActionPayload.toggleFireMode());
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

        var self = ClientRiggingCache.self();
        if (attackHeld && canAct && self.fireControlActive() && mc.options.keyAttack.isDown()) {
            holdFireTicks++;
            if (holdFireTicks >= HOLD_FIRE_INTERVAL_TICKS) {
                holdFireTicks = 0;
                boolean forceFree = mc.player.isShiftKeyDown();
                PacketDistributor.sendToServer(forceFree
                        ? RiggingCombatActionPayload.fireFreeHold()
                        : RiggingCombatActionPayload.fireHold());
            }
        } else if (!mc.options.keyAttack.isDown() || !canAct || !self.fireControlActive()) {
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
            if (!attackHeld) {
                attackHeld = true;
                holdFireTicks = 0;
                boolean forceFree = mc.player.isShiftKeyDown();
                PacketDistributor.sendToServer(forceFree
                        ? RiggingCombatActionPayload.fireFree()
                        : RiggingCombatActionPayload.fire());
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

    // 本地玩家水面航行推进：直接读取实际疾跑键绕过原版水表清 sprint 限制，并仅在冲刺态切换边沿同步服务端。
    @SubscribeEvent
    public static void onLocalPlayerTick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!player.level().isClientSide) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player) return;
        var self = ClientRiggingCache.self();
        if (!self.transformed() || self.shipType().isEmpty()) {
            lastSentSurfaceSprint = false;
            return;
        }
        boolean sprintHeld = mc.options.keySprint.isDown() || player.isSprinting();
        CruiseGear localGear = ShipSurfaceNavigation.applyLocalPlayerSurfaceMotion(
                player, self.shipType().get(), self.totalStats().speed(), sprintHeld, self.overweightLevel());
        boolean nowSprinting = localGear == CruiseGear.SPRINT;
        if (nowSprinting != lastSentSurfaceSprint) {
            lastSentSurfaceSprint = nowSprinting;
            PacketDistributor.sendToServer(RiggingTransformActionPayload.surfaceSprint(nowSprinting));
        }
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
        attackHeld = false;
        holdFireTicks = 0;
        RiggingZoomController.clearAll();
        CombatHudProjection.clear();
        ClientRiggingCache.clear();
        RiggingAnimationManager.clear();
        AbyssalShipEntityRenderer.clearCache();
    }
}
