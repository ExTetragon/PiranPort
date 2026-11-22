package com.lex0v0.piranport.network;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.menu.ManufacturingMenu;
import com.lex0v0.piranport.network.payload.ManufacturingActionPayload;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 船坞与开发工厂共用载荷，按窗口编号分发到当前菜单；两端只依赖通用菜单，不在专服加载渲染类。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class ManufacturingNetworking {
    private ManufacturingNetworking() {}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(ManufacturingActionPayload.TYPE, ManufacturingActionPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) menu.handleAction(payload.action(), payload.data());
        }));
        registrar.playToClient(ManufacturingSyncPayload.TYPE, ManufacturingSyncPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) menu.receiveState(payload.data());
        }));
    }
}
