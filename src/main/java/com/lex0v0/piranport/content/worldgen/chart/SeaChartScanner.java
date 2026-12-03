package com.lex0v0.piranport.content.worldgen.chart;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.SeaChartLocatorItem;
import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import com.lex0v0.piranport.content.worldgen.structure.MarineStructureHelper;
import com.lex0v0.piranport.network.SeaChartNetworking;
import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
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

// 0.3.3 / 0.3.4 零区块加载海图雷达扫描器：
// 主线程采集不可变输入快照后异步执行 64x64 2D 群系掩码与结构放置预测（复用原版 frequency/exclusionZone 与本模组地形预检），
// 每玩家严格单在途槽 + 请求代次防乱序 + 世界生命周期作废与全局并发预算。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class SeaChartScanner {
    private static final int REFRESH_INTERVAL_TICKS = 100;
    private static final double MOVE_REFRESH_THRESHOLD_SQR = 16.0 * 16.0;
    private static final int MAX_GLOBAL_IN_FLIGHT = 4;

    private static final ResourceLocation SET_PORTAL_RUIN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_portal_ruin");
    private static final ResourceLocation SET_SUPPLY_STATION = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_supply_station");
    private static final ResourceLocation SET_OUTPOST = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_outpost");
    private static final ResourceLocation SET_COASTAL_OUTPOST = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_coastal_outpost");
    private static final ResourceLocation SET_ABYSSAL_BASE = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_base");
    private static final ResourceLocation SET_SHIPWRECKS = ResourceLocation.withDefaultNamespace("shipwrecks");
    private static final ResourceLocation SET_BURIED_TREASURE = ResourceLocation.withDefaultNamespace("buried_treasures");
    private static final ResourceLocation SET_OCEAN_MONUMENTS = ResourceLocation.withDefaultNamespace("ocean_monuments");

    private record LastSyncKey(String dimId, int x, int z, int scaleBlocks, long gameTime) {}

    private record PendingRequest(int scaleBlocks) {}

    private static final class PlayerScanSlot {
        final AtomicLong seq = new AtomicLong(0L);
        boolean inFlight;
        @Nullable PendingRequest pending;
    }

    private record ScanInputs(
            String dimId,
            ChunkGenerator generator,
            ChunkGeneratorStructureState structureState,
            RandomState randomState,
            BiomeSource biomeSource,
            LevelHeightAccessor heightAccessor,
            Registry<StructureSet> setRegistry,
            int seaLevel,
            long seed,
            int centerX,
            int centerZ,
            int scaleBlocks
    ) {}

    private static volatile long serverGeneration = 1L;
    private static final AtomicInteger GLOBAL_IN_FLIGHT = new AtomicInteger(0);
    private static final Map<UUID, LastSyncKey> PLAYER_LAST_SYNC = new ConcurrentHashMap<>();
    private static final Map<UUID, PlayerScanSlot> PLAYER_SLOTS = new ConcurrentHashMap<>();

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
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.tickCount % 10 != 0) return;
        ItemStack chart = findHeldChart(player);
        if (chart.isEmpty()) return;

        SeaChartSettings settings = SeaChartLocatorItem.getSettings(chart);
        ServerLevel level = player.serverLevel();
        String dimId = level.dimension().location().toString();
        int px = Mth.floor(player.getX());
        int pz = Mth.floor(player.getZ());
        long now = level.getGameTime();

        LastSyncKey prev = PLAYER_LAST_SYNC.get(player.getUUID());
        boolean needRefresh = prev == null
                || !prev.dimId().equals(dimId)
                || prev.scaleBlocks() != settings.scaleBlocks()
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
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID uuid = event.getEntity().getUUID();
        PLAYER_LAST_SYNC.remove(uuid);
        PlayerScanSlot slot = PLAYER_SLOTS.get(uuid);
        if (slot != null) {
            slot.seq.incrementAndGet();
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
                // 全局繁忙时保留未同步状态，下一采样刻自动重试。
                PLAYER_LAST_SYNC.remove(uuid);
            }
            return;
        }

        slot.inFlight = true;
        slot.pending = null;
        ServerLevel level = player.serverLevel();
        String dimId = level.dimension().location().toString();
        int px = Mth.floor(player.getX());
        int pz = Mth.floor(player.getZ());
        long gen = serverGeneration;
        ScanInputs inputs = captureInputs(level, px, pz, normalizedScale);

        CompletableFuture.supplyAsync(() -> scanFromInputs(inputs), Util.backgroundExecutor())
                .whenComplete((snapshot, err) -> {
                    var server = level.getServer();
                    if (server != null) {
                        server.execute(() -> finishAsyncScan(player, uuid, slot, dimId, px, pz, normalizedScale, gen, reqSeq, snapshot));
                    } else {
                        GLOBAL_IN_FLIGHT.updateAndGet(v -> Math.max(0, v - 1));
                    }
                });
    }

    private static void finishAsyncScan(ServerPlayer player, UUID uuid, PlayerScanSlot slot,
                                        String dimId, int px, int pz, int normalizedScale,
                                        long gen, long reqSeq, @Nullable SeaChartSyncPayload snapshot) {
        GLOBAL_IN_FLIGHT.updateAndGet(v -> Math.max(0, v - 1));
        if (gen != serverGeneration) {
            return;
        }
        slot.inFlight = false;
        PendingRequest next = slot.pending;
        slot.pending = null;

        boolean stillSameSession = PLAYER_SLOTS.get(uuid) == slot && !player.hasDisconnected();
        if (stillSameSession && snapshot != null
                && slot.seq.get() == reqSeq
                && player.serverLevel().dimension().location().toString().equals(dimId)
                && !findHeldChart(player).isEmpty()) {
            PLAYER_LAST_SYNC.put(uuid, new LastSyncKey(dimId, px, pz, normalizedScale, player.serverLevel().getGameTime()));
            SeaChartNetworking.sendSnapshot(player, snapshot);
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

    private static ScanInputs captureInputs(ServerLevel level, int centerX, int centerZ, int normalizedScale) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        ChunkGeneratorStructureState structureState = level.getChunkSource().getGeneratorState();
        RandomState randomState = level.getChunkSource().randomState();
        BiomeSource biomeSource = generator.getBiomeSource();
        Registry<StructureSet> setRegistry = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        return new ScanInputs(
                level.dimension().location().toString(),
                generator,
                structureState,
                randomState,
                biomeSource,
                level,
                setRegistry,
                generator.getSeaLevel(),
                level.getSeed(),
                centerX,
                centerZ,
                normalizedScale
        );
    }

    private static SeaChartSyncPayload scanFromInputs(ScanInputs inputs) {
        byte[] landMask = sampleLandWaterMask(inputs);

        List<SeaChartSyncPayload.MarkerEntry> markers = new ArrayList<>();
        // 1. 本模组 4 类遗迹：每类各取最近 2 个（前哨站海陆两套结构集合并取最近 2 个）。
        markers.addAll(findNearestInSets(inputs, List.of(SET_PORTAL_RUIN), SeaChartSyncPayload.KIND_PORTAL_RUIN, 2, 16));
        markers.addAll(findNearestInSets(inputs, List.of(SET_SUPPLY_STATION), SeaChartSyncPayload.KIND_SUPPLY_STATION, 2, 16));
        markers.addAll(findNearestInSets(inputs, List.of(SET_OUTPOST, SET_COASTAL_OUTPOST), SeaChartSyncPayload.KIND_OUTPOST, 2, 16));
        markers.addAll(findNearestInSets(inputs, List.of(SET_ABYSSAL_BASE), SeaChartSyncPayload.KIND_ABYSSAL_BASE, 2, 14));

        // 2. 原版 3 类海上遗迹：各取最近 2 个（埋藏宝藏 frequency=0.01，放宽格点半径至 24）。
        markers.addAll(findNearestInSets(inputs, List.of(SET_SHIPWRECKS), SeaChartSyncPayload.KIND_SHIPWRECK, 2, 12));
        markers.addAll(findNearestInSets(inputs, List.of(SET_BURIED_TREASURE), SeaChartSyncPayload.KIND_BURIED_TREASURE, 2, 24));
        markers.addAll(findNearestInSets(inputs, List.of(SET_OCEAN_MONUMENTS), SeaChartSyncPayload.KIND_OCEAN_MONUMENT, 2, 10));

        return new SeaChartSyncPayload(
                inputs.dimId(),
                inputs.centerX(), inputs.centerZ(), inputs.scaleBlocks(), landMask, List.copyOf(markers));
    }

    private static byte[] sampleLandWaterMask(ScanInputs inputs) {
        int n = SeaChartSyncPayload.GRID_SIZE;
        byte[] mask = new byte[SeaChartSyncPayload.BITMASK_BYTES];
        int sampleQuartY = QuartPos.fromBlock(inputs.seaLevel());
        double step = (inputs.scaleBlocks() * 2.0) / n;
        double startX = inputs.centerX() - inputs.scaleBlocks() + step * 0.5;
        double startZ = inputs.centerZ() - inputs.scaleBlocks() + step * 0.5;

        for (int gz = 0; gz < n; gz++) {
            int wz = Mth.floor(startZ + gz * step);
            int qz = QuartPos.fromBlock(wz);
            for (int gx = 0; gx < n; gx++) {
                int wx = Mth.floor(startX + gx * step);
                Holder<Biome> biome = inputs.biomeSource().getNoiseBiome(
                        QuartPos.fromBlock(wx), sampleQuartY, qz, inputs.randomState().sampler());
                if (!biome.is(BiomeTags.IS_OCEAN)
                        && !biome.is(BiomeTags.IS_DEEP_OCEAN)
                        && !biome.is(BiomeTags.IS_RIVER)) {
                    int bit = gz * n + gx;
                    mask[bit >> 3] |= (byte) (1 << (bit & 7));
                }
            }
        }
        return mask;
    }

    private record Candidate(int worldX, int worldZ, long distSqr) {}

    private static List<SeaChartSyncPayload.MarkerEntry> findNearestInSets(
            ScanInputs inputs, List<ResourceLocation> setIds, byte kind, int limit, int maxCellRadius) {
        int sampleQuartY = QuartPos.fromBlock(inputs.seaLevel());
        List<Candidate> found = new ArrayList<>();

        for (ResourceLocation setId : setIds) {
            StructureSet set = inputs.setRegistry().get(setId);
            if (set == null || set.structures().isEmpty()) continue;
            if (!(set.placement() instanceof RandomSpreadStructurePlacement spread)) continue;

            int spacing = Math.max(1, spread.spacing());
            int centerChunkX = inputs.centerX() >> 4;
            int centerChunkZ = inputs.centerZ() >> 4;
            int originCellX = Math.floorDiv(centerChunkX, spacing);
            int originCellZ = Math.floorDiv(centerChunkZ, spacing);

            int ringCap = Math.min(maxCellRadius, Math.max(4, 180 / spacing + 4));
            for (int r = 0; r <= ringCap; r++) {
                // 仅在去重后的有效候选达到 limit 且当前圈理论最小距离大于第 limit 个时才提前收手。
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
                        // 复用原版 frequency（如埋藏宝藏 0.01）与 exclusion_zone 排斥判定。
                        if (!spread.isStructureChunk(inputs.structureState(), cp.x, cp.z)) continue;
                        int wx = cp.getMiddleBlockX();
                        int wz = cp.getMiddleBlockZ();
                        Holder<Biome> biome = inputs.biomeSource().getNoiseBiome(
                                QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz), inputs.randomState().sampler());
                        if (!matchesAnyStructureBiome(set, biome)) continue;
                        if (!passesStructureTerrainPrecheck(inputs, setId, cp, wx, wz)) continue;
                        found.add(new Candidate(wx, wz, distSqr(wx, wz, inputs.centerX(), inputs.centerZ())));
                    }
                }
            }
        }

        if (found.isEmpty()) return List.of();
        List<Candidate> top = deduplicateTop(found, limit);
        List<SeaChartSyncPayload.MarkerEntry> out = new ArrayList<>(top.size());
        for (Candidate c : top) {
            out.add(new SeaChartSyncPayload.MarkerEntry(kind, c.worldX(), c.worldZ()));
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

    private static boolean passesStructureTerrainPrecheck(ScanInputs inputs, ResourceLocation setId,
                                                          ChunkPos cp, int wx, int wz) {
        if (SET_PORTAL_RUIN.equals(setId)) {
            return MarineStructureHelper.checkOpenSurfaceWater(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx - 7, wz - 9, 15, 19, 3)
                    || MarineStructureHelper.findSubmergedSeabedY(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx - 7, wz - 7, 15, 15, 12, 3).isPresent();
        }
        if (SET_SUPPLY_STATION.equals(setId)) {
            return MarineStructureHelper.checkOpenSurfaceWater(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx - 9, wz - 9, 19, 19, 3);
        }
        if (SET_OUTPOST.equals(setId)) {
            if (MarineStructureHelper.isNearStructureSet(inputs.setRegistry(), inputs.seed(), cp, SET_PORTAL_RUIN, 2)) {
                return false;
            }
            return MarineStructureHelper.checkOpenSurfaceWater9Point(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx - 18, wz - 18, 36, 36, 3);
        }
        if (SET_COASTAL_OUTPOST.equals(setId)) {
            if (MarineStructureHelper.isNearStructureSet(inputs.setRegistry(), inputs.seed(), cp, SET_SUPPLY_STATION, 2)
                    || MarineStructureHelper.isNearStructureSet(inputs.setRegistry(), inputs.seed(), cp, SET_PORTAL_RUIN, 2)) {
                return false;
            }
            return MarineStructureHelper.findCoastalPlacement(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx, wz, 28, 34).isPresent()
                    || MarineStructureHelper.findCoastalPlacement(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx, wz, 34, 20).isPresent();
        }
        if (SET_ABYSSAL_BASE.equals(setId)) {
            return MarineStructureHelper.checkOpenSurfaceWater9Point(
                    inputs.generator(), inputs.heightAccessor(), inputs.randomState(), wx - 24, wz - 24, 48, 48, 10);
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
