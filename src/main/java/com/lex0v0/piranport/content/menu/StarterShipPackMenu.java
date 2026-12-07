package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

// 进服初始舰礼包四选一轻量菜单，仅绑定持有手位，不挂载物品栏槽位。
public final class StarterShipPackMenu extends AbstractContainerMenu {
    private final InteractionHand hand;

    public StarterShipPackMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, RecordStreamCodec.readBoundedEnum(extraData, InteractionHand.class));
    }

    public StarterShipPackMenu(int containerId, Inventory playerInventory, InteractionHand hand) {
        super(ModMenus.STARTER_SHIP_PACK.get(), containerId);
        this.hand = hand == null ? InteractionHand.MAIN_HAND : hand;
    }

    public InteractionHand hand() {
        return hand;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player != null && player.isAlive()
                && player.getItemInHand(hand).getItem() instanceof StarterShipPackItem;
    }
}
