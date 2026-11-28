package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.menu.CargoBridgeHost;
import com.lex0v0.piranport.menu.ManufacturingMenu;
import com.lex0v0.piranport.network.payload.ManufacturingActionPayload;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 船坞与开发工厂共用载荷，按窗口编号分发到当前菜单；统一面向 CargoBridgeHost 回发舰仓布局版本确认。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class ManufacturingNetworking {
    public static final String PROTOCOL_VERSION = "2";
    private ManufacturingNetworking() {}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToServer(ManufacturingActionPayload.TYPE, ManufacturingActionPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) menu.handleAction(payload.action(), payload.data());
        }));
        registrar.playToClient(ManufacturingSyncPayload.TYPE, ManufacturingSyncPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) {
                menu.receiveState(payload.data());
                if (menu instanceof CargoBridgeHost host) {
                    int ackRev = host.pollPendingLayoutAckRevision();
                    if (ackRev >= 0) {
                        CompoundTag ack = new CompoundTag();
                        ack.putInt("LayoutRev", ackRev);
                        PacketDistributor.sendToServer(new ManufacturingActionPayload(
                                payload.containerId(), CargoBridgeHost.ACTION_ACK_LAYOUT, ack));
                    }
                }
            }
        }));
    }
}
