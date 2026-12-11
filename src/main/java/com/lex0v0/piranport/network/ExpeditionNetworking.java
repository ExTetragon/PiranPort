package com.lex0v0.piranport.network;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity;
import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborLogisticsEngine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.BoundContainerNode;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.HarborRecord;
import com.lex0v0.piranport.content.menu.ExpeditionDeskMenu;
import com.lex0v0.piranport.content.menu.OilRefineryMenu;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionMemberSnapshot;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.ExpeditionSynergyMath;
import com.lex0v0.piranport.domain.expedition.ExpeditionSynergyMath.SynergySummary;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.TeamView;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import com.lex0v0.piranport.network.payload.OilRefinerySyncPayload;
import com.lex0v0.piranport.network.payload.PortRefinerySyncPayload;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;

// 远征调度台、原油精炼釜与无线物流按需叠加层独立网络通道（协议 "4"，零 client 包直连以满足 ArchUnit R2）。
public final class ExpeditionNetworking {
    public static final String PROTOCOL_VERSION = "4";

    private static volatile @Nullable ExpeditionDeskSyncPayload clientDeskSync;
    private static volatile @Nullable OilRefinerySyncPayload clientOilSync;
    private static volatile @Nullable PortRefinerySyncPayload clientPortRefinerySync;
    private static volatile @Nullable Consumer<HarborOverlaySyncPayload> clientOverlayHandler;

    private ExpeditionNetworking() {}

    public static void setClientOverlayHandler(@Nullable Consumer<HarborOverlaySyncPayload> handler) {
        clientOverlayHandler = handler;
    }

    public static @Nullable ExpeditionDeskSyncPayload clientDeskSync() { return clientDeskSync; }
    public static @Nullable OilRefinerySyncPayload clientOilSync() { return clientOilSync; }
    public static @Nullable PortRefinerySyncPayload clientPortRefinerySync() { return clientPortRefinerySync; }

