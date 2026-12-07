package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 按配方 ID 发布精炼目录的不可变快照。
public final class PortRefineryCatalog {
    private static final ReloadableCatalog<ResourceLocation, PortRefineryRecipeDefinition> CATALOG =
            ReloadableCatalog.emptySorted(Comparator.comparing(PortRefineryRecipeDefinition::id));

    private PortRefineryCatalog() {}

    public static void replaceAll(Map<ResourceLocation, PortRefineryRecipeDefinition> definitions) { CATALOG.replaceAllMap(definitions); }
    public static List<PortRefineryRecipeDefinition> all() { return CATALOG.all(); }
    public static Optional<PortRefineryRecipeDefinition> find(@Nullable ResourceLocation id) { return CATALOG.find(id); }
    public static long revision() { return CATALOG.revision(); }
    public static void clear() { CATALOG.clear(); }
}
