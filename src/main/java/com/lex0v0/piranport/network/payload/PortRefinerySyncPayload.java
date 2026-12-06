package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PortRefinerySyncPayload(
        BlockPos pos,
        int fuelMb,
        int progress,
        int jobTicks,
        boolean hasDutyCore,
        int dutyProficiency,
        boolean harborOnline,
        List<Integer> routeTargets,
        List<RouteOverrideRule> overrides,
        List<NodeSummary> itemNodes) implements CustomPacketPayload {

    private static final int MAX_OVERRIDES = 8;
    private static final int MAX_NODES = 64;

    public static final Type<PortRefinerySyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_refinery_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PortRefinerySyncPayload> STREAM_CODEC =
            StreamCodec.of(PortRefinerySyncPayload::encode, PortRefinerySyncPayload::decode);

    public PortRefinerySyncPayload {
        pos = pos.immutable();
        routeTargets = routeTargets == null ? List.of() : List.copyOf(routeTargets);
        overrides = overrides == null ? List.of() : List.copyOf(overrides);
        itemNodes = itemNodes == null ? List.of() : List.copyOf(itemNodes);
    }

    public int routeTarget(RouteCategory category) {
        int ord = category.ordinal();
        return ord < routeTargets.size() ? routeTargets.get(ord) : 0;
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    private static void encode(RegistryFriendlyByteBuf buf, PortRefinerySyncPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.fuelMb);
        buf.writeVarInt(p.progress);
        buf.writeVarInt(p.jobTicks);
        buf.writeBoolean(p.hasDutyCore);
        buf.writeVarInt(p.dutyProficiency);
        buf.writeBoolean(p.harborOnline);
        buf.writeVarInt(p.routeTargets.size());
        for (int rt : p.routeTargets) buf.writeVarInt(rt);
        buf.writeVarInt(p.overrides.size());
        for (RouteOverrideRule r : p.overrides) {
            buf.writeBoolean(r.isTag());
            buf.writeBoolean(r.targetId() != null);
            if (r.targetId() != null) buf.writeResourceLocation(r.targetId());
            buf.writeVarInt(r.nodeId());
        }
        buf.writeVarInt(p.itemNodes.size());
        for (NodeSummary n : p.itemNodes) {
            buf.writeVarInt(n.nodeId());
            buf.writeUtf(n.label(), 32);
            buf.writeByte(n.kindOrdinal());
            buf.writeByte(n.status());
        }
    }

    private static PortRefinerySyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int fuel = buf.readVarInt();
        int prog = buf.readVarInt();
        int jobTicks = Math.max(1, buf.readVarInt());
        boolean hasCore = buf.readBoolean();
        int prof = buf.readVarInt();
        boolean online = buf.readBoolean();
        int nr = buf.readVarInt();
        if (nr < 0 || nr > 32) throw new IllegalArgumentException("Invalid refinery routes: " + nr);
        List<Integer> routes = new ArrayList<>(nr);
        for (int i = 0; i < nr; i++) routes.add(buf.readVarInt());
        int no = buf.readVarInt();
        if (no < 0 || no > MAX_OVERRIDES) throw new IllegalArgumentException("Invalid refinery overrides: " + no);
        List<RouteOverrideRule> overrides = new ArrayList<>(no);
        for (int i = 0; i < no; i++) {
            boolean isTag = buf.readBoolean();
            ResourceLocation target = buf.readBoolean() ? buf.readResourceLocation() : null;
            overrides.add(new RouteOverrideRule(isTag, target, Math.max(0, buf.readVarInt())));
        }
        int nn = buf.readVarInt();
        if (nn < 0 || nn > MAX_NODES) throw new IllegalArgumentException("Invalid refinery nodes: " + nn);
        List<NodeSummary> nodes = new ArrayList<>(nn);
        for (int i = 0; i < nn; i++) {
            nodes.add(new NodeSummary(buf.readVarInt(), buf.readUtf(32), buf.readByte(), buf.readByte()));
        }
        return new PortRefinerySyncPayload(pos, fuel, prog, jobTicks, hasCore, prof, online, routes, overrides, nodes);
    }
}
