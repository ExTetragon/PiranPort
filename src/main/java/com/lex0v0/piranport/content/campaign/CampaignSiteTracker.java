package com.lex0v0.piranport.content.campaign;

import static com.lex0v0.piranport.content.campaign.EncounterTrackerSupport.*;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationGeometry;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.campaign.CampaignObjectiveMode;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.campaign.CampaignReportMath;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.campaign.CampaignWaveSpec;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

// 维度级海域战役唯一运行时钟：统一驱动整波原子提交、脱战计时、节流 BossBar、战中 72 格巡逻抑制与 128 格终端干扰。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class CampaignSiteTracker {
    private static final long ACTIVITY_PERSIST_INTERVAL_TICKS = 200L;

    public enum StartOutcome {
        STARTED,
        ALREADY_ACTIVE,
        PEACEFUL,
        BLOCKED_TERRAIN
    }

    public record PlannedShipSpawn(
            ResourceLocation specId,
            Vec3 pos,
            boolean flagship,
            AbyssalFormationRole role,
            int slotIndex
    ) {}

    private static final class ActiveRun {
        final UUID runId;
        final BlockPos buoyPos;
        final SeaCampaignDefinition definition;
        final boolean ominous;
        final boolean abyssalDimension;
        final ServerBossEvent bossEvent;
        final Set<UUID> participantUuids = new HashSet<>();
        final Set<UUID> waveEntityUuids = new HashSet<>();
        final Set<UUID> killedWaveEntities = new HashSet<>();
        final Set<UUID> waveTargetUuids = new HashSet<>();
        final Set<UUID> killedTargetUuids = new HashSet<>();
        @Nullable UUID waveFlagshipUuid;
        int currentWaveIndex;
        long lastActivityGameTime;
        long lastPersistedActivityTime;
        boolean awaitingNextWave;
        int nextWaveRetryTicks;
        int nextWaveRetryCount;
        int bossBarSyncCooldown;
        int objectiveElapsedTicks;
        int objectiveTargetsSpawned;
        int objectiveTargetsKilled;
        int objectiveTargetsEscaped;
        int reinforceElapsedTicks;
        boolean convoyWarningBroadcasted;
        long extraWaveOfferedUntilTick;
        boolean extraWaveActive;
        long startedGameTime;
        int totalKills;
        int playerDeaths;

        ActiveRun(UUID runId, BlockPos buoyPos, SeaCampaignDefinition definition, boolean ominous,
                  boolean abyssalDimension, ServerBossEvent bossEvent, long lastActivityGameTime) {
            this.runId = runId;
            this.buoyPos = buoyPos.immutable();
            this.definition = definition;
            this.ominous = ominous;
            this.abyssalDimension = abyssalDimension;
            this.bossEvent = bossEvent;
            this.lastActivityGameTime = Math.max(0L, lastActivityGameTime);
            this.lastPersistedActivityTime = this.lastActivityGameTime;
        }
    }

    private static final Map<ResourceKey<Level>, Map<BlockPos, ActiveRun>> ACTIVE_RUNS = new HashMap<>();
    private static final Set<ResourceKey<Level>> LOADED_DIMS = new HashSet<>();

    private CampaignSiteTracker() {}

    // 优先于浮标 onLoad 与敌舰第 20 tick 孤儿清理从维度 SavedData 恢复未结束战局；数据包删改缺失定义时安全复位。
    public static void ensureLoaded(ServerLevel level) {
        if (level == null || !LOADED_DIMS.add(level.dimension())) {
            return;
        }
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(level);
        long now = level.getGameTime();
        rewardData.purgeExpired(now);
        List<CampaignRewardSavedData.PersistedCampaignRun> savedRuns = rewardData.activeRuns();
        if (savedRuns.isEmpty()) {
            return;
        }
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        for (CampaignRewardSavedData.PersistedCampaignRun saved : savedRuns) {
            Optional<SeaCampaignDefinition> defOpt = SeaCampaignCatalog.byId(saved.campaignId());
            if (defOpt.isEmpty() || defOpt.get().waves().isEmpty()
                    || saved.currentWaveIndex() >= defOpt.get().waves().size()) {
                ModLog.warn(ModLog.Event.SEA_CAMPAIGN,
                        "action", "restore_skip_missing_campaign",
                        "campaign", saved.campaignId(),
                        "pos", saved.buoyPos().toShortString());
                rewardData.removeActiveRun(saved.buoyPos());
                CampaignCommandBuoyBlockEntity be = getLoadedBuoy(level, saved.buoyPos());
                if (be != null && be.phase().isActive()) {
                    be.abortWithDebounce(level, 0L);
                }
                continue;
            }
            SeaCampaignDefinition def = defOpt.get();
            ServerBossEvent bossEvent = new ServerBossEvent(
                    buildBossBarTitle(def, saved.currentWaveIndex() + 1, def.waves().size(), saved.ominous()),
                    saved.ominous() ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.RED,
                    BossEvent.BossBarOverlay.NOTCHED_10);
            long activity = saved.lastActivityGameTime() > 0L ? Math.min(saved.lastActivityGameTime(), now) : now;
            ActiveRun run = new ActiveRun(saved.runId(), saved.buoyPos(), def, saved.ominous(),
                    saved.abyssalDimension(), bossEvent, activity);
            run.participantUuids.addAll(saved.participantUuids());
            run.waveEntityUuids.addAll(saved.waveEntityUuids());
            run.killedWaveEntities.addAll(saved.killedWaveEntities());
            run.waveTargetUuids.addAll(saved.waveTargetUuids());
            run.killedTargetUuids.addAll(saved.killedTargetUuids());
            run.waveFlagshipUuid = saved.waveFlagshipUuid();
            run.currentWaveIndex = saved.currentWaveIndex();
            run.awaitingNextWave = saved.awaitingNextWave();
            run.nextWaveRetryTicks = saved.nextWaveRetryTicks();
            run.nextWaveRetryCount = saved.nextWaveRetryCount();
            run.objectiveElapsedTicks = saved.objectiveElapsedTicks();
            run.objectiveTargetsSpawned = saved.objectiveTargetsSpawned();
            run.objectiveTargetsKilled = saved.objectiveTargetsKilled();
            run.objectiveTargetsEscaped = saved.objectiveTargetsEscaped();
            run.reinforceElapsedTicks = saved.reinforceElapsedTicks();
            run.extraWaveOfferedUntilTick = saved.extraWaveOfferedUntilTick();
            run.extraWaveActive = saved.extraWaveActive();
            run.startedGameTime = saved.startedGameTime() > 0L ? saved.startedGameTime() : activity;
            run.totalKills = saved.totalKills();
            run.playerDeaths = saved.playerDeaths();
            if (run.extraWaveOfferedUntilTick <= 0L || run.extraWaveActive) {
                int total = Math.max(1, run.waveEntityUuids.size());
                int alive = Math.max(0, total - run.killedWaveEntities.size());
                bossEvent.setProgress(Mth.clamp((float) alive / total, 0.0F, 1.0F));
            }
            dimRuns.put(run.buoyPos, run);
        }
    }

    public static void reloadFromSavedData(ServerLevel level) {
        if (level == null) return;
        Map<BlockPos, ActiveRun> prev = ACTIVE_RUNS.remove(level.dimension());
        if (prev != null) {
            for (ActiveRun run : prev.values()) {
                run.bossEvent.removeAllPlayers();
            }
        }
        LOADED_DIMS.remove(level.dimension());
        ensureLoaded(level);
    }

    private static void persistRun(ServerLevel level, ActiveRun run) {
        run.lastPersistedActivityTime = run.lastActivityGameTime;
        CampaignRewardSavedData.get(level).putActiveRun(new CampaignRewardSavedData.PersistedCampaignRun(
                run.runId,
                run.buoyPos,
                run.definition.id(),
                run.ominous,
                run.abyssalDimension,
                List.copyOf(run.participantUuids),
                List.copyOf(run.waveEntityUuids),
                List.copyOf(run.killedWaveEntities),
                run.currentWaveIndex,
                run.awaitingNextWave,
                run.nextWaveRetryTicks,
                run.nextWaveRetryCount,
                run.lastActivityGameTime,
                run.objectiveElapsedTicks,
                run.objectiveTargetsSpawned,
                run.objectiveTargetsKilled,
                run.objectiveTargetsEscaped,
                run.extraWaveOfferedUntilTick,
                run.extraWaveActive,
                run.startedGameTime,
                run.totalKills,
                run.playerDeaths,
                List.copyOf(run.waveTargetUuids),
                List.copyOf(run.killedTargetUuids),
                run.waveFlagshipUuid,
                run.reinforceElapsedTicks));
    }

    public static StartOutcome tryStartCampaign(ServerLevel level, BlockPos buoyPos,
                                                CampaignCommandBuoyBlockEntity be,
                                                ServerPlayer starter, boolean ominous) {
        ensureLoaded(level);
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return StartOutcome.PEACEFUL;
        }
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        BlockPos key = buoyPos.immutable();
        if (dimRuns.containsKey(key) || be.phase() != CampaignPhase.IDLE) {
            return StartOutcome.ALREADY_ACTIVE;
        }

        Optional<SeaCampaignDefinition> defOpt = be.resolveDefinition();
        if (defOpt.isEmpty() || defOpt.get().waves().isEmpty()) {
            return StartOutcome.BLOCKED_TERRAIN;
        }
        SeaCampaignDefinition def = defOpt.get();
        UUID runId = UUID.randomUUID();
        CampaignWaveSpec wave0 = def.waves().getFirst();
        WaveSpawnAttempt wave0Attempt = trySpawnWaveAtomically(level, key, runId, def, wave0, ominous);
        List<AbstractAbyssalShipEntity> spawned = wave0Attempt.spawned();
        if (spawned.isEmpty()) {
            return StartOutcome.BLOCKED_TERRAIN;
        }

        ServerBossEvent bossEvent = new ServerBossEvent(
                buildBossBarTitle(def, 1, def.waves().size(), ominous),
                ominous ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.RED,
                BossEvent.BossBarOverlay.NOTCHED_10);
        bossEvent.setProgress(1.0F);

        ActiveRun run = new ActiveRun(runId, key, def, ominous, AbyssalDimensions.isAbyssalWill(level),
                bossEvent, level.getGameTime());
        run.startedGameTime = level.getGameTime();
        run.participantUuids.add(starter.getUUID());
        registerSpawnedWave(run, spawned);
        dimRuns.put(key, run);
        persistRun(level, run);
        be.beginActiveRun(level, runId, ominous);
        syncBossBar(level, run, true);

        Component startMsg = Component.translatable(
                ominous ? "message.piranport.campaign.started_ominous" : "message.piranport.campaign.started",
                Component.translatable(def.titleKey()),
                Component.translatable(def.ominousAffix().titleKey())
        ).withStyle(ominous ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD);
        broadcastNearby(level, key, CampaignRewardMath.LEASH_DISENGAGE_RADIUS, startMsg, true);
        broadcastFormationBanner(level, key, wave0.formation(),
                ominous && def.ominousAffix() == CampaignOminousAffix.ABYSSAL_OFFENSIVE);
        emitAffixAtmosphere(level, key, def.ominousAffix(), ominous);

        ModLog.debug(ModLog.Event.SEA_CAMPAIGN,
                "action", "start",
                "campaign", def.id().toString(),
                "ominous", ominous,
                "wave", 1,
                "spawned", spawned.size(),
                "pos", key.toShortString());
        return StartOutcome.STARTED;
    }

    public static StartOutcome tryAcceptExtraWave(ServerLevel level, BlockPos buoyPos,
                                                  CampaignCommandBuoyBlockEntity be,
                                                  ServerPlayer starter) {
        ensureLoaded(level);
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return StartOutcome.PEACEFUL;
        }
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        BlockPos key = buoyPos.immutable();
        ActiveRun run = dimRuns.get(key);
        if (run == null || run.extraWaveActive || run.extraWaveOfferedUntilTick <= 0L
                || level.getGameTime() >= run.extraWaveOfferedUntilTick) {
            return StartOutcome.ALREADY_ACTIVE;
        }
        CampaignWaveSpec pursuitWave = buildPursuitWaveSpec(run.abyssalDimension);
        WaveSpawnAttempt attempt = trySpawnWaveAtomically(level, key, run.runId, run.definition, pursuitWave, run.ominous, false);
        List<AbstractAbyssalShipEntity> spawned = attempt.spawned();
        if (spawned.isEmpty()) {
            return StartOutcome.BLOCKED_TERRAIN;
        }
        run.extraWaveActive = true;
        run.extraWaveOfferedUntilTick = 0L;
        run.startedGameTime = level.getGameTime();
        run.lastActivityGameTime = level.getGameTime();
        run.totalKills = 0;
        run.playerDeaths = 0;
        run.objectiveElapsedTicks = 0;
        run.reinforceElapsedTicks = 0;
        run.participantUuids.add(starter.getUUID());
        registerSpawnedWave(run, spawned);
        persistRun(level, run);
        be.beginActiveRun(level, run.runId, run.ominous);
        syncBossBar(level, run, true);

        boolean nightTitle = run.definition.isOverworldNightPursueTitle(level.getDayTime(), run.abyssalDimension);
        Component pursueName = Component.translatable(
                nightTitle ? "message.piranport.campaign.pursue_night_name" : "message.piranport.campaign.pursue_day_name");
        broadcastNearby(level, key, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                Component.translatable("message.piranport.campaign.pursue_started",
                        pursueName, Component.translatable(run.definition.titleKey())).withStyle(ChatFormatting.GOLD),
                true);
        broadcastFormationBanner(level, key, pursuitWave.formation(), false);
        return StartOutcome.STARTED;
    }

    private static CampaignWaveSpec buildPursuitWaveSpec(boolean abyssalDimension) {
        List<ResourceLocation> normal = abyssalDimension
                ? List.of(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ca_kappa_elite"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ao_psi_ii"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "dd_beta_iii"))
                : List.of(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ao_psi_ii"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ca_kappa_iii"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "dd_gamma_ii"));
        List<ResourceLocation> ominous = abyssalDimension
                ? List.of(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "bb_xi_elite"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ao_psi_ii"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "cl_eta_iv"))
                : List.of(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ao_psi_ii"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "cl_zeta_iii"),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "cl_eta_iii"));
        return new CampaignWaveSpec(1, AbyssalFormationType.ECHELON, false, normal, ominous, 32, 54);
    }

    public static boolean isRunActive(ServerLevel level, BlockPos buoyPos, @Nullable UUID runId) {
        if (level == null || buoyPos == null || runId == null) {
            return false;
        }
        ensureLoaded(level);
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(level.dimension());
        if (dimRuns == null) {
            return false;
        }
        ActiveRun run = dimRuns.get(buoyPos);
        return run != null && run.runId.equals(runId);
    }

    // 战中 72 格野生深海巡逻/自然刷怪抑制口。
    public static boolean isInsideActiveCampaign(ServerLevel level, BlockPos pos, int radiusBlocks) {
        ensureLoaded(level);
        if (com.lex0v0.piranport.content.decisive.DecisiveBattleTracker.isInsideActiveBattle(level, pos, radiusBlocks)) {
            return true;
        }
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(level.dimension());
        if (dimRuns == null || dimRuns.isEmpty()) return false;
        long r2 = (long) radiusBlocks * radiusBlocks;
        for (ActiveRun run : dimRuns.values()) {
            if (!run.extraWaveActive && run.extraWaveOfferedUntilTick > 0L) {
                continue;
            }
            if (horizDistSqr(pos, run.buoyPos) <= r2) {
                return true;
            }
        }
        return false;
    }

    // 战时 128 格远程提督终端干扰统一判定口（预留给 M4 决战主岛复用）。
    public static boolean isTerminalJammed(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) {
            return false;
        }
        return isInsideActiveCampaign(sl, player.blockPosition(), CampaignRewardMath.LEASH_DISENGAGE_RADIUS);
    }

    public static Component describeActiveProgress(ServerLevel level, BlockPos buoyPos) {
        return describeActiveProgress(level, buoyPos, true);
    }

    public static Component describeActiveProgress(ServerLevel level, BlockPos buoyPos, boolean includeTitle) {
        ensureLoaded(level);
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(level.dimension());
        ActiveRun run = dimRuns == null ? null : dimRuns.get(buoyPos);
        if (run == null) {
            return Component.translatable("message.piranport.campaign.status_idle");
        }
        int remaining = Math.max(0, run.waveEntityUuids.size() - run.killedWaveEntities.size());
        var progress = run.extraWaveActive
                ? Component.translatable("message.piranport.campaign.status_pursuit", remaining)
                : Component.translatable("message.piranport.campaign.status_wave",
                        run.currentWaveIndex + 1, run.definition.waves().size(), remaining);
        return (includeTitle ? Component.translatable("message.piranport.campaign.status_active",
                Component.translatable(run.definition.titleKey()), progress) : progress).withStyle(ChatFormatting.GOLD);
    }

    public static void forceAbort(ServerLevel level, BlockPos buoyPos) {
        ensureLoaded(level);
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(level.dimension());
        if (dimRuns == null) return;
        ActiveRun run = dimRuns.remove(buoyPos);
        if (run != null) {
            abortRun(level, run, "message.piranport.campaign.aborted_retreat");
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (PlayerRiggingRules.isFireControlActive(player)) return;
        if (!player.isShiftKeyDown()) return;
        BlockState clicked = event.getLevel().getBlockState(event.getPos());
        if (!clicked.is(ModBlocks.CAMPAIGN_COMMAND_BUOY.get())
                && !clicked.is(ModBlocks.DECISIVE_COMMAND_BEACON.get())) return;
        // 拦截持物潜行贴脸放方块，始终路由进方块 useItemOn 执行只读状态查询。
        event.setUseBlock(TriState.TRUE);
        event.setUseItem(TriState.FALSE);
    }

    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0.0F) return;
        if (!(event.getEntity() instanceof AbstractAbyssalShipEntity ship) || !ship.isCampaignEnemy()) return;
        if (!(ship.level() instanceof ServerLevel sl)) return;
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof ServerPlayer sp)) return;

        ensureLoaded(sl);
        BlockPos buoyPos = ship.campaignBuoyPos();
        UUID runId = ship.campaignRunId();
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || buoyPos == null || runId == null) return;
        ActiveRun run = dimRuns.get(buoyPos);
        if (run == null || !run.runId.equals(runId)) return;
        run.lastActivityGameTime = sl.getGameTime();
        if (horizDistSqr(sp.blockPosition(), buoyPos) <= (long) CampaignRewardMath.LEASH_DISENGAGE_RADIUS * CampaignRewardMath.LEASH_DISENGAGE_RADIUS
                && run.participantUuids.add(sp.getUUID())) {
            persistRun(sl, run);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer deadPlayer && deadPlayer.level() instanceof ServerLevel sl) {
            ensureLoaded(sl);
            Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
            if (dimRuns != null && !dimRuns.isEmpty()) {
                long r2 = (long) CampaignRewardMath.LEASH_DISENGAGE_RADIUS * CampaignRewardMath.LEASH_DISENGAGE_RADIUS;
                for (ActiveRun run : dimRuns.values()) {
                    if (run.participantUuids.contains(deadPlayer.getUUID())
                            && horizDistSqr(deadPlayer.blockPosition(), run.buoyPos) <= r2) {
                        run.playerDeaths++;
                        persistRun(sl, run);
                    }
                }
            }
            return;
        }
        if (!(event.getEntity() instanceof AbstractAbyssalShipEntity ship) || !ship.isCampaignEnemy()) return;
        if (!(ship.level() instanceof ServerLevel sl)) return;
        ensureLoaded(sl);
        BlockPos buoyPos = ship.campaignBuoyPos();
        UUID runId = ship.campaignRunId();
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || buoyPos == null || runId == null) return;
        ActiveRun run = dimRuns.get(buoyPos);
        if (run == null || !run.runId.equals(runId)) return;

        boolean dirty = false;
        run.lastActivityGameTime = sl.getGameTime();
        if (run.waveEntityUuids.contains(ship.getUUID()) && run.killedWaveEntities.add(ship.getUUID())) {
            run.totalKills++;
            dirty = true;
        }
        if (run.waveTargetUuids.contains(ship.getUUID()) && run.killedTargetUuids.add(ship.getUUID())) {
            run.objectiveTargetsKilled++;
            dirty = true;
        }
        if (event.getSource().getEntity() instanceof ServerPlayer sp
                && horizDistSqr(sp.blockPosition(), buoyPos) <= (long) CampaignRewardMath.LEASH_DISENGAGE_RADIUS * CampaignRewardMath.LEASH_DISENGAGE_RADIUS
                && run.participantUuids.add(sp.getUUID())) {
            dirty = true;
        }
        if (dirty) {
            persistRun(sl, run);
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        if (!(event.getEntity() instanceof AbstractAbyssalShipEntity ship) || !ship.isCampaignEnemy()) return;
        Entity.RemovalReason reason = ship.getRemovalReason();
        // 敌舰真正死亡（KILLED）或被拉进原版传送门跨维（CHANGED_DIMENSION）时移出当前波次；区块卸载（UNLOADED_TO_CHUNK）绝不误判为击杀。
        if (reason != Entity.RemovalReason.KILLED && reason != Entity.RemovalReason.CHANGED_DIMENSION) {
            return;
        }
        ensureLoaded(sl);
        BlockPos buoyPos = ship.campaignBuoyPos();
        UUID runId = ship.campaignRunId();
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || buoyPos == null || runId == null) return;
        ActiveRun run = dimRuns.get(buoyPos);
        if (run != null && run.runId.equals(runId)
                && run.waveEntityUuids.contains(ship.getUUID())
                && run.killedWaveEntities.add(ship.getUUID())) {
            run.totalKills++;
            if (run.waveTargetUuids.contains(ship.getUUID()) && run.killedTargetUuids.add(ship.getUUID())) {
                run.objectiveTargetsKilled++;
            }
            run.lastActivityGameTime = sl.getGameTime();
            persistRun(sl, run);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        ensureLoaded(sl);
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || dimRuns.isEmpty()) return;

        if (sl.getDifficulty() == Difficulty.PEACEFUL) {
            List<ActiveRun> copy = new ArrayList<>(dimRuns.values());
            dimRuns.clear();
            for (ActiveRun run : copy) {
                abortRun(sl, run, "message.piranport.campaign.aborted_peaceful");
            }
            return;
        }

        Iterator<Map.Entry<BlockPos, ActiveRun>> it = dimRuns.entrySet().iterator();
        while (it.hasNext()) {
            ActiveRun run = it.next().getValue();
            if (tickRun(sl, run)) {
                it.remove();
            }
        }
    }

    private static boolean tickRun(ServerLevel sl, ActiveRun run) {
        // 0. 若正处于战后 30s 追击战待接窗（EXTRA_WAVE_OFFERED）：超时则和平收尾转冷却，绝不倒扣已结算保底奖励。
        long now = sl.getGameTime();
        if (!run.extraWaveActive && run.extraWaveOfferedUntilTick > 0L) {
            if (now >= run.extraWaveOfferedUntilTick) {
                finalizeSiteCooldown(sl, run);
                return true;
            }
            if (now % 10L == 0L) {
                sl.sendParticles(ParticleTypes.END_ROD,
                        run.buoyPos.getX() + 0.5, run.buoyPos.getY() + 1.5, run.buoyPos.getZ() + 0.5,
                        8, 0.35, 3.0, 0.35, 0.03);
            }
            return false;
        }

        // 1. 移除 20s 撤退清场：允许玩家回家补给/跑尸无缝续战，仅保留 48,000t（2 游戏日）极长无交战自然退潮兜底。
        if (now < run.lastActivityGameTime) {
            run.lastActivityGameTime = now;
        }
        boolean hasNearbyAliveParticipant = hasAnyAliveParticipantWithin(sl, run);
        if (hasNearbyAliveParticipant) {
            run.lastActivityGameTime = now;
            if (now - run.lastPersistedActivityTime >= ACTIVITY_PERSIST_INTERVAL_TICKS) {
                persistRun(sl, run);
            }
        } else if (now - run.lastActivityGameTime >= CampaignRewardMath.INACTIVITY_EXPIRY_TICKS) {
            abortRun(sl, run, "message.piranport.campaign.aborted_expired");
            return true;
        }

        // 2. 节流刷新 BossBar（每 20t 一次，杜绝每 tick 脏包）。
        if (--run.bossBarSyncCooldown <= 0) {
            run.bossBarSyncCooldown = 20;
            syncBossBar(sl, run, false);
        }

        // 3. 高难词缀轻量氛围粒子（每 20t 在战场中心点缀，不加硬控减益）。
        if (run.ominous && sl.getGameTime() % 20L == 0L) {
            emitAffixAtmosphere(sl, run.buoyPos, run.definition.ominousAffix(), true);
        }

        // 4. 若正在等待下一波增援（区分「环带区块未就绪暂停」与「已就绪但真地形受阻」）。
        if (run.awaitingNextWave) {
            if (!hasNearbyAliveParticipant) {
                return false;
            }
            if (--run.nextWaveRetryTicks > 0) {
                return false;
            }
            int nextIdx = run.currentWaveIndex + 1;
            CampaignWaveSpec nextWave = run.definition.waves().get(nextIdx);
            WaveSpawnAttempt attempt = trySpawnWaveAtomically(
                    sl, run.buoyPos, run.runId, run.definition, nextWave, run.ominous, true);
            if (!attempt.spawned().isEmpty()) {
                advanceToWave(sl, run, nextIdx, attempt.spawned(), nextWave.formation());
                return false;
            }
            if (!attempt.anyCandidateUnloaded()) {
                run.nextWaveRetryCount++;
                if (run.nextWaveRetryCount >= CampaignRewardMath.SUBSEQUENT_WAVE_MAX_RETRIES) {
                    abortRun(sl, run, "message.piranport.campaign.aborted_wave_blocked");
                    return true;
                }
            }
            run.nextWaveRetryTicks = CampaignRewardMath.SUBSEQUENT_WAVE_RETRY_INTERVAL_TICKS;
            return false;
        }

        // 5. 按目标模式裁决本波是否破波或推进。
        boolean waveCleared;
        if (run.extraWaveActive) {
            waveCleared = run.killedWaveEntities.size() >= run.waveEntityUuids.size();
            if (!waveCleared) {
                return false;
            }
            completeExtraWaveVictory(sl, run);
            return true;
        }

        CampaignObjectiveMode mode = run.definition.objectiveMode();
        if (mode == CampaignObjectiveMode.CONVOY_INTERCEPT) {
            run.objectiveElapsedTicks++;
            int escapeTicks = run.definition.objectiveParams().escapeTicks();
            int remainingEscape = escapeTicks - run.objectiveElapsedTicks;
            if (remainingEscape <= 600 && !run.convoyWarningBroadcasted) {
                run.convoyWarningBroadcasted = true;
                sl.playSound(null, run.buoyPos, ModSounds.CAMPAIGN_ALERT.get(), SoundSource.HOSTILE, 1.15F, 1.05F);
                broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                        Component.translatable("message.piranport.campaign.convoy_escape_warning")
                                .withStyle(ChatFormatting.RED), true);
            }
            boolean allAoSunk = !run.waveTargetUuids.isEmpty()
                    && run.killedTargetUuids.containsAll(run.waveTargetUuids);
            if (allAoSunk) {
                disengageSurvivingEscorts(sl, run.waveEntityUuids, run.waveTargetUuids);
                waveCleared = true;
            } else if (run.objectiveElapsedTicks >= escapeTicks) {
                int escapedThisWave = 0;
                for (UUID aoId : run.waveTargetUuids) {
                    if (!run.killedTargetUuids.contains(aoId)) {
                        escapedThisWave++;
                    }
                }
                run.objectiveTargetsEscaped += escapedThisWave;
                discardAliveEntities(sl, run.waveEntityUuids);
                broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                        Component.translatable("message.piranport.campaign.convoy_wave_escaped", escapedThisWave)
                                .withStyle(ChatFormatting.YELLOW), true);
                waveCleared = true;
            } else {
                waveCleared = false;
            }
        } else if (mode == CampaignObjectiveMode.FLAGSHIP_DECAPITATION) {
            boolean flagshipKilled = run.waveFlagshipUuid != null && run.killedWaveEntities.contains(run.waveFlagshipUuid);
            if (flagshipKilled) {
                disengageSurvivingEscorts(sl, run.waveEntityUuids, Set.of());
                waveCleared = true;
            } else {
                waveCleared = run.killedWaveEntities.size() >= run.waveEntityUuids.size();
                if (!waveCleared) {
                    tickFlagshipReinforcement(sl, run);
                }
            }
        } else {
            waveCleared = run.killedWaveEntities.size() >= run.waveEntityUuids.size();
        }

        if (!waveCleared) {
            return false;
        }

        // 当前波次已肃清：推进下一波或胜利结算。
        int nextIdx = run.currentWaveIndex + 1;
        if (nextIdx >= run.definition.waves().size()) {
            return completeVictory(sl, run);
        }

        CampaignWaveSpec nextWave = run.definition.waves().get(nextIdx);
        WaveSpawnAttempt attempt = trySpawnWaveAtomically(
                sl, run.buoyPos, run.runId, run.definition, nextWave, run.ominous, true);
        if (!attempt.spawned().isEmpty()) {
            advanceToWave(sl, run, nextIdx, attempt.spawned(), nextWave.formation());
            return false;
        }
        run.awaitingNextWave = true;
        run.nextWaveRetryCount = attempt.anyCandidateUnloaded() ? 0 : 1;
        run.nextWaveRetryTicks = CampaignRewardMath.SUBSEQUENT_WAVE_RETRY_INTERVAL_TICKS;
        persistRun(sl, run);
        return false;
    }

    private static void advanceToWave(ServerLevel sl, ActiveRun run, int nextIdx,
                                      List<AbstractAbyssalShipEntity> spawned,
                                      AbyssalFormationType formation) {
        run.currentWaveIndex = nextIdx;
        run.awaitingNextWave = false;
        run.nextWaveRetryCount = 0;
        run.nextWaveRetryTicks = 0;
        run.objectiveElapsedTicks = 0;
        run.reinforceElapsedTicks = 0;
        run.convoyWarningBroadcasted = false;
        run.lastActivityGameTime = sl.getGameTime();
        registerSpawnedWave(run, spawned);
        persistRun(sl, run);
        syncBossBar(sl, run, true);
        sl.playSound(null, run.buoyPos, ModSounds.CAMPAIGN_WAVE_START.get(), SoundSource.HOSTILE, 0.95F, 1.0F);
        broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                Component.translatable("message.piranport.campaign.next_wave",
                        nextIdx + 1, run.definition.waves().size()).withStyle(ChatFormatting.YELLOW),
                true);
        broadcastFormationBanner(sl, run.buoyPos, formation,
                run.ominous && run.definition.ominousAffix() == CampaignOminousAffix.ABYSSAL_OFFENSIVE);
    }

    private static void registerSpawnedWave(ActiveRun run, List<AbstractAbyssalShipEntity> spawned) {
        run.waveEntityUuids.clear();
        run.killedWaveEntities.clear();
        run.waveTargetUuids.clear();
        run.killedTargetUuids.clear();
        run.waveFlagshipUuid = null;
        for (AbstractAbyssalShipEntity ship : spawned) {
            run.waveEntityUuids.add(ship.getUUID());
            if (ship.isFlagship() && run.waveFlagshipUuid == null) {
                run.waveFlagshipUuid = ship.getUUID();
            }
            if (run.definition.objectiveMode() == CampaignObjectiveMode.CONVOY_INTERCEPT
                    && ship.activeSpec().hullClass() == AbyssalHullClass.SUPPLY_SHIP) {
                run.waveTargetUuids.add(ship.getUUID());
                run.objectiveTargetsSpawned++;
            }
        }
    }

    private static void disengageSurvivingEscorts(ServerLevel sl, Set<UUID> waveIds, Set<UUID> excludeIds) {
        for (UUID id : waveIds) {
            if (excludeIds.contains(id)) continue;
            if (sl.getEntity(id) instanceof AbstractAbyssalShipEntity ship && ship.isAlive()) {
                ship.beginCampaignDisengage(200);
            }
        }
    }

    private static void tickFlagshipReinforcement(ServerLevel sl, ActiveRun run) {
        var params = run.definition.objectiveParams();
        if (++run.reinforceElapsedTicks < params.reinforceIntervalTicks()) {
            return;
        }
        run.reinforceElapsedTicks = 0;
        int aliveCount = 0;
        for (UUID id : run.waveEntityUuids) {
            if (!run.killedWaveEntities.contains(id) && sl.getEntity(id) != null) {
                aliveCount++;
            }
        }
        if (aliveCount >= params.maxAliveCap()) {
            return;
        }
        String[] choices = {"dd_beta_iii", "dd_tau_iv", "dd_delta_iii"};
        ResourceLocation specId = ResourceLocation.fromNamespaceAndPath(
                PiranPort.MODID, choices[sl.getRandom().nextInt(choices.length)]);
        int seaLevel = resolveEffectiveSeaLevel(sl, run.buoyPos);
        double angle = sl.getRandom().nextDouble() * Math.PI * 2.0;
        double radius = 40.0 + sl.getRandom().nextDouble() * 14.0;
        double tx = run.buoyPos.getX() + 0.5 + Math.cos(angle) * radius;
        double tz = run.buoyPos.getZ() + 0.5 + Math.sin(angle) * radius;
        boolean[] ignored = {false};
        Vec3 pos = findValidWaterSlotNear(sl, run.buoyPos, tx, tz, seaLevel, false, ignored);
        if (pos == null) return;
        AbstractAbyssalShipEntity added = AbyssalShipSpawner.spawnCampaignReinforcement(
                sl, specId, pos, run.buoyPos, run.runId,
                run.ominous ? run.definition.ominousAffix() : null);
        if (added != null) {
            run.waveEntityUuids.add(added.getUUID());
            persistRun(sl, run);
            broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                    Component.translatable("message.piranport.campaign.flagship_strike_reinforcement")
                            .withStyle(ChatFormatting.RED), true);
        }
    }

    private static boolean completeVictory(ServerLevel sl, ActiveRun run) {
        run.bossEvent.removeAllPlayers();
        if (run.definition.objectiveMode() == CampaignObjectiveMode.CONVOY_INTERCEPT
                && run.objectiveTargetsSpawned > 0
                && (run.objectiveTargetsKilled == 0
                || run.objectiveTargetsKilled * 2 < run.objectiveTargetsSpawned)) {
            abortRun(sl, run, "message.piranport.campaign.aborted_convoy_escaped");
            return true;
        }

        long now = sl.getGameTime();
        long clearTicks = Math.max(1L, now - run.startedGameTime);
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);
        RandomSource rng = sl.getRandom();
        boolean fullConvoySink = run.definition.objectiveMode() == CampaignObjectiveMode.CONVOY_INTERCEPT
                && run.objectiveTargetsEscaped == 0 && run.objectiveTargetsKilled > 0;
        boolean partialConvoySink = run.definition.objectiveMode() == CampaignObjectiveMode.CONVOY_INTERCEPT
                && run.objectiveTargetsEscaped > 0;
        CampaignReportMath.Grade grade = CampaignReportMath.evaluateGrade(
                run.definition.objectiveMode(), run.abyssalDimension,
                clearTicks, run.playerDeaths, run.objectiveTargetsEscaped);
        boolean offerPursuit = run.ominous || rng.nextDouble() < 0.35;

        List<ServerPlayer> onlineParticipants = new ArrayList<>();
        boolean anyFirstClear = false;
        for (UUID participantUuid : run.participantUuids) {
            ServerPlayer sp = RewardChestSupport.asEligibleActivePlayer(sl.getServer().getPlayerList().getPlayer(participantUuid));
            if (sp != null) {
                onlineParticipants.add(sp);
                if (rewardData.markFirstClearIfAbsent(run.buoyPos, participantUuid)) {
                    anyFirstClear = true;
                }
            }
        }
        int baseTickets = CampaignRewardMath.computeTickets(
                run.definition, run.ominous, anyFirstClear, rng.nextDouble());
        int ticketsBeforeBonus = partialConvoySink
                ? Math.max(1, (int) Math.ceil(baseTickets * 0.70))
                : baseTickets;
        double ticketBonus = RewardChestSupport.sumOnlineCombatBonus(
                sl, run.participantUuids, EngineeringTechMath.EFFECT_COMBAT_TICKET_BONUS);
        int tickets = EngineeringTechMath.applyExpectedBonus(ticketsBeforeBonus, ticketBonus, rng.nextDouble());
        int blueprints = CampaignRewardSavedData.computeCampaignBlueprints(
                run.abyssalDimension, run.ominous, anyFirstClear, partialConvoySink);

        List<ItemStack> rewards = new ArrayList<>();
        RewardChestSupport.addChunked(rewards, ModItems.REQUISITION_TICKET.get(), tickets);
        rewards.addAll(CampaignRewardSavedData.buildVictoryExtras(
                run.abyssalDimension, run.ominous, blueprints, rng));
        if (fullConvoySink) {
            if (run.abyssalDimension) {
                rewards.add(com.lex0v0.piranport.content.item.FuelBarrelItem.createAbyssalRewardFuelBarrel(rng));
            } else {
                rewards.add(new ItemStack(ModItems.FUEL_OIL_BUCKET.get(), 1));
            }
        }

        boolean grantedFirstRelay = false;
        int bonusRelayCores = 0;
        if (run.abyssalDimension) {
            List<ServerPlayer> firstRelayPlayers = new ArrayList<>();
            for (ServerPlayer sp : onlineParticipants) {
                if (!sp.getData(ModAttachments.PLAYER_NPC_LEDGER).abyssalCampaignRelayClaimed()) {
                    firstRelayPlayers.add(sp);
                }
            }
            if (!firstRelayPlayers.isEmpty()) {
                rewards.add(new ItemStack(ModItems.DIMENSIONAL_RELAY_CORE.get(), 1));
                grantedFirstRelay = true;
                for (ServerPlayer sp : firstRelayPlayers) {
                    sp.getData(ModAttachments.PLAYER_NPC_LEDGER).markAbyssalCampaignRelayClaimed();
                    NpcNetworking.syncLedgerTo(sp, null);
                }
            } else if (rng.nextDouble() < CampaignRewardMath.FIRST_CLEAR_RELAY_FALLBACK_CHANCE) {
                rewards.add(new ItemStack(ModItems.DIMENSIONAL_RELAY_CORE.get(), 1));
                bonusRelayCores = 1;
            }
        }

        List<BlockPos> placedChests = RewardChestSupport.spawnRewardChests(sl, run.buoyPos, rewards, true, null);
        Component locationMsg = RewardChestSupport.formatLocationMessage(placedChests);

        for (UUID participantUuid : run.participantUuids) {
            boolean isNewRecord = rewardData.recordBestClearIfFaster(run.definition.id(), participantUuid, clearTicks);
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(participantUuid);
            if (sp != null) {
                ModAdvancements.grant(sp, ModAdvancements.FIRST_SEA_CAMPAIGN);
                ModAdvancements.award(sp, ModAdvancements.ALL_CAMPAIGN_MODES,
                        run.definition.objectiveMode().name().toLowerCase(Locale.ROOT));
                if (run.abyssalDimension) {
                    ModAdvancements.grant(sp, ModAdvancements.ABYSSAL_SEA_CAMPAIGN);
                }
                if (run.ominous) {
                    ModAdvancements.grant(sp, ModAdvancements.OMINOUS_SEA_CAMPAIGN);
                }
                sp.displayClientMessage(Component.translatable("message.piranport.campaign.victory",
                        Component.translatable(run.definition.titleKey()), tickets, blueprints)
                        .withStyle(ChatFormatting.GOLD), true);
                sendThreeLineBattleReport(sp, run, grade, clearTicks, isNewRecord, tickets, blueprints, offerPursuit);
                sp.sendSystemMessage(locationMsg);
                if (grantedFirstRelay) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.campaign.first_relay_core_claimed")
                            .withStyle(ChatFormatting.AQUA));
                } else if (bonusRelayCores > 0) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.campaign.bonus_relay_core_claimed",
                            bonusRelayCores).withStyle(ChatFormatting.AQUA));
                }
                sp.playNotifySound(
                        (run.ominous || grade == CampaignReportMath.Grade.SS)
                                ? ModSounds.CAMPAIGN_VICTORY_OMINOUS.get()
                                : ModSounds.CAMPAIGN_VICTORY.get(),
                        SoundSource.AMBIENT, 0.85F, 1.0F);
            }
        }

        ModLog.debug(ModLog.Event.SEA_CAMPAIGN,
                "action", "victory",
                "campaign", run.definition.id().toString(),
                "ominous", run.ominous,
                "grade", grade.name(),
                "clearTicks", clearTicks,
                "participants", run.participantUuids.size(),
                "offerPursuit", offerPursuit,
                "pos", run.buoyPos.toShortString());

        if (offerPursuit) {
            run.extraWaveOfferedUntilTick = now + 600L;
            run.lastActivityGameTime = now;
            persistRun(sl, run);
            CampaignCommandBuoyBlockEntity be = getLoadedBuoy(sl, run.buoyPos);
            if (be != null) {
                be.offerExtraWave(sl, run.runId, run.extraWaveOfferedUntilTick);
            }
            boolean nightTitle = run.definition.isOverworldNightPursueTitle(sl.getDayTime(), run.abyssalDimension);
            Component pursueName = Component.translatable(
                    nightTitle ? "message.piranport.campaign.pursue_night_name" : "message.piranport.campaign.pursue_day_name");
            broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                    Component.translatable("message.piranport.campaign.pursue_offered", pursueName)
                            .withStyle(ChatFormatting.GOLD), false);
            return false;
        }

        finalizeSiteCooldown(sl, run);
        return true;
    }

    private static void completeExtraWaveVictory(ServerLevel sl, ActiveRun run) {
        run.bossEvent.removeAllPlayers();
        long now = sl.getGameTime();
        long clearTicks = Math.max(1L, now - run.startedGameTime);
        RandomSource rng = sl.getRandom();
        CampaignReportMath.Grade grade = CampaignReportMath.evaluateGrade(
                CampaignObjectiveMode.ANNIHILATION, run.abyssalDimension, clearTicks, run.playerDeaths, 0);
        double archiveChance = CampaignRewardMath.pursuitArchiveChance(run.abyssalDimension);
        boolean nightTitle = run.definition.isOverworldNightPursueTitle(sl.getDayTime(), run.abyssalDimension);
        Component pursueName = Component.translatable(
                nightTitle ? "message.piranport.campaign.pursue_night_name" : "message.piranport.campaign.pursue_day_name");

        int baseRoll = CampaignRewardMath.computeTickets(run.definition, false, false, rng.nextDouble());
        int baseBonusTickets = CampaignRewardMath.pursuitTickets(baseRoll);
        double ticketBonus = RewardChestSupport.sumOnlineCombatBonus(
                sl, run.participantUuids, EngineeringTechMath.EFFECT_COMBAT_TICKET_BONUS);
        int bonusTickets = EngineeringTechMath.applyExpectedBonus(baseBonusTickets, ticketBonus, rng.nextDouble());
        List<ItemStack> rewards = new ArrayList<>();
        RewardChestSupport.addChunked(rewards, ModItems.REQUISITION_TICKET.get(), bonusTickets);
        rewards.add(new ItemStack(ModItems.OUTFITTING_BLUEPRINT.get(), 1));
        rewards.add(run.abyssalDimension
                ? com.lex0v0.piranport.content.item.FuelBarrelItem.createAbyssalRewardFuelBarrel(rng)
                : new ItemStack(ModItems.FUEL_OIL_BUCKET.get(), 1));
        if (rng.nextDouble() < archiveChance) {
            rewards.add(new ItemStack(ModItems.ABYSSAL_COMBAT_ARCHIVE.get(), 1));
        }
        List<BlockPos> placedChests = RewardChestSupport.spawnRewardChests(sl, run.buoyPos, rewards, true, null);
        Component locationMsg = RewardChestSupport.formatLocationMessage(placedChests);

        for (UUID participantUuid : run.participantUuids) {
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(participantUuid);
            if (sp != null) {
                sp.displayClientMessage(Component.translatable("message.piranport.campaign.pursue_victory",
                        pursueName, bonusTickets).withStyle(ChatFormatting.GOLD), true);
                sp.sendSystemMessage(Component.translatable("message.piranport.campaign.report_pursue_line",
                        pursueName, Component.literal(grade.name()),
                        CampaignReportMath.formatDurationMmSsTenths(clearTicks),
                        bonusTickets).withStyle(ChatFormatting.GREEN));
                sp.sendSystemMessage(locationMsg);
                sp.playNotifySound(ModSounds.CAMPAIGN_VICTORY_OMINOUS.get(), SoundSource.AMBIENT, 0.85F, 1.0F);
            }
        }
        finalizeSiteCooldown(sl, run);
    }

    private static void finalizeSiteCooldown(ServerLevel sl, ActiveRun run) {
        long now = sl.getGameTime();
        long cooldownTicks = Math.max(0, Config.CAMPAIGN_SITE_COOLDOWN_SECONDS.get()) * 20L;
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);
        rewardData.removeActiveRun(run.buoyPos);
        rewardData.setSiteCooldownUntil(run.buoyPos, cooldownTicks > 0L ? now + cooldownTicks : 0L, now);
        CampaignCommandBuoyBlockEntity be = getLoadedBuoy(sl, run.buoyPos);
        if (be != null) {
            be.finishVictoryAndStartCooldown(sl, cooldownTicks);
        }
    }

    private static void sendThreeLineBattleReport(
            ServerPlayer sp, ActiveRun run, CampaignReportMath.Grade grade,
            long clearTicks, boolean isNewRecord, int tickets, int blueprints, boolean offerPursuit) {
        Component affixComp = run.ominous
                ? Component.translatable(run.definition.ominousAffix().titleKey())
                : Component.translatable("message.piranport.campaign.affix_none");
        sp.sendSystemMessage(Component.translatable("message.piranport.campaign.report_line_1",
                Component.translatable(run.definition.titleKey()),
                affixComp,
                Component.literal(grade.name()))
                .withStyle(grade == CampaignReportMath.Grade.SS ? ChatFormatting.GOLD : ChatFormatting.AQUA));
        Component recordTag = isNewRecord
                ? Component.translatable("message.piranport.campaign.report_new_record")
                : Component.empty();
        sp.sendSystemMessage(Component.translatable("message.piranport.campaign.report_line_2",
                CampaignReportMath.formatDurationMmSsTenths(clearTicks),
                run.totalKills,
                recordTag).withStyle(ChatFormatting.GRAY));
        Component pursueHint = offerPursuit
                ? Component.translatable("message.piranport.campaign.report_pursue_tag")
                : Component.empty();
        sp.sendSystemMessage(Component.translatable("message.piranport.campaign.report_line_3",
                tickets, blueprints, pursueHint).withStyle(ChatFormatting.GREEN));
    }

    private static void abortRun(ServerLevel sl, ActiveRun run, String messageKey) {
        run.bossEvent.removeAllPlayers();
        long now = sl.getGameTime();
        discardAliveEntities(sl, run.waveEntityUuids);
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);
        rewardData.removeActiveRun(run.buoyPos);
        if (run.extraWaveActive) {
            // 追击战中止不倒扣常规战保底，并正常进入常规冷却。
            long cooldownTicks = Math.max(0, Config.CAMPAIGN_SITE_COOLDOWN_SECONDS.get()) * 20L;
            rewardData.setSiteCooldownUntil(run.buoyPos, cooldownTicks > 0L ? now + cooldownTicks : 0L, now);
            CampaignCommandBuoyBlockEntity be = getLoadedBuoy(sl, run.buoyPos);
            if (be != null) {
                be.finishVictoryAndStartCooldown(sl, cooldownTicks);
            }
        } else {
            rewardData.setSiteCooldownUntil(
                    run.buoyPos, now + CampaignRewardMath.RETREAT_DEBOUNCE_TICKS, now);
            CampaignCommandBuoyBlockEntity be = getLoadedBuoy(sl, run.buoyPos);
            if (be != null) {
                be.abortWithDebounce(sl, CampaignRewardMath.RETREAT_DEBOUNCE_TICKS);
            }
        }
        broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                Component.translatable(messageKey, Component.translatable(run.definition.titleKey()))
                        .withStyle(ChatFormatting.GRAY),
                true);
        ModLog.debug(ModLog.Event.SEA_CAMPAIGN,
                "action", "abort",
                "reason", messageKey,
                "campaign", run.definition.id().toString(),
                "pos", run.buoyPos.toShortString());
    }

    private record WaveSpawnAttempt(List<AbstractAbyssalShipEntity> spawned, boolean anyCandidateUnloaded) {}

    // 整波原子预检与提交：校验 flagship + >=75% 舰位同时满足 entity-ticking 与水深净空后统一刷出；失败自动回滚并如实反馈是否因区块未就绪。
    private static WaveSpawnAttempt trySpawnWaveAtomically(
            ServerLevel sl, BlockPos buoyPos, UUID runId,
            SeaCampaignDefinition def, CampaignWaveSpec wave, boolean ominous, boolean applyObjectiveHpScale) {
        List<ResourceLocation> specs = ominous ? wave.ominousSpecs() : wave.normalSpecs();
        if (specs.isEmpty()) {
            return new WaveSpawnAttempt(List.of(), false);
        }
        int seaLevel = resolveEffectiveSeaLevel(sl, buoyPos);
        RandomSource rng = sl.getRandom();
        boolean allowHandover = wave.allowFlagshipHandover()
                || (ominous && (def.ominousAffix() == CampaignOminousAffix.BIG_GUNS
                || def.ominousAffix() == CampaignOminousAffix.ABYSSAL_OFFENSIVE
                || def.ominousAffix() == CampaignOminousAffix.NIGHT_TORPEDO));
        double convoyHpMult = (applyObjectiveHpScale && def.objectiveMode() == CampaignObjectiveMode.CONVOY_INTERCEPT)
                ? def.objectiveParams().effectiveConvoyTargetHpMultiplier(ominous)
                : 1.0;

        boolean sawUnloaded = false;
        double baseAngle = rng.nextDouble() * Math.PI * 2.0;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = baseAngle + attempt * (Math.PI * 2.0 / 12.0);
            double radius = wave.spawnRadiusMin()
                    + rng.nextDouble() * Math.max(1, wave.spawnRadiusMax() - wave.spawnRadiusMin());
            double anchorX = buoyPos.getX() + 0.5 + Math.cos(angle) * radius;
            double anchorZ = buoyPos.getZ() + 0.5 + Math.sin(angle) * radius;
            // 阵型朝向指向浮标中心。
            double forwardX = -Math.cos(angle);
            double forwardZ = -Math.sin(angle);

            boolean[] unloadedFlag = {false};
            List<PlannedShipSpawn> plan = buildValidatedWavePlan(
                    sl, buoyPos, specs, wave.formation(), anchorX, anchorZ, forwardX, forwardZ, seaLevel, unloadedFlag);
            sawUnloaded |= unloadedFlag[0];
            if (plan == null) {
                continue;
            }
            List<AbstractAbyssalShipEntity> spawned = AbyssalShipSpawner.spawnCampaignWave(
                    sl, plan, wave.formation(), allowHandover, buoyPos, runId,
                    ominous ? def.ominousAffix() : null, convoyHpMult);
            if (!spawned.isEmpty()) {
                return new WaveSpawnAttempt(spawned, false);
            }
        }
        return new WaveSpawnAttempt(List.of(), sawUnloaded);
    }

    private static WaveSpawnAttempt trySpawnWaveAtomically(
            ServerLevel sl, BlockPos buoyPos, UUID runId,
            SeaCampaignDefinition def, CampaignWaveSpec wave, boolean ominous) {
        return trySpawnWaveAtomically(sl, buoyPos, runId, def, wave, ominous, true);
    }

    private static @Nullable List<PlannedShipSpawn> buildValidatedWavePlan(
            ServerLevel sl, BlockPos buoyPos, List<ResourceLocation> specs, AbyssalFormationType formation,
            double anchorX, double anchorZ, double forwardX, double forwardZ, int seaLevel, boolean[] unloadedFlag) {
        Map<AbyssalFormationRole, Integer> roleTotals = new EnumMap<>(AbyssalFormationRole.class);
        List<AbyssalFormationRole> roles = new ArrayList<>(specs.size());
        List<Boolean> isSubList = new ArrayList<>(specs.size());

        for (int i = 0; i < specs.size(); i++) {
            Optional<AbyssalShipSpec> specOpt = AbyssalShipSpecCatalog.find(specs.get(i));
            if (specOpt.isEmpty()) {
                return null;
            }
            AbyssalHullClass hull = specOpt.get().hullClass();
            boolean sub = hull == AbyssalHullClass.SUBMARINE;
            isSubList.add(sub);
            AbyssalFormationRole role = i == 0 ? AbyssalFormationRole.FLAGSHIP : defaultRoleForHull(hull);
            roles.add(role);
            if (i > 0) {
                roleTotals.merge(role, 1, Integer::sum);
            }
        }

        Map<AbyssalFormationRole, Integer> roleCounters = new EnumMap<>(AbyssalFormationRole.class);
        List<PlannedShipSpawn> planned = new ArrayList<>(specs.size());
        boolean flagshipPlaced = false;

        for (int i = 0; i < specs.size(); i++) {
            boolean isFlag = (i == 0);
            boolean sub = isSubList.get(i);
            AbyssalFormationRole role = roles.get(i);
            double targetX = anchorX;
            double targetZ = anchorZ;
            if (!isFlag) {
                int rIdx = roleCounters.getOrDefault(role, 0);
                roleCounters.put(role, rIdx + 1);
                int rCount = roleTotals.getOrDefault(role, 1);
                AbyssalFormationGeometry.LocalSlot local =
                        AbyssalFormationGeometry.computeLocalSlot(formation, role, rIdx, rCount);
                AbyssalFormationGeometry.Offset2D off =
                        AbyssalFormationGeometry.toWorldOffset(local, forwardX, forwardZ);
                targetX = anchorX + off.x();
                targetZ = anchorZ + off.z();
            }

            Vec3 validPos = findValidWaterSlotNear(sl, buoyPos, targetX, targetZ, seaLevel, sub, unloadedFlag);
            if (validPos == null) {
                if (isFlag) {
                    return null;
                }
                continue;
            }
            if (isFlag) {
                flagshipPlaced = true;
            }
            planned.add(new PlannedShipSpawn(specs.get(i), validPos, isFlag, role, i));
        }

        return CampaignRewardMath.meetsWavePlacementThreshold(specs.size(), planned.size(), flagshipPlaced)
                ? planned
                : null;
    }

    private static @Nullable Vec3 findValidWaterSlotNear(ServerLevel sl, BlockPos buoyPos,
                                                         double tx, double tz, int seaLevel,
                                                         boolean submarine, boolean[] unloadedFlag) {
        int[][] offsets = {{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}, {4, 4}, {-4, -4}};
        for (int[] off : offsets) {
            int wx = Mth.floor(tx) + off[0];
            int wz = Mth.floor(tz) + off[1];
            double distFromBuoy = Math.hypot((wx + 0.5) - (buoyPos.getX() + 0.5), (wz + 0.5) - (buoyPos.getZ() + 0.5));
            if (distFromBuoy < 18.0 || distFromBuoy > CampaignRewardMath.VISUAL_ARENA_RADIUS) {
                continue;
            }
            BlockPos surfacePos = new BlockPos(wx, seaLevel - 1, wz);
            if (!sl.isPositionEntityTicking(surfacePos)) {
                unloadedFlag[0] = true;
                continue;
            }
            if (!isCampaignWaterClear(sl, surfacePos, submarine)) {
                continue;
            }
            double y = submarine ? (seaLevel - 3.5) : (seaLevel - 0.9);
            return new Vec3(wx + 0.5, y, wz + 0.5);
        }
        return null;
    }

    private static boolean isCampaignWaterClear(ServerLevel sl, BlockPos surfacePos, boolean submarine) {
        int minDepth = submarine ? 6 : 3;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = surfacePos.getX() + dx;
                int z = surfacePos.getZ() + dz;
                for (int dy = 0; dy < minDepth; dy++) {
                    cursor.set(x, surfacePos.getY() - dy, z);
                    if (!sl.getFluidState(cursor).is(FluidTags.WATER) || sl.getBlockState(cursor).blocksMotion()) {
                        return false;
                    }
                }
                if (!submarine) {
                    for (int up = 1; up <= 3; up++) {
                        cursor.set(x, surfacePos.getY() + up, z);
                        if (sl.getBlockState(cursor).blocksMotion()) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    // 优先贴合共鸣核心周边实际水面高度（兼容离地悬空浮台、高海拔人造海与超平坦测试世界），找不到水则回退维度默认海平面。
    private static int resolveEffectiveSeaLevel(ServerLevel sl, BlockPos buoyPos) {
        int[][] dirs = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {5, 0}, {-5, 0}};
        for (int dy = -1; dy >= -5; dy--) {
            int y = buoyPos.getY() + dy;
            for (int[] d : dirs) {
                BlockPos probe = new BlockPos(buoyPos.getX() + d[0], y, buoyPos.getZ() + d[1]);
                if (sl.getChunkSource().getChunkNow(probe.getX() >> 4, probe.getZ() >> 4) != null
                        && sl.getFluidState(probe).is(FluidTags.WATER)
                        && !sl.getFluidState(probe.above()).is(FluidTags.WATER)) {
                    return y + 1;
                }
            }
        }
        return sl.getChunkSource().getGenerator().getSeaLevel();
    }

    private static AbyssalFormationRole defaultRoleForHull(AbyssalHullClass hull) {
        return switch (hull) {
            case SUBMARINE -> AbyssalFormationRole.SUB_FLANK;
            case DESTROYER -> AbyssalFormationRole.VANGUARD;
            case LIGHT_CRUISER -> AbyssalFormationRole.SCREEN;
            case LIGHT_CARRIER, CARRIER -> AbyssalFormationRole.CARRIER;
            case SUPPLY_SHIP -> AbyssalFormationRole.SUPPORT;
            default -> AbyssalFormationRole.MAIN_LINE;
        };
    }

    private static void syncBossBar(ServerLevel sl, ActiveRun run, boolean forceName) {
        int total = Math.max(1, run.waveEntityUuids.size());
        int alive = Math.max(0, total - run.killedWaveEntities.size());
        run.bossEvent.setProgress(Mth.clamp((float) alive / total, 0.0F, 1.0F));
        if (forceName) {
            run.bossEvent.setName(buildBossBarTitle(
                    run.definition, run.currentWaveIndex + 1, run.definition.waves().size(), run.ominous));
        }

        long maxDistSqr = (long) CampaignRewardMath.LEASH_DISENGAGE_RADIUS * CampaignRewardMath.LEASH_DISENGAGE_RADIUS;
        Set<ServerPlayer> desired = new HashSet<>();
        for (ServerPlayer player : sl.players()) {
            if (!player.isSpectator() && horizDistSqr(player.blockPosition(), run.buoyPos) <= maxDistSqr) {
                desired.add(player);
            }
        }
        for (ServerPlayer current : List.copyOf(run.bossEvent.getPlayers())) {
            if (!desired.contains(current)) {
                run.bossEvent.removePlayer(current);
            }
        }
        for (ServerPlayer target : desired) {
            run.bossEvent.addPlayer(target);
        }
    }

    private static Component buildBossBarTitle(SeaCampaignDefinition def, int waveNum, int totalWaves, boolean ominous) {
        return Component.translatable(
                ominous ? "bossbar.piranport.sea_campaign_ominous" : "bossbar.piranport.sea_campaign",
                Component.translatable(def.titleKey()),
                waveNum,
                totalWaves);
    }

    private static void broadcastFormationBanner(ServerLevel sl, BlockPos buoyPos,
                                                 AbyssalFormationType formation, boolean doubleHorn) {
        Component msg = Component.translatable("message.piranport.campaign.formation_banner",
                Component.translatable(formation.translationKey()),
                Component.translatable("message.piranport.campaign.formation_hint." + formation.serializedName()))
                .withStyle(ChatFormatting.AQUA);
        broadcastNearby(sl, buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS, msg, false);
        if (doubleHorn) {
            sl.playSound(null, buoyPos, ModSounds.CAMPAIGN_WAVE_START.get(), SoundSource.HOSTILE, 0.90F, 0.88F);
        }
    }

    private static void emitAffixAtmosphere(ServerLevel sl, BlockPos buoyPos, CampaignOminousAffix affix, boolean ominous) {
        if (!ominous) return;
        if (affix == CampaignOminousAffix.NIGHT_TORPEDO) {
            sl.sendParticles(ParticleTypes.LARGE_SMOKE,
                    buoyPos.getX() + 0.5, buoyPos.getY() + 2.0, buoyPos.getZ() + 0.5,
                    18, 12.0, 1.5, 12.0, 0.01);
        } else if (affix == CampaignOminousAffix.SILENT_WOLFPACK) {
            sl.sendParticles(ParticleTypes.BUBBLE_POP,
                    buoyPos.getX() + 0.5, buoyPos.getY() + 0.6, buoyPos.getZ() + 0.5,
                    18, 12.0, 0.4, 12.0, 0.02);
            if (sl.getGameTime() % 40L == 0L) {
                sl.playSound(null, buoyPos, ModSounds.FCS_LOCK_READY.get(), SoundSource.HOSTILE, 0.55F, 1.55F);
            }
        } else if (affix == CampaignOminousAffix.AIR_PRESSURE) {
            sl.sendParticles(ParticleTypes.CLOUD,
                    buoyPos.getX() + 0.5, buoyPos.getY() + 18.0, buoyPos.getZ() + 0.5,
                    14, 14.0, 1.2, 14.0, 0.02);
            sl.sendParticles(ParticleTypes.SMOKE,
                    buoyPos.getX() + 0.5, buoyPos.getY() + 18.0, buoyPos.getZ() + 0.5,
                    8, 10.0, 0.8, 10.0, 0.02);
        }
    }

    private static boolean hasAnyAliveParticipantWithin(ServerLevel sl, ActiveRun run) {
        return hasAlivePlayerWithin(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS, run.participantUuids);
    }

    private static @Nullable CampaignCommandBuoyBlockEntity getLoadedBuoy(ServerLevel sl, BlockPos pos) {
        return getLoadedBlockEntity(sl, pos, CampaignCommandBuoyBlockEntity.class);
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            ensureLoaded(sl);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            Map<BlockPos, ActiveRun> removed = ACTIVE_RUNS.remove(sl.dimension());
            LOADED_DIMS.remove(sl.dimension());
            if (removed != null) {
                for (ActiveRun run : removed.values()) {
                    if (run.lastActivityGameTime != run.lastPersistedActivityTime) {
                        persistRun(sl, run);
                    }
                    run.bossEvent.removeAllPlayers();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        for (Map<BlockPos, ActiveRun> dimRuns : ACTIVE_RUNS.values()) {
            for (ActiveRun run : dimRuns.values()) {
                run.bossEvent.removeAllPlayers();
            }
        }
        ACTIVE_RUNS.clear();
        LOADED_DIMS.clear();
    }
}
