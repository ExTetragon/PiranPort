package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class OilRefineryMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    private final @Nullable OilRefineryBlockEntity blockEntity;
    private final ContainerLevelAccess access;
    private final Player player;
    private int syncTicker;

    public OilRefineryMenu(int id, Inventory playerInv, FriendlyByteBuf extra) {
        this(id, playerInv, readBe(playerInv, extra.readBlockPos()), null);
    }

    public OilRefineryMenu(int id, Inventory playerInv, OilRefineryBlockEntity be) {
        this(id, playerInv, be, be.getBlockPos());
    }

    private OilRefineryMenu(int id, Inventory playerInv, @Nullable OilRefineryBlockEntity be, @Nullable BlockPos explicitPos) {
        super(ModMenus.OIL_REFINERY.get(), id);
        this.blockEntity = be;
        this.pos = explicitPos != null ? explicitPos : (be != null ? be.getBlockPos() : BlockPos.ZERO);
        this.access = be != null && be.getLevel() != null
                ? ContainerLevelAccess.create(be.getLevel(), this.pos) : ContainerLevelAccess.NULL;
        this.player = playerInv.player;

        int invX = 46;
        int invY = 128;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, invX + col * 18, invY + 58));
        }
    }

    private static @Nullable OilRefineryBlockEntity readBe(Inventory inv, BlockPos pos) {
        return inv.player.level().getBlockEntity(pos) instanceof OilRefineryBlockEntity be ? be : null;
    }

    public BlockPos pos() { return pos; }
    public @Nullable OilRefineryBlockEntity blockEntity() { return blockEntity; }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (player instanceof ServerPlayer sp && blockEntity != null && (++syncTicker % 5 == 0)) {
            ExpeditionNetworking.syncOilRefineryTo(sp, blockEntity);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (blockEntity != null && blockEntity.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
            if (blockEntity.isRemoved()) return false;
            var chunk = sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || chunk.getBlockEntity(pos) != blockEntity) return false;
        }
        return stillValid(access, player, ModBlocks.OIL_REFINERY.get());
    }
}
