package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationGeometry;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalGarrisonSite;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海具体型号统一刷舰工厂与遗迹加权抽舰器：按 AbyssalHullClass 映射承载实体骨架，并结合据点、世界难度与局部区域难度抽取 Α–Ψ 具体型号。
public final class AbyssalShipSpawner {
    public enum GarrisonSite {
        SUPPLY_STATION,
        OUTPOST,
        BASE
    }

    public record FleetSpawnResult(
            UUID squadId,
            AbyssalFormationType formation,
            List<AbstractAbyssalShipEntity> spawned
    ) {}

    public static GarrisonSite toLegacySite(@Nullable AbyssalGarrisonSite site) {
        if (site == null) return GarrisonSite.OUTPOST;
        return switch (site) {
            case SUPPLY_STATION -> GarrisonSite.SUPPLY_STATION;
            case OUTPOST -> GarrisonSite.OUTPOST;
            case BASE -> GarrisonSite.BASE;
        };
    }

    public static @Nullable EntityType<? extends AbstractAbyssalShipEntity> entityTypeForMember(AbyssalFleetMemberSpec member) {
        if (member == null) return null;
        if (member.isFixedSpec()) {
            var spec = AbyssalShipSpecCatalog.find(member.specId());
            if (spec.isPresent()) {
                return entityTypeForHull(spec.get().hullClass());
            }
            return null;
        }
        return entityTypeForHull(member.hullClass());
    }

    public static List<EntityType<? extends Mob>> planTemplateEntityTypes(ResourceLocation fleetId, Difficulty difficulty) {
        if (difficulty == Difficulty.PEACEFUL) return List.of();
        AbyssalFleetTemplate template = AbyssalFleetCatalog.requireOrBuiltin(fleetId);
        List<AbyssalFleetMemberSpec> members = template.membersForDifficulty(difficulty.getId());
        List<EntityType<? extends Mob>> roster = new ArrayList<>(members.size());
        for (AbyssalFleetMemberSpec member : members) {
            EntityType<? extends AbstractAbyssalShipEntity> type = entityTypeForMember(member);
            if (type != null) {
                roster.add(type);
            }
        }
        return roster;
    }

    public static @Nullable ResourceLocation resolveMemberSpec(
            AbyssalFleetMemberSpec member, Difficulty difficulty,
            @Nullable DifficultyInstance localDiff, RandomSource random) {
        if (member.isFixedSpec()) {
            return member.specId();
        }
        float special = localDiff == null ? 0.0F : Math.clamp(localDiff.getSpecialMultiplier(), 0.0F, 1.0F);
        return pickGarrisonSpec(member.hullClass(), toLegacySite(member.garrisonSite()),
                difficulty, special, random, member.flagshipCandidate());
    }

    // 供三大遗迹分块驻军复用的单成员刷舰入口：支持固定 SpecId 与动态加权双轨，自动绑定持久化 SquadId。
    public static @Nullable AbstractAbyssalShipEntity spawnTemplateMemberAt(
            ServerLevelAccessor level,
            AbyssalFleetTemplate template,
            AbyssalFleetMemberSpec member,
            int slotIndex,
            boolean isFlagship,
            UUID squadId,
            @Nullable AbyssalFormationType formationOverride,
            Vec3 pos,
            @Nullable BlockPos homeAnchor,
            MobSpawnType spawnType,
            RandomSource random,
            boolean persistent) {
        EntityType<? extends AbstractAbyssalShipEntity> type = entityTypeForMember(member);
        if (type == null) return null;
        AbstractAbyssalShipEntity ship = type.create(level.getLevel());
        if (ship == null) return null;
        ship.moveTo(pos.x, pos.y, pos.z, random.nextFloat() * 360.0F, 0.0F);
        DifficultyInstance localDiff = level.getCurrentDifficultyAt(BlockPos.containing(pos));
        ship.finalizeSpawn(level, localDiff, spawnType, null);
        if (persistent) {
            ship.setPersistenceRequired();
        }
        ResourceLocation chosenSpec = resolveMemberSpec(member, level.getDifficulty(), localDiff, random);
        if (chosenSpec != null && AbyssalShipSpecCatalog.find(chosenSpec).isPresent()) {
            ship.applySpec(chosenSpec, true);
        }
        if (homeAnchor != null) {
            ship.setHomeAnchor(homeAnchor);
        }
        AbyssalFormationType formation = template.resolveFormation(formationOverride);
        AbyssalFormationRole role = isFlagship ? AbyssalFormationRole.FLAGSHIP : member.role();
        ship.assignSquad(squadId, formation, role, slotIndex, template.allowFlagshipHandover(), template.friendlyFireOverride());
        if (isFlagship) {
            ship.setFlagship(true);
        }
        if (!level.addFreshEntity(ship)) {
            return null;
        }
        if (level instanceof ServerLevel sl && sl.getEntity(ship.getUUID()) == ship) {
            AbyssalSquadManager.get(sl).registerOrRejoin(ship);
        }
        return ship;
    }

