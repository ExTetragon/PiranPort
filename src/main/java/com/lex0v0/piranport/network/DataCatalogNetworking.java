package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.payload.DataCatalogSyncPayload;
import com.lex0v0.piranport.network.payload.PortRefineryRecipesPayload;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 数据化目录独立同步通道（协议 "8"，由 PiranPort 在 Mod 总线显式注册）：同步全部核心目录、深海轻量视觉目录、NPC 港务目录与远征航线目录。
public final class DataCatalogNetworking {
    public static final String PROTOCOL_VERSION = "9";
    private static volatile @org.jetbrains.annotations.Nullable DataCatalogSyncPayload cachedSyncPayload;

    private static volatile BiConsumer<Connection, DataCatalogSyncPayload> clientObserver = (connection, payload) -> {};

    private DataCatalogNetworking() {}

    public static void setClientObserver(BiConsumer<Connection, DataCatalogSyncPayload> observer) {
        clientObserver = observer;
    }

    public static void invalidateCachedPayload() {
        cachedSyncPayload = null;
    }

    public static DataCatalogSyncPayload captureCachedPayload() {
        DataCatalogSyncPayload current = cachedSyncPayload;
        if (current != null && current.npcCatalogRevision() == com.lex0v0.piranport.domain.npc.NpcCatalog.snapshot().revision()) {
            return current;
        }
        DataCatalogSyncPayload fresh = DataCatalogSyncPayload.captureCurrent();
        cachedSyncPayload = fresh;
        return fresh;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        LootPreviewNetworking.register(event);
        event.registrar("1").optional().playToClient(PortRefineryRecipesPayload.TYPE,
                PortRefineryRecipesPayload.STREAM_CODEC, (payload, context) -> {
                    if (!context.connection().isMemoryConnection()) payload.apply();
                });
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(DataCatalogSyncPayload.TYPE, DataCatalogSyncPayload.STREAM_CODEC, (payload, context) -> {
            // 单人本地内存连接与集成服务端共享同一目录快照，避免客户端线程重复覆写制造跨线程竞态。
            context.enqueueWork(() -> {
                if (context.connection().isMemoryConnection()) {
                    clientObserver.accept(context.connection(), payload);
                    return;
                }
                payload.applyToLocalCatalogs();
                clientObserver.accept(context.connection(), payload);
                ModLog.debug(ModLog.Event.DATA_CATALOG, "sync", "client_applied",
                        "ships", payload.ships().size(),
                        "equipment", payload.equipment().size(),
                        "weapons", payload.weapons().size(),
                        "aircraft", payload.aircraft().size(),
                        "abyssal", payload.abyssalShips().size(),
                        "fitExceptions", payload.fitExceptions().size());
            });
        });
    }

    public static void syncToPlayer(ServerPlayer player) {
        if (player == null || player.connection == null) return;
        if (!player.connection.hasChannel(DataCatalogSyncPayload.TYPE)) return;
        PacketDistributor.sendToPlayer(player, captureCachedPayload());
        syncRefineryRecipes(player);
    }

    private static void syncRefineryRecipes(ServerPlayer player) {
        if (player.connection.hasChannel(PortRefineryRecipesPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new PortRefineryRecipesPayload(PortRefineryCatalog.all()));
        }
    }

    public static void syncToAll(MinecraftServer server) {
        if (server == null) return;
        invalidateCachedPayload();
        DataCatalogSyncPayload payload = captureCachedPayload();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection != null && player.connection.hasChannel(DataCatalogSyncPayload.TYPE)) {
                PacketDistributor.sendToPlayer(player, payload);
                syncRefineryRecipes(player);
            }
        }
    }

    public static void resetClientToBuiltins() {
        invalidateCachedPayload();
        ShipDefinitions.resetToBuiltins();
        EquipmentDefinitions.resetToBuiltins();
        WeaponCombatCatalog.resetToBuiltins();
        AircraftCombatCatalog.resetToBuiltins();
        RiggingMountLayout.resetDataLayouts();
        AbyssalShipSpecCatalog.resetClientVisualsToBuiltins();
        RiggingFitExceptions.resetToBuiltins();
        com.lex0v0.piranport.domain.npc.NpcCatalog.reset();
        com.lex0v0.piranport.domain.expedition.ExpeditionCatalog.clear();
        PortRefineryCatalog.clear();
        NpcNetworking.resetClientState();
        ExpeditionNetworking.resetClientState();
    }

    public static void resetAllOnServerStop() {
        resetClientToBuiltins();
        AbyssalShipSpecCatalog.resetToBuiltins();
        com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog.resetToBuiltins();
        com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog.resetToBuiltins();
    }
}
