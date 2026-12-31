package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.CampaignCommandBuoyBlock;
import com.lex0v0.piranport.content.campaign.CampaignPhase;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.content.worldgen.structure.LoadedSeaMarkerIndex;
import com.lex0v0.piranport.domain.campaign.CampaignDimensionScope;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.registry.ModBlockEntities;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 海上指挥浮标方块实体：纯站点持久化数据容器，不注册高频 ticker；由 CampaignSiteTracker 统筹战役时钟。
public final class CampaignCommandBuoyBlockEntity extends BlockEntity {
    public static final ResourceLocation DEFAULT_OVERWORLD_CAMPAIGN =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "overworld_destroyer_raid");

    private @Nullable ResourceLocation campaignId;
    private CampaignPhase phase = CampaignPhase.IDLE;
    private @Nullable UUID activeRunId;
    private long cooldownUntilGameTime;
    private long extraWaveUntilGameTime;
    private long lastVictoryHighlightUntil;

    // 客户端同步显示缓存（支持服主自定义数据包战役标题与主题色，无需升级全局数据目录协议）。
    private String syncedTitleKey = "campaign.piranport.destroyer_raid";
    private int syncedThemeColor = 0x4CC9FF;

    public CampaignCommandBuoyBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CAMPAIGN_COMMAND_BUOY.get(), pos, state);
    }

    public ResourceLocation campaignId() {
        return campaignId != null ? campaignId : DEFAULT_OVERWORLD_CAMPAIGN;
    }

    public void setCampaignId(ResourceLocation campaignId) {
        if (campaignId != null) {
            this.campaignId = campaignId;
            refreshDisplayMetadata();
            setChanged();
            syncToClients();
        }
    }

    public void ensureDefaultCampaignForDimension() {
        if (level instanceof ServerLevel sl) {
            CampaignDimensionScope scope = AbyssalDimensions.isAbyssalWill(sl)
                    ? CampaignDimensionScope.ABYSSAL_WILL
                    : CampaignDimensionScope.OVERWORLD;
            Optional<SeaCampaignDefinition> existing = campaignId == null ? Optional.empty() : SeaCampaignCatalog.byId(campaignId);
            if (existing.isEmpty() || existing.get().dimensionScope() != scope) {
                long seed = sl.getSeed() ^ worldPosition.asLong();
                SeaCampaignCatalog.pickDeterministic(scope, seed).ifPresent(def -> {
                    this.campaignId = def.id();
                    refreshDisplayMetadata();
                    setChanged();
                    syncToClients();
                });
            } else {
                refreshDisplayMetadata();
            }
        }
    }

    public Optional<SeaCampaignDefinition> resolveDefinition() {
        Optional<SeaCampaignDefinition> direct = campaignId == null ? Optional.empty() : SeaCampaignCatalog.byId(campaignId);
        if (direct.isPresent()) {
            return direct;
        }
        CampaignDimensionScope scope = (level != null && AbyssalDimensions.isAbyssalWill(level))
                ? CampaignDimensionScope.ABYSSAL_WILL
                : CampaignDimensionScope.OVERWORLD;
        return SeaCampaignCatalog.pickDeterministic(scope, worldPosition.asLong());
    }

    public CampaignPhase phase() {
        return phase;
    }

    public @Nullable UUID activeRunId() {
        return activeRunId;
    }

    public long cooldownUntilGameTime() {
        return cooldownUntilGameTime;
    }

    public long lastVictoryHighlightUntil() {
        return lastVictoryHighlightUntil;
    }

    public String displayTitleKey() {
        return syncedTitleKey;
    }

    public int displayThemeColor() {
        return syncedThemeColor;
    }

    public boolean hasFirstCleared(UUID playerUuid) {
        if (level instanceof ServerLevel sl) {
            return CampaignRewardSavedData.get(sl).hasFirstCleared(worldPosition, playerUuid);
        }
        return false;
    }

    public boolean markFirstClearIfAbsent(UUID playerUuid) {
        if (level instanceof ServerLevel sl) {
            return CampaignRewardSavedData.get(sl).markFirstClearIfAbsent(worldPosition, playerUuid);
        }
        return false;
    }

    public long remainingExtraWaveTicks(long nowGameTime) {
        return Math.max(0L, extraWaveUntilGameTime - nowGameTime);
    }

    public long remainingCooldownTicks(long nowGameTime) {
        if (phase != CampaignPhase.COOLDOWN) {
            return 0L;
        }
        return Math.max(0L, cooldownUntilGameTime - nowGameTime);
    }

    public void beginActiveRun(ServerLevel level, UUID runId, boolean ominous) {
        this.phase = ominous ? CampaignPhase.ACTIVE_OMINOUS : CampaignPhase.ACTIVE;
        this.activeRunId = runId;
        this.cooldownUntilGameTime = 0L;
        this.extraWaveUntilGameTime = 0L;
        refreshDisplayMetadata();
        applyPhaseBlockState(level, this.phase, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void offerExtraWave(ServerLevel level, UUID runId, long offerUntilGameTime) {
        this.phase = CampaignPhase.EXTRA_WAVE_OFFERED;
        this.activeRunId = runId;
        this.cooldownUntilGameTime = 0L;
        this.extraWaveUntilGameTime = Math.max(level.getGameTime(), offerUntilGameTime);
        this.lastVictoryHighlightUntil = Math.max(this.lastVictoryHighlightUntil, this.extraWaveUntilGameTime);
        refreshDisplayMetadata();
        applyPhaseBlockState(level, this.phase, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void finishVictoryAndStartCooldown(ServerLevel level, long cooldownTicks) {
        long now = level.getGameTime();
        this.activeRunId = null;
        this.extraWaveUntilGameTime = 0L;
        this.lastVictoryHighlightUntil = now + 1200L;
        long until = cooldownTicks > 0L ? (now + cooldownTicks) : 0L;
        CampaignRewardSavedData.get(level).setSiteCooldownUntil(worldPosition, until, now);
        if (cooldownTicks > 0L) {
            this.phase = CampaignPhase.COOLDOWN;
            this.cooldownUntilGameTime = until;
        } else {
            this.phase = CampaignPhase.IDLE;
            this.cooldownUntilGameTime = 0L;
        }
        refreshDisplayMetadata();
        applyPhaseBlockState(level, this.phase, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void abortWithDebounce(ServerLevel level, long debounceTicks) {
        long now = level.getGameTime();
        this.activeRunId = null;
        this.extraWaveUntilGameTime = 0L;
        long until = debounceTicks > 0L ? (now + debounceTicks) : 0L;
        CampaignRewardSavedData.get(level).setSiteCooldownUntil(worldPosition, until, now);
        if (debounceTicks > 0L) {
            this.phase = CampaignPhase.COOLDOWN;
            this.cooldownUntilGameTime = until;
        } else {
            this.phase = CampaignPhase.IDLE;
            this.cooldownUntilGameTime = 0L;
        }
        refreshDisplayMetadata();
        applyPhaseBlockState(level, this.phase, Block.UPDATE_ALL);
        setChanged();
        syncToClients();
    }

    public void syncPhaseWithClock(ServerLevel level) {
        long now = level.getGameTime();
        if (phase == CampaignPhase.EXTRA_WAVE_OFFERED) {
            if (CampaignSiteTracker.isRunActive(level, worldPosition, activeRunId)) {
                return;
            }
            this.extraWaveUntilGameTime = 0L;
        }
        long savedUntil = CampaignRewardSavedData.get(level).siteCooldownUntil(worldPosition, now);
        if (!phase.isActive() && savedUntil > now) {
            if (phase != CampaignPhase.COOLDOWN || cooldownUntilGameTime != savedUntil) {
                this.phase = CampaignPhase.COOLDOWN;
                this.cooldownUntilGameTime = savedUntil;
                this.activeRunId = null;
                applyPhaseBlockState(level, CampaignPhase.COOLDOWN, Block.UPDATE_ALL);
                setChanged();
                syncToClients();
            }
            return;
        }
        if (phase == CampaignPhase.COOLDOWN && now >= cooldownUntilGameTime) {
            this.phase = CampaignPhase.IDLE;
            this.cooldownUntilGameTime = 0L;
            this.activeRunId = null;
            applyPhaseBlockState(level, CampaignPhase.IDLE, Block.UPDATE_ALL);
            setChanged();
            syncToClients();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            LoadedSeaMarkerIndex.registerBuoy(sl, worldPosition);
            refreshDisplayMetadata();
            long now = sl.getGameTime();
            long savedUntil = CampaignRewardSavedData.get(sl).siteCooldownUntil(worldPosition, now);
            // 冷重启或卸载期结算自愈：若内存 Tracker 已无活跃场次，优先承接 SavedData 权威冷却（防低视距通关绕过冷却），否则复位 IDLE。
            if ((phase.isActive() || phase == CampaignPhase.EXTRA_WAVE_OFFERED)
                    && !CampaignSiteTracker.isRunActive(sl, worldPosition, activeRunId)) {
                this.activeRunId = null;
                this.extraWaveUntilGameTime = 0L;
                if (savedUntil > now) {
                    this.phase = CampaignPhase.COOLDOWN;
                    this.cooldownUntilGameTime = savedUntil;
                    applyPhaseBlockState(sl, CampaignPhase.COOLDOWN, Block.UPDATE_CLIENTS);
                } else {
                    this.phase = CampaignPhase.IDLE;
                    this.cooldownUntilGameTime = 0L;
                    applyPhaseBlockState(sl, CampaignPhase.IDLE, Block.UPDATE_CLIENTS);
                }
                setChanged();
            } else if (!phase.isActive() && savedUntil > now) {
                this.phase = CampaignPhase.COOLDOWN;
                this.cooldownUntilGameTime = savedUntil;
                applyPhaseBlockState(sl, CampaignPhase.COOLDOWN, Block.UPDATE_CLIENTS);
                setChanged();
            } else if (phase == CampaignPhase.COOLDOWN && now >= cooldownUntilGameTime) {
                this.phase = CampaignPhase.IDLE;
                this.cooldownUntilGameTime = 0L;
                applyPhaseBlockState(sl, CampaignPhase.IDLE, Block.UPDATE_CLIENTS);
                setChanged();
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            LoadedSeaMarkerIndex.unregisterBuoy(sl, worldPosition);
        }
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        if (level instanceof ServerLevel sl) {
            LoadedSeaMarkerIndex.unregisterBuoy(sl, worldPosition);
        }
        super.onChunkUnloaded();
    }

    private void applyPhaseBlockState(ServerLevel level, CampaignPhase targetPhase, int flags) {
        BlockState state = getBlockState();
        if (state.hasProperty(CampaignCommandBuoyBlock.PHASE)
                && state.getValue(CampaignCommandBuoyBlock.PHASE) != targetPhase) {
            level.setBlock(worldPosition, state.setValue(CampaignCommandBuoyBlock.PHASE, targetPhase), flags);
        }
    }

    private void refreshDisplayMetadata() {
        Optional<SeaCampaignDefinition> defOpt = campaignId == null ? Optional.empty() : SeaCampaignCatalog.byId(campaignId);
        if (defOpt.isPresent()) {
            this.syncedTitleKey = defOpt.get().titleKey();
            this.syncedThemeColor = defOpt.get().themeColor();
        }
    }

    private void syncToClients() {
        if (level instanceof ServerLevel sl) {
            BlockState state = getBlockState();
            sl.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_ALL);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (campaignId != null) {
            tag.putString("CampaignId", campaignId.toString());
        }
        tag.putString("Phase", phase.getSerializedName());
        if (activeRunId != null) {
            tag.putUUID("ActiveRunId", activeRunId);
        }
        tag.putLong("CooldownUntil", cooldownUntilGameTime);
        tag.putLong("ExtraWaveUntil", extraWaveUntilGameTime);
        tag.putLong("VictoryHighlightUntil", lastVictoryHighlightUntil);
        tag.putString("TitleKey", syncedTitleKey);
        tag.putInt("ThemeColor", syncedThemeColor);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("CampaignId")) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("CampaignId"));
            if (parsed != null) {
                this.campaignId = parsed;
            }
        }
        this.phase = CampaignPhase.byName(tag.getString("Phase"));
        this.activeRunId = tag.hasUUID("ActiveRunId") ? tag.getUUID("ActiveRunId") : null;
        this.cooldownUntilGameTime = tag.getLong("CooldownUntil");
        this.extraWaveUntilGameTime = Math.max(0L, tag.getLong("ExtraWaveUntil"));
        this.lastVictoryHighlightUntil = tag.getLong("VictoryHighlightUntil");
        if (tag.contains("TitleKey")) {
            this.syncedTitleKey = tag.getString("TitleKey");
        }
        if (tag.contains("ThemeColor")) {
            this.syncedThemeColor = tag.getInt("ThemeColor");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        refreshDisplayMetadata();
        CompoundTag tag = new CompoundTag();
        tag.putString("CampaignId", campaignId().toString());
        tag.putString("Phase", phase.getSerializedName());
        tag.putLong("CooldownUntil", cooldownUntilGameTime);
        tag.putLong("ExtraWaveUntil", extraWaveUntilGameTime);
        tag.putLong("VictoryHighlightUntil", lastVictoryHighlightUntil);
        tag.putString("TitleKey", syncedTitleKey);
        tag.putInt("ThemeColor", syncedThemeColor);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
