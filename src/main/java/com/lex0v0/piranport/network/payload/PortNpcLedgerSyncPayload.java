package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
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
            RecordStreamCodec.ofFriendly(PlayerNpcLedgerData.Snapshot.class, MAX_MAP_ENTRIES, 128).map(
                    PortNpcLedgerSyncPayload::fromDecoded,
                    p -> p.snapshot == null ? PlayerNpcLedgerData.Snapshot.EMPTY : p.snapshot);

    private static PortNpcLedgerSyncPayload fromDecoded(PlayerNpcLedgerData.Snapshot s) {
        if (s.claimedExclusiveGroups().size() > MAX_STRING_SET
                || s.dailyCommissions().size() > MAX_COMMISSIONS
                || s.weeklyCommissions().size() > MAX_COMMISSIONS
                || s.unlockedBriefings().size() > MAX_ID_SET
                || s.harbor().activeCanteenCuisineXp().size() > MAX_STRING_SET
                || s.harbor().canteens().size() > HarborInfrastructureMath.MAX_BOUND_CANTEENS
                || s.harbor().cargoItemCounts().size() > MAX_ID_SET) {
            throw new IllegalArgumentException("Port NPC ledger snapshot collection exceeds limit");
        }
        return new PortNpcLedgerSyncPayload(s);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
