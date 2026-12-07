package com.lex0v0.piranport.domain.expedition;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;

// 港务分选精炼台配方反永动校验器：禁止成品金属开启增产，禁止自环、含增产环及净增益 > 1 的循环转换。
public final class PortRefineryRecipeValidator {
    private static final String BUILTIN_NAMESPACE = "piranport";
    private static final Set<String> PROCESSED_METAL_TAGS = Set.of(
            "c:ingots", "c:nuggets", "c:storage_blocks",
            "minecraft:ingots", "forge:ingots", "forge:nuggets", "forge:storage_blocks");
    private static final List<String> PROCESSED_METAL_TAG_PREFIXES = List.of(
            "c:ingots/", "c:nuggets/", "c:storage_blocks/",
            "forge:ingots/", "forge:nuggets/", "forge:storage_blocks/");

    public record RejectedRecipe(ResourceLocation id, String reason) {}

    public record ValidationResult(
            Map<ResourceLocation, PortRefineryRecipeDefinition> accepted,
            List<RejectedRecipe> rejected) {}

    private record Edge(ResourceLocation recipeId, ResourceLocation from, ResourceLocation to,
                        int inCount, int outCount, boolean bonus) {
        double weight() { return Math.log(inCount) - Math.log(outCount); }
    }

    private PortRefineryRecipeValidator() {}

    public static boolean isProcessedMetalTag(String rawTag) {
        if (rawTag == null || rawTag.isEmpty()) return false;
        String tag = rawTag.trim().toLowerCase(Locale.ROOT);
        if (tag.startsWith("#")) tag = tag.substring(1);
        if (PROCESSED_METAL_TAGS.contains(tag)) return true;
        for (String prefix : PROCESSED_METAL_TAG_PREFIXES) {
            if (tag.startsWith(prefix)) return true;
        }
        return false;
    }

    public static boolean isProcessedMetalItem(ResourceLocation itemId) {
        if (itemId == null) return false;
        String path = itemId.getPath();
        return path.endsWith("_ingot") || path.endsWith("_nugget")
                || (path.endsWith("_block") && !path.startsWith("raw_"));
    }

