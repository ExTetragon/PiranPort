package com.lex0v0.piranport.domain.expedition;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 按航线顺序发布不可变目录，重载一次替换整份快照。
public final class ExpeditionCatalog {
    private static volatile Snapshot active = new Snapshot(Map.of(), List.of(), 0);

    private record Snapshot(Map<ResourceLocation, ExpeditionRouteDefinition> byId,
                            List<ExpeditionRouteDefinition> ordered, long revision) {}

    private ExpeditionCatalog() {}

    public static synchronized void replaceAll(Map<ResourceLocation, ExpeditionRouteDefinition> definitions) {
        Map<ResourceLocation, ExpeditionRouteDefinition> byId = Map.copyOf(definitions);
        List<ExpeditionRouteDefinition> ordered = byId.values().stream()
                .sorted(Comparator.comparingInt(ExpeditionRouteDefinition::sortOrder)
                        .thenComparing(ExpeditionRouteDefinition::id))
                .toList();
        active = new Snapshot(byId, ordered, active.revision() + 1);
    }

    public static List<ExpeditionRouteDefinition> all() {
        return active.ordered();
    }

    public static Optional<ExpeditionRouteDefinition> find(@Nullable ResourceLocation id) {
        return id == null ? Optional.empty() : Optional.ofNullable(active.byId().get(id));
    }

    public static long revision() {
        return active.revision();
    }

    public static void clear() {
        replaceAll(Map.of());
    }
}
