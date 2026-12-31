package com.lex0v0.piranport.network;

import com.lex0v0.piranport.content.menu.ManufacturingMenu;
import com.lex0v0.piranport.content.menu.MachineFill;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.network.payload.MachineFillPayload;
import com.lex0v0.piranport.network.payload.ManufacturingActionPayload;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// 船坞与开发工厂共用载荷（由 PiranPort 在 Mod 总线显式注册），按窗口编号分发到当前菜单。
public final class ManufacturingNetworking {
    public static final String PROTOCOL_VERSION = "3";
    private ManufacturingNetworking() {}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(MachineFillPayload.TYPE, MachineFillPayload.STREAM_CODEC,
                (request, context) -> fill((ServerPlayer) context.player(), request));
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToServer(ManufacturingActionPayload.TYPE, ManufacturingActionPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) menu.handleAction(payload.action(), payload.data());
        }));
        registrar.playToClient(ManufacturingSyncPayload.TYPE, ManufacturingSyncPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) {
                menu.receiveState(payload.data());
            }
        }));
    }

    public static void fill(ServerPlayer player, MachineFillPayload request) {
        var menu = player.containerMenu;
        if (menu.containerId != request.containerId() || player.isSpectator() || !menu.stillValid(player)) return;
        if (menu instanceof PortRefineryMenu refinery && refinery.blockEntity() != null
                && !ExpeditionNetworking.canOperateMachine(player, refinery.blockEntity().boundHarborId(), refinery.pos())) return;
        MachineFill.execute(player, request.target());
    }
}
