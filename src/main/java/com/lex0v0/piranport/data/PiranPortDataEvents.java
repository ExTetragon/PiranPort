package com.lex0v0.piranport.data;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.advancement.AdvancementLayout;
import com.lex0v0.piranport.network.DataCatalogNetworking;
import com.lex0v0.piranport.network.LootPreviewNetworking;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

// 注册服务端数据包加载器，并在登录/数据包重载同步时优先下发最新目录快照至客户端。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class PiranPortDataEvents {
    private PiranPortDataEvents() {}

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new ShipDataLoader());
        event.addListener(new EquipmentDataLoader());
        event.addListener(new RiggingMountDataLoader());
        event.addListener(new AbyssalShipDataLoader());
        event.addListener(new AbyssalFleetDataLoader());
        event.addListener(new RiggingFitExceptionDataLoader());
        event.addListener(new EngineeringNodeDataLoader());
        HarborCatalogDataLoaders.registerAll(event::addListener);
        event.addListener(new CoreTacticDataLoader());
        event.addListener(new SeaCampaignDataLoader());
        event.addListener(new ExpeditionDataLoader());
        event.addListener(new PortRefineryDataLoader());
        var advancements = event.getServerResources().getAdvancements();
        event.addListener((ResourceManagerReloadListener) manager -> AdvancementLayout.arrange(advancements.tree()));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) {
            DataCatalogNetworking.syncToPlayer(event.getPlayer());
            EngineeringAttributeApplier.reapply(event.getPlayer());
        } else if (event.getPlayerList() != null) {
            DataCatalogNetworking.syncToAll(event.getPlayerList().getServer());
            for (var sp : event.getPlayerList().getPlayers()) {
                EngineeringAttributeApplier.reapply(sp);
            }
        }
        LootPreviewNetworking.sync(event);
    }

    @SubscribeEvent
    public static void onTagsUpdated(net.neoforged.neoforge.event.TagsUpdatedEvent event) {
        if (event.getUpdateCause() == net.neoforged.neoforge.event.TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity.invalidateCompiledCatalog();
            DataCatalogNetworking.invalidateCachedPayload();
        }
    }

    // 集成服务端与专用服务端彻底停止后再复位目录至内置默认，防止单人登出期间提前改写仍在存盘的集成服务端快照。
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LootPreviewNetworking.invalidate();
        com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity.invalidateCompiledCatalog();
        DataCatalogNetworking.resetAllOnServerStop();
    }
}
