
package com.lex0v0.piranport.content.harbor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
            label = label.substring(0, label.offsetByCodePoints(0, length));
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
                    setDirty();
                }
                return updated;
            }
        }
        BoundContainerNode node = new BoundContainerNode(entry.nextNodeId, pos, label, kind, accessFace, offline);
        entry.nodes.add(node);
        entry.nextNodeId++;
        setDirty();
        return node;
    }

    public boolean removeNode(UUID harborId, int nodeId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        boolean removed = entry != null && entry.nodes.removeIf(node -> node.nodeId() == nodeId);
        if (removed) setDirty();
        return removed;
    }

    public void clearBindingsOnDismantle(UUID harborId) {
        HarborLogisticsEntry entry = harbors.get(harborId);
        if (entry != null && !entry.nodes.isEmpty()) {
            entry.nodes.clear();
            setDirty();
        }
    }

    public void removeHarbor(UUID harborId) {
        if (harbors.remove(harborId) != null) setDirty();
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

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag harborTags = new ListTag();
        harbors.forEach((harborId, entry) -> {
            CompoundTag harborTag = new CompoundTag();
            harborTag.putUUID("HarborId", harborId);
            harborTag.putInt("NextNodeId", entry.nextNodeId);
            harborTag.putLong("TotalExpeditionsCompleted", entry.totalExpeditionsCompleted);
            harborTag.putLong("TotalFuelRefinedMb", entry.totalFuelRefinedMb);
            ListTag nodeTags = new ListTag();
            for (BoundContainerNode node : entry.nodes) {
                CompoundTag nodeTag = new CompoundTag();
                nodeTag.putInt("NodeId", node.nodeId());
                nodeTag.putLong("Pos", node.pos().asLong());
                nodeTag.putString("Label", node.label());
                nodeTag.putString("Kind", node.kind().name());
                if (node.accessFace() != null) nodeTag.putString("AccessFace", node.accessFace().getSerializedName());
                nodeTag.putBoolean("Offline", node.offline());
                nodeTags.add(nodeTag);
            }
            harborTag.put("Nodes", nodeTags);
            ListTag expeditionTags = new ListTag();
            entry.activeExpeditions.forEach((taskId, slot) -> {
                CompoundTag taskTag = new CompoundTag();
                taskTag.putUUID("TaskId", taskId);
                taskTag.putLong("DeskPos", slot.deskPos().asLong());
                taskTag.putInt("TeamIndex", slot.teamIndex());
                expeditionTags.add(taskTag);
            });
            harborTag.put("ActiveExpeditions", expeditionTags);
            harborTags.add(harborTag);
        });
        tag.put("Harbors", harborTags);
        return tag;
    }

    public static HarborLogisticsSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        HarborLogisticsSavedData data = new HarborLogisticsSavedData();
        for (Tag value : tag.getList("Harbors", Tag.TAG_COMPOUND)) {
            CompoundTag harborTag = (CompoundTag) value;
            HarborLogisticsEntry entry = new HarborLogisticsEntry();
            entry.nextNodeId = harborTag.getInt("NextNodeId");
            entry.totalExpeditionsCompleted = harborTag.getLong("TotalExpeditionsCompleted");
            entry.totalFuelRefinedMb = harborTag.getLong("TotalFuelRefinedMb");
            for (Tag nodeValue : harborTag.getList("Nodes", Tag.TAG_COMPOUND)) {
                CompoundTag node = (CompoundTag) nodeValue;
                entry.nodes.add(new BoundContainerNode(node.getInt("NodeId"), BlockPos.of(node.getLong("Pos")),
                        node.getString("Label"), NodeKind.valueOf(node.getString("Kind")),
                        Direction.byName(node.getString("AccessFace")), node.getBoolean("Offline")));
            }
            for (Tag taskValue : harborTag.getList("ActiveExpeditions", Tag.TAG_COMPOUND)) {
                CompoundTag task = (CompoundTag) taskValue;
                entry.activeExpeditions.put(task.getUUID("TaskId"),
                        new ActiveExpeditionSlot(BlockPos.of(task.getLong("DeskPos")), task.getInt("TeamIndex")));
            }
            data.harbors.put(harborTag.getUUID("HarborId"), entry);
        }
        return data;
    }
}
