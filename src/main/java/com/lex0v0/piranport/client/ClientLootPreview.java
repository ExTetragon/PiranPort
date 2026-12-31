package com.lex0v0.piranport.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.loot.LootPreview;
import com.lex0v0.piranport.network.payload.LootPreviewPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ClientLootPreview {
    private static Connection connection;
    private static LootPreviewPayload.Receiver receiver;
    private static LootPreview current = LootPreview.EMPTY;
    private static Runnable listener;
    private static boolean changed;

    private ClientLootPreview() {}

    public static void receive(Connection source, LootPreviewPayload part) {
        var active = Minecraft.getInstance().getConnection();
        if (active == null || active.getConnection() != source) return;
        if (connection != source) {
            connection = source;
            receiver = new LootPreviewPayload.Receiver();
            current = LootPreview.EMPTY;
        }
        var preview = receiver.accept(part, active.registryAccess());
        if (preview != null) {
            current = preview;
            changed = true;
        }
    }

    public static LootPreview current() {
        var active = Minecraft.getInstance().getConnection();
        return active != null && active.getConnection() == connection ? current : LootPreview.EMPTY;
    }

    public static void onChange(Runnable callback) { listener = callback; }

    // 正常重载会先收预览、再收到标签和配方并重建 JEI。晚到的数据在客户端主线程补更新。
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (changed && listener != null) {
            changed = false;
            listener.run();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        connection = null;
        receiver = null;
        current = LootPreview.EMPTY;
        changed = false;
    }
}
