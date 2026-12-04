package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 港区学院（教官胜利号）容器：直接读写玩家当前穿戴的舰装核心，本地与提督终端零强载远程 100% 同源可用。
public final class HarborAcademyMenu extends AbstractHarborFacilityMenu {
    public HarborAcademyMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, readOpenData(extraData));
    }

    private HarborAcademyMenu(int containerId, Inventory playerInventory, OpenData data) {
        this(containerId, playerInventory, data.anchorPos(), data.admiraltyPos(), data.remoteMode());
    }

    public HarborAcademyMenu(int containerId, Inventory playerInventory, BlockPos anchorPos,
                             @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        super(ModMenus.HARBOR_ACADEMY.get(), containerId, playerInventory,
                HarborFacilityType.ACADEMY, anchorPos, admiraltyPos, remoteMode);
    }
}
