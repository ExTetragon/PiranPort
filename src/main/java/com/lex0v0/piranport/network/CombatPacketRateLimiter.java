package com.lex0v0.piranport.network;

import com.lex0v0.piranport.network.payload.RiggingCombatActionPayload;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// 0.5.2-A 入口最前置分桶 C2S 频控：开火桶 2/tick（长按最多占 1 格优先保点击）、战术桶 12/tick、非法槽位立即同步 1/tick。
public final class CombatPacketRateLimiter {
    public static final int FIRE_BUCKET_MAX_PER_TICK = 2;
    public static final int HOLD_FIRE_MAX_PER_TICK = 1;
    public static final int TACTICAL_BUCKET_MAX_PER_TICK = 12;
    public static final int INVALID_SLOT_SYNC_MAX_PER_TICK = 1;

    private static final class TickBucket {
        int tick = Integer.MIN_VALUE;
        int fireTotal;
        int holdFire;
        int tactical;
        int invalidSlotSyncs;

        void resetIfNeeded(int serverTick) {
            if (tick != serverTick) {
                tick = serverTick;
                fireTotal = 0;
                holdFire = 0;
                tactical = 0;
                invalidSlotSyncs = 0;
            }
        }
    }

    private final Map<UUID, TickBucket> buckets = new ConcurrentHashMap<>();

    public static boolean isFireAction(byte action) {
        return action == RiggingCombatActionPayload.ACTION_FIRE
                || action == RiggingCombatActionPayload.ACTION_FIRE_HOLD
                || action == RiggingCombatActionPayload.ACTION_FIRE_FREE
                || action == RiggingCombatActionPayload.ACTION_FIRE_FREE_HOLD;
    }

    public static boolean isHoldFireAction(byte action) {
        return action == RiggingCombatActionPayload.ACTION_FIRE_HOLD
                || action == RiggingCombatActionPayload.ACTION_FIRE_FREE_HOLD;
    }

    public boolean tryAcquireAction(UUID playerId, int serverTick, byte action) {
        if (playerId == null) return false;
        TickBucket bucket = buckets.computeIfAbsent(playerId, k -> new TickBucket());
        synchronized (bucket) {
            bucket.resetIfNeeded(serverTick);
            if (isFireAction(action)) {
                if (bucket.fireTotal >= FIRE_BUCKET_MAX_PER_TICK) return false;
                if (isHoldFireAction(action) && bucket.holdFire >= HOLD_FIRE_MAX_PER_TICK) return false;
                bucket.fireTotal++;
                if (isHoldFireAction(action)) bucket.holdFire++;
                return true;
            }
            if (bucket.tactical >= TACTICAL_BUCKET_MAX_PER_TICK) return false;
            bucket.tactical++;
            return true;
        }
    }

    public boolean tryAcquireInvalidSlotSync(UUID playerId, int serverTick) {
        if (playerId == null) return false;
        TickBucket bucket = buckets.computeIfAbsent(playerId, k -> new TickBucket());
        synchronized (bucket) {
            bucket.resetIfNeeded(serverTick);
            if (bucket.invalidSlotSyncs >= INVALID_SLOT_SYNC_MAX_PER_TICK) return false;
            bucket.invalidSlotSyncs++;
            return true;
        }
    }

    public void remove(UUID playerId) {
        if (playerId != null) {
            buckets.remove(playerId);
        }
    }

    public void clear() {
        buckets.clear();
    }

    public int trackedPlayerCount() {
        return buckets.size();
    }
}
