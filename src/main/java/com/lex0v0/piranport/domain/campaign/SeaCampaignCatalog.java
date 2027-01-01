package com.lex0v0.piranport.domain.campaign;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import net.minecraft.resources.ResourceLocation;

import static com.lex0v0.piranport.domain.abyssal.AbyssalFormationType.*;
import static com.lex0v0.piranport.domain.campaign.CampaignDimensionScope.*;
import static com.lex0v0.piranport.domain.campaign.CampaignObjectiveMode.*;
import static com.lex0v0.piranport.domain.campaign.CampaignOminousAffix.*;

// 战役目录按 ID 排序，重载时一次发布不可变快照（12 站 31 波，与 sea_campaigns/*.json 严格零漂移）。
public final class SeaCampaignCatalog {
    public static final CampaignObjectiveParams OVERWORLD_CONVOY_PARAMS =
            new CampaignObjectiveParams(2.2, 2400, 900, 6);
    public static final CampaignObjectiveParams ABYSSAL_CONVOY_PARAMS =
            new CampaignObjectiveParams(3.0, 2400, 900, 6);

    private static final ReloadableCatalog<ResourceLocation, SeaCampaignDefinition> CATALOG =
            ReloadableCatalog.withMapBuiltins(createBuiltins(), false, Comparator.naturalOrder(), 1L);

    private SeaCampaignCatalog() {}

    public static Optional<SeaCampaignDefinition> byId(ResourceLocation id) { return CATALOG.find(id); }
    public static List<SeaCampaignDefinition> all() { return CATALOG.all(); }
    public static List<SeaCampaignDefinition> builtins() { return CATALOG.builtins(); }

    public static List<SeaCampaignDefinition> forScope(CampaignDimensionScope scope) {
        return CATALOG.all().stream().filter(definition -> definition.dimensionScope() == scope).toList();
    }

    public static Optional<SeaCampaignDefinition> pickDeterministic(CampaignDimensionScope scope, long seed) {
        List<SeaCampaignDefinition> candidates = forScope(scope);
        return candidates.isEmpty() ? Optional.empty()
                : Optional.of(candidates.get(new SplittableRandom(seed).nextInt(candidates.size())));
    }

