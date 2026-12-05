package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 服务端 → 客户端：按需同步当前玩家的港务权益账本、餐厅储备点/营业等级与当前港区会话快照。
public record PortNpcLedgerSyncPayload(PlayerNpcLedgerData.Snapshot snapshot) implements CustomPacketPayload {
    public static final int MAX_MAP_ENTRIES = 1024;
    public static final int MAX_STRING_SET = 256;
    public static final int MAX_ID_SET = 256;
    public static final int MAX_COMMISSIONS = 64;

    public static final Type<PortNpcLedgerSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_npc_ledger_sync"));

    public static final StreamCodec<FriendlyByteBuf, PortNpcLedgerSyncPayload> STREAM_CODEC =
            StreamCodec.of(PortNpcLedgerSyncPayload::encode, PortNpcLedgerSyncPayload::decode);

    private static void encode(FriendlyByteBuf buf, PortNpcLedgerSyncPayload payload) {
        PlayerNpcLedgerData.Snapshot s = payload.snapshot == null ? PlayerNpcLedgerData.Snapshot.EMPTY : payload.snapshot;
        buf.writeBoolean(s.starterPackGranted());
        writeIntMap(buf, s.lifetimeCounts());
        buf.writeVarInt(s.claimedExclusiveGroups().size());
        for (String g : s.claimedExclusiveGroups()) buf.writeUtf(g, 128);
        buf.writeVarLong(s.activeDailyCycleIndex());
        writeIntMap(buf, s.dailyTradeCounts());
        writeCommissionList(buf, s.dailyCommissions());
        buf.writeVarLong(s.activeWeeklyCycleIndex());
        writeIntMap(buf, s.weeklyTradeCounts());
        writeCommissionList(buf, s.weeklyCommissions());
        buf.writeVarInt(s.totalCommissionsCompleted());
        buf.writeVarInt(s.unlockedBriefings().size());
        for (ResourceLocation b : s.unlockedBriefings()) buf.writeResourceLocation(b);
        buf.writeVarInt(s.anchorCooldownSeconds());
        buf.writeBoolean(s.npcAlive());
        UUIDUtil.STREAM_CODEC.encode(buf, s.npcInstanceUuid() == null ? new UUID(0L, 0L) : s.npcInstanceUuid());
        buf.writeVarLong(s.catalogRevision());
        writeIntMap(buf, s.engineeringLevels());
        buf.writeResourceLocation(s.anchorProfileId());
        buf.writeVarInt(s.canteenSupplyPoints());
        buf.writeVarInt(s.canteenCuisineXp().size());
        for (var e : s.canteenCuisineXp().entrySet()) {
            buf.writeUtf(e.getKey(), 64);
            buf.writeVarInt(e.getValue());
        }
        HarborHubSnapshot hub = s.harbor();
        buf.writeBoolean(hub.hasAdmiralty());
        buf.writeBlockPos(hub.admiraltyPos());
        buf.writeVarInt(hub.facilitiesMask());
        buf.writeBoolean(hub.secretaryShipId() != null);
        if (hub.secretaryShipId() != null) {
            buf.writeResourceLocation(hub.secretaryShipId());
        }
        buf.writeUtf(hub.activeCuisineId(), 64);
        buf.writeBoolean(hub.remoteMode());
        buf.writeBoolean(s.abyssalCampaignRelayClaimed());
    }