    public static ValidationResult validate(Map<ResourceLocation, PortRefineryRecipeDefinition> raw) {
        Map<ResourceLocation, PortRefineryRecipeDefinition> remaining =
                new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
        List<RejectedRecipe> rejected = new ArrayList<>();

        raw.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().toString()))
                .forEach(entry -> {
                    ResourceLocation id = entry.getKey();
                    PortRefineryRecipeDefinition def = entry.getValue();
                    String err = checkSingleRecipe(def);
                    if (err != null) {
                        rejected.add(new RejectedRecipe(id, err));
                    } else {
                        remaining.put(id, def);
                    }
                });

        while (true) {
            List<Edge> edges = buildEdges(remaining);
            Set<ResourceLocation> bonusCycle = findBonusCycle(edges);
            if (!bonusCycle.isEmpty()) {
                rejectCycle(remaining, rejected, bonusCycle, "bonus_yield_cycle");
                continue;
            }
            Set<ResourceLocation> gainCycle = findAmplifyingCycle(edges);
            if (!gainCycle.isEmpty()) {
                rejectCycle(remaining, rejected, gainCycle, "amplifying_cycle");
                continue;
            }
            break;
        }
        return new ValidationResult(new LinkedHashMap<>(remaining), List.copyOf(rejected));
    }

    private static String checkSingleRecipe(PortRefineryRecipeDefinition def) {
        for (var input : def.inputs()) {
            if (input.itemId() != null && input.itemId().equals(def.outputItem())) {
                return "self_loop";
            }
            if (def.allowBonusYield()) {
                if (input.tagId() != null && isProcessedMetalTag(input.tagId())) return "processed_metal_bonus_tag";
                if (input.itemId() != null && isProcessedMetalItem(input.itemId())) return "processed_metal_bonus_item";
            }
        }
        return null;
    }

    private static List<Edge> buildEdges(Map<ResourceLocation, PortRefineryRecipeDefinition> recipes) {
        List<Edge> edges = new ArrayList<>();
        for (var def : recipes.values()) {
            for (var input : def.inputs()) {
                if (input.itemId() != null) {
                    edges.add(new Edge(def.id(), input.itemId(), def.outputItem(),
                            input.count(), def.outputCount(), def.allowBonusYield()));
                }
            }
        }
        return edges;
    }

    private static Set<ResourceLocation> findBonusCycle(List<Edge> edges) {
        Map<ResourceLocation, List<Edge>> adj = new HashMap<>();
        for (Edge e : edges) adj.computeIfAbsent(e.from, k -> new ArrayList<>()).add(e);
        for (Edge start : edges) {
            if (!start.bonus) continue;
            Map<ResourceLocation, Edge> prev = new HashMap<>();
            Queue<ResourceLocation> queue = new ArrayDeque<>();
            queue.add(start.to);
            boolean reached = false;
            while (!queue.isEmpty() && !reached) {
                ResourceLocation cur = queue.poll();
                for (Edge next : adj.getOrDefault(cur, List.of())) {
                    if (prev.containsKey(next.to)) continue;
                    prev.put(next.to, next);
                    if (next.to.equals(start.from)) {
                        reached = true;
                        break;
                    }
                    queue.add(next.to);
                }
            }
            if (reached) {
                Set<ResourceLocation> cycle = new LinkedHashSet<>();
                cycle.add(start.recipeId);
                ResourceLocation cur = start.from;
                while (!cur.equals(start.to)) {
                    Edge back = prev.get(cur);
                    if (back == null) break;
                    cycle.add(back.recipeId);
                    cur = back.from;
                }
                return cycle;
            }
        }
        return Set.of();
    }

    private static Set<ResourceLocation> findAmplifyingCycle(List<Edge> edges) {
        if (edges.isEmpty()) return Set.of();
        List<ResourceLocation> nodes = new ArrayList<>();
        Map<ResourceLocation, Integer> index = new HashMap<>();
        for (Edge e : edges) {
            index.computeIfAbsent(e.from, k -> { nodes.add(k); return nodes.size() - 1; });
            index.computeIfAbsent(e.to, k -> { nodes.add(k); return nodes.size() - 1; });
        }
        int n = nodes.size();
        double[] dist = new double[n];
        Edge[] parent = new Edge[n];
        int relaxed = -1;
        for (int iter = 0; iter < n; iter++) {
            relaxed = -1;
            for (Edge e : edges) {
                int u = index.get(e.from);
                int v = index.get(e.to);
                double cand = dist[u] + e.weight();
                if (cand < dist[v] - 1e-12) {
                    dist[v] = cand;
                    parent[v] = e;
                    relaxed = v;
                }
            }
            if (relaxed == -1) return Set.of();
        }
        int cur = relaxed;
        for (int i = 0; i < n; i++) {
            Edge pe = parent[cur];
            if (pe == null) return Set.of();
            cur = index.get(pe.from);
        }
        BigInteger prodIn = BigInteger.ONE;
        BigInteger prodOut = BigInteger.ONE;
        Set<ResourceLocation> cycle = new LinkedHashSet<>();
        int start = cur;
        do {
            Edge pe = parent[cur];
            if (pe == null) return Set.of();
            cycle.add(pe.recipeId);
            prodIn = prodIn.multiply(BigInteger.valueOf(pe.inCount));
            prodOut = prodOut.multiply(BigInteger.valueOf(pe.outCount));
            cur = index.get(pe.from);
        } while (cur != start && cycle.size() <= n);
        return prodOut.compareTo(prodIn) > 0 ? cycle : Set.of();
    }

    private static void rejectCycle(Map<ResourceLocation, PortRefineryRecipeDefinition> remaining,
                                    List<RejectedRecipe> rejected, Set<ResourceLocation> cycle, String reason) {
        boolean hasBuiltin = cycle.stream().anyMatch(id -> BUILTIN_NAMESPACE.equals(id.getNamespace()));
        boolean hasExternal = cycle.stream().anyMatch(id -> !BUILTIN_NAMESPACE.equals(id.getNamespace()));
        for (ResourceLocation id : cycle) {
            if (hasBuiltin && hasExternal && BUILTIN_NAMESPACE.equals(id.getNamespace())) continue;
            if (remaining.remove(id) != null) {
                rejected.add(new RejectedRecipe(id, reason));
            }
        }
    }
}