    // 整支编队生成入口（用于 /piranport abyssal fleet spawn、试炼波次与 GameTest）：按阵型初始槽位一次布阵。
    public static @Nullable FleetSpawnResult spawnFleet(
            ServerLevelAccessor level,
            ResourceLocation fleetId,
            Vec3 origin,
            @Nullable BlockPos homeAnchor,
            @Nullable AbyssalFormationType formationOverride,
            MobSpawnType spawnType) {
        var opt = AbyssalFleetCatalog.find(fleetId);
        if (opt.isEmpty()) return null;
        AbyssalFleetTemplate template = opt.get();
        int diffId = Math.max(AbyssalFleetMemberSpec.DIFFICULTY_EASY, level.getDifficulty().getId());
        List<AbyssalFleetMemberSpec> members = template.membersForDifficulty(diffId);
        if (members.isEmpty()) return null;

        UUID squadId = UUID.randomUUID();
        AbyssalFormationType formation = template.resolveFormation(formationOverride);
        int flagshipIdx = selectFlagshipIndex(members);
        Map<AbyssalFormationRole, Integer> roleTotals = new EnumMap<>(AbyssalFormationRole.class);
        for (int i = 0; i < members.size(); i++) {
            if (i == flagshipIdx) continue;
            AbyssalFormationRole role = members.get(i).role() == AbyssalFormationRole.FLAGSHIP
                    ? AbyssalFormationRole.MAIN_LINE : members.get(i).role();
            roleTotals.merge(role, 1, Integer::sum);
        }
        Map<AbyssalFormationRole, Integer> roleCounters = new EnumMap<>(AbyssalFormationRole.class);
        List<AbstractAbyssalShipEntity> spawned = new ArrayList<>(members.size());
        RandomSource rng = level.getRandom();

        for (int i = 0; i < members.size(); i++) {
            AbyssalFleetMemberSpec member = members.get(i);
            boolean isFlag = (i == flagshipIdx);
            Vec3 pos;
            if (isFlag) {
                pos = origin;
            } else {
                AbyssalFormationRole role = member.role() == AbyssalFormationRole.FLAGSHIP
                        ? AbyssalFormationRole.MAIN_LINE : member.role();
                int rIdx = roleCounters.getOrDefault(role, 0);
                roleCounters.put(role, rIdx + 1);
                int rCount = roleTotals.getOrDefault(role, 1);
                AbyssalFormationGeometry.LocalSlot local =
                        AbyssalFormationGeometry.computeLocalSlot(formation, role, rIdx, rCount);
                AbyssalFormationGeometry.Offset2D off = AbyssalFormationGeometry.toWorldOffset(local, 0.0, 1.0);
                double y = member.role() == AbyssalFormationRole.SUB_FLANK ? origin.y - 3.5 : origin.y;
                pos = new Vec3(origin.x + off.x(), y, origin.z + off.z());
            }
            AbstractAbyssalShipEntity ship = spawnTemplateMemberAt(
                    level, template, member, i, isFlag, squadId, formation, pos, homeAnchor, spawnType, rng, false);
            if (ship != null) {
                spawned.add(ship);
            }
        }
        if (level instanceof ServerLevel sl) {
            AbyssalFleetSquad squad = AbyssalSquadManager.get(sl).find(squadId);
            if (squad != null) {
                squad.refreshIfNeeded(sl, sl.getGameTime());
            }
        }
        return new FleetSpawnResult(squadId, formation, List.copyOf(spawned));
    }

