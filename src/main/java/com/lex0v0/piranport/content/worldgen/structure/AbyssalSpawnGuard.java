package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.registry.ModBlocks;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.Nullable;

// 深海自然生成安全区守卫：基于 LoadedSeaMarkerIndex 与标签位图缓存实现单遍 O(已加载结构数) 判定，严格零区块强载。
public final class AbyssalSpawnGuard {
    public static final TagKey<Structure> ABYSSAL_SPAWN_FORBIDDEN = TagKey.create(
            Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_spawn_forbidden"));
    public static final TagKey<Structure> ABYSSAL_COMBAT_STRUCTURES = TagKey.create(
            Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_combat_structures"));

    public static final int SAFE_RADIUS_BLOCKS = 32;
    private static final int CHUNK_SCAN_RADIUS = 4;
    private static final byte FLAG_FORBIDDEN = 1;
    private static final byte FLAG_COMBAT = 2;

    public enum SpawnZone {
        OPEN,
        COMBAT,
        FORBIDDEN
    }

    private record TagCache(Registry<Structure> registry, long tagRevision, IdentityHashMap<Structure, Byte> flags) {}

    private static volatile @Nullable TagCache cachedTags;

    private AbyssalSpawnGuard() {}

    static void invalidateTagCache() {
        cachedTags = null;
    }

    private static IdentityHashMap<Structure, Byte> resolveTagFlags(Registry<Structure> registry) {
        long rev = LoadedSeaMarkerIndex.tagRevision();
        TagCache current = cachedTags;
        if (current != null && current.registry() == registry && current.tagRevision() == rev) {
            return current.flags();
        }
        IdentityHashMap<Structure, Byte> map = new IdentityHashMap<>(16);
        registry.getTag(ABYSSAL_SPAWN_FORBIDDEN).ifPresent(set -> {
            for (Holder<Structure> h : set) {
                if (h.isBound()) {
                    map.merge(h.value(), FLAG_FORBIDDEN, (a, b) -> (byte) (a | b));
                }
            }
        });
        registry.getTag(ABYSSAL_COMBAT_STRUCTURES).ifPresent(set -> {
            for (Holder<Structure> h : set) {
                if (h.isBound()) {
                    map.merge(h.value(), FLAG_COMBAT, (a, b) -> (byte) (a | b));
                }
            }
        });
        cachedTags = new TagCache(registry, rev, map);
        return map;
    }

    // 单遍分类自然刷怪区域（禁刷安全区 / 战斗遗迹重刷区 / 开放水域），替代原先两次 9×9 + 传送门 POI 三连扫。
    public static SpawnZone classifySpawnZone(ServerLevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return SpawnZone.OPEN;
        if (!(level.getLevel() instanceof ServerLevel serverLevel)) return SpawnZone.OPEN;

        LoadedSeaMarkerIndex.DimState state = LoadedSeaMarkerIndex.stateIfPresent(serverLevel);
        if (state == null) return SpawnZone.OPEN;

        boolean inCombat = false;
        LoadedSeaMarkerIndex.StartEntry[] allStarts = state.allStarts();
        if (allStarts.length > 0) {
            Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
            IdentityHashMap<Structure, Byte> tagFlags = resolveTagFlags(structureRegistry);
            if (!tagFlags.isEmpty()) {
                ServerChunkCache chunkSource = serverLevel.getChunkSource();
                int centerCx = pos.getX() >> 4;
                int centerCz = pos.getZ() >> 4;
                int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
                if (allStarts.length <= LoadedSeaMarkerIndex.LINEAR_START_SCAN_THRESHOLD) {
                    for (LoadedSeaMarkerIndex.StartEntry e : allStarts) {
                        if (Math.abs(e.chunkX() - centerCx) > CHUNK_SCAN_RADIUS
                                || Math.abs(e.chunkZ() - centerCz) > CHUNK_SCAN_RADIUS) {
                            continue;
                        }
                        byte hit = testStartForSpawn(chunkSource, tagFlags, e, px, py, pz, !inCombat);
                        if (hit == FLAG_FORBIDDEN) return SpawnZone.FORBIDDEN;
                        if (hit == FLAG_COMBAT) inCombat = true;
                    }
                } else {
                    for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
                        int cx = centerCx + dx;
                        for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                            LoadedSeaMarkerIndex.StartEntry[] bucket = state.startsInChunk(ChunkPos.asLong(cx, centerCz + dz));
                            if (bucket == null) continue;
                            for (LoadedSeaMarkerIndex.StartEntry e : bucket) {
                                byte hit = testStartForSpawn(chunkSource, tagFlags, e, px, py, pz, !inCombat);
                                if (hit == FLAG_FORBIDDEN) return SpawnZone.FORBIDDEN;
                                if (hit == FLAG_COMBAT) inCombat = true;
                            }
                        }
                    }
                }
            }
        }
        if (isNearActiveAbyssalPortal(serverLevel, pos, AbyssalDimensionConstants.PORTAL_SAFE_ZONE_RADIUS)) {
            return SpawnZone.FORBIDDEN;
        }
        return inCombat ? SpawnZone.COMBAT : SpawnZone.OPEN;
    }

