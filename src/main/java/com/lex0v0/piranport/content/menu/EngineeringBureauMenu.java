package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.EngineeringBureauBlockEntity;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

// 夕张工程局复合界面容器：绑定工程局锚点，同步夕张在场/冷却状态与底部 3×9 + 1×9 玩家物品栏。
public final class EngineeringBureauMenu extends AbstractContainerMenu {
    public static final int GUI_WIDTH = 384;
    public static final int GUI_HEIGHT = 236;
    public static final int INV_X = 111;
    public static final int INV_Y = 152;
    public static final int HOTBAR_Y = 210;

    private final BlockPos anchorPos;
    private final Player viewer;
    private int lastSyncedCooldownSec = -1;
    private boolean lastSyncedAlive = false;
    private UUID lastSyncedNpcUuid = null;

    public EngineeringBureauMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    public EngineeringBureauMenu(int containerId, Inventory playerInventory, BlockPos anchorPos) {
        super(ModMenus.ENGINEERING_BUREAU.get(), containerId);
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

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (viewer instanceof ServerPlayer sp
                && sp.level() instanceof ServerLevel sl
                && sl.isLoaded(anchorPos)
                && sl.getBlockEntity(anchorPos) instanceof EngineeringBureauBlockEntity be) {
            int cdSec = be.remainingCooldownSeconds(sl);
            var npc = be.getManagedNpc();
            boolean alive = npc != null;
            UUID uuid = npc != null ? npc.getUUID() : null;
            if (cdSec != lastSyncedCooldownSec || alive != lastSyncedAlive || !Objects.equals(uuid, lastSyncedNpcUuid)) {
                lastSyncedCooldownSec = cdSec;
                lastSyncedAlive = alive;
                lastSyncedNpcUuid = uuid;
                NpcNetworking.syncLedgerTo(sp, be);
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
        if (!(player.level().getBlockEntity(anchorPos) instanceof EngineeringBureauBlockEntity)) {
            return false;
        }
        return player.distanceToSqr(Vec3.atCenterOf(anchorPos)) <= 64.0D;
    }
}