    // 海域战役整波原子刷舰入口：复用 AbyssalSquadManager 实时编队与副旗舰交接，不传遗迹 homeAnchor，强制持久化，任一关键入场失败整体回滚。
    public static List<AbstractAbyssalShipEntity> spawnCampaignWave(
            ServerLevel level,
            List<CampaignSiteTracker.PlannedShipSpawn> plan,
            AbyssalFormationType formation,
            boolean allowFlagshipHandover,
            BlockPos buoyPos,
            UUID runId) {
        return spawnCampaignWave(level, plan, formation, allowFlagshipHandover, buoyPos, runId, null, 1.0);
    }

    public static List<AbstractAbyssalShipEntity> spawnCampaignWave(
            ServerLevel level,
            List<CampaignSiteTracker.PlannedShipSpawn> plan,
            AbyssalFormationType formation,
            boolean allowFlagshipHandover,
            BlockPos buoyPos,
            UUID runId,
            @Nullable CampaignOminousAffix ominousAffix,
            double convoyTargetHpMultiplier) {
        if (plan == null || plan.isEmpty()) {
            return List.of();
        }
        UUID squadId = UUID.randomUUID();
        List<AbstractAbyssalShipEntity> spawned = new ArrayList<>(plan.size());
        RandomSource rng = level.getRandom();
        boolean flagshipAdded = false;

        for (CampaignSiteTracker.PlannedShipSpawn entry : plan) {
            var specOpt = AbyssalShipSpecCatalog.find(entry.specId());
            if (specOpt.isEmpty()) {
                rollbackSpawned(spawned);
                return List.of();
            }
            EntityType<? extends AbstractAbyssalShipEntity> entityType = entityTypeForHull(specOpt.get().hullClass());
            if (entityType == null) {
                rollbackSpawned(spawned);
                return List.of();
            }
            AbstractAbyssalShipEntity ship = entityType.create(level);
            if (ship == null) {
                rollbackSpawned(spawned);
                return List.of();
            }
            ship.moveTo(entry.pos().x, entry.pos().y, entry.pos().z, rng.nextFloat() * 360.0F, 0.0F);
            ship.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(entry.pos())), MobSpawnType.EVENT, null);
            ship.setPersistenceRequired();
            ship.applySpec(entry.specId(), true);
            ship.setHomeAnchor(null);
            boolean isConvoyAo = specOpt.get().hullClass() == AbyssalHullClass.SUPPLY_SHIP && convoyTargetHpMultiplier > 1.0001;
            if (isConvoyAo) {
                var maxHpAttr = ship.getAttribute(Attributes.MAX_HEALTH);
                if (maxHpAttr != null) {
                    maxHpAttr.setBaseValue(Math.min(1024.0, Math.max(1.0, maxHpAttr.getBaseValue() * convoyTargetHpMultiplier)));
                    ship.setHealth(ship.getMaxHealth());
                }
            }
            ship.bindCampaignSite(buoyPos, runId, ominousAffix, isConvoyAo);
            ship.assignSquad(squadId, formation, entry.role(), entry.slotIndex(),
                    allowFlagshipHandover, AbyssalFriendlyFireSpec.INHERIT);
            if (entry.flagship()) {
                ship.setFlagship(true);
            }
            if (!level.addFreshEntity(ship)) {
                if (entry.flagship()) {
                    rollbackSpawned(spawned);
                    return List.of();
                }
                continue;
            }
            spawned.add(ship);
            if (entry.flagship()) {
                flagshipAdded = true;
            }
            AbyssalSquadManager.get(level).registerOrRejoin(ship);
        }

        if (!CampaignRewardMath.meetsWavePlacementThreshold(plan.size(), spawned.size(), flagshipAdded)) {
            rollbackSpawned(spawned);
            return List.of();
        }
        AbyssalFleetSquad squad = AbyssalSquadManager.get(level).find(squadId);
        if (squad != null) {
            squad.refreshIfNeeded(level, level.getGameTime());
        }
        return List.copyOf(spawned);
    }

    public static @Nullable AbstractAbyssalShipEntity spawnCampaignReinforcement(
            ServerLevel level,
            ResourceLocation specId,
            Vec3 pos,
            AbyssalFormationType formation,
            BlockPos buoyPos,
            UUID runId,
            @Nullable CampaignOminousAffix ominousAffix) {
        var specOpt = AbyssalShipSpecCatalog.find(specId);
        if (specOpt.isEmpty()) return null;
        EntityType<? extends AbstractAbyssalShipEntity> entityType = entityTypeForHull(specOpt.get().hullClass());
        if (entityType == null) return null;
        AbstractAbyssalShipEntity ship = entityType.create(level);
        if (ship == null) return null;
        ship.moveTo(pos.x, pos.y, pos.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
        ship.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(pos)), MobSpawnType.EVENT, null);
        ship.setPersistenceRequired();
        ship.applySpec(specId, true);
        ship.setHomeAnchor(null);
        ship.bindCampaignSite(buoyPos, runId, ominousAffix, false);
        ship.assignSquad(UUID.randomUUID(), formation, AbyssalFormationRole.VANGUARD, 0,
                false, AbyssalFriendlyFireSpec.INHERIT);
        return level.addFreshEntity(ship) ? ship : null;
    }

    private static void rollbackSpawned(List<AbstractAbyssalShipEntity> spawned) {
        for (AbstractAbyssalShipEntity ship : spawned) {
            if (ship != null && !ship.isRemoved()) {
                ship.discard();
            }
        }
        spawned.clear();
    }

    public static int selectFlagshipIndex(List<AbyssalFleetMemberSpec> members) {
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).role() == AbyssalFormationRole.FLAGSHIP) return i;
        }
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).flagshipCandidate()) return i;
        }
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).role() != AbyssalFormationRole.SUPPORT) return i;
        }
        return members.isEmpty() ? -1 : 0;
    }

    private static final ResourceLocation DD_ALPHA_I = id("dd_alpha_i");
    private static final ResourceLocation DD_GAMMA_II = id("dd_gamma_ii");
    private static final ResourceLocation DD_TAU_III = id("dd_tau_iii");
    private static final ResourceLocation DD_BETA_III = id("dd_beta_iii");
    private static final ResourceLocation DD_DELTA_III = id("dd_delta_iii");
    private static final ResourceLocation CL_EPSILON_I = id("cl_epsilon_i");
    private static final ResourceLocation CL_ETA_II = id("cl_eta_ii");
    private static final ResourceLocation CL_ETA_III = id("cl_eta_iii");
    private static final ResourceLocation CL_THETA_III = id("cl_theta_iii");
    private static final ResourceLocation CL_ZETA_III = id("cl_zeta_iii");
    private static final ResourceLocation CA_IOTA_I = id("ca_iota_i");
    private static final ResourceLocation CA_IOTA_II = id("ca_iota_ii");
    private static final ResourceLocation CA_KAPPA_III = id("ca_kappa_iii");
    private static final ResourceLocation CA_KAPPA_ELITE = id("ca_kappa_elite");
    private static final ResourceLocation BC_LAMBDA_II = id("bc_lambda_ii");
    private static final ResourceLocation BC_MU_III = id("bc_mu_iii");
    private static final ResourceLocation BB_NU_II = id("bb_nu_ii");
    private static final ResourceLocation BB_XI_III = id("bb_xi_iii");
    private static final ResourceLocation BB_XI_ELITE = id("bb_xi_elite");
    private static final ResourceLocation CVL_OMICRON_I = id("cvl_omicron_i");
    private static final ResourceLocation CVL_OMICRON_III = id("cvl_omicron_iii");
    private static final ResourceLocation CVL_PI_II = id("cvl_pi_ii");
    private static final ResourceLocation CVL_PI_III = id("cvl_pi_iii");
    private static final ResourceLocation CV_RHO_II = id("cv_rho_ii");
    private static final ResourceLocation CV_SIGMA_III = id("cv_sigma_iii");
    private static final ResourceLocation CV_SIGMA_ELITE = id("cv_sigma_elite");
    private static final ResourceLocation SS_UPSILON_I = id("ss_upsilon_i");
    private static final ResourceLocation SS_PHI_II = id("ss_phi_ii");
    private static final ResourceLocation SS_CHI_III = id("ss_chi_iii");
    private static final ResourceLocation SS_CHI_ELITE = id("ss_chi_elite");
    private static final ResourceLocation AO_PSI_I = id("ao_psi_i");
    private static final ResourceLocation AO_PSI_II = id("ao_psi_ii");
    private static final ResourceLocation TURRET_DUAL_II = id("turret_dual_ii");

    private AbyssalShipSpawner() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public static @Nullable EntityType<? extends AbstractAbyssalShipEntity> entityTypeForHull(AbyssalHullClass hullClass) {
        if (hullClass == null) return null;
        return switch (hullClass) {
            case DESTROYER -> ModEntityTypes.ABYSSAL_DESTROYER.get();
            case LIGHT_CRUISER -> ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get();
            case HEAVY_CRUISER -> ModEntityTypes.ABYSSAL_CRUISER.get();
            case BATTLECRUISER -> ModEntityTypes.ABYSSAL_BATTLECRUISER.get();
            case BATTLESHIP -> ModEntityTypes.ABYSSAL_BATTLESHIP.get();
            case LIGHT_CARRIER -> ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get();
            case CARRIER -> ModEntityTypes.ABYSSAL_CARRIER.get();
            case SUBMARINE -> ModEntityTypes.ABYSSAL_SUBMARINE.get();
            case SUPPLY_SHIP -> ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get();
            case FORTRESS_TURRET -> ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get();
            case DECISIVE_BOSS -> ModEntityTypes.ABYSSAL_DECISIVE_BOSS.get();
            case TARGET_DUMMY -> null;
        };
    }

    public static @Nullable AbstractAbyssalShipEntity spawnBySpec(
            ServerLevelAccessor level, ResourceLocation specId, Vec3 pos,
            @Nullable BlockPos homeAnchor, MobSpawnType spawnType, boolean flagship) {
        return spawnBySpec(level, specId, pos, homeAnchor, spawnType, flagship, false);
    }

    public static @Nullable AbstractAbyssalShipEntity spawnBySpec(
            ServerLevelAccessor level, ResourceLocation specId, Vec3 pos,
            @Nullable BlockPos homeAnchor, MobSpawnType spawnType, boolean flagship, boolean persistent) {
        var specOpt = AbyssalShipSpecCatalog.find(specId);
        if (specOpt.isEmpty()) return null;
        AbyssalShipSpec spec = specOpt.get();
        EntityType<? extends AbstractAbyssalShipEntity> entityType = entityTypeForHull(spec.hullClass());
        if (entityType == null) return null;
        AbstractAbyssalShipEntity ship = entityType.create(level.getLevel());
        if (ship == null) return null;
        ship.moveTo(pos.x, pos.y, pos.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
        ship.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(pos)), spawnType, null);
        if (persistent) {
            ship.setPersistenceRequired();
        }
        ship.applySpec(specId, true);
        ship.setFlagship(flagship);
        if (homeAnchor != null) {
            ship.setHomeAnchor(homeAnchor);
        }
        return level.addFreshEntity(ship) ? ship : null;
    }

    // 为遗迹驻军按据点定位、世界难度与局部区域难度注入具体 Α–Ψ 型号（加权分布，允许低概率越级奇遇精锐）。
    public static void applyGarrisonModel(
            AbstractAbyssalShipEntity ship, GarrisonSite site,
            Difficulty difficulty, @Nullable DifficultyInstance localDiff,
            RandomSource random, boolean flagshipCandidate) {
        float special = localDiff == null ? 0.0F : Math.clamp(localDiff.getSpecialMultiplier(), 0.0F, 1.0F);
        ResourceLocation chosen = pickGarrisonSpec(ship.expectedHullClass(), site, difficulty, special, random, flagshipCandidate);
        if (chosen != null && AbyssalShipSpecCatalog.find(chosen).isPresent()) {
            ship.applySpec(chosen, true);
        }
        if (flagshipCandidate && (site == GarrisonSite.BASE || (site == GarrisonSite.OUTPOST && difficulty == Difficulty.HARD))) {
            ship.setFlagship(true);
        }
    }

    public static @Nullable ResourceLocation pickGarrisonSpec(
            AbyssalHullClass hull, GarrisonSite site, Difficulty difficulty,
            float specialMultiplier, RandomSource random, boolean flagshipCandidate) {
        if (hull == null || hull == AbyssalHullClass.TARGET_DUMMY) return null;
        float bonus = Math.clamp(specialMultiplier, 0.0F, 1.0F) * 0.10F;
        float roll = random.nextFloat();

        return switch (hull) {
            case DESTROYER -> switch (site) {
                case SUPPLY_STATION -> {
                    float t2Chance = difficulty == Difficulty.EASY ? 0.0F
                            : (difficulty == Difficulty.NORMAL ? 0.12F : 0.28F) + bonus;
                    yield roll < t2Chance ? DD_GAMMA_II : DD_ALPHA_I;
                }
                case OUTPOST -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.45F ? DD_GAMMA_II : DD_ALPHA_I;
                    if (difficulty == Difficulty.NORMAL) yield roll < (0.06F + bonus) ? DD_TAU_III : DD_GAMMA_II;
                    if (roll < 0.14F) yield DD_TAU_III;
                    if (roll < 0.22F) yield DD_DELTA_III;
                    yield DD_GAMMA_II;
                }
                case BASE -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.35F ? DD_TAU_III : DD_GAMMA_II;
                    if (difficulty == Difficulty.NORMAL) {
                        if (roll < 0.45F) yield DD_TAU_III;
                        if (roll < 0.65F) yield DD_DELTA_III;
                        if (roll < 0.73F) yield DD_BETA_III;
                        yield DD_GAMMA_II;
                    }
                    if (roll < 0.68F) yield DD_TAU_III;
                    if (roll < 0.83F) yield DD_DELTA_III;
                    if (roll < 0.95F) yield DD_BETA_III;
                    yield DD_GAMMA_II;
                }
            };
            case LIGHT_CRUISER -> switch (site) {
                case SUPPLY_STATION -> {
                    float t2Chance = difficulty == Difficulty.EASY ? 0.0F
                            : (difficulty == Difficulty.NORMAL ? 0.10F : 0.25F) + bonus;
                    yield roll < t2Chance ? CL_ETA_II : CL_EPSILON_I;
                }
                case OUTPOST -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.50F ? CL_ETA_II : CL_EPSILON_I;
                    if (difficulty == Difficulty.NORMAL) yield roll < (0.05F + bonus) ? CL_THETA_III : CL_ETA_II;
                    if (roll < 0.14F) yield CL_THETA_III;
                    if (roll < 0.20F) yield CL_ETA_III;
                    yield CL_ETA_II;
                }
                case BASE -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.35F ? CL_THETA_III : CL_ETA_II;
                    if (difficulty == Difficulty.NORMAL) {
                        if (roll < 0.42F) yield CL_THETA_III;
                        if (roll < 0.60F) yield CL_ETA_III;
                        if (roll < 0.70F) yield CL_ZETA_III;
                        yield CL_ETA_II;
                    }
                    if (roll < 0.48F) yield CL_THETA_III;
                    if (roll < 0.70F) yield CL_ETA_III;
                    if (roll < 0.85F) yield CL_ZETA_III;
                    yield CL_ETA_II;
                }
            };
            case HEAVY_CRUISER -> switch (site) {
                case SUPPLY_STATION -> roll < (difficulty == Difficulty.HARD ? 0.20F : 0.0F) ? CA_IOTA_II : CA_IOTA_I;
                case OUTPOST -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.50F ? CA_IOTA_II : CA_IOTA_I;
                    float t3Chance = difficulty == Difficulty.HARD ? 0.22F : 0.0F;
                    yield roll < t3Chance ? CA_KAPPA_III : CA_IOTA_II;
                }
                case BASE -> {
                    if (difficulty == Difficulty.HARD && flagshipCandidate && roll < 0.15F) yield CA_KAPPA_ELITE;
                    float t3Chance = difficulty == Difficulty.EASY ? 0.35F
                            : (difficulty == Difficulty.NORMAL ? 0.65F : 0.85F);
                    yield roll < t3Chance ? CA_KAPPA_III : CA_IOTA_II;
                }
            };
            case BATTLECRUISER -> switch (site) {
                case SUPPLY_STATION -> roll < (difficulty == Difficulty.HARD ? 0.20F : 0.0F) ? BC_MU_III : BC_LAMBDA_II;
                case OUTPOST -> roll < (difficulty == Difficulty.HARD ? 0.25F : 0.0F) ? BC_MU_III : BC_LAMBDA_II;
                case BASE -> {
                    float t3Chance = difficulty == Difficulty.EASY ? 0.40F
                            : (difficulty == Difficulty.NORMAL ? 0.75F : 0.85F);
                    yield roll < t3Chance ? BC_MU_III : BC_LAMBDA_II;
                }
            };
            case BATTLESHIP -> {
                if (site == GarrisonSite.BASE && flagshipCandidate && difficulty != Difficulty.EASY) {
                    float eliteChance = difficulty == Difficulty.HARD ? 0.60F : 0.30F;
                    if (roll < eliteChance) yield BB_XI_ELITE;
                }
                float t3Chance = difficulty == Difficulty.EASY ? 0.30F
                        : (difficulty == Difficulty.NORMAL ? 0.70F : 0.90F);
                yield roll < t3Chance ? BB_XI_III : BB_NU_II;
            }
            case LIGHT_CARRIER -> switch (site) {
                case SUPPLY_STATION -> CVL_OMICRON_I;
                case OUTPOST -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.50F ? CVL_OMICRON_I : CVL_PI_II;
                    if (difficulty == Difficulty.HARD && roll < 0.12F) yield CVL_PI_III;
                    yield CVL_PI_II;
                }
                case BASE -> {
                    if (difficulty == Difficulty.EASY) yield CVL_PI_II;
                    if (difficulty == Difficulty.NORMAL) {
                        if (roll < 0.55F) yield CVL_PI_III;
                        if (roll < 0.75F) yield CVL_OMICRON_III;
                        yield CVL_PI_II;
                    }
                    if (roll < 0.65F) yield CVL_PI_III;
                    if (roll < 0.90F) yield CVL_OMICRON_III;
                    yield CVL_PI_II;
                }
            };
            case CARRIER -> {
                if (site == GarrisonSite.BASE && flagshipCandidate && difficulty == Difficulty.HARD && roll < 0.18F) {
                    yield CV_SIGMA_ELITE;
                }
                float t3Chance = difficulty == Difficulty.EASY ? 0.25F
                        : (difficulty == Difficulty.NORMAL ? 0.65F : 0.85F);
                yield roll < t3Chance ? CV_SIGMA_III : CV_RHO_II;
            }
            case SUBMARINE -> switch (site) {
                case SUPPLY_STATION -> SS_UPSILON_I;
                case OUTPOST -> SS_PHI_II;
                case BASE -> {
                    if (difficulty == Difficulty.HARD && roll < 0.10F) yield SS_CHI_ELITE;
                    float t3Chance = difficulty == Difficulty.EASY ? 0.20F
                            : (difficulty == Difficulty.NORMAL ? 0.45F : 0.72F);
                    yield roll < t3Chance ? SS_CHI_III : SS_PHI_II;
                }
            };
            case SUPPLY_SHIP -> {
                if (site == GarrisonSite.SUPPLY_STATION) {
                    float t2Chance = difficulty == Difficulty.EASY ? 0.0F
                            : (difficulty == Difficulty.NORMAL ? 0.15F : 0.35F);
                    yield roll < t2Chance ? AO_PSI_II : AO_PSI_I;
                }
                yield AO_PSI_II;
            }
            case FORTRESS_TURRET -> (difficulty == Difficulty.EASY && roll < 0.50F)
                    ? AbyssalShipSpecCatalog.ABYSSAL_FORTRESS_TURRET_ID : TURRET_DUAL_II;
            case TARGET_DUMMY, DECISIVE_BOSS -> null;
        };
    }
}
