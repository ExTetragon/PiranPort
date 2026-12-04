package com.lex0v0.piranport.network;

import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.content.menu.EngineeringBureauMenu;
import com.lex0v0.piranport.content.menu.PortNpcMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcLedgerSyncPayload;
import com.lex0v0.piranport.network.payload.StarterPackSelectPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;

// 港务 NPC 与初始舰礼包网络通道（协议 "2"，由 PiranPort 在 Mod 总线显式注册）。
public final class NpcNetworking {
    public static final String PROTOCOL_VERSION = "2";

    private static volatile PlayerNpcLedgerData.Snapshot clientSnapshot = PlayerNpcLedgerData.Snapshot.EMPTY;
    private static volatile long clientSnapshotReceivedMillis = 0L;

    private NpcNetworking() {}

    public static PlayerNpcLedgerData.Snapshot clientSnapshot() {
        return clientSnapshot;
    }

    // 客户端实时倒计时秒数：结合上次服务端快照到达时刻平滑递减，打开界面期间每秒可见读秒减少。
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
                if (ctx.player() instanceof ServerPlayer sp) {
                    if (StarterShipPackItem.claimOption(sp, payload.hand(), payload.optionId())) {
                        sp.closeContainer();
                    }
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
    }

    public static void syncLedgerTo(ServerPlayer player, @Nullable AbstractPortNpcAnchorBlockEntity anchor) {
        if (player == null || player.connection == null) return;
        if (player.connection.getConnection() == null || player.connection.getConnection().channel() == null) return;
        if (!player.connection.hasChannel(PortNpcLedgerSyncPayload.TYPE)) return;
        AbstractPortNpcAnchorBlockEntity resolved = anchor;
        if (resolved == null && player.level() instanceof ServerLevel sl) {
            BlockPos openAnchor = null;
            if (player.containerMenu instanceof PortNpcMenu pm) {
                openAnchor = pm.anchorPos();
            } else if (player.containerMenu instanceof EngineeringBureauMenu em) {
                openAnchor = em.anchorPos();
            }
            if (openAnchor != null && sl.isLoaded(openAnchor)
                    && sl.getBlockEntity(openAnchor) instanceof AbstractPortNpcAnchorBlockEntity openBe) {
                resolved = openBe;
            }
        }
        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        int cdSec = 0;
        boolean alive = false;
        UUID uuid = new UUID(0L, 0L);
        ResourceLocation profileId = NpcCatalog.ELLA_PROFILE_ID;
        if (resolved != null && player.level() instanceof ServerLevel sl) {
            cdSec = resolved.remainingCooldownSeconds(sl);
            var npc = resolved.getManagedNpc();
            alive = npc != null;
            if (npc != null) {
                uuid = npc.getUUID();
            }
            profileId = resolved.profileId();
        }
        PacketDistributor.sendToPlayer(player, new PortNpcLedgerSyncPayload(
                ledger.toSnapshot(cdSec, alive, uuid, NpcCatalog.revision(), profileId)));
    }

    public static void sendAction(
            int containerId,
            PortNpcActionPayload.ActionType action,
            ResourceLocation entryId) {
        PacketDistributor.sendToServer(new PortNpcActionPayload(containerId, action, entryId));
    }

    public static void sendStarterPackSelect(InteractionHand hand, String optionId) {
        PacketDistributor.sendToServer(new StarterPackSelectPayload(hand, optionId));
    }
}
