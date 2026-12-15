package com.lex0v0.piranport.content.harbor;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.util.ModLog;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.common.world.chunk.TicketHelper;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

// 0.6.5 提督府受控常载区块生命周期管理器：仅常载 activeRadius 覆盖区块，且严格限定“有主 + 港主在线 + Config 允许”。
// Mod 总线监听器（RegisterTicketControllersEvent / ModConfigEvent.Reloading）由 PiranPort 构造器显式挂接以严守 ArchUnit R8。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class HarborChunkLoadManager {
    public static final ResourceLocation CONTROLLER_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "harbor_chunk_loader");

    public static final TicketController TICKET_CONTROLLER =
            new TicketController(CONTROLLER_ID, HarborChunkLoadManager::validateTickets);

    private static final Map<BlockPos, Set<ChunkPos>> ACTIVE_TICKETS = new ConcurrentHashMap<>();

    private HarborChunkLoadManager() {}

    // 由 PiranPort 构造器经 modEventBus.addListener 显式注册（IModBusEvent，严禁加 @SubscribeEvent）。
    public static void registerTicketControllers(RegisterTicketControllersEvent event) {
        event.register(TICKET_CONTROLLER);
    }

    // 由 PiranPort 构造器经 modEventBus.addListener 显式注册：服务端热重载关闭总开关或下调上限时立即生效。
    public static void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig() == null
                || !PiranPort.MODID.equals(event.getConfig().getModId())
                || event.getConfig().getType() != net.neoforged.fml.config.ModConfig.Type.COMMON) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            server.execute(() -> reconcileAll(server));
        }
    }

    public static boolean isHarborChunkLoaded(@Nullable ServerLevel overworld, @Nullable BlockPos admiraltyPos) {
        if (overworld == null || admiraltyPos == null) return false;
        return overworld.getChunkSource().getChunkNow(admiraltyPos.getX() >> 4, admiraltyPos.getZ() >> 4) != null;
    }

    public static Set<ChunkPos> computeCoveredChunks(BlockPos admiraltyPos, int activeRadius) {
        int r = Math.max(0, activeRadius);
        int minCx = (admiraltyPos.getX() - r) >> 4;
        int maxCx = (admiraltyPos.getX() + r) >> 4;
        int minCz = (admiraltyPos.getZ() - r) >> 4;
        int maxCz = (admiraltyPos.getZ() + r) >> 4;
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                chunks.add(new ChunkPos(cx, cz));
            }
        }
        return chunks;
    }

    public static int countCoveredChunks(BlockPos admiraltyPos, int activeRadius) {
        int r = Math.max(0, activeRadius);
        int w = ((admiraltyPos.getX() + r) >> 4) - ((admiraltyPos.getX() - r) >> 4) + 1;
        int h = ((admiraltyPos.getZ() + r) >> 4) - ((admiraltyPos.getZ() - r) >> 4) + 1;
        return Math.max(1, w * h);
    }

    // 重启或读档时清理所有失效、离线港主、无主港或超出半径的遗留票据。
    public static void validateTickets(ServerLevel level, TicketHelper helper) {
        if (level == null || helper == null) return;
        if (level.dimension() != Level.OVERWORLD || !Config.isAdmiraltyChunkLoadingEnabled()) {
            for (BlockPos pos : List.copyOf(helper.getBlockTickets().keySet())) {
                helper.removeAllTickets(pos);
            }
            ACTIVE_TICKETS.clear();
            return;
        }
        MinecraftServer server = level.getServer();
        HarborRegistrySavedData reg = HarborRegistrySavedData.get(level);
        Map<BlockPos, HarborRegistrySavedData.HarborRecord> all = reg.allRecords();
        for (BlockPos pos : List.copyOf(helper.getBlockTickets().keySet())) {
            HarborRegistrySavedData.HarborRecord rec = all.get(pos);
            if (rec == null || !shouldBeActive(server, rec, null)) {
                helper.removeAllTickets(pos);
                ACTIVE_TICKETS.remove(pos);
                continue;
            }
            Set<ChunkPos> desired = computeCoveredChunks(rec.admiraltyPos(), rec.activeRadius());
            var ticketSet = helper.getBlockTickets().get(pos);
            if (ticketSet != null) {
                for (long packed : List.copyOf(ticketSet.nonTicking())) {
                    helper.removeTicket(pos, packed, false);
                }
                for (long packed : List.copyOf(ticketSet.ticking())) {
                    if (!desired.contains(new ChunkPos(packed))) {
                        helper.removeTicket(pos, packed, true);
                    }
                }
            }
            ACTIVE_TICKETS.put(rec.admiraltyPos(), desired);
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        ACTIVE_TICKETS.clear();
        reconcileAll(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        if (event.getServer() != null) {
            releaseAll(event.getServer().overworld());
        }
        ACTIVE_TICKETS.clear();
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) {
            reconcileForOwner(sp.getServer(), sp.getUUID(), true);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) {
            reconcileForOwner(sp.getServer(), sp.getUUID(), false);
        }
    }

    public static void onHarborUpdated(
            @Nullable ServerLevel overworld,
            @Nullable HarborRegistrySavedData.HarborRecord rec) {
        onHarborUpdated(overworld, rec, null);
    }

    public static void onHarborUpdated(
            @Nullable ServerLevel overworld,
            @Nullable HarborRegistrySavedData.HarborRecord rec,
            @Nullable ServerPlayer actor) {
        if (overworld == null || rec == null) return;
        ServerLevel ow = overworld.getServer().overworld();
        if (shouldBeActive(ow.getServer(), rec, actor)) {
            applyDesiredChunks(ow, rec.admiraltyPos(), computeCoveredChunks(rec.admiraltyPos(), rec.activeRadius()));
        } else {
            releaseForHarbor(ow, rec.admiraltyPos());
        }
    }

    public static void onHarborRemoved(@Nullable ServerLevel overworld, @Nullable BlockPos admiraltyPos) {
        if (overworld == null || admiraltyPos == null) return;
        releaseForHarbor(overworld.getServer().overworld(), admiraltyPos);
    }

    public static void reconcileForOwner(MinecraftServer server, @Nullable UUID ownerUuid, boolean ownerOnline) {
        if (server == null || ownerUuid == null) return;
        ServerLevel ow = server.overworld();
        HarborRegistrySavedData reg = HarborRegistrySavedData.get(ow);
        boolean configAllowed = Config.isAdmiraltyChunkLoadingEnabled();
        int cap = Config.maxChunkLoadedHarborsPerPlayer();
        int kept = 0;
        for (HarborRegistrySavedData.HarborRecord rec : reg.ownedHarbors(ownerUuid)) {
            if (configAllowed && ownerOnline && rec.chunkLoadingEnabled() && kept < cap) {
                kept++;
                applyDesiredChunks(ow, rec.admiraltyPos(), computeCoveredChunks(rec.admiraltyPos(), rec.activeRadius()));
            } else {
                releaseForHarbor(ow, rec.admiraltyPos());
            }
        }
    }

    public static void reconcileAll(@Nullable MinecraftServer server) {
        if (server == null) return;
        ServerLevel ow = server.overworld();
        if (!Config.isAdmiraltyChunkLoadingEnabled()) {
            releaseAll(ow);
            return;
        }
        HarborRegistrySavedData reg = HarborRegistrySavedData.get(ow);
        Map<BlockPos, HarborRegistrySavedData.HarborRecord> all = reg.allRecords();
        for (BlockPos tracked : List.copyOf(ACTIVE_TICKETS.keySet())) {
            if (!all.containsKey(tracked)) {
                releaseForHarbor(ow, tracked);
            }
        }
        int cap = Config.maxChunkLoadedHarborsPerPlayer();
        Map<UUID, Integer> perOwnerCount = new java.util.HashMap<>();
        for (HarborRegistrySavedData.HarborRecord rec : all.values()) {
            if (shouldBeActive(server, rec, null)) {
                int used = perOwnerCount.getOrDefault(rec.ownerUuid(), 0);
                if (used < cap) {
                    perOwnerCount.put(rec.ownerUuid(), used + 1);
                    applyDesiredChunks(ow, rec.admiraltyPos(), computeCoveredChunks(rec.admiraltyPos(), rec.activeRadius()));
                    continue;
                }
            }
            releaseForHarbor(ow, rec.admiraltyPos());
        }
    }

    public static void releaseAll(@Nullable ServerLevel overworld) {
        if (overworld == null) {
            ACTIVE_TICKETS.clear();
            return;
        }
        ServerLevel ow = overworld.getServer().overworld();
        for (BlockPos pos : List.copyOf(ACTIVE_TICKETS.keySet())) {
            releaseForHarbor(ow, pos);
        }
    }

    public static void releaseForHarbor(@Nullable ServerLevel overworld, @Nullable BlockPos admiraltyPos) {
        if (admiraltyPos == null) return;
        BlockPos key = admiraltyPos.immutable();
        Set<ChunkPos> prev = ACTIVE_TICKETS.remove(key);
        if (overworld == null || prev == null || prev.isEmpty()) return;
        for (ChunkPos cp : prev) {
            TICKET_CONTROLLER.forceChunk(overworld, key, cp.x, cp.z, false, true);
        }
        ModLog.debug(ModLog.Event.HARBOR_CHUNK_LOAD, "action", "chunkload_release",
                "pos", key.toShortString(), "chunks", prev.size());
    }

    private static void applyDesiredChunks(ServerLevel overworld, BlockPos admiraltyPos, Set<ChunkPos> desired) {
        BlockPos key = admiraltyPos.immutable();
        Set<ChunkPos> prev = ACTIVE_TICKETS.getOrDefault(key, Set.of());
        for (ChunkPos old : prev) {
            if (!desired.contains(old)) {
                TICKET_CONTROLLER.forceChunk(overworld, key, old.x, old.z, false, true);
            }
        }
        for (ChunkPos target : desired) {
            if (!prev.contains(target)) {
                TICKET_CONTROLLER.forceChunk(overworld, key, target.x, target.z, true, true);
            }
        }
        ACTIVE_TICKETS.put(key, Set.copyOf(desired));
        ModLog.debug(ModLog.Event.HARBOR_CHUNK_LOAD, "action", "chunkload_active",
                "pos", key.toShortString(), "chunks", desired.size());
    }

    private static boolean shouldBeActive(
            MinecraftServer server,
            HarborRegistrySavedData.HarborRecord rec,
            @Nullable ServerPlayer actor) {
        if (server == null || rec == null) return false;
        if (!Config.isAdmiraltyChunkLoadingEnabled() || !rec.chunkLoadingEnabled() || rec.ownerUuid() == null) {
            return false;
        }
        if (actor != null && rec.ownerUuid().equals(actor.getUUID()) && !actor.hasDisconnected()) {
            return true;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(rec.ownerUuid());
        return owner != null && !owner.hasDisconnected();
    }

    public static Set<ChunkPos> activeChunksFor(BlockPos admiraltyPos) {
        if (admiraltyPos == null) return Set.of();
        return ACTIVE_TICKETS.getOrDefault(admiraltyPos.immutable(), Set.of());
    }

    public static int activeHarborCount() {
        return ACTIVE_TICKETS.size();
    }
}
