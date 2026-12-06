package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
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

// 远征调度台菜单（364×228 三子页签：编队派遣 / 补给输出 / 无线路由；24 核槽随锁定态受服务端硬校验）。
public final class ExpeditionDeskMenu extends AbstractContainerMenu {
    public static final int TAB_DISPATCH = 0;
    public static final int TAB_SUPPLY = 1;
    public static final int TAB_ROUTING = 2;

    public static final int CORE_START = 0;
    public static final int CORE_END = ExpeditionDeskBlockEntity.TOTAL_CORE_SLOTS; // 24
    public static final int AMMO_START = CORE_END; // 24
    public static final int AMMO_END = AMMO_START + ExpeditionDeskBlockEntity.AMMO_SLOTS; // 28
    public static final int OUT_START = AMMO_END; // 28
    public static final int OUT_END = OUT_START + ExpeditionDeskBlockEntity.OUTPUT_SLOTS; // 46
    public static final int PLAYER_START = OUT_END; // 46
    public static final int PLAYER_END = PLAYER_START + 36; // 82

    private final BlockPos pos;
    private final @Nullable ExpeditionDeskBlockEntity blockEntity;
    private final ContainerLevelAccess access;
    private final Player player;
    private int activeTab = TAB_DISPATCH;
    private int selectedTeam;
    private int syncTicker;

    public ExpeditionDeskMenu(int id, Inventory playerInv, FriendlyByteBuf extra) {
        this(id, playerInv, readBe(playerInv, extra.readBlockPos()), null);
    }

    public ExpeditionDeskMenu(int id, Inventory playerInv, ExpeditionDeskBlockEntity be) {
        this(id, playerInv, be, be.getBlockPos());
    }

