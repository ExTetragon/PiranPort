package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.network.payload.OpenRiggingMenuPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

// 客户端离场/退服缓存清理与无界面快捷键打开舰装界面监听。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ClientRiggingEvents {
    private ClientRiggingEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (ModClientEvents.OPEN_RIGGING_KEY.consumeClick()) {
            if (mc.screen == null && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()) {
                PacketDistributor.sendToServer(new OpenRiggingMenuPayload(ClientRiggingCache.lastMenuTab()));
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            ClientRiggingCache.removeAppearance(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ClientRiggingCache.clearAppearances();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientRiggingCache.clear();
    }
}
