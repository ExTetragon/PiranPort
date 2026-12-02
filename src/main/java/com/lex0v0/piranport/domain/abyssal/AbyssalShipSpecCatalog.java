package com.lex0v0.piranport.domain.abyssal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域深海敌舰与演习标靶规格动态只读门面：运行期由 data/<ns>/piranport/abyssal_ships/*.json 原子替换，零 MC 实体依赖。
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

    private record Snapshot(List<AbyssalShipSpec> list, Map<ResourceLocation, AbyssalShipSpec> byId) {
        static Snapshot of(Map<ResourceLocation, AbyssalShipSpec> entries) {
            LinkedHashMap<ResourceLocation, AbyssalShipSpec> map = new LinkedHashMap<>();
            if (entries != null) {
                for (var e : entries.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        map.put(e.getKey(), e.getValue());
                    }
                }
            }
            return new Snapshot(List.copyOf(map.values()), Map.copyOf(map));
        }
    }

    private static final Snapshot BUILTIN_SNAPSHOT = Snapshot.of(BUILTINS);
    private static volatile Snapshot active = BUILTIN_SNAPSHOT;
    private static final AtomicLong REVISION = new AtomicLong(0L);

    private AbyssalShipSpecCatalog() {}

    public static long revision() {
        return REVISION.get();
    }

    public static Map<ResourceLocation, AbyssalShipSpec> allMap() {
        return active.byId();
    }

    public static List<AbyssalShipSpec> all() {
        return active.list();
    }

    public static Optional<AbyssalShipSpec> find(@Nullable ResourceLocation specId) {
        return specId == null ? Optional.empty() : Optional.ofNullable(active.byId().get(specId));
    }

    public static AbyssalShipSpec orDefault(@Nullable ResourceLocation specId, AbyssalShipSpec fallback) {
        AbyssalShipSpec found = specId == null ? null : active.byId().get(specId);
        return found != null ? found : fallback;
    }

    public static void replaceAll(@Nullable Map<ResourceLocation, AbyssalShipSpec> entries) {
        Snapshot next = Snapshot.of(entries);
        active = next.byId().isEmpty() ? BUILTIN_SNAPSHOT : next;
        REVISION.incrementAndGet();
    }

    public static void resetToBuiltins() {
        active = BUILTIN_SNAPSHOT;
        REVISION.incrementAndGet();
    }

    public static Collection<ResourceLocation> builtinIds() {
        return BUILTINS.keySet();
    }
}
