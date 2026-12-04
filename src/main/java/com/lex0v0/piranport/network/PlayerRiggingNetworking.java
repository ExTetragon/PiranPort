package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import com.lex0v0.piranport.rigging.PlayerRiggingCombatController;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.rigging.SensorContactTracker;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.network.payload.RiggingAppearanceSyncPayload;
import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import com.lex0v0.piranport.network.payload.RiggingFireEffectPayload;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.network.payload.RiggingSelfSyncPayload;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload;
import com.lex0v0.piranport.network.payload.RiggingTransformActionPayload;
import com.lex0v0.piranport.network.payload.ToggleLandNavigationPayload;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 玩家舰装分级同步注册与推送：节流窗口内记待发并到期冲刷，外观广播逐追踪者校验接收通道。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class PlayerRiggingNetworking {
    public static final String PROTOCOL_VERSION = "14";
    public static final long SELF_SUMMARY_THROTTLE_TICKS = 5L;
    private static final Map<UUID, Long> LAST_THROTTLED_SYNC = new ConcurrentHashMap<>();
    private static final Set<UUID> PENDING_SELF_SYNC = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Set<UUID>> TRACKERS = new ConcurrentHashMap<>();

    private PlayerRiggingNetworking() {}

    // 由 PiranPort 在 Mod 总线通过 modEventBus.addListener 显式注册，避免在旧版 NeoForge 21.1.x 中与本类 Game 总线事件冲突。
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(RiggingSelfSyncPayload.TYPE, RiggingSelfSyncPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    var player = context.player();
                    long localTick = player != null && player.level() != null ? player.level().getGameTime() : 0L;
                    ClientRiggingCache.updateSelfWithLocalClock(payload.summary(), localTick);
                    if (payload.summary().fireControlActive() && player != null && player.isUsingItem()) {
                        player.stopUsingItem();
                    }
                }));
        registrar.playToClient(RiggingSensorSnapshotPayload.TYPE, RiggingSensorSnapshotPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    var player = context.player();
                    long localTick = player != null && player.level() != null ? player.level().getGameTime() : 0L;
                    ClientRiggingCache.updateSensorSnapshot(payload, localTick);
                }));
        registrar.playToClient(RiggingAppearanceSyncPayload.TYPE, RiggingAppearanceSyncPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> ClientRiggingCache.updateAppearance(payload.entityId(), payload.appearance())));
        registrar.playToClient(RiggingFireEffectPayload.TYPE, RiggingFireEffectPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> ClientRiggingCache.dispatchFireEffect(payload)));
        registrar.playToClient(RiggingHitFeedbackPayload.TYPE, RiggingHitFeedbackPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> ClientRiggingCache.dispatchHitFeedback(payload)));
        registrar.playToServer(RiggingTransformActionPayload.TYPE, RiggingTransformActionPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (!(context.player() instanceof ServerPlayer serverPlayer)) return;
                    switch (payload.action()) {
                        case RiggingTransformActionPayload.ACTION_ENTER_TRANSFORM -> RiggingTransformRules.requestTransform(serverPlayer, true);
                        case RiggingTransformActionPayload.ACTION_EXIT_TRANSFORM -> RiggingTransformRules.requestTransform(serverPlayer, false);
                        case RiggingTransformActionPayload.ACTION_ENTER_FIRE_CONTROL -> RiggingTransformRules.requestFireControl(serverPlayer, true);
                        case RiggingTransformActionPayload.ACTION_EXIT_FIRE_CONTROL -> RiggingTransformRules.requestFireControl(serverPlayer, false);
                        case RiggingTransformActionPayload.ACTION_SURFACE_SPRINT_ON -> RiggingTransformRules.setSurfaceSprinting(serverPlayer, true);
                        case RiggingTransformActionPayload.ACTION_SURFACE_SPRINT_OFF -> RiggingTransformRules.setSurfaceSprinting(serverPlayer, false);
                        case RiggingTransformActionPayload.ACTION_SUBMARINE_INPUT -> RiggingTransformRules.setSubmarineInputMask(serverPlayer, payload.param());
                        case RiggingTransformActionPayload.ACTION_TRANSFORM_AND_FIRE_CONTROL -> RiggingTransformRules.requestTransformAndFireControl(serverPlayer);
                        default -> {}
                    }
                }));
        registrar.playToServer(RiggingCombatActionPayload.TYPE, RiggingCombatActionPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (!(context.player() instanceof ServerPlayer serverPlayer)) return;
                    byte act = payload.action();
                    if (act >= RiggingCombatActionPayload.ACTION_SELECT_SLOT_BASE
                            && act < RiggingCombatActionPayload.ACTION_SELECT_SLOT_BASE + 6) {
                        PlayerRiggingCombatController.selectSlot(serverPlayer, act - RiggingCombatActionPayload.ACTION_SELECT_SLOT_BASE);
                        return;
                    }
                    int expectedSlot = payload.expectedSlot();
                    if (act >= RiggingCombatActionPayload.ACTION_SET_SHELL_BASE
                            && act < RiggingCombatActionPayload.ACTION_SET_SHELL_BASE + 8) {
                        PlayerRiggingCombatController.setShellType(serverPlayer, expectedSlot,
                                com.lex0v0.piranport.domain.combat.ShellType.fromOrdinal(act - RiggingCombatActionPayload.ACTION_SET_SHELL_BASE));
                        return;
                    }
                    if (act >= RiggingCombatActionPayload.ACTION_SET_TORPEDO_BASE
                            && act < RiggingCombatActionPayload.ACTION_SET_TORPEDO_BASE + 8) {
                        PlayerRiggingCombatController.setTorpedoType(serverPlayer, expectedSlot,
                                com.lex0v0.piranport.domain.combat.TorpedoType.fromOrdinal(act - RiggingCombatActionPayload.ACTION_SET_TORPEDO_BASE));
                        return;
                    }
                    if (act >= RiggingCombatActionPayload.ACTION_SET_FIRE_MODE_BASE
                            && act < RiggingCombatActionPayload.ACTION_SET_FIRE_MODE_BASE + 8) {
                        PlayerRiggingCombatController.setFireMode(serverPlayer, expectedSlot,
                                com.lex0v0.piranport.domain.combat.FireMode.fromOrdinal(act - RiggingCombatActionPayload.ACTION_SET_FIRE_MODE_BASE));
                        return;
                    }
                    if (act >= RiggingCombatActionPayload.ACTION_SET_FIGHTER_MODE_BASE
                            && act < RiggingCombatActionPayload.ACTION_SET_FIGHTER_MODE_BASE + 8) {
                        PlayerRiggingCombatController.setFighterTacticalMode(serverPlayer, expectedSlot,
                                com.lex0v0.piranport.domain.combat.AircraftTacticalMode.fromOrdinal(act - RiggingCombatActionPayload.ACTION_SET_FIGHTER_MODE_BASE));
                        return;
                    }
                    switch (act) {
                        case RiggingCombatActionPayload.ACTION_FIRE -> {
                            if (expectedSlot < 0) { syncSelfImmediate(serverPlayer); return; }
                            PlayerRiggingCombatController.requestFire(serverPlayer, false, false, expectedSlot);
                        }
                        case RiggingCombatActionPayload.ACTION_FIRE_HOLD -> {
                            if (expectedSlot < 0) { syncSelfImmediate(serverPlayer); return; }
                            PlayerRiggingCombatController.requestFire(serverPlayer, true, false, expectedSlot);
                        }
                        case RiggingCombatActionPayload.ACTION_FIRE_FREE -> {
                            if (expectedSlot < 0) { syncSelfImmediate(serverPlayer); return; }
                            PlayerRiggingCombatController.requestFire(serverPlayer, false, true, expectedSlot);
                        }
                        case RiggingCombatActionPayload.ACTION_FIRE_FREE_HOLD -> {
                            if (expectedSlot < 0) { syncSelfImmediate(serverPlayer); return; }
                            PlayerRiggingCombatController.requestFire(serverPlayer, true, true, expectedSlot);
                        }
                        case RiggingCombatActionPayload.ACTION_STEP_SLOT_NEXT -> PlayerRiggingCombatController.stepSelectedSlot(serverPlayer, 1);
                        case RiggingCombatActionPayload.ACTION_STEP_SLOT_PREV -> PlayerRiggingCombatController.stepSelectedSlot(serverPlayer, -1);
                        case RiggingCombatActionPayload.ACTION_CYCLE_SHELL -> {
                            if (expectedSlot < 0) { syncSelfImmediate(serverPlayer); return; }
                            PlayerRiggingCombatController.cycleShellType(serverPlayer, expectedSlot);
                        }
                        case RiggingCombatActionPayload.ACTION_TOGGLE_FIRE_MODE -> {
                            if (expectedSlot < 0) { syncSelfImmediate(serverPlayer); return; }
                            PlayerRiggingCombatController.toggleFireMode(serverPlayer, expectedSlot);
                        }
                        case RiggingCombatActionPayload.ACTION_TOGGLE_LOCK -> PlayerRiggingCombatController.toggleLock(serverPlayer);
                        case RiggingCombatActionPayload.ACTION_TOGGLE_SENTRY -> PlayerRiggingCombatController.toggleSentryAutoDefense(serverPlayer);
                        case RiggingCombatActionPayload.ACTION_TOGGLE_FC_SECONDARY -> PlayerRiggingCombatController.toggleFireControlSecondary(serverPlayer);
                        case RiggingCombatActionPayload.ACTION_TOGGLE_MISSILE_GUARD -> PlayerRiggingCombatController.toggleMissileAutoGuard(serverPlayer);
                        case RiggingCombatActionPayload.ACTION_RECALL_AIRCRAFT ->
                                com.lex0v0.piranport.rigging.PlayerRiggingAircraftController.recallAircraft(serverPlayer, false, expectedSlot);
                        case RiggingCombatActionPayload.ACTION_RECALL_ALL_AIRCRAFT ->
                                com.lex0v0.piranport.rigging.PlayerRiggingAircraftController.recallAircraft(serverPlayer, true, -1);
                        case RiggingCombatActionPayload.ACTION_TOGGLE_WEAPONS_FREE ->
                                PlayerRiggingCombatController.toggleWeaponsFreeMode(serverPlayer);
                        default -> {}
                    }
                }));
        registrar.playToServer(ToggleLandNavigationPayload.TYPE, ToggleLandNavigationPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        CoreTacticRuntime.toggleLandNavigation(serverPlayer);
                    }
                }));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        flushPendingSelfSyncs(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LAST_THROTTLED_SYNC.clear();
        PENDING_SELF_SYNC.clear();
        TRACKERS.clear();
        SensorContactTracker.clearAll();
        CoreTacticRuntime.clearAll();
    }

    public static void syncSensorSnapshot(ServerPlayer player, RiggingSensorSnapshotPayload payload) {
        if (payload != null && canSend(player, RiggingSensorSnapshotPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void syncSelfImmediate(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || player.level().isClientSide) return;
        UUID id = player.getUUID();
        PENDING_SELF_SYNC.remove(id);
        LAST_THROTTLED_SYNC.put(id, PlayerRiggingRules.overworldGameTime(player));
        if (canSend(player, RiggingSelfSyncPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new RiggingSelfSyncPayload(PlayerRiggingRules.selfSummary(player)));
        }
    }

    // 节流窗口内记录待发标记，确保最后一次油量变化在窗口到期后补发最新摘要而非静默丢失。
    public static void syncSelfThrottled(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || player.level().isClientSide) return;
        UUID id = player.getUUID();
        long now = PlayerRiggingRules.overworldGameTime(player);
        Long previous = LAST_THROTTLED_SYNC.get(id);
        if (previous != null && now - previous >= 0L && now - previous < SELF_SUMMARY_THROTTLE_TICKS) {
            PENDING_SELF_SYNC.add(id);
            return;
        }
        syncSelfImmediate(player);
    }

    public static int flushPendingSelfSyncs(MinecraftServer server) {
        return server == null ? 0 : flushPendingSelfSyncs(server, server.overworld().getGameTime());
    }

    public static int flushPendingSelfSyncs(MinecraftServer server, long now) {
        if (server == null || PENDING_SELF_SYNC.isEmpty()) return 0;
        int flushed = 0;
        for (UUID id : Set.copyOf(PENDING_SELF_SYNC)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                PENDING_SELF_SYNC.remove(id);
                LAST_THROTTLED_SYNC.remove(id);
                continue;
            }
            Long previous = LAST_THROTTLED_SYNC.get(id);
            if (previous == null || now - previous < 0L || now - previous >= SELF_SUMMARY_THROTTLE_TICKS) {
                PENDING_SELF_SYNC.remove(id);
                LAST_THROTTLED_SYNC.put(id, now);
                if (canSend(player, RiggingSelfSyncPayload.TYPE)) {
                    PacketDistributor.sendToPlayer(player, new RiggingSelfSyncPayload(PlayerRiggingRules.selfSummary(player)));
                }
                flushed++;
            }
        }
        return flushed;
    }

    public static boolean hasPendingSelfSync(UUID playerId) {
        return playerId != null && PENDING_SELF_SYNC.contains(playerId);
    }

    public static void addTracker(ServerPlayer viewer, ServerPlayer target) {
        if (!PlayerRiggingRules.isEligiblePlayer(viewer) || !PlayerRiggingRules.isEligiblePlayer(target)) return;
        if (viewer.getUUID().equals(target.getUUID())) return;
        TRACKERS.computeIfAbsent(target.getUUID(), ignored -> ConcurrentHashMap.newKeySet()).add(viewer.getUUID());
    }

    public static void removeTracker(ServerPlayer viewer, ServerPlayer target) {
        if (viewer == null || target == null) return;
        Set<UUID> viewers = TRACKERS.get(target.getUUID());
        if (viewers != null) {
            viewers.remove(viewer.getUUID());
            if (viewers.isEmpty()) TRACKERS.remove(target.getUUID(), viewers);
        }
    }

    public static boolean isTracking(UUID viewerId, UUID targetId) {
        if (viewerId == null || targetId == null) return false;
        Set<UUID> viewers = TRACKERS.get(targetId);
        return viewers != null && viewers.contains(viewerId);
    }

    // 向本人与全部观察者推送精简外观快照，确保第三人称本人与远程玩家走完全一致的渲染数据源。
    public static void syncAppearanceToTracking(ServerPlayer target) {
        if (!PlayerRiggingRules.isEligiblePlayer(target) || target.level().isClientSide || target.server == null) return;
        var payload = new RiggingAppearanceSyncPayload(target.getId(), PlayerRiggingRules.appearance(target));
        if (canSend(target, RiggingAppearanceSyncPayload.TYPE)) {
            PacketDistributor.sendToPlayer(target, payload);
        }
        Set<UUID> viewers = TRACKERS.get(target.getUUID());
        if (viewers == null || viewers.isEmpty()) return;
        for (UUID viewerId : Set.copyOf(viewers)) {
            ServerPlayer viewer = target.server.getPlayerList().getPlayer(viewerId);
            if (viewer == null || viewer.level() != target.level()) {
                viewers.remove(viewerId);
                continue;
            }
            if (canSend(viewer, RiggingAppearanceSyncPayload.TYPE)) {
                PacketDistributor.sendToPlayer(viewer, payload);
            }
        }
        if (viewers.isEmpty()) TRACKERS.remove(target.getUUID(), viewers);
    }

    // 广播开火视听事件给本人及所有追踪者，驱动客户端对应槽位后坐力与多管炮焰粒子。
    public static void broadcastFireEffect(ServerPlayer shooter, int slot, int barrels, Vec3 muzzlePos, boolean depthCharge) {
        if (!PlayerRiggingRules.isEligiblePlayer(shooter) || shooter.level().isClientSide || shooter.server == null) return;
        var payload = new RiggingFireEffectPayload(
                shooter.getId(), slot, barrels, muzzlePos.x, muzzlePos.y, muzzlePos.z, depthCharge);
        if (canSend(shooter, RiggingFireEffectPayload.TYPE)) {
            PacketDistributor.sendToPlayer(shooter, payload);
        }
        Set<UUID> viewers = TRACKERS.get(shooter.getUUID());
        if (viewers == null || viewers.isEmpty()) return;
        for (UUID viewerId : Set.copyOf(viewers)) {
            ServerPlayer viewer = shooter.server.getPlayerList().getPlayer(viewerId);
            if (viewer != null && viewer.level() == shooter.level() && canSend(viewer, RiggingFireEffectPayload.TYPE)) {
                PacketDistributor.sendToPlayer(viewer, payload);
            }
        }
    }

    public static void sendHitFeedback(ServerPlayer shooter, byte hitKind, float damage) {
        if (canSend(shooter, RiggingHitFeedbackPayload.TYPE)) {
            PacketDistributor.sendToPlayer(shooter, new RiggingHitFeedbackPayload(hitKind, damage));
        }
    }

    public static void syncAppearanceToViewer(ServerPlayer target, ServerPlayer viewer) {
        if (!PlayerRiggingRules.isEligiblePlayer(target) || !canSend(viewer, RiggingAppearanceSyncPayload.TYPE)) return;
        PacketDistributor.sendToPlayer(viewer,
                new RiggingAppearanceSyncPayload(target.getId(), PlayerRiggingRules.appearance(target)));
    }

    public static void clearServerPlayer(UUID playerId) {
        if (playerId == null) return;
        LAST_THROTTLED_SYNC.remove(playerId);
        PENDING_SELF_SYNC.remove(playerId);
        TRACKERS.remove(playerId);
        TRACKERS.values().forEach(viewers -> viewers.remove(playerId));
        TRACKERS.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    private static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return PlayerRiggingRules.isEligiblePlayer(player) && !player.level().isClientSide
                && player.connection != null && player.connection.hasChannel(type);
    }
}
