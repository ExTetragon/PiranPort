
package com.lex0v0.piranport.content.harbor;

import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.util.SavedDataCodecs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

// 主世界按港区 UUID 保存外部容器绑定、在途远征槽和累计港史。
public final class HarborLogisticsSavedData extends SavedData {
    public static final String DATA_NAME = "piranport_harbor_logistics";
    private static final int MAX_NODE_LABEL_LENGTH = 16;

    public enum NodeKind { ITEM, FLUID, BOTH }

    public record BoundContainerNode(int nodeId, BlockPos pos, String label, NodeKind kind,
                                     @Nullable Direction accessFace, boolean offline) {
        public BoundContainerNode {
            pos = pos.immutable();
            label = label.strip();
            int length = Math.min(MAX_NODE_LABEL_LENGTH, label.codePointCount(0, label.length()));
            label = label.substring(0, label.offsetByCodePoints(0, length)).strip();
        }
    }

    public record ActiveExpeditionSlot(BlockPos deskPos, int teamIndex) {
        public ActiveExpeditionSlot {
            deskPos = deskPos.immutable();
        }
    }

    public record HarborLogisticsSummary(int machineCount, int activeExpeditionCount, int pendingClaimCount,
                                         int boundContainerCount, int offlineOrOutOfRangeCount,
                                         long totalExpeditionsCompleted, long totalFuelRefinedMb) {
        public static final HarborLogisticsSummary EMPTY = new HarborLogisticsSummary(0, 0, 0, 0, 0, 0, 0);
    }

    private static final class HarborLogisticsEntry {
        private int nextNodeId = 1;
        private final List<BoundContainerNode> nodes = new ArrayList<>();
        private final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<BoundContainerNode> nodesById =
                new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
        private final Map<UUID, ActiveExpeditionSlot> activeExpeditions = new LinkedHashMap<>();
        private long totalExpeditionsCompleted;
        private long totalFuelRefinedMb;
    }

    private final Map<UUID, HarborLogisticsEntry> harbors = new LinkedHashMap<>();

    public static HarborLogisticsSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public static SavedData.Factory<HarborLogisticsSavedData> factory() {
        return new SavedData.Factory<>(HarborLogisticsSavedData::new, HarborLogisticsSavedData::load,
                DataFixTypes.LEVEL);
    }

    public List<BoundContainerNode> nodes(UUID harborId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        return entry == null ? List.of() : List.copyOf(entry.nodes);
    }

    // O(1) 零拷贝按编号查节点，避免热路径每次推送都触发 List.copyOf 与线性扫描。
    public @Nullable BoundContainerNode findNode(UUID harborId, int nodeId) {
        if (nodeId <= 0 || harborId == null) return null;
        HarborLogisticsEntry entry = harbors.get(harborId);
        return entry == null ? null : entry.nodesById.get(nodeId);
    }

    // 调用方传入规范化坐标。同一港内重绑同一位置保留编号和列表顺序。
    public BoundContainerNode addOrUpdateNode(UUID harborId, BlockPos pos, String label, NodeKind kind,
                                              @Nullable Direction accessFace, boolean offline) {
        HarborLogisticsEntry entry = harbors.computeIfAbsent(harborId, id -> new HarborLogisticsEntry());
        for (int i = 0; i < entry.nodes.size(); i++) {
            BoundContainerNode existing = entry.nodes.get(i);
            if (existing.pos().equals(pos)) {
                BoundContainerNode updated = new BoundContainerNode(existing.nodeId(), pos, label, kind,
                        accessFace, offline);
                if (!existing.equals(updated)) {
                    entry.nodes.set(i, updated);
                    entry.nodesById.put(updated.nodeId(), updated);
                    setDirty();
                }
                return updated;
            }
        }
        BoundContainerNode node = new BoundContainerNode(entry.nextNodeId, pos, label, kind, accessFace, offline);
        entry.nodes.add(node);
        entry.nodesById.put(node.nodeId(), node);
        entry.nextNodeId++;
        setDirty();
        return node;
    }

    public boolean removeNode(UUID harborId, int nodeId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        boolean removed = entry != null && entry.nodes.removeIf(node -> node.nodeId() == nodeId);
        if (removed) {
            entry.nodesById.remove(nodeId);
            setDirty();
        }
        return removed;
    }

    public void removeHarbor(UUID harborId) {
        if (harbors.remove(harborId) != null) setDirty();
    }

    public void seedHistory(UUID harborId, long totalExpeditionsCompleted, long totalFuelRefinedMb) {
        if (harborId == null) return;
        long exp = Math.max(0L, totalExpeditionsCompleted);
        long fuel = Math.max(0L, totalFuelRefinedMb);
        if (exp == 0L && fuel == 0L) return;
        HarborLogisticsEntry entry = harbors.computeIfAbsent(harborId, id -> new HarborLogisticsEntry());
        if (entry.totalExpeditionsCompleted != exp || entry.totalFuelRefinedMb != fuel) {
            entry.totalExpeditionsCompleted = exp;
            entry.totalFuelRefinedMb = fuel;
            setDirty();
        }
    }

    public void registerActiveExpedition(UUID harborId, UUID taskId, ActiveExpeditionSlot slot) {
        HarborLogisticsEntry entry = harbors.computeIfAbsent(harborId, id -> new HarborLogisticsEntry());
        if (entry.activeExpeditions.putIfAbsent(taskId, slot) == null) setDirty();
    }

