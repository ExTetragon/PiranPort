package com.lex0v0.piranport.network;

import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.content.menu.ManufacturingMenu;
import com.lex0v0.piranport.content.menu.MachineFill;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.network.payload.MachineFillPayload;
import com.lex0v0.piranport.network.payload.ManufacturingActionPayload;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import net.minecraft.nbt.Tag;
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
            if (!(context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu) || menu.containerId != payload.containerId()) return;
            if (menu instanceof DevelopmentFactoryMenu && !validFactorySlots(payload)) return;
            menu.handleAction(payload.action(), payload.data());
        }));
        registrar.playToClient(ManufacturingSyncPayload.TYPE, ManufacturingSyncPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ManufacturingMenu<?, ?, ?> menu && menu.containerId == payload.containerId()) {
                menu.receiveState(payload.data());
            }
        }));
    }

    // 网络层检查菜单可表示的槽位，提交时再按当前核心的实际容量校验。
    private static boolean validFactorySlots(ManufacturingActionPayload payload) {
        boolean repair = payload.action() == DevelopmentFactoryMenu.ACTION_EXECUTE_REPAIR;
        if (!repair && payload.action() != DevelopmentFactoryMenu.ACTION_EXECUTE_DISMANTLE) return true;
        for (int slot : payload.data().getIntArray("ManualSlots")) {
            if (slot < 0 || slot >= DevelopmentFactoryMenu.MANUAL_REPAIR_COUNT) return false;
        }
        if (!repair) return true;
        var equipped = payload.data().getList("Equipped", Tag.TAG_COMPOUND);
        for (int i = 0; i < equipped.size(); i++) {
            var item = equipped.getCompound(i);
            int region = item.getByte("Region");
            int cap = region == RiggingRegion.WEAPONS.ordinal() ? DevelopmentFactoryMenu.MIRROR_WEAPON_COUNT
                    : region == RiggingRegion.EQUIPMENT.ordinal() ? DevelopmentFactoryMenu.MIRROR_EQUIP_COUNT : 0;
            int slot = item.getByte("Slot");
            if (slot < 0 || slot >= cap) return false;
        }
        return true;
    }

    public static void fill(ServerPlayer player, MachineFillPayload request) {
        var menu = player.containerMenu;
        if (menu.containerId != request.containerId() || player.isSpectator() || !menu.stillValid(player)) return;
        if (menu instanceof PortRefineryMenu refinery && refinery.blockEntity() != null
                && !ExpeditionNetworking.canOperateMachine(player, refinery.blockEntity().boundHarborId(), refinery.pos())) return;
        MachineFill.execute(player, request.target());
    }
}
