package com.lex0v0.piranport.domain.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.ReloadableCatalog;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯服务端深海编队模板目录（data/<ns>/piranport/abyssal_fleets/*.json），内置 14 套回退模板（旧 8 校准 + 新 6 特化/指令），停服时自动复位防串档。
public final class AbyssalFleetCatalog {
    public static final ResourceLocation SUPPLY_ESCORT_DIAMOND_ID = id("supply_escort_diamond");
    public static final ResourceLocation OUTPOST_PATROL_DOUBLE_ID = id("outpost_patrol_double");
    public static final ResourceLocation BASE_VANGUARD_ABREAST_ID = id("base_vanguard_abreast");
    public static final ResourceLocation BASE_CORE_DIAMOND_ID = id("base_core_diamond");
    public static final ResourceLocation ASSAULT_LINE_AHEAD_ID = id("assault_line_ahead");
    public static final ResourceLocation FLANK_ECHELON_RAIDERS_ID = id("flank_echelon_raiders");
    public static final ResourceLocation PATROL_VANGUARD_MINI_ID = id("patrol_vanguard_mini");
    public static final ResourceLocation PATROL_FJORD_ASW_MINI_ID = id("patrol_fjord_asw_mini");
    public static final ResourceLocation PATROL_MISSILE_PICKET_MINI_ID = id("patrol_missile_picket_mini");
    public static final ResourceLocation PATROL_AA_SCREEN_MINI_ID = id("patrol_aa_screen_mini");
    public static final ResourceLocation PATROL_WOLFPACK_MINI_ID = id("patrol_wolfpack_mini");
    public static final ResourceLocation CARRIER_STRIKE_DIAMOND_ID = id("carrier_strike_diamond");
    public static final ResourceLocation MISSILE_CRUISER_RAIDERS_ID = id("missile_cruiser_raiders");
    public static final ResourceLocation TORPEDO_NIGHT_SQUADRON_ID = id("torpedo_night_squadron");

    private static final ReloadableCatalog<ResourceLocation, AbyssalFleetTemplate> CATALOG;

    static {
        Map<ResourceLocation, AbyssalFleetTemplate> m = new LinkedHashMap<>();
        registerBuiltin(m, new AbyssalFleetTemplate(
                SUPPLY_ESCORT_DIAMOND_ID,
                AbyssalFormationType.DIAMOND,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SUPPORT, AbyssalHullClass.SUPPLY_SHIP, AbyssalGarrisonSite.SUPPLY_STATION, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.DESTROYER, AbyssalGarrisonSite.SUPPLY_STATION, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.DESTROYER, AbyssalGarrisonSite.SUPPLY_STATION, false, false, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.FLAGSHIP, AbyssalHullClass.LIGHT_CRUISER, AbyssalGarrisonSite.SUPPLY_STATION, true, false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.MAIN_LINE, AbyssalHullClass.HEAVY_CRUISER, AbyssalGarrisonSite.SUPPLY_STATION, false, false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                OUTPOST_PATROL_DOUBLE_ID,
                AbyssalFormationType.DOUBLE_LINE,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.FLAGSHIP, AbyssalHullClass.BATTLECRUISER, AbyssalGarrisonSite.OUTPOST, true, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.DESTROYER, AbyssalGarrisonSite.OUTPOST, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.DESTROYER, AbyssalGarrisonSite.OUTPOST, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.MAIN_LINE, AbyssalHullClass.LIGHT_CRUISER, AbyssalGarrisonSite.OUTPOST, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.MAIN_LINE, AbyssalHullClass.HEAVY_CRUISER, AbyssalGarrisonSite.OUTPOST, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.CARRIER, AbyssalHullClass.LIGHT_CARRIER, AbyssalGarrisonSite.OUTPOST, false, false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.LIGHT_CRUISER, AbyssalGarrisonSite.OUTPOST, false, false, AbyssalFleetMemberSpec.DIFFICULTY_HARD),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.CARRIER, AbyssalHullClass.LIGHT_CARRIER, AbyssalGarrisonSite.OUTPOST, false, false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                BASE_VANGUARD_ABREAST_ID,
                AbyssalFormationType.LINE_ABREAST,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.FLAGSHIP, AbyssalHullClass.LIGHT_CRUISER, AbyssalGarrisonSite.BASE, true, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.DESTROYER, AbyssalGarrisonSite.BASE, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.DESTROYER, AbyssalGarrisonSite.BASE, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SUB_FLANK, AbyssalHullClass.SUBMARINE, AbyssalGarrisonSite.BASE, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SUB_FLANK, AbyssalHullClass.SUBMARINE, AbyssalGarrisonSite.BASE, false, false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.SCREEN, AbyssalHullClass.LIGHT_CRUISER, AbyssalGarrisonSite.BASE, false, false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                BASE_CORE_DIAMOND_ID,
                AbyssalFormationType.DIAMOND,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.FLAGSHIP, AbyssalHullClass.BATTLESHIP, AbyssalGarrisonSite.BASE, true, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.MAIN_LINE, AbyssalHullClass.HEAVY_CRUISER, AbyssalGarrisonSite.BASE, false, true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.CARRIER, AbyssalHullClass.CARRIER, AbyssalGarrisonSite.BASE, false, false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.MAIN_LINE, AbyssalHullClass.BATTLECRUISER, AbyssalGarrisonSite.BASE, false, false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.MAIN_LINE, AbyssalHullClass.BATTLESHIP, AbyssalGarrisonSite.BASE, false, false, AbyssalFleetMemberSpec.DIFFICULTY_HARD),
                        AbyssalFleetMemberSpec.dynamic(AbyssalFormationRole.CARRIER, AbyssalHullClass.LIGHT_CARRIER, AbyssalGarrisonSite.BASE, false, false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                ASSAULT_LINE_AHEAD_ID,
                AbyssalFormationType.LINE_AHEAD,
                true,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("bb_xi_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("bb_nu_ii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("bc_mu_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("ca_kappa_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_eta_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_delta_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                FLANK_ECHELON_RAIDERS_ID,
                AbyssalFormationType.ECHELON,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("bc_lambda_ii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("cl_zeta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_tau_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("ca_iota_ii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_eta_ii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SUB_FLANK, id("ss_phi_ii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        // 深海意志世界微型巡逻编队（5 套）与 0.5.5 新增 3 套大型指令/试炼编队。
        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_VANGUARD_MINI_ID,
                AbyssalFormationType.DOUBLE_LINE,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("ca_kappa_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_tau_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_delta_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_FJORD_ASW_MINI_ID,
                AbyssalFormationType.LINE_ABREAST,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("cl_theta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_delta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SUB_FLANK, id("ss_chi_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_MISSILE_PICKET_MINI_ID,
                AbyssalFormationType.ECHELON,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("dd_beta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_theta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_beta_iv"), false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_AA_SCREEN_MINI_ID,
                AbyssalFormationType.DIAMOND,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("cvl_pi_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_eta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_tau_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_WOLFPACK_MINI_ID,
                AbyssalFormationType.LINE_ABREAST,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("ss_chi_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SUB_FLANK, id("ss_chi_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.CARRIER, id("cvl_omicron_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                CARRIER_STRIKE_DIAMOND_ID,
                AbyssalFormationType.DIAMOND,
                true,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("cv_sigma_iv"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.CARRIER, id("cvl_pi_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_eta_iv"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("ca_kappa_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_delta_iv"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_beta_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                MISSILE_CRUISER_RAIDERS_ID,
                AbyssalFormationType.LINE_AHEAD,
                true,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("ca_kappa_elite"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_beta_iv"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_beta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_eta_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_tau_iv"), false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                TORPEDO_NIGHT_SQUADRON_ID,
                AbyssalFormationType.ECHELON,
                true,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("cl_zeta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_tau_iv"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_tau_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("cl_theta_iv"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SUB_FLANK, id("ss_chi_elite"), false, AbyssalFleetMemberSpec.DIFFICULTY_HARD)
                )));

        CATALOG = ReloadableCatalog.withMapBuiltins(m, false, null, 1L);
    }

    private AbyssalFleetCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private static void registerBuiltin(Map<ResourceLocation, AbyssalFleetTemplate> map, AbyssalFleetTemplate template) {
        map.put(template.id(), template);
    }

    public static Optional<AbyssalFleetTemplate> find(@Nullable ResourceLocation id) { return CATALOG.find(id); }

    public static AbyssalFleetTemplate requireOrBuiltin(ResourceLocation id) {
        AbyssalFleetTemplate found = CATALOG.get(id);
        if (found != null) return found;
        AbyssalFleetTemplate builtin = CATALOG.builtinsMap().get(id);
        if (builtin != null) return builtin;
        throw new IllegalArgumentException("Unknown abyssal fleet template: " + id);
    }

    public static Map<ResourceLocation, AbyssalFleetTemplate> allMap() { return CATALOG.allMap(); }
    public static Map<ResourceLocation, AbyssalFleetTemplate> builtins() { return CATALOG.builtinsMap(); }
    public static long revision() { return CATALOG.revision(); }
    public static void replaceFromData(Map<ResourceLocation, AbyssalFleetTemplate> loaded) { CATALOG.mergeWithBuiltins(loaded); }
    public static void resetToBuiltins() { CATALOG.resetToBuiltins(); }
}
