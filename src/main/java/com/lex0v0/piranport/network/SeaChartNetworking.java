package com.lex0v0.piranport.network;

import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 0.3.3 / 0.3.4 / 0.4.0 海图定位仪独立 S2C 通道（由 PiranPort 在 Mod 总线显式注册；协议 "3" 新增深海维度活跃传送门 POI 与预留战役/决战标点枚举）。
public final class SeaChartNetworking {
    public static final String PROTOCOL_VERSION = "3";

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
