package com.lex0v0.piranport.content.decisive;

import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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

    private final Map<Long, ClusterState> clusters = new HashMap<>();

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

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var entry : clusters.entrySet()) {
            ClusterState st = entry.getValue();
            if (st.weakenedMask() == 0 && !st.conquered()) continue;
            CompoundTag ct = new CompoundTag();
            ct.putLong("Key", entry.getKey());
            ct.putByte("Mask", st.weakenedMask());
            ct.putBoolean("Conquered", st.conquered());
            list.add(ct);
        }
        tag.put("Clusters", list);
        return tag;
    }

    public static DecisiveClusterSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        DecisiveClusterSavedData data = new DecisiveClusterSavedData();
        ListTag list = tag.getList("Clusters", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag ct = list.getCompound(i);
            long key = ct.getLong("Key");
            byte mask = (byte) (ct.getByte("Mask") & DecisiveSubNodeType.ALL_WEAKENED_MASK);
            boolean conquered = ct.getBoolean("Conquered");
            if (mask != 0 || conquered) {
                data.clusters.put(key, new ClusterState(mask, conquered));
            }
        }
        return data;
    }
}