    private ExpeditionDeskMenu(int id, Inventory playerInv, @Nullable ExpeditionDeskBlockEntity be, @Nullable BlockPos explicitPos) {
        super(ModMenus.EXPEDITION_DESK.get(), id);
        this.blockEntity = be;
        this.pos = explicitPos != null ? explicitPos : (be != null ? be.getBlockPos() : BlockPos.ZERO);
        this.access = be != null && be.getLevel() != null
                ? ContainerLevelAccess.create(be.getLevel(), this.pos) : ContainerLevelAccess.NULL;
        this.player = playerInv.player;

        IItemHandler cores = be != null ? be.coreSlots() : new ItemStackHandler(ExpeditionDeskBlockEntity.TOTAL_CORE_SLOTS);
        IItemHandler ammo = be != null ? be.ammoSlots() : new ItemStackHandler(ExpeditionDeskBlockEntity.AMMO_SLOTS);
        IItemHandler output = be != null ? be.outputSlots() : new ItemStackHandler(ExpeditionDeskBlockEntity.OUTPUT_SLOTS);

        // 0..23: 6 队 × 4 舰装核心槽（仅编队派遣页且对应选中队伍可见）
        for (int t = 0; t < ExpeditionDeskBlockEntity.TEAM_COUNT; t++) {
            final int teamIdx = t;
            for (int c = 0; c < ExpeditionDeskBlockEntity.CORES_PER_TEAM; c++) {
                int sx = 186 + c * 22;
                int sy = 56;
                addSlot(new ToggleHandlerSlot(cores, t * ExpeditionDeskBlockEntity.CORES_PER_TEAM + c, sx, sy,
                        () -> activeTab == TAB_DISPATCH && selectedTeam == teamIdx) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return !isLocked(teamIdx) && ExpeditionDeskBlockEntity.isValidCoreStack(stack);
                    }

                    @Override
                    public boolean mayPickup(Player p) {
                        return !isLocked(teamIdx) && super.mayPickup(p);
                    }

                    @Override
                    public int getMaxStackSize() { return 1; }
                });
            }
        }

        // 24..27: 4 弹药补给槽（补给输出页）
        for (int i = 0; i < ExpeditionDeskBlockEntity.AMMO_SLOTS; i++) {
            addSlot(new ToggleHandlerSlot(ammo, i, 128 + i * 20, 46, () -> activeTab == TAB_SUPPLY) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !stack.isEmpty() && stack.getItem() instanceof AmmunitionItem;
                }
            });
        }

        // 28..45: 3×6 输出仓（补给输出页，玩家仅可取出）
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 6; col++) {
                addSlot(new ToggleHandlerSlot(output, row * 6 + col, 236 + col * 18, 46 + row * 18,
                        () -> activeTab == TAB_SUPPLY) {
                    @Override
                    public boolean mayPlace(ItemStack stack) { return false; }
                });
            }
        }

        // 46..81: 玩家物品栏（派遣页与补给页右下/中下显示，路由页隐藏腾出空间）
        int invX = 186;
        int invY = 140;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new TogglePlayerSlot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18,
                        () -> activeTab != TAB_ROUTING));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new TogglePlayerSlot(playerInv, col, invX + col * 18, invY + 58,
                    () -> activeTab != TAB_ROUTING));
        }
    }

    private boolean isLocked(int teamIdx) {
        if (blockEntity != null) return blockEntity.isTeamCoreLocked(teamIdx);
        var sync = ExpeditionNetworking.clientDeskSync();
        if (sync != null && sync.pos().equals(pos) && teamIdx < sync.teams().size()) {
            byte ord = sync.teams().get(teamIdx).stateOrdinal();
            return ord == ExpeditionDeskBlockEntity.TeamState.RUNNING.ordinal()
                    || ord == ExpeditionDeskBlockEntity.TeamState.PAUSED.ordinal();
        }
        return false;
    }

    private static @Nullable ExpeditionDeskBlockEntity readBe(Inventory inv, BlockPos pos) {
        return inv.player.level().getBlockEntity(pos) instanceof ExpeditionDeskBlockEntity be ? be : null;
    }

    public BlockPos pos() { return pos; }
    public @Nullable ExpeditionDeskBlockEntity blockEntity() { return blockEntity; }
    public int activeTab() { return activeTab; }
    public int selectedTeam() { return selectedTeam; }

    public void setClientView(int tab, int team) {
        this.activeTab = Math.clamp(tab, TAB_DISPATCH, TAB_ROUTING);
        this.selectedTeam = Math.clamp(team, 0, ExpeditionDeskBlockEntity.TEAM_COUNT - 1);
    }

    @Override
    public boolean clickMenuButton(Player p, int id) {
        if (id >= 0 && id < ExpeditionDeskBlockEntity.TEAM_COUNT) {
            this.selectedTeam = id;
            return true;
        }
        return false;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (player instanceof ServerPlayer sp && blockEntity != null && (++syncTicker % 10 == 0)) {
            ExpeditionNetworking.syncDeskTo(sp, blockEntity);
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
            if (index < CORE_END && isLocked(index / ExpeditionDeskBlockEntity.CORES_PER_TEAM)) {
                return ItemStack.EMPTY;
            }
            if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) return ItemStack.EMPTY;
        } else {
            if (ExpeditionDeskBlockEntity.isValidCoreStack(stack)) {
                int start = selectedTeam * ExpeditionDeskBlockEntity.CORES_PER_TEAM;
                if (isLocked(selectedTeam) || !moveItemStackTo(stack, start, start + ExpeditionDeskBlockEntity.CORES_PER_TEAM, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (stack.getItem() instanceof AmmunitionItem) {
                if (!moveItemStackTo(stack, AMMO_START, AMMO_END, false)) return ItemStack.EMPTY;
            } else {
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
        if (blockEntity != null && blockEntity.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
            if (blockEntity.isRemoved()) return false;
            var chunk = sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || chunk.getBlockEntity(pos) != blockEntity) return false;
        }
        return stillValid(access, p, ModBlocks.EXPEDITION_DESK.get());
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
