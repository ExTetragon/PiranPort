package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 提督府主控界面容器（中枢总览与跳转 / 舰队委托 / 调查简报直购）。
public final class AdmiraltyMenu extends AbstractHarborFacilityMenu {
    public AdmiraltyMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, readOpenData(extraData));
    }

    private AdmiraltyMenu(int containerId, Inventory playerInventory, OpenData data) {
        this(containerId, playerInventory, data.anchorPos(), data.admiraltyPos(), data.remoteMode());
    }

    public AdmiraltyMenu(int containerId, Inventory playerInventory, BlockPos anchorPos,
                         @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        super(ModMenus.ADMIRALTY.get(), containerId, playerInventory,
                HarborFacilityType.ADMIRALTY, anchorPos, admiraltyPos, remoteMode);
    }
}
