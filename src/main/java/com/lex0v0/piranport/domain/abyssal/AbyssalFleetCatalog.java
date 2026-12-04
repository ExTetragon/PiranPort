package com.lex0v0.piranport.domain.abyssal;

import com.lex0v0.piranport.PiranPort;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯服务端深海编队模板目录（data/<ns>/piranport/abyssal_fleets/*.json），内置 6 套回退模板，停服时自动复位防串档。
public final class AbyssalFleetCatalog {
    public static final ResourceLocation SUPPLY_ESCORT_DIAMOND_ID = id("supply_escort_diamond");
    public static final ResourceLocation OUTPOST_PATROL_DOUBLE_ID = id("outpost_patrol_double");
    public static final ResourceLocation BASE_VANGUARD_ABREAST_ID = id("base_vanguard_abreast");
    public static final ResourceLocation BASE_CORE_DIAMOND_ID = id("base_core_diamond");
    public static final ResourceLocation ASSAULT_LINE_AHEAD_ID = id("assault_line_ahead");
    public static final ResourceLocation FLANK_ECHELON_RAIDERS_ID = id("flank_echelon_raiders");
    public static final ResourceLocation PATROL_VANGUARD_MINI_ID = id("patrol_vanguard_mini");
    public static final ResourceLocation PATROL_FJORD_ASW_MINI_ID = id("patrol_fjord_asw_mini");

    private static final Map<ResourceLocation, AbyssalFleetTemplate> BUILTINS;
    private static volatile Map<ResourceLocation, AbyssalFleetTemplate> active;
    private static final AtomicLong REVISION = new AtomicLong(1L);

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
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("bb_xi_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("bb_nu_ii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("bc_mu_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("ca_kappa_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("cl_theta_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_gamma_ii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                FLANK_ECHELON_RAIDERS_ID,
                AbyssalFormationType.ECHELON,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("bc_lambda_ii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_tau_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.VANGUARD, id("dd_alpha_i"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.MAIN_LINE, id("ca_iota_ii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("cl_eta_ii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SUB_FLANK, id("ss_phi_ii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        // 0.4.0 深海意志世界 2–3 艘微型巡逻编队（复纵先锋 / 峡湾反潜单横）。
        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_VANGUARD_MINI_ID,
                AbyssalFormationType.DOUBLE_LINE,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("ca_kappa_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_tau_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_gamma_ii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        registerBuiltin(m, new AbyssalFleetTemplate(
                PATROL_FJORD_ASW_MINI_ID,
                AbyssalFormationType.LINE_ABREAST,
                false,
                AbyssalFriendlyFireSpec.INHERIT,
                List.of(
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.FLAGSHIP, id("cl_theta_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SCREEN, id("dd_tau_iii"), true, AbyssalFleetMemberSpec.DIFFICULTY_EASY),
                        AbyssalFleetMemberSpec.fixed(AbyssalFormationRole.SUB_FLANK, id("ss_chi_iii"), false, AbyssalFleetMemberSpec.DIFFICULTY_NORMAL)
                )));

        BUILTINS = Collections.unmodifiableMap(m);
        active = BUILTINS;
    }

    private AbyssalFleetCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private static void registerBuiltin(Map<ResourceLocation, AbyssalFleetTemplate> map, AbyssalFleetTemplate template) {
        map.put(template.id(), template);
    }

    public static Optional<AbyssalFleetTemplate> find(@Nullable ResourceLocation id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(active.get(id));
    }

    public static AbyssalFleetTemplate requireOrBuiltin(ResourceLocation id) {
        AbyssalFleetTemplate found = active.get(id);
        if (found != null) return found;
        AbyssalFleetTemplate builtin = BUILTINS.get(id);
        if (builtin != null) return builtin;
        throw new IllegalArgumentException("Unknown abyssal fleet template: " + id);
    }

    public static Map<ResourceLocation, AbyssalFleetTemplate> allMap() {
        return active;
    }

    public static Map<ResourceLocation, AbyssalFleetTemplate> builtins() {
        return BUILTINS;
    }

    public static long revision() {
        return REVISION.get();
    }

    public static void replaceFromData(Map<ResourceLocation, AbyssalFleetTemplate> loaded) {
        Map<ResourceLocation, AbyssalFleetTemplate> merged = new LinkedHashMap<>(BUILTINS);
        if (loaded != null) {
            merged.putAll(loaded);
        }
        active = Collections.unmodifiableMap(merged);
        REVISION.incrementAndGet();
    }

    public static void resetToBuiltins() {
        active = BUILTINS;
        REVISION.incrementAndGet();
    }
}
