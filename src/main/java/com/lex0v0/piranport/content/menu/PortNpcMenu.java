package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.HarborLiaisonBlockEntity;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

// 港务官「艾拉」轻量复合界面容器：绑定港务联络台锚点并复用底部玩家 3×9 + 1×9 物品栏。
public final class PortNpcMenu extends AbstractContainerMenu {
    public static final int GUI_WIDTH = 384;
    public static final int GUI_HEIGHT = 236;
    public static final int INV_X = 111;
    public static final int INV_Y = 152;
    public static final int HOTBAR_Y = 210;

    private final BlockPos anchorPos;
    private final Player viewer;
    private int lastSyncedCooldownSec = -1;
    private boolean lastSyncedAlive = false;
    private java.util.UUID lastSyncedNpcUuid = null;

    public PortNpcMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    public PortNpcMenu(int containerId, Inventory playerInventory, BlockPos anchorPos) {
        super(ModMenus.PORT_NPC.get(), containerId);
        this.anchorPos = anchorPos.immutable();
        this.viewer = playerInventory.player;

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, INV_X + col * 18, HOTBAR_Y));
        }
    }

    public BlockPos anchorPos() {
        return anchorPos;
    }

    // 界面打开期间按秒级变化同步锚点重招冷却与驻员存活状态，确保读秒实时递减且复活后自动刷新 3D 预览与按钮。
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (viewer instanceof net.minecraft.server.level.ServerPlayer sp
                && sp.level() instanceof net.minecraft.server.level.ServerLevel sl
                && sl.isLoaded(anchorPos)
                && sl.getBlockEntity(anchorPos) instanceof HarborLiaisonBlockEntity be) {
            int cdSec = be.remainingCooldownSeconds(sl);
            var npc = be.getManagedNpc();
            boolean alive = npc != null;
            java.util.UUID uuid = npc != null ? npc.getUUID() : null;
            if (cdSec != lastSyncedCooldownSec || alive != lastSyncedAlive
                    || !java.util.Objects.equals(uuid, lastSyncedNpcUuid)) {
                lastSyncedCooldownSec = cdSec;
                lastSyncedAlive = alive;
                lastSyncedNpcUuid = uuid;
                com.lex0v0.piranport.network.NpcNetworking.syncLedgerTo(sp, be);
            }
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < 27) {
            if (!moveItemStackTo(stack, 27, 36, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, 27, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player == null || !player.isAlive()) {
            return false;
        }
        if (!(player.level().getBlockEntity(anchorPos) instanceof HarborLiaisonBlockEntity)) {
            return false;
        }
        return player.distanceToSqr(Vec3.atCenterOf(anchorPos)) <= 64.0D;
    }
}
