package com.lex0v0.piranport.content.entity.abyssal;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// 海空演习标靶共享统计器：按射手追踪 3s 齐射窗口与 30s 滚动分摊 DPS 及防空拦截次数。
final class TargetDummyDamageTracker {
    static final int BURST_SILENCE_TICKS = 60;
    static final int ROLLING_WINDOW_TICKS = 600;

    enum Bucket { HE_EXPLOSION, AP_SHELL, TORPEDO, MISSILE, OTHER }

    private record HitRecord(long tick, float damage, Bucket bucket) {}

    record Snapshot(int burstHits, float burstDamage, int windowHits, float windowDamage,
                    float windowDps, float heDamage, float apDamage, float torpedoDamage,
                    float missileDamage, float otherDamage, int interceptCount) {
        static final Snapshot EMPTY = new Snapshot(0, 0.0F, 0, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0);
    }

    private static final class Entry {
        long burstLastHitTick = Long.MIN_VALUE;
        int burstHits;
        float burstDamage;
        int interceptCount;
        final Deque<HitRecord> window = new ArrayDeque<>();

        void record(long now, float damage, Bucket bucket) {
            if (burstLastHitTick == Long.MIN_VALUE || now - burstLastHitTick > BURST_SILENCE_TICKS) {
                burstHits = 0;
                burstDamage = 0.0F;
            }
            burstLastHitTick = now;
            burstHits++;
            burstDamage += damage;
            window.addLast(new HitRecord(now, damage, bucket));
            prune(now);
        }

        void prune(long now) {
            while (!window.isEmpty() && now - window.peekFirst().tick() > ROLLING_WINDOW_TICKS) {
                window.removeFirst();
            }
        }

        Snapshot summarize(long now, boolean expireBurstOnSilence) {
            prune(now);
            float total = 0.0F;
            float he = 0.0F;
            float ap = 0.0F;
            float torpedo = 0.0F;
            float missile = 0.0F;
            float other = 0.0F;
            for (HitRecord rec : window) {
                total += rec.damage();
                switch (rec.bucket()) {
                    case HE_EXPLOSION -> he += rec.damage();
                    case AP_SHELL -> ap += rec.damage();
                    case TORPEDO -> torpedo += rec.damage();
                    case MISSILE -> missile += rec.damage();
                    case OTHER -> other += rec.damage();
                }
            }
            float spanSec = 1.0F;
            if (window.size() >= 2) {
                long ticks = Math.max(20L, window.peekLast().tick() - window.peekFirst().tick());
                spanSec = ticks / 20.0F;
            }
            float dps = window.isEmpty() ? 0.0F : total / spanSec;
            int outBurstHits = burstHits;
            float outBurstDamage = burstDamage;
            if (expireBurstOnSilence && (burstLastHitTick == Long.MIN_VALUE || now - burstLastHitTick > BURST_SILENCE_TICKS)) {
                outBurstHits = 0;
                outBurstDamage = 0.0F;
            }
            return new Snapshot(outBurstHits, outBurstDamage, window.size(), total, dps,
                    he, ap, torpedo, missile, other, interceptCount);
        }
    }

    private final Map<UUID, Entry> byShooter = new HashMap<>();
    private final boolean expireBurstOnSilence;

    TargetDummyDamageTracker(boolean expireBurstOnSilence) {
        this.expireBurstOnSilence = expireBurstOnSilence;
    }

    Snapshot record(UUID shooterId, long now, float damage, Bucket bucket) {
        Entry entry = byShooter.computeIfAbsent(shooterId, ignored -> new Entry());
        entry.record(now, damage, bucket);
        return entry.summarize(now, expireBurstOnSilence);
    }

    void recordIntercept(UUID shooterId) {
        byShooter.computeIfAbsent(shooterId, ignored -> new Entry()).interceptCount++;
    }

    Snapshot snapshotFor(UUID shooterId, long now) {
        Entry entry = byShooter.get(shooterId);
        return entry != null ? entry.summarize(now, expireBurstOnSilence) : Snapshot.EMPTY;
    }

    int aggregateWindowHits(long now) {
        int total = 0;
        for (Entry entry : byShooter.values()) {
            entry.prune(now);
            total += entry.window.size();
        }
        return total;
    }

    float aggregateWindowDamage(long now) {
        float total = 0.0F;
        for (Entry entry : byShooter.values()) {
            total += entry.summarize(now, expireBurstOnSilence).windowDamage();
        }
        return total;
    }

    float aggregateWindowDps(long now) {
        float total = 0.0F;
        for (Entry entry : byShooter.values()) {
            total += entry.summarize(now, expireBurstOnSilence).windowDps();
        }
        return total;
    }

    void clear() {
        byShooter.clear();
    }
}
