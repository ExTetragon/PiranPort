package com.lex0v0.piranport.domain.campaign;

import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;

import static com.lex0v0.piranport.domain.abyssal.AbyssalFormationType.*;
import static com.lex0v0.piranport.domain.campaign.CampaignDimensionScope.*;
import static com.lex0v0.piranport.domain.campaign.CampaignOminousAffix.*;

// 战役目录按 ID 排序，重载时一次发布不可变快照。
public final class SeaCampaignCatalog {
    private static final Map<ResourceLocation, SeaCampaignDefinition> BUILTINS = createBuiltins();
    private static volatile Snapshot active = new Snapshot(BUILTINS, 1L);

    private record Snapshot(Map<ResourceLocation, SeaCampaignDefinition> definitions, long revision) {}

    private SeaCampaignCatalog() {}

    public static Optional<SeaCampaignDefinition> byId(ResourceLocation id) {
        return Optional.ofNullable(id == null ? null : active.definitions().get(id));
    }

    public static List<SeaCampaignDefinition> all() {
        return List.copyOf(active.definitions().values());
    }

    public static List<SeaCampaignDefinition> forScope(CampaignDimensionScope scope) {
        return active.definitions().values().stream()
                .filter(definition -> definition.dimensionScope() == scope)
                .toList();
    }

    public static Optional<SeaCampaignDefinition> pickDeterministic(CampaignDimensionScope scope, long seed) {
        List<SeaCampaignDefinition> candidates = forScope(scope);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(candidates.get(new SplittableRandom(seed).nextInt(candidates.size())));
    }

    public static synchronized void replaceAll(Map<ResourceLocation, SeaCampaignDefinition> definitions) {
        active = new Snapshot(Collections.unmodifiableMap(new TreeMap<>(definitions)), active.revision() + 1);
    }

    public static synchronized void resetToBuiltins() {
        active = new Snapshot(BUILTINS, active.revision() + 1);
    }

    public static long revision() {
        return active.revision();
    }

