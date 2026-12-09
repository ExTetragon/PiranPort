package com.lex0v0.piranport.content.worldgen.dimension;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationGeometry;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.util.ModLog;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// 深海意志世界独立低密度自然巡逻刷新器：与主世界 enableAbyssalNaturalSpawn 完全解耦，
// 70% 单舰游弋 + 30% 复用 0.3.11 微型巡逻编队（2–3 艘），以 TIER_3 为主、赤潮领海偶现首批 TIER_4，严守 32 格传送门安全区与零区块强载。
public final class AbyssalDimensionPatrolSpawner {
    private static final int TICK_INTERVAL = 120;
    private static final int MIN_SPAWN_DIST = 48;
    private static final int MAX_SPAWN_DIST = 96;
    private static final double MIN_PLAYER_CLEARANCE_SQR = 32.0 * 32.0;
    private static final double NEARBY_COUNT_RADIUS = 128.0;
    private static final int CANDIDATE_ATTEMPTS = 6;

    public record WeightedEntry(ResourceLocation id, double weight) {}

    public static final List<WeightedEntry> DARKTIDE_FLEET_POOL = List.of(
            new WeightedEntry(AbyssalFleetCatalog.PATROL_VANGUARD_MINI_ID, 0.50),
            new WeightedEntry(AbyssalFleetCatalog.PATROL_AA_SCREEN_MINI_ID, 0.30),
            new WeightedEntry(AbyssalFleetCatalog.PATROL_FJORD_ASW_MINI_ID, 0.20));
    public static final List<WeightedEntry> FJORD_FLEET_POOL = List.of(
            new WeightedEntry(AbyssalFleetCatalog.PATROL_FJORD_ASW_MINI_ID, 0.55),
            new WeightedEntry(AbyssalFleetCatalog.PATROL_WOLFPACK_MINI_ID, 0.35),
            new WeightedEntry(AbyssalFleetCatalog.PATROL_VANGUARD_MINI_ID, 0.10));
    public static final List<WeightedEntry> CRIMSON_FLEET_POOL = List.of(
            new WeightedEntry(AbyssalFleetCatalog.PATROL_MISSILE_PICKET_MINI_ID, 0.45),
            new WeightedEntry(AbyssalFleetCatalog.PATROL_VANGUARD_MINI_ID, 0.35),
            new WeightedEntry(AbyssalFleetCatalog.PATROL_AA_SCREEN_MINI_ID, 0.20));

    public static final List<WeightedEntry> DARKTIDE_SPEC_POOL = List.of(
            new WeightedEntry(id("dd_tau_iii"), 0.12),
            new WeightedEntry(id("dd_delta_iii"), 0.08),
            new WeightedEntry(id("dd_beta_iii"), 0.08),
            new WeightedEntry(id("cl_theta_iii"), 0.10),
            new WeightedEntry(id("cl_eta_iii"), 0.08),
            new WeightedEntry(id("cl_zeta_iii"), 0.06),
            new WeightedEntry(id("ca_kappa_iii"), 0.08),
            new WeightedEntry(id("bc_mu_iii"), 0.06),
            new WeightedEntry(id("bb_xi_iii"), 0.06),
            new WeightedEntry(id("cvl_pi_iii"), 0.06),
            new WeightedEntry(id("ss_chi_iii"), 0.06),
            new WeightedEntry(id("dd_gamma_ii"), 0.04),
            new WeightedEntry(id("cl_eta_ii"), 0.04),
            new WeightedEntry(id("ca_iota_ii"), 0.04),
            new WeightedEntry(id("ca_kappa_iv"), 0.02),
            new WeightedEntry(id("dd_tau_iv"), 0.02));

    public static final List<WeightedEntry> FJORD_SPEC_POOL = List.of(
            new WeightedEntry(id("ss_chi_iii"), 0.22),
            new WeightedEntry(id("ss_chi_iv"), 0.10),
            new WeightedEntry(id("ss_phi_ii"), 0.08),
            new WeightedEntry(id("dd_delta_iii"), 0.16),
            new WeightedEntry(id("dd_delta_iv"), 0.06),
            new WeightedEntry(id("dd_tau_iii"), 0.08),
            new WeightedEntry(id("cl_theta_iii"), 0.08),
            new WeightedEntry(id("cl_zeta_iii"), 0.08),
            new WeightedEntry(id("cvl_omicron_iii"), 0.08),
            new WeightedEntry(id("dd_gamma_ii"), 0.06));

