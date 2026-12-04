package com.lex0v0.piranport.network;

import com.lex0v0.piranport.content.menu.AmmunitionFactoryMenu;
import com.lex0v0.piranport.network.payload.AmmunitionFactoryActionPayload;
import com.lex0v0.piranport.network.payload.AmmunitionFactorySyncPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 弹药生产线独立通道（由 PiranPort 在 Mod 总线显式注册）。
public final class AmmunitionFactoryNetworking {
    public static final String PROTOCOL_VERSION = "2";
    private AmmunitionFactoryNetworking() {}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar(PROTOCOL_VERSION);
        r.playToServer(AmmunitionFactoryActionPayload.TYPE, AmmunitionFactoryActionPayload.STREAM_CODEC, (p, c) -> c.enqueueWork(() -> {
            if (c.player().containerMenu instanceof AmmunitionFactoryMenu m && m.containerId == p.containerId()) {
                m.handleAction(p.action(), p.data());
            }
        }));
        r.playToClient(AmmunitionFactorySyncPayload.TYPE, AmmunitionFactorySyncPayload.STREAM_CODEC, (p, c) -> c.enqueueWork(() -> {
            if (c.player().containerMenu instanceof AmmunitionFactoryMenu m && m.containerId == p.containerId()) {
                m.receiveState(p.state(), p.browse());
            }
        }));
    }
}
