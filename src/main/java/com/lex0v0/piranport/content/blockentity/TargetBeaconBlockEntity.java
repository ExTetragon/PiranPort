package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.content.menu.TargetBeaconMenu;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 演习靶场信标方块实体：持久化演习配置、零玩家绑定地托管最多 1 个不落盘演习靶体，并提供实时统计同步。
public final class TargetBeaconBlockEntity extends BlockEntity implements MenuProvider {
    public static final int DATA_COUNT = 8;

    private TargetBeaconConfig.Domain domain = TargetBeaconConfig.Domain.SURFACE;
    private boolean cruising;
    private TargetBeaconConfig.ArmorTier armorTier = TargetBeaconConfig.ArmorTier.NONE;
    private boolean active = true;

    private @Nullable UUID managedTargetUuid;
    private int tickCounter;

    // 供菜单与界面通过原版 ContainerData 同步的只读状态切片。
    private final ContainerData containerData = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> domain.ordinal();
                case 1 -> cruising ? 1 : 0;
                case 2 -> armorTier.ordinal();
                case 3 -> active ? 1 : 0;
                case 4 -> hasAliveManagedTarget() ? 1 : 0;
                case 5 -> latestWindowHits();
                case 6 -> Math.round(latestWindowDamage() * 10.0F);
                case 7 -> Math.round(latestWindowDps() * 10.0F);
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public TargetBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TARGET_BEACON.get(), pos, state);
    }

    public TargetBeaconConfig.Domain domain() { return domain; }
    public boolean isCruising() { return cruising; }
    public TargetBeaconConfig.ArmorTier armorTier() { return armorTier; }
    public boolean isActive() { return active; }
    public @Nullable UUID managedTargetUuid() { return managedTargetUuid; }
    public ContainerData containerData() { return containerData; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TargetBeaconBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.tickCounter++;
        if (be.tickCounter == 1 || be.tickCounter % 10 == 0) {
            be.reconcileManagedTarget(sl);
        }
    }

    public boolean handleButtonAction(int buttonId) {
        if (!(level instanceof ServerLevel sl)) return false;
        boolean changed = false;
        boolean respawnNeeded = false;
        switch (buttonId) {
            case 0 -> {
                if (domain != TargetBeaconConfig.Domain.SURFACE) {
                    domain = TargetBeaconConfig.Domain.SURFACE;
                    changed = true;
                    respawnNeeded = true;
                }
            }
            case 1 -> {
                if (domain != TargetBeaconConfig.Domain.SUBMERGED) {
                    domain = TargetBeaconConfig.Domain.SUBMERGED;
                    changed = true;
                    respawnNeeded = true;
                }
            }
            case 2 -> {
                if (domain != TargetBeaconConfig.Domain.AERIAL) {
                    domain = TargetBeaconConfig.Domain.AERIAL;
                    changed = true;
                    respawnNeeded = true;
                }
            }
            case 3 -> {
                cruising = !cruising;
                changed = true;
                Entity existing = getManagedTarget();
                if (existing instanceof NavalTargetDummyEntity naval
                        && (naval.isInWall() || !naval.isSurfaceFloating())) {
                    respawnNeeded = true;
                } else {
                    applyConfigToExistingTarget(sl);
                }
            }
            case 4 -> {
                if (armorTier != TargetBeaconConfig.ArmorTier.NONE) {
                    armorTier = TargetBeaconConfig.ArmorTier.NONE;
                    changed = true;
                    applyConfigToExistingTarget(sl);
                }
            }
            case 5 -> {
                if (armorTier != TargetBeaconConfig.ArmorTier.LIGHT) {
                    armorTier = TargetBeaconConfig.ArmorTier.LIGHT;
                    changed = true;
                    applyConfigToExistingTarget(sl);
                }
            }
            case 6 -> {
                if (armorTier != TargetBeaconConfig.ArmorTier.HEAVY) {
                    armorTier = TargetBeaconConfig.ArmorTier.HEAVY;
                    changed = true;
                    applyConfigToExistingTarget(sl);
                }
            }
            case 7 -> {
                active = !active;
                changed = true;
                if (!active) {
                    despawnManagedTarget();
                } else {
                    respawnNeeded = true;
                }
            }
            case 8 -> {
                active = true;
                changed = true;
                respawnNeeded = true;
            }
            case 9 -> {
                clearTargetStats(sl);
                return true;
            }
            default -> {
                return false;
            }
        }
        if (respawnNeeded) {
            despawnManagedTarget();
            if (active) {
                spawnManagedTarget(sl);
            }
        }
        if (changed) {
            setChanged();
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        return true;
    }

    public void despawnManagedTarget() {
        if (managedTargetUuid != null && level instanceof ServerLevel sl) {
            Entity existing = sl.getEntity(managedTargetUuid);
            if (existing != null && !existing.isRemoved()) {
                existing.discard();
            }
        }
        managedTargetUuid = null;
    }

    public @Nullable Entity getManagedTarget() {
        if (managedTargetUuid == null || !(level instanceof ServerLevel sl)) return null;
        Entity ent = sl.getEntity(managedTargetUuid);
        return (ent != null && ent.isAlive() && !ent.isRemoved()) ? ent : null;
    }

    private boolean hasAliveManagedTarget() {
        return getManagedTarget() != null;
    }

    private void reconcileManagedTarget(ServerLevel sl) {
        if (!active) {
            if (managedTargetUuid != null) {
                despawnManagedTarget();
            }
            return;
        }
        Entity existing = getManagedTarget();
        if (existing != null) {
            boolean matchesType = domain == TargetBeaconConfig.Domain.AERIAL
                    ? existing instanceof AerialTargetDummyEntity
                    : existing instanceof NavalTargetDummyEntity;
            if (matchesType) {
                return;
            }
            existing.discard();
            managedTargetUuid = null;
        }
        spawnManagedTarget(sl);
    }

    private void applyConfigToExistingTarget(ServerLevel sl) {
        Entity existing = getManagedTarget();
        if (existing instanceof NavalTargetDummyEntity naval) {
            naval.configureFromBeacon(worldPosition, domain == TargetBeaconConfig.Domain.SUBMERGED, cruising, armorTier);
        } else if (existing instanceof AerialTargetDummyEntity aerial) {
            aerial.configureFromBeacon(worldPosition, cruising, armorTier);
        } else if (active) {
            spawnManagedTarget(sl);
        }
    }

    private void clearTargetStats(ServerLevel sl) {
        Entity existing = getManagedTarget();
        if (existing instanceof NavalTargetDummyEntity naval) {
            naval.clearStats();
        } else if (existing instanceof AerialTargetDummyEntity aerial) {
            aerial.clearStats();
        }
    }

    private void spawnManagedTarget(ServerLevel sl) {
        double cx = worldPosition.getX() + 0.5;
        double cz = worldPosition.getZ() + 0.5;
        if (domain == TargetBeaconConfig.Domain.AERIAL) {
            AerialTargetDummyEntity dummy = ModEntityTypes.AERIAL_TARGET_DUMMY.get().create(sl);
            if (dummy == null) return;
            double targetY = Math.min(sl.getMaxBuildHeight() - 3.0, worldPosition.getY() + TargetBeaconConfig.AERIAL_ALTITUDE);
            Vec3 spawn = new Vec3(cx, targetY, cz);
            dummy.moveTo(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
            dummy.setAnchor(spawn.x, spawn.y, spawn.z);
            dummy.configureFromBeacon(worldPosition, cruising, armorTier);
            if (sl.addFreshEntity(dummy)) {
                managedTargetUuid = dummy.getUUID();
            }
            return;
        }

        NavalTargetDummyEntity dummy = ModEntityTypes.NAVAL_TARGET_DUMMY.get().create(sl);
        if (dummy == null) return;
        boolean submerged = domain == TargetBeaconConfig.Domain.SUBMERGED;
        Vec3 spawn = resolveNavalSpawn(sl, worldPosition, submerged, dummy);
        dummy.moveTo(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
        dummy.setAnchor(spawn.x, spawn.z);
        dummy.configureFromBeacon(worldPosition, submerged, cruising, armorTier);
        if (sl.addFreshEntity(dummy)) {
            managedTargetUuid = dummy.getUUID();
        }
    }

    // 仅在已加载近邻水域内寻找无碰撞、满足水深的安全生成点，严禁把潜靶或水面靶硬刷进实心方块或陆地。
    private static Vec3 resolveNavalSpawn(ServerLevel sl, BlockPos beaconPos, boolean submerged, NavalTargetDummyEntity dummy) {
        final int maxRadius = 8;
        final int targetDepth = (int) Math.ceil(TargetBeaconConfig.SUBMERGED_DEPTH) + 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Vec3 bestPos = null;
        int bestScore = Integer.MIN_VALUE;
        int bestDistSq = Integer.MAX_VALUE;

        for (int dx = -maxRadius; dx <= maxRadius; dx++) {
            for (int dz = -maxRadius; dz <= maxRadius; dz++) {
                int distSq = dx * dx + dz * dz;
                if (distSq > maxRadius * maxRadius) continue;
                int cx = beaconPos.getX() + dx;
                int cz = beaconPos.getZ() + dz;
                cursor.set(cx, beaconPos.getY(), cz);
                if (!sl.isLoaded(cursor)) continue;

                int topWaterY = Integer.MIN_VALUE;
                for (int dy = 1; dy >= -3; dy--) {
                    int y = beaconPos.getY() - 1 + dy;
                    cursor.set(cx, y, cz);
                    if (!sl.getFluidState(cursor).is(FluidTags.WATER)) continue;
                    cursor.set(cx, y + 1, cz);
                    if (!sl.getFluidState(cursor).is(FluidTags.WATER) && !sl.getBlockState(cursor).blocksMotion()) {
                        topWaterY = y;
                        break;
                    }
                }
                if (topWaterY == Integer.MIN_VALUE) continue;

                int depth = 0;
                for (int dy = 0; dy < 12; dy++) {
                    cursor.set(cx, topWaterY - dy, cz);
                    if (sl.getBlockState(cursor).blocksMotion() || !sl.getFluidState(cursor).is(FluidTags.WATER)) {
                        break;
                    }
                    depth++;
                }
                if (depth <= 0) continue;

                cursor.set(cx, topWaterY, cz);
                double surfaceY = topWaterY + sl.getFluidState(cursor).getHeight(sl, cursor);
                double floorTopY = (topWaterY - depth) + 1.0;
                double spawnY;
                if (submerged) {
                    double desiredY = surfaceY - TargetBeaconConfig.SUBMERGED_DEPTH;
                    double maxUnderSurface = surfaceY - Math.max(1.0, dummy.getBbHeight() * 0.75);
                    double minAboveFloor = floorTopY + 1.0;
                    if (minAboveFloor <= maxUnderSurface) {
                        spawnY = net.minecraft.util.Mth.clamp(desiredY, minAboveFloor, maxUnderSurface);
                    } else {
                        spawnY = Math.max(floorTopY + 0.05, Math.min(surfaceY - 0.35, floorTopY + 0.25));
                    }
                } else {
                    spawnY = surfaceY;
                }

                double px = cx + 0.5;
                double pz = cz + 0.5;
                AABB box = dummy.getType().getDimensions().makeBoundingBox(px, spawnY, pz);
                if (!sl.noCollision(box)) continue;

                int score;
                if (submerged) {
                    // 水深优先，同水深下优先距信标 >= 2 格，避免靶体上浮时头顶擦碰信标方块底面。
                    score = Math.min(depth, targetDepth) * 2 + (distSq >= 4 ? 1 : 0);
                } else {
                    // 水面靶优先与信标拉开 >= 2 格避免遮挡，找不到时再退回紧邻水格。
                    score = distSq >= 4 ? 2 : (distSq >= 1 ? 1 : 0);
                }
                if (score > bestScore || (score == bestScore && distSq < bestDistSq)) {
                    bestScore = score;
                    bestDistSq = distSq;
                    bestPos = new Vec3(px, spawnY, pz);
                }
            }
        }
        if (bestPos != null) {
            return bestPos;
        }
        return new Vec3(beaconPos.getX() + 0.5, resolveWaterOrSurfaceY(sl, beaconPos), beaconPos.getZ() + 0.5);
    }

    private static double resolveWaterOrSurfaceY(ServerLevel sl, BlockPos beaconPos) {
        BlockPos below = beaconPos.below();
        var belowFluid = sl.getFluidState(below);
        if (belowFluid.is(FluidTags.WATER)) {
            return below.getY() + belowFluid.getHeight(sl, below);
        }
        var curFluid = sl.getFluidState(beaconPos);
        if (curFluid.is(FluidTags.WATER)) {
            return beaconPos.getY() + curFluid.getHeight(sl, beaconPos);
        }
        return beaconPos.getY() + 0.1;
    }

    private int latestWindowHits() {
        Entity ent = getManagedTarget();
        if (ent instanceof NavalTargetDummyEntity naval) return naval.aggregateWindowHits();
        if (ent instanceof AerialTargetDummyEntity aerial) return aerial.aggregateWindowHits();
        return 0;
    }

    private float latestWindowDamage() {
        Entity ent = getManagedTarget();
        if (ent instanceof NavalTargetDummyEntity naval) return naval.aggregateWindowDamage();
        if (ent instanceof AerialTargetDummyEntity aerial) return aerial.aggregateWindowDamage();
        return 0.0F;
    }

    private float latestWindowDps() {
        Entity ent = getManagedTarget();
        if (ent instanceof NavalTargetDummyEntity naval) return naval.aggregateWindowDps();
        if (ent instanceof AerialTargetDummyEntity aerial) return aerial.aggregateWindowDps();
        return 0.0F;
    }

    @Override
    public void setRemoved() {
        despawnManagedTarget();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        despawnManagedTarget();
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putByte("Domain", (byte) domain.ordinal());
        tag.putBoolean("Cruising", cruising);
        tag.putByte("ArmorTier", (byte) armorTier.ordinal());
        tag.putBoolean("Active", active);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        domain = TargetBeaconConfig.Domain.fromOrdinal(tag.getByte("Domain"));
        cruising = tag.getBoolean("Cruising");
        armorTier = TargetBeaconConfig.ArmorTier.fromOrdinal(tag.getByte("ArmorTier"));
        active = !tag.contains("Active") || tag.getBoolean("Active");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.piranport.naval_target_buoy");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        if (player.isSpectator()) return null;
        return new TargetBeaconMenu(containerId, playerInventory, this, containerData);
    }
}
