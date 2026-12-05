package com.lex0v0.piranport.domain.abyssal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域深海敌舰与演习标靶规格动态只读门面：运行期由 data/<ns>/piranport/abyssal_ships/*.json 原子替换；客户端轻量视觉视图独立存放，避免单机集成服互相冲刷。
public final class AbyssalShipSpecCatalog {
    public static final ResourceLocation TARGET_DUMMY_ID = id("naval_target_dummy");
    public static final ResourceLocation ABYSSAL_CRUISER_ID = id("abyssal_cruiser");
    public static final ResourceLocation ABYSSAL_LIGHT_CARRIER_ID = id("abyssal_light_carrier");
    public static final ResourceLocation ABYSSAL_SUPPLY_SHIP_ID = id("abyssal_supply_ship");
    public static final ResourceLocation ABYSSAL_DESTROYER_ID = id("abyssal_destroyer");
    public static final ResourceLocation ABYSSAL_LIGHT_CRUISER_ID = id("abyssal_light_cruiser");
    public static final ResourceLocation ABYSSAL_BATTLECRUISER_ID = id("abyssal_battlecruiser");
    public static final ResourceLocation ABYSSAL_SUBMARINE_ID = id("abyssal_submarine");
    public static final ResourceLocation ABYSSAL_BATTLESHIP_ID = id("abyssal_battleship");
    public static final ResourceLocation ABYSSAL_CARRIER_ID = id("abyssal_carrier");
    public static final ResourceLocation ABYSSAL_FORTRESS_TURRET_ID = id("abyssal_fortress_turret");
    public static final ResourceLocation BOSS_PACHINA_ID = id("boss_pachina");
    public static final ResourceLocation DECISIVE_NODE_SUB_A_ID = id("decisive_node_sub_a");
    public static final ResourceLocation DECISIVE_NODE_SUB_B_ID = id("decisive_node_sub_b");
    public static final ResourceLocation DECISIVE_NODE_SUB_C_ID = id("decisive_node_sub_c");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    public static final Map<ResourceLocation, AbyssalShipSpec> BUILTINS = Map.ofEntries(
            Map.entry(TARGET_DUMMY_ID, AbyssalShipSpec.TARGET_DUMMY),
            Map.entry(ABYSSAL_CRUISER_ID, AbyssalShipSpec.ABYSSAL_CRUISER),
            Map.entry(ABYSSAL_LIGHT_CARRIER_ID, AbyssalShipSpec.ABYSSAL_LIGHT_CARRIER),
            Map.entry(ABYSSAL_SUPPLY_SHIP_ID, AbyssalShipSpec.ABYSSAL_SUPPLY_SHIP),
            Map.entry(ABYSSAL_DESTROYER_ID, AbyssalShipSpec.ABYSSAL_DESTROYER),
            Map.entry(ABYSSAL_LIGHT_CRUISER_ID, AbyssalShipSpec.ABYSSAL_LIGHT_CRUISER),
            Map.entry(ABYSSAL_BATTLECRUISER_ID, AbyssalShipSpec.ABYSSAL_BATTLECRUISER),
            Map.entry(ABYSSAL_SUBMARINE_ID, AbyssalShipSpec.ABYSSAL_SUBMARINE),
            Map.entry(ABYSSAL_BATTLESHIP_ID, AbyssalShipSpec.ABYSSAL_BATTLESHIP),
            Map.entry(ABYSSAL_CARRIER_ID, AbyssalShipSpec.ABYSSAL_CARRIER),
            Map.entry(ABYSSAL_FORTRESS_TURRET_ID, AbyssalShipSpec.ABYSSAL_FORTRESS_TURRET)
    );

    private record Snapshot(
            List<AbyssalShipSpec> list,
            Map<ResourceLocation, AbyssalShipSpec> byId,
            Map<ResourceLocation, AbyssalShipClientVisualSpec> visualsById,
            Map<AbyssalHullClass, List<ResourceLocation>> idsByHullClass) {

        static Snapshot of(Map<ResourceLocation, AbyssalShipSpec> entries) {
            LinkedHashMap<ResourceLocation, AbyssalShipSpec> map = new LinkedHashMap<>();
            LinkedHashMap<ResourceLocation, AbyssalShipClientVisualSpec> visuals = new LinkedHashMap<>();
            EnumMap<AbyssalHullClass, List<ResourceLocation>> byHull = new EnumMap<>(AbyssalHullClass.class);
            if (entries != null) {
                for (var e : entries.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        map.put(e.getKey(), e.getValue());
                        visuals.put(e.getKey(), e.getValue().toClientVisual());
                        byHull.computeIfAbsent(e.getValue().hullClass(), k -> new ArrayList<>()).add(e.getKey());
                    }
                }
            }
            EnumMap<AbyssalHullClass, List<ResourceLocation>> frozenHull = new EnumMap<>(AbyssalHullClass.class);
            for (var e : byHull.entrySet()) {
                frozenHull.put(e.getKey(), List.copyOf(e.getValue()));
            }
            return new Snapshot(List.copyOf(map.values()), Map.copyOf(map), Map.copyOf(visuals), Map.copyOf(frozenHull));
        }
    }

    private static final Snapshot BUILTIN_SNAPSHOT = Snapshot.of(BUILTINS);
    private static volatile Snapshot active = BUILTIN_SNAPSHOT;
    private static volatile Map<ResourceLocation, AbyssalShipClientVisualSpec> syncedClientVisuals = BUILTIN_SNAPSHOT.visualsById();
    private static final AtomicLong REVISION = new AtomicLong(0L);
    private static final AtomicLong CLIENT_VISUAL_REVISION = new AtomicLong(0L);

    private AbyssalShipSpecCatalog() {}

    public static long revision() {
        return REVISION.get();
    }

    public static long clientVisualRevision() {
        return CLIENT_VISUAL_REVISION.get();
    }

    public static Map<ResourceLocation, AbyssalShipSpec> allMap() {
        return active.byId();
    }

    public static List<AbyssalShipSpec> all() {
        return active.list();
    }

    public static Map<ResourceLocation, AbyssalShipClientVisualSpec> allClientVisuals() {
        return active.visualsById();
    }

    public static Optional<AbyssalShipSpec> find(@Nullable ResourceLocation specId) {
        return specId == null ? Optional.empty() : Optional.ofNullable(active.byId().get(specId));
    }

    public static Optional<AbyssalShipClientVisualSpec> findClientVisual(@Nullable ResourceLocation specId) {
        if (specId == null) return Optional.empty();
        AbyssalShipClientVisualSpec synced = syncedClientVisuals.get(specId);
        if (synced != null) return Optional.of(synced);
        return Optional.ofNullable(BUILTIN_SNAPSHOT.visualsById().get(specId));
    }

    public static List<ResourceLocation> idsForHullClass(@Nullable AbyssalHullClass hullClass) {
        if (hullClass == null) return List.of();
        return active.idsByHullClass().getOrDefault(hullClass, List.of());
    }

    public static AbyssalShipSpec orDefault(@Nullable ResourceLocation specId, AbyssalShipSpec fallback) {
        AbyssalShipSpec found = specId == null ? null : active.byId().get(specId);
        return found != null ? found : fallback;
    }

    public static void replaceAll(@Nullable Map<ResourceLocation, AbyssalShipSpec> entries) {
        Snapshot next = Snapshot.of(entries);
        active = next.byId().isEmpty() ? BUILTIN_SNAPSHOT : next;
        syncedClientVisuals = active.visualsById();
        REVISION.incrementAndGet();
        CLIENT_VISUAL_REVISION.incrementAndGet();
    }

    // 联机客户端仅接收轻量视觉与显示名视图；不覆盖服务端完整 active 目录（保护单机集成服同 JVM 状态）。
    public static void replaceClientVisuals(@Nullable Map<ResourceLocation, AbyssalShipClientVisualSpec> visuals) {
        if (visuals == null || visuals.isEmpty()) {
            syncedClientVisuals = BUILTIN_SNAPSHOT.visualsById();
        } else {
            LinkedHashMap<ResourceLocation, AbyssalShipClientVisualSpec> copy = new LinkedHashMap<>();
            for (var e : visuals.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    copy.put(e.getKey(), e.getValue());
                }
            }
            syncedClientVisuals = copy.isEmpty() ? BUILTIN_SNAPSHOT.visualsById() : Map.copyOf(copy);
        }
        CLIENT_VISUAL_REVISION.incrementAndGet();
    }

    public static void resetClientVisualsToBuiltins() {
        syncedClientVisuals = BUILTIN_SNAPSHOT.visualsById();
        CLIENT_VISUAL_REVISION.incrementAndGet();
    }

    public static void resetToBuiltins() {
        active = BUILTIN_SNAPSHOT;
        syncedClientVisuals = BUILTIN_SNAPSHOT.visualsById();
        REVISION.incrementAndGet();
        CLIENT_VISUAL_REVISION.incrementAndGet();
    }

    public static Collection<ResourceLocation> builtinIds() {
        return BUILTINS.keySet();
    }
}