    private static PortNpcLedgerSyncPayload decode(FriendlyByteBuf buf) {
        boolean starterGranted = buf.readBoolean();
        Map<ResourceLocation, Integer> lifetime = readIntMap(buf);
        int groupCount = readExactBoundedCount(buf, "claimed_exclusive_groups", MAX_STRING_SET);
        Set<String> groups = new LinkedHashSet<>();
        for (int i = 0; i < groupCount; i++) groups.add(buf.readUtf(128));
        long dailyIdx = buf.readVarLong();
        Map<ResourceLocation, Integer> dailyTrades = readIntMap(buf);
        List<PlayerNpcLedgerData.CommissionSlotState> dailyComm = readCommissionList(buf);
        long weeklyIdx = buf.readVarLong();
        Map<ResourceLocation, Integer> weeklyTrades = readIntMap(buf);
        List<PlayerNpcLedgerData.CommissionSlotState> weeklyComm = readCommissionList(buf);
        int totalComm = buf.readVarInt();
        int briefCount = readExactBoundedCount(buf, "unlocked_briefings", MAX_ID_SET);
        Set<ResourceLocation> briefings = new LinkedHashSet<>();
        for (int i = 0; i < briefCount; i++) briefings.add(buf.readResourceLocation());
        int cdSec = buf.readVarInt();
        boolean npcAlive = buf.readBoolean();
        UUID npcUuid = UUIDUtil.STREAM_CODEC.decode(buf);
        long rev = buf.readVarLong();
        Map<ResourceLocation, Integer> engLevels = readIntMap(buf);
        ResourceLocation anchorProfileId = buf.readResourceLocation();
        int supplyPoints = buf.readVarInt();
        int cuisineXpCount = readExactBoundedCount(buf, "canteen_cuisine_xp", MAX_STRING_SET);
        Map<String, Integer> cuisineXp = new LinkedHashMap<>(cuisineXpCount);
        for (int i = 0; i < cuisineXpCount; i++) {
            cuisineXp.put(buf.readUtf(64), buf.readVarInt());
        }
        boolean hasAdm = buf.readBoolean();
        BlockPos admPos = buf.readBlockPos();
        int mask = buf.readVarInt();
        ResourceLocation secShip = buf.readBoolean() ? buf.readResourceLocation() : null;
        String activeCuisine = buf.readUtf(64);
        boolean remote = buf.readBoolean();
        boolean abyssalCampaignRelayClaimed = buf.readBoolean();
        HarborHubSnapshot hub = new HarborHubSnapshot(hasAdm, admPos, mask, secShip, activeCuisine, remote);
        return new PortNpcLedgerSyncPayload(new PlayerNpcLedgerData.Snapshot(
                starterGranted, lifetime, groups,
                dailyIdx, dailyTrades, dailyComm,
                weeklyIdx, weeklyTrades, weeklyComm,
                totalComm, briefings, cdSec, npcAlive, npcUuid, rev, engLevels, anchorProfileId,
                supplyPoints, cuisineXp, hub, abyssalCampaignRelayClaimed));
    }

    private static int readExactBoundedCount(FriendlyByteBuf buf, String field, int max) {
        int n = buf.readVarInt();
        if (n < 0 || n > max) {
            throw new IllegalArgumentException("Invalid " + field + " count: " + n + " (max " + max + ")");
        }
        return n;
    }

    private static void writeIntMap(FriendlyByteBuf buf, Map<ResourceLocation, Integer> map) {
        buf.writeVarInt(map.size());
        for (var e : map.entrySet()) {
            buf.writeResourceLocation(e.getKey());
            buf.writeVarInt(e.getValue());
        }
    }

    private static Map<ResourceLocation, Integer> readIntMap(FriendlyByteBuf buf) {
        int n = readExactBoundedCount(buf, "int_map", MAX_MAP_ENTRIES);
        Map<ResourceLocation, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            map.put(buf.readResourceLocation(), buf.readVarInt());
        }
        return Map.copyOf(map);
    }

    private static void writeCommissionList(FriendlyByteBuf buf, List<PlayerNpcLedgerData.CommissionSlotState> list) {
        buf.writeVarInt(list.size());
        for (var state : list) {
            PlayerNpcLedgerData.CommissionSlotState.STREAM_CODEC.encode(buf, state);
        }
    }

    private static List<PlayerNpcLedgerData.CommissionSlotState> readCommissionList(FriendlyByteBuf buf) {
        int n = readExactBoundedCount(buf, "commissions", MAX_COMMISSIONS);
        List<PlayerNpcLedgerData.CommissionSlotState> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(PlayerNpcLedgerData.CommissionSlotState.STREAM_CODEC.decode(buf));
        }
        return List.copyOf(list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
