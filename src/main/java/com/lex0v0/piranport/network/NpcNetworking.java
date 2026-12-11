package com.lex0v0.piranport.network;

import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.harbor.HarborFacilityOpener;
import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.payload.DeregisterHarborPayload;
import com.lex0v0.piranport.network.payload.OpenHarborDeregisterConfirmPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcLedgerSyncPayload;
import com.lex0v0.piranport.network.payload.RenameHarborPayload;
import com.lex0v0.piranport.network.payload.StarterPackSelectPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;

// 港区 NPC、中枢切换、基建改名/注销、公共食堂与初始舰礼包网络通道（协议 "8"，由 PiranPort 在 Mod 总线显式注册）。
public final class NpcNetworking {
    public static final String PROTOCOL_VERSION = "8";

    private static volatile PlayerNpcLedgerData.Snapshot clientSnapshot = PlayerNpcLedgerData.Snapshot.EMPTY;
    private static volatile long clientSnapshotReceivedMillis = 0L;
    private static volatile @Nullable Consumer<OpenHarborDeregisterConfirmPayload> clientDeregisterPromptHandler;

    private NpcNetworking() {}

    public static void setClientDeregisterPromptHandler(
            @Nullable Consumer<OpenHarborDeregisterConfirmPayload> handler) {
        clientDeregisterPromptHandler = handler;
    }

    public static PlayerNpcLedgerData.Snapshot clientSnapshot() {
        return clientSnapshot;
    }

