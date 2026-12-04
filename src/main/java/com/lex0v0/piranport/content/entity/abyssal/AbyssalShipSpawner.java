package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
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

    private static final ResourceLocation DD_ALPHA_I = id("dd_alpha_i");
    private static final ResourceLocation DD_GAMMA_II = id("dd_gamma_ii");
    private static final ResourceLocation DD_TAU_III = id("dd_tau_iii");
    private static final ResourceLocation CL_EPSILON_I = id("cl_epsilon_i");
    private static final ResourceLocation CL_ETA_II = id("cl_eta_ii");
    private static final ResourceLocation CL_THETA_III = id("cl_theta_iii");
    private static final ResourceLocation CA_IOTA_I = id("ca_iota_i");
    private static final ResourceLocation CA_IOTA_II = id("ca_iota_ii");
    private static final ResourceLocation CA_KAPPA_III = id("ca_kappa_iii");
    private static final ResourceLocation BC_LAMBDA_II = id("bc_lambda_ii");
    private static final ResourceLocation BC_MU_III = id("bc_mu_iii");
    private static final ResourceLocation BB_NU_II = id("bb_nu_ii");
    private static final ResourceLocation BB_XI_III = id("bb_xi_iii");
    private static final ResourceLocation BB_XI_ELITE = id("bb_xi_elite");
    private static final ResourceLocation CVL_OMICRON_I = id("cvl_omicron_i");
    private static final ResourceLocation CVL_PI_II = id("cvl_pi_ii");
    private static final ResourceLocation CV_RHO_II = id("cv_rho_ii");
    private static final ResourceLocation CV_SIGMA_III = id("cv_sigma_iii");
    private static final ResourceLocation SS_UPSILON_I = id("ss_upsilon_i");
    private static final ResourceLocation SS_PHI_II = id("ss_phi_ii");
    private static final ResourceLocation SS_CHI_III = id("ss_chi_iii");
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
            case TARGET_DUMMY -> null;
        };
    }

    public static @Nullable AbstractAbyssalShipEntity spawnBySpec(
            ServerLevelAccessor level, ResourceLocation specId, Vec3 pos,
            @Nullable BlockPos homeAnchor, MobSpawnType spawnType, boolean flagship) {
        var specOpt = AbyssalShipSpecCatalog.find(specId);
        if (specOpt.isEmpty()) return null;
        AbyssalShipSpec spec = specOpt.get();
        EntityType<? extends AbstractAbyssalShipEntity> entityType = entityTypeForHull(spec.hullClass());
        if (entityType == null) return null;
        AbstractAbyssalShipEntity ship = entityType.create(level.getLevel());
        if (ship == null) return null;
        ship.moveTo(pos.x, pos.y, pos.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
        ship.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(pos)), spawnType, null);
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
        float bonus = Math.clamp(specialMultiplier, 0.0F, 1.0F) * 0.15F;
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
                    float t3Chance = (difficulty == Difficulty.HARD ? 0.22F : 0.06F) + bonus;
                    yield roll < t3Chance ? DD_TAU_III : DD_GAMMA_II;
                }
                case BASE -> {
                    float t3Chance = difficulty == Difficulty.EASY ? 0.35F
                            : (difficulty == Difficulty.NORMAL ? 0.65F : 0.85F) + bonus;
                    yield roll < t3Chance ? DD_TAU_III : DD_GAMMA_II;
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
                    float t3Chance = (difficulty == Difficulty.HARD ? 0.20F : 0.05F) + bonus;
                    yield roll < t3Chance ? CL_THETA_III : CL_ETA_II;
                }
                case BASE -> {
                    float t3Chance = difficulty == Difficulty.EASY ? 0.30F
                            : (difficulty == Difficulty.NORMAL ? 0.60F : 0.85F) + bonus;
                    yield roll < t3Chance ? CL_THETA_III : CL_ETA_II;
                }
            };
            case HEAVY_CRUISER -> switch (site) {
                case SUPPLY_STATION -> roll < (difficulty == Difficulty.HARD ? 0.20F + bonus : 0.0F) ? CA_IOTA_II : CA_IOTA_I;
                case OUTPOST -> {
                    if (difficulty == Difficulty.EASY) yield roll < 0.50F ? CA_IOTA_II : CA_IOTA_I;
                    float t3Chance = (difficulty == Difficulty.HARD ? 0.22F : 0.06F) + bonus;
                    yield roll < t3Chance ? CA_KAPPA_III : CA_IOTA_II;
                }
                case BASE -> {
                    float t3Chance = difficulty == Difficulty.EASY ? 0.35F
                            : (difficulty == Difficulty.NORMAL ? 0.65F : 0.85F) + bonus;
                    yield roll < t3Chance ? CA_KAPPA_III : CA_IOTA_II;
                }
            };
            case BATTLECRUISER -> switch (site) {
                case SUPPLY_STATION, OUTPOST -> {
                    float t3Chance = difficulty == Difficulty.HARD ? (0.25F + bonus) : 0.05F;
                    yield roll < t3Chance ? BC_MU_III : BC_LAMBDA_II;
                }
                case BASE -> {
                    float t3Chance = difficulty == Difficulty.EASY ? 0.40F : 0.78F + bonus;
                    yield roll < t3Chance ? BC_MU_III : BC_LAMBDA_II;
                }
            };
            case BATTLESHIP -> {
                if (site == GarrisonSite.BASE && flagshipCandidate && difficulty != Difficulty.EASY) {
                    float eliteChance = difficulty == Difficulty.HARD ? 0.70F + bonus : 0.35F + bonus;
                    if (roll < eliteChance) yield BB_XI_ELITE;
                }
                float t3Chance = difficulty == Difficulty.EASY ? 0.30F
                        : (difficulty == Difficulty.NORMAL ? 0.70F : 0.90F);
                yield roll < t3Chance ? BB_XI_III : BB_NU_II;
            }
            case LIGHT_CARRIER -> switch (site) {
                case SUPPLY_STATION -> CVL_OMICRON_I;
                case OUTPOST -> (difficulty == Difficulty.EASY && roll < 0.50F) ? CVL_OMICRON_I : CVL_PI_II;
                case BASE -> CVL_PI_II;
            };
            case CARRIER -> {
                float t3Chance = difficulty == Difficulty.EASY ? 0.25F
                        : (difficulty == Difficulty.NORMAL ? 0.65F : 0.85F) + bonus;
                yield roll < t3Chance ? CV_SIGMA_III : CV_RHO_II;
            }
            case SUBMARINE -> {
                if (difficulty == Difficulty.EASY) yield roll < 0.45F ? SS_PHI_II : SS_UPSILON_I;
                float t3Chance = (difficulty == Difficulty.HARD ? 0.72F : 0.40F) + bonus;
                yield roll < t3Chance ? SS_CHI_III : SS_PHI_II;
            }
            case SUPPLY_SHIP -> {
                float t2Chance = difficulty == Difficulty.EASY ? 0.0F
                        : (difficulty == Difficulty.NORMAL ? 0.15F : 0.35F) + bonus;
                yield roll < t2Chance ? AO_PSI_II : AO_PSI_I;
            }
            case FORTRESS_TURRET -> (difficulty == Difficulty.EASY && roll < 0.50F)
                    ? AbyssalShipSpecCatalog.ABYSSAL_FORTRESS_TURRET_ID : TURRET_DUAL_II;
            case TARGET_DUMMY -> null;
        };
    }
}
