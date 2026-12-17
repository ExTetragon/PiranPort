package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.block.AbstractPortNpcAnchorBlock;
import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.harbor.HarborFacilityOpener;
import com.lex0v0.piranport.content.harbor.HarborLogisticsEngine;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcWanderMath;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 通用港区独立 NPC 锚点方块实体基类：统一不落盘驻员托管、参数化状态提示（杜绝串名）、防重叠站位与零强载开窗。
public abstract class AbstractPortNpcAnchorBlockEntity extends BlockEntity {
    private static final double INTERACT_LOOK_DISTANCE_SQR = 100.0D;
    private static final String TAG_NPC_VISIBLE = "NpcVisible";

    protected @Nullable UUID managedNpcUuid;
    private boolean npcVisible = true;
    private long respawnReadyGameTime;
    private int tickCounter;

    protected AbstractPortNpcAnchorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public abstract HarborFacilityType facilityType();

    public abstract ResourceLocation profileId();

    protected abstract @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl);

    protected abstract Class<? extends AbstractPortNpcEntity> npcEntityClass();

    public final boolean isNpcVisible() {
        return npcVisible;
    }

    protected final void resetNpcVisible() {
        this.npcVisible = true;
    }

    // 是否应当存在驻员实体（关闭显示开关或提督府未任命秘书舰时返回 false，保持空岗不派生）。
    public boolean shouldSpawnNpc() {
        return npcVisible;
    }

    public boolean setNpcVisible(ServerLevel sl, boolean visible, @Nullable ServerPlayer caller) {
        if (caller != null && sl.dimension() == Level.OVERWORLD) {
            BlockPos harborAdm = facilityType() == HarborFacilityType.ADMIRALTY
                    ? worldPosition
                    : HarborRegistrySavedData.findCoveringAdmiralty(sl, worldPosition);
            if (harborAdm != null) {
                var recOpt = HarborRegistrySavedData.findRecord(sl, harborAdm);
                if (recOpt.isPresent() && !HarborLogisticsEngine.canOperateHarbor(recOpt.get(), caller)) {
                    caller.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
                    return false;
                }
            }
        }
        int cdSec = remainingCooldownSeconds(sl);
        if (cdSec > 0) {
            if (caller != null) {
                caller.displayClientMessage(
                        Component.translatable("message.piranport.harbor_anchor.cooldown", npcDisplayTitle(), cdSec), true);
            }
            return false;
        }
        if (this.npcVisible != visible) {
            this.npcVisible = visible;
            setChanged();
        }
        if (!visible) {
            despawnManagedNpc();
            return true;
        }
        if (shouldSpawnNpc() && getManagedNpc() == null && !spawnManagedNpc(sl) && caller != null) {
            caller.displayClientMessage(
                    Component.translatable("message.piranport.harbor_anchor.blocked", npcDisplayTitle()), true);
        }
        return true;
    }

    // 参数化提示名（供「%s 正在休整」「%s 周围净空不足」使用，彻底告别艾拉硬编码串名）。
    public Component npcDisplayTitle() {
        return Component.translatable("entity.piranport." + profileId().getPath());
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

    public void onManagedNpcDied(UUID deadUuid, ServerLevel sl) {
        if (deadUuid == null || !deadUuid.equals(managedNpcUuid)) {
            return;
        }
        managedNpcUuid = null;
        long readyAt = sl.getGameTime() + Config.NPC_RESPAWN_COOLDOWN_TICKS.get();
        this.respawnReadyGameTime = Math.max(this.respawnReadyGameTime, readyAt);
        setChanged();
    }

    public boolean trySummonOrRecall(ServerLevel sl, @Nullable ServerPlayer caller) {
        if (!shouldSpawnNpc()) {
            if (caller != null) {
                Component msg = !npcVisible
                        ? Component.translatable("message.piranport.harbor_anchor.hidden", npcDisplayTitle())
                        : Component.translatable("message.piranport.admiralty.no_secretary");
                caller.displayClientMessage(msg, true);
            }
            return false;
        }
        AbstractPortNpcEntity alive = getManagedNpc();
        if (alive != null) {
            BlockPos spot = findSafeSpawnPos(sl);
            if (spot != null) {
                alive.updateWanderBounds(resolveWanderBounds(sl));
                moveEntityToSpot(alive, spot, true);
                return true;
            }
            if (caller != null) {
                caller.displayClientMessage(
                        Component.translatable("message.piranport.harbor_anchor.blocked", npcDisplayTitle()), true);
            }
            return false;
        }
        int cdSec = remainingCooldownSeconds(sl);
        if (cdSec > 0) {
            if (caller != null) {
                caller.displayClientMessage(
                        Component.translatable("message.piranport.harbor_anchor.cooldown", npcDisplayTitle(), cdSec), true);
            }
            return false;
        }
        boolean spawned = spawnManagedNpc(sl);
        if (!spawned && caller != null) {
            caller.displayClientMessage(
                    Component.translatable("message.piranport.harbor_anchor.blocked", npcDisplayTitle()), true);
        }
        return spawned;
    }

    // 纯内存零强载解析当前游荡范围：已连接港区走提督府 activeRadius，否则走以锚点为中心半径 12 格（25×25）。
    public NpcWanderMath.WanderBounds resolveWanderBounds(ServerLevel sl) {
        if (sl != null && sl.dimension() == Level.OVERWORLD) {
            BlockPos harborAdm = facilityType() == HarborFacilityType.ADMIRALTY
                    ? worldPosition
                    : HarborRegistrySavedData.findCoveringAdmiralty(sl, worldPosition);
            if (harborAdm != null) {
                var recOpt = HarborRegistrySavedData.findRecord(sl, harborAdm);
                if (recOpt.isPresent()) {
                    var rec = recOpt.get();
                    return NpcWanderMath.WanderBounds.linked(
                            rec.admiraltyPos().getX(),
                            rec.admiraltyPos().getY(),
                            rec.admiraltyPos().getZ(),
                            rec.activeRadius());
                }
            }
        }
        return NpcWanderMath.WanderBounds.unlinked(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
    }

    public void reconcileManagedNpc(ServerLevel sl) {
        if (!shouldSpawnNpc()) {
            if (managedNpcUuid != null) {
                despawnManagedNpc();
            }
            return;
        }
        AbstractPortNpcEntity alive = getManagedNpc();
        if (alive != null) {
            NpcWanderMath.WanderBounds bounds = resolveWanderBounds(sl);
            alive.updateWanderBounds(bounds);
            if (NpcWanderMath.shouldHardRecall(
                    bounds, alive.getX(), alive.getY(), alive.getZ(), alive.outOfBoundsTicks())) {
                BlockPos spot = findSafeSpawnPos(sl);
                if (spot != null) {
                    moveEntityToSpot(alive, spot, true);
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
        if (!shouldSpawnNpc()) return false;
        if (getManagedNpc() != null) return true;
        if (remainingCooldownTicks(sl) > 0L) return false;
        BlockPos spot = findSafeSpawnPos(sl);
        if (spot == null) return false;

        AbstractPortNpcEntity npc = createManagedNpc(sl);
        if (npc == null) return false;
        npc.bindAnchor(worldPosition);
        npc.updateWanderBounds(resolveWanderBounds(sl));
        npc.setProfileId(profileId());
        moveEntityToSpot(npc, spot, false);
        if (!sl.addFreshEntity(npc)) {
            return false;
        }
        this.managedNpcUuid = npc.getUUID();
        return true;
    }

    private void moveEntityToSpot(AbstractPortNpcEntity npc, BlockPos spot, boolean pauseStroll) {
        Direction facing = getBlockState().hasProperty(AbstractPortNpcAnchorBlock.FACING)
                ? getBlockState().getValue(AbstractPortNpcAnchorBlock.FACING)
                : Direction.NORTH;
        float yaw = facing.toYRot();
        npc.moveTo(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, yaw, 0.0F);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setDeltaMovement(Vec3.ZERO);
        npc.onRecalledToAnchor(pauseStroll);
    }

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

    protected void beforeLocalOpen(ServerLevel sl) {}

    public void openPortMenu(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        beforeLocalOpen(sl);
        if (shouldSpawnNpc() && getManagedNpc() == null && remainingCooldownTicks(sl) <= 0L) {
            spawnManagedNpc(sl);
        }
        AbstractPortNpcEntity npc = getManagedNpc();
        if (npc != null && npc.distanceToSqr(player) <= INTERACT_LOOK_DISTANCE_SQR) {
            npc.markInteracting(player);
        }
        // 仅从提督府本身或提督府/终端一站式跳转进入的菜单挂载 admiraltyPos；直接右键远端附属设施不挂载，避免点击「返回提督府」因超距把两窗一起关掉。
        BlockPos admiraltyPos = facilityType() == HarborFacilityType.ADMIRALTY ? worldPosition : null;
        HarborFacilityOpener.openFacility(player, facilityType(), worldPosition, admiraltyPos, false);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!npcVisible) {
            tag.putBoolean(TAG_NPC_VISIBLE, false);
        }
        if (respawnReadyGameTime > 0L) {
            tag.putLong("RespawnReadyGameTime", respawnReadyGameTime);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        npcVisible = !tag.contains(TAG_NPC_VISIBLE, Tag.TAG_ANY_NUMERIC) || tag.getBoolean(TAG_NPC_VISIBLE);
        respawnReadyGameTime = tag.getLong("RespawnReadyGameTime");
    }
}
