package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

public final class OilRefineryMenu extends AbstractBlockEntityMenu<OilRefineryBlockEntity> {
    public OilRefineryMenu(int id, Inventory playerInv, FriendlyByteBuf extra) {
        this(id, playerInv, readBlockEntity(playerInv, extra.readBlockPos(), OilRefineryBlockEntity.class), null);
    }

    public OilRefineryMenu(int id, Inventory playerInv, OilRefineryBlockEntity be) {
        this(id, playerInv, be, be.getBlockPos());
    }

    private OilRefineryMenu(int id, Inventory playerInv, @Nullable OilRefineryBlockEntity be, @Nullable BlockPos explicitPos) {
        super(ModMenus.OIL_REFINERY.get(), id, playerInv, be, explicitPos);
        addPlayerInventory(playerInv, 46, 128, null);
    }

    @Override protected Block expectedBlock() { return ModBlocks.OIL_REFINERY.get(); }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        syncPeriodically(5, ExpeditionNetworking::syncOilRefineryTo);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