    public void releaseActiveExpedition(UUID harborId, UUID taskId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        if (entry != null && entry.activeExpeditions.remove(taskId) != null) setDirty();
    }

    public Map<UUID, ActiveExpeditionSlot> activeExpeditions(UUID harborId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        return entry == null ? Map.of() : Map.copyOf(entry.activeExpeditions);
    }

    public int activeExpeditionCount(UUID harborId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        return entry == null ? 0 : entry.activeExpeditions.size();
    }

    public void recordExpeditionCompleted(UUID harborId) {
        harbors.computeIfAbsent(harborId, id -> new HarborLogisticsEntry()).totalExpeditionsCompleted++;
        setDirty();
    }

    public void recordFuelRefined(UUID harborId, long mb) {
        if (mb <= 0) return;
        harbors.computeIfAbsent(harborId, id -> new HarborLogisticsEntry()).totalFuelRefinedMb += mb;
        setDirty();
    }

    public long totalExpeditionsCompleted(UUID harborId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        return entry == null ? 0 : entry.totalExpeditionsCompleted;
    }

    public long totalFuelRefinedMb(UUID harborId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        return entry == null ? 0 : entry.totalFuelRefinedMb;
    }

    // outOfRangeCount 由调用方统计，排除已标记 offline 的节点。
    public HarborLogisticsSummary buildSummary(UUID harborId, int machineCount, int pendingClaimCount,
                                                int outOfRangeCount) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        if (entry == null) return new HarborLogisticsSummary(machineCount, 0, pendingClaimCount, 0, 0, 0, 0);

        int offlineCount = 0;
        for (BoundContainerNode node : entry.nodes) {
            if (node.offline()) offlineCount++;
        }
        return new HarborLogisticsSummary(machineCount, entry.activeExpeditions.size(), pendingClaimCount,
                entry.nodes.size(), offlineCount + outOfRangeCount,
                entry.totalExpeditionsCompleted, entry.totalFuelRefinedMb);
    }

    private record ExpeditionEntry(UUID taskId, BlockPos deskPos, int teamIndex) {}
    private record HarborEntryDto(UUID harborId, int nextNodeId, long totalExpeditionsCompleted,
                                  long totalFuelRefinedMb, List<BoundContainerNode> nodes,
                                  List<ExpeditionEntry> activeExpeditions) {}

    private static final Codec<BoundContainerNode> NODE_CODEC = RecordCodec.builder(BoundContainerNode.class)
            .codec("pos", SavedDataCodecs.PACKED_POS)
            .codec("accessFace", Direction.CODEC).nullable("accessFace")
            .defaultValue("label", "").defaultValue("offline", false).build();
    private static final Codec<ExpeditionEntry> EXPEDITION_CODEC = RecordCodec.builder(ExpeditionEntry.class)
            .codec("deskPos", SavedDataCodecs.PACKED_POS).build();
    private static final Codec<HarborEntryDto> HARBOR_CODEC = RecordCodec.builder(HarborEntryDto.class)
            .defaultValue("nextNodeId", 1)
            .defaultValue("totalExpeditionsCompleted", 0L)
            .defaultValue("totalFuelRefinedMb", 0L)
            .codec("nodes", SavedDataCodecs.lenientList(NODE_CODEC, "HarborLogistics.nodes"))
            .defaultValue("nodes", List.of())
            .codec("activeExpeditions", SavedDataCodecs.lenientList(EXPEDITION_CODEC, "HarborLogistics.activeExpeditions"))
            .defaultValue("activeExpeditions", List.of()).build();

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        List<HarborEntryDto> entries = new ArrayList<>(harbors.size());
        harbors.forEach((harborId, entry) -> {
            List<ExpeditionEntry> tasks = new ArrayList<>(entry.activeExpeditions.size());
            entry.activeExpeditions.forEach((taskId, slot) ->
                    tasks.add(new ExpeditionEntry(taskId, slot.deskPos(), slot.teamIndex())));
            entries.add(new HarborEntryDto(harborId, entry.nextNodeId,
                    entry.totalExpeditionsCompleted, entry.totalFuelRefinedMb, entry.nodes, tasks));
        });
        SavedDataCodecs.writeList(tag, "Harbors", HARBOR_CODEC, entries);
        return tag;
    }

    public static HarborLogisticsSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        HarborLogisticsSavedData data = new HarborLogisticsSavedData();
        for (HarborEntryDto dto : SavedDataCodecs.readList(tag, "Harbors", HARBOR_CODEC)) {
            HarborLogisticsEntry entry = new HarborLogisticsEntry();
            entry.nextNodeId = Math.max(1, dto.nextNodeId());
            entry.totalExpeditionsCompleted = Math.max(0L, dto.totalExpeditionsCompleted());
            entry.totalFuelRefinedMb = Math.max(0L, dto.totalFuelRefinedMb());
            for (BoundContainerNode node : dto.nodes()) {
                entry.nodes.add(node);
                entry.nodesById.put(node.nodeId(), node);
            }
            for (ExpeditionEntry task : dto.activeExpeditions()) {
                entry.activeExpeditions.put(task.taskId(), new ActiveExpeditionSlot(task.deskPos(), task.teamIndex()));
            }
            data.harbors.put(dto.harborId(), entry);
        }
        return data;
    }
}