    private static Map<ResourceLocation, SeaCampaignDefinition> createBuiltins() {
        List<SeaCampaignDefinition> definitions = List.of(
                campaign("overworld_destroyer_raid", OVERWORLD, 0x4CC9FF, NIGHT_TORPEDO,
                        wave(1, ECHELON, false,
                                List.of("dd_gamma_ii", "dd_gamma_ii", "cl_eta_ii"),
                                List.of("dd_tau_iii", "dd_tau_iii", "dd_gamma_ii", "cl_theta_iii")),
                        wave(2, LINE_AHEAD, false,
                                List.of("dd_tau_iii", "cl_theta_iii", "dd_gamma_ii"),
                                List.of("dd_tau_iv", "dd_tau_iii", "dd_tau_iii", "cl_theta_iii"))),
                campaign("overworld_battleship_duel", OVERWORLD, 0xFF7847, BIG_GUNS,
                        wave(1, LINE_AHEAD, true,
                                List.of("bc_lambda_ii", "ca_iota_ii"),
                                List.of("bc_mu_iii", "ca_kappa_iii")),
                        wave(2, DOUBLE_LINE, true,
                                List.of("bb_xi_iii", "bc_lambda_ii", "ca_kappa_iii"),
                                List.of("bb_xi_iv", "bc_mu_iii", "ca_kappa_iii"))),
                campaign("overworld_carrier_air", OVERWORLD, 0x3BE8B0, AIR_PRESSURE,
                        wave(1, DIAMOND, false,
                                List.of("cvl_pi_ii", "cl_eta_ii"),
                                List.of("cv_rho_ii", "cvl_pi_ii", "cl_theta_iii")),
                        wave(2, DIAMOND, false,
                                List.of("cv_rho_ii", "cvl_pi_ii", "dd_tau_iii"),
                                List.of("cv_sigma_iii", "cvl_pi_ii", "cvl_pi_ii", "cl_theta_iii"))),
                campaign("overworld_asw_hunt", OVERWORLD, 0xB57BFF, SILENT_WOLFPACK,
                        wave(1, LINE_ABREAST, false,
                                List.of("ss_phi_ii", "dd_gamma_ii", "cl_eta_ii"),
                                List.of("ss_chi_iii", "ss_chi_iii", "dd_tau_iii")),
                        wave(2, LINE_ABREAST, false,
                                List.of("ss_chi_iii", "ss_phi_ii", "dd_tau_iii"),
                                List.of("ss_chi_iv", "ss_chi_iii", "ss_chi_iii", "cl_theta_iii"))),
                campaign("abyssal_destroyer_raid", ABYSSAL_WILL, 0x4CC9FF, NIGHT_TORPEDO,
                        wave(1, ECHELON, true,
                                List.of("dd_tau_iv", "dd_tau_iii", "cl_theta_iii"),
                                List.of("dd_tau_iv", "dd_tau_iv", "cl_theta_iv")),
                        wave(2, LINE_AHEAD, true,
                                List.of("cl_theta_iv", "dd_tau_iv", "dd_tau_iii"),
                                List.of("cl_theta_iv", "dd_tau_iv", "dd_tau_iv")),
                        wave(3, ECHELON, true,
                                List.of("dd_tau_iv", "cl_theta_iv", "dd_tau_iii", "cl_theta_iii"),
                                List.of("dd_tau_iv", "cl_theta_iv", "dd_tau_iv", "dd_tau_iv"))),
                campaign("abyssal_battleship_duel", ABYSSAL_WILL, 0xFF7847, BIG_GUNS,
                        wave(1, LINE_AHEAD, true,
                                List.of("ca_kappa_iv", "bc_mu_iii"),
                                List.of("ca_kappa_iv", "bc_mu_iv")),
                        wave(2, DOUBLE_LINE, true,
                                List.of("bc_mu_iv", "ca_kappa_iii"),
                                List.of("bc_mu_iv", "ca_kappa_iv")),
                        wave(3, DOUBLE_LINE, true,
                                List.of("bb_xi_iv", "bc_mu_iv", "ca_kappa_iii"),
                                List.of("bb_xi_iv", "bc_mu_iv", "ca_kappa_iv"))),
                campaign("abyssal_carrier_air", ABYSSAL_WILL, 0x3BE8B0, AIR_PRESSURE,
                        wave(1, DIAMOND, false,
                                List.of("cvl_pi_iv", "dd_tau_iii"),
                                List.of("cvl_pi_iv", "dd_tau_iv")),
                        wave(2, DIAMOND, false,
                                List.of("cv_sigma_iv", "cl_theta_iv"),
                                List.of("cv_sigma_iv", "cvl_pi_iv", "cl_theta_iv")),
                        wave(3, DIAMOND, false,
                                List.of("cv_sigma_iv", "cvl_pi_iv", "cl_theta_iv", "dd_tau_iv"),
                                List.of("cv_sigma_iv", "cv_sigma_iv", "cl_theta_iv", "dd_tau_iv"))),
                campaign("abyssal_asw_hunt", ABYSSAL_WILL, 0xB57BFF, SILENT_WOLFPACK,
                        wave(1, LINE_ABREAST, false,
                                List.of("ss_chi_iv", "dd_tau_iv"),
                                List.of("ss_chi_iv", "ss_chi_iv", "dd_tau_iv")),
                        wave(2, LINE_ABREAST, false,
                                List.of("ss_chi_iv", "ss_chi_iii", "cl_theta_iv"),
                                List.of("ss_chi_iv", "ss_chi_iv", "cl_theta_iv")),
                        wave(3, LINE_ABREAST, false,
                                List.of("ss_chi_iv", "ss_chi_iii", "dd_tau_iv", "cl_theta_iv"),
                                List.of("ss_chi_iv", "ss_chi_iv", "ss_chi_iv", "cl_theta_iv"))),
                campaign("abyssal_combined_assault", ABYSSAL_WILL, 0xFF3D6E, ABYSSAL_OFFENSIVE,
                        wave(1, ECHELON, true,
                                List.of("dd_tau_iv", "dd_tau_iii", "cl_theta_iii"),
                                List.of("dd_tau_iv", "dd_tau_iv", "cl_theta_iv")),
                        wave(2, LINE_ABREAST, true,
                                List.of("ca_kappa_iv", "ss_chi_iv", "cl_theta_iii"),
                                List.of("ca_kappa_iv", "ss_chi_iv", "cl_theta_iv")),
                        wave(3, DIAMOND, true,
                                List.of("bb_xi_iv", "cv_sigma_iv", "ca_kappa_iv", "cl_theta_iii"),
                                List.of("bb_xi_iv", "cv_sigma_iv", "ca_kappa_iv", "cl_theta_iv"))));
        Map<ResourceLocation, SeaCampaignDefinition> byId = new TreeMap<>();
        for (SeaCampaignDefinition definition : definitions) {
            byId.put(definition.id(), definition);
        }
        return Collections.unmodifiableMap(byId);
    }

    private static SeaCampaignDefinition campaign(String path, CampaignDimensionScope scope, int color,
                                                  CampaignOminousAffix affix, CampaignWaveSpec... waves) {
        boolean abyssal = scope == ABYSSAL_WILL;
        return new SeaCampaignDefinition(id(path), "campaign.piranport." + path, scope, color, affix,
                abyssal ? 6 : 3, abyssal ? 8 : 4, abyssal ? 4 : 2, 2.0, List.of(waves));
    }

    private static CampaignWaveSpec wave(int index, AbyssalFormationType formation, boolean allowFlagshipHandover,
                                         List<String> normal, List<String> ominous) {
        return new CampaignWaveSpec(index, formation, allowFlagshipHandover,
                normal.stream().map(SeaCampaignCatalog::id).toList(),
                ominous.stream().map(SeaCampaignCatalog::id).toList(), 32, 56);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }
}