    private static byte testStartForSpawn(
            ServerChunkCache chunkSource, IdentityHashMap<Structure, Byte> tagFlags,
            LoadedSeaMarkerIndex.StartEntry e, int px, int py, int pz, boolean checkCombat) {
        Byte boxed = tagFlags.get(e.structure());
        if (boxed == null) return 0;
        byte f = boxed;
        if ((f & FLAG_FORBIDDEN) != 0
                && px >= e.minX() - SAFE_RADIUS_BLOCKS && px <= e.maxX() + SAFE_RADIUS_BLOCKS
                && py >= e.minY() - SAFE_RADIUS_BLOCKS && py <= e.maxY() + SAFE_RADIUS_BLOCKS
                && pz >= e.minZ() - SAFE_RADIUS_BLOCKS && pz <= e.maxZ() + SAFE_RADIUS_BLOCKS
                && chunkSource.getChunkNow(e.chunkX(), e.chunkZ()) != null) {
            return FLAG_FORBIDDEN;
        }
        if (checkCombat && (f & FLAG_COMBAT) != 0
                && px >= e.minX() && px <= e.maxX()
                && py >= e.minY() - 8 && py <= e.maxY() + 16
                && pz >= e.minZ() && pz <= e.maxZ()
                && chunkSource.getChunkNow(e.chunkX(), e.chunkZ()) != null) {
            return FLAG_COMBAT;
        }
        return 0;
    }

