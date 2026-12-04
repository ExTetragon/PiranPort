package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModPoiTypes;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

// 深海自然生成安全区守卫：检测 #piranport:abyssal_spawn_forbidden 结构边界箱外扩 32 格，严格零区块强载。
public final class AbyssalSpawnGuard {
    public static final TagKey<Structure> ABYSSAL_SPAWN_FORBIDDEN = TagKey.create(
            Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_spawn_forbidden"));
    public static final TagKey<Structure> ABYSSAL_COMBAT_STRUCTURES = TagKey.create(
            Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_combat_structures"));

    public static final int SAFE_RADIUS_BLOCKS = 32;
    private static final int CHUNK_SCAN_RADIUS = 4;

    private AbyssalSpawnGuard() {}

    public static boolean isForbiddenNearSafeStructure(ServerLevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return false;
        if (!(level.getLevel() instanceof ServerLevel serverLevel)) return false;

        Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        int centerChunkX = pos.getX() >> 4;
        int centerChunkZ = pos.getZ() >> 4;

        for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
            for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                int cx = centerChunkX + dx;
                int cz = centerChunkZ + dz;
                ChunkAccess chunk = serverLevel.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                var starts = chunk.getAllStarts();
                if (starts.isEmpty()) continue;
                int px = pos.getX();
                int py = pos.getY();
                int pz = pos.getZ();
                for (var entry : starts.entrySet()) {
                    StructureStart start = entry.getValue();
                    if (start == null || !start.isValid()) continue;
                    var bb = start.getBoundingBox();
                    if (px < bb.minX() - SAFE_RADIUS_BLOCKS || px > bb.maxX() + SAFE_RADIUS_BLOCKS
                            || py < bb.minY() - SAFE_RADIUS_BLOCKS || py > bb.maxY() + SAFE_RADIUS_BLOCKS
                            || pz < bb.minZ() - SAFE_RADIUS_BLOCKS || pz > bb.maxZ() + SAFE_RADIUS_BLOCKS) {
                        continue;
                    }
                    Holder<Structure> holder = structureRegistry.wrapAsHolder(entry.getKey());
                    if (holder.is(ABYSSAL_SPAWN_FORBIDDEN)) {
                        return true;
                    }
                }
            }
        }
        return isNearActiveAbyssalPortal(serverLevel, pos, AbyssalDimensionConstants.PORTAL_SAFE_ZONE_RADIUS);
    }

    // 零同步区块加载判定坐标是否位于任一活跃深海传送门（含自动归航泊位与玩家自建门）水平半径 32 格禁刷安全区内。
    public static boolean isNearActiveAbyssalPortal(ServerLevel serverLevel, BlockPos pos, int radiusBlocks) {
        if (serverLevel == null || pos == null || radiusBlocks <= 0) return false;
        int centerChunkX = pos.getX() >> 4;
        int centerChunkZ = pos.getZ() >> 4;
        int chunkRadius = (radiusBlocks >> 4) + 1;
        long radiusSqr = (long) radiusBlocks * radiusBlocks;
        PoiManager poiManager = serverLevel.getPoiManager();
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                int cx = centerChunkX + dx;
                int cz = centerChunkZ + dz;
                if (serverLevel.getChunkSource().getChunkNow(cx, cz) == null) {
                    continue;
                }
                boolean hit = poiManager.getInChunk(
                                holder -> holder.is(ModPoiTypes.ABYSSAL_PORTAL),
                                new ChunkPos(cx, cz),
                                PoiManager.Occupancy.ANY)
                        .map(PoiRecord::getPos)
                        .anyMatch(portalPos -> {
                            long ddx = (long) portalPos.getX() - pos.getX();
                            long ddz = (long) portalPos.getZ() - pos.getZ();
                            return (ddx * ddx + ddz * ddz) <= radiusSqr
                                    && serverLevel.getBlockState(portalPos).is(ModBlocks.ABYSSAL_PORTAL.get());
                        });
                if (hit) {
                    return true;
                }
            }
        }
        return false;
    }

    // 零强载判断坐标是否位于战斗遗迹结构包围盒内（供结构 spawn_overrides 重刷常规战斗舰与刷怪塔判定）。
    public static boolean isInsideCombatStructure(ServerLevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return false;
        if (!(level.getLevel() instanceof ServerLevel serverLevel)) return false;
        Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        int centerChunkX = pos.getX() >> 4;
        int centerChunkZ = pos.getZ() >> 4;
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
            for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                int cx = centerChunkX + dx, cz = centerChunkZ + dz;
                var chunk = serverLevel.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                var starts = chunk.getAllStarts();
                if (starts.isEmpty()) continue;
                for (var entry : starts.entrySet()) {
                    StructureStart start = entry.getValue();
                    if (start == null || !start.isValid()) continue;
                    var bb = start.getBoundingBox();
                    if (px < bb.minX() || px > bb.maxX()
                            || py < bb.minY() - 8 || py > bb.maxY() + 16
                            || pz < bb.minZ() || pz > bb.maxZ()) {
                        continue;
                    }
                    Holder<Structure> holder = structureRegistry.wrapAsHolder(entry.getKey());
                    if (holder.is(ABYSSAL_COMBAT_STRUCTURES)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // 零强载收集坐标附近（含包围盒外扩 16 格）已加载结构 ID，供亲临遗迹自动免费解锁调查简报。
    public static Set<ResourceLocation> findLoadedStructureIdsAt(ServerLevel serverLevel, BlockPos pos) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        if (serverLevel == null || pos == null) return ids;
        Registry<Structure> structureRegistry = serverLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        int centerChunkX = pos.getX() >> 4;
        int centerChunkZ = pos.getZ() >> 4;
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        for (int dx = -CHUNK_SCAN_RADIUS; dx <= CHUNK_SCAN_RADIUS; dx++) {
            for (int dz = -CHUNK_SCAN_RADIUS; dz <= CHUNK_SCAN_RADIUS; dz++) {
                int cx = centerChunkX + dx, cz = centerChunkZ + dz;
                var chunk = serverLevel.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                var starts = chunk.getAllStarts();
                if (starts.isEmpty()) continue;
                for (var entry : starts.entrySet()) {
                    StructureStart start = entry.getValue();
                    if (start == null || !start.isValid()) continue;
                    var bb = start.getBoundingBox();
                    if (px < bb.minX() - 16 || px > bb.maxX() + 16
                            || py < bb.minY() - 16 || py > bb.maxY() + 24
                            || pz < bb.minZ() - 16 || pz > bb.maxZ() + 16) {
                        continue;
                    }
                    ResourceLocation key = structureRegistry.getKey(entry.getKey());
                    if (key != null) ids.add(key);
                }
            }
        }
        return ids;
    }
}
