package com.lex0v0.piranport.content.harbor;

import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity;
import com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.rigging.npc.CanteenSlotSnapshot;
import com.lex0v0.piranport.util.SavedDataCodecs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

// 主世界港区中枢单点真源注册表（磁盘仅持久化 records，内存派生 byHarborId 与 byOwnerUuid 反索引；全程零区块强加载）。
public final class HarborRegistrySavedData extends SavedData {
    public static final String DATA_NAME = "piranport_harbor_registry";

    private static final Comparator<BlockPos> POS_ORDER = Comparator
            .comparingInt((BlockPos p) -> p.getX())
            .thenComparingInt(BlockPos::getY)
            .thenComparingInt(BlockPos::getZ);

    public record HarborRecord(
            BlockPos admiraltyPos,
            UUID harborId,
            @Nullable UUID ownerUuid,
            int harborLevel,
            int activeRadius,
            int facilitiesMask,
            @Nullable ResourceLocation secretaryShipId,
            String customName,
            List<CanteenSlotSnapshot> canteens,
            boolean chunkLoadingEnabled) {

        public HarborRecord(
                BlockPos admiraltyPos,
                UUID harborId,
                @Nullable UUID ownerUuid,
                int harborLevel,
                int activeRadius,
                int facilitiesMask,
                @Nullable ResourceLocation secretaryShipId,
                String customName,
                List<CanteenSlotSnapshot> canteens) {
            this(admiraltyPos, harborId, ownerUuid, harborLevel, activeRadius,
                    facilitiesMask, secretaryShipId, customName, canteens, false);
        }

        public HarborRecord {
            admiraltyPos = Objects.requireNonNull(admiraltyPos, "admiraltyPos").immutable();
            harborId = Objects.requireNonNull(harborId, "harborId");
            harborLevel = HarborInfrastructureMath.clampLevel(harborLevel);
            activeRadius = HarborInfrastructureMath.clampActiveRadius(harborLevel, activeRadius);
            facilitiesMask |= HarborFacilityType.ADMIRALTY.bitMask();
            customName = HarborInfrastructureMath.sanitizeHarborName(customName);
            List<CanteenSlotSnapshot> raw = canteens == null ? List.of() : canteens;
            canteens = raw.size() <= HarborInfrastructureMath.MAX_BOUND_CANTEENS
                    ? List.copyOf(raw)
                    : List.copyOf(raw.subList(0, HarborInfrastructureMath.MAX_BOUND_CANTEENS));
            if (ownerUuid == null) {
                chunkLoadingEnabled = false;
            }
        }

        public HarborRecord withFacilitiesMask(int mask) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, harborLevel, activeRadius,
                    mask, secretaryShipId, customName, canteens, chunkLoadingEnabled);
        }

        public HarborRecord withSecretaryShipId(@Nullable ResourceLocation shipId) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, harborLevel, activeRadius,
                    facilitiesMask, shipId, customName, canteens, chunkLoadingEnabled);
        }

        public HarborRecord withCustomName(String name) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, harborLevel, activeRadius,
                    facilitiesMask, secretaryShipId, name, canteens, chunkLoadingEnabled);
        }

        public HarborRecord withLevelAndRadius(int level, int radius) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, level, radius,
                    facilitiesMask, secretaryShipId, customName, canteens, chunkLoadingEnabled);
        }

        public HarborRecord withActiveRadius(int radius) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, harborLevel, radius,
                    facilitiesMask, secretaryShipId, customName, canteens, chunkLoadingEnabled);
        }

        public HarborRecord withCanteens(List<CanteenSlotSnapshot> nextCanteens) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, harborLevel, activeRadius,
                    facilitiesMask, secretaryShipId, customName, nextCanteens, chunkLoadingEnabled);
        }

        public HarborRecord withChunkLoadingEnabled(boolean enabled) {
            return new HarborRecord(admiraltyPos, harborId, ownerUuid, harborLevel, activeRadius,
                    facilitiesMask, secretaryShipId, customName, canteens, ownerUuid != null && enabled);
        }

        public HarborInfrastructureMath.HarborCandidate toCandidate() {
            return new HarborInfrastructureMath.HarborCandidate(
                    harborId, ownerUuid, admiraltyPos.getX(), admiraltyPos.getY(), admiraltyPos.getZ(), activeRadius);
        }

        public int maxRadius() {
            return HarborInfrastructureMath.maxRadiusForLevel(harborLevel);
        }

        public int maxBoundContainers() {
            return HarborInfrastructureMath.maxBoundContainersForLevel(harborLevel);
        }

        public int maxActiveExpeditions() {
            return HarborInfrastructureMath.maxActiveExpeditionsForLevel(harborLevel);
        }
    }

    public record PlacementRegisterResult(HarborRecord record, boolean regeneratedDuplicateId) {}

    public record ChunkLoadToggleResult(HarborRecord record, List<HarborRecord> autoDisabled) {}

    private final Map<BlockPos, HarborRecord> records = new LinkedHashMap<>();
    private final Map<UUID, BlockPos> byHarborId = new HashMap<>();
    private final Map<UUID, Set<BlockPos>> byOwnerUuid = new HashMap<>();
    private final Set<UUID> deregisteredHarborIds = new LinkedHashSet<>();

    public HarborRegistrySavedData() {}

    public static SavedData.Factory<HarborRegistrySavedData> factory() {
        return new SavedData.Factory<>(HarborRegistrySavedData::new, HarborRegistrySavedData::load, DataFixTypes.LEVEL);
    }

    public static HarborRegistrySavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public boolean isDeregistered(@Nullable UUID harborId) {
        return harborId != null && deregisteredHarborIds.contains(harborId);
    }

    public static Optional<HarborRecord> findRecord(ServerLevel level, BlockPos admiraltyPos) {
        if (level == null || admiraltyPos == null) return Optional.empty();
        return Optional.ofNullable(get(level).records.get(admiraltyPos));
    }

    public static Optional<HarborRecord> findByHarborId(ServerLevel level, @Nullable UUID harborId) {
        if (level == null || harborId == null) return Optional.empty();
        HarborRegistrySavedData data = get(level);
        BlockPos pos = data.byHarborId.get(harborId);
        return pos == null ? Optional.empty() : Optional.ofNullable(data.records.get(pos));
    }

    private void putRecord(HarborRecord rec) {
        BlockPos key = rec.admiraltyPos();
        HarborRecord prev = records.put(key, rec);
        if (prev != null) {
            if (!prev.harborId().equals(rec.harborId())) {
                byHarborId.remove(prev.harborId(), key);
            }
            if (prev.ownerUuid() != null && !prev.ownerUuid().equals(rec.ownerUuid())) {
                Set<BlockPos> set = byOwnerUuid.get(prev.ownerUuid());
                if (set != null) {
                    set.remove(key);
                    if (set.isEmpty()) byOwnerUuid.remove(prev.ownerUuid());
                }
            }
        }
        byHarborId.put(rec.harborId(), key);
        if (rec.ownerUuid() != null) {
            byOwnerUuid.computeIfAbsent(rec.ownerUuid(), ignored -> new LinkedHashSet<>()).add(key);
        }
        setDirty();
    }

    private @Nullable HarborRecord removeRecordInternal(BlockPos pos) {
        if (pos == null) return null;
        BlockPos key = pos.immutable();
        HarborRecord removed = records.remove(key);
        if (removed == null) return null;
        byHarborId.remove(removed.harborId(), key);
        if (removed.ownerUuid() != null) {
            Set<BlockPos> set = byOwnerUuid.get(removed.ownerUuid());
            if (set != null) {
                set.remove(key);
                if (set.isEmpty()) byOwnerUuid.remove(removed.ownerUuid());
            }
        }
        setDirty();
        return removed;
    }

    public List<HarborRecord> ownedHarbors(@Nullable UUID ownerUuid) {
        if (ownerUuid == null) return List.of();
        Set<BlockPos> positions = byOwnerUuid.get(ownerUuid);
        if (positions == null || positions.isEmpty()) return List.of();
        List<HarborRecord> list = new ArrayList<>(positions.size());
        for (BlockPos p : positions) {
            HarborRecord rec = records.get(p);
            if (rec != null) list.add(rec);
        }
        return List.copyOf(list);
    }

    public int ownedCount(@Nullable UUID ownerUuid) {
        if (ownerUuid == null) return 0;
        Set<BlockPos> positions = byOwnerUuid.get(ownerUuid);
        return positions == null ? 0 : positions.size();
    }

    public List<HarborInfrastructureMath.HarborCandidate> allCandidates() {
        List<HarborInfrastructureMath.HarborCandidate> list = new ArrayList<>(records.size());
        for (HarborRecord rec : records.values()) {
            list.add(rec.toCandidate());
        }
        return list;
    }

    public boolean isPlacementBlocked(BlockPos newPos) {
        if (newPos == null) return false;
        return HarborInfrastructureMath.isPlacementBlocked(
                newPos.getX(), newPos.getY(), newPos.getZ(), allCandidates());
    }

    public @Nullable UUID resolveHarborForPlacement(BlockPos pos, @Nullable UUID placerUuid) {
        if (pos == null) return null;
        return HarborInfrastructureMath.resolveHarborForPlacement(
                pos.getX(), pos.getY(), pos.getZ(), placerUuid, allCandidates());
    }

    public @Nullable UUID resolveHarborForUnowned(BlockPos pos) {
        if (pos == null) return null;
        return HarborInfrastructureMath.resolveHarborForUnowned(
                pos.getX(), pos.getY(), pos.getZ(), allCandidates());
    }

    // 仅扫描目标提督府 activeRadius 范围内已加载区块中的方块实体，绝不触发未加载区块强载。
    public static int scanLoadedFacilitiesMask(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            int radius,
            @Nullable BlockPos includedPos,
            @Nullable HarborFacilityType includedType,
            @Nullable BlockPos excludedPos) {
        int mask = HarborFacilityType.ADMIRALTY.bitMask();
        if (overworld == null || admiraltyPos == null || overworld.dimension() != Level.OVERWORLD) {
            return mask;
        }
        int r = Math.max(0, radius);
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
                                bp.getX(), bp.getY(), bp.getZ(), r)) {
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
                includedPos.getX(), includedPos.getY(), includedPos.getZ(), r)) {
            mask |= includedType.bitMask();
        }
        return mask;
    }

    // 在已加载区块内查找提督府领域中指定类型的锚点坐标（仅用于本地提督府一站式跳转定位，零强载）。
    public static @Nullable BlockPos findLoadedFacilityPos(
            ServerLevel overworld, BlockPos admiraltyPos, HarborFacilityType targetType) {
        if (overworld == null || admiraltyPos == null || targetType == null) return null;
        if (targetType == HarborFacilityType.ADMIRALTY) return admiraltyPos;
        int r = findRecord(overworld, admiraltyPos)
                .map(HarborRecord::activeRadius)
                .orElse(HarborInfrastructureMath.DEFAULT_RADIUS);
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
                                bp.getX(), bp.getY(), bp.getZ(), r)) {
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

    // 为任意主世界附属设施定位最近的已登记且覆盖自身的提督府（按各港 activeRadius 判定）。
    public static @Nullable BlockPos findCoveringAdmiralty(ServerLevel overworld, BlockPos facilityPos) {
        if (overworld == null || facilityPos == null || overworld.dimension() != Level.OVERWORLD) return null;
        HarborRegistrySavedData data = get(overworld);
        UUID id = data.resolveHarborForUnowned(facilityPos);
        return id == null ? null : data.byHarborId.get(id);
    }

    // 建港/扩半径时沿用 getChunkNow 遍历已加载区块 BE 表，自动收编 harborId == null 的无主后勤机器（绝不抢已归属他港机器）。
    public void adoptUnownedMachinesInLoadedChunks(ServerLevel overworld, BlockPos admiraltyPos, int radius) {
        adoptUnownedMachinesInLoadedChunks(overworld, admiraltyPos, radius, null);
    }

    private void adoptUnownedMachinesInLoadedChunks(
            ServerLevel overworld, BlockPos admiraltyPos, int radius, @Nullable UUID replaceTempHarborId) {
        if (overworld == null || admiraltyPos == null || overworld.dimension() != Level.OVERWORLD) return;
        int r = Math.max(0, radius);
        List<HarborInfrastructureMath.HarborCandidate> candidates = allCandidates();
        int minCx = (admiraltyPos.getX() - r) >> 4;
        int maxCx = (admiraltyPos.getX() + r) >> 4;
        int minCz = (admiraltyPos.getZ() - r) >> 4;
        int maxCz = (admiraltyPos.getZ() + r) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof HarborBoundMachine machine) {
                        UUID currentId = machine.boundHarborId();
                        boolean wasDeregistered = isDeregistered(currentId);
                        if (currentId == null
                                || wasDeregistered
                                || (replaceTempHarborId != null && replaceTempHarborId.equals(currentId))) {
                            BlockPos bp = be.getBlockPos();
                            if (NpcLedgerMath.isWithinHarborBounds(
                                    admiraltyPos.getX(), admiraltyPos.getY(), admiraltyPos.getZ(),
                                    bp.getX(), bp.getY(), bp.getZ(), r)) {
                                UUID resolved = HarborInfrastructureMath.resolveHarborForUnowned(
                                        bp.getX(), bp.getY(), bp.getZ(), candidates);
                                if (resolved != null) {
                                    if (wasDeregistered && be instanceof ExpeditionDeskBlockEntity desk) {
                                        desk.handleHarborDeregistered(true);
                                    }
                                    machine.setBoundHarborId(resolved);
                                    be.setChanged();
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 供 /setblock 等非玩家放置路径初始化无主公共港（ownerUuid == null）；若该坐标已在册则绝不覆写。
    public HarborRecord registerUnownedIfAbsent(ServerLevel overworld, BlockPos admiraltyPos) {
        BlockPos key = admiraltyPos.immutable();
        HarborRecord existing = records.get(key);
        if (existing != null) return existing;
        int r = HarborInfrastructureMath.DEFAULT_RADIUS;
        int mask = scanLoadedFacilitiesMask(overworld, key, r, key, HarborFacilityType.ADMIRALTY, null);
        List<CanteenSlotSnapshot> canteens = fillCanteensInOrder(overworld, key, r, List.of(), null);
        HarborRecord created = new HarborRecord(key, UUID.randomUUID(), null, 0, r, mask, null, "", canteens);
        putRecord(created);
        adoptUnownedMachinesInLoadedChunks(overworld, key, r);
        return created;
    }

    // 真实玩家放置提督府统一登记入口（3 行同 ID 碰撞保护：若世界内已有另一座活港占着该 UUID，则重生成新 UUID）。
    public PlacementRegisterResult registerFromPlayerPlacement(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            UUID ownerUuid,
            @Nullable AdmiraltyStorageData storage,
            String customName) {
        BlockPos key = admiraltyPos.immutable();
        HarborRecord prevUnowned = records.get(key);
        UUID replaceTempId = (prevUnowned != null && prevUnowned.ownerUuid() == null)
                ? prevUnowned.harborId() : null;
        boolean regenerated = false;
        UUID id;
        int level = 0;
        int radius = HarborInfrastructureMath.DEFAULT_RADIUS;
        ResourceLocation secretary = null;
        if (storage != null) {
            level = HarborInfrastructureMath.clampLevel(storage.harborLevel());
            radius = HarborInfrastructureMath.clampActiveRadius(level, storage.activeRadius());
            secretary = storage.secretaryShipId().orElse(null);
            BlockPos occupant = byHarborId.get(storage.harborId());
            if ((occupant != null && !occupant.equals(key)) || isDeregistered(storage.harborId())) {
                id = UUID.randomUUID();
                regenerated = true;
            } else {
                id = storage.harborId();
            }
        } else {
            id = UUID.randomUUID();
        }
        int mask = scanLoadedFacilitiesMask(overworld, key, radius, key, HarborFacilityType.ADMIRALTY, null);
        List<CanteenSlotSnapshot> canteens = fillCanteensInOrder(overworld, key, radius, List.of(), null);
        HarborRecord rec = new HarborRecord(key, id, ownerUuid, level, radius, mask, secretary, customName, canteens);
        putRecord(rec);
        adoptUnownedMachinesInLoadedChunks(overworld, key, radius,
                replaceTempId != null && !replaceTempId.equals(id) ? replaceTempId : null);
        return new PlacementRegisterResult(rec, regenerated);
    }

    // 仅刷新当前已在册的提督府，严禁为已注销的无主状态旧港自动补登记复活！
    public Optional<HarborRecord> refreshExistingLoaded(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            @Nullable ResourceLocation secretaryOverride,
            boolean applySecretary,
            @Nullable String nameOverride,
            boolean applyName) {
        if (overworld == null || admiraltyPos == null) return Optional.empty();
        BlockPos key = admiraltyPos.immutable();
        HarborRecord existing = records.get(key);
        if (existing == null) return Optional.empty();
        int mask = scanLoadedFacilitiesMask(overworld, key, existing.activeRadius(), key, HarborFacilityType.ADMIRALTY, null);
        if (!existing.canteens().isEmpty()) {
            mask |= HarborFacilityType.CANTEEN.bitMask();
        }
        HarborRecord updated = existing.withFacilitiesMask(mask);
        if (applySecretary) updated = updated.withSecretaryShipId(secretaryOverride);
        if (applyName) updated = updated.withCustomName(nameOverride == null ? "" : nameOverride);
        if (!updated.equals(existing)) {
            putRecord(updated);
        }
        return Optional.of(updated);
    }

    // 仅用于远端零加载测试或显式数据登记的便捷方法：显式写入完整记录。
    public HarborRecord registerExplicitForTest(
            BlockPos admiraltyPos,
            UUID harborId,
            @Nullable UUID ownerUuid,
            int level,
            int activeRadius,
            int facilitiesMask,
            @Nullable ResourceLocation secretaryShipId,
            String customName,
            List<CanteenSlotSnapshot> canteens) {
        HarborRecord rec = new HarborRecord(admiraltyPos, harborId, ownerUuid, level, activeRadius,
                facilitiesMask, secretaryShipId, customName, canteens);
        putRecord(rec);
        return rec;
    }

    // 0.6.5 纯内存水平距离判定：判断主世界给定坐标是否落在任意已登记港区的 activeRadius + extraBufferBlocks 保护圈内（零区块加载）。
    public static boolean isWithinAnyHarborBuffer(ServerLevel overworld, BlockPos pos, int extraBufferBlocks) {
        if (overworld == null || pos == null || overworld.dimension() != Level.OVERWORLD) return false;
        long extra = Math.max(0L, extraBufferBlocks);
        for (HarborRecord rec : get(overworld).records.values()) {
            long dx = (long) pos.getX() - rec.admiraltyPos().getX();
            long dz = (long) pos.getZ() - rec.admiraltyPos().getZ();
            long limit = Math.max(0L, (long) rec.activeRadius() + extra);
            if (dx * dx + dz * dz <= limit * limit) {
                return true;
            }
        }
        return false;
    }

    public Optional<ChunkLoadToggleResult> setChunkLoadingEnabled(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            boolean enabled,
            @Nullable net.minecraft.server.level.ServerPlayer actor) {
        if (overworld == null || admiraltyPos == null) return Optional.empty();
        BlockPos key = admiraltyPos.immutable();
        HarborRecord existing = records.get(key);
        if (existing == null) return Optional.empty();
        if (enabled && existing.ownerUuid() == null) return Optional.empty();

        List<HarborRecord> autoDisabled = new ArrayList<>();
        if (enabled) {
            int cap = com.lex0v0.piranport.Config.maxChunkLoadedHarborsPerPlayer();
            List<HarborRecord> activeOthers = new ArrayList<>();
            for (HarborRecord other : ownedHarbors(existing.ownerUuid())) {
                if (!other.admiraltyPos().equals(key) && other.chunkLoadingEnabled()) {
                    activeOthers.add(other);
                }
            }
            int toDisable = Math.max(0, activeOthers.size() - Math.max(0, cap - 1));
            for (int i = 0; i < toDisable; i++) {
                HarborRecord disabled = activeOthers.get(i).withChunkLoadingEnabled(false);
                putRecord(disabled);
                HarborChunkLoadManager.onHarborUpdated(overworld, disabled, actor);
                autoDisabled.add(disabled);
            }
        }
        HarborRecord updated = existing.withChunkLoadingEnabled(enabled);
        putRecord(updated);
        HarborChunkLoadManager.onHarborUpdated(overworld, updated, actor);
        return Optional.of(new ChunkLoadToggleResult(updated, List.copyOf(autoDisabled)));
    }

    // 生存拆除（搬家）：直接切断并清空所有外部容器绑定与餐厅前 5 绑定快照，保留 activeExpeditions 与港史统计。
    public @Nullable HarborRecord dismantleHarbor(ServerLevel overworld, BlockPos admiraltyPos) {
        HarborRecord removed = removeRecordInternal(admiraltyPos);
        if (removed != null && overworld != null) {
            HarborChunkLoadManager.onHarborRemoved(overworld, removed.admiraltyPos());
            HarborLogisticsSavedData.get(overworld).clearBindingsOnDismantle(removed.harborId());
        }
        return removed;
    }

    // 永久注销：记录注销 ID 并除名，立即中止召回已加载远征并解除已加载后勤机器绑定，清数据破坏掉落提督府（不强载未加载区块）；机器、核心与待领产物均保留。
    public @Nullable HarborRecord deregisterHarbor(ServerLevel overworld, @Nullable UUID harborId) {
        if (harborId == null) return null;
        BlockPos pos = byHarborId.get(harborId);
        if (pos == null) return null;
        HarborRecord removed = removeRecordInternal(pos);
        if (removed != null) {
            if (deregisteredHarborIds.add(harborId)) {
                setDirty();
            }
            if (overworld != null) {
                HarborChunkLoadManager.onHarborRemoved(overworld, removed.admiraltyPos());
                HarborLogisticsSavedData log = HarborLogisticsSavedData.get(overworld);
                Map<UUID, HarborLogisticsSavedData.ActiveExpeditionSlot> activeSlots = log.activeExpeditions(harborId);
                log.removeHarbor(harborId);
                releaseLoadedMachinesOnDeregister(overworld, removed, activeSlots);
                AdmiraltyBlock.breakAndDropClean(overworld, pos);
            }
        }
        return removed;
    }

    private void releaseLoadedMachinesOnDeregister(
            ServerLevel overworld,
            HarborRecord removed,
            Map<UUID, HarborLogisticsSavedData.ActiveExpeditionSlot> activeSlots) {
        UUID harborId = removed.harborId();
        for (HarborLogisticsSavedData.ActiveExpeditionSlot slot : activeSlots.values()) {
            BlockPos deskPos = slot.deskPos();
            LevelChunk chunk = overworld.getChunkSource().getChunkNow(deskPos.getX() >> 4, deskPos.getZ() >> 4);
            if (chunk != null && chunk.getBlockEntity(deskPos) instanceof ExpeditionDeskBlockEntity desk
                    && harborId.equals(desk.boundHarborId())) {
                desk.handleHarborDeregistered(true);
            }
        }
        BlockPos admPos = removed.admiraltyPos();
        int r = Math.max(0, removed.activeRadius());
        int minCx = (admPos.getX() - r) >> 4;
        int maxCx = (admPos.getX() + r) >> 4;
        int minCz = (admPos.getZ() - r) >> 4;
        int maxCz = (admPos.getZ() + r) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof HarborBoundMachine machine && harborId.equals(machine.boundHarborId())) {
                        if (be instanceof ExpeditionDeskBlockEntity desk) {
                            desk.handleHarborDeregistered(true);
                        } else {
                            machine.setBoundHarborId(null);
                            be.setChanged();
                        }
                    }
                }
            }
        }
    }

    public int deregisterAllOwnedBy(ServerLevel overworld, @Nullable UUID ownerUuid) {
        if (ownerUuid == null) return 0;
        List<HarborRecord> owned = ownedHarbors(ownerUuid);
        int count = 0;
        for (HarborRecord rec : owned) {
            if (deregisterHarbor(overworld, rec.harborId()) != null) {
                count++;
            }
        }
        return count;
    }

    public void removeHarbor(BlockPos admiraltyPos) {
        removeRecordInternal(admiraltyPos);
    }

    public void updateSecretary(BlockPos admiraltyPos, @Nullable ResourceLocation shipId) {
        if (admiraltyPos == null) return;
        HarborRecord existing = records.get(admiraltyPos.immutable());
        if (existing != null) {
            putRecord(existing.withSecretaryShipId(shipId));
        }
    }

    public Optional<HarborRecord> renameHarbor(BlockPos admiraltyPos, String rawName) {
        if (admiraltyPos == null) return Optional.empty();
        HarborRecord existing = records.get(admiraltyPos.immutable());
        if (existing == null) return Optional.empty();
        HarborRecord updated = existing.withCustomName(rawName);
        putRecord(updated);
        return Optional.of(updated);
    }

    public Optional<HarborRecord> upgradeHarborLevel(ServerLevel overworld, BlockPos admiraltyPos) {
        if (overworld == null || admiraltyPos == null) return Optional.empty();
        HarborRecord existing = records.get(admiraltyPos.immutable());
        if (existing == null || existing.harborLevel() >= HarborInfrastructureMath.MAX_LEVEL) {
            return Optional.empty();
        }
        int nextLevel = existing.harborLevel() + 1;
        int nextRadius = HarborInfrastructureMath.maxRadiusForLevel(nextLevel);
        int mask = scanLoadedFacilitiesMask(overworld, existing.admiraltyPos(), nextRadius,
                existing.admiraltyPos(), HarborFacilityType.ADMIRALTY, null);
        List<CanteenSlotSnapshot> canteens = fillCanteensInOrder(
                overworld, existing.admiraltyPos(), nextRadius, existing.canteens(), null);
        if (!canteens.isEmpty()) {
            mask |= HarborFacilityType.CANTEEN.bitMask();
        }
        HarborRecord updated = existing.withLevelAndRadius(nextLevel, nextRadius)
                .withFacilitiesMask(mask)
                .withCanteens(canteens);
        putRecord(updated);
        HarborChunkLoadManager.onHarborUpdated(overworld, updated);
        adoptUnownedMachinesInLoadedChunks(overworld, existing.admiraltyPos(), nextRadius);
        return Optional.of(updated);
    }

    public Optional<HarborRecord> setActiveRadius(ServerLevel overworld, BlockPos admiraltyPos, int requestedRadius) {
        if (overworld == null || admiraltyPos == null) return Optional.empty();
        HarborRecord existing = records.get(admiraltyPos.immutable());
        if (existing == null) return Optional.empty();
        int clamped = HarborInfrastructureMath.clampActiveRadius(existing.harborLevel(), requestedRadius);
        if (clamped == existing.activeRadius()) return Optional.of(existing);
        boolean expanded = clamped > existing.activeRadius();
        int mask = scanLoadedFacilitiesMask(overworld, existing.admiraltyPos(), clamped,
                existing.admiraltyPos(), HarborFacilityType.ADMIRALTY, null);
        List<CanteenSlotSnapshot> canteens;
        if (expanded) {
            canteens = fillCanteensInOrder(overworld, existing.admiraltyPos(), clamped, existing.canteens(), null);
        } else {
            List<CanteenSlotSnapshot> kept = new ArrayList<>();
            for (CanteenSlotSnapshot s : existing.canteens()) {
                if (NpcLedgerMath.isWithinHarborBounds(
                        existing.admiraltyPos().getX(), existing.admiraltyPos().getY(), existing.admiraltyPos().getZ(),
                        s.pos().getX(), s.pos().getY(), s.pos().getZ(), clamped)) {
                    kept.add(s);
                }
            }
            canteens = List.copyOf(kept);
        }
        if (!canteens.isEmpty()) {
            mask |= HarborFacilityType.CANTEEN.bitMask();
        }
        HarborRecord updated = existing.withActiveRadius(clamped)
                .withFacilitiesMask(mask)
                .withCanteens(canteens);
        putRecord(updated);
        HarborChunkLoadManager.onHarborUpdated(overworld, updated);
        if (expanded) {
            adoptUnownedMachinesInLoadedChunks(overworld, existing.admiraltyPos(), clamped);
        }
        return Optional.of(updated);
    }

    // 附属港区建筑放置/拆除事件驱动刷新：使用 withXxx() 保留全部新字段；餐厅按放置顺序仅绑前 5，挖掉按 X→Y→Z 补位。
    public void onFacilityChanged(ServerLevel overworld, BlockPos facilityPos, HarborFacilityType type, boolean placed) {
        if (overworld == null || facilityPos == null || type == null || overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        BlockPos fPos = facilityPos.immutable();
        List<HarborRecord> snapshot = new ArrayList<>(records.values());
        for (HarborRecord rec : snapshot) {
            BlockPos admPos = rec.admiraltyPos();
            int r = rec.activeRadius();
            boolean inBounds = NpcLedgerMath.isWithinHarborBounds(
                    admPos.getX(), admPos.getY(), admPos.getZ(),
                    fPos.getX(), fPos.getY(), fPos.getZ(), r);
            boolean wasBoundCanteen = !placed && type == HarborFacilityType.CANTEEN && containsCanteen(rec.canteens(), fPos);
            if (!inBounds && !wasBoundCanteen) {
                continue;
            }
            if (!overworld.isLoaded(admPos) && type != HarborFacilityType.CANTEEN) {
                continue;
            }
            int mask = overworld.isLoaded(admPos)
                    ? scanLoadedFacilitiesMask(overworld, admPos, r,
                            placed ? fPos : null, placed ? type : null, placed ? null : fPos)
                    : rec.facilitiesMask();
            List<CanteenSlotSnapshot> canteens = rec.canteens();
            if (type == HarborFacilityType.CANTEEN) {
                if (placed) {
                    mask |= HarborFacilityType.CANTEEN.bitMask();
                    if (!containsCanteen(canteens, fPos)
                            && canteens.size() < HarborInfrastructureMath.MAX_BOUND_CANTEENS) {
                        CanteenSlotSnapshot slot = readLoadedCanteenSnapshot(overworld, fPos);
                        if (slot == null) {
                            // onPlace 早于 chunk.addAndRegisterBlockEntity 触发，先以默认摘要占位，待 onLoad/applyImplicitComponents 原地回填。
                            slot = new CanteenSlotSnapshot(fPos, CanteenMath.DEFAULT_CUISINE_ID, 0, 0, false);
                        }
                        List<CanteenSlotSnapshot> next = new ArrayList<>(canteens);
                        next.add(slot);
                        canteens = next;
                    }
                } else if (containsCanteen(canteens, fPos)) {
                    List<CanteenSlotSnapshot> remaining = new ArrayList<>(canteens.size());
                    for (CanteenSlotSnapshot s : canteens) {
                        if (!s.pos().equals(fPos)) remaining.add(s);
                    }
                    canteens = fillCanteensInOrder(overworld, admPos, r, remaining, fPos);
                    if (canteens.isEmpty()) {
                        mask &= ~HarborFacilityType.CANTEEN.bitMask();
                    }
                }
                if (!canteens.isEmpty()) {
                    mask |= HarborFacilityType.CANTEEN.bitMask();
                }
            }
            putRecord(rec.withFacilitiesMask(mask).withCanteens(canteens));
        }
    }

    // 餐厅切菜系/投料/点菜后原地刷新只读快照，绝不重新排序或踢出槽位。
    public void refreshCanteenSnapshot(
            ServerLevel overworld, BlockPos canteenPos, String activeCuisineId, int activeCuisineXp, int supplyPoints) {
        if (overworld == null || canteenPos == null || overworld.dimension() != Level.OVERWORLD) return;
        BlockPos cPos = canteenPos.immutable();
        List<HarborRecord> snapshot = new ArrayList<>(records.values());
        for (HarborRecord rec : snapshot) {
            List<CanteenSlotSnapshot> slots = rec.canteens();
            for (int i = 0; i < slots.size(); i++) {
                CanteenSlotSnapshot cur = slots.get(i);
                if (cur.pos().equals(cPos)) {
                    CanteenSlotSnapshot nextSlot = new CanteenSlotSnapshot(
                            cPos, activeCuisineId, activeCuisineXp, supplyPoints, false);
                    if (!cur.equals(nextSlot)) {
                        List<CanteenSlotSnapshot> next = new ArrayList<>(slots);
                        next.set(i, nextSlot);
                        putRecord(rec.withCanteens(next));
                    }
                    break;
                }
            }
        }
    }

    private static boolean containsCanteen(List<CanteenSlotSnapshot> list, BlockPos pos) {
        for (CanteenSlotSnapshot s : list) {
            if (s.pos().equals(pos)) return true;
        }
        return false;
    }

    private static @Nullable CanteenSlotSnapshot readLoadedCanteenSnapshot(ServerLevel overworld, BlockPos pos) {
        LevelChunk chunk = overworld.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null && chunk.getBlockEntity(pos) instanceof HarborCanteenBlockEntity cBe) {
            return new CanteenSlotSnapshot(
                    pos.immutable(), cBe.activeCuisineId(), cBe.cuisineXp(cBe.activeCuisineId()), cBe.supplyPoints(), false);
        }
        return null;
    }

    private static List<CanteenSlotSnapshot> fillCanteensInOrder(
            ServerLevel overworld,
            BlockPos admiraltyPos,
            int radius,
            List<CanteenSlotSnapshot> existing,
            @Nullable BlockPos excludedPos) {
        List<CanteenSlotSnapshot> result = new ArrayList<>(existing);
        if (result.size() >= HarborInfrastructureMath.MAX_BOUND_CANTEENS
                || overworld == null || overworld.dimension() != Level.OVERWORLD) {
            return List.copyOf(result);
        }
        int r = Math.max(0, radius);
        List<HarborCanteenBlockEntity> found = new ArrayList<>();
        int minCx = (admiraltyPos.getX() - r) >> 4;
        int maxCx = (admiraltyPos.getX() + r) >> 4;
        int minCz = (admiraltyPos.getZ() - r) >> 4;
        int maxCz = (admiraltyPos.getZ() + r) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof HarborCanteenBlockEntity cBe) {
                        BlockPos bp = cBe.getBlockPos();
                        if (excludedPos != null && bp.equals(excludedPos)) continue;
                        if (containsCanteen(result, bp)) continue;
                        if (NpcLedgerMath.isWithinHarborBounds(
                                admiraltyPos.getX(), admiraltyPos.getY(), admiraltyPos.getZ(),
                                bp.getX(), bp.getY(), bp.getZ(), r)) {
                            found.add(cBe);
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparing(BlockEntity::getBlockPos, POS_ORDER));
        for (HarborCanteenBlockEntity cBe : found) {
            if (result.size() >= HarborInfrastructureMath.MAX_BOUND_CANTEENS) break;
            String cui = cBe.activeCuisineId();
            result.add(new CanteenSlotSnapshot(cBe.getBlockPos(), cui, cBe.cuisineXp(cui), cBe.supplyPoints(), false));
        }
        return List.copyOf(result);
    }

    public Map<BlockPos, HarborRecord> allRecords() {
        return Map.copyOf(records);
    }

    private static final Codec<CanteenSlotSnapshot> CANTEEN_CODEC = RecordCodec.builder(CanteenSlotSnapshot.class)
            .codec("pos", SavedDataCodecs.PACKED_POS)
            .defaultValue("activeCuisineId", CanteenMath.DEFAULT_CUISINE_ID)
            .defaultValue("activeCuisineXp", 0).defaultValue("supplyPoints", 0)
            .defaultValue("loaded", false).build();
    private static final Codec<HarborRecord> RECORD_CODEC = RecordCodec.builder(HarborRecord.class)
            .codec("admiraltyPos", SavedDataCodecs.PACKED_POS)
            .nullable("ownerUuid", "secretaryShipId")
            .defaultValue("harborLevel", 0)
            .defaultValue("activeRadius", HarborInfrastructureMath.DEFAULT_RADIUS)
            .defaultValue("facilitiesMask", 0).defaultValue("customName", "")
            .codec("canteens", SavedDataCodecs.lenientList(CANTEEN_CODEC, "HarborRegistry.canteens"))
            .defaultValue("canteens", List.of())
            .defaultValue("chunkLoadingEnabled", false).build();

    private record DeregisteredHarborDto(UUID harborId) {}
    private static final Codec<DeregisteredHarborDto> DEREGISTERED_CODEC = RecordCodec.of(DeregisteredHarborDto.class);

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        SavedDataCodecs.writeList(tag, "Harbors", RECORD_CODEC, records.values());
        SavedDataCodecs.writeList(tag, "DeregisteredHarbors", DEREGISTERED_CODEC,
                deregisteredHarborIds.stream().map(DeregisteredHarborDto::new).toList());
        return tag;
    }

    public static HarborRegistrySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        HarborRegistrySavedData data = new HarborRegistrySavedData();
        for (HarborRecord raw : SavedDataCodecs.readList(tag, "Harbors", RECORD_CODEC)) {
            HarborRecord rec = raw.canteens().isEmpty() ? raw
                    : raw.withCanteens(raw.canteens().stream().map(c -> c.withLoaded(false)).toList());
            data.records.put(rec.admiraltyPos(), rec);
            data.byHarborId.put(rec.harborId(), rec.admiraltyPos());
            if (rec.ownerUuid() != null) {
                data.byOwnerUuid.computeIfAbsent(rec.ownerUuid(), ignored -> new LinkedHashSet<>()).add(rec.admiraltyPos());
            }
        }
        for (DeregisteredHarborDto dto : SavedDataCodecs.readList(tag, "DeregisteredHarbors", DEREGISTERED_CODEC)) {
            if (dto.harborId() != null) {
                data.deregisteredHarborIds.add(dto.harborId());
            }
        }
        return data;
    }
}