    public static final List<WeightedEntry> CRIMSON_SPEC_POOL = List.of(
            new WeightedEntry(id("dd_tau_iv"), 0.06),
            new WeightedEntry(id("dd_beta_iv"), 0.07),
            new WeightedEntry(id("dd_delta_iv"), 0.04),
            new WeightedEntry(id("cl_eta_iv"), 0.06),
            new WeightedEntry(id("ca_kappa_iv"), 0.05),
            new WeightedEntry(id("bb_xi_iv"), 0.04),
            new WeightedEntry(id("cv_sigma_iv"), 0.04),
            new WeightedEntry(id("cvl_pi_iv"), 0.04),
            new WeightedEntry(id("ss_chi_iv"), 0.05),
            new WeightedEntry(id("dd_beta_iii"), 0.08),
            new WeightedEntry(id("cl_eta_iii"), 0.07),
            new WeightedEntry(id("cl_zeta_iii"), 0.06),
            new WeightedEntry(id("ca_kappa_iii"), 0.07),
            new WeightedEntry(id("bc_mu_iii"), 0.06),
            new WeightedEntry(id("bb_xi_iii"), 0.06),
            new WeightedEntry(id("cv_sigma_iii"), 0.05),
            new WeightedEntry(id("cvl_pi_iii"), 0.05),
            new WeightedEntry(id("ca_kappa_elite"), 0.025),
            new WeightedEntry(id("ss_chi_elite"), 0.025));

    private AbyssalDimensionPatrolSpawner() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public static void serverTickLevel(ServerLevel level) {
        if (!AbyssalDimensions.isAbyssalWill(level)) return;
        if (level.getGameTime() % TICK_INTERVAL != 0) return;
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        if (!Config.ENABLE_ABYSSAL_DIMENSION_NATURAL_SPAWN.get()) return;

        int maxNearby = Config.ABYSSAL_DIMENSION_MAX_NEARBY_HOSTILES.get();
        if (maxNearby <= 0) return;

        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return;

        double squadChance = Mth.clamp(Config.ABYSSAL_DIMENSION_PATROL_SQUAD_CHANCE.get(), 0.0, 1.0);
        int seaLevel = level.getChunkSource().getGenerator().getSeaLevel();
        RandomSource random = level.getRandom();

        for (ServerPlayer player : players) {
            if (player.isSpectator() || !player.isAlive()) continue;
            int nearby = countNearbyHostileAbyssals(level, player.position(), NEARBY_COUNT_RADIUS);
            int remaining = maxNearby - nearby;
            if (remaining <= 0) continue;

            for (int attempt = 0; attempt < CANDIDATE_ATTEMPTS; attempt++) {
                double angle = random.nextDouble() * Math.PI * 2.0;
                double dist = MIN_SPAWN_DIST + random.nextDouble() * (MAX_SPAWN_DIST - MIN_SPAWN_DIST);
                int tx = Mth.floor(player.getX() + Math.cos(angle) * dist);
                int tz = Mth.floor(player.getZ() + Math.sin(angle) * dist);
                LevelChunk chunk = getReadyChunkWithNeighbors(level, tx >> 4, tz >> 4);
                if (chunk == null) {
                    continue;
                }
                BlockPos surfacePos = new BlockPos(tx, seaLevel - 1, tz);
                if (!isFarEnoughFromAllPlayers(players, surfacePos)) {
                    continue;
                }
                // 直接从已就绪 LevelChunk 读取群系，彻底杜绝区块边缘同步等待邻块 BIOMES 状态。
                Holder<Biome> biome = chunk.getNoiseBiome(
                        QuartPos.fromBlock(tx & 15), QuartPos.fromBlock(surfacePos.getY()), QuartPos.fromBlock(tz & 15));
                boolean spawnSquad = remaining >= 3 && random.nextDouble() < squadChance;
                int spawned = trySpawnPatrolAt(level, surfacePos, biome, random, spawnSquad, remaining);
                if (spawned > 0) {
                    ModLog.debug(ModLog.Event.ABYSSAL_DIMENSION, "action", "dimension_patrol_spawn",
                            "squad", spawnSquad, "count", spawned, "x", tx, "z", tz);
                    break;
                }
            }
        }
    }