    public static void resetClientState() {
        clientDeskSync = null;
        clientOilSync = null;
        clientPortRefinerySync = null;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToServer(ExpeditionDeskActionPayload.TYPE, ExpeditionDeskActionPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        handleAction(sp, payload);
                    }
                }));
        registrar.playToClient(ExpeditionDeskSyncPayload.TYPE, ExpeditionDeskSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> clientDeskSync = payload));
        registrar.playToClient(OilRefinerySyncPayload.TYPE, OilRefinerySyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> clientOilSync = payload));
        registrar.playToClient(PortRefinerySyncPayload.TYPE, PortRefinerySyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> clientPortRefinerySync = payload));
        registrar.playToClient(HarborOverlaySyncPayload.TYPE, HarborOverlaySyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    var handler = clientOverlayHandler;
                    if (handler != null) handler.accept(payload);
                }));
    }

    private static void handleAction(ServerPlayer sp, ExpeditionDeskActionPayload payload) {
        if (sp.isSpectator()) return;
        if (sp.containerMenu == null || sp.containerMenu.containerId != payload.containerId()) return;
        if (!sp.containerMenu.stillValid(sp)) return;

        if (payload.action() == ExpeditionDeskActionPayload.Action.SET_OIL_OVERFLOW) {
            if (sp.containerMenu instanceof OilRefineryMenu menu && menu.blockEntity() != null) {
                OilRefineryBlockEntity ref = menu.blockEntity();
                if (!canOperateMachine(sp, ref.boundHarborId(), ref.getBlockPos())) {
                    syncOilRefineryTo(sp, ref);
                    return;
                }
                int target = payload.value();
                if (target <= 0 || isValidRouteNode(sp.serverLevel(), ref.boundHarborId(), ref.getBlockPos(), target, true)) {
                    ref.setOverflowNodeId(Math.max(0, target));
                }
                syncOilRefineryTo(sp, ref);
            }
            return;
        }
        if (sp.containerMenu instanceof PortRefineryMenu pm && pm.blockEntity() != null) {
            PortRefineryBlockEntity pr = pm.blockEntity();
            if (!canOperateMachine(sp, pr.boundHarborId(), pr.getBlockPos())) {
                syncPortRefineryTo(sp, pr);
                return;
            }
            switch (payload.action()) {
                case SET_PORT_REFINERY_ROUTE -> {
                    RouteCategory[] cats = RouteCategory.values();
                    if (payload.index() >= 0 && payload.index() < cats.length && !cats[payload.index()].isFluid()) {
                        int target = payload.value();
                        if (target <= 0 || isValidRouteNode(sp.serverLevel(), pr.boundHarborId(), pr.getBlockPos(), target, false)) {
                            pr.setRouteTarget(cats[payload.index()], Math.max(0, target));
                        }
                    }
                }
                case SET_PORT_REFINERY_OVERRIDE_SPEC -> {
                    int idx = payload.index();
                    if (idx >= 0 && idx < PortRefineryBlockEntity.MAX_OVERRIDES) {
                        boolean isTag = payload.value() != 0;
                        ResourceLocation specId = payload.routeId();
                        boolean valid = isTag
                                ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(
                                        net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, specId)).isPresent()
                                : net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(specId);
                        if (valid) {
                            int prevNode = pr.overrides().get(idx).nodeId();
                            pr.setOverrideRule(idx, new RouteOverrideRule(isTag, specId, prevNode));
                        }
                    }
                }
                case SET_PORT_REFINERY_OVERRIDE_TARGET -> {
                    int idx = payload.index();
                    if (idx >= 0 && idx < PortRefineryBlockEntity.MAX_OVERRIDES) {
                        RouteOverrideRule cur = pr.overrides().get(idx);
                        int target = payload.value();
                        if (cur.targetId() != null && (target <= 0
                                || isValidRouteNode(sp.serverLevel(), pr.boundHarborId(), pr.getBlockPos(), target, false))) {
                            pr.setOverrideRule(idx, new RouteOverrideRule(cur.isTag(), cur.targetId(), Math.max(0, target)));
                        }
                    }
                }
                case CLEAR_PORT_REFINERY_OVERRIDE -> {
                    int idx = payload.index();
                    if (idx >= 0 && idx < PortRefineryBlockEntity.MAX_OVERRIDES) {
                        pr.setOverrideRule(idx, new RouteOverrideRule(false, null, 0));
                    }
                }
                default -> {}
            }
            syncPortRefineryTo(sp, pr);
            return;
        }
        if (!(sp.containerMenu instanceof ExpeditionDeskMenu menu) || menu.blockEntity() == null) return;
        ExpeditionDeskBlockEntity desk = menu.blockEntity();
        if (payload.action() != ExpeditionDeskActionPayload.Action.CLAIM
                && !canOperateMachine(sp, desk.boundHarborId(), desk.getBlockPos())) {
            syncDeskTo(sp, desk);
            return;
        }
        switch (payload.action()) {
            case SELECT_ROUTE -> desk.setTeamRoute(payload.index(), payload.routeId());
            case LAUNCH -> desk.launchTeam(payload.index(), payload.routeId(), sp);
            case RECALL -> desk.recallTeam(payload.index(), sp);
            case CLAIM -> desk.claimTeam(payload.index(), sp);
            case TOGGLE_REPEAT -> desk.toggleAutoRepeat(payload.index());
            case SET_WATERMARK -> desk.setFuelWatermarkMb(payload.value());
            case TRANSFER_FUEL -> {
                boolean inject = (payload.value() & 1) != 0;
                boolean fillAll = (payload.value() & 2) != 0;
                var result = desk.transferTankContainer(payload.index(), menu.getCarried(), inject, sp, fillAll);
                if (result.isSuccess()) {
                    menu.setCarried(result.getResult());
                    menu.broadcastChanges();
                }
            }
            case SET_ROUTE_TARGET -> {
                RouteCategory[] cats = RouteCategory.values();
                if (payload.index() >= 0 && payload.index() < cats.length) {
                    RouteCategory cat = cats[payload.index()];
                    int target = payload.value();
                    if (target <= 0 || isValidRouteNode(sp.serverLevel(), desk.boundHarborId(), desk.getBlockPos(), target, cat.isFluid())) {
                        desk.setRouteTarget(cat, Math.max(0, target));
                    }
                }
            }
            default -> {}
        }
        syncDeskTo(sp, desk);
    }

    private static boolean canOperateMachine(ServerPlayer sp, @Nullable java.util.UUID harborId,
                                             net.minecraft.core.BlockPos machinePos) {
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sp.serverLevel(), harborId, machinePos);
        if (rec == null || HarborLogisticsEngine.canOperateHarbor(rec, sp)) return true;
        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.piranport.admiralty.owner_only"), true);
        return false;
    }

    private static boolean isValidRouteNode(ServerLevel sl, @Nullable java.util.UUID harborId,
                                            net.minecraft.core.BlockPos machinePos, int nodeId, boolean expectFluid) {
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, harborId, machinePos);
        if (rec == null) return false;
        BoundContainerNode node = HarborLogisticsEngine.findNode(HarborLogisticsSavedData.get(sl), rec.harborId(), nodeId);
        if (node == null || !HarborLogisticsEngine.isWithinHarbor(rec, node.pos())) return false;
        return expectFluid ? (node.kind() == NodeKind.FLUID || node.kind() == NodeKind.BOTH)
                : (node.kind() == NodeKind.ITEM || node.kind() == NodeKind.BOTH);
    }

    public static void sendAction(int containerId, ExpeditionDeskActionPayload.Action action,
                                  int index, int value, @Nullable ResourceLocation routeId) {
        PacketDistributor.sendToServer(new ExpeditionDeskActionPayload(containerId, action, index, value, routeId));
    }

    private static boolean canSend(ServerPlayer sp, net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?> type) {
        return sp != null && sp.connection != null
                && sp.connection.getConnection() != null
                && sp.connection.getConnection().channel() != null
                && sp.connection.hasChannel(type);
    }

    public static void sendOverlayTo(ServerPlayer sp, HarborOverlaySyncPayload payload) {
        if (payload != null && canSend(sp, HarborOverlaySyncPayload.TYPE)) {
            PacketDistributor.sendToPlayer(sp, payload);
        }
    }

    public static void syncOilRefineryTo(ServerPlayer sp, OilRefineryBlockEntity be) {
        if (be == null || !(be.getLevel() instanceof ServerLevel sl) || !canSend(sp, OilRefinerySyncPayload.TYPE)) return;
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, be.boundHarborId(), be.getBlockPos());
        List<NodeSummary> fluidNodes = new ArrayList<>();
        if (rec != null) {
            for (BoundContainerNode n : HarborLogisticsSavedData.get(sl).nodes(rec.harborId())) {
                if (n.kind() == NodeKind.FLUID || n.kind() == NodeKind.BOTH) {
                    byte status = !HarborLogisticsEngine.isWithinHarbor(rec, n.pos())
                            ? HarborOverlaySyncPayload.STATUS_OOR
                            : (n.offline() ? HarborOverlaySyncPayload.STATUS_OFFLINE : HarborOverlaySyncPayload.STATUS_OK);
                    fluidNodes.add(new NodeSummary(n.nodeId(), n.label(), (byte) n.kind().ordinal(), status, n.pos()));
                }
            }
        }
        PacketDistributor.sendToPlayer(sp, new OilRefinerySyncPayload(
                be.getBlockPos(), be.crudeAmount(), be.fuelAmount(), be.progress(),
                rec != null, be.overflowNodeId(), fluidNodes));
    }

    public static void syncPortRefineryTo(ServerPlayer sp, PortRefineryBlockEntity be) {
        if (be == null || !(be.getLevel() instanceof ServerLevel sl) || !canSend(sp, PortRefinerySyncPayload.TYPE)) return;
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, be.boundHarborId(), be.getBlockPos());
        List<NodeSummary> itemNodes = new ArrayList<>();
        if (rec != null) {
            for (BoundContainerNode n : HarborLogisticsSavedData.get(sl).nodes(rec.harborId())) {
                if (n.kind() == NodeKind.ITEM || n.kind() == NodeKind.BOTH) {
                    byte status = !HarborLogisticsEngine.isWithinHarbor(rec, n.pos())
                            ? HarborOverlaySyncPayload.STATUS_OOR
                            : (n.offline() ? HarborOverlaySyncPayload.STATUS_OFFLINE : HarborOverlaySyncPayload.STATUS_OK);
                    itemNodes.add(new NodeSummary(n.nodeId(), n.label(), (byte) n.kind().ordinal(), status, n.pos()));
                }
            }
        }
        RouteCategory[] cats = RouteCategory.values();
        List<Integer> routeTargets = new ArrayList<>(cats.length);
        for (RouteCategory c : cats) routeTargets.add(be.routeTarget(c));
        PacketDistributor.sendToPlayer(sp, new PortRefinerySyncPayload(
                be.getBlockPos(), be.fuelAmount(), be.progress(), be.currentJobTicks(),
                be.hasValidDutyCore(), be.dutyProficiency(), rec != null,
                routeTargets, be.overrides(), itemNodes));
    }

    public static void syncDeskTo(ServerPlayer sp, ExpeditionDeskBlockEntity desk) {
        if (desk == null || !(desk.getLevel() instanceof ServerLevel sl) || !canSend(sp, ExpeditionDeskSyncPayload.TYPE)) return;
        ServerLevel overworld = sl.getServer().overworld();
        long now = overworld.getGameTime();
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, desk.boundHarborId(), desk.getBlockPos());
        int active = 0;
        int maxActive = 0;
        List<NodeSummary> nodes = new ArrayList<>();
        if (rec != null) {
            HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
            active = log.activeExpeditionCount(rec.harborId());
            maxActive = rec.maxActiveExpeditions();
            for (BoundContainerNode n : log.nodes(rec.harborId())) {
                byte status = !HarborLogisticsEngine.isWithinHarbor(rec, n.pos())
                        ? HarborOverlaySyncPayload.STATUS_OOR
                        : (n.offline() ? HarborOverlaySyncPayload.STATUS_OFFLINE : HarborOverlaySyncPayload.STATUS_OK);
                nodes.add(new NodeSummary(n.nodeId(), n.label(), (byte) n.kind().ordinal(), status, n.pos()));
            }
        }
        double engDelta = EngineeringAttributeApplier.bonusesFor(sp).effectValue("expedition_duration");
        double engMult = Math.clamp(1.0D + engDelta, ExpeditionSynergyMath.DURATION_MULTIPLIER_FLOOR, 1.0D);

        List<TeamView> teamViews = new ArrayList<>(ExpeditionDeskBlockEntity.TEAM_COUNT);
        for (int i = 0; i < ExpeditionDeskBlockEntity.TEAM_COUNT; i++) {
            var t = desk.team(i);
            int remSec = (desk.remainingTicks(i, now) + 19) / 20;
            SynergySummary syn = t.frozenSynergy;
            if (t.state == ExpeditionDeskBlockEntity.TeamState.IDLE) {
                ExpeditionRouteDefinition route = ExpeditionCatalog.find(t.routeId).orElse(null);
                List<ExpeditionMemberSnapshot> members = desk.buildMemberSnapshots(i);
                if (route != null && members != null) {
                    syn = ExpeditionSynergyMath.compute(route, members, engMult);
                }
            }
            teamViews.add(new TeamView(
                    (byte) t.state.ordinal(), t.routeId, remSec, t.autoRepeat,
                    t.pendingItems.size(), t.pendingCrudeMb,
                    syn.greatSuccessChance(), syn.sonarBonus(), syn.radarBonus(),
                    syn.propulsionReduction(), syn.finalDurationTicks()));
        }

        RouteCategory[] cats = RouteCategory.values();
        List<Integer> routeTargets = new ArrayList<>(cats.length);
        for (RouteCategory c : cats) routeTargets.add(desk.routeTarget(c));

        PacketDistributor.sendToPlayer(sp, new ExpeditionDeskSyncPayload(
                desk.getBlockPos(), rec != null, active, maxActive,
                desk.fuelAmount(), desk.crudeAmount(), desk.fuelWatermarkMb(),
                desk.residualAmmoPoints(), desk.totalAvailableAmmoPoints(),
                teamViews, routeTargets, nodes));
    }
}
