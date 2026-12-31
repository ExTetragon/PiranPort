package com.lex0v0.piranport.network;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.loot.LootPreview;
import com.lex0v0.piranport.content.loot.ServerLootPreview;
import com.lex0v0.piranport.network.payload.LootPreviewPayload;
import com.lex0v0.piranport.util.ModLog;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class LootPreviewNetworking {
    private static BiConsumer<Connection, LootPreviewPayload> client = (connection, packet) -> {};
    private static List<LootPreviewPayload> cached;
    private static boolean coresEnabled;
    private static long generation;

    private LootPreviewNetworking() {}

    public static void setClientObserver(BiConsumer<Connection, LootPreviewPayload> observer) {
        client = observer;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(LootPreviewPayload.TYPE, LootPreviewPayload.STREAM_CODEC,
                (packet, context) -> client.accept(context.connection(), packet));
    }

    public static void invalidate() { cached = null; }

    public static void sync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) invalidate();
        event.getRelevantPlayers().forEach(LootPreviewNetworking::send);
    }

    public static void onConfigReload(ModConfigEvent.Reloading event) {
        var config = event.getConfig();
        if (config.getType() != ModConfig.Type.COMMON || !PiranPort.MODID.equals(config.getModId())) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) server.execute(() -> {
            if (coresEnabled != Config.ENABLE_CORE_LOOT_DROPS.get()) {
                server.getPlayerList().getPlayers().forEach(LootPreviewNetworking::send);
            }
        });
    }

    private static void send(ServerPlayer player) {
        if (!player.connection.hasChannel(LootPreviewPayload.TYPE)) return;
        for (var packet : packets(player.server)) PacketDistributor.sendToPlayer(player, packet);
    }

    private static List<LootPreviewPayload> packets(MinecraftServer server) {
        boolean enabled = Config.ENABLE_CORE_LOOT_DROPS.get();
        if (cached == null || enabled != coresEnabled) {
            coresEnabled = enabled;
            generation++;
            try {
                var preview = ServerLootPreview.capture(server);
                cached = LootPreviewPayload.split(generation, preview, server.registryAccess());
            } catch (RuntimeException e) {
                // 无法展示的第三方表或超限数据不能阻塞玩家登录，也不能沿用上一批概率。
                ModLog.warn(ModLog.Event.DATA_CATALOG, "action", "loot_preview_sync", "error", e.toString());
                cached = LootPreviewPayload.split(generation, LootPreview.EMPTY, server.registryAccess());
            }
        }
        return cached;
    }
}
