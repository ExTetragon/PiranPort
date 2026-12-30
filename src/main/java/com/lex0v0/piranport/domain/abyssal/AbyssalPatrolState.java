package com.lex0v0.piranport.domain.abyssal;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Durable facts for one overworld ruin. Incomplete placement and unloaded guards are not kills. */
public final class AbyssalPatrolState {
    public enum Mode { DISABLED, LIMITED, VANILLA }
    public enum Kind { GUARD, PATROL, SUBMARINE, BATTLECRUISER }
    public record Member(UUID id, Kind kind) {}
    public record Snapshot(long key, List<Long> placed, boolean complete, long earliest, List<Member> members) {}

    private final Set<Long> placed = new HashSet<>();
    private final Map<UUID, Kind> members = new HashMap<>();
    private boolean complete;
    private long earliest;

    public static AbyssalPatrolState restore(Snapshot snapshot) {
        AbyssalPatrolState state = new AbyssalPatrolState();
        state.complete = snapshot.complete();
        state.earliest = snapshot.earliest();
        if (!state.complete) state.placed.addAll(snapshot.placed());
        for (Member member : snapshot.members()) state.members.put(member.id(), member.kind());
        return state;
    }

    public Snapshot snapshot(long key) {
        return new Snapshot(key, List.copyOf(placed), complete, earliest,
                members.entrySet().stream().map(e -> new Member(e.getKey(), e.getValue())).toList());
    }

    public void placed(long chunk, int required, long now) {
        if (!complete && required > 0 && placed.add(chunk) && placed.size() >= required) {
            complete = true;
            placed.clear();
            if (!members.containsValue(Kind.GUARD)) earliest = now + 6000;
        }
    }

    public void guard(UUID id) {
        members.put(id, Kind.GUARD);
    }

    public void removed(UUID id, long now) {
        if (members.remove(id) == Kind.GUARD && complete && !members.containsValue(Kind.GUARD)) {
            earliest = now + 6000;
        }
    }

    public static int cap(AbyssalGarrisonSite site, int difficulty) {
        return switch (site) {
            case SUPPLY_STATION -> Math.min(2, difficulty);
            case OUTPOST -> Math.min(3, difficulty + 1);
            case BASE -> difficulty + 1;
        };
    }

    public static int intervalTicks(AbyssalGarrisonSite site, int difficulty) {
        int easy = switch (site) {
            case SUPPLY_STATION -> 180;
            case OUTPOST -> 150;
            case BASE -> 120;
        };
        return (easy - (difficulty - 1) * 30) * 20;
    }

    public boolean permits(AbyssalGarrisonSite site, int difficulty, Kind kind, long now) {
        return complete && difficulty >= 1 && difficulty <= 3 && now >= earliest
                && kind != Kind.GUARD && !members.containsValue(Kind.GUARD)
                && members.size() < cap(site, difficulty)
                && (kind == Kind.PATROL || !members.containsValue(kind));
    }

    public boolean admit(AbyssalGarrisonSite site, int difficulty, Kind kind, UUID id, long now) {
        if (!permits(site, difficulty, kind, now) || members.containsKey(id)) return false;
        members.put(id, kind);
        earliest = now + intervalTicks(site, difficulty);
        return true;
    }
}
