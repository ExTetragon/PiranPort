package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 港区商店（艾拉）容器：纯化多币种兑换界面，支持本地与提督终端远程会话。
public final class HarborShopMenu extends AbstractHarborFacilityMenu {
    public HarborShopMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, readOpenData(extraData));
    }

    private HarborShopMenu(int containerId, Inventory playerInventory, OpenData data) {
        this(containerId, playerInventory, data.anchorPos(), data.admiraltyPos(), data.remoteMode());
    }

    public HarborShopMenu(int containerId, Inventory playerInventory, BlockPos anchorPos,
                          @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        super(ModMenus.HARBOR_SHOP.get(), containerId, playerInventory,
                HarborFacilityType.SHOP, anchorPos, admiraltyPos, remoteMode);
    }
}
