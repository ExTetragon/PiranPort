package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import java.util.ArrayList;
import java.util.List;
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
            int durationTicks) {}

    public record NodeSummary(int nodeId, String label, byte kindOrdinal, byte status) {}

    public static final Type<ExpeditionDeskSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "expedition_desk_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExpeditionDeskSyncPayload> STREAM_CODEC =
            StreamCodec.of(ExpeditionDeskSyncPayload::encode, ExpeditionDeskSyncPayload::decode);

    public ExpeditionDeskSyncPayload {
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

    private static void encode(RegistryFriendlyByteBuf buf, ExpeditionDeskSyncPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.harborOnline);
        buf.writeVarInt(p.activeExpeditions);
        buf.writeVarInt(p.maxExpeditions);
        buf.writeVarInt(p.fuelMb);
        buf.writeVarInt(p.crudeMb);
        buf.writeVarInt(p.fuelWatermarkMb);
        buf.writeVarInt(p.residualAmmoPoints);
        buf.writeVarInt(p.totalAmmoPoints);
        buf.writeVarInt(p.teams.size());
        for (TeamView t : p.teams) {
            buf.writeByte(t.stateOrdinal());
            buf.writeResourceLocation(t.routeId());
            buf.writeVarInt(t.remainingSeconds());
            buf.writeBoolean(t.autoRepeat());
            buf.writeVarInt(t.pendingCount());
            buf.writeVarInt(t.pendingCrudeMb());
            buf.writeDouble(t.greatSuccessChance());
            buf.writeDouble(t.sonarBonus());
            buf.writeDouble(t.radarBonus());
            buf.writeDouble(t.propulsionReduction());
            buf.writeVarInt(t.durationTicks());
        }
        buf.writeVarInt(p.routeTargets.size());
        for (int rt : p.routeTargets) buf.writeVarInt(rt);
        buf.writeVarInt(p.nodes.size());
        for (NodeSummary n : p.nodes) {
            buf.writeVarInt(n.nodeId());
            buf.writeUtf(n.label(), 32);
            buf.writeByte(n.kindOrdinal());
            buf.writeByte(n.status());
        }
    }

    private static ExpeditionDeskSyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean online = buf.readBoolean();
        int active = buf.readVarInt();
        int max = buf.readVarInt();
        int fuel = buf.readVarInt();
        int crude = buf.readVarInt();
        int watermark = buf.readVarInt();
        int residual = buf.readVarInt();
        int totalAmmo = buf.readVarInt();
        int nt = buf.readVarInt();
        if (nt < 0 || nt > MAX_TEAMS) throw new IllegalArgumentException("Invalid team count: " + nt);
        List<TeamView> teams = new ArrayList<>(nt);
        for (int i = 0; i < nt; i++) {
            teams.add(new TeamView(
                    buf.readByte(), buf.readResourceLocation(), buf.readVarInt(), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readVarInt()));
        }
        int nr = buf.readVarInt();
        if (nr < 0 || nr > 32) throw new IllegalArgumentException("Invalid route target count: " + nr);
        List<Integer> routeTargets = new ArrayList<>(nr);
        for (int i = 0; i < nr; i++) routeTargets.add(buf.readVarInt());
        int nn = buf.readVarInt();
        if (nn < 0 || nn > MAX_NODES) throw new IllegalArgumentException("Invalid node summary count: " + nn);
        List<NodeSummary> nodes = new ArrayList<>(nn);
        for (int i = 0; i < nn; i++) {
            nodes.add(new NodeSummary(buf.readVarInt(), buf.readUtf(32), buf.readByte(), buf.readByte()));
        }
        return new ExpeditionDeskSyncPayload(pos, online, active, max, fuel, crude, watermark,
                residual, totalAmmo, teams, routeTargets, nodes);
    }
}
