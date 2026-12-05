package com.lex0v0.piranport.content.decisive;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalDecisiveBossEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSquadManager;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.decisive.DecisiveBossPhase;
import com.lex0v0.piranport.domain.decisive.DecisiveRewardMath;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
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
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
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
    private static final ResourceLocation ADV_FIRST_DECISIVE =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/first_decisive_victory");
    private static final ResourceLocation ADV_UNWEAKENED_CLEAR =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/decisive_unweakened_clear");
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
        final Set<UUID> participantUuids = new HashSet<>();
        final Set<UUID> escortUuids = new HashSet<>();
        final Set<UUID> turretUuids = new HashSet<>();
        byte liveWeakenedMask;
        boolean unweakenedEligible;
        int disengageTicks;

        ActiveDecisiveRun(UUID runId, BlockPos beaconPos, long clusterKey, boolean rematch,
                          UUID bossUuid, byte initialWeakenedMask) {
            this.runId = runId;
            this.beaconPos = beaconPos.immutable();
            this.clusterKey = clusterKey;
            this.rematch = rematch;
            this.bossUuid = bossUuid;
            this.liveWeakenedMask = rematch ? (byte) 0 : initialWeakenedMask;
            this.unweakenedEligible = rematch || initialWeakenedMask == 0;
        }
    }

    private static final Map<ResourceKey<Level>, Map<BlockPos, ActiveDecisiveRun>> ACTIVE_RUNS = new HashMap<>();

    private DecisiveBattleTracker() {}

    public static StartOutcome tryStartBattle(ServerLevel sl, BlockPos beaconPos,
                                              DecisiveCommandBeaconBlockEntity be,
                                              ServerPlayer starter, boolean rematch) {
        if (sl.getDifficulty() == Difficulty.PEACEFUL) {
            return StartOutcome.PEACEFUL;
        }
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.computeIfAbsent(sl.dimension(), k -> new HashMap<>());
        BlockPos key = beaconPos.immutable();
        if (dimRuns.containsKey(key) || be.beaconState().isActive()) {
            return StartOutcome.ALREADY_ACTIVE;
        }

        long clusterKey = be.clusterKey();
        byte savedMask = DecisiveClusterSavedData.get(sl).weakenedMask(clusterKey);
        byte effectiveMask = rematch ? (byte) 0 : savedMask;
        UUID runId = UUID.randomUUID();

        // 1. 在内湾中心水面上生成帕奇娜（仅成功刷出后才推进提交，零吞票）
        AbyssalDecisiveBossEntity boss = spawnPachina(sl, key, runId, effectiveMask, rematch);
        if (boss == null) {
            return StartOutcome.SPAWN_FAILED;
        }

        ActiveDecisiveRun run = new ActiveDecisiveRun(runId, key, clusterKey, rematch, boss.getUUID(), savedMask);
        run.participantUuids.add(starter.getUUID());
        dimRuns.put(key, run);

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

        be.beginActiveRun(sl, runId, rematch);
        Component msg = Component.translatable(
                rematch ? "message.piranport.decisive.started_rematch" : "message.piranport.decisive.started",
                DecisiveSubNodeType.countWeakened(effectiveMask)
        ).withStyle(rematch ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.RED);
        broadcastNearby(sl, key, DecisiveBossPhase.TERMINAL_JAM_RADIUS, msg, true);

        ModLog.debug(ModLog.Event.DECISIVE_BATTLE,
                "action", "start",
                "clusterKey", clusterKey,
                "rematch", rematch,
                "weakenedMask", effectiveMask,
                "turrets", run.turretUuids.size(),
                "escorts", run.escortUuids.size());
        return StartOutcome.STARTED;
    }

    private static @Nullable AbyssalDecisiveBossEntity spawnPachina(
            ServerLevel sl, BlockPos beaconPos, UUID runId, byte effectiveMask, boolean rematch) {
        AbyssalDecisiveBossEntity boss = ModEntityTypes.ABYSSAL_DECISIVE_BOSS.get().create(sl);
        if (boss == null) return null;
        int seaY = sl.getChunkSource().getGenerator().getSeaLevel();
        int spawnY = (seaY >= 0 && Math.abs(beaconPos.getY() - seaY) <= 12) ? seaY : beaconPos.getY();
        Vec3 spawnPos = findBossBaySpawnPos(sl, beaconPos, spawnY, boss.getType().getDimensions());
        if (spawnPos == null) return null;
        boss.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, sl.random.nextFloat() * 360.0F, 0.0F);
        boss.finalizeSpawn(sl, sl.getCurrentDifficultyAt(BlockPos.containing(spawnPos)), MobSpawnType.EVENT, null);
        boss.applySpec(AbyssalShipSpecCatalog.BOSS_PACHINA_ID, true);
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
        BlockPos beaconPos = boss.decisiveBeaconPos();
        if (beaconPos == null) return;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        if (run == null || !boss.getUUID().equals(run.bossUuid)) return;

        boolean subAWeakened = DecisiveSubNodeType.SUB_A_AIRFIELD.isWeakened(run.liveWeakenedMask);
        int count = DecisiveBossPhase.escortWaveCount(subAWeakened);
        spawnEscortWave(sl, run, count);
        String key = phase == DecisiveBossPhase.PHASE_2
                ? "message.piranport.decisive.phase2"
                : "message.piranport.decisive.phase3";
        broadcastNearby(sl, beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS,
                Component.translatable(key).withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    private static void spawnEscortWave(ServerLevel sl, ActiveDecisiveRun run, int count) {
        int seaY = sl.getChunkSource().getGenerator().getSeaLevel();
        int spawnY = (seaY >= 0 && Math.abs(run.beaconPos.getY() - seaY) <= 12) ? seaY : run.beaconPos.getY();
        UUID waveSquadId = UUID.randomUUID();
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i) / Math.max(1, count) + sl.random.nextDouble() * 0.35;
            double radius = 18.0 + sl.random.nextDouble() * 6.0;
            Vec3 pos = new Vec3(
                    run.beaconPos.getX() + 0.5 + Math.cos(angle) * radius,
                    spawnY + 0.1,
                    run.beaconPos.getZ() + 0.5 + Math.sin(angle) * radius);
            ResourceLocation spec = TIER4_ESCORT_SPECS[i % TIER4_ESCORT_SPECS.length];
            AbstractAbyssalShipEntity escort = AbyssalShipSpawner.spawnBySpec(
                    sl, spec, pos, run.beaconPos, MobSpawnType.REINFORCEMENT, i == 0, true);
            if (escort != null) {
                escort.assignSquad(waveSquadId, AbyssalFormationType.DIAMOND,
                        i == 0 ? AbyssalFormationRole.FLAGSHIP : AbyssalFormationRole.SCREEN,
                        i, true, null);
                AbyssalSquadManager.get(sl).registerOrRejoin(escort);
                escort.bindDecisiveRun(run.beaconPos, run.runId);
                run.escortUuids.add(escort.getUUID());
            }
        }
    }

    // 副岛物理中继塔被摧毁：写持久化削弱位、塔顶 y+1 直爆共享功勋掉落物、广播并实时赋能交战中主岛。
    public static void onSubNodeDestroyed(ServerLevel sl, AbyssalFortressTurretEntity turret,
                                          long clusterKey, byte nodeBit) {
        DecisiveSubNodeType node = DecisiveSubNodeType.fromBitMask(nodeBit).orElse(null);
        if (node == null) return;

        DecisiveClusterSavedData clusterData = DecisiveClusterSavedData.get(sl);
        boolean newlyWeakened = clusterData.markWeakened(clusterKey, node.bitMask());
        if (!newlyWeakened) {
            return;
        }

        // 在塔顶 y + 1.0 直接爆出甲板共享掉落物（原版 ItemEntity 水中自动上浮，兼容无归属 TNT 爆破）
        RandomSource rng = sl.random;
        double dx = turret.getX();
        double dy = turret.getY() + 1.0;
        double dz = turret.getZ();
        int meritCount = DecisiveRewardMath.rollSubNodeMerit(rng.nextDouble());
        spawnDeckDrop(sl, dx, dy, dz, new ItemStack(ModItems.MERIT_MEDAL.get(), meritCount));
        spawnDeckDrop(sl, dx, dy, dz, new ItemStack(ModItems.FUEL_OIL_BUCKET.get(), 1));
        spawnDeckDrop(sl, dx, dy, dz, new ItemStack(ModItems.ARMOR_PIERCING_SHELL.get(), 8 + rng.nextInt(5)));
        if (DecisiveRewardMath.rollSubNodeArchive(rng.nextDouble())) {
            spawnDeckDrop(sl, dx, dy, dz, new ItemStack(ModItems.ABYSSAL_COMBAT_ARCHIVE.get(), 1));
        }

        sl.playSound(null, dx, dy, dz, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.3F, 0.7F);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, dx, dy, dz, 1, 0.0, 0.0, 0.0, 0.0);

        byte updatedMask = clusterData.weakenedMask(clusterKey);
        int weakenedCount = DecisiveSubNodeType.countWeakened(updatedMask);
        Component msg = Component.translatable(node.weakenedMessageKey(), weakenedCount)
                .withStyle(ChatFormatting.AQUA);
        broadcastNearby(sl, turret.blockPosition(), 256, msg, false);

        // 实时同步给交战中同簇主岛（非满配复战局）
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns != null) {
            for (ActiveDecisiveRun run : dimRuns.values()) {
                if (run.clusterKey == clusterKey && !run.rematch) {
                    run.liveWeakenedMask = updatedMask;
                    run.unweakenedEligible = false;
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

    private static void spawnDeckDrop(ServerLevel sl, double x, double y, double z, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemEntity item = new ItemEntity(sl, x, y, z, stack);
        item.setDeltaMovement((sl.random.nextDouble() - 0.5) * 0.14, 0.24, (sl.random.nextDouble() - 0.5) * 0.14);
        sl.addFreshEntity(item);
    }

    public static boolean isRunActive(ServerLevel sl, @Nullable BlockPos beaconPos, @Nullable UUID runId) {
        if (sl == null || beaconPos == null || runId == null) return false;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return false;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        return run != null && run.runId.equals(runId);
    }

    public static @Nullable Byte activeRunWeakenedMask(ServerLevel sl, @Nullable BlockPos beaconPos, @Nullable UUID runId) {
        if (sl == null || beaconPos == null || runId == null) return null;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return null;
        ActiveDecisiveRun run = dimRuns.get(beaconPos);
        return (run != null && run.runId.equals(runId)) ? run.liveWeakenedMask : null;
    }

    public static boolean isInsideActiveBattle(ServerLevel sl, @Nullable BlockPos pos, int radiusBlocks) {
        if (sl == null || pos == null || radiusBlocks <= 0) return false;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || dimRuns.isEmpty()) return false;
        long rSqr = (long) radiusBlocks * radiusBlocks;
        for (BlockPos sitePos : dimRuns.keySet()) {
            long dx = (long) sitePos.getX() - pos.getX();
            long dz = (long) sitePos.getZ() - pos.getZ();
            if (dx * dx + dz * dz <= rSqr) {
                return true;
            }
        }
        return false;
    }

    public static Component describeActiveProgress(ServerLevel sl, BlockPos beaconPos) {
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        ActiveDecisiveRun run = dimRuns == null ? null : dimRuns.get(beaconPos);
        if (run == null) {
            return Component.translatable("message.piranport.decisive.status_idle");
        }
        if (sl.getEntity(run.bossUuid) instanceof AbyssalDecisiveBossEntity boss && boss.isAlive()) {
            int hpPct = Math.max(1, (int) Math.round(100.0 * boss.getHealth() / Math.max(1.0F, boss.getMaxHealth())));
            return Component.translatable("message.piranport.decisive.status_active",
                    boss.currentPhase().ordinal() + 1, hpPct).withStyle(ChatFormatting.RED);
        }
        return Component.translatable("message.piranport.decisive.status_active", 1, 100).withStyle(ChatFormatting.RED);
    }

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractAbyssalShipEntity ship) || !ship.isDecisiveEnemy()) return;
        if (!(ship.level() instanceof ServerLevel sl)) return;
        if (event.getNewDamage() <= 0.0F) return;
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof ServerPlayer sp)) return;
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.get(ship.decisiveBeaconPos());
        if (run == null || !run.runId.equals(ship.decisiveRunId())) return;
        long maxDistSqr = (long) DecisiveBossPhase.TERMINAL_JAM_RADIUS * DecisiveBossPhase.TERMINAL_JAM_RADIUS;
        if (horizDistSqr(sp.blockPosition(), run.beaconPos) <= maxDistSqr) {
            run.participantUuids.add(sp.getUUID());
        }
    }

    public static void onBossDied(ServerLevel sl, AbyssalDecisiveBossEntity boss, DamageSource source) {
        if (!boss.isDecisiveEnemy()) return;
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
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null || dimRuns.isEmpty()) return;

        Iterator<Map.Entry<BlockPos, ActiveDecisiveRun>> it = dimRuns.entrySet().iterator();
        while (it.hasNext()) {
            ActiveDecisiveRun run = it.next().getValue();
            if (sl.getDifficulty() == Difficulty.PEACEFUL) {
                it.remove();
                abortRun(sl, run, "message.piranport.decisive.aborted_peaceful");
                continue;
            }
            if (hasAlivePlayerNearby(sl, run)) {
                run.disengageTicks = 0;
            } else {
                run.disengageTicks++;
                if (run.disengageTicks >= DecisiveBossPhase.DISENGAGE_RESET_TICKS) {
                    it.remove();
                    abortRun(sl, run, "message.piranport.decisive.aborted_retreat");
                }
            }
        }
    }

    private static boolean hasAlivePlayerNearby(ServerLevel sl, ActiveDecisiveRun run) {
        long maxDistSqr = (long) DecisiveBossPhase.TERMINAL_JAM_RADIUS * DecisiveBossPhase.TERMINAL_JAM_RADIUS;
        for (ServerPlayer sp : sl.players()) {
            if (sp.isAlive() && !sp.isSpectator()
                    && horizDistSqr(sp.blockPosition(), run.beaconPos) <= maxDistSqr) {
                return true;
            }
        }
        return false;
    }

    private static void completeVictory(ServerLevel sl, ActiveDecisiveRun run) {
        cleanupRunEntities(sl, run);
        DecisiveClusterSavedData.get(sl).markConquered(run.clusterKey);

        long now = sl.getGameTime();
        CampaignRewardSavedData vault = CampaignRewardSavedData.get(sl);
        RandomSource rng = sl.random;
        ResourceLocation decisiveId = AbyssalShipSpecCatalog.BOSS_PACHINA_ID;

        for (UUID pid : run.participantUuids) {
            int merit = DecisiveRewardMath.computeMainVictoryMerit(run.rematch, run.unweakenedEligible, rng.nextDouble());
            List<ItemStack> extras = CampaignRewardSavedData.buildDecisiveVictoryExtras(run.unweakenedEligible, rng);
            vault.addPending(new CampaignRewardSavedData.PendingReward(
                    run.beaconPos, run.runId, pid, decisiveId,
                    true, run.unweakenedEligible, !run.rematch,
                    0, now, now + CampaignRewardMath.REWARD_TTL_TICKS,
                    extras, true, merit), now);

            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(pid);
            if (sp != null) {
                grantAdvancement(sp, ADV_FIRST_DECISIVE);
                if (run.unweakenedEligible) {
                    grantAdvancement(sp, ADV_UNWEAKENED_CLEAR);
                }
            }
        }

        if (sl.getChunkSource().getChunkNow(run.beaconPos.getX() >> 4, run.beaconPos.getZ() >> 4) != null
                && sl.getBlockEntity(run.beaconPos) instanceof DecisiveCommandBeaconBlockEntity be) {
            be.finishVictory(sl);
        }
        sl.playSound(null, run.beaconPos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 1.0F, 1.0F);
        Component msg = Component.translatable(
                run.unweakenedEligible ? "message.piranport.decisive.victory_unweakened" : "message.piranport.decisive.victory"
        ).withStyle(ChatFormatting.GOLD);
        broadcastNearby(sl, run.beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS, msg, false);
    }

    private static void abortRun(ServerLevel sl, ActiveDecisiveRun run, String msgKey) {
        cleanupRunEntities(sl, run);
        boolean conquered = DecisiveClusterSavedData.get(sl).isConquered(run.clusterKey);
        if (sl.getChunkSource().getChunkNow(run.beaconPos.getX() >> 4, run.beaconPos.getZ() >> 4) != null
                && sl.getBlockEntity(run.beaconPos) instanceof DecisiveCommandBeaconBlockEntity be) {
            be.resetToPreBattle(sl, conquered);
        }
        broadcastNearby(sl, run.beaconPos, DecisiveBossPhase.TERMINAL_JAM_RADIUS,
                Component.translatable(msgKey).withStyle(ChatFormatting.YELLOW), true);
    }

    private static void cleanupRunEntities(ServerLevel sl, ActiveDecisiveRun run) {
        if (sl.getEntity(run.bossUuid) instanceof AbyssalDecisiveBossEntity boss && boss.isAlive()) {
            boss.discard();
        }
        for (UUID id : run.escortUuids) {
            Entity ent = sl.getEntity(id);
            if (ent != null && ent.isAlive()) {
                ent.discard();
            }
        }
        for (UUID id : run.turretUuids) {
            Entity ent = sl.getEntity(id);
            if (ent != null && ent.isAlive()) {
                ent.discard();
            }
        }
    }

    public static void forceAbort(ServerLevel sl, BlockPos beaconPos) {
        Map<BlockPos, ActiveDecisiveRun> dimRuns = ACTIVE_RUNS.get(sl.dimension());
        if (dimRuns == null) return;
        ActiveDecisiveRun run = dimRuns.remove(beaconPos);
        if (run != null) {
            abortRun(sl, run, "message.piranport.decisive.aborted_retreat");
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            ACTIVE_RUNS.remove(sl.dimension());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_RUNS.clear();
    }

    private static void grantAdvancement(ServerPlayer player, ResourceLocation advId) {
        if (player.getServer() == null) return;
        AdvancementHolder holder = player.getServer().getAdvancements().get(advId);
        if (holder == null) return;
        var progress = player.getAdvancements().getOrStartProgress(holder);
        if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
                player.getAdvancements().award(holder, criterion);
            }
        }
    }

    private static void broadcastNearby(ServerLevel sl, BlockPos center, int radius, Component msg, boolean actionBar) {
        long rSqr = (long) radius * radius;
        for (ServerPlayer sp : sl.players()) {
            if (horizDistSqr(sp.blockPosition(), center) <= rSqr) {
                sp.displayClientMessage(msg, actionBar);
            }
        }
    }

    private static long horizDistSqr(BlockPos a, BlockPos b) {
        long dx = (long) a.getX() - b.getX();
        long dz = (long) a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }
}
