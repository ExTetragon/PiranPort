package com.lex0v0.piranport.domain.abyssal;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One short-lived impact history per actual target. All times are server game ticks. */
public final class AbyssalFireSchedule {
    public static final int OPENING = 40;
    public static final int REPEAT = 12;
    private static final int WINDOW = 20;
    private static final int STEP = 4;
    private static final double THRESHOLD = 80.0;
    private final Map<UUID, List<Round>> byTarget = new HashMap<>();

    public record Volley(int arrivalTicks, int count, int spacing, float damage) {
        public Volley {
            if (arrivalTicks < 0 || count < 1 || count > 256 || spacing < 0
                    || !Float.isFinite(damage) || damage <= 0) {
                throw new IllegalArgumentException("Invalid predicted volley");
            }
        }
    }

    /** Ownership of this handle stays with one weapon slot until launch or transfer to a plane. */
    public static final class Round {
        private final UUID target;
        private final long start;
        private Volley volley;
        private long first;
        private long lastSeen;
        private int count;
        private int resolved;
        private BitSet failed;

        private Round(UUID target, long now, int delay, Volley volley) {
            this.target = target;
            this.start = now + delay;
            this.volley = volley;
            this.first = start + volley.arrivalTicks();
            this.lastSeen = now;
            this.count = volley.count();
        }

        public UUID target() { return target; }
        public long start() { return start; }
        public boolean pending() { return resolved < count; }

        public void touch(long now) { lastSeen = now; }

        // Confirm the actual load and pooled damage at the start, without choosing another delay.
        public void confirm(long now, Volley actual) {
            if (resolved != 0 || !pending()) return;
            volley = actual;
            count = actual.count();
            predict(now, actual.arrivalTicks());
        }

        public void predict(long now, int arrivalTicks) {
            touch(now);
            if (resolved == 0) first = now + Math.max(0, arrivalTicks);
        }

        public void resolve(boolean launched) {
            if (!pending()) return;
            if (!launched) {
                if (failed == null) failed = new BitSet();
                failed.set(resolved);
            }
            resolved++;
        }

        public void cancel() {
            count = resolved;
        }

        private long impact(int i) { return first + (long) i * volley.spacing(); }

        private boolean expired(long now) {
            if (lastSeen < now) cancel();
            return count == 0 || (!pending() && impact(count - 1) + WINDOW <= now);
        }
    }

    public Round plan(UUID target, long now, Volley volley, int allowance) {
        List<Round> rounds = byTarget.computeIfAbsent(target, ignored -> new ArrayList<>());
        int limit = Math.clamp(allowance, 0, OPENING);
        int delay = limit < STEP || rounds.isEmpty() ? 0 : choose(rounds, now + volley.arrivalTicks(), volley, limit);
        Round result = new Round(target, now, delay, volley);
        rounds.add(result);
        return result;
    }

    // A shot at t contributes to windows ending at t .. t+19. Look only at windows
    // touched by this volley. No allocation proportional to range or telegraph duration.
    private static int choose(List<Round> rounds, long first, Volley volley, int limit) {
        // A gap wider than the window creates separate, non-overlapping groups.
        boolean separate = volley.spacing() > WINDOW && volley.count() > 1;
        int groupSize = separate ? 1 : volley.count();
        int length = WINDOW + (groupSize - 1) * volley.spacing();
        double[] own = new double[length];
        double[] other = new double[length + limit];
        for (int i = 0; i < groupSize; i++) {
            for (int j = 0; j < WINDOW; j++) own[i * volley.spacing() + j] += volley.damage();
        }
        double[] peaks = new double[limit / STEP + 1];
        for (int g = 0; g < volley.count(); g += groupSize) {
            if (g > 0) java.util.Arrays.fill(other, 0.0);
            fill(rounds, first + (long) g * volley.spacing(), other);
            for (int i = 0; i < peaks.length; i++) {
                for (int j = 0; j < length; j++) {
                    peaks[i] = Math.max(peaks[i], own[j] + other[j + i * STEP]);
                }
                if (i == 0 && !separate && peaks[i] <= THRESHOLD) return 0;
            }
        }
        int best = 0;
        double cost = Double.POSITIVE_INFINITY;
        for (int i = 0; i < peaks.length; i++) {
            double score = Math.max(0, peaks[i] - THRESHOLD) + i * STEP * 0.5;
            if (score < cost) {
                best = i * STEP;
                cost = score;
            }
        }
        return best;
    }

    private static void fill(List<Round> rounds, long first, double[] sums) {
        for (Round round : rounds) {
            for (int i = 0; i < round.count; i++) {
                long offset = round.impact(i) - first;
                if (offset >= sums.length) break;
                if (offset <= -WINDOW || round.failed != null && round.failed.get(i)) continue;
                int end = Math.min(sums.length, (int) offset + WINDOW);
                for (int j = Math.max(0, (int) offset); j < end; j++) sums[j] += round.volley.damage();
            }
        }
    }

    public void finishTick(long now) {
        byTarget.values().removeIf(rounds -> {
            rounds.removeIf(round -> round.expired(now));
            return rounds.isEmpty();
        });
    }

    public boolean isEmpty() { return byTarget.isEmpty(); }
}
