package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import java.util.List;
import java.util.function.Function;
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
            RecordStreamCodec.of(PortRefinerySyncPayload.class, MAX_NODES, 32).map(p -> {
                if (p.routeTargets.size() > 32 || p.overrides.size() > MAX_OVERRIDES) {
                    throw new IllegalArgumentException("Invalid port refinery payload counts");
                }
                return p;
            }, Function.identity());

    public PortRefinerySyncPayload {
        if (pos == null) throw new IllegalArgumentException("Missing port refinery pos");
        pos = pos.immutable();
        jobTicks = Math.max(1, jobTicks);
        routeTargets = routeTargets == null ? List.of() : List.copyOf(routeTargets);
        overrides = overrides == null ? List.of() : List.copyOf(overrides);
        itemNodes = itemNodes == null ? List.of() : List.copyOf(itemNodes);
    }

    public int routeTarget(RouteCategory category) {
        int ord = category.ordinal();
        return ord < routeTargets.size() ? routeTargets.get(ord) : 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
