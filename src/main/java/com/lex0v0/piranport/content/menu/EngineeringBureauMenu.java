package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 夕张工程局界面容器：继承统一港区设施容器基类，支持本地直开、提督府跳转与提督终端零强载远程访问。
public final class EngineeringBureauMenu extends AbstractHarborFacilityMenu {
    public EngineeringBureauMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, readOpenData(extraData));
    }

    private EngineeringBureauMenu(int containerId, Inventory playerInventory, OpenData data) {
        this(containerId, playerInventory, data.anchorPos(), data.admiraltyPos(), data.remoteMode());
    }

    public EngineeringBureauMenu(int containerId, Inventory playerInventory, BlockPos anchorPos,
                                 @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        super(ModMenus.ENGINEERING_BUREAU.get(), containerId, playerInventory,
                HarborFacilityType.ENGINEERING, anchorPos, admiraltyPos, remoteMode);
    }
}