    public static void replaceAll(Map<ResourceLocation, SeaCampaignDefinition> definitions) { CATALOG.replaceAllMap(definitions); }
    public static void resetToBuiltins() { CATALOG.resetToBuiltins(); }
    private static Map<ResourceLocation, SeaCampaignDefinition> createBuiltins() {
        List<SeaCampaignDefinition> definitions = List.of(
                campaign("overworld_destroyer_raid", OVERWORLD, 0x4CC9FF, NIGHT_TORPEDO,
                        3, 4, 2, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, ECHELON, false, 32, 52,
                                List.of("cl_epsilon_i", "dd_gamma_ii", "dd_alpha_i"),
                                List.of("cl_theta_iii", "dd_tau_iii", "dd_gamma_ii", "dd_alpha_i")),
                        wave(2, LINE_AHEAD, true, 34, 54,
                                List.of("cl_theta_iii", "dd_tau_iii", "dd_gamma_ii"),
                                List.of("cl_zeta_iii", "dd_tau_iii", "dd_tau_iii", "dd_gamma_ii"))),
                campaign("overworld_battleship_duel", OVERWORLD, 0xFF7847, BIG_GUNS,
                        3, 4, 2, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, DOUBLE_LINE, true, 32, 54,
                                List.of("bc_lambda_ii", "ca_iota_ii", "dd_gamma_ii"),
                                List.of("bc_mu_iii", "ca_kappa_iii", "cl_theta_iii")),
                        wave(2, LINE_AHEAD, true, 34, 56,
                                List.of("bb_nu_ii", "ca_kappa_iii", "cl_eta_ii"),
                                List.of("bb_xi_iii", "bc_mu_iii", "ca_kappa_iii"))),
                campaign("overworld_carrier_air", OVERWORLD, 0x3BE8B0, AIR_PRESSURE,
                        3, 4, 2, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, DIAMOND, false, 32, 54,
                                List.of("cvl_pi_ii", "cl_eta_ii", "dd_gamma_ii"),
                                List.of("cvl_pi_iii", "cl_eta_ii", "dd_tau_iii")),
                        wave(2, DIAMOND, false, 34, 56,
                                List.of("cv_rho_ii", "cvl_pi_ii", "cl_eta_ii"),
                                List.of("cv_sigma_iii", "cvl_pi_iii", "cl_eta_iii"))),
                campaign("overworld_asw_hunt", OVERWORLD, 0xB57BFF, SILENT_WOLFPACK,
                        3, 4, 2, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, LINE_ABREAST, false, 32, 52,
                                List.of("dd_gamma_ii", "ss_phi_ii", "ss_upsilon_i"),
                                List.of("dd_delta_iii", "ss_chi_iii", "ss_phi_ii", "dd_gamma_ii")),
                        wave(2, LINE_ABREAST, false, 34, 54,
                                List.of("dd_delta_iii", "ss_chi_iii", "ss_phi_ii"),
                                List.of("cvl_omicron_iii", "ss_chi_iii", "ss_chi_iii", "dd_delta_iii"))),
                campaign("overworld_convoy_intercept", OVERWORLD, 0xFFA93B, SUPPLY_INTERDICTION,
                        4, 5, 2, CONVOY_INTERCEPT, OVERWORLD_CONVOY_PARAMS,
                        wave(1, DIAMOND, false, 32, 52,
                                List.of("ao_psi_i", "dd_gamma_ii", "dd_alpha_i"),
                                List.of("ao_psi_ii", "cl_eta_ii", "dd_gamma_ii", "dd_gamma_ii")),
                        wave(2, DIAMOND, false, 34, 54,
                                List.of("ao_psi_ii", "ao_psi_i", "cl_eta_ii", "dd_gamma_ii"),
                                List.of("ao_psi_ii", "ao_psi_ii", "cl_eta_iii", "dd_delta_iii"))),
                campaign("abyssal_destroyer_raid", ABYSSAL_WILL, 0x4CC9FF, NIGHT_TORPEDO,
                        6, 8, 4, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, ECHELON, true, 32, 54,
                                List.of("cl_theta_iii", "dd_tau_iii", "dd_tau_iii"),
                                List.of("cl_zeta_iii", "dd_tau_iv", "dd_tau_iii")),
                        wave(2, ECHELON, true, 34, 56,
                                List.of("cl_zeta_iii", "dd_tau_iv", "dd_beta_iii"),
                                List.of("cl_zeta_iii", "dd_tau_iv", "dd_tau_iv", "dd_beta_iii")),
                        wave(3, LINE_AHEAD, true, 36, 58,
                                List.of("cl_theta_iv", "dd_tau_iv", "dd_tau_iii", "dd_beta_iii"),
                                List.of("cl_zeta_iii", "cl_theta_iv", "dd_tau_iv", "dd_beta_iv"))),
                campaign("abyssal_battleship_duel", ABYSSAL_WILL, 0xFF7847, BIG_GUNS,
                        6, 8, 4, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, DOUBLE_LINE, true, 32, 54,
                                List.of("bc_mu_iii", "ca_kappa_iii", "cl_theta_iii"),
                                List.of("bc_mu_iv", "ca_kappa_iv", "cl_eta_iii")),
                        wave(2, DOUBLE_LINE, true, 34, 56,
                                List.of("bb_xi_iii", "bc_mu_iv", "ca_kappa_iii"),
                                List.of("bb_xi_iv", "bc_mu_iv", "ca_kappa_iv")),
                        wave(3, LINE_AHEAD, true, 36, 58,
                                List.of("bb_xi_iv", "bc_mu_iv", "ca_kappa_iv"),
                                List.of("bb_xi_elite", "ca_kappa_elite", "bc_mu_iv"))),
                campaign("abyssal_carrier_air", ABYSSAL_WILL, 0x3BE8B0, AIR_PRESSURE,
                        6, 8, 4, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, DIAMOND, false, 32, 54,
                                List.of("cvl_pi_iii", "cl_eta_iii", "dd_tau_iii"),
                                List.of("cvl_pi_iv", "cl_eta_iii", "dd_tau_iv")),
                        wave(2, DIAMOND, false, 34, 56,
                                List.of("cv_sigma_iii", "cvl_pi_iii", "cl_eta_iii"),
                                List.of("cv_sigma_iv", "cvl_pi_iv", "cl_eta_iv")),
                        wave(3, DIAMOND, false, 36, 58,
                                List.of("cv_sigma_iv", "cvl_pi_iv", "cl_eta_iii", "dd_tau_iv"),
                                List.of("cv_sigma_elite", "cvl_pi_iv", "cl_eta_iv", "dd_delta_iv"))),
                campaign("abyssal_asw_hunt", ABYSSAL_WILL, 0xB57BFF, SILENT_WOLFPACK,
                        6, 8, 4, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, LINE_ABREAST, false, 32, 54,
                                List.of("dd_delta_iii", "ss_chi_iii", "ss_chi_iii"),
                                List.of("dd_delta_iv", "ss_chi_iv", "ss_chi_iii")),
                        wave(2, LINE_ABREAST, false, 34, 56,
                                List.of("cvl_omicron_iii", "ss_chi_iv", "ss_chi_iii"),
                                List.of("cvl_omicron_iii", "ss_chi_iv", "ss_chi_iv", "dd_delta_iv")),
                        wave(3, LINE_ABREAST, false, 36, 58,
                                List.of("cl_theta_iv", "ss_chi_iv", "ss_chi_iv", "dd_delta_iii"),
                                List.of("ss_chi_elite", "ss_chi_iv", "cl_theta_iv", "dd_delta_iv"))),
                campaign("abyssal_combined_assault", ABYSSAL_WILL, 0xFF3D6E, ABYSSAL_OFFENSIVE,
                        7, 8, 4, ANNIHILATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, ECHELON, true, 32, 54,
                                List.of("cl_zeta_iii", "dd_beta_iii", "dd_delta_iii"),
                                List.of("cl_zeta_iii", "dd_beta_iv", "dd_delta_iv", "ss_chi_iv")),
                        wave(2, DOUBLE_LINE, true, 34, 56,
                                List.of("ca_kappa_iv", "cvl_pi_iv", "cl_eta_iii", "ss_chi_iii"),
                                List.of("ca_kappa_elite", "cvl_pi_iv", "cl_eta_iv", "ss_chi_iv")),
                        wave(3, DIAMOND, true, 36, 58,
                                List.of("bb_xi_iv", "cv_sigma_iv", "cl_eta_iv", "dd_beta_iv"),
                                List.of("bb_xi_elite", "cv_sigma_iv", "cl_eta_iv", "dd_beta_iv"))),
                campaign("abyssal_convoy_intercept", ABYSSAL_WILL, 0xFFA93B, SUPPLY_INTERDICTION,
                        7, 9, 4, CONVOY_INTERCEPT, ABYSSAL_CONVOY_PARAMS,
                        wave(1, DIAMOND, false, 32, 54,
                                List.of("ao_psi_ii", "cl_eta_iii", "dd_delta_iii"),
                                List.of("ao_psi_ii", "cl_eta_iv", "dd_delta_iv", "dd_beta_iii")),
                        wave(2, DIAMOND, false, 34, 56,
                                List.of("ao_psi_ii", "ao_psi_ii", "cl_theta_iii", "dd_beta_iii"),
                                List.of("ao_psi_ii", "ao_psi_ii", "cl_eta_iv", "dd_beta_iv")),
                        wave(3, DIAMOND, false, 36, 58,
                                List.of("ao_psi_ii", "ao_psi_ii", "ca_kappa_iv", "dd_delta_iv"),
                                List.of("ao_psi_ii", "ao_psi_ii", "ca_kappa_elite", "cl_eta_iv"))),
                campaign("abyssal_flagship_strike", ABYSSAL_WILL, 0xD938FF, MISSILE_SCREEN,
                        7, 9, 4, FLAGSHIP_DECAPITATION, CampaignObjectiveParams.DEFAULT,
                        wave(1, LINE_AHEAD, false, 32, 54,
                                List.of("ca_kappa_elite", "dd_beta_iii", "cl_eta_iii"),
                                List.of("ca_kappa_elite", "dd_beta_iv", "cl_eta_iv", "dd_tau_iv")),
                        wave(2, DIAMOND, false, 34, 56,
                                List.of("cv_sigma_elite", "cl_eta_iii", "dd_delta_iii"),
                                List.of("cv_sigma_elite", "cl_eta_iv", "ss_chi_elite", "dd_beta_iii")),
                        wave(3, DOUBLE_LINE, false, 36, 58,
                                List.of("bb_xi_elite", "dd_beta_iv", "cl_eta_iv"),
                                List.of("bb_xi_elite", "dd_beta_iv", "cl_eta_iv", "dd_delta_iv"))));
        return ReloadableCatalog.indexBy(definitions, SeaCampaignDefinition::id);
    }

    private static SeaCampaignDefinition campaign(
            String path, CampaignDimensionScope scope, int color, CampaignOminousAffix affix,
            int minTickets, int maxTickets, int firstClearBonus,
            CampaignObjectiveMode mode, CampaignObjectiveParams params, CampaignWaveSpec... waves) {
        return new SeaCampaignDefinition(id(path), "campaign.piranport." + path, scope, color, affix,
                minTickets, maxTickets, firstClearBonus, 2.0, List.of(waves), mode, params);
    }

    private static CampaignWaveSpec wave(int index, AbyssalFormationType formation, boolean allowFlagshipHandover,
                                         int minRadius, int maxRadius, List<String> normal, List<String> ominous) {
        return new CampaignWaveSpec(index, formation, allowFlagshipHandover,
                normal.stream().map(SeaCampaignCatalog::id).toList(),
                ominous.stream().map(SeaCampaignCatalog::id).toList(), minRadius, maxRadius);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }
}
