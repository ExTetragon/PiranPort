package com.lex0v0.piranport.network;

import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 0.3.3 / 0.3.4 海图定位仪独立 S2C 通道（由 PiranPort 在 Mod 总线显式注册；协议 "2" 升级至 128x128 2-bit 地形格）。
public final class SeaChartNetworking {
    public static final String PROTOCOL_VERSION = "2";

    private SeaChartNetworking() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(
                SeaChartSyncPayload.TYPE,
                SeaChartSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> SeaChartClientState.update(payload)));
    }

    public static void sendSnapshot(ServerPlayer player, SeaChartSyncPayload payload) {
        if (player == null || player.connection == null || !player.connection.hasChannel(SeaChartSyncPayload.TYPE)) {
            return;
        }
        PacketDistributor.sendToPlayer(player, payload);
    }
}
