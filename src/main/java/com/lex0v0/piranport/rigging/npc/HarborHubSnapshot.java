package com.lex0v0.piranport.rigging.npc;

import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 当前港区会话只读快照（随 PortNpcLedgerSyncPayload 同步给客户端，驱动提督府基建/改名/总览、餐厅方块态与多餐厅前 5 选择）。
public record HarborHubSnapshot(
        boolean hasAdmiralty,
        @Nullable UUID harborId,
        BlockPos admiraltyPos,
        boolean isOwner,
        boolean unowned,
        int harborLevel,
        int activeRadius,
        String customName,
        int facilitiesMask,
        @Nullable ResourceLocation secretaryShipId,
        String activeCuisineId,
        int activeCanteenSupplyPoints,
        Map<String, Integer> activeCanteenCuisineXp,
        boolean activeCanteenLoaded,
        int selectedCanteenIndex,
        List<CanteenSlotSnapshot> canteens,
        int boundContainerCount,
        int activeExpeditionCount,
        long totalExpeditionsCompleted,
        long totalFuelRefinedMb,
        boolean remoteMode,
        Map<ResourceLocation, Integer> cargoItemCounts,
        boolean chunkLoadingEnabled,
        boolean harborLoaded,
        boolean serverChunkLoadingAllowed,
        int equippedRefitCount) {

    public HarborHubSnapshot(
            boolean hasAdmiralty,
            @Nullable UUID harborId,
            BlockPos admiraltyPos,
            boolean isOwner,
            boolean unowned,
            int harborLevel,
            int activeRadius,
            String customName,
            int facilitiesMask,
            @Nullable ResourceLocation secretaryShipId,
            String activeCuisineId,
            int activeCanteenSupplyPoints,
            Map<String, Integer> activeCanteenCuisineXp,
            boolean activeCanteenLoaded,
            int selectedCanteenIndex,
            List<CanteenSlotSnapshot> canteens,
            int boundContainerCount,
            int activeExpeditionCount,
            long totalExpeditionsCompleted,
            long totalFuelRefinedMb,
            boolean remoteMode,
            Map<ResourceLocation, Integer> cargoItemCounts) {
        this(hasAdmiralty, harborId, admiraltyPos, isOwner, unowned, harborLevel, activeRadius,
                customName, facilitiesMask, secretaryShipId, activeCuisineId, activeCanteenSupplyPoints,
                activeCanteenCuisineXp, activeCanteenLoaded, selectedCanteenIndex, canteens,
                boundContainerCount, activeExpeditionCount, totalExpeditionsCompleted, totalFuelRefinedMb,
                remoteMode, cargoItemCounts, false, !remoteMode, true, 0);
    }

    public static final HarborHubSnapshot EMPTY = new HarborHubSnapshot(
            false, null, BlockPos.ZERO, false, false, 0, HarborInfrastructureMath.DEFAULT_RADIUS, "",
            0, null, CanteenMath.DEFAULT_CUISINE_ID, 0, Map.of(), false, 0, List.of(),
            0, 0, 0L, 0L, false, Map.of(), false, true, true, 0);

    public HarborHubSnapshot {
        admiraltyPos = admiraltyPos == null ? BlockPos.ZERO : admiraltyPos.immutable();
        harborLevel = HarborInfrastructureMath.clampLevel(harborLevel);
        activeRadius = HarborInfrastructureMath.clampActiveRadius(harborLevel, activeRadius);
        customName = HarborInfrastructureMath.sanitizeHarborName(customName);
        activeCuisineId = (activeCuisineId == null || activeCuisineId.isBlank())
                ? CanteenMath.DEFAULT_CUISINE_ID : activeCuisineId;
        activeCanteenSupplyPoints = Math.max(0, activeCanteenSupplyPoints);
        activeCanteenCuisineXp = activeCanteenCuisineXp == null ? Map.of() : Map.copyOf(activeCanteenCuisineXp);
        canteens = canteens == null ? List.of() : List.copyOf(canteens);
        selectedCanteenIndex = canteens.isEmpty() ? 0 : Math.clamp(selectedCanteenIndex, 0, canteens.size() - 1);
        boundContainerCount = Math.max(0, boundContainerCount);
        activeExpeditionCount = Math.max(0, activeExpeditionCount);
        totalExpeditionsCompleted = Math.max(0L, totalExpeditionsCompleted);
        totalFuelRefinedMb = Math.max(0L, totalFuelRefinedMb);
        cargoItemCounts = cargoItemCounts == null ? Map.of() : Map.copyOf(cargoItemCounts);
        equippedRefitCount = Math.max(0, equippedRefitCount);
    }

    public int cuisineXp(String cuisineId) {
        if (cuisineId == null || cuisineId.isBlank()) return 0;
        return Math.max(0, activeCanteenCuisineXp.getOrDefault(cuisineId, 0));
    }
}
