package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 按航线顺序发布不可变目录，重载一次替换整份快照。
public final class ExpeditionCatalog {
    private static final ReloadableCatalog<ResourceLocation, ExpeditionRouteDefinition> CATALOG =
            ReloadableCatalog.emptySorted(Comparator.comparingInt(ExpeditionRouteDefinition::sortOrder)
                    .thenComparing(ExpeditionRouteDefinition::id));

    private ExpeditionCatalog() {}

    public static void replaceAll(Map<ResourceLocation, ExpeditionRouteDefinition> definitions) { CATALOG.replaceAllMap(definitions); }
    public static List<ExpeditionRouteDefinition> all() { return CATALOG.all(); }
    public static Optional<ExpeditionRouteDefinition> find(@Nullable ResourceLocation id) { return CATALOG.find(id); }
    public static long revision() { return CATALOG.revision(); }
    public static void clear() { CATALOG.clear(); }
}
