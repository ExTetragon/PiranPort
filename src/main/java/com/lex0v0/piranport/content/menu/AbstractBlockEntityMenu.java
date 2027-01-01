package com.lex0v0.piranport.content.menu;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

// 方块实体菜单共享基类：统一零强载 getChunkNow stillValid 身份校验、客户端安全 BE 解析、周期同步与可显隐背包/物品槽。
public abstract class AbstractBlockEntityMenu<BE extends BlockEntity> extends AbstractContainerMenu {
    protected final BlockPos pos;
    protected final @Nullable BE blockEntity;
    protected final ContainerLevelAccess access;
    protected final Player player;
    private int syncTicker;

    protected AbstractBlockEntityMenu(MenuType<?> menuType, int containerId, Inventory playerInv,
                                      @Nullable BE blockEntity, @Nullable BlockPos explicitPos) {
        super(menuType, containerId);
        this.blockEntity = blockEntity;
        this.pos = explicitPos != null ? explicitPos : (blockEntity != null ? blockEntity.getBlockPos() : BlockPos.ZERO);
        this.access = blockEntity != null && blockEntity.getLevel() != null
                ? ContainerLevelAccess.create(blockEntity.getLevel(), this.pos) : ContainerLevelAccess.NULL;
        this.player = playerInv.player;
    }

    public static <T extends BlockEntity> @Nullable T readBlockEntity(Inventory inv, BlockPos pos, Class<T> type) {
        var chunk = inv.player.level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        BlockEntity be = chunk == null ? null : chunk.getBlockEntity(pos);
        return type.isInstance(be) ? type.cast(be) : null;
    }

    // 零区块强载 BE 存活与同实例校验（同维、≤8 格、非移除、区块已加载且槽位内仍为同一实例）。
    public static boolean isBlockEntityStillValid(@Nullable BlockEntity be, @Nullable Player player, boolean rejectSpectator) {
        return isCurrentBlockEntity(be, player) && (!rejectSpectator || !player.isSpectator())
                && player.distanceToSqr(be.getBlockPos().getCenter()) <= 64.0D;
    }

    private static boolean isCurrentBlockEntity(@Nullable BlockEntity be, @Nullable Player player) {
        if (player == null || !player.isAlive() || be == null || be.isRemoved()) return false;
        var beLevel = be.getLevel();
        if (beLevel == null || player.level() != beLevel) return false;
        BlockPos p = be.getBlockPos();
        var chunk = beLevel.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(p) == be;
    }

    public static void addPlayerInventorySlots(Consumer<Slot> adder, Inventory inv, int x, int y,
                                               @Nullable BooleanSupplier visible) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int idx = col + row * 9 + 9;
                int sx = x + col * 18;
                int sy = y + row * 18;
                adder.accept(visible == null ? new Slot(inv, idx, sx, sy) : new TogglePlayerSlot(inv, idx, sx, sy, visible));
            }
        }
        for (int col = 0; col < 9; col++) {
            int sx = x + col * 18;
            int sy = y + 58;
            adder.accept(visible == null ? new Slot(inv, col, sx, sy) : new TogglePlayerSlot(inv, col, sx, sy, visible));
        }
    }

    public BlockPos pos() { return pos; }
    public @Nullable BE blockEntity() { return blockEntity; }

    protected abstract Block expectedBlock();

    protected boolean strictStillValid() { return false; }

    protected final void addPlayerInventory(Inventory inv, int x, int y, @Nullable BooleanSupplier visible) {
        addPlayerInventorySlots(this::addSlot, inv, x, y, visible);
    }

    protected final void syncPeriodically(int intervalTicks, BiConsumer<ServerPlayer, BE> syncFn) {
        if (player instanceof ServerPlayer sp && blockEntity != null && (++syncTicker % intervalTicks == 0)) {
            syncFn.accept(sp, blockEntity);
        }
    }

    @Override
    public boolean stillValid(Player p) {
        if (strictStillValid()) {
            if (!isBlockEntityStillValid(blockEntity, p, true)) return false;
        } else if (p instanceof ServerPlayer && !isCurrentBlockEntity(blockEntity, p)) {
            return false;
        }
        return stillValid(access, p, expectedBlock());
    }

    protected static class ToggleHandlerSlot extends SlotItemHandler {
        private final BooleanSupplier visible;
        private final @Nullable Runnable onChanged;

        public ToggleHandlerSlot(IItemHandler handler, int index, int x, int y,
                                 BooleanSupplier visible, @Nullable Runnable onChanged) {
            super(handler, index, x, y);
            this.visible = visible;
            this.onChanged = onChanged;
        }

        @Override public boolean isActive() { return visible.getAsBoolean(); }

        @Override
        public void setChanged() {
            super.setChanged();
            if (onChanged != null) onChanged.run();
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
