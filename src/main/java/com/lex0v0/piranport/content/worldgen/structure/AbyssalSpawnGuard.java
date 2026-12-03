package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

// 深海自然生成安全区守卫：检测 #piranport:abyssal_spawn_forbidden 结构边界箱外扩 32 格，严格零区块强载。
public final class AbyssalSpawnGuard {
    public static final TagKey<Structure> ABYSSAL_SPAWN_FORBIDDEN = TagKey.create(
            Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_spawn_forbidden"));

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
                if (!serverLevel.hasChunk(cx, cz)) {
                    continue;
                }
                ChunkAccess chunk = serverLevel.getChunk(cx, cz);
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
        return false;
    }
}
