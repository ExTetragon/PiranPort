package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 港区餐厅容器：五菜系舰娘主厨切换、原版食材投料与 59 道可食舰R菜品现点。
public final class HarborCanteenMenu extends AbstractHarborFacilityMenu {
    public HarborCanteenMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, readOpenData(extraData));
    }

    private HarborCanteenMenu(int containerId, Inventory playerInventory, OpenData data) {
        this(containerId, playerInventory, data.anchorPos(), data.admiraltyPos(), data.remoteMode());
    }

    public HarborCanteenMenu(int containerId, Inventory playerInventory, BlockPos anchorPos,
                             @Nullable BlockPos admiraltyPos, boolean remoteMode) {
        super(ModMenus.HARBOR_CANTEEN.get(), containerId, playerInventory,
                HarborFacilityType.CANTEEN, anchorPos, admiraltyPos, remoteMode);
    }
}
