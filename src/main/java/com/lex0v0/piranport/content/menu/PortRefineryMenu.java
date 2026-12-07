package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

public final class PortRefineryMenu extends AbstractBlockEntityMenu<PortRefineryBlockEntity> {
    public static final int TAB_PROCESS = 0;
    public static final int TAB_ROUTING = 1;

    public static final int DUTY_SLOT = 0;
    public static final int IN_START = 1;
    public static final int IN_END = IN_START + PortRefineryBlockEntity.INPUT_SLOTS; // 13
    public static final int OUT_START = IN_END; // 13
    public static final int OUT_END = OUT_START + PortRefineryBlockEntity.OUTPUT_SLOTS; // 25
    public static final int PLAYER_START = OUT_END; // 25
    public static final int PLAYER_END = PLAYER_START + 36; // 61

    private int activeTab = TAB_PROCESS;

    public PortRefineryMenu(int id, Inventory playerInv, FriendlyByteBuf extra) {
        this(id, playerInv, readBlockEntity(playerInv, extra.readBlockPos(), PortRefineryBlockEntity.class), null);
    }

    public PortRefineryMenu(int id, Inventory playerInv, PortRefineryBlockEntity be) {
        this(id, playerInv, be, be.getBlockPos());
    }

    private PortRefineryMenu(int id, Inventory playerInv, @Nullable PortRefineryBlockEntity be, @Nullable BlockPos explicitPos) {
        super(ModMenus.PORT_REFINERY.get(), id, playerInv, be, explicitPos);
        Runnable notify = be != null ? be::notifyInventoryChanged : null;
        IItemHandler duty = be != null ? be.dutyCoreSlot() : new ItemStackHandler(1);
        IItemHandler in = be != null ? be.inputSlots() : new ItemStackHandler(PortRefineryBlockEntity.INPUT_SLOTS);
        IItemHandler out = be != null ? be.outputSlots() : new ItemStackHandler(PortRefineryBlockEntity.OUTPUT_SLOTS);

        // 0: 值班舰核槽
        addSlot(new ToggleHandlerSlot(duty, 0, 56, 48, () -> activeTab == TAB_PROCESS, notify) {
            @Override public boolean mayPlace(ItemStack stack) { return ExpeditionDeskBlockEntity.isValidCoreStack(stack); }
            @Override public int getMaxStackSize() { return 1; }
        });
        // 1..12: 2×6 输入仓
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 6; col++) {
                addSlot(new ToggleHandlerSlot(in, row * 6 + col, 96 + col * 18, 48 + row * 18,
                        () -> activeTab == TAB_PROCESS, notify));
            }
        }
        // 13..24: 2×6 输出仓（玩家仅可取出）
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 6; col++) {
                addSlot(new ToggleHandlerSlot(out, row * 6 + col, 240 + col * 18, 48 + row * 18,
                        () -> activeTab == TAB_PROCESS, notify) {
                    @Override public boolean mayPlace(ItemStack stack) { return false; }
                });
            }
        }
        // 25..60: 玩家背包（仅加工页显示）
        addPlayerInventory(playerInv, 101, 140, () -> activeTab == TAB_PROCESS);
    }

    public void setActiveTab(int tab) { this.activeTab = Math.clamp(tab, TAB_PROCESS, TAB_ROUTING); }

    @Override protected Block expectedBlock() { return ModBlocks.PORT_REFINERY.get(); }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        syncPeriodically(5, ExpeditionNetworking::syncPortRefineryTo);
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < PLAYER_START) {
            if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) return ItemStack.EMPTY;
        } else if (ExpeditionDeskBlockEntity.isValidCoreStack(stack)) {
            if (!moveItemStackTo(stack, DUTY_SLOT, DUTY_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, IN_START, IN_END, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(p, stack);
        return copy;
    }
}
