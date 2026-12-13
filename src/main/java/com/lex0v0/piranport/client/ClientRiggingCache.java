package com.lex0v0.piranport.client;

import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.network.payload.RiggingFireEffectPayload;
import com.lex0v0.piranport.network.payload.RiggingFuelHeartbeatPayload;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.network.payload.RiggingSensorSnapshotPayload;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

// 纯数据结构客户端缓存，不引用客户端渲染类，避免专服载荷注册加载客户端依赖。
public final class ClientRiggingCache {
    public static final long BVR_SNAPSHOT_TTL_TICKS = 15L;
    public static final long MAWS_SNAPSHOT_TTL_TICKS = 15L;
    private static volatile PlayerRiggingSummary.SelfSummary self = PlayerRiggingSummary.SelfSummary.EMPTY;
    private static volatile RiggingSensorSnapshotPayload sensorSnapshot = RiggingSensorSnapshotPayload.EMPTY;
    private static volatile long bvrSnapshotLocalTick = -100L;
    private static volatile long mawsSnapshotLocalTick = -100L;
    private static volatile long lastBvrServerTick = Long.MIN_VALUE;
    private static volatile int lastOccludedEntityId = -1;
    private static volatile byte lastMenuTab = 0;
    private static volatile long serverClockOffset;
    private static volatile boolean hasClockOffset;
    private static final Map<Integer, PlayerRiggingSummary.AppearanceSnapshot> APPEARANCES = new ConcurrentHashMap<>();
    private static volatile Consumer<RiggingFireEffectPayload> fireEffectHandler;
    private static volatile Consumer<RiggingHitFeedbackPayload> hitFeedbackHandler;
    private static volatile Runnable fireControlExitHandler;
    private static volatile boolean localSubmarineWantDive;
    private static volatile boolean suppressLocalSurfaceJumpUntilRelease;

    private ClientRiggingCache() {}

    public static PlayerRiggingSummary.SelfSummary self() {
        return self;
    }

    public static RiggingSensorSnapshotPayload sensorSnapshot() {
        return sensorSnapshot;
    }

    public static long sensorSnapshotLocalTick() {
        return bvrSnapshotLocalTick;
    }

    public static boolean isBvrLockFresh(long localLevelTick) {
        if (sensorSnapshot.bvrLock() == null) return false;
        long age = localLevelTick - bvrSnapshotLocalTick;
        return age >= 0L && age <= BVR_SNAPSHOT_TTL_TICKS;
    }

    public static boolean isMawsThreatFresh(long localLevelTick) {
        if (!self.transformed() || self.mawsThreat() == null) return false;
        long age = localLevelTick - mawsSnapshotLocalTick;
        return age >= 0L && age <= MAWS_SNAPSHOT_TTL_TICKS;
    }

    public static boolean isLockedEntityOccluded(int entityId) {
        return entityId >= 0 && lastOccludedEntityId == entityId;
    }

    public static void updateSensorSnapshot(RiggingSensorSnapshotPayload payload, long localLevelTick) {
        RiggingSensorSnapshotPayload prev = sensorSnapshot;
        RiggingSensorSnapshotPayload next = payload == null ? RiggingSensorSnapshotPayload.EMPTY : payload;
        sensorSnapshot = next;
        if (next.bvrLock() == null) {
            if (prev.bvrLock() != null) {
                lastOccludedEntityId = prev.bvrLock().entityId();
            }
            bvrSnapshotLocalTick = -100L;
            lastBvrServerTick = Long.MIN_VALUE;
        } else {
            lastOccludedEntityId = -1;
            // 严格单调递增校验（nextTick > lastBvrServerTick）：防止被动包或告警包携带旧发布刻来回刷新客户端 BVR TTL。
            if (next.serverOverworldTick() > 0L && next.serverOverworldTick() > lastBvrServerTick) {
                bvrSnapshotLocalTick = localLevelTick;
                lastBvrServerTick = next.serverOverworldTick();
            }
        }
    }

    public static void clearSensorSnapshot() {
        sensorSnapshot = RiggingSensorSnapshotPayload.EMPTY;
        bvrSnapshotLocalTick = -100L;
        mawsSnapshotLocalTick = -100L;
        lastBvrServerTick = Long.MIN_VALUE;
        lastOccludedEntityId = -1;
    }

    public static byte lastMenuTab() {
        return lastMenuTab;
    }

    public static void setLastMenuTab(byte tab) {
        lastMenuTab = tab == 1 ? (byte) 1 : (byte) 0;
    }

    public static PlayerRiggingSummary.AppearanceSnapshot appearance(int entityId) {
        return APPEARANCES.getOrDefault(entityId, PlayerRiggingSummary.AppearanceSnapshot.EMPTY);
    }

    public static int appearanceCount() {
        return APPEARANCES.size();
    }