    public static boolean isForbiddenNearSafeStructure(ServerLevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return false;
        if (!(level.getLevel() instanceof ServerLevel serverLevel)) return false;

        LoadedSeaMarkerIndex.DimState state = LoadedSeaMarkerIndex.stateIfPresent(serverLevel);
        if (state == null) return false;

        LoadedSeaMarkerIndex.StartEntry[] allStarts = state.allStarts();
        if (allStarts.length > 0) {
            Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
            IdentityHashMap<Structure, Byte> tagFlags = resolveTagFlags(structureRegistry);
            if (!tagFlags.isEmpty()) {
                ServerChunkCache chunkSource = serverLevel.getChunkSource();
                int centerCx = pos.getX() >> 4;
                int centerCz = pos.getZ() >> 4;
                int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
                if (allStarts.length <= LoadedSeaMarkerIndex.LINEAR_START_SCAN_THRESHOLD) {
                    for (LoadedSeaMarkerIndex.StartEntry e : allStarts) {
                        if (Math.abs(e.chunkX() - centerCx) <= CHUNK_SCAN_RADIUS
                                && Math.abs(e.chunkZ() - centerCz) <= CHUNK_SCAN_RADIUS
                                && testStartForSpawn(chunkSource, tagFlags, e, px, py, pz, false) == FLAG_FORBIDDEN) {
                            return true;
                        }
                    }
                } else {
                    for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
                        int cx = centerCx + dx;
                        for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                            LoadedSeaMarkerIndex.StartEntry[] bucket = state.startsInChunk(ChunkPos.asLong(cx, centerCz + dz));
                            if (bucket == null) continue;
                            for (LoadedSeaMarkerIndex.StartEntry e : bucket) {
                                if (testStartForSpawn(chunkSource, tagFlags, e, px, py, pz, false) == FLAG_FORBIDDEN) {
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }
        return isNearActiveAbyssalPortal(serverLevel, pos, AbyssalDimensionConstants.PORTAL_SAFE_ZONE_RADIUS);
    }

    // 零同步区块加载判定坐标是否位于任一活跃深海传送门（含自动归航泊位与玩家自建门）水平半径禁刷安全区内。
    public static boolean isNearActiveAbyssalPortal(ServerLevel serverLevel, BlockPos pos, int radiusBlocks) {
        if (serverLevel == null || pos == null || radiusBlocks <= 0) return false;
        LoadedSeaMarkerIndex.DimState state = LoadedSeaMarkerIndex.stateIfPresent(serverLevel);
        if (state == null) return false;
        long[] portals = state.portals();
        if (portals.length == 0) return false;

        int centerChunkX = pos.getX() >> 4;
        int centerChunkZ = pos.getZ() >> 4;
        int chunkRadius = (radiusBlocks >> 4) + 1;
        long radiusSqr = (long) radiusBlocks * radiusBlocks;
        int tx = pos.getX();
        int tz = pos.getZ();
        ServerChunkCache chunkSource = serverLevel.getChunkSource();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (long posLong : portals) {
            int px = BlockPos.getX(posLong);
            int pz = BlockPos.getZ(posLong);
            long ddx = (long) px - tx;
            long ddz = (long) pz - tz;
            if (ddx * ddx + ddz * ddz > radiusSqr) continue;
            int pcx = px >> 4;
            int pcz = pz >> 4;
            if (Math.abs(pcx - centerChunkX) > chunkRadius || Math.abs(pcz - centerChunkZ) > chunkRadius) continue;
            if (chunkSource.getChunkNow(pcx, pcz) == null) continue;
            cursor.set(px, BlockPos.getY(posLong), pz);
            if (serverLevel.getBlockState(cursor).is(ModBlocks.ABYSSAL_PORTAL.get())) {
                return true;
            }
            LoadedSeaMarkerIndex.unregisterPortal(serverLevel, cursor);
        }
        return false;
    }

    // 零强载判断坐标是否位于战斗遗迹结构包围盒内（供结构 spawn_overrides 重刷常规战斗舰与刷怪塔判定）。
    public static boolean isInsideCombatStructure(ServerLevelAccessor level, BlockPos pos) {
        return combatStart(level, pos) != null;
    }

    static @Nullable LoadedSeaMarkerIndex.StartEntry combatStart(ServerLevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return null;
        if (!(level.getLevel() instanceof ServerLevel serverLevel)) return null;
        LoadedSeaMarkerIndex.DimState state = LoadedSeaMarkerIndex.stateIfPresent(serverLevel);
        if (state == null) return null;
        LoadedSeaMarkerIndex.StartEntry[] allStarts = state.allStarts();
        if (allStarts.length == 0) return null;

        Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        IdentityHashMap<Structure, Byte> tagFlags = resolveTagFlags(structureRegistry);
        if (tagFlags.isEmpty()) return null;
        ServerChunkCache chunkSource = serverLevel.getChunkSource();
        int centerCx = pos.getX() >> 4;
        int centerCz = pos.getZ() >> 4;
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        if (allStarts.length <= LoadedSeaMarkerIndex.LINEAR_START_SCAN_THRESHOLD) {
            for (LoadedSeaMarkerIndex.StartEntry e : allStarts) {
                if (Math.abs(e.chunkX() - centerCx) > CHUNK_SCAN_RADIUS
                        || Math.abs(e.chunkZ() - centerCz) > CHUNK_SCAN_RADIUS) {
                    continue;
                }
                if (isCombatHit(chunkSource, tagFlags, e, px, py, pz)) return e;
            }
        } else {
            for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
                int cx = centerCx + dx;
                for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                    LoadedSeaMarkerIndex.StartEntry[] bucket = state.startsInChunk(ChunkPos.asLong(cx, centerCz + dz));
                    if (bucket == null) continue;
                    for (LoadedSeaMarkerIndex.StartEntry e : bucket) {
                        if (isCombatHit(chunkSource, tagFlags, e, px, py, pz)) return e;
                    }
                }
            }
        }
        return null;
    }

    private static boolean isCombatHit(
            ServerChunkCache chunkSource, IdentityHashMap<Structure, Byte> tagFlags,
            LoadedSeaMarkerIndex.StartEntry e, int px, int py, int pz) {
        Byte boxed = tagFlags.get(e.structure());
        return boxed != null && (boxed & FLAG_COMBAT) != 0
                && px >= e.minX() && px <= e.maxX()
                && py >= e.minY() - 8 && py <= e.maxY() + 16
                && pz >= e.minZ() && pz <= e.maxZ()
                && chunkSource.getChunkNow(e.chunkX(), e.chunkZ()) != null;
    }

    // 快速判断整块 16×16 区块水平范围是否与任一已加载结构（外扩 16 格）相交，供简报检测安全早退。
    public static boolean chunkIntersectsAnyExpandedStructure(ServerLevel serverLevel, int chunkX, int chunkZ) {
        if (serverLevel == null) return false;
        LoadedSeaMarkerIndex.DimState state = LoadedSeaMarkerIndex.stateIfPresent(serverLevel);
        if (state == null) return false;
        LoadedSeaMarkerIndex.StartEntry[] allStarts = state.allStarts();
        if (allStarts.length == 0) return false;
        int cMinX = chunkX << 4;
        int cMaxX = cMinX + 15;
        int cMinZ = chunkZ << 4;
        int cMaxZ = cMinZ + 15;
        if (allStarts.length <= LoadedSeaMarkerIndex.LINEAR_START_SCAN_THRESHOLD) {
            for (LoadedSeaMarkerIndex.StartEntry e : allStarts) {
                if (Math.abs(e.chunkX() - chunkX) <= CHUNK_SCAN_RADIUS
                        && Math.abs(e.chunkZ() - chunkZ) <= CHUNK_SCAN_RADIUS
                        && cMaxX >= e.minX() - 16 && cMinX <= e.maxX() + 16
                        && cMaxZ >= e.minZ() - 16 && cMinZ <= e.maxZ() + 16) {
                    return true;
                }
            }
            return false;
        }
        for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
            int cx = chunkX + dx;
            for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                LoadedSeaMarkerIndex.StartEntry[] bucket = state.startsInChunk(ChunkPos.asLong(cx, chunkZ + dz));
                if (bucket == null) continue;
                for (LoadedSeaMarkerIndex.StartEntry e : bucket) {
                    if (cMaxX >= e.minX() - 16 && cMinX <= e.maxX() + 16
                            && cMaxZ >= e.minZ() - 16 && cMinZ <= e.maxZ() + 16) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // 零强载收集坐标附近（含包围盒外扩 16 格）已加载结构 ID，供亲临遗迹自动免费解锁调查简报。
    public static Set<ResourceLocation> findLoadedStructureIdsAt(ServerLevel serverLevel, BlockPos pos) {
        if (serverLevel == null || pos == null) return Set.of();
        LoadedSeaMarkerIndex.DimState state = LoadedSeaMarkerIndex.stateIfPresent(serverLevel);
        if (state == null) return Set.of();
        LoadedSeaMarkerIndex.StartEntry[] allStarts = state.allStarts();
        if (allStarts.length == 0) return Set.of();

        Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ServerChunkCache chunkSource = serverLevel.getChunkSource();
        int centerCx = pos.getX() >> 4;
        int centerCz = pos.getZ() >> 4;
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        Set<ResourceLocation> ids = null;
        if (allStarts.length <= LoadedSeaMarkerIndex.LINEAR_START_SCAN_THRESHOLD) {
            for (LoadedSeaMarkerIndex.StartEntry e : allStarts) {
                if (Math.abs(e.chunkX() - centerCx) > CHUNK_SCAN_RADIUS
                        || Math.abs(e.chunkZ() - centerCz) > CHUNK_SCAN_RADIUS) {
                    continue;
                }
                ids = collectStructureIdIfInside(structureRegistry, chunkSource, e, px, py, pz, ids);
            }
        } else {
            for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
                int cx = centerCx + dx;
                for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                    LoadedSeaMarkerIndex.StartEntry[] bucket = state.startsInChunk(ChunkPos.asLong(cx, centerCz + dz));
                    if (bucket == null) continue;
                    for (LoadedSeaMarkerIndex.StartEntry e : bucket) {
                        ids = collectStructureIdIfInside(structureRegistry, chunkSource, e, px, py, pz, ids);
                    }
                }
            }
        }
        return ids == null ? Set.of() : ids;
    }

    private static @Nullable Set<ResourceLocation> collectStructureIdIfInside(
            Registry<Structure> structureRegistry, ServerChunkCache chunkSource,
            LoadedSeaMarkerIndex.StartEntry e, int px, int py, int pz, @Nullable Set<ResourceLocation> ids) {
        if (px < e.minX() - 16 || px > e.maxX() + 16
                || py < e.minY() - 16 || py > e.maxY() + 24
                || pz < e.minZ() - 16 || pz > e.maxZ() + 16) {
            return ids;
        }
        if (chunkSource.getChunkNow(e.chunkX(), e.chunkZ()) == null) {
            return ids;
        }
        ResourceLocation key = structureRegistry.getKey(e.structure());
        if (key != null) {
            if (ids == null) ids = new LinkedHashSet<>();
            ids.add(key);
        }
        return ids;
    }
}
