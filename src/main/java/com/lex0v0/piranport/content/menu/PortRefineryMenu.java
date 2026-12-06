package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

public final class PortRefineryMenu extends AbstractContainerMenu {
    public static final int TAB_PROCESS = 0;
    public static final int TAB_ROUTING = 1;

    public static final int DUTY_SLOT = 0;
    public static final int IN_START = 1;
    public static final int IN_END = IN_START + PortRefineryBlockEntity.INPUT_SLOTS; // 13
    public static final int OUT_START = IN_END; // 13
    public static final int OUT_END = OUT_START + PortRefineryBlockEntity.OUTPUT_SLOTS; // 25
    public static final int PLAYER_START = OUT_END; // 25
    public static final int PLAYER_END = PLAYER_START + 36; // 61

    private final BlockPos pos;
    private final @Nullable PortRefineryBlockEntity blockEntity;
    private final ContainerLevelAccess access;
    private final Player player;
    private int activeTab = TAB_PROCESS;
    private int syncTicker;

    public PortRefineryMenu(int id, Inventory playerInv, FriendlyByteBuf extra) {
        this(id, playerInv, readBe(playerInv, extra.readBlockPos()), null);
    }

    public PortRefineryMenu(int id, Inventory playerInv, PortRefineryBlockEntity be) {
        this(id, playerInv, be, be.getBlockPos());
    }

    private PortRefineryMenu(int id, Inventory playerInv, @Nullable PortRefineryBlockEntity be, @Nullable BlockPos explicitPos) {
        super(ModMenus.PORT_REFINERY.get(), id);
        this.blockEntity = be;
        this.pos = explicitPos != null ? explicitPos : (be != null ? be.getBlockPos() : BlockPos.ZERO);
        this.access = be != null && be.getLevel() != null
                ? ContainerLevelAccess.create(be.getLevel(), this.pos) : ContainerLevelAccess.NULL;
        this.player = playerInv.player;

        IItemHandler duty = be != null ? be.dutyCoreSlot() : new ItemStackHandler(1);
        IItemHandler in = be != null ? be.inputSlots() : new ItemStackHandler(PortRefineryBlockEntity.INPUT_SLOTS);
        IItemHandler out = be != null ? be.outputSlots() : new ItemStackHandler(PortRefineryBlockEntity.OUTPUT_SLOTS);

        // 0: 值班舰核槽
        addSlot(new ToggleHandlerSlot(duty, 0, 56, 48, () -> activeTab == TAB_PROCESS) {
            @Override public boolean mayPlace(ItemStack stack) { return ExpeditionDeskBlockEntity.isValidCoreStack(stack); }
            @Override public int getMaxStackSize() { return 1; }
        });

        // 1..12: 2×6 输入仓
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 6; col++) {
                addSlot(new ToggleHandlerSlot(in, row * 6 + col, 96 + col * 18, 48 + row * 18,
                        () -> activeTab == TAB_PROCESS));
            }
        }

        // 13..24: 2×6 输出仓（玩家仅可取出）
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 6; col++) {
                addSlot(new ToggleHandlerSlot(out, row * 6 + col, 240 + col * 18, 48 + row * 18,
                        () -> activeTab == TAB_PROCESS) {
                    @Override public boolean mayPlace(ItemStack stack) { return false; }
                });
            }
        }

        // 25..60: 玩家背包（仅加工页显示）
        int invX = 101;
        int invY = 140;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new TogglePlayerSlot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18,
                        () -> activeTab == TAB_PROCESS));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new TogglePlayerSlot(playerInv, col, invX + col * 18, invY + 58,
                    () -> activeTab == TAB_PROCESS));
        }
    }

    private static @Nullable PortRefineryBlockEntity readBe(Inventory inv, BlockPos pos) {
        return inv.player.level().getBlockEntity(pos) instanceof PortRefineryBlockEntity be ? be : null;
    }

    public BlockPos pos() { return pos; }
    public @Nullable PortRefineryBlockEntity blockEntity() { return blockEntity; }
    public void setActiveTab(int tab) { this.activeTab = Math.clamp(tab, TAB_PROCESS, TAB_ROUTING); }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (player instanceof ServerPlayer sp && blockEntity != null && (++syncTicker % 5 == 0)) {
            ExpeditionNetworking.syncPortRefineryTo(sp, blockEntity);
        }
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
        } else {
            if (ExpeditionDeskBlockEntity.isValidCoreStack(stack)) {
                if (!moveItemStackTo(stack, DUTY_SLOT, DUTY_SLOT + 1, false)) return ItemStack.EMPTY;
            } else if (!moveItemStackTo(stack, IN_START, IN_END, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(p, stack);
        return copy;
    }

    @Override
    public boolean stillValid(Player p) {
        if (blockEntity != null && blockEntity.getLevel() instanceof ServerLevel sl) {
            if (blockEntity.isRemoved()) return false;
            var chunk = sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || chunk.getBlockEntity(pos) != blockEntity) return false;
        }
        return stillValid(access, p, ModBlocks.PORT_REFINERY.get());
    }

    private class ToggleHandlerSlot extends SlotItemHandler {
        private final BooleanSupplier visible;
        ToggleHandlerSlot(IItemHandler handler, int index, int x, int y, BooleanSupplier visible) {
            super(handler, index, x, y);
            this.visible = visible;
        }
        @Override public boolean isActive() { return visible.getAsBoolean(); }
        @Override public void setChanged() {
            super.setChanged();
            if (blockEntity != null) blockEntity.notifyInventoryChanged();
        }
    }

    private static final class TogglePlayerSlot extends Slot {
        private final BooleanSupplier visible;
        TogglePlayerSlot(Inventory inv, int index, int x, int y, BooleanSupplier visible) {
            super(inv, index, x, y);
            this.visible = visible;
        }
        @Override public boolean isActive() { return visible.getAsBoolean(); }
    }
}
