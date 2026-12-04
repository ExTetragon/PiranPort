package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.payload.DataCatalogSyncPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 数据化目录独立同步通道（协议 "3"，由 PiranPort 在 Mod 总线显式注册）：玩家登录与重载同步最新快照（含星级、NPC 多成本与工程局科技树目录），登出还原内置默认。
public final class DataCatalogNetworking {
    public static final String PROTOCOL_VERSION = "3";

    private DataCatalogNetworking() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(DataCatalogSyncPayload.TYPE, DataCatalogSyncPayload.STREAM_CODEC, (payload, context) -> {
            // 单人本地内存连接与集成服务端共享同一目录快照，避免客户端线程重复覆写制造跨线程竞态。
            if (context.connection().isMemoryConnection()) {
                return;
            }
            context.enqueueWork(() -> {
                payload.applyToLocalCatalogs();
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
        PacketDistributor.sendToPlayer(player, DataCatalogSyncPayload.captureCurrent());
    }

    public static void syncToAll(MinecraftServer server) {
        if (server == null) return;
        DataCatalogSyncPayload payload = DataCatalogSyncPayload.captureCurrent();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection != null && player.connection.hasChannel(DataCatalogSyncPayload.TYPE)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    public static void resetClientToBuiltins() {
        ShipDefinitions.resetToBuiltins();
        EquipmentDefinitions.resetToBuiltins();
        WeaponCombatCatalog.resetToBuiltins();
        AircraftCombatCatalog.resetToBuiltins();
        RiggingMountLayout.resetDataLayouts();
        AbyssalShipSpecCatalog.resetToBuiltins();
        RiggingFitExceptions.resetToBuiltins();
        com.lex0v0.piranport.domain.npc.NpcCatalog.reset();
        NpcNetworking.resetClientState();
    }
}