    public static void setFireControlExitHandler(Runnable handler) {
        fireControlExitHandler = handler;
    }

    public static void updateSelf(PlayerRiggingSummary.SelfSummary summary) {
        boolean wasFireControl = self.fireControlActive();
        self = summary == null ? PlayerRiggingSummary.SelfSummary.EMPTY : summary;
        if (!self.transformed() || self.mawsThreat() == null) {
            mawsSnapshotLocalTick = -100L;
        }
        if (self.combat().lockedEntityId() < 0) {
            lastOccludedEntityId = -1;
        }
        // 在收到退射控摘要瞬间同步触发退出回调，抢在同 tick 原版按键处理之前置位右键松手锁。
        if (wasFireControl && !self.fireControlActive()) {
            Runnable handler = fireControlExitHandler;
            if (handler != null) handler.run();
        }
    }

    // 用服务端主世界权威刻与客户端当前维度刻计算偏差，确保跨下界/末地时冷却与装填条零漂移。
    public static void updateSelfWithLocalClock(PlayerRiggingSummary.SelfSummary summary, long localLevelTick) {
        updateSelf(summary);
        mawsSnapshotLocalTick = (summary != null && summary.transformed() && summary.mawsThreat() != null)
                ? localLevelTick : -100L;
        if (summary != null && summary.serverOverworldTick() > 0L) {
            serverClockOffset = summary.serverOverworldTick() - localLevelTick;
            hasClockOffset = true;
        }
    }

    // 轻量燃料/潜航心跳原地修补摘要，不覆写 mawsSnapshotLocalTick，避免误续命过期 MAWS 告警。
    public static void applyFuelHeartbeat(RiggingFuelHeartbeatPayload payload, long localLevelTick) {
        if (payload == null) return;
        self = self.withFuelHeartbeat(
                payload.fuelAmount(),
                payload.fuelCapacity(),
                payload.diveTicksRemaining(),
                payload.maxDiveTicks(),
                payload.serverOverworldTick());
        if (payload.serverOverworldTick() > 0L) {
            serverClockOffset = payload.serverOverworldTick() - localLevelTick;
            hasClockOffset = true;
        }
    }

    public static long calibratedOverworldTick(long localLevelTick) {
        return hasClockOffset ? Math.max(0L, localLevelTick + serverClockOffset) : localLevelTick;
    }

    public static void updateAppearance(int entityId, PlayerRiggingSummary.AppearanceSnapshot snapshot) {
        if (snapshot == null || snapshot.isEmpty()) APPEARANCES.remove(entityId);
        else APPEARANCES.put(entityId, snapshot);
    }

    public static void removeAppearance(int entityId) {
        APPEARANCES.remove(entityId);
    }

    public static void clearAppearances() {
        APPEARANCES.clear();
    }

    public static void setFireEffectHandler(Consumer<RiggingFireEffectPayload> handler) {
        fireEffectHandler = handler;
    }

    public static void dispatchFireEffect(RiggingFireEffectPayload event) {
        Consumer<RiggingFireEffectPayload> handler = fireEffectHandler;
        if (handler != null && event != null) {
            handler.accept(event);
        }
    }

    public static void setHitFeedbackHandler(Consumer<RiggingHitFeedbackPayload> handler) {
        hitFeedbackHandler = handler;
    }

    public static void dispatchHitFeedback(RiggingHitFeedbackPayload event) {
        Consumer<RiggingHitFeedbackPayload> handler = hitFeedbackHandler;
        if (handler != null && event != null) {
            handler.accept(event);
        }
    }

    public static boolean isLocalSubmarineWantDive() {
        return localSubmarineWantDive;
    }

    public static void setLocalSubmarineWantDive(boolean wantDive) {
        localSubmarineWantDive = wantDive;
    }

    public static boolean isSuppressLocalSurfaceJumpUntilRelease() {
        return suppressLocalSurfaceJumpUntilRelease;
    }

    public static void setSuppressLocalSurfaceJumpUntilRelease(boolean suppress) {
        suppressLocalSurfaceJumpUntilRelease = suppress;
    }

    public static void clearLocalSurfaceNavigationState() {
        localSubmarineWantDive = false;
        suppressLocalSurfaceJumpUntilRelease = false;
    }

    public static void clear() {
        self = PlayerRiggingSummary.SelfSummary.EMPTY;
        sensorSnapshot = RiggingSensorSnapshotPayload.EMPTY;
        bvrSnapshotLocalTick = -100L;
        mawsSnapshotLocalTick = -100L;
        lastBvrServerTick = Long.MIN_VALUE;
        lastOccludedEntityId = -1;
        lastMenuTab = 0;
        serverClockOffset = 0L;
        hasClockOffset = false;
        localSubmarineWantDive = false;
        suppressLocalSurfaceJumpUntilRelease = false;
        APPEARANCES.clear();
    }
}