    public static int liveClientCooldownSeconds() {
        int base = clientSnapshot.anchorCooldownSeconds();
        if (base <= 0) return 0;
        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - clientSnapshotReceivedMillis) / 1000L);
        return (int) Math.max(0L, base - elapsedSec);
    }

    public static void resetClientState() {
        clientSnapshot = PlayerNpcLedgerData.Snapshot.EMPTY;
        clientSnapshotReceivedMillis = 0L;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToServer(PortNpcActionPayload.TYPE, PortNpcActionPayload.STREAM_CODEC, (payload, ctx) -> {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp) {
                    NpcTransactionService.handleAction(sp, payload);
                }
            });
        });
        registrar.playToServer(StarterPackSelectPayload.TYPE, StarterPackSelectPayload.STREAM_CODEC, (payload, ctx) -> {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp
                        && !sp.isSpectator()
                        && sp.isAlive()
                        && sp.containerMenu instanceof com.lex0v0.piranport.content.menu.StarterShipPackMenu sm
                        && sm.hand() == payload.hand()
                        && sm.stillValid(sp)) {
                    if (StarterShipPackItem.claimOption(sp, payload.hand(), payload.optionId())) {
                        sp.closeContainer();
                    }
                }
            });
        });
        registrar.playToServer(DeregisterHarborPayload.TYPE, DeregisterHarborPayload.STREAM_CODEC, (payload, ctx) -> {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp) {
                    NpcTransactionService.handleDeregisterHarbor(sp, payload.harborId());
                }
            });
        });
        registrar.playToServer(RenameHarborPayload.TYPE, RenameHarborPayload.STREAM_CODEC, (payload, ctx) -> {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp) {
                    NpcTransactionService.handleRenameHarbor(sp, payload.containerId(), payload.name());
                }
            });
        });
        registrar.playToClient(PortNpcLedgerSyncPayload.TYPE, PortNpcLedgerSyncPayload.STREAM_CODEC, (payload, ctx) -> {
            ctx.enqueueWork(() -> {
                clientSnapshot = payload.snapshot() == null
                        ? PlayerNpcLedgerData.Snapshot.EMPTY
                        : payload.snapshot();
                clientSnapshotReceivedMillis = System.currentTimeMillis();
            });
        });
        registrar.playToClient(OpenHarborDeregisterConfirmPayload.TYPE,
                OpenHarborDeregisterConfirmPayload.STREAM_CODEC, (payload, ctx) -> {
            ctx.enqueueWork(() -> {
                Consumer<OpenHarborDeregisterConfirmPayload> handler = clientDeregisterPromptHandler;
                if (handler != null) {
                    handler.accept(payload);
                }
            });
        });
    }

    public static void syncLedgerTo(ServerPlayer player, @Nullable AbstractPortNpcAnchorBlockEntity anchor) {
        if (player == null || player.connection == null) return;
        if (player.connection.getConnection() == null || player.connection.getConnection().channel() == null) return;
        if (!player.connection.hasChannel(PortNpcLedgerSyncPayload.TYPE)) return;

        AbstractPortNpcAnchorBlockEntity resolved = anchor;
        BlockPos menuAnchorPos = null;
        BlockPos menuAdmiraltyPos = null;
        boolean remoteMode = false;
        int selectedCanteenIndex = 0;
        ResourceLocation profileId = NpcCatalog.ADMIRALTY_PROFILE_ID;

        if (player.containerMenu instanceof AbstractHarborFacilityMenu hm) {
            menuAnchorPos = hm.anchorPos();
            menuAdmiraltyPos = hm.admiraltyPos();
            remoteMode = hm.remoteMode();
            selectedCanteenIndex = hm.selectedCanteenIndex();
            profileId = HarborFacilityOpener.profileIdFor(hm.facilityType());
            if (!remoteMode && resolved == null && player.level() instanceof ServerLevel sl
                    && sl.isLoaded(menuAnchorPos)
                    && sl.getBlockEntity(menuAnchorPos) instanceof AbstractPortNpcAnchorBlockEntity openBe
                    && openBe.facilityType() == hm.facilityType()) {
                resolved = openBe;
            }
        }
        if (resolved != null) {
            profileId = resolved.profileId();
        }

        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        int cdSec = 0;
        boolean alive = false;
        UUID uuid = new UUID(0L, 0L);
        if (!remoteMode && resolved != null && player.level() instanceof ServerLevel sl) {
            cdSec = resolved.remainingCooldownSeconds(sl);
            var npc = resolved.getManagedNpc();
            alive = npc != null;
            if (npc != null) {
                uuid = npc.getUUID();
            }
        }
        HarborHubSnapshot hub = HarborFacilityOpener.buildHubSnapshot(
                player, menuAnchorPos, menuAdmiraltyPos, remoteMode, remoteMode ? null : resolved, selectedCanteenIndex);
        if (player.containerMenu instanceof AbstractHarborFacilityMenu hm) {
            hm.markCargoCountsSynced(hub.cargoItemCounts());
        }
        PacketDistributor.sendToPlayer(player, new PortNpcLedgerSyncPayload(
                ledger.toSnapshot(cdSec, alive, uuid, NpcCatalog.revision(), profileId, hub)));
    }

    public static void sendDeregisterPrompt(ServerPlayer player, OpenHarborDeregisterConfirmPayload payload) {
        if (player == null || player.connection == null) return;
        if (player.connection.getConnection() == null || player.connection.getConnection().channel() == null) return;
        if (!player.connection.hasChannel(OpenHarborDeregisterConfirmPayload.TYPE)) return;
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void sendDeregisterHarbor(UUID harborId) {
        if (harborId != null) {
            PacketDistributor.sendToServer(new DeregisterHarborPayload(harborId));
        }
    }

    public static void sendRenameHarbor(int containerId, String name) {
        PacketDistributor.sendToServer(new RenameHarborPayload(containerId, name));
    }

    public static void sendAction(
            int containerId,
            PortNpcActionPayload.ActionType action,
            ResourceLocation entryId) {
        sendAction(containerId, action, entryId, 1);
    }

    public static void sendAction(
            int containerId,
            PortNpcActionPayload.ActionType action,
            ResourceLocation entryId,
            int amount) {
        PacketDistributor.sendToServer(new PortNpcActionPayload(containerId, action, entryId, amount));
    }

    public static void sendStarterPackSelect(InteractionHand hand, String optionId) {
        PacketDistributor.sendToServer(new StarterPackSelectPayload(hand, optionId));
    }
}
