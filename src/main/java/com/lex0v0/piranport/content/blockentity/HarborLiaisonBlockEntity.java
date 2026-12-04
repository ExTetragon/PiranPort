package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.block.HarborLiaisonDeskBlock;
import com.lex0v0.piranport.content.entity.npc.PortEllaEntity;
import com.lex0v0.piranport.content.menu.PortNpcMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 港务联络台方块实体：唯一托管 1 名不落盘 PortEllaEntity，维护局部重招冷却并安全打开复合界面。
public final class HarborLiaisonBlockEntity extends BlockEntity implements MenuProvider {
    private static final double MAX_LEASH_DISTANCE_SQR = 36.0D;

    private @Nullable UUID managedNpcUuid;
    private long respawnReadyGameTime;
    private int tickCounter;

    public HarborLiaisonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARBOR_LIAISON_DESK.get(), pos, state);
    }

    public @Nullable UUID managedNpcUuid() {
        return managedNpcUuid;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HarborLiaisonBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.tickCounter++;
        if (be.tickCounter == 1 || be.tickCounter % 20 == 0) {
            be.reconcileManagedNpc(sl);
        }
    }

    public long remainingCooldownTicks(ServerLevel sl) {
        long now = sl.getGameTime();
        long local = Math.max(0L, respawnReadyGameTime - now);
        long zone = HarborNpcCooldownSavedData.get(sl).remainingTicks(worldPosition, now);
        return Math.max(local, zone);
    }

    public int remainingCooldownSeconds(ServerLevel sl) {
        long ticks = remainingCooldownTicks(sl);
        return ticks <= 0L ? 0 : (int) ((ticks + 19L) / 20L);
    }

    public @Nullable PortEllaEntity getManagedNpc() {
        if (managedNpcUuid == null || !(level instanceof ServerLevel sl)) return null;
        Entity ent = sl.getEntity(managedNpcUuid);
        if (ent instanceof PortEllaEntity ella && ella.isAlive() && !ella.isRemoved()) {
            return ella;
        }
        return null;
    }

    public void despawnManagedNpc() {
        if (managedNpcUuid != null && level instanceof ServerLevel sl) {
            Entity existing = sl.getEntity(managedNpcUuid);
            if (existing != null && !existing.isRemoved()) {
                existing.discard();
            }
        }
        managedNpcUuid = null;
    }

    public void onManagedNpcDied(UUID deadUuid, ServerLevel sl) {
        if (deadUuid != null && deadUuid.equals(managedNpcUuid)) {
            managedNpcUuid = null;
        }
        long readyAt = sl.getGameTime() + Config.NPC_RESPAWN_COOLDOWN_TICKS.get();
        this.respawnReadyGameTime = Math.max(this.respawnReadyGameTime, readyAt);
        HarborNpcCooldownSavedData.get(sl).recordCooldown(worldPosition, this.respawnReadyGameTime, sl.getGameTime());
        setChanged();
    }

    // 主动尝试派生/召回驻员（界面点击「传召」或右键锚点触发），返回是否已就绪。
    public boolean trySummonOrRecall(ServerLevel sl, @Nullable ServerPlayer caller) {
        PortEllaEntity alive = getManagedNpc();
        if (alive != null) {
            BlockPos spot = findSafeSpawnPos(sl);
            if (spot != null) {
                moveEntityToSpot(alive, spot);
                return true;
            }
            if (caller != null) {
                caller.displayClientMessage(Component.translatable("message.piranport.harbor_desk.blocked"), true);
            }
            return false;
        }
        int cdSec = remainingCooldownSeconds(sl);
        if (cdSec > 0) {
            if (caller != null) {
                caller.displayClientMessage(Component.translatable("message.piranport.harbor_desk.cooldown", cdSec), true);
            }
            return false;
        }
        boolean spawned = spawnManagedNpc(sl);
        if (!spawned && caller != null) {
            caller.displayClientMessage(Component.translatable("message.piranport.harbor_desk.blocked"), true);
        }
        return spawned;
    }

    public void reconcileManagedNpc(ServerLevel sl) {
        PortEllaEntity alive = getManagedNpc();
        if (alive != null) {
            Vec3 anchorCenter = Vec3.atCenterOf(worldPosition);
            if (alive.position().distanceToSqr(anchorCenter) > MAX_LEASH_DISTANCE_SQR) {
                BlockPos spot = findSafeSpawnPos(sl);
                if (spot != null) {
                    moveEntityToSpot(alive, spot);
                }
            }
            return;
        }
        managedNpcUuid = null;
        if (remainingCooldownTicks(sl) > 0L) {
            return;
        }
        spawnManagedNpc(sl);
    }

    public boolean spawnManagedNpc(ServerLevel sl) {
        if (getManagedNpc() != null) return true;
        if (remainingCooldownTicks(sl) > 0L) return false;
        BlockPos spot = findSafeSpawnPos(sl);
        if (spot == null) return false;

        PortEllaEntity ella = ModEntityTypes.PORT_ELLA.get().create(sl);
        if (ella == null) return false;
        ella.bindAnchor(worldPosition);
        ella.setProfileId(NpcCatalog.ELLA_PROFILE_ID);
        moveEntityToSpot(ella, spot);
        if (!sl.addFreshEntity(ella)) {
            return false;
        }
        this.managedNpcUuid = ella.getUUID();
        return true;
    }

    private void moveEntityToSpot(PortEllaEntity ella, BlockPos spot) {
        Direction facing = getBlockState().hasProperty(HarborLiaisonDeskBlock.FACING)
                ? getBlockState().getValue(HarborLiaisonDeskBlock.FACING)
                : Direction.NORTH;
        float yaw = facing.toYRot();
        ella.moveTo(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, yaw, 0.0F);
        ella.setYHeadRot(yaw);
        ella.setYBodyRot(yaw);
        ella.setDeltaMovement(Vec3.ZERO);
    }

    // 优先方块朝向正前方 1 格，次选周围 8 格；要求地面实心支撑 + 2 格非阻塞净空 + 非岩浆/火焰。
    public @Nullable BlockPos findSafeSpawnPos(ServerLevel sl) {
        Direction facing = getBlockState().hasProperty(HarborLiaisonDeskBlock.FACING)
                ? getBlockState().getValue(HarborLiaisonDeskBlock.FACING)
                : Direction.NORTH;
        BlockPos[] candidates = new BlockPos[] {
                worldPosition.relative(facing),
                worldPosition.relative(facing.getClockWise()),
                worldPosition.relative(facing.getCounterClockWise()),
                worldPosition.relative(facing.getOpposite()),
                worldPosition.offset(1, 0, 1),
                worldPosition.offset(1, 0, -1),
                worldPosition.offset(-1, 0, 1),
                worldPosition.offset(-1, 0, -1),
                worldPosition.above()
        };
        for (BlockPos candidate : candidates) {
            if (isSafeSpawnSpot(sl, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isSafeSpawnSpot(ServerLevel sl, BlockPos feetPos) {
        BlockPos below = feetPos.below();
        BlockPos head = feetPos.above();
        BlockState belowState = sl.getBlockState(below);
        if (belowState.getCollisionShape(sl, below).isEmpty()) {
            return false;
        }
        return isClearAndSafe(sl, feetPos) && isClearAndSafe(sl, head);
    }

    private static boolean isClearAndSafe(ServerLevel sl, BlockPos pos) {
        BlockState state = sl.getBlockState(pos);
        if (!state.getCollisionShape(sl, pos).isEmpty()) {
            return false;
        }
        if (state.getFluidState().is(FluidTags.LAVA)) {
            return false;
        }
        return !state.is(Blocks.FIRE) && !state.is(Blocks.SOUL_FIRE) && !state.is(Blocks.CAMPFIRE)
                && !state.is(Blocks.SOUL_CAMPFIRE) && !state.is(Blocks.MAGMA_BLOCK);
    }

    public void openPortMenu(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        if (getManagedNpc() == null && remainingCooldownTicks(sl) <= 0L) {
            spawnManagedNpc(sl);
        }
        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ELLA_PROFILE_ID);
        NpcNetworking.syncLedgerTo(player, this);
        player.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("entity.piranport.port_ella");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new PortNpcMenu(containerId, playerInventory, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (respawnReadyGameTime > 0L) {
            tag.putLong("RespawnReadyGameTime", respawnReadyGameTime);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        respawnReadyGameTime = tag.getLong("RespawnReadyGameTime");
    }
}
