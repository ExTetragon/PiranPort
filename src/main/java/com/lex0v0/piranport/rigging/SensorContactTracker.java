package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.DetectionAlertState;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.ObservationSource;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.SensorMedium;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy;
import com.lex0v0.piranport.domain.npc.FactionDisposition;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload.BvrLockSnapshot;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload.PassiveContact;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 服务端感知呈现总控：精确 DDA 防拉载区块、每 10t 1+4 轮转 LOS（仅验证时更新坐标）、5t 限频 BVR 快照、同刻去重声呐磨损及完整告警追踪。
public final class SensorContactTracker {
    public static final int SCAN_INTERVAL_TICKS = 10;
    public static final int AUX_IFF_SCAN_INTERVAL_TICKS = 20;
    public static final int BVR_SYNC_INTERVAL_TICKS = 5;
    public static final int ROUND_ROBIN_BUDGET_PER_SCAN = 4;
    public static final long CONTACT_TTL_TICKS = 30L;
    public static final long AUX_CONTACT_TTL_TICKS = 45L;

    private static volatile SensorContactVisibilityPolicy visibilityPolicy = SensorContactVisibilityPolicy.SELF_ONLY;
    private static final Map<UUID, DetectorState> DETECTORS = new ConcurrentHashMap<>();
    private static final Map<UUID, DetectionAlertState> LAST_SENT_ALERTS = new ConcurrentHashMap<>();

    private record VerifiedEntry(
            UUID targetUuid,
            int entityId,
            SensorMedium medium,
            ObservationSource source,
            FactionDisposition disposition,
            Vec3 lastVerifiedCenter,
            int distanceMeters,
            long verifiedTick,
            byte abyssalTier,
            boolean flagship) {}

    private static byte abyssalTierOf(LivingEntity living) {
        return living instanceof AbstractAbyssalShipEntity ship
                ? (byte) ship.activeSpec().tier().ordinal()
                : RiggingSensorSnapshotPayload.NO_ABYSSAL_TIER;
    }

    private static boolean isAbyssalFlagship(LivingEntity living) {
        return living instanceof AbstractAbyssalShipEntity ship && ship.isFlagship();
    }

    private static final class DetectorState {
        ResourceKey<Level> dimension;
        long lastScanTick = Long.MIN_VALUE;
        long lastAuxScanTick = Long.MIN_VALUE;
        long lastBvrSyncTick = Long.MIN_VALUE;
        long lastSyncTick = Long.MIN_VALUE;
        int roundRobinCursor;
        int lastRadarCount = -1;
        int lastSonarCount = -1;
        float lastMaxUnderwaterRange = 0.0F;
        @Nullable UUID lastLockedTargetUuid;
        @Nullable LockStatus lastLockStatus;
        final Map<UUID, VerifiedEntry> verified = new HashMap<>();
        final Map<UUID, VerifiedEntry> auxVerified = new HashMap<>();
        List<PassiveContact> cachedContacts = List.of();
        @Nullable BvrLockSnapshot bvrLock;
        long publishedBvrTick = 0L;
        @Nullable RiggingSensorSnapshotPayload lastSentPayload;
    }

    private SensorContactTracker() {}

    public static SensorContactVisibilityPolicy visibilityPolicy() {
        return visibilityPolicy;
    }

    public static boolean canObserveContact(UUID viewerId, UUID detectorId, int targetEntityId) {
        return visibilityPolicy.canObserveContact(viewerId, detectorId, targetEntityId);
    }

    // 精确 2D 区块网格 DDA 非加载预检：复用 NavalCombatDamage 统一入口，绝不触发补加载。
    public static boolean isSegmentChunksLoaded(ServerLevel level, Vec3 start, Vec3 end) {
        return level != null && start != null && end != null && NavalCombatDamage.isSegmentLoaded(level, start, end);
    }

    // 穿水不穿实心墙：雷达与声呐被动接触均绝不穿透实心方块，水体对声呐完全透明。
    public static boolean hasPassiveLineOfSight(ServerPlayer observer, Vec3 eye, Vec3 targetCenter) {
        if (!(observer.level() instanceof ServerLevel serverLevel)) return false;
        if (!isSegmentChunksLoaded(serverLevel, eye, targetCenter)) return false;
        HitResult clip = serverLevel.clip(new ClipContext(
                eye, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, observer));
        return clip.getType() == HitResult.Type.MISS;
    }

    // 核心威胁池白名单（驱动高频 10t 扫描、声呐磨损与敌对告警）：强制走 NavalFactionPolicy，绝不把友方 NPC/牛羊混入威胁池。
    public static boolean isEligiblePassiveTarget(ServerPlayer observer, LivingEntity entity) {
        if (!NavalFactionPolicy.isEligibleForAnySensor(observer, entity)) return false;
        if (NavalCombatDamage.isFriendlyOrImmune(entity, observer)) return false;
        return NavalFactionPolicy.dispositionOf(entity, observer).isHostile();
    }

    // 辅助全生物 IFF 池（NEUTRAL / FRIENDLY / PASSIVE）：零声呐磨损、零告警、不挤占敌对核心池。
    public static boolean isEligibleAuxIffTarget(ServerPlayer observer, LivingEntity entity) {
        if (!NavalFactionPolicy.isEligibleForAnySensor(observer, entity)) return false;
        return !NavalFactionPolicy.dispositionOf(entity, observer).isHostile();
    }

