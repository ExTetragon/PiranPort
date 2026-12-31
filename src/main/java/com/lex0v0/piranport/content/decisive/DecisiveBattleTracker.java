package com.lex0v0.piranport.content.decisive;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.campaign.RewardChestSupport;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalDecisiveBossEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.decisive.DecisiveBossPhase;
import com.lex0v0.piranport.domain.decisive.DecisiveBossVariant;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.decisive.DecisiveRewardMath;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import static com.lex0v0.piranport.content.campaign.EncounterTrackerSupport.*;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

// 维度级深海决战主岛运行时钟：管理帕奇娜战局、动态外围 4 炮台（零改块寻空+浮台）、副岛战中实时削弱、脱战复位与共享宝库结算。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class DecisiveBattleTracker {
    private static final int BOSS_MISSING_ABORT_TICKS = 100;
    private static final long ACTIVITY_PERSIST_INTERVAL_TICKS = 200L;
    private static final ResourceLocation SPEC_TURRET_DUAL_II =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "turret_dual_ii");
    private static final ResourceLocation[] TIER4_ESCORT_SPECS = {
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "dd_tau_iv"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "cl_theta_iv"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ca_kappa_iv"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "bc_mu_iv")
    };

    public enum StartOutcome {
        STARTED,
        ALREADY_ACTIVE,
        PEACEFUL,
        SPAWN_FAILED
    }

    private static final class ActiveDecisiveRun {
        final UUID runId;
        final BlockPos beaconPos;
        final long clusterKey;
        final boolean rematch;
        final UUID bossUuid;
        final DecisiveBossVariant variant;
        final Set<UUID> participantUuids = new HashSet<>();
        final Set<UUID> escortUuids = new HashSet<>();
        final Set<UUID> turretUuids = new HashSet<>();
        byte liveWeakenedMask;
        boolean unweakenedEligible;
        long lastActivityGameTime;
        long lastPersistedActivityTime;
        int bossMissingTicks;

        ActiveDecisiveRun(UUID runId, BlockPos beaconPos, long clusterKey, boolean rematch,
                          UUID bossUuid, DecisiveBossVariant variant,
                          byte initialWeakenedMask, long lastActivityGameTime) {
            this.runId = runId;
            this.beaconPos = beaconPos.immutable();
            this.clusterKey = clusterKey;
            this.rematch = rematch;
            this.bossUuid = bossUuid;
            this.variant = java.util.Objects.requireNonNull(variant);
            this.liveWeakenedMask = rematch ? (byte) 0 : initialWeakenedMask;
            this.unweakenedEligible = rematch || initialWeakenedMask == 0;
            this.lastActivityGameTime = Math.max(0L, lastActivityGameTime);
            this.lastPersistedActivityTime = this.lastActivityGameTime;
        }
    }

    private static final Map<ResourceKey<Level>, Map<BlockPos, ActiveDecisiveRun>> ACTIVE_RUNS = new HashMap<>();
    private static final Set<ResourceKey<Level>> LOADED_DIMS = new HashSet<>();

    private DecisiveBattleTracker() {}

    // 优先于信标 onLoad 与敌舰第 20 tick 孤儿清理从维度 SavedData 恢复未结束决战。
    public static void ensureLoaded(ServerLevel sl) {
        if (sl == null || !LOADED_DIMS.add(sl.dimension())) {
            return;
        }
        DecisiveClusterSavedData data = DecisiveClusterSavedData.get(sl);
        List<DecisiveClusterSavedData.PersistedDecisiveRun> savedRuns = data.activeRuns();
        if (savedRuns.isEmpty()) {
            return;
        }
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(sl.dimension(), k -> new HashMap<>());
        long now = sl.getGameTime();
        for (DecisiveClusterSavedData.PersistedDecisiveRun saved : savedRuns) {
            long activity = saved.lastActivityGameTime() > 0L ? Math.min(saved.lastActivityGameTime(), now) : now;
            ActiveDecisiveRun run = new ActiveDecisiveRun(
                    saved.runId(), saved.beaconPos(), saved.clusterKey(), saved.rematch(),
                    saved.bossUuid(), DecisiveBossVariant.fromName(saved.bossVariant()),
                    saved.liveWeakenedMask(), activity);
            run.unweakenedEligible = saved.unweakenedEligible();
            run.participantUuids.addAll(saved.participantUuids());
            run.escortUuids.addAll(saved.escortUuids());
            run.turretUuids.addAll(saved.turretUuids());
            dimRuns.put(run.beaconPos, run);
        }
    }

    public static void reloadFromSavedData(ServerLevel sl) {
        if (sl == null) return;
        ACTIVE_RUNS.remove(sl.dimension());
        LOADED_DIMS.remove(sl.dimension());
        ensureLoaded(sl);
    }

    private static void persistRun(ServerLevel sl, ActiveDecisiveRun run) {
        run.lastPersistedActivityTime = run.lastActivityGameTime;
        DecisiveClusterSavedData.get(sl).putActiveRun(new DecisiveClusterSavedData.PersistedDecisiveRun(
                run.runId,
                run.beaconPos,
                run.clusterKey,
                run.rematch,
                run.bossUuid,
                List.copyOf(run.participantUuids),
                List.copyOf(run.escortUuids),
                List.copyOf(run.turretUuids),
                run.liveWeakenedMask,
                run.unweakenedEligible,
                run.lastActivityGameTime,
                run.variant.name()));
    }

    public static StartOutcome tryStartBattle(ServerLevel sl, BlockPos beaconPos,
                                              DecisiveCommandBeaconBlockEntity be,
                                              ServerPlayer starter, boolean rematch) {
        ensureLoaded(sl);
        if (sl.getDifficulty() == Difficulty.PEACEFUL) {
            return StartOutcome.PEACEFUL;
        }
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(sl.dimension(), k -> new HashMap<>());
        BlockPos key = beaconPos.immutable();
        if (dimRuns.containsKey(key) || be.beaconState().isActive()) {
            return StartOutcome.ALREADY_ACTIVE;
        }

        long clusterKey = be.clusterKey();
        DecisiveBossVariant variant = be.resolvedVariant(sl);
        byte savedMask = DecisiveClusterSavedData.get(sl).weakenedMask(clusterKey);
        byte effectiveMask = rematch ? (byte) 0 : savedMask;
        UUID runId = UUID.randomUUID();

        // 1. 在内湾中心水面上生成决战 Boss（仅成功刷出后才推进提交，零吞票）
        AbyssalDecisiveBossEntity boss = spawnBoss(sl, key, runId, variant, effectiveMask, rematch);
        if (boss == null) {
            return StartOutcome.SPAWN_FAILED;
        }

        ActiveDecisiveRun run = new ActiveDecisiveRun(runId, key, clusterKey, rematch, boss.getUUID(),
                variant, savedMask, sl.getGameTime());
        run.participantUuids.add(starter.getUUID());
        dimRuns.put(key, run);

        // 下一轮开战：零强载清理本簇已加载区块内残留的副岛奖励箱并掉出未取走的物品。
        clearLoadedSubNodeRewardChests(sl, clusterKey);

        // 2. 初波 TIER_4 护卫编队（Sub-A 未削弱 4 舰 / 已削弱 2 舰）
        spawnEscortWave(sl, run, DecisiveBossPhase.escortWaveCount(DecisiveSubNodeType.SUB_A_AIRFIELD.isWeakened(effectiveMask)));

        // 3. 外围 4 座协防炮台动态部署（仅当 Sub-B 未削弱或满配复战时部署；零改块寻空 + 水面浮台兜底）
        if (rematch || !DecisiveSubNodeType.SUB_B_FORTRESS.isWeakened(effectiveMask)) {
            for (BlockPos mount : be.turretMounts()) {
                AbyssalFortressTurretEntity turret = spawnAdaptiveCombatTurret(sl, key, runId, mount);
                if (turret != null) {
                    run.turretUuids.add(turret.getUUID());
                }
            }
        }

        persistRun(sl, run);
        be.beginActiveRun(sl, runId, rematch);
        Component bossName = Component.translatable(variant.variantNameKey());
        Component msg = (rematch
                ? Component.translatable("message.piranport.decisive.started_rematch", bossName)
                : Component.translatable("message.piranport.decisive.started", bossName, DecisiveSubNodeType.countWeakened(effectiveMask)))
                .withStyle(rematch ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.RED);
        broadcastNearby(sl, key, DecisiveBossPhase.TERMINAL_JAM_RADIUS, msg, true);

        ModLog.debug(ModLog.Event.DECISIVE_BATTLE,
                "action", "start",
                "clusterKey", clusterKey,
                "variant", variant.name(),
                "rematch", rematch,
                "weakenedMask", effectiveMask,
                "turrets", run.turretUuids.size(),
                "escorts", run.escortUuids.size());
        return StartOutcome.STARTED;
    }

    private static @Nullable AbyssalDecisiveBossEntity spawnBoss(
            ServerLevel sl, BlockPos beaconPos, UUID runId, DecisiveBossVariant variant,
            byte effectiveMask, boolean rematch) {
        AbyssalDecisiveBossEntity boss = ModEntityTypes.ABYSSAL_DECISIVE_BOSS.get().create(sl);
        if (boss == null) return null;
        int seaY = sl.getChunkSource().getGenerator().getSeaLevel();
        int spawnY = (seaY >= 0 && Math.abs(beaconPos.getY() - seaY) <= 12) ? seaY : beaconPos.getY();
        Vec3 spawnPos = findBossBaySpawnPos(sl, beaconPos, spawnY, boss.getType().getDimensions());
        if (spawnPos == null) return null;
        boss.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, sl.random.nextFloat() * 360.0F, 0.0F);
        boss.finalizeSpawn(sl, sl.getCurrentDifficultyAt(BlockPos.containing(spawnPos)), MobSpawnType.EVENT, null);
        boss.applySpec(variant.specId(), true);
        boss.bindDecisiveRun(beaconPos, runId);
        boss.configureDecisiveState(effectiveMask, rematch);
        boss.setHomeAnchor(beaconPos);
        boss.setPersistenceRequired();
        return sl.addFreshEntity(boss) ? boss : null;
    }

    private static @Nullable Vec3 findBossBaySpawnPos(ServerLevel sl, BlockPos beaconPos, int spawnY, EntityDimensions dims) {
        int[][] offsets = {{0, 14}, {14, 0}, {0, -14}, {-14, 0}, {10, 10}, {-10, -10}};
        for (int[] off : offsets) {
            double x = beaconPos.getX() + off[0] + 0.5;
            double y = spawnY + 0.1;
            double z = beaconPos.getZ() + off[1] + 0.5;
            if (sl.noCollision(dims.makeBoundingBox(x, y, z))) {
                return new Vec3(x, y, z);
            }
        }
        double fx = beaconPos.getX() + 0.5;
        double fy = beaconPos.getY() + 2.0;
        double fz = beaconPos.getZ() + 0.5;
        return sl.noCollision(dims.makeBoundingBox(fx, fy, fz)) ? new Vec3(fx, fy, fz) : null;
    }

    // 零改块自适应炮台落点：原位优先 -> 玩家方块顶面 (+1..+4) -> ±6 格最近实心顶面或开阔水面（入水自动开启浮台悬浮）。
    public static @Nullable AbyssalFortressTurretEntity spawnAdaptiveCombatTurret(
            ServerLevel sl, BlockPos beaconPos, UUID runId, BlockPos mount) {
        if (sl.getChunkSource().getChunkNow(mount.getX() >> 4, mount.getZ() >> 4) == null) {
            return null;
        }
        int seaY = sl.getChunkSource().getGenerator().getSeaLevel();
        SpotCandidate spot = findAdaptiveTurretSpot(sl, mount, seaY);
        if (spot == null) {
            return null;
        }
        AbyssalFortressTurretEntity turret = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().create(sl);
        if (turret == null) return null;
        turret.moveTo(spot.pos.getX() + 0.5, spot.pos.getY() + (spot.overWater ? 0.12 : 0.0), spot.pos.getZ() + 0.5,
                sl.random.nextFloat() * 360.0F, 0.0F);
        turret.finalizeSpawn(sl, sl.getCurrentDifficultyAt(spot.pos), MobSpawnType.EVENT, null);
        turret.applySpec(SPEC_TURRET_DUAL_II, true);
        turret.bindDecisiveRun(beaconPos, runId);
        turret.setBuoyantCombatTurret(true);
        turret.setPersistenceRequired();
        return sl.addFreshEntity(turret) ? turret : null;
    }

    private record SpotCandidate(BlockPos pos, boolean overWater) {}

    private static @Nullable SpotCandidate findAdaptiveTurretSpot(ServerLevel sl, BlockPos mount, int seaY) {
        int waterY = (seaY >= 0 && Math.abs(mount.getY() - seaY) <= 12) ? seaY : mount.getY();
        // 1. 原炮位或向上 1..4 格（直接落于玩家所搭工事顶面，零删块）
        for (int dy = 0; dy <= 4; dy++) {
            BlockPos p = mount.above(dy);
            if (isClearHeadroom(sl, p)) {
                if (hasSolidSupport(sl, p.below())) {
                    return new SpotCandidate(p, false);
                }
                if (dy == 0 && isWaterSurfaceSupport(sl, p)) {
                    return new SpotCandidate(p, true);
                }
            }
        }
        // 2. 周边 ±6 格由近及远寻最近通畅落点（实心顶面或开阔水面）
        for (int r = 1; r <= 6; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = mount.getX() + dx;
                    int z = mount.getZ() + dz;
                    for (int dy = 0; dy <= 3; dy++) {
                        BlockPos p = new BlockPos(x, mount.getY() + dy, z);
                        if (isClearHeadroom(sl, p) && hasSolidSupport(sl, p.below())) {
                            return new SpotCandidate(p, false);
                        }
                    }
                    BlockPos waterPos = new BlockPos(x, waterY, z);
                    if (isClearHeadroom(sl, waterPos) && isWaterSurfaceSupport(sl, waterPos)) {
                        return new SpotCandidate(waterPos, true);
                    }
                }
            }
        }
        return null;
    }

    private static boolean isClearHeadroom(ServerLevel sl, BlockPos feet) {
        EntityDimensions dims = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().getDimensions();
        return sl.noCollision(dims.makeBoundingBox(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5));
    }

    private static boolean hasSolidSupport(ServerLevel sl, BlockPos below) {
        return !sl.getBlockState(below).getCollisionShape(sl, below).isEmpty();
    }

    private static boolean isWaterSurfaceSupport(ServerLevel sl, BlockPos feet) {
        return sl.getFluidState(feet.below()).is(FluidTags.WATER)
                || sl.getFluidState(feet).is(FluidTags.WATER);
    }

    public static void onBossPhaseAdvanced(ServerLevel sl, AbyssalDecisiveBossEntity boss, DecisiveBossPhase phase) {
        ensureLoaded(sl);
        BlockPos beaconPos = boss.decisiveBeaconPos();
        if (beaconPos == null) return;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        if (run == null || !boss.getUUID().equals(run.bossUuid)) return;

        boolean subAWeakened = DecisiveSubNodeType.SUB_A_AIRFIELD.isWeakened(run.liveWeakenedMask);
        int count = DecisiveBossPhase.escortWaveCount(subAWeakened);
        spawnEscortWave(sl, run, count);
        run.lastActivityGameTime = sl.getGameTime();
        persistRun(sl, run);
        String variantSlug = run.variant.name().toLowerCase(Locale.ROOT);
        String key = "message.piranport.decisive." + variantSlug
                + (phase == DecisiveBossPhase.PHASE_2 ? ".phase2" : ".phase3");
        broadcastNearby(sl, beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS,
                Component.translatable(key, Component.translatable(run.variant.variantNameKey())).withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    private static void spawnEscortWave(ServerLevel sl, ActiveDecisiveRun run, int count) {
        int seaY = sl.getChunkSource().getGenerator().getSeaLevel();
        int spawnY = (seaY >= 0 && Math.abs(run.beaconPos.getY() - seaY) <= 12) ? seaY : run.beaconPos.getY();
        UUID waveSquadId = UUID.randomUUID();
        boolean needsFlagship = true;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i) / Math.max(1, count) + sl.random.nextDouble() * 0.35;
            double radius = 18.0 + sl.random.nextDouble() * 6.0;
            Vec3 pos = new Vec3(
                    run.beaconPos.getX() + 0.5 + Math.cos(angle) * radius,
                    spawnY + 0.1,
                    run.beaconPos.getZ() + 0.5 + Math.sin(angle) * radius);
            ResourceLocation spec = TIER4_ESCORT_SPECS[i % TIER4_ESCORT_SPECS.length];
            AbstractAbyssalShipEntity escort = AbyssalShipSpawner.spawnBySpec(
                    sl, spec, pos, run.beaconPos, MobSpawnType.REINFORCEMENT, needsFlagship, true);
            if (escort != null) {
                escort.assignSquad(waveSquadId, AbyssalFormationType.DIAMOND,
                        needsFlagship ? AbyssalFormationRole.FLAGSHIP : AbyssalFormationRole.SCREEN,
                        i, true, null);
                needsFlagship = false;
                escort.bindDecisiveRun(run.beaconPos, run.runId);
                run.escortUuids.add(escort.getUUID());
            }
        }
    }

    // 副岛物理中继塔被摧毁：写持久化削弱位、按参与者加算战地缴获功勋增幅并在炮塔下/旁生成奖励箱、广播并实时赋能交战中主岛。
    public static void onSubNodeDestroyed(ServerLevel sl, AbyssalFortressTurretEntity turret,
                                          long clusterKey, byte nodeBit, @Nullable ServerPlayer killer) {
        ensureLoaded(sl);
        DecisiveSubNodeType node = DecisiveSubNodeType.fromBitMask(nodeBit).orElse(null);
        if (node == null) return;

        DecisiveClusterSavedData clusterData = DecisiveClusterSavedData.get(sl);
        boolean newlyWeakened = clusterData.markWeakened(clusterKey, node.bitMask());
        if (!newlyWeakened) {
            return;
        }
        if (killer != null) ModAdvancements.grant(killer, ModAdvancements.DESTROY_SUB_ISLAND);

        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        Set<UUID> activeMainParticipants = new HashSet<>();
        if (dimRuns != null) {
            for (ActiveDecisiveRun run : dimRuns.values()) {
                if (run.clusterKey == clusterKey) {
                    activeMainParticipants.addAll(run.participantUuids);
                }
            }
        }

        RandomSource rng = sl.random;
        double dx = turret.getX();
        double dy = turret.getY() + 1.0;
        double dz = turret.getZ();
        Set<UUID> participants = RewardChestSupport.collectSubNodeParticipants(
                sl, turret.blockPosition(), killer, activeMainParticipants);
        double meritBonus = RewardChestSupport.sumOnlineCombatBonus(
                sl, participants, EngineeringTechMath.EFFECT_COMBAT_MERIT_BONUS);
        int baseMerit = DecisiveRewardMath.rollSubNodeMerit(rng.nextDouble());
        int meritCount = EngineeringTechMath.applyExpectedBonus(baseMerit, meritBonus, rng.nextDouble());
        List<ItemStack> rewards = new ArrayList<>(8);
        RewardChestSupport.addChunked(rewards, ModItems.MERIT_MEDAL.get(), meritCount);
        rewards.add(com.lex0v0.piranport.content.item.FuelBarrelItem.createAbyssalRewardFuelBarrel(rng));
        rewards.add(new ItemStack(ModItems.ARMOR_PIERCING_SHELL.get(), 8 + rng.nextInt(5)));
        RewardChestSupport.addChunked(rewards, net.minecraft.world.item.Items.IRON_BLOCK, 2 + rng.nextInt(2));
        RewardChestSupport.addChunked(rewards, net.minecraft.world.item.Items.GOLD_INGOT, 8 + rng.nextInt(7));
        RewardChestSupport.addChunked(rewards, net.minecraft.world.item.Items.DIAMOND, 1 + rng.nextInt(2));
        RewardChestSupport.addChunked(rewards, net.minecraft.world.item.Items.EMERALD, 4 + rng.nextInt(3));
        if (DecisiveRewardMath.rollSubNodeArchive(rng.nextDouble())) {
            rewards.add(new ItemStack(ModItems.ABYSSAL_COMBAT_ARCHIVE.get(), 1));
        }
        List<BlockPos> placedChests = RewardChestSupport.spawnRewardChests(
                sl, turret.blockPosition(), rewards, false, pos -> clusterData.addSubNodeRewardChest(clusterKey, pos));

        sl.playSound(null, dx, dy, dz, ModSounds.CAMPAIGN_ALERT.get(), SoundSource.HOSTILE, 1.2F, 0.90F);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, dx, dy, dz, 1, 0.0, 0.0, 0.0, 0.0);

        byte updatedMask = clusterData.weakenedMask(clusterKey);
        int weakenedCount = DecisiveSubNodeType.countWeakened(updatedMask);
        Component msg = Component.translatable(node.weakenedMessageKey(), weakenedCount)
                .withStyle(ChatFormatting.AQUA);
        broadcastNearby(sl, turret.blockPosition(), 256, msg, false);
        broadcastNearby(sl, turret.blockPosition(), 256,
                RewardChestSupport.formatLocationMessage(placedChests), false);

        // 实时同步给交战中同簇主岛（非满配复战局）
        if (dimRuns != null) {
            for (ActiveDecisiveRun run : dimRuns.values()) {
                if (run.clusterKey == clusterKey && !run.rematch) {
                    run.liveWeakenedMask = updatedMask;
                    run.unweakenedEligible = false;
                    run.lastActivityGameTime = sl.getGameTime();
                    persistRun(sl, run);
                    if (sl.getEntity(run.bossUuid) instanceof AbyssalDecisiveBossEntity boss && boss.isAlive()) {
                        boss.updateLiveWeakenedMask(updatedMask);
                    }
                    if (node == DecisiveSubNodeType.SUB_B_FORTRESS) {
                        for (UUID tid : run.turretUuids) {
                            if (sl.getEntity(tid) instanceof AbyssalFortressTurretEntity t && t.isAlive()) {
                                t.setOverloadedDisabled(true);
                            }
                        }
                    }
                }
            }
        }
    }

    // 零强载清理指定决战簇已加载区块中的副岛奖励箱，并将其内残余物品直接掉落出来。
    public static int clearLoadedSubNodeRewardChests(ServerLevel sl, long clusterKey) {
        DecisiveClusterSavedData data = DecisiveClusterSavedData.get(sl);
        List<BlockPos> positions = data.subNodeRewardChests(clusterKey);
        if (positions.isEmpty()) return 0;
        int cleared = 0;
        for (BlockPos pos : positions) {
            if (sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
                continue;
            }
            BlockState state = sl.getBlockState(pos);
            if (state.is(Blocks.CHEST)) {
                if (sl.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
                    Containers.dropContents(sl, pos, chest);
                    chest.clearContent();
                }
                BlockState replacement = state.hasProperty(ChestBlock.WATERLOGGED) && state.getValue(ChestBlock.WATERLOGGED)
                        ? Blocks.WATER.defaultBlockState()
                        : Blocks.AIR.defaultBlockState();
                sl.setBlock(pos, replacement, Block.UPDATE_ALL);
                cleared++;
            }
            data.removeSubNodeRewardChest(clusterKey, pos);
        }
        return cleared;
    }

    public static boolean isRunActive(ServerLevel sl, @Nullable BlockPos beaconPos, @Nullable UUID runId) {
        if (sl == null || beaconPos == null || runId == null) return false;
        ensureLoaded(sl);
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return false;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        return run != null && run.runId.equals(runId);
    }

    public static @Nullable Byte activeRunWeakenedMask(ServerLevel sl, @Nullable BlockPos beaconPos, @Nullable UUID runId) {
        if (sl == null || beaconPos == null || runId == null) return null;
        ensureLoaded(sl);
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return null;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        return (run != null && run.runId.equals(runId)) ? run.liveWeakenedMask : null;
    }

    public static boolean isInsideActiveBattle(ServerLevel sl, @Nullable BlockPos pos, int radiusBlocks) {
        ensureLoaded(sl);
        return isInsideActiveSite(ACTIVE_RUNS, sl, pos, radiusBlocks);
    }

    public static Component describeActiveProgress(ServerLevel sl, BlockPos beaconPos) {
        ensureLoaded(sl);
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        ActiveDecisiveRun run = dimRuns == null ? null : dimRuns.get(beaconPos);
        if (run == null) {
            return Component.translatable("message.piranport.decisive.status_idle");
        }
        Component bossName = Component.translatable(run.variant.variantNameKey());
        if (sl.getEntity(run.bossUuid) instanceof AbyssalDecisiveBossEntity boss && boss.isAlive()) {
            int hpPct = Math.max(1, (int) Math.round(100.0 * boss.getHealth() / Math.max(1.0F, boss.getMaxHealth())));
            return Component.translatable("message.piranport.decisive.status_active",
                    bossName, boss.currentPhase().ordinal() + 1, hpPct).withStyle(ChatFormatting.RED);
        }
        return Component.translatable("message.piranport.decisive.status_active", bossName, 1, 100).withStyle(ChatFormatting.RED);
    }

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractAbyssalShipEntity ship) || !ship.isDecisiveEnemy()) return;
        if (!(ship.level() instanceof ServerLevel sl)) return;
        if (event.getNewDamage() <= 0.0F) return;
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof ServerPlayer sp)) return;
        ensureLoaded(sl);
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.get(ship.decisiveBeaconPos());
        if (run == null || !run.runId.equals(ship.decisiveRunId())) return;
        run.lastActivityGameTime = sl.getGameTime();
        long maxDistSqr = (long) DecisiveBossPhase.TERMINAL_JAM_RADIUS * DecisiveBossPhase.TERMINAL_JAM_RADIUS;
        if (horizDistSqr(sp.blockPosition(), run.beaconPos) <= maxDistSqr
                && run.participantUuids.add(sp.getUUID())) {
            persistRun(sl, run);
        }
    }

    public static void onBossDied(ServerLevel sl, AbyssalDecisiveBossEntity boss, DamageSource source) {
        if (!boss.isDecisiveEnemy()) return;
        ensureLoaded(sl);
        BlockPos beaconPos = boss.decisiveBeaconPos();
        if (beaconPos == null) return;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        if (run == null || !boss.getUUID().equals(run.bossUuid)) return;
        if (source != null && source.getEntity() instanceof ServerPlayer killer) {
            run.participantUuids.add(killer.getUUID());
        }
        dimRuns.remove(beaconPos);
        completeVictory(sl, run);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        ensureLoaded(sl);
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || dimRuns.isEmpty()) return;

        long now = sl.getGameTime();
        Iterator<Map.Entry<BlockPos, ActiveDecisiveRun>> it = dimRuns.entrySet().iterator();
        while (it.hasNext()) {
            ActiveDecisiveRun run = it.next().getValue();
            if (sl.getDifficulty() == Difficulty.PEACEFUL) {
                it.remove();
                abortRun(sl, run, "message.piranport.decisive.aborted_peaceful");
                continue;
            }
            if (now < run.lastActivityGameTime) {
                run.lastActivityGameTime = now;
            }
            boolean hasNearbyPlayer = hasAlivePlayerWithin(sl, run.beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS, null);
            if (sl.isPositionEntityTicking(run.beaconPos)) {
                Entity boss = sl.getEntity(run.bossUuid);
                boolean missing = (boss != null && !boss.isAlive()) || (boss == null && hasNearbyPlayer);
                if (missing) {
                    if (++run.bossMissingTicks >= BOSS_MISSING_ABORT_TICKS) {
                        it.remove();
                        abortRun(sl, run, "message.piranport.decisive.aborted_retreat");
                        continue;
                    }
                } else {
                    run.bossMissingTicks = 0;
                }
            }
            // 移除 20s 撤退清场与脱战回血：仅在 48,000t（2 游戏日）完全无玩家交互后自然退潮。
            if (hasNearbyPlayer) {
                run.lastActivityGameTime = now;
                if (now - run.lastPersistedActivityTime >= ACTIVITY_PERSIST_INTERVAL_TICKS) {
                    persistRun(sl, run);
                }
            } else if (now - run.lastActivityGameTime >= DecisiveBossPhase.INACTIVITY_EXPIRY_TICKS) {
                it.remove();
                abortRun(sl, run, "message.piranport.decisive.aborted_expired");
            }
        }
    }

    private static void completeVictory(ServerLevel sl, ActiveDecisiveRun run) {
        cleanupRunEntities(sl, run);
        DecisiveClusterSavedData clusterData = DecisiveClusterSavedData.get(sl);
        clusterData.removeActiveRun(run.beaconPos);
        clusterData.markConquered(run.clusterKey);

        RandomSource rng = sl.random;
        List<ServerPlayer> onlineParticipants = new ArrayList<>();
        for (UUID pid : run.participantUuids) {
            ServerPlayer sp = RewardChestSupport.asEligibleActivePlayer(sl.getServer().getPlayerList().getPlayer(pid));
            if (sp != null) {
                onlineParticipants.add(sp);
            }
        }
        int baseMerit = DecisiveRewardMath.computeMainVictoryMerit(run.rematch, run.unweakenedEligible, rng.nextDouble());
        double meritBonus = RewardChestSupport.sumOnlineCombatBonus(
                sl, run.participantUuids, EngineeringTechMath.EFFECT_COMBAT_MERIT_BONUS);
        int merit = EngineeringTechMath.applyExpectedBonus(baseMerit, meritBonus, rng.nextDouble());
        int blueprints = CampaignRewardSavedData.computeDecisiveBlueprints(run.rematch, run.unweakenedEligible);

        List<ItemStack> rewards = new ArrayList<>();
        RewardChestSupport.addChunked(rewards, ModItems.MERIT_MEDAL.get(), merit);
        rewards.addAll(CampaignRewardSavedData.buildDecisiveVictoryExtras(run.rematch, run.unweakenedEligible, rng));

        boolean grantedFirstCoilgun = false;
        int bonusWeapons = 0;
        int legendaryCores = 0;
        List<ServerPlayer> firstCoilgunPlayers = new ArrayList<>();
        for (ServerPlayer sp : onlineParticipants) {
            if (!sp.getData(ModAttachments.PLAYER_NPC_LEDGER).firstDecisiveCoilgunClaimed()) {
                firstCoilgunPlayers.add(sp);
            }
        }
        if (!firstCoilgunPlayers.isEmpty()) {
            if (EquipmentDefinitions.find(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID).isPresent()) {
                rewards.add(EquipmentRules.create(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID));
                grantedFirstCoilgun = true;
                for (ServerPlayer sp : firstCoilgunPlayers) {
                    sp.getData(ModAttachments.PLAYER_NPC_LEDGER).markFirstDecisiveCoilgunClaimed();
                    NpcNetworking.syncLedgerTo(sp, null);
                }
            } else {
                ModLog.warn(ModLog.Event.DECISIVE_BATTLE, "action", "chest_missing_equipment",
                        "id", DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID, "site", run.beaconPos.toShortString());
            }
        } else if (rng.nextDouble() < DecisiveRewardMath.bonusWeaponChance(run.unweakenedEligible)) {
            ResourceLocation weaponId = DecisiveRewardMath.pickBossWeaponReward(run.variant, rng.nextDouble());
            if (EquipmentDefinitions.find(weaponId).isPresent()) {
                rewards.add(EquipmentRules.create(weaponId));
                bonusWeapons = 1;
            } else {
                ModLog.warn(ModLog.Event.DECISIVE_BATTLE, "action", "chest_missing_equipment",
                        "id", weaponId, "site", run.beaconPos.toShortString());
            }
        }
        if (rng.nextDouble() < DecisiveRewardMath.legendaryCoreChance(run.unweakenedEligible)) {
            ResourceLocation shipId = DecisiveRewardMath.pickLegendaryShip(run.variant);
            if (ShipDefinitions.byId(shipId) != null) {
                rewards.add(RiggingCoreRules.create(shipId));
                legendaryCores = 1;
            } else {
                ModLog.warn(ModLog.Event.DECISIVE_BATTLE, "action", "chest_missing_ship",
                        "id", shipId, "site", run.beaconPos.toShortString());
            }
        }

        List<BlockPos> placedChests = RewardChestSupport.spawnRewardChests(sl, run.beaconPos, rewards, false, null);
        Component locationMsg = RewardChestSupport.formatLocationMessage(placedChests);

        for (UUID pid : run.participantUuids) {
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(pid);
            if (sp != null) {
                ModAdvancements.grant(sp, ModAdvancements.FIRST_DECISIVE_VICTORY);
                ModAdvancements.award(sp, ModAdvancements.DEFEAT_ALL_DAMES, run.variant.name().toLowerCase(Locale.ROOT));
                if (run.unweakenedEligible) {
                    ModAdvancements.grant(sp, ModAdvancements.DECISIVE_UNWEAKENED_CLEAR);
                }
                if (grantedFirstCoilgun) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.decisive.first_coilgun_claimed")
                            .withStyle(ChatFormatting.AQUA));
                } else if (bonusWeapons > 0) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.decisive.bonus_coilgun_claimed",
                            bonusWeapons).withStyle(ChatFormatting.AQUA));
                }
                if (legendaryCores > 0) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.decisive.legendary_core_claimed",
                            legendaryCores).withStyle(ChatFormatting.LIGHT_PURPLE));
                }
                sp.playNotifySound(ModSounds.DECISIVE_VICTORY.get(), SoundSource.AMBIENT, 0.9F, 1.0F);
            }
        }

        DecisiveCommandBeaconBlockEntity be = getLoadedBlockEntity(sl, run.beaconPos, DecisiveCommandBeaconBlockEntity.class);
        if (be != null) {
            be.finishVictory(sl);
        }
        Component msg = Component.translatable(
                run.unweakenedEligible ? "message.piranport.decisive.victory_unweakened" : "message.piranport.decisive.victory",
                Component.translatable(run.variant.variantNameKey()), merit, blueprints
        ).withStyle(ChatFormatting.GOLD);
        broadcastNearby(sl, run.beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS, msg, false);
        broadcastNearby(sl, run.beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS, locationMsg, false);
    }

    private static void abortRun(ServerLevel sl, ActiveDecisiveRun run, String msgKey) {
        cleanupRunEntities(sl, run);
        DecisiveClusterSavedData clusterData = DecisiveClusterSavedData.get(sl);
        clusterData.removeActiveRun(run.beaconPos);
        var state = clusterData.stateOf(run.clusterKey);
        DecisiveCommandBeaconBlockEntity be = getLoadedBlockEntity(sl, run.beaconPos, DecisiveCommandBeaconBlockEntity.class);
        if (be != null) {
            be.resetToPreBattle(sl, state.conquered());
        }
        var reason = Component.translatable(msgKey).withStyle(ChatFormatting.YELLOW);
        int destroyed = run.rematch ? 0 : state.weakenedCount();
        if (destroyed > 0) {
            reason.append("\n").append(Component.translatable("message.piranport.decisive.weakened_kept", destroyed));
        }
        broadcastNearby(sl, run.beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS, reason, destroyed == 0);
    }

    private static void cleanupRunEntities(ServerLevel sl, ActiveDecisiveRun run) {
        if (sl.getEntity(run.bossUuid) instanceof AbyssalDecisiveBossEntity boss && boss.isAlive()) {
            boss.discard();
        }
        discardAliveEntities(sl, run.escortUuids);
        discardAliveEntities(sl, run.turretUuids);
    }

    public static void forceAbort(ServerLevel sl, BlockPos beaconPos) {
        ensureLoaded(sl);
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.remove(beaconPos);
        if (run != null) {
            abortRun(sl, run, "message.piranport.decisive.aborted_retreat");
        }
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
            Map<BlockPos, ActiveDecisiveRun> removed = ACTIVE_RUNS.remove(sl.dimension());
            LOADED_DIMS.remove(sl.dimension());
            if (removed != null) {
                for (ActiveDecisiveRun run : removed.values()) {
                    if (run.lastActivityGameTime != run.lastPersistedActivityTime) {
                        persistRun(sl, run);
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_RUNS.clear();
        LOADED_DIMS.clear();
    }
}
