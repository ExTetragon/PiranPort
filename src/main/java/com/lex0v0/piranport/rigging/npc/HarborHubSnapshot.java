package com.lex0v0.piranport.rigging.npc;

import com.lex0v0.piranport.domain.npc.CanteenMath;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 当前港区会话只读快照（随 PortNpcLedgerSyncPayload 同步给客户端，驱动提督府总览卡片、返回按钮、远程标识与餐厅值班主厨显示）。
public record HarborHubSnapshot(
        boolean hasAdmiralty,
        BlockPos admiraltyPos,
        int facilitiesMask,
        @Nullable ResourceLocation secretaryShipId,
        String activeCuisineId,
        boolean remoteMode) {

    public static final HarborHubSnapshot EMPTY = new HarborHubSnapshot(
            false, BlockPos.ZERO, 0, null, CanteenMath.DEFAULT_CUISINE_ID, false);

    public HarborHubSnapshot {
        admiraltyPos = admiraltyPos == null ? BlockPos.ZERO : admiraltyPos.immutable();
        activeCuisineId = (activeCuisineId == null || activeCuisineId.isBlank())
                ? CanteenMath.DEFAULT_CUISINE_ID : activeCuisineId;
    }
}
