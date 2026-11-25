package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

// 客户端离场驱逐单条外观、卸载世界清空外观、退服清空全部缓存，防止长会话累积或跨服残留。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ClientRiggingEvents {
    private ClientRiggingEvents() {}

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
