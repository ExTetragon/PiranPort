package com.lex0v0.piranport.content.decisive;

import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.util.SavedDataCodecs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

// 深海意志世界决战簇极薄持久化（仅存 ClusterKey -> (weakenedMask, conquered)）。
public final class DecisiveClusterSavedData extends SavedData {
    private static final String DATA_NAME = "piranport_decisive_clusters";

    public record ClusterState(byte weakenedMask, boolean conquered) {
        public static final ClusterState EMPTY = new ClusterState((byte) 0, false);

        public boolean isWeakened(DecisiveSubNodeType node) {
            return node != null && node.isWeakened(weakenedMask);
        }

        public int weakenedCount() {
            return DecisiveSubNodeType.countWeakened(weakenedMask);
        }
    }

    public record PersistedDecisiveRun(
            UUID runId,
            BlockPos beaconPos,
            long clusterKey,
            boolean rematch,
            UUID bossUuid,
            List<UUID> participantUuids,
            List<UUID> escortUuids,
            List<UUID> turretUuids,
            byte liveWeakenedMask,
            boolean unweakenedEligible,
            long lastActivityGameTime,
            String bossVariant
    ) {
        public PersistedDecisiveRun(
                UUID runId,
                BlockPos beaconPos,
                long clusterKey,
                boolean rematch,
                UUID bossUuid,
                List<UUID> participantUuids,
                List<UUID> escortUuids,
                List<UUID> turretUuids,
                byte liveWeakenedMask,
                boolean unweakenedEligible,
                long lastActivityGameTime) {
            this(runId, beaconPos, clusterKey, rematch, bossUuid, participantUuids, escortUuids, turretUuids,
                    liveWeakenedMask, unweakenedEligible, lastActivityGameTime, "PACHINA");
        }

        public PersistedDecisiveRun {
            beaconPos = beaconPos.immutable();
            participantUuids = participantUuids == null ? List.of() : List.copyOf(participantUuids);
            escortUuids = escortUuids == null ? List.of() : List.copyOf(escortUuids);
            turretUuids = turretUuids == null ? List.of() : List.copyOf(turretUuids);
            liveWeakenedMask = (byte) (liveWeakenedMask & DecisiveSubNodeType.ALL_WEAKENED_MASK);
            lastActivityGameTime = Math.max(0L, lastActivityGameTime);
            bossVariant = (bossVariant == null || bossVariant.isBlank()) ? "PACHINA" : bossVariant;
        }
    }

    private final Map<Long, ClusterState> clusters = new HashMap<>();
    private final Map<BlockPos, PersistedDecisiveRun> activeRuns = new HashMap<>();
    private final Map<Long, Set<BlockPos>> subNodeRewardChests = new HashMap<>();

    public static SavedData.Factory<DecisiveClusterSavedData> factory() {
        return new SavedData.Factory<>(DecisiveClusterSavedData::new, DecisiveClusterSavedData::load);
    }

    public static DecisiveClusterSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public ClusterState stateOf(long clusterKey) {
        return clusters.getOrDefault(clusterKey, ClusterState.EMPTY);
    }

    public byte weakenedMask(long clusterKey) {
        return stateOf(clusterKey).weakenedMask();
    }

    public boolean isConquered(long clusterKey) {
        return stateOf(clusterKey).conquered();
    }

    public boolean markWeakened(long clusterKey, int nodeBit) {
        int bit = nodeBit & DecisiveSubNodeType.ALL_WEAKENED_MASK;
        if (bit == 0) return false;
        ClusterState prev = stateOf(clusterKey);
        byte nextMask = (byte) ((prev.weakenedMask() | bit) & DecisiveSubNodeType.ALL_WEAKENED_MASK);
        if (nextMask == prev.weakenedMask()) return false;
        clusters.put(clusterKey, new ClusterState(nextMask, prev.conquered()));
        setDirty();
        return true;
    }

    public boolean markConquered(long clusterKey) {
        ClusterState prev = stateOf(clusterKey);
        if (prev.conquered()) return false;
        clusters.put(clusterKey, new ClusterState(prev.weakenedMask(), true));
        setDirty();
        return true;
    }

    public List<PersistedDecisiveRun> activeRuns() {
        return activeRuns.isEmpty() ? List.of() : List.copyOf(activeRuns.values());
    }

    public void putActiveRun(PersistedDecisiveRun run) {
        Objects.requireNonNull(run);
        activeRuns.put(run.beaconPos().immutable(), run);
        setDirty();
    }

    public void removeActiveRun(BlockPos beaconPos) {
        if (beaconPos != null && activeRuns.remove(beaconPos) != null) {
            setDirty();
        }
    }

