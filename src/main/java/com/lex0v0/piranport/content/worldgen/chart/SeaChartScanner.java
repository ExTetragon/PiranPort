package com.lex0v0.piranport.content.worldgen.chart;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.AdmiraltyTerminalItem;
import com.lex0v0.piranport.content.item.SeaChartLocatorItem;
import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.content.worldgen.structure.ConfigurableSpreadPlacement;
import com.lex0v0.piranport.content.worldgen.structure.LoadedSeaMarkerIndex;
import com.lex0v0.piranport.content.worldgen.structure.MarineStructureHelper;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.network.SeaChartNetworking;
import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ModLog;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

// 0.3.4 零区块加载混合式海图雷达扫描器：
// 1) 独立低优先级守护线程池（不与原版区块生成争抢 Util.backgroundExecutor），两阶段渐进推送 + 128 格遗迹缓存；
// 2) 近处已加载区块直读真实 LevelChunk 高度图与海平面流体（100% 还原现实海湾/淹没丛林/冰面/玩家建筑）；
// 3) 远处未加载区块以 NoiseRouter.finalDensity()（含防山体洞穴顶盖校验）直接判定真实水陆与 14 格深海，并接入世界晶格 16x16 瓦片 LRU 缓存。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class SeaChartScanner {
    private static final int REFRESH_INTERVAL_TICKS = 100;
    private static final double MOVE_REFRESH_THRESHOLD_SQR = 16.0 * 16.0;
    private static final double MARKER_CACHE_RADIUS_SQR = 128.0 * 128.0;
    private static final int MAX_GLOBAL_IN_FLIGHT = 4;
    private static final int MIN_INLAND_WATER_CELLS = 12;
    private static final int MAX_FILTERED_ISLET_CELLS = 3;
    private static final int DEEP_OCEAN_MIN_DEPTH = 14;
    private static final int TILE_SIZE = 16;
    private static final int TILE_CELLS = TILE_SIZE * TILE_SIZE;
    private static final int MAX_CACHED_TILES = 2048; // 每片 256 B，总上限 ~512 KB
    private static final int LOADED_SCAN_CHUNK_CAP = 24;
    private static final byte CELL_UNLOADED = -1;
    private static final int COARSE_BLOCK = 4; // 128/4 = 32x32 粗扫网格（1/16 采样量，秒出全局轮廓）
    private static final int COARSE_MIN_UNCACHED_TILES = 12;
    private static final long MAX_SET_SCAN_NANOS = 80_000_000L; // 单类遗迹 80ms 软预算防大陆死扫

    private static final ResourceLocation SET_PORTAL_RUIN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_portal_ruin");
    private static final ResourceLocation SET_SUPPLY_STATION = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_supply_station");
    private static final ResourceLocation SET_OUTPOST = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_outpost");
    private static final ResourceLocation SET_COASTAL_OUTPOST = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_coastal_outpost");
    private static final ResourceLocation SET_ABYSSAL_BASE = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_base");
    private static final ResourceLocation SET_OVERWORLD_CAMPAIGN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "overworld_campaign_site");
    private static final ResourceLocation SET_ABYSSAL_CAMPAIGN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_will_campaign_site");
    private static final ResourceLocation SET_DECISIVE_MAIN_ISLAND = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_decisive_main_island");
    private static final ResourceLocation SET_SHIPWRECKS = ResourceLocation.withDefaultNamespace("shipwrecks");
    private static final ResourceLocation SET_BURIED_TREASURE = ResourceLocation.withDefaultNamespace("buried_treasures");
    private static final ResourceLocation SET_OCEAN_MONUMENTS = ResourceLocation.withDefaultNamespace("ocean_monuments");

    // 独立守护线程池：协调线程与无嵌套并行瓦片工人池分离，避免任务嵌套死锁并充分吃满多核加速冷区域采样。
    private static final AtomicInteger WORKER_ID = new AtomicInteger(1);
    private static final ExecutorService CHART_EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
        Thread t = new Thread(runnable, "piranport-sea-chart-worker-" + WORKER_ID.getAndIncrement());
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY);
        return t;
    });
    private static final int TILE_WORKER_COUNT =
            Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
    private static final AtomicInteger TILE_WORKER_ID = new AtomicInteger(1);
    private static final ExecutorService TILE_EXECUTOR = Executors.newFixedThreadPool(TILE_WORKER_COUNT, runnable -> {
        Thread t = new Thread(runnable, "piranport-sea-chart-tile-" + TILE_WORKER_ID.getAndIncrement());
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY);
        return t;
    });

    private static final class MutablePointContext implements DensityFunction.FunctionContext {
        private int x;
        private int y;
        private int z;

        MutablePointContext set(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override public int blockX() { return x; }
        @Override public int blockY() { return y; }
        @Override public int blockZ() { return z; }
    }

    private record LastSyncKey(String dimId, int x, int z, int scaleBlocks, long gameTime) {}

    private record CachedMarkers(String dimId, int x, int z, List<SeaChartSyncPayload.MarkerEntry> markers) {}

    private record PendingRequest(int scaleBlocks) {}

    private static final class PlayerScanSlot {
        final AtomicLong seq = new AtomicLong(0L);
        boolean inFlight;
        @Nullable String inFlightDimId;
        int inFlightScale;
        @Nullable PendingRequest pending;
        @Nullable CachedMarkers cachedMarkers;
    }

    private record TerrainTileKey(String dimId, long seed, int stepBlocks, int tileX, int tileZ) {}

    private record TileWork(int slotIdx, TerrainTileKey key, int tileCellX0, int tileCellZ0) {}

    private record ScanInputs(
            String dimId,
            boolean abyssalDim,
            ChunkGenerator generator,
            @Nullable DensityFunction finalDensity,
            @Nullable DensityFunction fastInitialDensity,
            ChunkGeneratorStructureState structureState,
            RandomState randomState,
            BiomeSource biomeSource,
            LevelHeightAccessor heightAccessor,
            Registry<StructureSet> setRegistry,
            int seaLevel,
            int deepOceanMinDepth,
            long seed,
            int centerX,
            int centerZ,
            int scaleBlocks,
            int stepBlocks,
            int cellOriginX,
            int cellOriginZ,
            @Nullable byte[] loadedCells,
            List<SeaChartSyncPayload.MarkerEntry> preCapturedPortalMarkers,
            Map<Byte, List<Candidate>> preCapturedLoadedStructures,
            LongSet loadedChunkKeys
    ) {}

    private record StructureKindCache(Registry<Structure> registry, IdentityHashMap<Structure, Byte> map) {}

    private static volatile @Nullable StructureKindCache cachedStructureKinds;

    private static volatile long serverGeneration = 1L;
    private static final AtomicInteger GLOBAL_IN_FLIGHT = new AtomicInteger(0);
    private static final Map<UUID, LastSyncKey> PLAYER_LAST_SYNC = new ConcurrentHashMap<>();
    private static final Map<UUID, PlayerScanSlot> PLAYER_SLOTS = new ConcurrentHashMap<>();
    private static final Object TILE_CACHE_LOCK = new Object();
    private static final LinkedHashMap<TerrainTileKey, byte[]> TERRAIN_TILE_CACHE =
            new LinkedHashMap<>(512, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<TerrainTileKey, byte[]> eldest) {
                    return size() > MAX_CACHED_TILES;
                }
            };

    private SeaChartScanner() {}

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        resetServerState();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        resetServerState();
    }

    private static void resetServerState() {
        serverGeneration++;
        PLAYER_LAST_SYNC.clear();
        PLAYER_SLOTS.clear();
        GLOBAL_IN_FLIGHT.set(0);
        synchronized (TILE_CACHE_LOCK) {
            TERRAIN_TILE_CACHE.clear();
        }
        cachedStructureKinds = null;
    }

    @Nullable
    private static byte[] getCachedTile(TerrainTileKey key) {
        synchronized (TILE_CACHE_LOCK) {
            return TERRAIN_TILE_CACHE.get(key);
        }
    }

    private static void putCachedTile(TerrainTileKey key, byte[] tile) {
        synchronized (TILE_CACHE_LOCK) {
            TERRAIN_TILE_CACHE.put(key, tile);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack chart = findHeldChart(player);
        if (chart.isEmpty()) return;

        SeaChartSettings settings = SeaChartLocatorItem.getSettings(chart);
        ServerLevel level = player.serverLevel();
        String dimId = level.dimension().location().toString();
        LastSyncKey prev = PLAYER_LAST_SYNC.get(player.getUUID());
        // 首次切出海图、跨维度或比例尺变更时免除 10 tick 节流，当 tick 立即扫描（消除 0~500ms 触发空等）。
        boolean urgent = prev == null
                || !prev.dimId().equals(dimId)
                || prev.scaleBlocks() != settings.scaleBlocks();
        if (!urgent && player.tickCount % 10 != 0) return;

        PlayerScanSlot existingSlot = PLAYER_SLOTS.get(player.getUUID());
        if (existingSlot != null && existingSlot.inFlight) {
            if (dimId.equals(existingSlot.inFlightDimId) && existingSlot.inFlightScale == settings.scaleBlocks()) {
                return;
            }
            if (!urgent || (existingSlot.pending != null && existingSlot.pending.scaleBlocks() == settings.scaleBlocks())) {
                return;
            }
        }

        int px = Mth.floor(player.getX());
        int pz = Mth.floor(player.getZ());
        long now = level.getGameTime();
        boolean needRefresh = urgent
                || (now - prev.gameTime()) >= REFRESH_INTERVAL_TICKS
                || distSqr(px, pz, prev.x(), prev.z()) >= MOVE_REFRESH_THRESHOLD_SQR;
        if (!needRefresh) return;

        dispatchAsyncScan(player, settings.scaleBlocks(), false);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        PLAYER_LAST_SYNC.remove(uuid);
        PlayerScanSlot slot = PLAYER_SLOTS.remove(uuid);
        if (slot != null) {
            slot.seq.incrementAndGet();
            slot.pending = null;
            slot.cachedMarkers = null;
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID uuid = event.getEntity().getUUID();
        PLAYER_LAST_SYNC.remove(uuid);
        PlayerScanSlot slot = PLAYER_SLOTS.get(uuid);
        if (slot != null) {
            slot.seq.incrementAndGet();
            slot.cachedMarkers = null;
        }
    }

    public static void forceRefresh(ServerPlayer player, SeaChartSettings settings) {
        dispatchAsyncScan(player, settings.scaleBlocks(), true);
    }

    private static boolean tryAcquireGlobalBudget() {
        while (true) {
            int cur = GLOBAL_IN_FLIGHT.get();
            if (cur >= MAX_GLOBAL_IN_FLIGHT) {
                return false;
            }
            if (GLOBAL_IN_FLIGHT.compareAndSet(cur, cur + 1)) {
                return true;
            }
        }
    }

    private static void dispatchAsyncScan(ServerPlayer player, int scaleBlocks, boolean force) {
        UUID uuid = player.getUUID();
        int normalizedScale = SeaChartSettings.normalizeScale(scaleBlocks);
        PlayerScanSlot slot = PLAYER_SLOTS.computeIfAbsent(uuid, ignored -> new PlayerScanSlot());
        long reqSeq = slot.seq.incrementAndGet();
        if (slot.inFlight) {
            // 同一玩家严格单在途槽：合并最新请求，避免右键连点触发乱序覆盖。
            slot.pending = new PendingRequest(normalizedScale);
            return;
        }
        if (!tryAcquireGlobalBudget()) {
            if (force) {
                PLAYER_LAST_SYNC.remove(uuid);
            }
            return;
        }

        slot.inFlight = true;
        slot.inFlightDimId = player.serverLevel().dimension().location().toString();
        slot.inFlightScale = normalizedScale;
        slot.pending = null;
        ServerLevel level = player.serverLevel();
        String dimId = slot.inFlightDimId;
        int px = Mth.floor(player.getX());
        int pz = Mth.floor(player.getZ());
        long gen = serverGeneration;
        ScanInputs inputs = captureInputs(level, px, pz, normalizedScale);

        CachedMarkers prevMarkers = slot.cachedMarkers;
        boolean reuseMarkers = !force
                && prevMarkers != null
                && prevMarkers.dimId().equals(dimId)
                && distSqr(px, pz, prevMarkers.x(), prevMarkers.z()) < MARKER_CACHE_RADIUS_SQR
                && !hasLoadedMarkerDrift(prevMarkers.markers(), inputs);
        List<SeaChartSyncPayload.MarkerEntry> initialMarkers = reuseMarkers ? prevMarkers.markers() : List.of();

        CompletableFuture.supplyAsync(() -> {
            long t0 = System.nanoTime();
            var server = level.getServer();

            // 阶段 0（仅大量新区域冷瓦片时启用）：先以 32x32 粗扫 + 近处已加载高清（~15-35ms）秒推首帧轮廓，消除空屏等待。
            byte[] coarseMask = sampleCoarseMaskIfCold(inputs);
            if (coarseMask != null && server != null && gen == serverGeneration) {
                SeaChartSyncPayload coarseSnap = new SeaChartSyncPayload(
                        inputs.dimId(), inputs.centerX(), inputs.centerZ(),
                        inputs.scaleBlocks(), coarseMask, initialMarkers, SeaChartSyncPayload.STAGE_COARSE);
                server.execute(() -> pushIntermediateSnapshot(player, uuid, slot, dimId, gen, reqSeq, coarseSnap));
            }
            long tCoarse = System.nanoTime();

            // 阶段 1：多核并行计算全部 128x128 高清瓦片并后处理封口。
            byte[] landMask = sampleLandWaterMask(inputs);
            long t1 = System.nanoTime();

            if (reuseMarkers) {
                ModLog.debug(ModLog.Event.SEA_CHART, "action", "sea_chart_scan",
                        "scale", normalizedScale,
                        "coarseMs", coarseMask != null ? (tCoarse - t0) / 1_000_000L : 0L,
                        "terrainMs", (t1 - t0) / 1_000_000L, "markersCached", true);
                return new SeaChartSyncPayload(inputs.dimId(), inputs.centerX(), inputs.centerZ(),
                        inputs.scaleBlocks(), landMask, initialMarkers, SeaChartSyncPayload.STAGE_COMPLETE);
            }

            // 阶段 1 推送高清底图（标记仍在扫描中，客户端保留轻扫提示并触发粗->清径向锐化波）。
            SeaChartSyncPayload terrainOnly = new SeaChartSyncPayload(
                    inputs.dimId(), inputs.centerX(), inputs.centerZ(),
                    inputs.scaleBlocks(), landMask, initialMarkers, SeaChartSyncPayload.STAGE_HD_SCANNING_MARKERS);
            if (server != null && gen == serverGeneration) {
                server.execute(() -> pushIntermediateSnapshot(player, uuid, slot, dimId, gen, reqSeq, terrainOnly));
            }

            // 阶段 2：补扫遗迹/战役/决战主岛标点并下发完整快照。
            List<SeaChartSyncPayload.MarkerEntry> markers = scanAllMarkers(inputs);
            long t2 = System.nanoTime();
            ModLog.debug(ModLog.Event.SEA_CHART, "action", "sea_chart_scan",
                    "scale", normalizedScale,
                    "coarseMs", coarseMask != null ? (tCoarse - t0) / 1_000_000L : 0L,
                    "terrainMs", (t1 - t0) / 1_000_000L,
                    "markersMs", (t2 - t1) / 1_000_000L,
                    "markerCount", markers.size());
            return new SeaChartSyncPayload(inputs.dimId(), inputs.centerX(), inputs.centerZ(),
                    inputs.scaleBlocks(), landMask, List.copyOf(markers), SeaChartSyncPayload.STAGE_COMPLETE);
        }, CHART_EXECUTOR).whenComplete((snapshot, err) -> {
            if (err != null) {
                ModLog.warn(ModLog.Event.SEA_CHART, "dim", dimId, "x", px, "z", pz, "err", err);
            }
            var server = level.getServer();
            if (server != null) {
                server.execute(() -> finishAsyncScan(player, uuid, slot, dimId, px, pz, normalizedScale, gen, reqSeq, snapshot, !reuseMarkers));
            } else if (gen == serverGeneration) {
                GLOBAL_IN_FLIGHT.updateAndGet(v -> Math.max(0, v - 1));
            }
        });
    }

    private static void pushIntermediateSnapshot(ServerPlayer player, UUID uuid, PlayerScanSlot slot,
                                                 String dimId, long gen, long reqSeq,
                                                 SeaChartSyncPayload terrainSnapshot) {
        if (gen != serverGeneration) return;
        if (PLAYER_SLOTS.get(uuid) != slot || player.hasDisconnected()) return;
        if (slot.seq.get() != reqSeq) return;
        if (!player.serverLevel().dimension().location().toString().equals(dimId)) return;
        if (findHeldChart(player).isEmpty()) return;
        SeaChartNetworking.sendSnapshot(player, attachHarborMarkers(player, terrainSnapshot));
    }

    private static void finishAsyncScan(ServerPlayer player, UUID uuid, PlayerScanSlot slot,
                                        String dimId, int px, int pz, int normalizedScale,
                                        long gen, long reqSeq, @Nullable SeaChartSyncPayload snapshot,
                                        boolean scannedFreshMarkers) {
        if (gen != serverGeneration) {
            return;
        }
        GLOBAL_IN_FLIGHT.updateAndGet(v -> Math.max(0, v - 1));
        slot.inFlight = false;
        slot.inFlightDimId = null;
        slot.inFlightScale = 0;
        PendingRequest next = slot.pending;
        slot.pending = null;

        boolean stillSameSession = PLAYER_SLOTS.get(uuid) == slot && !player.hasDisconnected();
        if (stillSameSession && snapshot != null
                && slot.seq.get() == reqSeq
                && player.serverLevel().dimension().location().toString().equals(dimId)
                && !findHeldChart(player).isEmpty()) {
            if (scannedFreshMarkers) {
                slot.cachedMarkers = new CachedMarkers(dimId, px, pz, snapshot.markers());
            }
            PLAYER_LAST_SYNC.put(uuid, new LastSyncKey(dimId, px, pz, normalizedScale, player.serverLevel().getGameTime()));
            SeaChartNetworking.sendSnapshot(player, attachHarborMarkers(player, snapshot));
        }

        if (next != null && stillSameSession && !findHeldChart(player).isEmpty()) {
            dispatchAsyncScan(player, next.scaleBlocks(), true);
        }
    }

    public static ItemStack findHeldChart(ServerPlayer player) {
        if (player.getMainHandItem().is(ModItems.SEA_CHART_LOCATOR.get())) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().is(ModItems.SEA_CHART_LOCATOR.get())) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    // 公开无副作用扫描入口，供单元测试与 GameTest 直接调用（零区块加载）。
    public static SeaChartSyncPayload scan(ServerLevel level, int centerX, int centerZ, int scaleBlocks) {
        return scanFromInputs(captureInputs(level, centerX, centerZ, SeaChartSettings.normalizeScale(scaleBlocks)));
    }

    // 供测试与主线程单播复用：在基础地形/遗迹快照上追加该玩家主世界可见母港（本人名下 + 背包/副手提督终端绑定）。
    public static SeaChartSyncPayload scanForPlayer(
            ServerLevel level, ServerPlayer player, int centerX, int centerZ, int scaleBlocks) {
        return attachHarborMarkers(player, scan(level, centerX, centerZ, scaleBlocks));
    }

    // 必须在服务端主线程调用，严禁在后台扫描线程直接读取 HarborRegistrySavedData。
    public static SeaChartSyncPayload attachHarborMarkers(ServerPlayer player, SeaChartSyncPayload base) {
        if (player == null || base == null) return base;
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD
                || !Level.OVERWORLD.location().toString().equals(base.dimensionId())) {
            return base;
        }
        HarborRegistrySavedData reg = HarborRegistrySavedData.get(level);
        Map<UUID, BlockPos> visible = new LinkedHashMap<>();
        for (HarborRegistrySavedData.HarborRecord rec : reg.ownedHarbors(player.getUUID())) {
            visible.put(rec.harborId(), rec.admiraltyPos());
        }
        for (UUID linkedId : AdmiraltyTerminalItem.collectLinkedHarborIds(player)) {
            if (!visible.containsKey(linkedId)) {
                HarborRegistrySavedData.findByHarborId(level, linkedId)
                        .ifPresent(rec -> visible.put(rec.harborId(), rec.admiraltyPos()));
            }
        }
        if (visible.isEmpty()) {
            return base;
        }
        List<SeaChartSyncPayload.MarkerEntry> merged = new ArrayList<>(base.markers());
        for (BlockPos pos : visible.values()) {
            if (merged.size() >= SeaChartSyncPayload.MAX_MARKERS) break;
            merged.add(new SeaChartSyncPayload.MarkerEntry(
                    SeaChartSyncPayload.KIND_HARBOR, pos.getX(), pos.getZ()));
        }
        return new SeaChartSyncPayload(
                base.dimensionId(), base.centerX(), base.centerZ(), base.scaleBlocks(),
                base.landBitmask(), List.copyOf(merged), base.stage());
    }

    private static ScanInputs captureInputs(ServerLevel level, int centerX, int centerZ, int normalizedScale) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        ChunkGeneratorStructureState structureState = level.getChunkSource().getGeneratorState();
        RandomState randomState = level.getChunkSource().randomState();
        BiomeSource biomeSource = generator.getBiomeSource();
        Registry<StructureSet> setRegistry = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        DensityFunction finalDensity = generator instanceof NoiseBasedChunkGenerator
                ? randomState.router().finalDensity() : null;
        DensityFunction rawInitialDensity = generator instanceof NoiseBasedChunkGenerator
                ? randomState.router().initialDensityWithoutJaggedness() : null;
        int seaLevel = generator.getSeaLevel();
        String dimId = level.dimension().location().toString();
        boolean abyssalDim = AbyssalDimensionConstants.DIMENSION_ID.equals(dimId);
        int deepOceanMinDepth = AbyssalDimensionConstants.deepOceanMinDepthForDimension(dimId);
        DensityFunction fastInitialDensity = (!abyssalDim && finalDensity != null && rawInitialDensity != null
                && isUsableInitialDensity(rawInitialDensity, finalDensity, centerX, centerZ, seaLevel))
                ? rawInitialDensity : null;
        int stepBlocks = (normalizedScale * 2) / SeaChartSyncPayload.GRID_SIZE;
        int alignedCenterX = Math.floorDiv(centerX, stepBlocks) * stepBlocks;
        int alignedCenterZ = Math.floorDiv(centerZ, stepBlocks) * stepBlocks;
        int cellOriginX = Math.floorDiv(alignedCenterX - normalizedScale, stepBlocks);
        int cellOriginZ = Math.floorDiv(alignedCenterZ - normalizedScale, stepBlocks);
        // 单遍服务端主线程拍摄已加载区块地形、结构起点与事件驱动标记快照（严格 getChunkNow 零加载），后台线程只读不可变数据。
        int viewDist = level.getServer() != null ? level.getServer().getPlayerList().getViewDistance() : 12;
        int loadedRadius = Math.min(LOADED_SCAN_CHUNK_CAP, Math.max(12, viewDist + 2));
        int centerCx = centerX >> 4;
        int centerCz = centerZ >> 4;

        int n = SeaChartSyncPayload.GRID_SIZE;
        int halfStep = stepBlocks >> 1;
        int firstWx = cellOriginX * stepBlocks + halfStep;
        int firstWz = cellOriginZ * stepBlocks + halfStep;
        int lastWx = (cellOriginX + n - 1) * stepBlocks + halfStep;
        int lastWz = (cellOriginZ + n - 1) * stepBlocks + halfStep;
        int minCx = Math.max(firstWx >> 4, centerCx - loadedRadius);
        int maxCx = Math.min((lastWx + halfStep) >> 4, centerCx + loadedRadius);
        int minCz = Math.max(firstWz >> 4, centerCz - loadedRadius);
        int maxCz = Math.min((lastWz + halfStep) >> 4, centerCz + loadedRadius);
        boolean hasCellBounds = minCx <= maxCx && minCz <= maxCz;
        int spanX = hasCellBounds ? (maxCx - minCx + 1) : 0;
        int spanZ = hasCellBounds ? (maxCz - minCz + 1) : 0;
        LevelChunk[] chunkGrid = hasCellBounds ? new LevelChunk[spanX * spanZ] : null;
        int gridLoadedCount = 0;

        ServerChunkCache chunkSource = level.getChunkSource();
        IdentityHashMap<Structure, Byte> kindMap = structureKindMap(level.registryAccess().registryOrThrow(Registries.STRUCTURE));
        Map<Byte, List<Candidate>> byKind = new HashMap<>();
        int diameter = loadedRadius * 2 + 1;
        LongOpenHashSet loadedKeys = new LongOpenHashSet(Math.min(diameter * diameter, 1024));

        for (int cz = centerCz - loadedRadius; cz <= centerCz + loadedRadius; cz++) {
            boolean inZ = hasCellBounds && cz >= minCz && cz <= maxCz;
            int row = inZ ? (cz - minCz) * spanX : 0;
            for (int cx = centerCx - loadedRadius; cx <= centerCx + loadedRadius; cx++) {
                LevelChunk chunk = chunkSource.getChunkNow(cx, cz);
                if (chunk == null) continue;
                loadedKeys.add(ChunkPos.asLong(cx, cz));
                if (inZ && cx >= minCx && cx <= maxCx) {
                    chunkGrid[row + (cx - minCx)] = chunk;
                    gridLoadedCount++;
                }
                var starts = chunk.getAllStarts();
                if (!starts.isEmpty()) {
                    for (var entry : starts.entrySet()) {
                        var start = entry.getValue();
                        if (start == null || !start.isValid()) continue;
                        Byte kindObj = kindMap.get(entry.getKey());
                        if (kindObj == null) continue;
                        BlockPos center = start.getBoundingBox().getCenter();
                        byKind.computeIfAbsent(kindObj, k -> new ArrayList<>())
                                .add(new Candidate(center.getX(), center.getZ(),
                                        distSqr(center.getX(), center.getZ(), centerX, centerZ)));
                    }
                }
            }
        }

        // 从事件驱动索引 O(已加载站点数) 读取指挥浮标、决战信标与深海传送门，避免遍历全区块 BlockEntity 与 POI Stream。
        LoadedSeaMarkerIndex.DimState markerState = LoadedSeaMarkerIndex.stateIfPresent(level);
        if (markerState != null) {
            appendIndexedBlockEntityMarkers(chunkSource, loadedKeys, markerState.buoys(),
                    centerX, centerZ, SeaChartSyncPayload.KIND_CAMPAIGN_SITE, CampaignCommandBuoyBlockEntity.class, byKind);
            appendIndexedBlockEntityMarkers(chunkSource, loadedKeys, markerState.beacons(),
                    centerX, centerZ, SeaChartSyncPayload.KIND_DECISIVE_MAIN_ISLAND, DecisiveCommandBeaconBlockEntity.class, byKind);
        }

        byte[] loadedCells = (chunkGrid != null && gridLoadedCount > 0)
                ? classifyLoadedChunkGrid(chunkGrid, minCx, maxCx, minCz, maxCz, spanX, spanZ,
                        seaLevel, deepOceanMinDepth, stepBlocks, halfStep, firstWx, firstWz)
                : null;
        List<SeaChartSyncPayload.MarkerEntry> portalMarkers = (markerState != null && AbyssalDimensions.isAbyssalWill(level))
                ? captureLoadedPortalMarkers(level, loadedKeys, markerState.portals(), centerX, centerZ, 2)
                : List.of();
        return new ScanInputs(
                dimId,
                abyssalDim,
                generator,
                finalDensity,
                fastInitialDensity,
                structureState,
                randomState,
                biomeSource,
                level,
                setRegistry,
                seaLevel,
                deepOceanMinDepth,
                level.getSeed(),
                alignedCenterX,
                alignedCenterZ,
                normalizedScale,
                stepBlocks,
                cellOriginX,
                cellOriginZ,
                loadedCells,
                portalMarkers,
                byKind,
                loadedKeys
        );
    }

    // 校验 initialDensityWithoutJaggedness 与 finalDensity 是否具备一致海陆相关性（过滤把 initial 写死为常量 0 的自定义数据包）。
    private static boolean isUsableInitialDensity(DensityFunction initial, DensityFunction finalDensity,
                                                  int centerX, int centerZ, int seaLevel) {
        MutablePointContext ctx = new MutablePointContext();
        double firstInit = Double.NaN;
        boolean varied = false;
        int[][] offsets = {{-128, -128}, {128, -128}, {-128, 128}, {128, 128}};
        for (int[] off : offsets) {
            int wx = centerX + off[0];
            int wz = centerZ + off[1];
            double initVal = initial.compute(ctx.set(wx, seaLevel - 1, wz));
            if (Double.isNaN(firstInit)) {
                firstInit = initVal;
            } else if (Math.abs(initVal - firstInit) > 1.0E-4) {
                varied = true;
            }
            if (initVal > 0.45 && finalDensity.compute(ctx.set(wx, seaLevel - 1, wz)) <= 0.0) {
                return false;
            }
            if (initVal < -0.30 && finalDensity.compute(ctx.set(wx, seaLevel - 1, wz)) > 0.0) {
                return false;
            }
        }
        return varied;
    }

    private static IdentityHashMap<Structure, Byte> structureKindMap(Registry<Structure> registry) {
        StructureKindCache cached = cachedStructureKinds;
        if (cached != null && cached.registry() == registry) {
            return cached.map();
        }
        IdentityHashMap<Structure, Byte> map = new IdentityHashMap<>(16);
        for (var entry : registry.entrySet()) {
            byte kind = mapStructureIdToKind(entry.getKey().location());
            if (kind >= 0) {
                map.put(entry.getValue(), kind);
            }
        }
        cachedStructureKinds = new StructureKindCache(registry, map);
        return map;
    }

    private static void appendIndexedBlockEntityMarkers(
            ServerChunkCache chunkSource, LongOpenHashSet loadedKeys, long[] positions,
            int centerX, int centerZ, byte kind, Class<?> expectedType, Map<Byte, List<Candidate>> byKind) {
        if (positions.length == 0) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (long posLong : positions) {
            int bx = BlockPos.getX(posLong);
            int bz = BlockPos.getZ(posLong);
            int cx = bx >> 4;
            int cz = bz >> 4;
            if (!loadedKeys.contains(ChunkPos.asLong(cx, cz))) continue;
            LevelChunk chunk = chunkSource.getChunkNow(cx, cz);
            if (chunk == null) continue;
            cursor.set(bx, BlockPos.getY(posLong), bz);
            if (expectedType.isInstance(chunk.getBlockEntity(cursor))) {
                byKind.computeIfAbsent(kind, k -> new ArrayList<>())
                        .add(new Candidate(bx, bz, distSqr(bx, bz, centerX, centerZ)));
            }
        }
    }

    private static byte mapStructureIdToKind(@Nullable ResourceLocation structId) {
        if (structId == null) return -1;
        String full = structId.toString();
        return switch (full) {
            case "piranport:abyssal_portal_ruin" -> SeaChartSyncPayload.KIND_PORTAL_RUIN;
            case "piranport:abyssal_supply_station" -> SeaChartSyncPayload.KIND_SUPPLY_STATION;
            case "piranport:abyssal_outpost", "piranport:abyssal_coastal_outpost" -> SeaChartSyncPayload.KIND_OUTPOST;
            case "piranport:abyssal_base" -> SeaChartSyncPayload.KIND_ABYSSAL_BASE;
            case "piranport:overworld_campaign_site", "piranport:abyssal_will_campaign_site" -> SeaChartSyncPayload.KIND_CAMPAIGN_SITE;
            case "piranport:abyssal_decisive_main_island" -> SeaChartSyncPayload.KIND_DECISIVE_MAIN_ISLAND;
            case "minecraft:shipwreck", "minecraft:shipwreck_beached" -> SeaChartSyncPayload.KIND_SHIPWRECK;
            case "minecraft:buried_treasure" -> SeaChartSyncPayload.KIND_BURIED_TREASURE;
            case "minecraft:monument" -> SeaChartSyncPayload.KIND_OCEAN_MONUMENT;
            default -> -1;
        };
    }

    // 零区块加载读取当前已加载区块内最近至多 limit 处己方活跃深海传送门（同一门多格合并去重）。
    private static List<SeaChartSyncPayload.MarkerEntry> captureLoadedPortalMarkers(
            ServerLevel level, LongOpenHashSet loadedKeys, long[] portalPositions, int centerX, int centerZ, int limit) {
        if (portalPositions.length == 0) return List.of();
        List<Candidate> found = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (long posLong : portalPositions) {
            int px = BlockPos.getX(posLong);
            int pz = BlockPos.getZ(posLong);
            if (!loadedKeys.contains(ChunkPos.asLong(px >> 4, pz >> 4))) continue;
            cursor.set(px, BlockPos.getY(posLong), pz);
            if (level.getBlockState(cursor).is(ModBlocks.ABYSSAL_PORTAL.get())) {
                found.add(new Candidate(px, pz, distSqr(px, pz, centerX, centerZ)));
            } else {
                LoadedSeaMarkerIndex.unregisterPortal(level, cursor);
            }
        }
        if (found.isEmpty()) return List.of();
        List<Candidate> top = deduplicateTop(found, limit);
        List<SeaChartSyncPayload.MarkerEntry> out = new ArrayList<>(top.size());
        for (Candidate c : top) {
            out.add(new SeaChartSyncPayload.MarkerEntry(SeaChartSyncPayload.KIND_ACTIVE_PORTAL, c.worldX(), c.worldZ()));
        }
        return List.copyOf(out);
    }

    private static byte[] classifyLoadedChunkGrid(
            LevelChunk[] chunkGrid, int minCx, int maxCx, int minCz, int maxCz, int spanX, int spanZ,
            int seaLevel, int deepOceanMinDepth, int stepBlocks, int halfStep, int firstWx, int firstWz) {
        int n = SeaChartSyncPayload.GRID_SIZE;
        byte[] loadedCells = new byte[n * n];
        Arrays.fill(loadedCells, CELL_UNLOADED);
        int minWorldX = minCx << 4;
        int maxWorldX = (maxCx << 4) + 15;
        int minWorldZ = minCz << 4;
        int maxWorldZ = (maxCz << 4) + 15;
        int gxMin = Mth.clamp(Math.floorDiv(minWorldX - firstWx, stepBlocks), 0, n - 1);
        int gxMax = Mth.clamp(Math.floorDiv(maxWorldX - firstWx, stepBlocks), 0, n - 1);
        int gzMin = Mth.clamp(Math.floorDiv(minWorldZ - firstWz, stepBlocks), 0, n - 1);
        int gzMax = Mth.clamp(Math.floorDiv(maxWorldZ - firstWz, stepBlocks), 0, n - 1);

        int sampleQuartY = QuartPos.fromBlock(seaLevel);
        boolean needRiverSubsample = stepBlocks >= 16;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int gz = gzMin; gz <= gzMax; gz++) {
            int wz = firstWz + gz * stepBlocks;
            int wzDiag = wz + halfStep;
            int cz = wz >> 4;
            int czDiag = wzDiag >> 4;
            int rowOff = gz * n;
            for (int gx = gxMin; gx <= gxMax; gx++) {
                int wx = firstWx + gx * stepBlocks;
                LevelChunk chunk = chunkAt(chunkGrid, minCx, minCz, spanX, spanZ, wx >> 4, cz);
                if (chunk == null) {
                    continue;
                }
                byte cell = classifyLoadedColumn(chunk, wx, wz, seaLevel, deepOceanMinDepth, sampleQuartY, pos);
                if (cell == SeaChartSyncPayload.CELL_LAND && needRiverSubsample) {
                    int wxDiag = wx + halfStep;
                    LevelChunk diagChunk = chunkAt(chunkGrid, minCx, minCz, spanX, spanZ, wxDiag >> 4, czDiag);
                    if (diagChunk != null
                            && classifyLoadedColumn(diagChunk, wxDiag, wzDiag, seaLevel, deepOceanMinDepth, sampleQuartY, pos)
                            == SeaChartSyncPayload.CELL_RIVER) {
                        cell = SeaChartSyncPayload.CELL_RIVER;
                    }
                }
                loadedCells[rowOff + gx] = cell;
            }
        }
        return loadedCells;
    }

    @Nullable
    private static LevelChunk chunkAt(LevelChunk[] grid, int minCx, int minCz, int spanX, int spanZ, int cx, int cz) {
        int ix = cx - minCx;
        int iz = cz - minCz;
        if (ix < 0 || ix >= spanX || iz < 0 || iz >= spanZ) {
            return null;
        }
        return grid[iz * spanX + ix];
    }

    // 近处已加载区块真实地形判别：忽略悬伸树叶但保留实心山体/建筑，兼容冰封海面与海带水柱。
    private static byte classifyLoadedColumn(LevelChunk chunk, int wx, int wz, int seaLevel,
                                             int deepOceanMinDepth, int sampleQuartY, BlockPos.MutableBlockPos pos) {
        int minY = chunk.getMinBuildHeight();
        int maxY = chunk.getMaxBuildHeight();
        int surfaceY = seaLevel - 1;
        if (surfaceY < minY || surfaceY >= maxY) {
            return SeaChartSyncPayload.CELL_LAND;
        }
        int motionTop = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx & 15, wz & 15);
        if (motionTop > seaLevel + 1) {
            return SeaChartSyncPayload.CELL_LAND;
        }
        pos.set(wx, surfaceY, wz);
        boolean isWaterSurface = chunk.getFluidState(pos).is(FluidTags.WATER);
        if (!isWaterSurface && surfaceY - 1 >= minY && chunk.getBlockState(pos).is(BlockTags.ICE)) {
            pos.set(wx, surfaceY - 1, wz);
            isWaterSurface = chunk.getFluidState(pos).is(FluidTags.WATER);
        }
        if (!isWaterSurface) {
            return SeaChartSyncPayload.CELL_LAND;
        }
        int deepY = seaLevel - deepOceanMinDepth;
        if (deepY >= minY) {
            pos.set(wx, deepY, wz);
            if (chunk.getFluidState(pos).is(FluidTags.WATER)) {
                return SeaChartSyncPayload.CELL_DEEP_OCEAN;
            }
        }
        Holder<Biome> biome = chunk.getNoiseBiome(QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz));
        return biome.is(BiomeTags.IS_RIVER) ? SeaChartSyncPayload.CELL_RIVER : SeaChartSyncPayload.CELL_OCEAN;
    }

    private static boolean hasLoadedMarkerDrift(List<SeaChartSyncPayload.MarkerEntry> cached, ScanInputs inputs) {
        for (SeaChartSyncPayload.MarkerEntry m : cached) {
            if (m.kind() == SeaChartSyncPayload.KIND_ACTIVE_PORTAL) continue;
            long chunkKey = ChunkPos.asLong(m.worldX() >> 4, m.worldZ() >> 4);
            if (!inputs.loadedChunkKeys().contains(chunkKey)) continue;
            List<Candidate> realList = inputs.preCapturedLoadedStructures().get(m.kind());
            boolean confirmed = false;
            if (realList != null) {
                for (Candidate c : realList) {
                    if (distSqr(c.worldX(), c.worldZ(), m.worldX(), m.worldZ()) < 32L * 32L) {
                        confirmed = true;
                        break;
                    }
                }
            }
            if (!confirmed) {
                return true;
            }
        }
        return false;
    }

    private static SeaChartSyncPayload scanFromInputs(ScanInputs inputs) {
        byte[] landMask = sampleLandWaterMask(inputs);
        List<SeaChartSyncPayload.MarkerEntry> markers = scanAllMarkers(inputs);
        return new SeaChartSyncPayload(
                inputs.dimId(),
                inputs.centerX(), inputs.centerZ(), inputs.scaleBlocks(), landMask, List.copyOf(markers));
    }

    private static List<SeaChartSyncPayload.MarkerEntry> scanAllMarkers(ScanInputs inputs) {
        MutablePointContext ctx = new MutablePointContext();
        if (AbyssalDimensionConstants.DIMENSION_ID.equals(inputs.dimId())) {
            List<SeaChartSyncPayload.MarkerEntry> abyssalMarkers = new ArrayList<>(inputs.preCapturedPortalMarkers());
            abyssalMarkers.addAll(findNearestInSets(
                    inputs, ctx, List.of(SET_ABYSSAL_CAMPAIGN), SeaChartSyncPayload.KIND_CAMPAIGN_SITE, 3, 12));
            abyssalMarkers.addAll(findNearestInSets(
                    inputs, ctx, List.of(SET_DECISIVE_MAIN_ISLAND), SeaChartSyncPayload.KIND_DECISIVE_MAIN_ISLAND, 2, 12));
            return abyssalMarkers;
        }
        List<SeaChartSyncPayload.MarkerEntry> markers = new ArrayList<>(18);
        // 1. 本模组 4 类遗迹 + 主世界海域战役浮标：每类各取最近 2 个。
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_PORTAL_RUIN), SeaChartSyncPayload.KIND_PORTAL_RUIN, 2, 12));
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_SUPPLY_STATION), SeaChartSyncPayload.KIND_SUPPLY_STATION, 2, 12));
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_OUTPOST, SET_COASTAL_OUTPOST), SeaChartSyncPayload.KIND_OUTPOST, 2, 12));
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_ABYSSAL_BASE), SeaChartSyncPayload.KIND_ABYSSAL_BASE, 2, 12));
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_OVERWORLD_CAMPAIGN), SeaChartSyncPayload.KIND_CAMPAIGN_SITE, 2, 12));

        // 2. 原版 3 类海上遗迹：各取最近 2 个（埋藏宝藏 frequency=0.01，放宽格点半径至 20）。
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_SHIPWRECKS), SeaChartSyncPayload.KIND_SHIPWRECK, 2, 10));
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_BURIED_TREASURE), SeaChartSyncPayload.KIND_BURIED_TREASURE, 2, 20));
        markers.addAll(findNearestInSets(inputs, ctx, List.of(SET_OCEAN_MONUMENTS), SeaChartSyncPayload.KIND_OCEAN_MONUMENT, 2, 9));
        return markers;
    }

    // 阶段 0 粗扫：仅在冷瓦片达到阈值时触发，以 32x32 粗块（1024 点）并保留已加载高清与已缓存瓦片，极速生成首帧海陆轮廓。
    @Nullable
    private static byte[] sampleCoarseMaskIfCold(ScanInputs inputs) {
        int n = SeaChartSyncPayload.GRID_SIZE;
        int cellOriginX = inputs.cellOriginX();
        int cellOriginZ = inputs.cellOriginZ();
        int stepBlocks = inputs.stepBlocks();
        byte[] loadedCells = inputs.loadedCells();

        int minTileX = Math.floorDiv(cellOriginX, TILE_SIZE);
        int maxTileX = Math.floorDiv(cellOriginX + n - 1, TILE_SIZE);
        int minTileZ = Math.floorDiv(cellOriginZ, TILE_SIZE);
        int maxTileZ = Math.floorDiv(cellOriginZ + n - 1, TILE_SIZE);
        int tileCols = maxTileX - minTileX + 1;
        int tileRows = maxTileZ - minTileZ + 1;
        byte[][] cachedTiles = new byte[tileCols * tileRows][];
        int uncachedCount = 0;

        for (int tileZ = minTileZ; tileZ <= maxTileZ; tileZ++) {
            int tileCellZ0 = tileZ * TILE_SIZE;
            int gz0 = Math.max(0, tileCellZ0 - cellOriginZ);
            int gz1 = Math.min(n - 1, tileCellZ0 + TILE_SIZE - 1 - cellOriginZ);
            int tRow = (tileZ - minTileZ) * tileCols;
            for (int tileX = minTileX; tileX <= maxTileX; tileX++) {
                int tileCellX0 = tileX * TILE_SIZE;
                int gx0 = Math.max(0, tileCellX0 - cellOriginX);
                int gx1 = Math.min(n - 1, tileCellX0 + TILE_SIZE - 1 - cellOriginX);
                if (!tileNeedsUnloaded(loadedCells, n, gx0, gx1, gz0, gz1)) {
                    continue;
                }
                TerrainTileKey key = new TerrainTileKey(inputs.dimId(), inputs.seed(), stepBlocks, tileX, tileZ);
                byte[] tile = getCachedTile(key);
                if (tile != null) {
                    cachedTiles[tRow + (tileX - minTileX)] = tile;
                } else {
                    uncachedCount++;
                }
            }
        }
        if (uncachedCount < COARSE_MIN_UNCACHED_TILES) {
            return null;
        }

        int halfStep = stepBlocks >> 1;
        int sampleQuartY = QuartPos.fromBlock(inputs.seaLevel());
        int seaLevel = inputs.seaLevel();
        byte[] cells = new byte[n * n];
        int coarseDim = n / COARSE_BLOCK;
        // 4 路并发计算 32x32 粗块，将首帧冷启动压低至 ~10-25ms。
        int stripeRows = Math.max(1, (coarseDim + TILE_WORKER_COUNT - 1) / TILE_WORKER_COUNT);
        List<CompletableFuture<Void>> stripes = new ArrayList<>(TILE_WORKER_COUNT);
        for (int s = 0; s < TILE_WORKER_COUNT; s++) {
            int bzStart = s * stripeRows;
            int bzEnd = Math.min(coarseDim, bzStart + stripeRows);
            if (bzStart >= bzEnd) break;
            Runnable task = () -> fillCoarseStripe(
                    inputs, loadedCells, cachedTiles, minTileX, minTileZ, tileCols,
                    n, cellOriginX, cellOriginZ, stepBlocks, halfStep, seaLevel, sampleQuartY,
                    bzStart, bzEnd, cells);
            if (s == 0) {
                // 第一条分片由当前协调线程顺带运行，少一次调度开销
                stripes.add(null);
            } else {
                stripes.add(CompletableFuture.runAsync(task, TILE_EXECUTOR));
            }
        }
        fillCoarseStripe(
                inputs, loadedCells, cachedTiles, minTileX, minTileZ, tileCols,
                n, cellOriginX, cellOriginZ, stepBlocks, halfStep, seaLevel, sampleQuartY,
                0, Math.min(coarseDim, stripeRows), cells);
        for (CompletableFuture<Void> f : stripes) {
            if (f != null) f.join();
        }
        return SeaChartSyncPayload.packTerrainCells(cells);
    }

    private static void fillCoarseStripe(
            ScanInputs inputs, @Nullable byte[] loadedCells, byte[][] cachedTiles,
            int minTileX, int minTileZ, int tileCols,
            int n, int cellOriginX, int cellOriginZ, int stepBlocks, int halfStep,
            int seaLevel, int sampleQuartY, int bzStart, int bzEnd, byte[] cells) {
        MutablePointContext ctx = new MutablePointContext();
        int coarseDim = n / COARSE_BLOCK;
        for (int bz = bzStart; bz < bzEnd; bz++) {
            int gzBase = bz * COARSE_BLOCK;
            for (int bx = 0; bx < coarseDim; bx++) {
                int gxBase = bx * COARSE_BLOCK;
                boolean anyMissing = false;
                for (int dz = 0; dz < COARSE_BLOCK; dz++) {
                    int gz = gzBase + dz;
                    int rowOff = gz * n;
                    int worldCellZ = cellOriginZ + gz;
                    int tz = Math.floorDiv(worldCellZ, TILE_SIZE) - minTileZ;
                    int lz = worldCellZ - (tz + minTileZ) * TILE_SIZE;
                    for (int dx = 0; dx < COARSE_BLOCK; dx++) {
                        int gx = gxBase + dx;
                        int idx = rowOff + gx;
                        byte loaded = loadedCells != null ? loadedCells[idx] : CELL_UNLOADED;
                        if (loaded != CELL_UNLOADED) {
                            cells[idx] = loaded;
                            continue;
                        }
                        int worldCellX = cellOriginX + gx;
                        int tx = Math.floorDiv(worldCellX, TILE_SIZE) - minTileX;
                        byte[] cached = cachedTiles[tz * tileCols + tx];
                        if (cached != null) {
                            int lx = worldCellX - (tx + minTileX) * TILE_SIZE;
                            cells[idx] = cached[lz * TILE_SIZE + lx];
                        } else {
                            cells[idx] = CELL_UNLOADED;
                            anyMissing = true;
                        }
                    }
                }
                if (anyMissing) {
                    int sampleGx = gxBase + (COARSE_BLOCK >> 1);
                    int sampleGz = gzBase + (COARSE_BLOCK >> 1);
                    int wx = (cellOriginX + sampleGx) * stepBlocks + halfStep;
                    int wz = (cellOriginZ + sampleGz) * stepBlocks + halfStep;
                    byte coarseCell = classifyUnloadedPoint(inputs, ctx, wx, wz, seaLevel, sampleQuartY);
                    for (int dz = 0; dz < COARSE_BLOCK; dz++) {
                        int rowOff = (gzBase + dz) * n;
                        for (int dx = 0; dx < COARSE_BLOCK; dx++) {
                            int idx = rowOff + gxBase + dx;
                            if (cells[idx] == CELL_UNLOADED) {
                                cells[idx] = coarseCell;
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean tileNeedsUnloaded(@Nullable byte[] loadedCells, int n,
                                             int gx0, int gx1, int gz0, int gz1) {
        if (loadedCells == null) return true;
        for (int gz = gz0; gz <= gz1; gz++) {
            int rowOff = gz * n;
            for (int gx = gx0; gx <= gx1; gx++) {
                if (loadedCells[rowOff + gx] == CELL_UNLOADED) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] sampleLandWaterMask(ScanInputs inputs) {
        int n = SeaChartSyncPayload.GRID_SIZE;
        byte[] cells = new byte[n * n];
        int stepBlocks = inputs.stepBlocks();
        int halfStep = stepBlocks >> 1;
        int cellOriginX = inputs.cellOriginX();
        int cellOriginZ = inputs.cellOriginZ();
        int sampleQuartY = QuartPos.fromBlock(inputs.seaLevel());
        boolean needRiverSubsample = !inputs.abyssalDim() && stepBlocks >= 16;
        byte[] loadedCells = inputs.loadedCells();

        // 按世界晶格 16x16 瓦片拼装：先集中检查已加载区与 LRU 缓存，再将全部未命中瓦片分发至多核工人池并行计算。
        int minTileX = Math.floorDiv(cellOriginX, TILE_SIZE);
        int maxTileX = Math.floorDiv(cellOriginX + n - 1, TILE_SIZE);
        int minTileZ = Math.floorDiv(cellOriginZ, TILE_SIZE);
        int maxTileZ = Math.floorDiv(cellOriginZ + n - 1, TILE_SIZE);
        int tileCols = maxTileX - minTileX + 1;
        int tileRows = maxTileZ - minTileZ + 1;
        byte[][] resolvedTiles = new byte[tileCols * tileRows][];
        List<TileWork> missingWork = new ArrayList<>();

        for (int tileZ = minTileZ; tileZ <= maxTileZ; tileZ++) {
            int tileCellZ0 = tileZ * TILE_SIZE;
            int gz0 = Math.max(0, tileCellZ0 - cellOriginZ);
            int gz1 = Math.min(n - 1, tileCellZ0 + TILE_SIZE - 1 - cellOriginZ);
            int tRow = (tileZ - minTileZ) * tileCols;
            for (int tileX = minTileX; tileX <= maxTileX; tileX++) {
                int tileCellX0 = tileX * TILE_SIZE;
                int gx0 = Math.max(0, tileCellX0 - cellOriginX);
                int gx1 = Math.min(n - 1, tileCellX0 + TILE_SIZE - 1 - cellOriginX);
                int slotIdx = tRow + (tileX - minTileX);

                if (!tileNeedsUnloaded(loadedCells, n, gx0, gx1, gz0, gz1)) {
                    for (int gz = gz0; gz <= gz1; gz++) {
                        int rowOff = gz * n;
                        System.arraycopy(loadedCells, rowOff + gx0, cells, rowOff + gx0, gx1 - gx0 + 1);
                    }
                    continue;
                }

                TerrainTileKey tileKey = new TerrainTileKey(inputs.dimId(), inputs.seed(), stepBlocks, tileX, tileZ);
                byte[] tile = getCachedTile(tileKey);
                if (tile != null) {
                    resolvedTiles[slotIdx] = tile;
                } else {
                    missingWork.add(new TileWork(slotIdx, tileKey, tileCellX0, tileCellZ0));
                }
            }
        }

        if (!missingWork.isEmpty()) {
            computeMissingTilesParallel(inputs, missingWork, resolvedTiles, stepBlocks, halfStep, sampleQuartY, needRiverSubsample);
        }

        for (int tileZ = minTileZ; tileZ <= maxTileZ; tileZ++) {
            int tileCellZ0 = tileZ * TILE_SIZE;
            int gz0 = Math.max(0, tileCellZ0 - cellOriginZ);
            int gz1 = Math.min(n - 1, tileCellZ0 + TILE_SIZE - 1 - cellOriginZ);
            int tRow = (tileZ - minTileZ) * tileCols;
            for (int tileX = minTileX; tileX <= maxTileX; tileX++) {
                byte[] tile = resolvedTiles[tRow + (tileX - minTileX)];
                if (tile == null) continue;
                int tileCellX0 = tileX * TILE_SIZE;
                int gx0 = Math.max(0, tileCellX0 - cellOriginX);
                int gx1 = Math.min(n - 1, tileCellX0 + TILE_SIZE - 1 - cellOriginX);
                for (int gz = gz0; gz <= gz1; gz++) {
                    int rowOff = gz * n;
                    int lzOff = (cellOriginZ + gz - tileCellZ0) * TILE_SIZE;
                    for (int gx = gx0; gx <= gx1; gx++) {
                        int idx = rowOff + gx;
                        byte loaded = loadedCells != null ? loadedCells[idx] : CELL_UNLOADED;
                        cells[idx] = loaded != CELL_UNLOADED
                                ? loaded
                                : tile[lzOff + (cellOriginX + gx - tileCellX0)];
                    }
                }
            }
        }

        cleanTerrainGrid(cells, n);
        return SeaChartSyncPayload.packTerrainCells(cells);
    }

    private static void computeMissingTilesParallel(
            ScanInputs inputs, List<TileWork> missingWork, byte[][] resolvedTiles,
            int stepBlocks, int halfStep, int sampleQuartY, boolean needRiverSubsample) {
        int total = missingWork.size();
        if (total < 4) {
            MutablePointContext ctx = new MutablePointContext();
            for (TileWork work : missingWork) {
                byte[] tile = computeUnloadedTile(inputs, ctx, work.tileCellX0(), work.tileCellZ0(),
                        stepBlocks, halfStep, sampleQuartY, needRiverSubsample);
                resolvedTiles[work.slotIdx()] = tile;
                putCachedTile(work.key(), tile);
            }
            return;
        }
        int buckets = Math.min(TILE_WORKER_COUNT, total);
        int perBucket = (total + buckets - 1) / buckets;
        List<CompletableFuture<Void>> futures = new ArrayList<>(buckets - 1);
        for (int b = 1; b < buckets; b++) {
            int from = b * perBucket;
            int to = Math.min(total, from + perBucket);
            if (from >= to) break;
            futures.add(CompletableFuture.runAsync(() -> {
                MutablePointContext ctx = new MutablePointContext();
                for (int i = from; i < to; i++) {
                    TileWork work = missingWork.get(i);
                    byte[] tile = computeUnloadedTile(inputs, ctx, work.tileCellX0(), work.tileCellZ0(),
                            stepBlocks, halfStep, sampleQuartY, needRiverSubsample);
                    resolvedTiles[work.slotIdx()] = tile;
                    putCachedTile(work.key(), tile);
                }
            }, TILE_EXECUTOR));
        }
        MutablePointContext selfCtx = new MutablePointContext();
        int selfEnd = Math.min(total, perBucket);
        for (int i = 0; i < selfEnd; i++) {
            TileWork work = missingWork.get(i);
            byte[] tile = computeUnloadedTile(inputs, selfCtx, work.tileCellX0(), work.tileCellZ0(),
                    stepBlocks, halfStep, sampleQuartY, needRiverSubsample);
            resolvedTiles[work.slotIdx()] = tile;
            putCachedTile(work.key(), tile);
        }
        for (CompletableFuture<Void> f : futures) {
            f.join();
        }
    }

    private static byte[] computeUnloadedTile(ScanInputs inputs, MutablePointContext ctx,
                                              int tileCellX0, int tileCellZ0,
                                              int stepBlocks, int halfStep, int sampleQuartY,
                                              boolean needRiverSubsample) {
        byte[] tile = new byte[TILE_CELLS];
        int seaLevel = inputs.seaLevel();
        for (int lz = 0; lz < TILE_SIZE; lz++) {
            int wz = (tileCellZ0 + lz) * stepBlocks + halfStep;
            int wzDiag = wz + halfStep;
            int row = lz * TILE_SIZE;
            for (int lx = 0; lx < TILE_SIZE; lx++) {
                int wx = (tileCellX0 + lx) * stepBlocks + halfStep;
                byte cell = classifyUnloadedPoint(inputs, ctx, wx, wz, seaLevel, sampleQuartY);
                if (cell == SeaChartSyncPayload.CELL_LAND && needRiverSubsample) {
                    int wxDiag = wx + halfStep;
                    if (classifyUnloadedPoint(inputs, ctx, wxDiag, wzDiag, seaLevel, sampleQuartY)
                            == SeaChartSyncPayload.CELL_RIVER) {
                        cell = SeaChartSyncPayload.CELL_RIVER;
                    }
                }
                tile[row + lx] = cell;
            }
        }
        return tile;
    }

    // 远处未加载区块零加载真实水陆判别：
    // 1) 深海意志世界无洞穴与河流，2 次密度求值即得精确陆地/浅海/深渊海沟（省去 4 层洞穴顶盖与群系采样）；
    // 2) 主世界及兼容维度优先以 initialDensityWithoutJaggedness 剪枝明显内陆与深海盆地，海岸/浅滩/洞穴边界仍回退精确 finalDensity。
    private static byte classifyUnloadedPoint(ScanInputs inputs, MutablePointContext ctx,
                                              int wx, int wz, int seaLevel, int sampleQuartY) {
        DensityFunction density = inputs.finalDensity();
        if (density != null) {
            if (inputs.abyssalDim()) {
                if (density.compute(ctx.set(wx, seaLevel - 1, wz)) > 0.0) {
                    return SeaChartSyncPayload.CELL_LAND;
                }
                if (density.compute(ctx.set(wx, seaLevel - inputs.deepOceanMinDepth(), wz)) <= 0.0) {
                    return SeaChartSyncPayload.CELL_DEEP_OCEAN;
                }
                return SeaChartSyncPayload.CELL_OCEAN;
            }
            DensityFunction initial = inputs.fastInitialDensity();
            if (initial != null) {
                double initSurface = initial.compute(ctx.set(wx, seaLevel - 1, wz));
                if (initSurface > 0.45) {
                    return SeaChartSyncPayload.CELL_LAND;
                }
                if (initSurface < -0.30
                        && initial.compute(ctx.set(wx, seaLevel - inputs.deepOceanMinDepth(), wz)) < -0.22) {
                    return SeaChartSyncPayload.CELL_DEEP_OCEAN;
                }
                if (density.compute(ctx.set(wx, seaLevel - 1, wz)) > 0.0) {
                    return SeaChartSyncPayload.CELL_LAND;
                }
                if (density.compute(ctx.set(wx, seaLevel + 1, wz)) > 0.0
                        || density.compute(ctx.set(wx, seaLevel + 10, wz)) > 0.0) {
                    return SeaChartSyncPayload.CELL_LAND;
                }
                if (initSurface > -0.10
                        && (density.compute(ctx.set(wx, seaLevel + 28, wz)) > 0.0
                        || density.compute(ctx.set(wx, seaLevel + 56, wz)) > 0.0)) {
                    return SeaChartSyncPayload.CELL_LAND;
                }
                if (density.compute(ctx.set(wx, seaLevel - inputs.deepOceanMinDepth(), wz)) <= 0.0) {
                    return SeaChartSyncPayload.CELL_DEEP_OCEAN;
                }
                Holder<Biome> biome = inputs.biomeSource().getNoiseBiome(
                        QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz), inputs.randomState().sampler());
                return biome.is(BiomeTags.IS_RIVER) ? SeaChartSyncPayload.CELL_RIVER : SeaChartSyncPayload.CELL_OCEAN;
            }
            if (density.compute(ctx.set(wx, seaLevel - 1, wz)) > 0.0) {
                return SeaChartSyncPayload.CELL_LAND;
            }
            if (density.compute(ctx.set(wx, seaLevel + 1, wz)) > 0.0
                    || density.compute(ctx.set(wx, seaLevel + 10, wz)) > 0.0
                    || density.compute(ctx.set(wx, seaLevel + 28, wz)) > 0.0
                    || density.compute(ctx.set(wx, seaLevel + 56, wz)) > 0.0) {
                return SeaChartSyncPayload.CELL_LAND;
            }
            if (density.compute(ctx.set(wx, seaLevel - inputs.deepOceanMinDepth(), wz)) <= 0.0) {
                return SeaChartSyncPayload.CELL_DEEP_OCEAN;
            }
            Holder<Biome> biome = inputs.biomeSource().getNoiseBiome(
                    QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz), inputs.randomState().sampler());
            return biome.is(BiomeTags.IS_RIVER) ? SeaChartSyncPayload.CELL_RIVER : SeaChartSyncPayload.CELL_OCEAN;
        }

        // 非 NoiseBasedChunkGenerator 回退（超平坦或自定义非噪声生成器）：依据真实水面高度与海底高度判别。
        int oceanFloor = inputs.generator().getFirstOccupiedHeight(
                wx, wz, Heightmap.Types.OCEAN_FLOOR_WG, inputs.heightAccessor(), inputs.randomState());
        int surface = inputs.generator().getFirstOccupiedHeight(
                wx, wz, Heightmap.Types.WORLD_SURFACE_WG, inputs.heightAccessor(), inputs.randomState());
        if (surface > seaLevel + 1 || surface < seaLevel - 1 || oceanFloor >= seaLevel) {
            return SeaChartSyncPayload.CELL_LAND;
        }
        if (oceanFloor <= seaLevel - inputs.deepOceanMinDepth()) {
            return SeaChartSyncPayload.CELL_DEEP_OCEAN;
        }
        Holder<Biome> biome = inputs.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz), inputs.randomState().sampler());
        return biome.is(BiomeTags.IS_RIVER) ? SeaChartSyncPayload.CELL_RIVER : SeaChartSyncPayload.CELL_OCEAN;
    }

    private static boolean fastIsOpenWaterPoint(ScanInputs inputs, MutablePointContext ctx,
                                                int wx, int wz, int minDepth) {
        int seaLevel = inputs.seaLevel();
        DensityFunction density = inputs.finalDensity();
        if (density != null) {
            // 水下 minDepth 格为水（density <= 0）且水面以上无悬崖岩体遮挡（density <= 0）
            return density.compute(ctx.set(wx, seaLevel - minDepth, wz)) <= 0.0
                    && density.compute(ctx.set(wx, seaLevel + 1, wz)) <= 0.0;
        }
        int oceanFloor = inputs.generator().getFirstOccupiedHeight(
                wx, wz, Heightmap.Types.OCEAN_FLOOR_WG, inputs.heightAccessor(), inputs.randomState());
        int surface = inputs.generator().getFirstOccupiedHeight(
                wx, wz, Heightmap.Types.WORLD_SURFACE_WG, inputs.heightAccessor(), inputs.randomState());
        return oceanFloor <= seaLevel - minDepth && surface <= seaLevel + 1;
    }

    private static boolean fastCheckOpenWater5Point(ScanInputs inputs, MutablePointContext ctx,
                                                    int minX, int minZ, int sizeX, int sizeZ, int minDepth) {
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        return fastIsOpenWaterPoint(inputs, ctx, midX, midZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, minX, minZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, maxX, minZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, minX, maxZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, maxX, maxZ, minDepth);
    }

    private static boolean fastCheckOpenWater9Point(ScanInputs inputs, MutablePointContext ctx,
                                                    int minX, int minZ, int sizeX, int sizeZ, int minDepth) {
        int maxX = minX + Math.max(0, sizeX - 1);
        int maxZ = minZ + Math.max(0, sizeZ - 1);
        int midX = minX + sizeX / 2;
        int midZ = minZ + sizeZ / 2;
        return fastIsOpenWaterPoint(inputs, ctx, midX, midZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, minX, minZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, maxX, minZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, minX, maxZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, maxX, maxZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, midX, minZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, midX, maxZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, minX, midZ, minDepth)
                && fastIsOpenWaterPoint(inputs, ctx, maxX, midZ, minDepth);
    }

    private static final Direction[] CARDINALS = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};

    // 沿海前哨站快速海陆过渡粗筛（单点 finalDensity 仅需 ~16 次评估，淘汰绝大多数纯海/纯陆候选，彻底消除 144 次整柱扫描卡顿）。
    private static boolean fastHasCoastalTransition(ScanInputs inputs, MutablePointContext ctx, int wx, int wz) {
        DensityFunction density = inputs.finalDensity();
        if (density == null) {
            return true;
        }
        int seaLevel = inputs.seaLevel();
        for (Direction seaward : CARDINALS) {
            int dx = seaward.getStepX();
            int dz = seaward.getStepZ();
            // 向海 20 格有 >=2 格水深，向陆 16 格有非悬崖陆地（seaLevel 实心且 seaLevel+11 非实心）
            boolean seaSide = density.compute(ctx.set(wx + dx * 20, seaLevel - 2, wz + dz * 20)) <= 0.0
                    && density.compute(ctx.set(wx + dx * 20, seaLevel + 1, wz + dz * 20)) <= 0.0;
            if (!seaSide) continue;
            boolean landSide = density.compute(ctx.set(wx - dx * 16, seaLevel, wz - dz * 16)) > 0.0
                    && density.compute(ctx.set(wx - dx * 16, seaLevel + 11, wz - dz * 16)) <= 0.0;
            if (landSide) return true;
        }
        return false;
    }

    // 纯数学地形格后处理（公开供单元测试直接验证）：
    // 1) 河道单格断口与对角连接桥接；2) 内陆不连海小水坑填平；3) 水域 <=3 格极小礁石滤除；4) 海洋内孤立河点归一化。
    public static void cleanTerrainGrid(byte[] cells, int n) {
        if (cells == null || cells.length < n * n || n < 3) return;

        // 1a. 愈合单格直线夹断的河道断口（仅当至少一侧是河流且对侧是河流或海洋时桥接，不拓宽河道）。
        byte[] snapshot = cells.clone();
        for (int z = 1; z < n - 1; z++) {
            int row = z * n;
            for (int x = 1; x < n - 1; x++) {
                int idx = row + x;
                if (snapshot[idx] != SeaChartSyncPayload.CELL_LAND) continue;
                byte north = snapshot[idx - n];
                byte south = snapshot[idx + n];
                byte west = snapshot[idx - 1];
                byte east = snapshot[idx + 1];
                boolean nsBridge = (north == SeaChartSyncPayload.CELL_RIVER && south != SeaChartSyncPayload.CELL_LAND)
                        || (south == SeaChartSyncPayload.CELL_RIVER && north != SeaChartSyncPayload.CELL_LAND);
                boolean ewBridge = (west == SeaChartSyncPayload.CELL_RIVER && east != SeaChartSyncPayload.CELL_LAND)
                        || (east == SeaChartSyncPayload.CELL_RIVER && west != SeaChartSyncPayload.CELL_LAND);
                if (nsBridge || ewBridge) {
                    cells[idx] = SeaChartSyncPayload.CELL_RIVER;
                }
            }
        }

        // 1b. 将仅对角接触的河流像素补齐为 4 连通，避免斜向河流呈现断续锯齿。
        snapshot = cells.clone();
        for (int z = 0; z < n - 1; z++) {
            int row = z * n;
            int nextRow = row + n;
            for (int x = 0; x < n - 1; x++) {
                byte tl = snapshot[row + x];
                byte tr = snapshot[row + x + 1];
                byte bl = snapshot[nextRow + x];
                byte br = snapshot[nextRow + x + 1];
                if (tl == SeaChartSyncPayload.CELL_RIVER && br == SeaChartSyncPayload.CELL_RIVER
                        && tr == SeaChartSyncPayload.CELL_LAND && bl == SeaChartSyncPayload.CELL_LAND) {
                    cells[row + x + 1] = SeaChartSyncPayload.CELL_RIVER;
                } else if (tr == SeaChartSyncPayload.CELL_RIVER && bl == SeaChartSyncPayload.CELL_RIVER
                        && tl == SeaChartSyncPayload.CELL_LAND && br == SeaChartSyncPayload.CELL_LAND) {
                    cells[row + x] = SeaChartSyncPayload.CELL_RIVER;
                }
            }
        }

        // 2. 剔除内陆不触边、面积 < MIN_INLAND_WATER_CELLS 的孤立小水坑与碎河段（4 连通 BFS）。
        boolean[] visited = new boolean[n * n];
        int[] queue = new int[n * n];
        int[] component = new int[n * n];
        for (int start = 0; start < n * n; start++) {
            if (visited[start] || cells[start] == SeaChartSyncPayload.CELL_LAND) continue;
            int qHead = 0, qTail = 0, compLen = 0;
            boolean touchesBorder = false;
            visited[start] = true;
            queue[qTail++] = start;
            while (qHead < qTail) {
                int cur = queue[qHead++];
                component[compLen++] = cur;
                int cx = cur % n;
                int cz = cur / n;
                if (cx == 0 || cx == n - 1 || cz == 0 || cz == n - 1) {
                    touchesBorder = true;
                }
                if (cx > 0) {
                    int nb = cur - 1;
                    if (!visited[nb] && cells[nb] != SeaChartSyncPayload.CELL_LAND) { visited[nb] = true; queue[qTail++] = nb; }
                }
                if (cx < n - 1) {
                    int nb = cur + 1;
                    if (!visited[nb] && cells[nb] != SeaChartSyncPayload.CELL_LAND) { visited[nb] = true; queue[qTail++] = nb; }
                }
                if (cz > 0) {
                    int nb = cur - n;
                    if (!visited[nb] && cells[nb] != SeaChartSyncPayload.CELL_LAND) { visited[nb] = true; queue[qTail++] = nb; }
                }
                if (cz < n - 1) {
                    int nb = cur + n;
                    if (!visited[nb] && cells[nb] != SeaChartSyncPayload.CELL_LAND) { visited[nb] = true; queue[qTail++] = nb; }
                }
            }
            if (!touchesBorder && compLen < MIN_INLAND_WATER_CELLS) {
                for (int i = 0; i < compLen; i++) {
                    cells[component[i]] = SeaChartSyncPayload.CELL_LAND;
                }
            }
        }

        // 3. 滤除水域中不触边、面积 <= MAX_FILTERED_ISLET_CELLS 的极小孤岛/礁石，还原周围海域类型。
        java.util.Arrays.fill(visited, false);
        for (int start = 0; start < n * n; start++) {
            if (visited[start] || cells[start] != SeaChartSyncPayload.CELL_LAND) continue;
            int qHead = 0, qTail = 0, compLen = 0;
            boolean touchesBorder = false;
            int oceanVotes = 0;
            int deepVotes = 0;
            int riverVotes = 0;
            visited[start] = true;
            queue[qTail++] = start;
            while (qHead < qTail) {
                int cur = queue[qHead++];
                component[compLen++] = cur;
                int cx = cur % n;
                int cz = cur / n;
                if (cx == 0 || cx == n - 1 || cz == 0 || cz == n - 1) {
                    touchesBorder = true;
                }
                if (cx > 0) {
                    int nb = cur - 1;
                    byte nc = cells[nb];
                    if (nc == SeaChartSyncPayload.CELL_LAND) { if (!visited[nb]) { visited[nb] = true; queue[qTail++] = nb; } }
                    else if (nc == SeaChartSyncPayload.CELL_DEEP_OCEAN) deepVotes++;
                    else if (nc == SeaChartSyncPayload.CELL_RIVER) riverVotes++;
                    else oceanVotes++;
                }
                if (cx < n - 1) {
                    int nb = cur + 1;
                    byte nc = cells[nb];
                    if (nc == SeaChartSyncPayload.CELL_LAND) { if (!visited[nb]) { visited[nb] = true; queue[qTail++] = nb; } }
                    else if (nc == SeaChartSyncPayload.CELL_DEEP_OCEAN) deepVotes++;
                    else if (nc == SeaChartSyncPayload.CELL_RIVER) riverVotes++;
                    else oceanVotes++;
                }
                if (cz > 0) {
                    int nb = cur - n;
                    byte nc = cells[nb];
                    if (nc == SeaChartSyncPayload.CELL_LAND) { if (!visited[nb]) { visited[nb] = true; queue[qTail++] = nb; } }
                    else if (nc == SeaChartSyncPayload.CELL_DEEP_OCEAN) deepVotes++;
                    else if (nc == SeaChartSyncPayload.CELL_RIVER) riverVotes++;
                    else oceanVotes++;
                }
                if (cz < n - 1) {
                    int nb = cur + n;
                    byte nc = cells[nb];
                    if (nc == SeaChartSyncPayload.CELL_LAND) { if (!visited[nb]) { visited[nb] = true; queue[qTail++] = nb; } }
                    else if (nc == SeaChartSyncPayload.CELL_DEEP_OCEAN) deepVotes++;
                    else if (nc == SeaChartSyncPayload.CELL_RIVER) riverVotes++;
                    else oceanVotes++;
                }
            }
            if (!touchesBorder && compLen <= MAX_FILTERED_ISLET_CELLS) {
                byte fill = deepVotes > oceanVotes && deepVotes >= riverVotes
                        ? SeaChartSyncPayload.CELL_DEEP_OCEAN
                        : (riverVotes > oceanVotes + deepVotes ? SeaChartSyncPayload.CELL_RIVER : SeaChartSyncPayload.CELL_OCEAN);
                for (int i = 0; i < compLen; i++) {
                    cells[component[i]] = fill;
                }
            }
        }

        // 4. 清理被纯海洋四面包围的孤立单格河流噪点。
        for (int z = 1; z < n - 1; z++) {
            int row = z * n;
            for (int x = 1; x < n - 1; x++) {
                int idx = row + x;
                if (cells[idx] != SeaChartSyncPayload.CELL_RIVER) continue;
                if (isOcean(cells[idx - 1]) && isOcean(cells[idx + 1])
                        && isOcean(cells[idx - n]) && isOcean(cells[idx + n])) {
                    cells[idx] = SeaChartSyncPayload.CELL_OCEAN;
                }
            }
        }
    }

    private static boolean isOcean(byte cell) {
        return cell == SeaChartSyncPayload.CELL_OCEAN || cell == SeaChartSyncPayload.CELL_DEEP_OCEAN;
    }

    private record Candidate(int worldX, int worldZ, long distSqr) {}

    private static List<SeaChartSyncPayload.MarkerEntry> findNearestInSets(
            ScanInputs inputs, MutablePointContext ctx,
            List<ResourceLocation> setIds, byte kind, int limit, int maxCellRadius) {
        int sampleQuartY = QuartPos.fromBlock(inputs.seaLevel());
        List<Candidate> found = new ArrayList<>();
        List<Candidate> preLoaded = inputs.preCapturedLoadedStructures().get(kind);
        if (preLoaded != null && !preLoaded.isEmpty()) {
            found.addAll(preLoaded);
        }
        long deadlineNanos = System.nanoTime() + MAX_SET_SCAN_NANOS;

        for (ResourceLocation setId : setIds) {
            StructureSet set = inputs.setRegistry().get(setId);
            if (set == null || set.structures().isEmpty()) continue;
            if (!(set.placement() instanceof RandomSpreadStructurePlacement spread)) continue;
            // 密度倍率设为 0.0 时跳过未加载区域的预测扫描（保留上面已收集的已加载老站真点）。
            if (spread instanceof ConfigurableSpreadPlacement configurable && !configurable.isDensityEnabled()) {
                continue;
            }

            int spacing = Math.max(1, spread.spacing());
            int centerChunkX = inputs.centerX() >> 4;
            int centerChunkZ = inputs.centerZ() >> 4;
            int originCellX = Math.floorDiv(centerChunkX, spacing);
            int originCellZ = Math.floorDiv(centerChunkZ, spacing);

            int ringCap = Math.min(maxCellRadius, Math.max(4, 160 / spacing + 3));
            for (int r = 0; r <= ringCap; r++) {
                if (r > 2 && System.nanoTime() > deadlineNanos) {
                    break;
                }
                List<Candidate> deduped = deduplicateTop(found, limit);
                if (deduped.size() >= limit) {
                    long minRingBlocks = Math.max(0L, (long) (r - 1) * spacing * 16L);
                    if (minRingBlocks * minRingBlocks > deduped.get(limit - 1).distSqr()) {
                        break;
                    }
                }
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (r > 0 && Math.abs(dx) != r && Math.abs(dz) != r) continue;
                        int cx = originCellX + dx;
                        int cz = originCellZ + dz;
                        ChunkPos cp = spread.getPotentialStructureChunk(inputs.seed(), cx * spacing, cz * spacing);
                        // 已加载区块由主线程直接扫描真实 StructureStart，绝不在已加载无结构区块上画幽灵预测点。
                        if (inputs.loadedChunkKeys().contains(ChunkPos.asLong(cp.x, cp.z))) continue;
                        if (!spread.isStructureChunk(inputs.structureState(), cp.x, cp.z)) continue;
                        int wx = cp.getMiddleBlockX();
                        int wz = cp.getMiddleBlockZ();
                        Holder<Biome> biome = inputs.biomeSource().getNoiseBiome(
                                QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz), inputs.randomState().sampler());
                        if (!matchesAnyStructureBiome(set, biome)) continue;
                        if (!passesStructureTerrainPrecheck(inputs, ctx, setId, cp, wx, wz)) continue;
                        found.add(new Candidate(wx, wz, distSqr(wx, wz, inputs.centerX(), inputs.centerZ())));
                    }
                }
            }
        }

        if (found.isEmpty()) return List.of();
        List<Candidate> top = deduplicateTop(found, limit);
        List<SeaChartSyncPayload.MarkerEntry> out = new ArrayList<>(top.size());
        for (Candidate c : top) {
            byte emittedKind = kind;
            if (kind == SeaChartSyncPayload.KIND_DECISIVE_MAIN_ISLAND) {
                long clusterKey = com.lex0v0.piranport.domain.decisive.DecisiveClusterMath.packClusterKey(
                        c.worldX() >> 4, c.worldZ() >> 4);
                emittedKind = com.lex0v0.piranport.domain.decisive.DecisiveBossVariant
                        .forCluster(inputs.seed(), clusterKey)
                        .chartKind();
            }
            out.add(new SeaChartSyncPayload.MarkerEntry(emittedKind, c.worldX(), c.worldZ()));
        }
        return out;
    }

    private static List<Candidate> deduplicateTop(List<Candidate> found, int limit) {
        if (found.isEmpty()) return List.of();
        found.sort(Comparator.comparingLong(Candidate::distSqr));
        List<Candidate> out = new ArrayList<>(Math.min(limit, found.size()));
        for (Candidate c : found) {
            boolean dup = false;
            for (Candidate existing : out) {
                if (distSqr(existing.worldX(), existing.worldZ(), c.worldX(), c.worldZ()) < 32L * 32L) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                out.add(c);
                if (out.size() >= limit) break;
            }
        }
        return out;
    }

    // 使用单点 finalDensity 48x 加速水深/海岸预检，避免每候选点执行数十次 384 格整柱高度扫描。
    private static boolean passesStructureTerrainPrecheck(ScanInputs inputs, MutablePointContext ctx,
                                                          ResourceLocation setId, ChunkPos cp, int wx, int wz) {
        if (SET_PORTAL_RUIN.equals(setId)) {
            return fastCheckOpenWater5Point(inputs, ctx, wx - 7, wz - 9, 15, 19, 3)
                    || fastCheckOpenWater5Point(inputs, ctx, wx - 7, wz - 7, 15, 15, 12);
        }
        if (SET_SUPPLY_STATION.equals(setId)) {
            return fastCheckOpenWater5Point(inputs, ctx, wx - 9, wz - 9, 19, 19, 3);
        }
        if (SET_OUTPOST.equals(setId)) {
            if (MarineStructureHelper.isNearStructureSet(inputs.setRegistry(), inputs.seed(), cp, SET_PORTAL_RUIN, 2)) {
                return false;
            }
            return fastCheckOpenWater9Point(inputs, ctx, wx - 18, wz - 18, 36, 36, 3);
        }
        if (SET_COASTAL_OUTPOST.equals(setId)) {
            if (MarineStructureHelper.isNearStructureSet(inputs.setRegistry(), inputs.seed(), cp, SET_SUPPLY_STATION, 2)
                    || MarineStructureHelper.isNearStructureSet(inputs.setRegistry(), inputs.seed(), cp, SET_PORTAL_RUIN, 2)) {
                return false;
            }
            // 先以单点密度快速淘汰非海岸候选，仅对通过粗筛的极少数点再精确校验沿海锚点。
            if (!fastHasCoastalTransition(inputs, ctx, wx, wz)) {
                return false;
            }
            return MarineStructureHelper.findCoastalPlacement(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx, wz, 28, 34).isPresent()
                    || MarineStructureHelper.findCoastalPlacement(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx, wz, 34, 20).isPresent();
        }
        if (SET_ABYSSAL_BASE.equals(setId)) {
            return fastCheckOpenWater9Point(inputs, ctx, wx - 24, wz - 24, 48, 48, 10);
        }
        if (SET_OVERWORLD_CAMPAIGN.equals(setId) || SET_ABYSSAL_CAMPAIGN.equals(setId)) {
            return fastCheckOpenWater5Point(inputs, ctx, wx - 7, wz - 7, 15, 15, 5);
        }
        if (SET_DECISIVE_MAIN_ISLAND.equals(setId)) {
            return fastCheckOpenWater5Point(inputs, ctx, wx - 28, wz - 28, 56, 56, 8);
        }
        return true;
    }

    private static boolean matchesAnyStructureBiome(StructureSet set, Holder<Biome> biome) {
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            Structure structure = entry.structure().value();
            if (structure.biomes().contains(biome)) {
                return true;
            }
        }
        return false;
    }

    private static long distSqr(int x0, int z0, int x1, int z1) {
        long dx = (long) x0 - x1;
        long dz = (long) z0 - z1;
        return dx * dx + dz * dz;
    }

    // 仅供测试断言每玩家单槽合并状态，不暴露可变内部对象。
    public static int activeGlobalInFlightForTest() {
        return GLOBAL_IN_FLIGHT.get();
    }
}
