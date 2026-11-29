package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.menu.RiggingMenu;
import com.lex0v0.piranport.network.payload.OpenRiggingMenuPayload;
import com.lex0v0.piranport.network.payload.RiggingMenuActionPayload;
import com.lex0v0.piranport.network.payload.RiggingMenuStatePayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 舰装界面菜单载荷注册与分发：通用路径不依赖客户端界面类，收到换核世代更新立即回发确认。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class RiggingMenuNetworking {
    private RiggingMenuNetworking() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PlayerRiggingNetworking.PROTOCOL_VERSION);
        registrar.playToServer(OpenRiggingMenuPayload.TYPE, OpenRiggingMenuPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        RiggingMenu.open(serverPlayer, RiggingMenu.Tab.fromOrdinal(payload.preferredTab()));
                    }
                }));
        registrar.playToServer(RiggingMenuActionPayload.TYPE, RiggingMenuActionPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer serverPlayer
                            && serverPlayer.containerMenu instanceof RiggingMenu menu
                            && menu.containerId == payload.containerId()) {
                        menu.handleAction(payload);
                    }
                }));
        registrar.playToClient(RiggingMenuStatePayload.TYPE, RiggingMenuStatePayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    var player = context.player();
                    if (player != null && player.containerMenu instanceof RiggingMenu menu
                            && menu.containerId == payload.containerId()) {
                        long localTick = player.level() != null ? player.level().getGameTime() : 0L;
                        ClientRiggingCache.updateSelfWithLocalClock(payload.summary(), localTick);
                        boolean needsAck = menu.applyClientState(payload);
                        if (needsAck) {
                            PacketDistributor.sendToServer(
                                    RiggingMenuActionPayload.ackCoreRevision(payload.containerId(), payload.coreRevision()));
                        }
                    }
                }));
    }

    public static void sendMenuState(ServerPlayer player, RiggingMenuStatePayload payload) {
        if (player == null || player.connection == null) return;
        if (player.connection.hasChannel(RiggingMenuStatePayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