    public void addSubNodeRewardChest(long clusterKey, BlockPos pos) {
        if (pos == null) return;
        if (subNodeRewardChests.computeIfAbsent(clusterKey, k -> new LinkedHashSet<>()).add(pos.immutable())) {
            setDirty();
        }
    }

    public List<BlockPos> subNodeRewardChests(long clusterKey) {
        Set<BlockPos> set = subNodeRewardChests.get(clusterKey);
        return set == null || set.isEmpty() ? List.of() : List.copyOf(set);
    }

    public void removeSubNodeRewardChest(long clusterKey, BlockPos pos) {
        Set<BlockPos> set = subNodeRewardChests.get(clusterKey);
        if (set != null && set.remove(pos)) {
            if (set.isEmpty()) {
                subNodeRewardChests.remove(clusterKey);
            }
            setDirty();
        }
    }

    private record ClusterEntry(long key, byte mask, boolean conquered) {}
    private record RewardChestEntry(long clusterKey, List<BlockPos> chestPositions) {}
    private static final Codec<ClusterEntry> ENTRY_CODEC = RecordCodec.of(ClusterEntry.class);
    private static final Codec<PersistedDecisiveRun> ACTIVE_RUN_CODEC = RecordCodec.builder(PersistedDecisiveRun.class)
            .codec("beaconPos", SavedDataCodecs.PACKED_POS)
            .codec("participantUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "DecisiveRun.participants"))
            .defaultValue("participantUuids", List.of())
            .codec("escortUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "DecisiveRun.escorts"))
            .defaultValue("escortUuids", List.of())
            .codec("turretUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "DecisiveRun.turrets"))
            .defaultValue("turretUuids", List.of())
            .defaultValue("rematch", false)
            .defaultValue("liveWeakenedMask", (byte) 0)
            .defaultValue("unweakenedEligible", true)
            .defaultValue("lastActivityGameTime", 0L)
            .defaultValue("bossVariant", "PACHINA")
            .build();
    private static final Codec<RewardChestEntry> REWARD_CHEST_CODEC = RecordCodec.builder(RewardChestEntry.class)
            .codec("chestPositions", SavedDataCodecs.lenientList(SavedDataCodecs.PACKED_POS, "DecisiveRun.rewardChests"))
            .defaultValue("chestPositions", List.of())
            .build();

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        List<ClusterEntry> entries = new ArrayList<>(clusters.size());
        clusters.forEach((key, st) -> {
            if (st.weakenedMask() != 0 || st.conquered()) {
                entries.add(new ClusterEntry(key, st.weakenedMask(), st.conquered()));
            }
        });
        SavedDataCodecs.writeList(tag, "Clusters", ENTRY_CODEC, entries);
        SavedDataCodecs.writeList(tag, "ActiveDecisiveRuns", ACTIVE_RUN_CODEC, activeRuns.values());
        List<RewardChestEntry> chests = new ArrayList<>(subNodeRewardChests.size());
        subNodeRewardChests.forEach((key, positions) -> {
            if (!positions.isEmpty()) {
                chests.add(new RewardChestEntry(key, List.copyOf(positions)));
            }
        });
        SavedDataCodecs.writeList(tag, "SubNodeRewardChests", REWARD_CHEST_CODEC, chests);
        return tag;
    }

    public static DecisiveClusterSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        DecisiveClusterSavedData data = new DecisiveClusterSavedData();
        for (ClusterEntry e : SavedDataCodecs.readList(tag, "Clusters", ENTRY_CODEC)) {
            byte mask = (byte) (e.mask() & DecisiveSubNodeType.ALL_WEAKENED_MASK);
            if (mask != 0 || e.conquered()) {
                data.clusters.put(e.key(), new ClusterState(mask, e.conquered()));
            }
        }
        for (PersistedDecisiveRun run : SavedDataCodecs.readList(tag, "ActiveDecisiveRuns", ACTIVE_RUN_CODEC)) {
            if (run.runId() != null && run.beaconPos() != null && run.bossUuid() != null) {
                data.activeRuns.put(run.beaconPos().immutable(), run);
            }
        }
        for (RewardChestEntry entry : SavedDataCodecs.readList(tag, "SubNodeRewardChests", REWARD_CHEST_CODEC)) {
            if (!entry.chestPositions().isEmpty()) {
                Set<BlockPos> set = new LinkedHashSet<>();
                for (BlockPos p : entry.chestPositions()) {
                    if (p != null) set.add(p.immutable());
                }
                if (!set.isEmpty()) {
                    data.subNodeRewardChests.put(entry.clusterKey(), set);
                }
            }
        }
        return data;
    }
}
