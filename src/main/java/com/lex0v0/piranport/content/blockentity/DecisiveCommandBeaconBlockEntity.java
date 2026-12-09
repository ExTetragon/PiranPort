package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.block.DecisiveCommandBeaconBlock;
import com.lex0v0.piranport.content.decisive.DecisiveBattleTracker;
import com.lex0v0.piranport.content.decisive.DecisiveBeaconState;
import com.lex0v0.piranport.content.decisive.DecisiveClusterSavedData;
import com.lex0v0.piranport.content.worldgen.structure.DecisiveMainIslandPiece;
import com.lex0v0.piranport.content.worldgen.structure.LoadedSeaMarkerIndex;
import com.lex0v0.piranport.domain.decisive.DecisiveBossVariant;
import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.registry.ModBlockEntities;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 决战主岛中枢信标方块实体：零高频 ticker，持久化 ClusterKey、4 座外围炮台基座坐标及当前状态。
public final class DecisiveCommandBeaconBlockEntity extends BlockEntity {
    private long clusterKey;
    private DecisiveBeaconState beaconState = DecisiveBeaconState.IDLE;
    private @Nullable UUID activeRunId;
    private final List<BlockPos> turretMounts = new ArrayList<>(4);
    private long lastVictoryHighlightUntil;
    private @Nullable DecisiveBossVariant bossVariantOverride;
    private DecisiveBossVariant syncedVariant = DecisiveBossVariant.PACHINA;

