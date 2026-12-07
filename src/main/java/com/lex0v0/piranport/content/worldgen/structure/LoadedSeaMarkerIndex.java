package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModPoiTypes;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

// 维度级已加载海图/安全区索引：事件驱动维护指挥浮标、决战信标、深海传送门与有效结构起点，
// 以不可变 volatile 快照供主线程与世界生成工作线程无锁读取，严格零区块强载。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class LoadedSeaMarkerIndex {
    private static final long[] EMPTY_LONGS = new long[0];
    private static final StartEntry[] EMPTY_STARTS = new StartEntry[0];
    public static final int LINEAR_START_SCAN_THRESHOLD = 64;

    public record StartEntry(
            int chunkX,
            int chunkZ,
            long chunkKey,
            Structure structure,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {}

    public static final class DimState {
        private final LongOpenHashSet buoys = new LongOpenHashSet();
        private final LongOpenHashSet beacons = new LongOpenHashSet();
        private final Long2ObjectOpenHashMap<LongOpenHashSet> portalsByChunk = new Long2ObjectOpenHashMap<>();
        private final Long2ObjectOpenHashMap<StartEntry[]> startsByChunk = new Long2ObjectOpenHashMap<>();
        private final ConcurrentHashMap<Long, StartEntry[]> startsLookup = new ConcurrentHashMap<>();

        private volatile long[] buoySnapshot = EMPTY_LONGS;
        private volatile long[] beaconSnapshot = EMPTY_LONGS;
        private volatile long[] portalSnapshot = EMPTY_LONGS;
        private volatile StartEntry[] startSnapshot = EMPTY_STARTS;
        private final AtomicLong structureGeneration = new AtomicLong(0L);

        public long[] buoys() {
            return buoySnapshot;
        }

        public long[] beacons() {
            return beaconSnapshot;
        }

        public long[] portals() {
            return portalSnapshot;
        }

        public StartEntry[] allStarts() {
            return startSnapshot;
        }

        public @Nullable StartEntry[] startsInChunk(long chunkKey) {
            return startsLookup.get(chunkKey);
        }

        public long structureGeneration() {
            return structureGeneration.get();
        }

        synchronized void addBuoy(long posLong) {
            if (buoys.add(posLong)) {
                buoySnapshot = buoys.isEmpty() ? EMPTY_LONGS : buoys.toLongArray();
            }
        }

        synchronized void removeBuoy(long posLong) {
            if (buoys.remove(posLong)) {
                buoySnapshot = buoys.isEmpty() ? EMPTY_LONGS : buoys.toLongArray();
            }
        }

        synchronized void addBeacon(long posLong) {
            if (beacons.add(posLong)) {
                beaconSnapshot = beacons.isEmpty() ? EMPTY_LONGS : beacons.toLongArray();
            }
        }

        synchronized void removeBeacon(long posLong) {
            if (beacons.remove(posLong)) {
                beaconSnapshot = beacons.isEmpty() ? EMPTY_LONGS : beacons.toLongArray();
            }
        }

        synchronized void addPortal(long chunkKey, long posLong) {
            LongOpenHashSet set = portalsByChunk.get(chunkKey);
            if (set == null) {
                set = new LongOpenHashSet(8);
                portalsByChunk.put(chunkKey, set);
            }
            if (set.add(posLong)) {
                rebuildPortalSnapshot();
            }
        }

        synchronized void removePortal(long chunkKey, long posLong) {
            LongOpenHashSet set = portalsByChunk.get(chunkKey);
            if (set != null && set.remove(posLong)) {
                if (set.isEmpty()) {
                    portalsByChunk.remove(chunkKey);
                }
                rebuildPortalSnapshot();
            }
        }

        synchronized void replaceChunkPortals(long chunkKey, LongArrayList positions) {
            if (positions.isEmpty()) {
                if (portalsByChunk.remove(chunkKey) != null) {
                    rebuildPortalSnapshot();
                }
                return;
            }
            LongOpenHashSet next = new LongOpenHashSet(positions.size());
            for (int i = 0; i < positions.size(); i++) {
                next.add(positions.getLong(i));
            }
            LongOpenHashSet prev = portalsByChunk.put(chunkKey, next);
            if (!next.equals(prev)) {
                rebuildPortalSnapshot();
            }
        }

        synchronized void putChunkStarts(long chunkKey, StartEntry[] entries) {
            if (entries.length == 0) {
                removeChunkStarts(chunkKey);
                return;
            }
            startsByChunk.put(chunkKey, entries);
            startsLookup.put(chunkKey, entries);
            rebuildStartSnapshot();
        }

        synchronized void onChunkUnload(long chunkKey) {
            boolean portalChanged = portalsByChunk.remove(chunkKey) != null;
            if (portalChanged) {
                rebuildPortalSnapshot();
            }
            removeChunkStarts(chunkKey);
        }

        private void removeChunkStarts(long chunkKey) {
            if (startsByChunk.remove(chunkKey) != null) {
                startsLookup.remove(chunkKey);
                rebuildStartSnapshot();
            }
        }

        private void rebuildPortalSnapshot() {
            int total = 0;
            for (LongOpenHashSet set : portalsByChunk.values()) {
                total += set.size();
            }
            if (total == 0) {
                portalSnapshot = EMPTY_LONGS;
                return;
            }
            long[] out = new long[total];
            int idx = 0;
            for (LongOpenHashSet set : portalsByChunk.values()) {
                var it = set.iterator();
                while (it.hasNext()) {
                    out[idx++] = it.nextLong();
                }
            }
            portalSnapshot = out;
        }

        private void rebuildStartSnapshot() {
            int total = 0;
            for (StartEntry[] arr : startsByChunk.values()) {
                total += arr.length;
            }
            if (total == 0) {
                startSnapshot = EMPTY_STARTS;
            } else {
                StartEntry[] out = new StartEntry[total];
                int idx = 0;
                for (StartEntry[] arr : startsByChunk.values()) {
                    System.arraycopy(arr, 0, out, idx, arr.length);
                    idx += arr.length;
                }
                startSnapshot = out;
            }
            structureGeneration.incrementAndGet();
        }
    }

    private static final Map<ResourceKey<Level>, DimState> DIMENSIONS = new ConcurrentHashMap<>();
    private static final AtomicLong TAG_REVISION = new AtomicLong(1L);

    private LoadedSeaMarkerIndex() {}

    public static @Nullable DimState stateIfPresent(ServerLevel level) {
        return level == null ? null : DIMENSIONS.get(level.dimension());
    }

    private static DimState state(ServerLevel level) {
        return DIMENSIONS.computeIfAbsent(level.dimension(), ignored -> new DimState());
    }

    public static long tagRevision() {
        return TAG_REVISION.get();
    }

    public static long structureGeneration(ServerLevel level) {
        DimState s = stateIfPresent(level);
        return s == null ? 0L : s.structureGeneration();
    }

    public static void registerBuoy(ServerLevel level, BlockPos pos) {
        if (level != null && pos != null) {
            state(level).addBuoy(pos.asLong());
        }
    }

    public static void unregisterBuoy(ServerLevel level, BlockPos pos) {
        DimState s = stateIfPresent(level);
        if (s != null && pos != null) {
            s.removeBuoy(pos.asLong());
        }
    }

    public static void registerBeacon(ServerLevel level, BlockPos pos) {
        if (level != null && pos != null) {
            state(level).addBeacon(pos.asLong());
        }
    }

    public static void unregisterBeacon(ServerLevel level, BlockPos pos) {
        DimState s = stateIfPresent(level);
        if (s != null && pos != null) {
            s.removeBeacon(pos.asLong());
        }
    }

    public static void registerPortal(ServerLevel level, BlockPos pos) {
        if (level != null && pos != null) {
            long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            state(level).addPortal(chunkKey, pos.asLong());
        }
    }

    public static void unregisterPortal(ServerLevel level, BlockPos pos) {
        DimState s = stateIfPresent(level);
        if (s != null && pos != null) {
            long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            s.removePortal(chunkKey, pos.asLong());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || !(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        ChunkPos cp = chunk.getPos();
        long chunkKey = cp.toLong();

        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (!starts.isEmpty()) {
            List<StartEntry> valid = null;
            for (var entry : starts.entrySet()) {
                StructureStart start = entry.getValue();
                if (start == null || !start.isValid()) continue;
                BoundingBox bb = start.getBoundingBox();
                if (valid == null) valid = new ArrayList<>(starts.size());
                valid.add(new StartEntry(
                        cp.x, cp.z, chunkKey, entry.getKey(),
                        bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()));
            }
            if (valid != null && !valid.isEmpty()) {
                state(sl).putChunkStarts(chunkKey, valid.toArray(StartEntry[]::new));
            }
        }

        // 区块加载时一次性从 POI 同步已有活跃传送门，运行期由 AbyssalPortalBlock#onPlace/onRemove 增量维护。
        LongArrayList foundPortals = new LongArrayList(4);
        sl.getPoiManager().getInChunk(
                        holder -> holder.is(ModPoiTypes.ABYSSAL_PORTAL),
                        cp,
                        PoiManager.Occupancy.ANY)
                .map(PoiRecord::getPos)
                .forEach(p -> foundPortals.add(p.asLong()));
        if (!foundPortals.isEmpty()) {
            state(sl).replaceChunkPortals(chunkKey, foundPortals);
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || !(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        DimState s = stateIfPresent(sl);
        if (s != null) {
            s.onChunkUnload(chunk.getPos().toLong());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            DIMENSIONS.remove(sl.dimension());
        }
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            TAG_REVISION.incrementAndGet();
            AbyssalSpawnGuard.invalidateTagCache();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DIMENSIONS.clear();
        TAG_REVISION.incrementAndGet();
        AbyssalSpawnGuard.invalidateTagCache();
    }

    public static void clearAllForTest() {
        DIMENSIONS.clear();
        TAG_REVISION.incrementAndGet();
        AbyssalSpawnGuard.invalidateTagCache();
    }
}
