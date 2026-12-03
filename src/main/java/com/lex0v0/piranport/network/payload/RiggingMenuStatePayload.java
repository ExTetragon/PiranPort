package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 舰装界面下行控制态载荷：同步核心世代号、页签、策略锁掩码、10 格预热截止刻与轻量摘要，绝不携带 64 格大核心 NBT。
public record RiggingMenuStatePayload(
        int containerId,
        int coreRevision,
        boolean awaitingCoreAck,
        byte activeTab,
        boolean canReplaceOrExtractCore,
        byte regionWritableMask,
        boolean canDrainFuel,
        PlayerRiggingSummary.SelfSummary summary,
        List<Long> slotWarmupEndTicks,
        int minTransformFuelMb,
        int hotSwapWarmupTicks,
        int aircraftRefuelReserveMb) implements CustomPacketPayload {
    public static final List<Long> ZERO_WARMUPS = Collections.nCopies(PlayerRiggingData.TOTAL_WARMUP_SLOTS, 0L);

    public RiggingMenuStatePayload {
        slotWarmupEndTicks = normalizeWarmups(slotWarmupEndTicks);
        minTransformFuelMb = Math.max(0, minTransformFuelMb);
        hotSwapWarmupTicks = Math.max(0, hotSwapWarmupTicks);
        aircraftRefuelReserveMb = Math.max(0, aircraftRefuelReserveMb);
    }

    public RiggingMenuStatePayload(int containerId, int coreRevision, boolean awaitingCoreAck, byte activeTab,
                                   boolean canReplaceOrExtractCore, byte regionWritableMask, boolean canDrainFuel,
                                   PlayerRiggingSummary.SelfSummary summary) {
        this(containerId, coreRevision, awaitingCoreAck, activeTab, canReplaceOrExtractCore, regionWritableMask,
                canDrainFuel, summary, ZERO_WARMUPS, 100, 80, 0);
    }

    public static List<Long> fromArray(long[] array) {
        if (array == null || array.length == 0) return ZERO_WARMUPS;
        List<Long> list = new ArrayList<>(PlayerRiggingData.TOTAL_WARMUP_SLOTS);
        for (int i = 0; i < PlayerRiggingData.TOTAL_WARMUP_SLOTS; i++) {
            list.add(i < array.length ? Math.max(0L, array[i]) : 0L);
        }
        return List.copyOf(list);
    }

    public boolean sameStateIgnoringClock(RiggingMenuStatePayload other) {
        if (this == other) return true;
        if (other == null) return false;
        if (containerId != other.containerId
                || coreRevision != other.coreRevision
                || awaitingCoreAck != other.awaitingCoreAck
                || activeTab != other.activeTab
                || canReplaceOrExtractCore != other.canReplaceOrExtractCore
                || regionWritableMask != other.regionWritableMask
                || canDrainFuel != other.canDrainFuel
                || minTransformFuelMb != other.minTransformFuelMb
                || hotSwapWarmupTicks != other.hotSwapWarmupTicks
                || aircraftRefuelReserveMb != other.aircraftRefuelReserveMb
                || !slotWarmupEndTicks.equals(other.slotWarmupEndTicks)) {
            return false;
        }
        return summary.sameStateIgnoringClock(other.summary);
    }

    public boolean hasActiveMenuTimers() {
        long now = summary.serverOverworldTick();
        if (summary.cooldownEndTick() > now
                || summary.quickRepairCooldownEndTick() > now
                || summary.damageControlCooldownEndTick() > now) {
            return true;
        }
        for (Long end : slotWarmupEndTicks) {
            if (end != null && end > now) return true;
        }
        for (Long end : summary.secondaryReloadEndTicks()) {
            if (end != null && end > now) return true;
        }
        return false;
    }

    private static List<Long> normalizeWarmups(List<Long> input) {
        if (input == null || input.isEmpty() || input == ZERO_WARMUPS) return ZERO_WARMUPS;
        if (input.size() == PlayerRiggingData.TOTAL_WARMUP_SLOTS) {
            boolean allClean = true;
            for (int i = 0; i < PlayerRiggingData.TOTAL_WARMUP_SLOTS; i++) {
                Long v = input.get(i);
                if (v == null || v < 0L) {
                    allClean = false;
                    break;
                }
            }
            if (allClean) return List.copyOf(input);
        }
        List<Long> list = new ArrayList<>(PlayerRiggingData.TOTAL_WARMUP_SLOTS);
        for (int i = 0; i < PlayerRiggingData.TOTAL_WARMUP_SLOTS; i++) {
            Long v = i < input.size() ? input.get(i) : 0L;
            list.add(v != null && v > 0L ? v : 0L);
        }
        return List.copyOf(list);
    }

    public static final Type<RiggingMenuStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_menu_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingMenuStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingMenuStatePayload decode(RegistryFriendlyByteBuf buf) {
            int containerId = buf.readVarInt();
            int coreRevision = buf.readVarInt();
            boolean awaitingAck = buf.readBoolean();
            byte activeTab = buf.readByte();
            boolean canModifyCore = buf.readBoolean();
            byte regionMask = buf.readByte();
            boolean canDrain = buf.readBoolean();
            var summary = RiggingSelfSyncPayload.STREAM_CODEC.decode(buf).summary();
            List<Long> warmups = new ArrayList<>(PlayerRiggingData.TOTAL_WARMUP_SLOTS);
            for (int i = 0; i < PlayerRiggingData.TOTAL_WARMUP_SLOTS; i++) {
                warmups.add(Math.max(0L, buf.readVarLong()));
            }
            int minFuel = buf.readVarInt();
            int warmupTicks = buf.readVarInt();
            int reserveMb = buf.readVarInt();
            return new RiggingMenuStatePayload(containerId, coreRevision, awaitingAck, activeTab,
                    canModifyCore, regionMask, canDrain, summary, warmups, minFuel, warmupTicks, reserveMb);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingMenuStatePayload payload) {
            buf.writeVarInt(payload.containerId);
            buf.writeVarInt(payload.coreRevision);
            buf.writeBoolean(payload.awaitingCoreAck);
            buf.writeByte(payload.activeTab);
            buf.writeBoolean(payload.canReplaceOrExtractCore);
            buf.writeByte(payload.regionWritableMask);
            buf.writeBoolean(payload.canDrainFuel);
            RiggingSelfSyncPayload.STREAM_CODEC.encode(buf, new RiggingSelfSyncPayload(payload.summary));
            for (int i = 0; i < PlayerRiggingData.TOTAL_WARMUP_SLOTS; i++) {
                buf.writeVarLong(payload.slotWarmupEndTicks.get(i));
            }
            buf.writeVarInt(payload.minTransformFuelMb);
            buf.writeVarInt(payload.hotSwapWarmupTicks);
            buf.writeVarInt(payload.aircraftRefuelReserveMb);
        }
    };

    @Override
    public Type<RiggingMenuStatePayload> type() {
        return TYPE;
    }
}
