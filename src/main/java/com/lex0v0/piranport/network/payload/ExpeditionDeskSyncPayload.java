package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ExpeditionDeskSyncPayload(
        BlockPos pos,
        boolean harborOnline,
        int activeExpeditions,
        int maxExpeditions,
        int fuelMb,
        int crudeMb,
        int fuelWatermarkMb,
        int residualAmmoPoints,
        int totalAmmoPoints,
        List<TeamView> teams,
        List<Integer> routeTargets,
        List<NodeSummary> nodes) implements CustomPacketPayload {

    private static final int MAX_TEAMS = 8;
    private static final int MAX_NODES = 64;

    public record TeamView(
            byte stateOrdinal,
            ResourceLocation routeId,
            int remainingSeconds,
            boolean autoRepeat,
            int pendingCount,
            int pendingCrudeMb,
            double greatSuccessChance,
            double sonarBonus,
            double radarBonus,
            double propulsionReduction,
            int durationTicks) {
        public TeamView {
            if (routeId == null) throw new IllegalArgumentException("Missing team routeId");
        }
    }

    public record NodeSummary(int nodeId, String label, byte kindOrdinal, byte status, BlockPos pos) {
        public NodeSummary {
            label = label == null ? "" : label;
            if (pos == null) throw new IllegalArgumentException("Missing node pos");
            pos = pos.immutable();
        }
    }

    public static final Type<ExpeditionDeskSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "expedition_desk_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExpeditionDeskSyncPayload> STREAM_CODEC =
            RecordStreamCodec.of(ExpeditionDeskSyncPayload.class, MAX_NODES, 32).map(p -> {
                if (p.teams.size() > MAX_TEAMS || p.routeTargets.size() > 32) {
                    throw new IllegalArgumentException("Invalid expedition desk payload counts");
                }
                return p;
            }, Function.identity());

    public ExpeditionDeskSyncPayload {
        if (pos == null) throw new IllegalArgumentException("Missing expedition desk pos");
        pos = pos.immutable();
        teams = teams == null ? List.of() : List.copyOf(teams);
        routeTargets = routeTargets == null ? List.of() : List.copyOf(routeTargets);
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
    }

    public int routeTarget(RouteCategory category) {
        int ord = category.ordinal();
        return ord < routeTargets.size() ? routeTargets.get(ord) : 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
