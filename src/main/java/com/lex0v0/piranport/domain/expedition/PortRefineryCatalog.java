package com.lex0v0.piranport.domain.expedition;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 按配方 ID 发布精炼目录的不可变快照。
public final class PortRefineryCatalog {
    private static volatile Snapshot active = new Snapshot(Map.of(), List.of(), 0);

    private record Snapshot(Map<ResourceLocation, PortRefineryRecipeDefinition> byId,
                            List<PortRefineryRecipeDefinition> ordered, long revision) {}

    private PortRefineryCatalog() {}

    public static synchronized void replaceAll(Map<ResourceLocation, PortRefineryRecipeDefinition> definitions) {
        Map<ResourceLocation, PortRefineryRecipeDefinition> byId = Map.copyOf(definitions);
        List<PortRefineryRecipeDefinition> ordered = byId.values().stream()
                .sorted(Comparator.comparing(PortRefineryRecipeDefinition::id))
                .toList();
        active = new Snapshot(byId, ordered, active.revision() + 1);
    }

    public static List<PortRefineryRecipeDefinition> all() {
        return active.ordered();
    }

    public static Optional<PortRefineryRecipeDefinition> find(@Nullable ResourceLocation id) {
        return id == null ? Optional.empty() : Optional.ofNullable(active.byId().get(id));
    }

    public static long revision() {
        return active.revision();
    }

    public static void clear() {
        replaceAll(Map.of());
    }
}