    public static void tickPlayer(ServerPlayer player, PlayerRiggingData data, long now) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !data.transformed() || !data.hasCore()) {
            clearPlayer(player);
            return;
        }

        UUID playerId = player.getUUID();
        DetectorState state = DETECTORS.computeIfAbsent(playerId, ignored -> new DetectorState());
        ServerLevel level = player.serverLevel();
        if (state.dimension != level.dimension()) {
            state.dimension = level.dimension();
            state.verified.clear();
            state.auxVerified.clear();
            state.cachedContacts = List.of();
            state.roundRobinCursor = 0;
            state.lastScanTick = Long.MIN_VALUE;
            state.lastAuxScanTick = Long.MIN_VALUE;
            state.lastBvrSyncTick = Long.MIN_VALUE;
            state.lastSyncTick = Long.MIN_VALUE;
            state.bvrLock = null;
            state.publishedBvrTick = 0L;
        }

        RiggingStatsSnapshot stats = data.effectiveSnapshot(now);
        int radars = stats.activeRadarCount();
        int sonars = stats.activeSonarCount();
        LockSensorProfile sensor = PlayerRiggingCombatController.sensorProfile(player);
        float maxUwRange = (float) stats.sensorProfile().maxUnderwaterLockRange();
        boolean sensorChanged = radars != state.lastRadarCount || sonars != state.lastSonarCount
                || Math.abs(maxUwRange - state.lastMaxUnderwaterRange) > 0.05F;
        state.lastRadarCount = radars;
        state.lastSonarCount = sonars;
        state.lastMaxUnderwaterRange = maxUwRange;

        boolean hadVerified = !state.verified.isEmpty();
        Set<UUID> prevVerifiedUuids = hadVerified ? new HashSet<>(state.verified.keySet()) : Set.of();
        UUID prevLockedTargetUuid = state.lastLockedTargetUuid;

        List<NavalAircraftEntity> reconPlanes = findActiveReconPlanes(player);
        boolean hasReconRelay = !reconPlanes.isEmpty();
        boolean contactsPayloadChanged = false;
        boolean dueScan = false;
        if (radars <= 0 && sonars <= 0 && !hasReconRelay) {
            if (hadVerified || !state.auxVerified.isEmpty() || !state.cachedContacts.isEmpty()) {
                state.verified.clear();
                state.auxVerified.clear();
                state.cachedContacts = List.of();
                contactsPayloadChanged = true;
            }
        } else {
            dueScan = state.lastScanTick == Long.MIN_VALUE
                    || now - state.lastScanTick >= SCAN_INTERVAL_TICKS
                    || sensorChanged
                    || (hasReconRelay && state.verified.isEmpty());
            boolean dueAuxScan = state.lastAuxScanTick == Long.MIN_VALUE
                    || now - state.lastAuxScanTick >= AUX_IFF_SCAN_INTERVAL_TICKS
                    || sensorChanged;
            if (dueScan) {
                state.lastScanTick = now;
                contactsPayloadChanged = performPassiveScan(player, data, state, sensor, radars, sonars, reconPlanes, now);
            } else {
                contactsPayloadChanged = pruneVerifiedContacts(player, state, sensor, radars, sonars, reconPlanes, now);
            }
            if (dueAuxScan && (radars > 0 || sonars > 0)) {
                state.lastAuxScanTick = now;
                if (performAuxIffScan(player, state, sensor, radars, sonars, now)) {
                    contactsPayloadChanged = true;
                }
            }
        }
        boolean verifiedMembershipChanged = hadVerified
                ? !prevVerifiedUuids.equals(state.verified.keySet())
                : !state.verified.isEmpty();

        // BVR 锁定快照：仅结构变更（换锁/状态变化/清零）即时下发，同目标坐标移动严格遵守 5 tick 限频。
        BvrLockSnapshot prevBvr = state.bvrLock;
        UUID currentLockUuid = data.fireControlActive() && data.lockState().hasLock()
                ? data.lockState().targetUuid() : null;
        LockStatus currentLockStatus = data.fireControlActive() && data.lockState().hasLock()
                ? data.lockState().status() : null;
        boolean lockAlertChanged = !Objects.equals(currentLockUuid, prevLockedTargetUuid)
                || currentLockStatus != state.lastLockStatus;
        boolean bvrCandidateActive = currentLockUuid != null && currentLockStatus != LockStatus.OCCLUDED;
        boolean bvrHeartbeatIntervalDue = state.lastBvrSyncTick == Long.MIN_VALUE
                || now - state.lastBvrSyncTick >= BVR_SYNC_INTERVAL_TICKS;
        BvrLockSnapshot nextBvr;
        if (!bvrCandidateActive) {
            nextBvr = null;
        } else if (lockAlertChanged || prevBvr == null || bvrHeartbeatIntervalDue) {
            nextBvr = buildBvrLockSnapshot(player, data, level);
        } else {
            Entity lockedEntity = level.getEntity(currentLockUuid);
            nextBvr = (lockedEntity instanceof LivingEntity living && living.isAlive()) ? prevBvr : null;
        }
        boolean bvrStructuralChange = isBvrStructuralChange(prevBvr, nextBvr);
        state.lastLockedTargetUuid = currentLockUuid;
        state.lastLockStatus = currentLockStatus;

        // 去重传感器磨损结算：雷达仅火控有效锁定时累计 400t；声呐存在有效水下接触或水下锁定时每 tick 至多 +1。
        boolean radarLockActive = data.fireControlActive() && data.lockState().lineOfSightValid();
        boolean lockedTargetUnderwater = false;
        if (radarLockActive && currentLockUuid != null) {
            Entity locked = level.getEntity(currentLockUuid);
            lockedTargetUnderwater = locked instanceof LivingEntity living && living.isAlive() && isUnderwaterTarget(living);
        }
        boolean hasUnderwaterPassive = sonars > 0 && hasValidUnderwaterContact(state, now);
        boolean sonarWorking = sonars > 0 && (hasUnderwaterPassive || lockedTargetUnderwater);
        PlayerRiggingSurvivalController.tickSensorWearDeduplicated(player, data, radarLockActive, sonarWorking, now);

        DetectionAlertState prevSelfAlert = LAST_SENT_ALERTS.getOrDefault(playerId, DetectionAlertState.NONE);
        DetectionAlertState selfAlert = (dueScan || sensorChanged || state.lastSyncTick == Long.MIN_VALUE)
                ? computeAlertStateFor(playerId)
                : prevSelfAlert;
        boolean selfAlertChanged = selfAlert != prevSelfAlert;

        boolean bvrHeartbeatDue = nextBvr != null && bvrHeartbeatIntervalDue;
        if (bvrStructuralChange || bvrHeartbeatDue) {
            state.bvrLock = nextBvr;
            state.publishedBvrTick = nextBvr != null ? now : 0L;
            state.lastBvrSyncTick = now;
        }
        if (sensorChanged || contactsPayloadChanged || bvrStructuralChange || selfAlertChanged
                || bvrHeartbeatDue || state.lastSyncTick == Long.MIN_VALUE) {
            state.lastSyncTick = now;
            LAST_SENT_ALERTS.put(playerId, selfAlert);
            // 严格发送已发布 BVR 样本与其发布刻：被动接触或件数变化附带旧 bvrLock 时不推进 publishedBvrTick，绝不绕过 5t 限频或续命客户端 TTL。
            RiggingSensorSnapshotPayload payload = new RiggingSensorSnapshotPayload(
                    state.publishedBvrTick, radars, sonars, selfAlert, state.bvrLock, state.cachedContacts,
                    state.lastMaxUnderwaterRange);
            state.lastSentPayload = payload;
            PlayerRiggingNetworking.syncSensorSnapshot(player, payload);
        }

        // 以完整 verified 成员变化 + 锁定变化驱动告警重算（不受 12 项截断影响）。
        MinecraftServer server = level.getServer();
        if (server != null && (verifiedMembershipChanged || lockAlertChanged)) {
            Set<UUID> affectedPlayerTargets = new HashSet<>();
            if (!prevVerifiedUuids.isEmpty()) {
                affectedPlayerTargets.addAll(prevVerifiedUuids);
            }
            if (!state.verified.isEmpty()) {
                affectedPlayerTargets.addAll(state.verified.keySet());
            }
            if (prevLockedTargetUuid != null) {
                affectedPlayerTargets.add(prevLockedTargetUuid);
            }
            if (currentLockUuid != null) {
                affectedPlayerTargets.add(currentLockUuid);
            }
            for (UUID targetUuid : affectedPlayerTargets) {
                if (targetUuid.equals(playerId)) continue;
                ServerPlayer targetPlayer = server.getPlayerList().getPlayer(targetUuid);
                if (targetPlayer != null && targetPlayer.isAlive()) {
                    pushAlertTransitionIfChanged(targetPlayer, now);
                }
            }
        }
    }

    // 锁定/换锁/解锁的即时快照同步：绝不重复执行被动扫描与耐久磨损。
    public static void syncImmediateOnLockChange(ServerPlayer player, PlayerRiggingData data, long now) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !data.transformed() || !data.hasCore()) return;
        UUID playerId = player.getUUID();
        DetectorState state = DETECTORS.computeIfAbsent(playerId, ignored -> new DetectorState());
        ServerLevel level = player.serverLevel();
        state.dimension = level.dimension();

        Set<UUID> affected = new HashSet<>();
        if (state.lastLockedTargetUuid != null) {
            affected.add(state.lastLockedTargetUuid);
        }

        RiggingStatsSnapshot stats = data.effectiveSnapshot(now);
        state.lastRadarCount = stats.activeRadarCount();
        state.lastSonarCount = stats.activeSonarCount();
        state.lastMaxUnderwaterRange = (float) stats.sensorProfile().maxUnderwaterLockRange();

        UUID currentLockUuid = data.fireControlActive() && data.lockState().hasLock()
                ? data.lockState().targetUuid() : null;
        LockStatus currentLockStatus = data.fireControlActive() && data.lockState().hasLock()
                ? data.lockState().status() : null;
        if (currentLockUuid != null) {
            affected.add(currentLockUuid);
        }
        state.lastLockedTargetUuid = currentLockUuid;
        state.lastLockStatus = currentLockStatus;

        BvrLockSnapshot nextBvr = buildBvrLockSnapshot(player, data, level);
        state.bvrLock = nextBvr;
        state.publishedBvrTick = nextBvr != null ? now : 0L;
        state.lastSyncTick = now;
        state.lastBvrSyncTick = now;

        DetectionAlertState selfAlert = computeAlertStateFor(playerId);
        LAST_SENT_ALERTS.put(playerId, selfAlert);
        RiggingSensorSnapshotPayload payload = new RiggingSensorSnapshotPayload(
                state.publishedBvrTick, state.lastRadarCount, state.lastSonarCount, selfAlert,
                state.bvrLock, state.cachedContacts, state.lastMaxUnderwaterRange);
        state.lastSentPayload = payload;
        PlayerRiggingNetworking.syncSensorSnapshot(player, payload);

        MinecraftServer server = level.getServer();
        if (server != null) {
            for (UUID targetUuid : affected) {
                if (targetUuid.equals(playerId)) continue;
                ServerPlayer targetPlayer = server.getPlayerList().getPlayer(targetUuid);
                if (targetPlayer != null && targetPlayer.isAlive()) {
                    pushAlertTransitionIfChanged(targetPlayer, now);
                }
            }
        }
    }

    public static void clearPlayer(@Nullable ServerPlayer player) {
        if (player == null) return;
        clearPlayer(player.getUUID(), player.getServer(), player, false);
    }

    // 跨维/重生/死亡/离线统一清理：既注销其作为探测者的全部接触，也清除其他探测者对其持有的旧接触与旧锁定告警。
    public static void clearPlayerAndTargetRelations(@Nullable ServerPlayer player, boolean sendClearPacket) {
        if (player == null) return;
        clearPlayer(player.getUUID(), player.getServer(), sendClearPacket ? player : null, true);
    }

    public static void clearPlayer(@Nullable UUID playerId, @Nullable MinecraftServer server, @Nullable ServerPlayer onlinePlayer) {
        clearPlayer(playerId, server, onlinePlayer, true);
    }

    private static void clearPlayer(@Nullable UUID playerId, @Nullable MinecraftServer server,
                                    @Nullable ServerPlayer onlinePlayer, boolean purgeAsTarget) {
        if (playerId == null) return;
        DetectorState removed = DETECTORS.remove(playerId);

        if (purgeAsTarget) {
            for (var entry : DETECTORS.entrySet()) {
                DetectorState other = entry.getValue();
                boolean changed = false;
                if (other.verified.remove(playerId) != null) {
                    rebuildCachedContacts(other);
                    changed = true;
                }
                if (playerId.equals(other.lastLockedTargetUuid)) {
                    other.lastLockedTargetUuid = null;
                    other.lastLockStatus = null;
                    other.bvrLock = null;
                    other.publishedBvrTick = 0L;
                    changed = true;
                }
                if (changed) {
                    other.lastSyncTick = Long.MIN_VALUE;
                    if (server != null) {
                        ServerPlayer observer = server.getPlayerList().getPlayer(entry.getKey());
                        if (observer != null && observer.isAlive()) {
                            DetectionAlertState obsAlert = LAST_SENT_ALERTS.getOrDefault(entry.getKey(), DetectionAlertState.NONE);
                            RiggingSensorSnapshotPayload payload = new RiggingSensorSnapshotPayload(
                                    other.publishedBvrTick, other.lastRadarCount, other.lastSonarCount,
                                    obsAlert, other.bvrLock, other.cachedContacts, other.lastMaxUnderwaterRange);
                            other.lastSentPayload = payload;
                            PlayerRiggingNetworking.syncSensorSnapshot(observer, payload);
                        }
                    }
                }
            }
        }

        if (onlinePlayer != null && !onlinePlayer.level().isClientSide) {
            long now = PlayerRiggingRules.overworldGameTime(onlinePlayer);
            DetectionAlertState alert = computeAlertStateFor(playerId);
            LAST_SENT_ALERTS.put(playerId, alert);
            PlayerRiggingNetworking.syncSensorSnapshot(onlinePlayer, new RiggingSensorSnapshotPayload(
                    now, 0, 0, alert, null, List.of()));
        } else {
            LAST_SENT_ALERTS.remove(playerId);
        }

        if (removed != null && server != null) {
            Set<UUID> affected = new HashSet<>(removed.verified.keySet());
            if (removed.lastLockedTargetUuid != null) {
                affected.add(removed.lastLockedTargetUuid);
            }
            long now = server.overworld().getGameTime();
            for (UUID targetUuid : affected) {
                if (targetUuid.equals(playerId)) continue;
                ServerPlayer targetPlayer = server.getPlayerList().getPlayer(targetUuid);
                if (targetPlayer != null && targetPlayer.isAlive()) {
                    pushAlertTransitionIfChanged(targetPlayer, now);
                }
            }
        }
    }

    public static void clearAll() {
        DETECTORS.clear();
        LAST_SENT_ALERTS.clear();
    }

    // 供测试与外部系统只读查询当前观测者可见的被动接触快照。
    public static List<PassiveContact> activeContactsFor(UUID viewerId) {
        if (viewerId == null) return List.of();
        List<PassiveContact> visible = new ArrayList<>();
        for (var entry : DETECTORS.entrySet()) {
            UUID detectorId = entry.getKey();
            DetectorState st = entry.getValue();
            for (PassiveContact contact : st.cachedContacts) {
                if (visibilityPolicy.canObserveContact(viewerId, detectorId, contact.entityId())) {
                    visible.add(contact);
                }
            }
        }
        visible.sort(Comparator.comparingInt(PassiveContact::distanceMeters));
        return visible.size() > RiggingSensorSnapshotPayload.MAX_CONTACTS
                ? List.copyOf(visible.subList(0, RiggingSensorSnapshotPayload.MAX_CONTACTS))
                : List.copyOf(visible);
    }

    public static @Nullable BvrLockSnapshot activeBvrLockFor(UUID playerId) {
        if (playerId == null) return null;
        DetectorState st = DETECTORS.get(playerId);
        return st != null ? st.bvrLock : null;
    }

    public static @Nullable RiggingSensorSnapshotPayload lastSentPayloadFor(UUID playerId) {
        if (playerId == null) return null;
        DetectorState st = DETECTORS.get(playerId);
        return st != null ? st.lastSentPayload : null;
    }

    public static DetectionAlertState lastSentAlertFor(UUID playerId) {
        return playerId == null ? DetectionAlertState.NONE : LAST_SENT_ALERTS.getOrDefault(playerId, DetectionAlertState.NONE);
    }

    public static DetectionAlertState alertStateFor(UUID targetPlayerId, @Nullable MinecraftServer server) {
        return computeAlertStateFor(targetPlayerId);
    }

    private static boolean isBvrStructuralChange(@Nullable BvrLockSnapshot prev, @Nullable BvrLockSnapshot next) {
        if (prev == null && next == null) return false;
        if (prev == null || next == null) return true;
        return prev.entityId() != next.entityId()
                || prev.status() != next.status()
                || prev.abyssalTier() != next.abyssalTier()
                || prev.flagship() != next.flagship()
                || !Objects.equals(prev.displayNameKey(), next.displayNameKey());
    }

    // 检索当前玩家同维度、存活且距母舰 <= 128 格的在空彩云侦察机（用于有限中继索敌）。
    public static List<NavalAircraftEntity> findActiveReconPlanes(ServerPlayer player) {
        if (!PlayerRiggingRules.hasData(player)) return List.of();
        PlayerRiggingData data = player.getData(com.lex0v0.piranport.registry.ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasAnyActiveSortie()) return List.of();
        ServerLevel level = player.serverLevel();
        double maxDistSqr = AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE;
        List<NavalAircraftEntity> planes = new ArrayList<>(2);
        for (int slot = 0; slot < PlayerRiggingData.WEAPON_WARMUP_SLOTS; slot++) {
            UUID entId = data.activeSortieEntityUuid(slot);
            if (entId == null) continue;
            Entity ent = level.getEntity(entId);
            if (ent instanceof NavalAircraftEntity plane && !plane.isTerminated() && !plane.isHostile()
                    && plane.role() == AircraftRole.RECONNAISSANCE
                    && plane.level().dimension() == level.dimension()
                    && plane.position().distanceToSqr(player.position()) <= maxDistSqr) {
                planes.add(plane);
            }
        }
        return planes;
    }

    // 彩云中继双段独立校验：母舰↔彩云<=128格（无线链），彩云高空眼位↔合法非水下目标<=128格且 COLLIDER 无遮挡；排除完全水下实体（isUnderWater）与第 5/6 档潜靶（不误杀浮在水面的舰船）。
    public static boolean isReconRelayTargetVisible(ServerPlayer player, LivingEntity target) {
        return isReconRelayTargetVisible(player, target, findActiveReconPlanes(player));
    }

    private static boolean isReconRelayTargetVisible(ServerPlayer player, LivingEntity target,
                                                     List<NavalAircraftEntity> planes) {
        if (planes == null || planes.isEmpty()) return false;
        if (!isReconRelayTargetEligible(player, target)) return false;
        ServerLevel level = player.serverLevel();
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double maxRelaySqr = AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE;
        for (NavalAircraftEntity plane : planes) {
            Vec3 reconEye = plane.position().add(0.0, 0.5, 0.0);
            if (reconEye.distanceToSqr(targetCenter) > maxRelaySqr) continue;
            if (!isSegmentChunksLoaded(level, reconEye, targetCenter)) continue;
            HitResult clip = level.clip(new ClipContext(
                    reconEye, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, plane));
            if (clip.getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    private static boolean isReconRelayTargetEligible(ServerPlayer player, LivingEntity target) {
        if (target == null || !target.isAlive() || target.isSpectator()
                || target.level().dimension() != player.level().dimension()) {
            return false;
        }
        if (target.isUnderWater()) return false;
        if (target instanceof NavalTargetDummyEntity dummy && dummy.preset().submerged()) return false;
        return isEligiblePassiveTarget(player, target);
    }

    private static boolean isReconRelayWithinRange(ServerPlayer player, LivingEntity target,
                                                   List<NavalAircraftEntity> planes) {
        if (planes == null || planes.isEmpty() || !isReconRelayTargetEligible(player, target)) return false;
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double maxRelaySqr = AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE;
        for (NavalAircraftEntity plane : planes) {
            Vec3 reconEye = plane.position().add(0.0, 0.5, 0.0);
            if (reconEye.distanceToSqr(targetCenter) <= maxRelaySqr) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasActiveReconRelayFor(ServerPlayer player, UUID targetUuid) {
        if (targetUuid == null) return false;
        Entity ent = player.serverLevel().getEntity(targetUuid);
        return ent instanceof LivingEntity living && isReconRelayTargetVisible(player, living);
    }

    private static boolean performPassiveScan(ServerPlayer player, PlayerRiggingData data, DetectorState state,
                                              LockSensorProfile sensor, int radars, int sonars,
                                              List<NavalAircraftEntity> reconPlanes, long now) {
        double maxScanRange = Math.max(
                radars > 0 ? sensor.maxLockRange() : 0.0,
                sonars > 0 ? sensor.maxUnderwaterLockRange() : 0.0);
        if (!reconPlanes.isEmpty()) {
            maxScanRange = Math.max(maxScanRange, AircraftBallisticsMath.RECON_RELAY_MAX_RANGE);
        }
        if (maxScanRange <= 0.0) {
            boolean had = !state.verified.isEmpty();
            state.verified.clear();
            state.cachedContacts = List.of();
            return had;
        }

        Vec3 eye = player.getEyePosition();
        AABB box = player.getBoundingBox().inflate(maxScanRange);
        List<LivingEntity> candidates = player.serverLevel().getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (!isEligiblePassiveTarget(player, e)) return false;
            boolean underwater = isUnderwaterTarget(e);
            double distSqr = eye.distanceToSqr(e.getBoundingBox().getCenter());
            boolean relayEligible = !reconPlanes.isEmpty()
                    && !e.isUnderWater()
                    && !(e instanceof NavalTargetDummyEntity dummy && dummy.preset().submerged())
                    && distSqr <= AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE;
            boolean selfEligible = FireControlLockState.isTargetWithinSelfSensorRange(
                    e, underwater, sensor, distSqr, true, radars, sonars);
            return selfEligible || relayEligible;
        });

        Map<UUID, LivingEntity> byUuid = new HashMap<>(candidates.size());
        for (LivingEntity cand : candidates) {
            byUuid.put(cand.getUUID(), cand);
        }

        // 先剔除已离开范围/死亡/不合规/超过 30t 有效期的旧接触；保留未到期的旧接触仅沿用上次 LOS 验证通过时的坐标，绝不偷更新墙后新位置。
        state.verified.entrySet().removeIf(e -> !byUuid.containsKey(e.getKey())
                || now - e.getValue().verifiedTick > CONTACT_TTL_TICKS
                || (e.getValue().source == ObservationSource.RECON_RELAY && reconPlanes.isEmpty()));

        // 第 1 席（独占）：优先复核当前火控锁定目标（若在候选集中）。
        UUID lockedUuid = data.fireControlActive() && data.lockState().hasLock() ? data.lockState().targetUuid() : null;
        if (lockedUuid != null) {
            LivingEntity lockedCand = byUuid.get(lockedUuid);
            if (lockedCand != null) {
                verifyCandidateLos(player, state, eye, lockedCand, sensor, radars, sonars, reconPlanes, now);
            }
        }

        // 其余 4 席：对非锁定候选按 UUID 稳定排序后 round-robin 轮转，防止墙后近目标饿死开阔水域远目标。
        List<LivingEntity> rrList = new ArrayList<>(candidates.size());
        for (LivingEntity cand : candidates) {
            if (!cand.getUUID().equals(lockedUuid)) {
                rrList.add(cand);
            }
        }
        rrList.sort(Comparator.comparing(Entity::getUUID));
        int count = rrList.size();
        if (count > 0) {
            int start = Math.floorMod(state.roundRobinCursor, count);
            int checks = Math.min(ROUND_ROBIN_BUDGET_PER_SCAN, count);
            for (int i = 0; i < checks; i++) {
                LivingEntity cand = rrList.get((start + i) % count);
                verifyCandidateLos(player, state, eye, cand, sensor, radars, sonars, reconPlanes, now);
            }
            state.roundRobinCursor = (start + checks) % count;
        } else {
            state.roundRobinCursor = 0;
        }

        return rebuildCachedContacts(state);
    }

    // 仅在 LOS（本舰直视优先，其次彩云高空无遮挡中继）校验通过瞬间更新坐标、距离与媒介，杜绝宽限/缓存期泄漏墙后移动位置。
    private static void verifyCandidateLos(ServerPlayer player, DetectorState state, Vec3 eye, LivingEntity cand,
                                           LockSensorProfile sensor, int radars, int sonars,
                                           List<NavalAircraftEntity> reconPlanes, long now) {
        Vec3 center = cand.getBoundingBox().getCenter();
        boolean underwater = isUnderwaterTarget(cand);
        double distSqr = eye.distanceToSqr(center);
        boolean allowSelf = FireControlLockState.isTargetWithinSelfSensorRange(
                cand, underwater, sensor, distSqr, true, radars, sonars);
        if (allowSelf && hasPassiveLineOfSight(player, eye, center)) {
            int dist = (int) Math.round(eye.distanceTo(center));
            SensorMedium medium = (underwater && sonars > 0) ? SensorMedium.SONAR_UNDERWATER : SensorMedium.RADAR_SURFACE;
            state.verified.put(cand.getUUID(), new VerifiedEntry(
                    cand.getUUID(), cand.getId(), medium, ObservationSource.SELF, FactionDisposition.HOSTILE,
                    center, dist, now, abyssalTierOf(cand), isAbyssalFlagship(cand)));
            return;
        }
        if (!underwater && !reconPlanes.isEmpty() && isReconRelayTargetVisible(player, cand, reconPlanes)) {
            int dist = (int) Math.round(eye.distanceTo(center));
            state.verified.put(cand.getUUID(), new VerifiedEntry(
                    cand.getUUID(), cand.getId(), SensorMedium.RADAR_SURFACE, ObservationSource.RECON_RELAY, FactionDisposition.HOSTILE,
                    center, dist, now, abyssalTierOf(cand), isAbyssalFlagship(cand)));
            return;
        }
        state.verified.remove(cand.getUUID());
    }

    // 独立低频辅助 IFF 扫描（20t）：覆盖中立/友方/野生全生物，按 NEUTRAL > FRIENDLY > PASSIVE 优先级截断，零磨损、零告警。
    private static boolean performAuxIffScan(ServerPlayer player, DetectorState state,
                                             LockSensorProfile sensor, int radars, int sonars, long now) {
        double maxScanRange = Math.max(
                radars > 0 ? sensor.maxLockRange() : 0.0,
                sonars > 0 ? sensor.maxUnderwaterLockRange() : 0.0);
        if (maxScanRange <= 0.0) {
            boolean had = !state.auxVerified.isEmpty();
            state.auxVerified.clear();
            return had && rebuildCachedContacts(state);
        }
        Vec3 eye = player.getEyePosition();
        AABB box = player.getBoundingBox().inflate(maxScanRange);
        record AuxCandidate(LivingEntity entity, FactionDisposition disp, boolean underwater, double distSqr) {}
        List<AuxCandidate> candidates = new ArrayList<>();
        for (LivingEntity e : player.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                living -> isEligibleAuxIffTarget(player, living))) {
            boolean underwater = isUnderwaterTarget(e);
            double distSqr = eye.distanceToSqr(e.getBoundingBox().getCenter());
            if (!FireControlLockState.isTargetWithinSelfSensorRange(e, underwater, sensor, distSqr, true, radars, sonars)) {
                continue;
            }
            candidates.add(new AuxCandidate(e, NavalFactionPolicy.dispositionOf(e, player), underwater, distSqr));
        }
        candidates.sort(Comparator.comparingInt((AuxCandidate c) -> c.disp().ordinal())
                .thenComparingDouble(AuxCandidate::distSqr)
                .thenComparingInt(c -> c.entity().getId()));
        state.auxVerified.clear();
        int added = 0;
        int losChecked = 0;
        for (AuxCandidate cand : candidates) {
            if (added >= RiggingSensorSnapshotPayload.MAX_AUX_IFF_CONTACTS || losChecked >= 20) break;
            losChecked++;
            Vec3 center = cand.entity().getBoundingBox().getCenter();
            if (!hasPassiveLineOfSight(player, eye, center)) continue;
            int dist = (int) Math.round(Math.sqrt(cand.distSqr()));
            SensorMedium medium = (cand.underwater() && sonars > 0)
                    ? SensorMedium.SONAR_UNDERWATER : SensorMedium.RADAR_SURFACE;
            state.auxVerified.put(cand.entity().getUUID(), new VerifiedEntry(
                    cand.entity().getUUID(), cand.entity().getId(), medium, ObservationSource.SELF,
                    cand.disp(), center, dist, now, abyssalTierOf(cand.entity()), isAbyssalFlagship(cand.entity())));
            added++;
        }
        return rebuildCachedContacts(state);
    }

    private static boolean pruneVerifiedContacts(ServerPlayer player, DetectorState state,
                                                 LockSensorProfile sensor, int radars, int sonars,
                                                 List<NavalAircraftEntity> reconPlanes, long now) {
        if (state.verified.isEmpty()) return false;
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        boolean removedAny = false;
        var it = state.verified.entrySet().iterator();
        while (it.hasNext()) {
            var mapEntry = it.next();
            UUID uuid = mapEntry.getKey();
            VerifiedEntry entry = mapEntry.getValue();
            if (entry == null || now - entry.verifiedTick > CONTACT_TTL_TICKS) {
                it.remove();
                removedAny = true;
                continue;
            }
            Entity entity = level.getEntity(uuid);
            if (!(entity instanceof LivingEntity living) || !isEligiblePassiveTarget(player, living)) {
                it.remove();
                removedAny = true;
                continue;
            }
            boolean underwater = entry.medium == SensorMedium.SONAR_UNDERWATER;
            if (entry.source == ObservationSource.RECON_RELAY) {
                if (underwater || !isReconRelayWithinRange(player, living, reconPlanes)) {
                    it.remove();
                    removedAny = true;
                }
                continue;
            }
            // 服务端超距与破隐失效剔除使用实体当前真实距离与隐匿状态，绝不泄漏新坐标。
            double distSqr = eye.distanceToSqr(living.getBoundingBox().getCenter());
            if (!FireControlLockState.isTargetWithinSelfSensorRange(living, underwater, sensor, distSqr, true, radars, sonars)) {
                it.remove();
                removedAny = true;
            }
        }
        return removedAny && rebuildCachedContacts(state);
    }

    private static boolean rebuildCachedContacts(DetectorState state) {
        List<PassiveContact> next = new ArrayList<>(RiggingSensorSnapshotPayload.MAX_CONTACTS);
        state.verified.values().stream()
                .sorted(Comparator.comparingInt(VerifiedEntry::distanceMeters).thenComparingInt(VerifiedEntry::entityId))
                .limit(RiggingSensorSnapshotPayload.MAX_HOSTILE_CONTACTS)
                .map(e -> new PassiveContact(e.entityId, e.medium, e.lastVerifiedCenter.x, e.lastVerifiedCenter.y,
                        e.lastVerifiedCenter.z, e.distanceMeters, FactionDisposition.HOSTILE, e.abyssalTier, e.flagship))
                .forEach(next::add);
        state.auxVerified.values().stream()
                .sorted(Comparator.comparingInt((VerifiedEntry e) -> e.disposition.ordinal())
                        .thenComparingInt(VerifiedEntry::distanceMeters)
                        .thenComparingInt(VerifiedEntry::entityId))
                .limit(RiggingSensorSnapshotPayload.MAX_AUX_IFF_CONTACTS)
                .map(e -> new PassiveContact(e.entityId, e.medium, e.lastVerifiedCenter.x, e.lastVerifiedCenter.y,
                        e.lastVerifiedCenter.z, e.distanceMeters, e.disposition, e.abyssalTier, e.flagship))
                .forEach(next::add);
        List<PassiveContact> immutable = List.copyOf(next);
        boolean changed = !immutable.equals(state.cachedContacts);
        state.cachedContacts = immutable;
        return changed;
    }

    private static @Nullable BvrLockSnapshot buildBvrLockSnapshot(ServerPlayer player, PlayerRiggingData data, ServerLevel level) {
        if (!data.fireControlActive() || !data.lockState().hasLock()) return null;
        LockStatus status = data.lockState().status();
        // 实心遮挡立即停报点：3s 宽限期绝不继续发送目标新坐标。
        if (status == LockStatus.OCCLUDED) return null;
        UUID targetUuid = data.lockState().targetUuid();
        if (targetUuid == null) return null;
        Entity target = level.getEntity(targetUuid);
        if (!(target instanceof LivingEntity living) || !living.isAlive()) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 center = living.getBoundingBox().getCenter();
        if (!isSegmentChunksLoaded(level, eye, center)) return null;
        int distMeters = (int) Math.round(eye.distanceTo(center));
        byte tier = abyssalTierOf(living);
        boolean flagship = isAbyssalFlagship(living);
        String nameKey = (living instanceof AbstractAbyssalShipEntity ship && !ship.hasCustomName())
                ? ship.activeSpec().identity().displayNameKey() : "";
        return new BvrLockSnapshot(living.getId(), center.x, center.y, center.z, distMeters, status, tier, flagship, nameKey);
    }

    private static boolean hasValidUnderwaterContact(DetectorState state, long now) {
        for (VerifiedEntry entry : state.verified.values()) {
            if (entry.medium == SensorMedium.SONAR_UNDERWATER && now - entry.verifiedTick <= CONTACT_TTL_TICKS) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUnderwaterTarget(LivingEntity entity) {
        return entity.isUnderWater() || entity.isInWater();
    }

    private static DetectionAlertState computeAlertStateFor(UUID targetPlayerId) {
        if (targetPlayerId == null || DETECTORS.isEmpty()) return DetectionAlertState.NONE;
        if (DETECTORS.size() == 1 && DETECTORS.containsKey(targetPlayerId)) return DetectionAlertState.NONE;
        DetectionAlertState best = DetectionAlertState.NONE;
        for (var entry : DETECTORS.entrySet()) {
            UUID detectorId = entry.getKey();
            if (detectorId.equals(targetPlayerId)) continue;
            DetectorState st = entry.getValue();
            if (targetPlayerId.equals(st.lastLockedTargetUuid)
                    && (st.lastLockStatus == LockStatus.TRACKING || st.lastLockStatus == LockStatus.OFF_ANGLE)) {
                return DetectionAlertState.LOCKED;
            }
            if (st.verified.containsKey(targetPlayerId)) {
                best = DetectionAlertState.DETECTED;
            }
        }
        return best;
    }

    // 告警跃迁通知：复用目标自身现有传感器状态并带 alertOnly 语义，避免向目标重发旧 BVR 坐标刷新客户端 TTL。
    private static void pushAlertTransitionIfChanged(ServerPlayer targetPlayer, long now) {
        UUID id = targetPlayer.getUUID();
        DetectionAlertState next = computeAlertStateFor(id);
        DetectionAlertState prev = LAST_SENT_ALERTS.getOrDefault(id, DetectionAlertState.NONE);
        if (next == prev) return;
        LAST_SENT_ALERTS.put(id, next);
        DetectorState own = DETECTORS.get(id);
        int radars = own != null ? Math.max(0, own.lastRadarCount) : 0;
        int sonars = own != null ? Math.max(0, own.lastSonarCount) : 0;
        List<PassiveContact> contacts = own != null ? own.cachedContacts : List.of();
        // 复用已发布的 BVR 样本与已发布刻（绝不夹带未节流的候选坐标或推进 publishedBvrTick），防止告警跃迁包续命客户端 TTL。
        BvrLockSnapshot ownBvr = own != null ? own.bvrLock : null;
        long ownBvrTick = own != null ? own.publishedBvrTick : 0L;
        float uwRange = own != null ? own.lastMaxUnderwaterRange : 0.0F;
        RiggingSensorSnapshotPayload payload = new RiggingSensorSnapshotPayload(
                ownBvrTick, radars, sonars, next, ownBvr, contacts, uwRange);
        if (own != null) {
            own.lastSentPayload = payload;
        }
        PlayerRiggingNetworking.syncSensorSnapshot(targetPlayer, payload);
    }
}
