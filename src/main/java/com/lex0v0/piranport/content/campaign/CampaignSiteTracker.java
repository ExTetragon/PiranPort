package com.lex0v0.piranport.content.campaign;

import static com.lex0v0.piranport.content.campaign.EncounterTrackerSupport.*;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.CampaignCommandBuoyBlock;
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
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.campaign.CampaignWaveSpec;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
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
import net.minecraft.sounds.SoundEvents;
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
    private static final ResourceLocation ADV_FIRST_CAMPAIGN =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/first_sea_campaign");
    private static final ResourceLocation ADV_OMINOUS_CAMPAIGN =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/ominous_sea_campaign");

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
        int currentWaveIndex;
        long lastActivityGameTime;
        long lastPersistedActivityTime;
        boolean awaitingNextWave;
        int nextWaveRetryTicks;
        int nextWaveRetryCount;
        int bossBarSyncCooldown;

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
        List<CampaignRewardSavedData.PersistedCampaignRun> savedRuns = rewardData.activeRuns();
        if (savedRuns.isEmpty()) {
            return;
        }
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        long now = level.getGameTime();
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
            run.currentWaveIndex = saved.currentWaveIndex();
            run.awaitingNextWave = saved.awaitingNextWave();
            run.nextWaveRetryTicks = saved.nextWaveRetryTicks();
            run.nextWaveRetryCount = saved.nextWaveRetryCount();
            int total = Math.max(1, run.waveEntityUuids.size());
            int alive = Math.max(0, total - run.killedWaveEntities.size());
            bossEvent.setProgress(Mth.clamp((float) alive / total, 0.0F, 1.0F));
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
                run.lastActivityGameTime));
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
        run.participantUuids.add(starter.getUUID());
        for (AbstractAbyssalShipEntity ship : spawned) {
            run.waveEntityUuids.add(ship.getUUID());
        }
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

    public static int activeRunCount(ServerLevel level) {
        if (level == null) return 0;
        ensureLoaded(level);
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(level.dimension());
        return dimRuns == null ? 0 : dimRuns.size();
    }

    // 战中 72 格野生深海巡逻/自然刷怪抑制口。
    public static boolean isInsideActiveCampaign(ServerLevel level, BlockPos pos, int radiusBlocks) {
        ensureLoaded(level);
        return com.lex0v0.piranport.content.decisive.DecisiveBattleTracker.isInsideActiveBattle(level, pos, radiusBlocks)
                || isInsideActiveSite(ACTIVE_RUNS, level, pos, radiusBlocks);
    }

    // 战时 128 格远程提督终端干扰统一判定口（预留给 M4 决战主岛复用）。
    public static boolean isTerminalJammed(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) {
            return false;
        }
        return isInsideActiveCampaign(sl, player.blockPosition(), CampaignRewardMath.LEASH_DISENGAGE_RADIUS);
    }

    public static Component describeActiveProgress(ServerLevel level, BlockPos buoyPos) {
        ensureLoaded(level);
        Map<BlockPos, ActiveRun> dimRuns = ACTIVE_RUNS.get(level.dimension());
        ActiveRun run = dimRuns == null ? null : dimRuns.get(buoyPos);
        if (run == null) {
            return Component.translatable("message.piranport.campaign.status_idle");
        }
        int remaining = Math.max(0, run.waveEntityUuids.size() - run.killedWaveEntities.size());
        return Component.translatable("message.piranport.campaign.status_active",
                Component.translatable(run.definition.titleKey()),
                run.currentWaveIndex + 1,
                run.definition.waves().size(),
                remaining).withStyle(ChatFormatting.GOLD);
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
        // 1. 移除 20s 撤退清场：允许玩家回家补给/跑尸无缝续战，仅保留 48,000t（2 游戏日）极长无交战自然退潮兜底。
        long now = sl.getGameTime();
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
        if (run.ominous && sl.getGameTime() % 20L == 0L
                && (run.definition.ominousAffix() == CampaignOminousAffix.NIGHT_TORPEDO
                || run.definition.ominousAffix() == CampaignOminousAffix.SILENT_WOLFPACK)) {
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
                    sl, run.buoyPos, run.runId, run.definition, nextWave, run.ominous);
            if (!attempt.spawned().isEmpty()) {
                advanceToWave(sl, run, nextIdx, attempt.spawned());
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

        // 5. 判定当前波次是否全部真正击杀（区块未加载敌舰绝不误判为死亡）。
        if (run.killedWaveEntities.size() < run.waveEntityUuids.size()) {
            return false;
        }

        // 当前波次已肃清：推进下一波或胜利结算。
        int nextIdx = run.currentWaveIndex + 1;
        if (nextIdx >= run.definition.waves().size()) {
            completeVictory(sl, run);
            return true;
        }

        CampaignWaveSpec nextWave = run.definition.waves().get(nextIdx);
        WaveSpawnAttempt attempt = trySpawnWaveAtomically(
                sl, run.buoyPos, run.runId, run.definition, nextWave, run.ominous);
        if (!attempt.spawned().isEmpty()) {
            advanceToWave(sl, run, nextIdx, attempt.spawned());
            return false;
        }
        run.awaitingNextWave = true;
        run.nextWaveRetryCount = attempt.anyCandidateUnloaded() ? 0 : 1;
        run.nextWaveRetryTicks = CampaignRewardMath.SUBSEQUENT_WAVE_RETRY_INTERVAL_TICKS;
        persistRun(sl, run);
        return false;
    }

    private static void advanceToWave(ServerLevel sl, ActiveRun run, int nextIdx,
                                      List<AbstractAbyssalShipEntity> spawned) {
        run.currentWaveIndex = nextIdx;
        run.awaitingNextWave = false;
        run.nextWaveRetryCount = 0;
        run.nextWaveRetryTicks = 0;
        run.lastActivityGameTime = sl.getGameTime();
        run.waveEntityUuids.clear();
        run.killedWaveEntities.clear();
        for (AbstractAbyssalShipEntity ship : spawned) {
            run.waveEntityUuids.add(ship.getUUID());
        }
        persistRun(sl, run);
        syncBossBar(sl, run, true);
        sl.playSound(null, run.buoyPos, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.9F, 1.0F);
        broadcastNearby(sl, run.buoyPos, CampaignRewardMath.LEASH_DISENGAGE_RADIUS,
                Component.translatable("message.piranport.campaign.next_wave",
                        nextIdx + 1, run.definition.waves().size()).withStyle(ChatFormatting.YELLOW),
                true);
    }

    private static void completeVictory(ServerLevel sl, ActiveRun run) {
        run.bossEvent.removeAllPlayers();
        long now = sl.getGameTime();
        long cooldownTicks = Math.max(0, Config.CAMPAIGN_SITE_COOLDOWN_SECONDS.get()) * 20L;

        // 维度级 SavedData 权威持久化冷却与单站首通，确保即便低视距下浮标区块已卸载也绝不绕过冷却或漏发首通券。
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);
        rewardData.removeActiveRun(run.buoyPos);
        rewardData.setSiteCooldownUntil(run.buoyPos, cooldownTicks > 0L ? now + cooldownTicks : 0L, now);

        CampaignCommandBuoyBlockEntity be = getLoadedBuoy(sl, run.buoyPos);
        if (be != null) {
            be.finishVictoryAndStartCooldown(sl, cooldownTicks);
        }

        RandomSource rng = sl.getRandom();
        for (UUID participantUuid : run.participantUuids) {
            boolean firstClear = rewardData.markFirstClearIfAbsent(run.buoyPos, participantUuid);
            int tickets = CampaignRewardMath.computeTickets(
                    run.definition, run.ominous, firstClear, rng.nextDouble());
            List<ItemStack> extras = CampaignRewardSavedData.buildVictoryExtras(
                    run.abyssalDimension, run.ominous, rng);
            rewardData.addPending(new CampaignRewardSavedData.PendingReward(
                    run.buoyPos,
                    run.runId,
                    participantUuid,
                    run.definition.id(),
                    run.abyssalDimension,
                    run.ominous,
                    firstClear,
                    tickets,
                    now,
                    now + CampaignRewardMath.REWARD_TTL_TICKS,
                    extras
            ), now);

            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(participantUuid);
            if (sp != null) {
                awardAdvancement(sp, ADV_FIRST_CAMPAIGN, "completed_campaign");
                if (run.ominous) {
                    awardAdvancement(sp, ADV_OMINOUS_CAMPAIGN, "completed_ominous_campaign");
                }
                sp.displayClientMessage(Component.translatable("message.piranport.campaign.victory",
                        Component.translatable(run.definition.titleKey()), tickets)
                        .withStyle(ChatFormatting.GOLD), true);
                sp.sendSystemMessage(Component.translatable("message.piranport.campaign.victory_claim_hint",
                        Component.translatable(run.definition.titleKey()), tickets)
                        .withStyle(ChatFormatting.GREEN));
                sp.playNotifySound(
                        run.ominous ? ModSounds.CAMPAIGN_VICTORY_OMINOUS.get() : ModSounds.CAMPAIGN_VICTORY.get(),
                        SoundSource.AMBIENT, 0.85F, 1.0F);
            }
        }
        ModLog.debug(ModLog.Event.SEA_CAMPAIGN,
                "action", "victory",
                "campaign", run.definition.id().toString(),
                "ominous", run.ominous,
                "participants", run.participantUuids.size(),
                "pos", run.buoyPos.toShortString());
    }

    private static void abortRun(ServerLevel sl, ActiveRun run, String messageKey) {
        run.bossEvent.removeAllPlayers();
        long now = sl.getGameTime();
        discardAliveEntities(sl, run.waveEntityUuids);
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);
        rewardData.removeActiveRun(run.buoyPos);
        rewardData.setSiteCooldownUntil(
                run.buoyPos, now + CampaignRewardMath.RETREAT_DEBOUNCE_TICKS, now);
        CampaignCommandBuoyBlockEntity be = getLoadedBuoy(sl, run.buoyPos);
        if (be != null) {
            be.abortWithDebounce(sl, CampaignRewardMath.RETREAT_DEBOUNCE_TICKS);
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
            SeaCampaignDefinition def, CampaignWaveSpec wave, boolean ominous) {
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
                    sl, plan, wave.formation(), allowHandover, buoyPos, runId);
            if (!spawned.isEmpty()) {
                return new WaveSpawnAttempt(spawned, false);
            }
        }
        return new WaveSpawnAttempt(List.of(), sawUnloaded);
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

    private static void emitAffixAtmosphere(ServerLevel sl, BlockPos buoyPos, CampaignOminousAffix affix, boolean ominous) {
        if (!ominous) return;
        if (affix == CampaignOminousAffix.NIGHT_TORPEDO || affix == CampaignOminousAffix.SILENT_WOLFPACK) {
            sl.sendParticles(ParticleTypes.LARGE_SMOKE,
                    buoyPos.getX() + 0.5, buoyPos.getY() + 2.0, buoyPos.getZ() + 0.5,
                    18, 12.0, 1.5, 12.0, 0.01);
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
