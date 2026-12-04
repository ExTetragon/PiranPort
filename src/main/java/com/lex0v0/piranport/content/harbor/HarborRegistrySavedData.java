package com.lex0v0.piranport.content.harbor;

import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

// 主世界港区中枢轻量持久化注册表（仅存已登记提督府坐标、领域设施位掩码与秘书舰投影 ID；全程零区块强加载）。
public final class HarborRegistrySavedData extends SavedData {
    public static final String DATA_NAME = "piranport_harbor_registry";

    public record HarborRecord(
            BlockPos admiraltyPos,
            int facilitiesMask,
            @Nullable ResourceLocation secretaryShipId,
            String customName) {
        public HarborRecord {
            admiraltyPos = admiraltyPos.immutable();
            facilitiesMask |= HarborFacilityType.ADMIRALTY.bitMask();
            customName = customName == null ? "" : customName;
        }
    }

    private final Map<BlockPos, HarborRecord> records = new LinkedHashMap<>();

    public HarborRegistrySavedData() {}

    public static SavedData.Factory<HarborRegistrySavedData> factory() {
        return new SavedData.Factory<>(HarborRegistrySavedData::new, HarborRegistrySavedData::load, DataFixTypes.LEVEL);
    }

    public static HarborRegistrySavedData get(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        return overworld.getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public static Optional<HarborRecord> findRecord(ServerLevel level, BlockPos admiraltyPos) {
        if (level == null || admiraltyPos == null) return Optional.empty();
        return Optional.ofNullable(get(level).records.get(admiraltyPos));
    }

    // 仅扫描目标提督府 ±12 格范围内已加载区块中的方块实体，绝不触发未加载区块强载。
    public static int scanLoadedFacilitiesMask(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            @Nullable BlockPos includedPos,
            @Nullable HarborFacilityType includedType,
            @Nullable BlockPos excludedPos) {
        int mask = HarborFacilityType.ADMIRALTY.bitMask();
        if (overworld == null || admiraltyPos == null || overworld.dimension() != Level.OVERWORLD) {
            return mask;
        }
        int r = NpcLedgerMath.HARBOR_RADIUS;
        int minCx = (admiraltyPos.getX() - r) >> 4;
        int maxCx = (admiraltyPos.getX() + r) >> 4;
        int minCz = (admiraltyPos.getZ() - r) >> 4;
        int maxCz = (admiraltyPos.getZ() + r) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof AbstractPortNpcAnchorBlockEntity anchor) {
                        BlockPos bp = anchor.getBlockPos();
                        if (excludedPos != null && bp.equals(excludedPos)) continue;
                        if (NpcLedgerMath.isWithinHarborBounds(
                                admiraltyPos.getX(), admiraltyPos.getY(), admiraltyPos.getZ(),
                                bp.getX(), bp.getY(), bp.getZ())) {
                            mask |= anchor.facilityType().bitMask();
                        }
                    }
                }
            }
        }
        if (includedPos != null && includedType != null
                && !includedPos.equals(excludedPos)
                && NpcLedgerMath.isWithinHarborBounds(
                admiraltyPos.getX(), admiraltyPos.getY(), admiraltyPos.getZ(),
                includedPos.getX(), includedPos.getY(), includedPos.getZ())) {
            mask |= includedType.bitMask();
        }
        return mask;
    }

    // 在已加载区块内查找提督府领域中指定类型的锚点坐标（仅用于本地提督府一站式跳转定位，零强载）。
    public static @Nullable BlockPos findLoadedFacilityPos(
            ServerLevel overworld, BlockPos admiraltyPos, HarborFacilityType targetType) {
        if (overworld == null || admiraltyPos == null || targetType == null) return null;
        if (targetType == HarborFacilityType.ADMIRALTY) return admiraltyPos;
        int r = NpcLedgerMath.HARBOR_RADIUS;
        int minCx = (admiraltyPos.getX() - r) >> 4;
        int maxCx = (admiraltyPos.getX() + r) >> 4;
        int minCz = (admiraltyPos.getZ() - r) >> 4;
        int maxCz = (admiraltyPos.getZ() + r) >> 4;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof AbstractPortNpcAnchorBlockEntity anchor && anchor.facilityType() == targetType) {
                        BlockPos bp = anchor.getBlockPos();
                        if (NpcLedgerMath.isWithinHarborBounds(
                                admiraltyPos.getX(), admiraltyPos.getY(), admiraltyPos.getZ(),
                                bp.getX(), bp.getY(), bp.getZ())) {
                            double dist = bp.distSqr(admiraltyPos);
                            if (dist < bestDist) {
                                bestDist = dist;
                                best = bp.immutable();
                            }
                        }
                    }
                }
            }
        }
        return best;
    }

    // 为任意主世界附属设施定位最近的已登记且覆盖自身的提督府（用于返回提督府按钮与共享视图）。
    public static @Nullable BlockPos findCoveringAdmiralty(ServerLevel overworld, BlockPos facilityPos) {
        if (overworld == null || facilityPos == null || overworld.dimension() != Level.OVERWORLD) return null;
        HarborRegistrySavedData data = get(overworld);
        return data.records.values().stream()
                .filter(rec -> NpcLedgerMath.isWithinHarborBounds(
                        rec.admiraltyPos().getX(), rec.admiraltyPos().getY(), rec.admiraltyPos().getZ(),
                        facilityPos.getX(), facilityPos.getY(), facilityPos.getZ()))
                .min(Comparator.comparingDouble(rec -> rec.admiraltyPos().distSqr(facilityPos)))
                .map(HarborRecord::admiraltyPos)
                .orElse(null);
    }

    public HarborRecord registerOrRefreshLoaded(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            @Nullable ResourceLocation secretaryShipId,
            String customName,
            @Nullable BlockPos includedPos,
            @Nullable HarborFacilityType includedType,
            @Nullable BlockPos excludedPos) {
        BlockPos key = admiraltyPos.immutable();
        int mask = scanLoadedFacilitiesMask(overworld, key, includedPos, includedType, excludedPos);
        HarborRecord updated = new HarborRecord(key, mask, secretaryShipId, customName);
        records.put(key, updated);
        setDirty();
        return updated;
    }

    public void removeHarbor(BlockPos admiraltyPos) {
        if (admiraltyPos != null && records.remove(admiraltyPos.immutable()) != null) {
            setDirty();
        }
    }

    public void updateSecretary(BlockPos admiraltyPos, @Nullable ResourceLocation shipId) {
        if (admiraltyPos == null) return;
        HarborRecord existing = records.get(admiraltyPos.immutable());
        if (existing != null) {
            records.put(existing.admiraltyPos(), new HarborRecord(
                    existing.admiraltyPos(), existing.facilitiesMask(), shipId, existing.customName()));
            setDirty();
        }
    }

    // 附属港区建筑放置/拆除事件驱动刷新：仅对已加载的覆盖提督府重扫，未加载提督府严禁强载。
    public void onFacilityChanged(ServerLevel overworld, BlockPos facilityPos, HarborFacilityType type, boolean placed) {
        if (overworld == null || facilityPos == null || type == null || overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        List<HarborRecord> snapshot = new ArrayList<>(records.values());
        for (HarborRecord rec : snapshot) {
            BlockPos admPos = rec.admiraltyPos();
            if (!NpcLedgerMath.isWithinHarborBounds(
                    admPos.getX(), admPos.getY(), admPos.getZ(),
                    facilityPos.getX(), facilityPos.getY(), facilityPos.getZ())) {
                continue;
            }
            if (!overworld.isLoaded(admPos)) {
                continue;
            }
            int mask = scanLoadedFacilitiesMask(
                    overworld, admPos,
                    placed ? facilityPos : null,
                    placed ? type : null,
                    placed ? null : facilityPos);
            records.put(admPos, new HarborRecord(admPos, mask, rec.secretaryShipId(), rec.customName()));
            setDirty();
        }
    }

    public Map<BlockPos, HarborRecord> allRecords() {
        return Map.copyOf(records);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (HarborRecord rec : records.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", rec.admiraltyPos().asLong());
            entry.putInt("Mask", rec.facilitiesMask());
            if (rec.secretaryShipId() != null) {
                entry.putString("Secretary", rec.secretaryShipId().toString());
            }
            if (!rec.customName().isEmpty()) {
                entry.putString("Name", rec.customName());
            }
            list.add(entry);
        }
        tag.put("Harbors", list);
        return tag;
    }

    private static HarborRegistrySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        HarborRegistrySavedData data = new HarborRegistrySavedData();
        ListTag list = tag.getList("Harbors", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            BlockPos pos = BlockPos.of(entry.getLong("Pos"));
            int mask = entry.getInt("Mask");
            ResourceLocation sec = entry.contains("Secretary", Tag.TAG_STRING)
                    ? ResourceLocation.tryParse(entry.getString("Secretary")) : null;
            String name = entry.getString("Name");
            data.records.put(pos, new HarborRecord(pos, mask, sec, name));
        }
        return data;
    }
}