    public DecisiveCommandBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DECISIVE_COMMAND_BEACON.get(), pos, state);
        this.clusterKey = DecisiveClusterMath.packClusterKey(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public void configureCluster(long clusterKey, List<BlockPos> mounts) {
        this.clusterKey = clusterKey;
        this.turretMounts.clear();
        if (mounts != null) {
            for (BlockPos m : mounts) {
                if (m != null) this.turretMounts.add(m.immutable());
            }
        }
        setChanged();
        syncToClients();
    }

    public long clusterKey() {
        return clusterKey;
    }

    public DecisiveBeaconState beaconState() {
        return beaconState;
    }

    public @Nullable UUID activeRunId() {
        return activeRunId;
    }

    public long lastVictoryHighlightUntil() {
        return lastVictoryHighlightUntil;
    }

    public @Nullable DecisiveBossVariant bossVariantOverride() {
        return bossVariantOverride;
    }

    public void setBossVariantOverride(@Nullable DecisiveBossVariant variant) {
        this.bossVariantOverride = variant;
        if (variant != null) {
            this.syncedVariant = variant;
        }
        setChanged();
        syncToClients();
    }

    public DecisiveBossVariant resolvedVariant(ServerLevel sl) {
        if (bossVariantOverride != null) {
            return bossVariantOverride;
        }
        return DecisiveBossVariant.forCluster(sl.getSeed(), clusterKey);
    }

    public DecisiveBossVariant clientDisplayVariant() {
        return bossVariantOverride != null ? bossVariantOverride : syncedVariant;
    }

    public List<BlockPos> turretMounts() {
        if (turretMounts.isEmpty()) {
            return DecisiveMainIslandPiece.computeDefaultTurretMounts(worldPosition);
        }
        return List.copyOf(turretMounts);
    }

    public void beginActiveRun(ServerLevel sl, UUID runId, boolean rematch) {
        this.activeRunId = runId;
        this.beaconState = rematch ? DecisiveBeaconState.ACTIVE_REMATCH : DecisiveBeaconState.ACTIVE;
        applyBlockState(sl, this.beaconState, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void finishVictory(ServerLevel sl) {
        this.activeRunId = null;
        this.beaconState = DecisiveBeaconState.CONQUERED;
        this.lastVictoryHighlightUntil = sl.getGameTime() + 1200L;
        applyBlockState(sl, DecisiveBeaconState.CONQUERED, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void resetToPreBattle(ServerLevel sl, boolean conquered) {
        this.activeRunId = null;
        this.beaconState = conquered ? DecisiveBeaconState.CONQUERED : DecisiveBeaconState.IDLE;
        applyBlockState(sl, this.beaconState, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void syncWithSavedData(ServerLevel sl) {
        if (beaconState.isActive()) return;
        boolean conquered = DecisiveClusterSavedData.get(sl).isConquered(clusterKey);
        DecisiveBeaconState expected = conquered ? DecisiveBeaconState.CONQUERED : DecisiveBeaconState.IDLE;
        if (beaconState != expected) {
            beaconState = expected;
            applyBlockState(sl, expected, Block.UPDATE_ALL);
            setChanged();
            syncToClients();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            syncedVariant = resolvedVariant(sl);
            LoadedSeaMarkerIndex.registerBeacon(sl, worldPosition);
            boolean conquered = DecisiveClusterSavedData.get(sl).isConquered(clusterKey);
            if (beaconState.isActive() && !DecisiveBattleTracker.isRunActive(sl, worldPosition, activeRunId)) {
                activeRunId = null;
                beaconState = conquered ? DecisiveBeaconState.CONQUERED : DecisiveBeaconState.IDLE;
                applyBlockState(sl, beaconState, Block.UPDATE_CLIENTS);
                setChanged();
                syncToClients();
            } else if (!beaconState.isActive()) {
                DecisiveBeaconState expected = conquered ? DecisiveBeaconState.CONQUERED : DecisiveBeaconState.IDLE;
                if (beaconState != expected) {
                    beaconState = expected;
                    applyBlockState(sl, expected, Block.UPDATE_CLIENTS);
                    setChanged();
                    syncToClients();
                }
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            LoadedSeaMarkerIndex.unregisterBeacon(sl, worldPosition);
        }
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        if (level instanceof ServerLevel sl) {
            LoadedSeaMarkerIndex.unregisterBeacon(sl, worldPosition);
        }
        super.onChunkUnloaded();
    }

    private void applyBlockState(ServerLevel sl, DecisiveBeaconState next, int flags) {
        BlockState current = getBlockState();
        if (current.hasProperty(DecisiveCommandBeaconBlock.STATE)
                && current.getValue(DecisiveCommandBeaconBlock.STATE) != next) {
            sl.setBlock(worldPosition, current.setValue(DecisiveCommandBeaconBlock.STATE, next), flags);
        }
    }

    private void syncToClients() {
        if (level instanceof ServerLevel sl) {
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("ClusterKey", clusterKey);
        tag.putString("BeaconState", beaconState.name());
        if (activeRunId != null) {
            tag.putUUID("ActiveRunId", activeRunId);
        }
        tag.putLong("VictoryHighlightUntil", lastVictoryHighlightUntil);
        if (bossVariantOverride != null) {
            tag.putString("BossVariantOverride", bossVariantOverride.name());
        }
        ListTag mountsTag = new ListTag();
        for (BlockPos m : turretMounts) {
            CompoundTag mt = new CompoundTag();
            mt.putInt("X", m.getX());
            mt.putInt("Y", m.getY());
            mt.putInt("Z", m.getZ());
            mountsTag.add(mt);
        }
        tag.put("TurretMounts", mountsTag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("ClusterKey")) {
            clusterKey = tag.getLong("ClusterKey");
        }
        try {
            beaconState = tag.contains("BeaconState")
                    ? DecisiveBeaconState.valueOf(tag.getString("BeaconState"))
                    : DecisiveBeaconState.IDLE;
        } catch (IllegalArgumentException ignored) {
            beaconState = DecisiveBeaconState.IDLE;
        }
        activeRunId = tag.hasUUID("ActiveRunId") ? tag.getUUID("ActiveRunId") : null;
        lastVictoryHighlightUntil = tag.getLong("VictoryHighlightUntil");
        bossVariantOverride = tag.contains("BossVariantOverride")
                ? DecisiveBossVariant.fromNullableName(tag.getString("BossVariantOverride"))
                : null;
        if (tag.contains("SyncedVariant")) {
            syncedVariant = DecisiveBossVariant.fromName(tag.getString("SyncedVariant"));
        } else if (bossVariantOverride != null) {
            syncedVariant = bossVariantOverride;
        }
        turretMounts.clear();
        ListTag mountsTag = tag.getList("TurretMounts", Tag.TAG_COMPOUND);
        for (int i = 0; i < mountsTag.size(); i++) {
            CompoundTag mt = mountsTag.getCompound(i);
            turretMounts.add(new BlockPos(mt.getInt("X"), mt.getInt("Y"), mt.getInt("Z")));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putString("BeaconState", beaconState.name());
        tag.putLong("VictoryHighlightUntil", lastVictoryHighlightUntil);
        DecisiveBossVariant display = level instanceof ServerLevel sl ? resolvedVariant(sl) : clientDisplayVariant();
        tag.putString("SyncedVariant", display.name());
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
