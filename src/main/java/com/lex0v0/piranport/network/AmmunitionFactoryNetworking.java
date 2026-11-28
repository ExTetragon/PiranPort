package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.menu.AmmunitionFactoryMenu;
import com.lex0v0.piranport.menu.CargoBridgeHost;
import com.lex0v0.piranport.network.payload.AmmunitionFactoryActionPayload;
import com.lex0v0.piranport.network.payload.AmmunitionFactorySyncPayload;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 弹药生产线独立通道：复用 CargoBridgeHost 布局版本确认契约，不污染舰装协议。
@EventBusSubscriber(modid = PiranPort.MODID)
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
                int ackRev = m.pollPendingLayoutAckRevision();
                if (ackRev >= 0) {
                    CompoundTag ack = new CompoundTag();
                    ack.putInt("LayoutRev", ackRev);
                    PacketDistributor.sendToServer(new AmmunitionFactoryActionPayload(
                            p.containerId(), CargoBridgeHost.ACTION_ACK_LAYOUT, ack));
                }
            }
        }));
    }
}
