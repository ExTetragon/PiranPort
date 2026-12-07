package com.lex0v0.piranport.content.campaign;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

// 海域战役与决战主岛追踪器共享的零强载查询、范围广播、实体清理与进度授予工具。
public final class EncounterTrackerSupport {
    private EncounterTrackerSupport() {}

    public static long horizDistSqr(BlockPos a, BlockPos b) {
        long dx = (long) a.getX() - b.getX();
        long dz = (long) a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    public static boolean isInsideActiveSite(Map<ResourceKey<Level>, ? extends Map<BlockPos, ?>> activeRuns,
                                             @Nullable ServerLevel level, @Nullable BlockPos pos, int radiusBlocks) {
        if (level == null || pos == null || radiusBlocks <= 0) return false;
        Map<BlockPos, ?> dimRuns = activeRuns.get(level.dimension());
        if (dimRuns == null || dimRuns.isEmpty()) return false;
        long rSqr = (long) radiusBlocks * radiusBlocks;
        for (BlockPos sitePos : dimRuns.keySet()) {
            if (horizDistSqr(sitePos, pos) <= rSqr) return true;
        }
        return false;
    }

    public static boolean hasAlivePlayerWithin(ServerLevel level, BlockPos center, int radius,
                                               @Nullable Set<UUID> participantFilter) {
        long rSqr = (long) radius * radius;
        for (ServerPlayer player : level.players()) {
            if ((participantFilter == null || participantFilter.contains(player.getUUID()))
                    && player.isAlive() && !player.isSpectator()
                    && horizDistSqr(player.blockPosition(), center) <= rSqr) {
                return true;
            }
        }
        return false;
    }

    public static void broadcastNearby(ServerLevel level, BlockPos center, int radius,
                                       Component message, boolean actionBar) {
        long rSqr = (long) radius * radius;
        for (ServerPlayer player : level.players()) {
            if (horizDistSqr(player.blockPosition(), center) <= rSqr) {
                player.displayClientMessage(message, actionBar);
            }
        }
    }

    public static <T extends BlockEntity> @Nullable T getLoadedBlockEntity(
            ServerLevel level, BlockPos pos, Class<T> type) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return type.isInstance(be) ? type.cast(be) : null;
    }

    public static void discardAliveEntities(ServerLevel level, Collection<UUID> entityUuids) {
        for (UUID id : entityUuids) {
            Entity ent = level.getEntity(id);
            if (ent != null && ent.isAlive()) {
                ent.discard();
            }
        }
    }

    public static void awardAdvancement(ServerPlayer player, ResourceLocation advId, String criterion) {
        if (player.getServer() == null) return;
        AdvancementHolder holder = player.getServer().getAdvancements().get(advId);
        if (holder != null) {
            player.getAdvancements().award(holder, criterion);
        }
    }

    public static void grantAdvancement(ServerPlayer player, ResourceLocation advId) {
        if (player.getServer() == null) return;
        AdvancementHolder holder = player.getServer().getAdvancements().get(advId);
        if (holder == null) return;
        var progress = player.getAdvancements().getOrStartProgress(holder);
        if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
                player.getAdvancements().award(holder, criterion);
            }
        }
    }
}
