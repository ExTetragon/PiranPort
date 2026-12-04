package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.block.AbstractPortNpcAnchorBlock;
import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 通用港区独立 NPC 锚点方块实体基类：按 profileId 隔离 32 格冷却、严格校验死亡回调 UUID、同厅双 NPC 防重叠站位。
public abstract class AbstractPortNpcAnchorBlockEntity extends BlockEntity implements MenuProvider {
    private static final double MAX_LEASH_DISTANCE_SQR = 36.0D;

    protected @Nullable UUID managedNpcUuid;
    private long respawnReadyGameTime;
    private int tickCounter;

    protected AbstractPortNpcAnchorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public abstract ResourceLocation profileId();

    protected abstract @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl);

    protected abstract Class<? extends AbstractPortNpcEntity> npcEntityClass();

    protected String blockedMessageKey() {
        return "message.piranport.harbor_desk.blocked";
    }

    protected String cooldownMessageKey() {
        return "message.piranport.harbor_desk.cooldown";
    }

    public @Nullable UUID managedNpcUuid() {
        return managedNpcUuid;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AbstractPortNpcAnchorBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.tickCounter++;
        if (be.tickCounter == 1 || be.tickCounter % 20 == 0) {
            be.reconcileManagedNpc(sl);
        }
    }

    public long remainingCooldownTicks(ServerLevel sl) {
        return Math.max(0L, respawnReadyGameTime - sl.getGameTime());
    }

    public int remainingCooldownSeconds(ServerLevel sl) {
        long ticks = remainingCooldownTicks(sl);
        return ticks <= 0L ? 0 : (int) ((ticks + 19L) / 20L);
    }

    public @Nullable AbstractPortNpcEntity getManagedNpc() {
        if (managedNpcUuid == null || !(level instanceof ServerLevel sl)) return null;
        Entity ent = sl.getEntity(managedNpcUuid);
        if (npcEntityClass().isInstance(ent) && ent.isAlive() && !ent.isRemoved()) {
            return (AbstractPortNpcEntity) ent;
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

    // 严格核验死亡实例 UUID，非当前托管驻员的死亡回调直接忽略，防止旧实例或异类 NPC 误触发冷却。
    public void onManagedNpcDied(UUID deadUuid, ServerLevel sl) {
        if (deadUuid == null || !deadUuid.equals(managedNpcUuid)) {
            return;
        }
        managedNpcUuid = null;
        long readyAt = sl.getGameTime() + Config.NPC_RESPAWN_COOLDOWN_TICKS.get();
        this.respawnReadyGameTime = Math.max(this.respawnReadyGameTime, readyAt);
        setChanged();
    }

    // 主动尝试派生/召回驻员（界面点击「传召」或右键锚点触发），返回是否已就绪。
    public boolean trySummonOrRecall(ServerLevel sl, @Nullable ServerPlayer caller) {
        AbstractPortNpcEntity alive = getManagedNpc();
        if (alive != null) {
            BlockPos spot = findSafeSpawnPos(sl);
            if (spot != null) {
                moveEntityToSpot(alive, spot);
                return true;
            }
            if (caller != null) {
                caller.displayClientMessage(Component.translatable(blockedMessageKey()), true);
            }
            return false;
        }
        int cdSec = remainingCooldownSeconds(sl);
        if (cdSec > 0) {
            if (caller != null) {
                caller.displayClientMessage(Component.translatable(cooldownMessageKey(), cdSec), true);
            }
            return false;
        }
        boolean spawned = spawnManagedNpc(sl);
        if (!spawned && caller != null) {
            caller.displayClientMessage(Component.translatable(blockedMessageKey()), true);
        }
        return spawned;
    }

    public void reconcileManagedNpc(ServerLevel sl) {
        AbstractPortNpcEntity alive = getManagedNpc();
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

        AbstractPortNpcEntity npc = createManagedNpc(sl);
        if (npc == null) return false;
        npc.bindAnchor(worldPosition);
        npc.setProfileId(profileId());
        moveEntityToSpot(npc, spot);
        if (!sl.addFreshEntity(npc)) {
            return false;
        }
        this.managedNpcUuid = npc.getUUID();
        return true;
    }

    private void moveEntityToSpot(AbstractPortNpcEntity npc, BlockPos spot) {
        Direction facing = getBlockState().hasProperty(AbstractPortNpcAnchorBlock.FACING)
                ? getBlockState().getValue(AbstractPortNpcAnchorBlock.FACING)
                : Direction.NORTH;
        float yaw = facing.toYRot();
        npc.moveTo(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, yaw, 0.0F);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setDeltaMovement(Vec3.ZERO);
    }

    // 优先方块朝向正前方 1 格，次选周围 8 格；仅返回未被其他港区驻员占据的安全点，全被占用时返回 null 复用受阻提示。
    public @Nullable BlockPos findSafeSpawnPos(ServerLevel sl) {
        Direction facing = getBlockState().hasProperty(AbstractPortNpcAnchorBlock.FACING)
                ? getBlockState().getValue(AbstractPortNpcAnchorBlock.FACING)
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
            if (!isSafeSpawnSpot(sl, candidate)) continue;
            if (!isOccupiedByOtherPortNpc(sl, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean isOccupiedByOtherPortNpc(ServerLevel sl, BlockPos feetPos) {
        AABB box = AABB.ofSize(new Vec3(feetPos.getX() + 0.5D, feetPos.getY() + 0.9D, feetPos.getZ() + 0.5D),
                1.2D, 1.8D, 1.2D);
        return !sl.getEntitiesOfClass(AbstractPortNpcEntity.class, box,
                npc -> npc.isAlive() && !npc.isRemoved() && !npc.getUUID().equals(managedNpcUuid)).isEmpty();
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
