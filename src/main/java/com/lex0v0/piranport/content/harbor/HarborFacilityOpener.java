package com.lex0v0.piranport.content.harbor;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
import com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.content.menu.AdmiraltyMenu;
import com.lex0v0.piranport.content.menu.EngineeringBureauMenu;
import com.lex0v0.piranport.content.menu.HarborAcademyMenu;
import com.lex0v0.piranport.content.menu.HarborCanteenMenu;
import com.lex0v0.piranport.content.menu.HarborShopMenu;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 港区设施统一开窗与会话快照构造器：严守远程模式零区块强载（绝不调用 getBlockEntity）。
public final class HarborFacilityOpener {
    private HarborFacilityOpener() {}

    public static boolean openFacility(
            ServerPlayer player,
            HarborFacilityType facilityType,
            BlockPos anchorPos,
            @Nullable BlockPos admiraltyPos,
            boolean remoteMode) {
        if (player == null || facilityType == null || !facilityType.implemented()
                || !(player.level() instanceof ServerLevel sl)) {
            return false;
        }
        BlockPos safeAnchor = anchorPos != null ? anchorPos.immutable()
                : (admiraltyPos != null ? admiraltyPos.immutable() : player.blockPosition());
        BlockPos safeAdmiralty = admiraltyPos == null ? null : admiraltyPos.immutable();

        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ADMIRALTY_PROFILE_ID);

        Component title = Component.translatable(facilityType.titleKey());
        SimpleMenuProvider provider = new SimpleMenuProvider(
                (cid, inv, p) -> createMenu(facilityType, cid, inv, safeAnchor, safeAdmiralty, remoteMode),
                title);
        player.openMenu(provider, buf -> AbstractHarborFacilityMenu.writeOpenData(buf, safeAnchor, safeAdmiralty, remoteMode));
        NpcNetworking.syncLedgerTo(player, null);
        return true;
    }

    private static AbstractHarborFacilityMenu createMenu(
            HarborFacilityType type, int cid, net.minecraft.world.entity.player.Inventory inv,
            BlockPos anchorPos, @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        return switch (type) {
            case ADMIRALTY -> new AdmiraltyMenu(cid, inv, anchorPos, admiraltyPos, remoteMode);
            case SHOP -> new HarborShopMenu(cid, inv, anchorPos, admiraltyPos, remoteMode);
            case ENGINEERING -> new EngineeringBureauMenu(cid, inv, anchorPos, admiraltyPos, remoteMode);
            case CANTEEN -> new HarborCanteenMenu(cid, inv, anchorPos, admiraltyPos, remoteMode);
            case ACADEMY -> new HarborAcademyMenu(cid, inv, anchorPos, admiraltyPos, remoteMode);
        };
    }

    public static ResourceLocation profileIdFor(HarborFacilityType type) {
        return switch (type) {
            case ADMIRALTY -> NpcCatalog.ADMIRALTY_PROFILE_ID;
            case SHOP -> NpcCatalog.ELLA_PROFILE_ID;
            case ENGINEERING -> NpcCatalog.YUBARI_PROFILE_ID;
            case CANTEEN -> NpcCatalog.CANTEEN_PROFILE_ID;
            case ACADEMY -> NpcCatalog.VICTORY_PROFILE_ID;
        };
    }

    // 构造当前打开会话的港区快照：远程模式下严禁触发区块加载，完全从 Overworld SavedData 读取。
    public static HarborHubSnapshot buildHubSnapshot(
            ServerPlayer player,
            @Nullable BlockPos anchorPos,
            @Nullable BlockPos admiraltyPos,
            boolean remoteMode,
            @Nullable AbstractPortNpcAnchorBlockEntity explicitAnchor) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) {
            return HarborHubSnapshot.EMPTY;
        }
        int mask = 0;
        ResourceLocation secretaryShipId = null;
        String activeCuisineId = CanteenMath.DEFAULT_CUISINE_ID;
        boolean hasAdmiralty = false;
        BlockPos resolvedAdm = admiraltyPos;

        if (resolvedAdm != null && (remoteMode || sl.dimension() == Level.OVERWORLD)) {
            var recOpt = HarborRegistrySavedData.findRecord(sl, resolvedAdm);
            if (recOpt.isPresent()) {
                var rec = recOpt.get();
                hasAdmiralty = true;
                mask = rec.facilitiesMask();
                secretaryShipId = rec.secretaryShipId();
            }
        }
        if (!remoteMode) {
            AbstractPortNpcAnchorBlockEntity anchor = explicitAnchor;
            if (anchor == null && anchorPos != null) {
                var chunk = sl.getChunkSource().getChunkNow(anchorPos.getX() >> 4, anchorPos.getZ() >> 4);
                if (chunk != null && chunk.getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity loaded) {
                    anchor = loaded;
                }
            }
            if (anchor instanceof AdmiraltyBlockEntity admBe) {
                secretaryShipId = admBe.secretaryShipId();
                hasAdmiralty = true;
                resolvedAdm = admBe.getBlockPos();
                mask |= HarborFacilityType.ADMIRALTY.bitMask();
            } else if (anchor instanceof HarborCanteenBlockEntity canteenBe) {
                activeCuisineId = canteenBe.activeCuisineId();
            }
            if (anchor != null) {
                mask |= anchor.facilityType().bitMask();
            }
        }
        return new HarborHubSnapshot(
                hasAdmiralty,
                resolvedAdm != null ? resolvedAdm : BlockPos.ZERO,
                mask,
                secretaryShipId,
                activeCuisineId,
                remoteMode);
    }

    public static UUID resolveOpenNpcUuid(@Nullable AbstractPortNpcAnchorBlockEntity anchor) {
        if (anchor == null) return new UUID(0L, 0L);
        var npc = anchor.getManagedNpc();
        return npc != null ? npc.getUUID() : new UUID(0L, 0L);
    }
}