    public static int countNearbyHostileAbyssals(ServerLevel level, Vec3 center, double radius) {
        AABB box = new AABB(
                center.x - radius, level.getMinBuildHeight(), center.z - radius,
                center.x + radius, level.getMaxBuildHeight(), center.z + radius);
        double radiusSqr = radius * radius;
        int count = 0;
        for (AbstractAbyssalShipEntity ship : level.getEntitiesOfClass(AbstractAbyssalShipEntity.class, box)) {
            if (ship.isAlive() && ship.distanceToSqr(center) <= radiusSqr) {
                count++;
            }
        }
        return count;
    }

    // 公开确定性刷巡逻入口（供常规循环与 GameTest 共用）：严格遵守水深净空与 32 格活跃传送门安全区校验，零区块强载。
    public static int trySpawnPatrolAt(ServerLevel level, BlockPos surfacePos, Holder<Biome> biome,
                                       RandomSource random, boolean asSquad, int budgetRemaining) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || budgetRemaining <= 0) {
            return 0;
        }
        if (getReadyChunkWithNeighbors(level, surfacePos.getX() >> 4, surfacePos.getZ() >> 4) == null) {
            return 0;
        }
        if (AbyssalSpawnGuard.isForbiddenNearSafeStructure(level, surfacePos)) {
            return 0;
        }
        if (CampaignSiteTracker.isInsideActiveCampaign(level, surfacePos, CampaignRewardMath.VISUAL_ARENA_RADIUS)) {
            return 0;
        }
        if (!AbstractAbyssalShipEntity.isOpenDeepWater(level, surfacePos)) {
            return 0;
        }

        if (asSquad && budgetRemaining >= 2) {
            ResourceLocation fleetId = pickPatrolFleet(biome, random);
            if (canSpawnPatrolFleetSafely(level, surfacePos, fleetId, budgetRemaining)) {
                var res = AbyssalShipSpawner.spawnFleet(
                        level, fleetId, Vec3.atBottomCenterOf(surfacePos), null, null, MobSpawnType.NATURAL);
                return res != null ? res.spawned().size() : 0;
            }
            // 编队侧翼护卫或潜艇若落入悬崖岸壁/浅水/32 格安全区或超出剩余名额，优雅回退为已通过校验的单舰。
        }

        ResourceLocation specId = pickPatrolSpec(biome, random);
        Vec3 spawnPos = new Vec3(surfacePos.getX() + 0.5, surfacePos.getY() + 0.1, surfacePos.getZ() + 0.5);
        AbstractAbyssalShipEntity ship = AbyssalShipSpawner.spawnBySpec(
                level, specId, spawnPos, null, MobSpawnType.NATURAL, false);
        return ship != null ? 1 : 0;
    }

    // 预检编队在当前难度下的全体成员偏移落点，防止护卫舰/潜艇刷进峡湾悬崖、浅滩或 32 格传送门安全区（零区块强载）。
    private static boolean canSpawnPatrolFleetSafely(ServerLevel level, BlockPos surfacePos,
                                                     ResourceLocation fleetId, int budgetRemaining) {
        var opt = AbyssalFleetCatalog.find(fleetId);
        if (opt.isEmpty()) return false;
        AbyssalFleetTemplate template = opt.get();
        int diffId = Math.max(AbyssalFleetMemberSpec.DIFFICULTY_EASY, level.getDifficulty().getId());
        List<AbyssalFleetMemberSpec> members = template.membersForDifficulty(diffId);
        if (members.isEmpty() || members.size() > budgetRemaining) {
            return false;
        }

        AbyssalFormationType formation = template.resolveFormation(null);
        int flagshipIdx = AbyssalShipSpawner.selectFlagshipIndex(members);
        Map<AbyssalFormationRole, Integer> roleTotals = new EnumMap<>(AbyssalFormationRole.class);
        for (int i = 0; i < members.size(); i++) {
            if (i == flagshipIdx) continue;
            AbyssalFormationRole role = members.get(i).role() == AbyssalFormationRole.FLAGSHIP
                    ? AbyssalFormationRole.MAIN_LINE : members.get(i).role();
            roleTotals.merge(role, 1, Integer::sum);
        }
        Map<AbyssalFormationRole, Integer> roleCounters = new EnumMap<>(AbyssalFormationRole.class);
        List<ServerPlayer> players = level.players();
        Vec3 origin = Vec3.atBottomCenterOf(surfacePos);

        for (int i = 0; i < members.size(); i++) {
            if (i == flagshipIdx) continue;
            AbyssalFleetMemberSpec member = members.get(i);
            AbyssalFormationRole role = member.role() == AbyssalFormationRole.FLAGSHIP
                    ? AbyssalFormationRole.MAIN_LINE : member.role();
            int rIdx = roleCounters.getOrDefault(role, 0);
            roleCounters.put(role, rIdx + 1);
            int rCount = roleTotals.getOrDefault(role, 1);
            AbyssalFormationGeometry.LocalSlot local =
                    AbyssalFormationGeometry.computeLocalSlot(formation, role, rIdx, rCount);
            AbyssalFormationGeometry.Offset2D off = AbyssalFormationGeometry.toWorldOffset(local, 0.0, 1.0);
            BlockPos memberSurface = new BlockPos(
                    Mth.floor(origin.x + off.x()), surfacePos.getY(), Mth.floor(origin.z + off.z()));
            if (getReadyChunkWithNeighbors(level, memberSurface.getX() >> 4, memberSurface.getZ() >> 4) == null) {
                return false;
            }
            if (!isFarEnoughFromAllPlayers(players, memberSurface)) {
                return false;
            }
            if (AbyssalSpawnGuard.isForbiddenNearSafeStructure(level, memberSurface)) {
                return false;
            }
            if (CampaignSiteTracker.isInsideActiveCampaign(level, memberSurface, CampaignRewardMath.VISUAL_ARENA_RADIUS)) {
                return false;
            }
            if (!AbstractAbyssalShipEntity.isOpenDeepWater(level, memberSurface)) {
                return false;
            }
            if (member.role() == AbyssalFormationRole.SUB_FLANK) {
                BlockPos subPos = memberSurface.below(3);
                if (!level.getBlockState(subPos).getCollisionShape(level, subPos).isEmpty()
                        || !level.getBlockState(subPos.below()).getCollisionShape(level, subPos.below()).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static LevelChunk getReadyChunkWithNeighbors(ServerLevel level, int cx, int cz) {
        var chunkSource = level.getChunkSource();
        LevelChunk center = chunkSource.getChunkNow(cx, cz);
        if (center == null) return null;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (chunkSource.getChunkNow(cx + dx, cz + dz) == null) {
                    return null;
                }
            }
        }
        return center;
    }

    public static ResourceLocation pickPatrolFleet(Holder<Biome> biome, RandomSource random) {
        if (biome != null && biome.is(AbyssalDimensions.SHROUDED_FJORD)) {
            return pickWeighted(FJORD_FLEET_POOL, random.nextDouble());
        }
        if (biome != null && biome.is(AbyssalDimensions.CRIMSON_TIDE_SEA)) {
            return pickWeighted(CRIMSON_FLEET_POOL, random.nextDouble());
        }
        return pickWeighted(DARKTIDE_FLEET_POOL, random.nextDouble());
    }

    // 按深海 3 核心群系分配单舰巡逻型号（各池权重精确和为 1.000，迷雾峡湾禁重航母，赤潮领海接入 12 特化/旗舰）。
    public static ResourceLocation pickPatrolSpec(Holder<Biome> biome, RandomSource random) {
        if (biome != null && biome.is(AbyssalDimensions.CRIMSON_TIDE_SEA)) {
            return pickWeighted(CRIMSON_SPEC_POOL, random.nextDouble());
        }
        if (biome != null && biome.is(AbyssalDimensions.SHROUDED_FJORD)) {
            return pickWeighted(FJORD_SPEC_POOL, random.nextDouble());
        }
        return pickWeighted(DARKTIDE_SPEC_POOL, random.nextDouble());
    }

    public static ResourceLocation pickWeighted(List<WeightedEntry> entries, double unitRoll) {
        double r = Double.isNaN(unitRoll) ? 0.0 : Math.clamp(unitRoll, 0.0, 0.999999);
        double acc = 0.0;
        for (WeightedEntry entry : entries) {
            acc += entry.weight();
            if (r < acc) {
                return entry.id();
            }
        }
        return entries.getLast().id();
    }

    private static boolean isFarEnoughFromAllPlayers(List<ServerPlayer> players, BlockPos pos) {
        double cx = pos.getX() + 0.5;
        double cz = pos.getZ() + 0.5;
        for (ServerPlayer player : players) {
            if (player.isSpectator()) continue;
            double dx = player.getX() - cx;
            double dz = player.getZ() - cz;
            if (dx * dx + dz * dz < MIN_PLAYER_CLEARANCE_SQR) {
                return false;
            }
        }
        return true;
    }
}
