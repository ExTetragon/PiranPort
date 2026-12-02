package com.lex0v0.piranport.content.worldgen.chart;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.SeaChartLocatorItem;
import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import com.lex0v0.piranport.network.SeaChartNetworking;
import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

// 0.3.3 零区块加载海图雷达扫描器：
// 完全基于 ChunkGenerator 噪声高度与 RandomSpreadStructurePlacement 数学格点，零同步区块加载；
// 输出 64x64 海陆二值栅格 + 本模组 4 类遗迹各最近 2 个（前哨站海陆合并）+ 原版 3 类海上遗迹各最近 2 个。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class SeaChartScanner {
    private static final int REFRESH_INTERVAL_TICKS = 100;
    private static final double MOVE_REFRESH_THRESHOLD_SQR = 16.0 * 16.0;

    private static final ResourceLocation SET_PORTAL_RUIN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_portal_ruin");
    private static final ResourceLocation SET_SUPPLY_STATION = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_supply_station");
    private static final ResourceLocation SET_OUTPOST = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_outpost");
    private static final ResourceLocation SET_COASTAL_OUTPOST = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_coastal_outpost");
    private static final ResourceLocation SET_ABYSSAL_BASE = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_base");
    private static final ResourceLocation SET_SHIPWRECKS = ResourceLocation.withDefaultNamespace("shipwrecks");
    private static final ResourceLocation SET_BURIED_TREASURE = ResourceLocation.withDefaultNamespace("buried_treasures");
    private static final ResourceLocation SET_OCEAN_MONUMENTS = ResourceLocation.withDefaultNamespace("ocean_monuments");

    private record LastSyncKey(String dimId, int x, int z, int scaleBlocks, long gameTime) {}

    private static final Map<UUID, LastSyncKey> PLAYER_LAST_SYNC = new ConcurrentHashMap<>();

    private SeaChartScanner() {}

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

        SeaChartSyncPayload snapshot = scan(level, px, pz, settings.scaleBlocks());
        PLAYER_LAST_SYNC.put(player.getUUID(), new LastSyncKey(dimId, px, pz, settings.scaleBlocks(), now));
        SeaChartNetworking.sendSnapshot(player, snapshot);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYER_LAST_SYNC.remove(event.getEntity().getUUID());
    }

    public static void forceRefresh(ServerPlayer player, SeaChartSettings settings) {
        ServerLevel level = player.serverLevel();
        int px = Mth.floor(player.getX());
        int pz = Mth.floor(player.getZ());
        SeaChartSyncPayload snapshot = scan(level, px, pz, settings.scaleBlocks());
        PLAYER_LAST_SYNC.put(player.getUUID(),
                new LastSyncKey(level.dimension().location().toString(), px, pz, settings.scaleBlocks(), level.getGameTime()));
        SeaChartNetworking.sendSnapshot(player, snapshot);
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
        int clampedScale = SeaChartSettings.normalizeScale(scaleBlocks);
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState randomState = level.getChunkSource().randomState();
        int seaLevel = generator.getSeaLevel();
        byte[] landMask = sampleLandWaterMask(level, generator, randomState, seaLevel, centerX, centerZ, clampedScale);

        List<SeaChartSyncPayload.MarkerEntry> markers = new ArrayList<>();
        Registry<StructureSet> setRegistry = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        long seed = level.getSeed();

        // 1. 本模组 4 类遗迹：每类各取最近 2 个（前哨站海陆两套结构集合并取最近 2 个）。
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_PORTAL_RUIN), SeaChartSyncPayload.KIND_PORTAL_RUIN, 2, 16));
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_SUPPLY_STATION), SeaChartSyncPayload.KIND_SUPPLY_STATION, 2, 16));
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_OUTPOST, SET_COASTAL_OUTPOST), SeaChartSyncPayload.KIND_OUTPOST, 2, 16));
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_ABYSSAL_BASE), SeaChartSyncPayload.KIND_ABYSSAL_BASE, 2, 14));

        // 2. 原版 3 类海上遗迹：各取最近 2 个。
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_SHIPWRECKS), SeaChartSyncPayload.KIND_SHIPWRECK, 2, 10));
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_BURIED_TREASURE), SeaChartSyncPayload.KIND_BURIED_TREASURE, 2, 12));
        markers.addAll(findNearestInSets(level, setRegistry, seed, centerX, centerZ, seaLevel,
                List.of(SET_OCEAN_MONUMENTS), SeaChartSyncPayload.KIND_OCEAN_MONUMENT, 2, 10));

        return new SeaChartSyncPayload(
                level.dimension().location().toString(),
                centerX, centerZ, clampedScale, landMask, List.copyOf(markers));
    }

    private static byte[] sampleLandWaterMask(ServerLevel level, ChunkGenerator generator, RandomState randomState,
                                              int seaLevel, int centerX, int centerZ, int scaleBlocks) {
        int n = SeaChartSyncPayload.GRID_SIZE;
        byte[] mask = new byte[SeaChartSyncPayload.BITMASK_BYTES];
        double step = (scaleBlocks * 2.0) / n;
        double startX = centerX - scaleBlocks + step * 0.5;
        double startZ = centerZ - scaleBlocks + step * 0.5;

        for (int gz = 0; gz < n; gz++) {
            int wz = Mth.floor(startZ + gz * step);
            for (int gx = 0; gx < n; gx++) {
                int wx = Mth.floor(startX + gx * step);
                int floorY = generator.getFirstOccupiedHeight(wx, wz, Heightmap.Types.OCEAN_FLOOR_WG, level, randomState);
                if (floorY >= seaLevel) {
                    int bit = gz * n + gx;
                    mask[bit >> 3] |= (byte) (1 << (bit & 7));
                }
            }
        }
        return mask;
    }

    private record Candidate(int worldX, int worldZ, long distSqr) {}

    private static List<SeaChartSyncPayload.MarkerEntry> findNearestInSets(
            ServerLevel level, Registry<StructureSet> registry, long seed,
            int centerX, int centerZ, int seaLevel,
            List<ResourceLocation> setIds, byte kind, int limit, int maxCellRadius) {
        BiomeSource biomeSource = level.getChunkSource().getGenerator().getBiomeSource();
        RandomState randomState = level.getChunkSource().randomState();
        int sampleQuartY = QuartPos.fromBlock(seaLevel);
        List<Candidate> found = new ArrayList<>();

        for (ResourceLocation setId : setIds) {
            StructureSet set = registry.get(setId);
            if (set == null || set.structures().isEmpty()) continue;
            if (!(set.placement() instanceof RandomSpreadStructurePlacement spread)) continue;

            int spacing = Math.max(1, spread.spacing());
            int centerChunkX = centerX >> 4;
            int centerChunkZ = centerZ >> 4;
            int originCellX = Math.floorDiv(centerChunkX, spacing);
            int originCellZ = Math.floorDiv(centerChunkZ, spacing);

            int ringCap = Math.min(maxCellRadius, Math.max(4, 180 / spacing + 4));
            for (int r = 0; r <= ringCap; r++) {
                // 如果当前圈的理论最小距离已经远大于已找到的第 limit 个结果，提前收手。
                if (found.size() >= limit) {
                    found.sort(Comparator.comparingLong(Candidate::distSqr));
                    long minRingBlocks = Math.max(0L, (long) (r - 1) * spacing * 16L);
                    if (minRingBlocks * minRingBlocks > found.get(limit - 1).distSqr()) {
                        break;
                    }
                }
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (r > 0 && Math.abs(dx) != r && Math.abs(dz) != r) continue;
                        int cx = originCellX + dx;
                        int cz = originCellZ + dz;
                        ChunkPos cp = spread.getPotentialStructureChunk(seed, cx * spacing, cz * spacing);
                        int wx = cp.getMiddleBlockX();
                        int wz = cp.getMiddleBlockZ();
                        Holder<Biome> biome = biomeSource.getNoiseBiome(
                                QuartPos.fromBlock(wx), sampleQuartY, QuartPos.fromBlock(wz), randomState.sampler());
                        if (!matchesAnyStructureBiome(set, biome)) continue;
                        found.add(new Candidate(wx, wz, distSqr(wx, wz, centerX, centerZ)));
                    }
                }
            }
        }

        if (found.isEmpty()) return List.of();
        found.sort(Comparator.comparingLong(Candidate::distSqr));
        List<SeaChartSyncPayload.MarkerEntry> out = new ArrayList<>(Math.min(limit, found.size()));
        for (Candidate c : found) {
            boolean dup = false;
            for (var existing : out) {
                if (distSqr(existing.worldX(), existing.worldZ(), c.worldX(), c.worldZ()) < 32L * 32L) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                out.add(new SeaChartSyncPayload.MarkerEntry(kind, c.worldX(), c.worldZ()));
                if (out.size() >= limit) break;
            }
        }
        return out;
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
}
