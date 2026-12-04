package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

// 服务端工程局科技树节点数据包加载器：读取 data/<ns>/piranport/engineering_nodes/*.json，校验无环可达后原子切换活跃目录。
public final class EngineeringNodeDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/engineering_nodes";

    public EngineeringNodeDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        if (objects == null || objects.isEmpty()) {
            NpcCatalog.replaceEngineeringNodes(Map.of());
            ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "engineering_nodes", "count", 0);
            return;
        }
        Map<ResourceLocation, EngineeringNodeDefinition> parsed = parseAll(objects);
        if (parsed.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "All engineering node files in {} were invalid; keeping previous catalog", DIRECTORY);
            return;
        }
        List<String> dagErrors = EngineeringTechMath.validateDag(parsed.values());
        if (!dagErrors.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Engineering node catalog has DAG warnings ({}): {}",
                    dagErrors.size(), String.join("; ", dagErrors));
        }
        NpcCatalog.replaceEngineeringNodes(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "engineering_nodes", "count", parsed.size());
    }

    public static Map<ResourceLocation, EngineeringNodeDefinition> parseAll(Map<ResourceLocation, JsonElement> objects) {
        Map<ResourceLocation, EngineeringNodeDefinition> result = new LinkedHashMap<>();
        if (objects == null || objects.isEmpty()) {
            return result;
        }
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (id == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping non-object engineering node {}", id);
                continue;
            }
            try {
                EngineeringNodeDefinition def = parseNode(id, element.getAsJsonObject());
                if (def != null) {
                    result.put(def.id(), def);
                }
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid engineering node {}: {}", id, ex.getMessage());
            }
        }
        return result;
    }

    public static EngineeringNodeDefinition parseNode(ResourceLocation fileId, JsonObject obj) {
        ResourceLocation id = obj.has("id") ? ResourceLocation.parse(GsonHelper.getAsString(obj, "id")) : fileId;
        var branchOpt = EngineeringBranch.tryParse(GsonHelper.getAsString(obj, "branch"));
        if (branchOpt.isEmpty()) {
            throw new IllegalArgumentException("unknown branch");
        }
        int slotIndex = GsonHelper.getAsInt(obj, "slot_index");
        String defaultKey = "engineering.piranport.node." + id.getPath();
        String titleKey = GsonHelper.getAsString(obj, "title_key", defaultKey);
        String descKey = GsonHelper.getAsString(obj, "desc_key", defaultKey + ".desc");
        int maxLevel = GsonHelper.getAsInt(obj, "max_level", 3);
        List<Integer> costs = new ArrayList<>();
        if (obj.has("level_costs")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(obj, "level_costs")) {
                costs.add(el.getAsInt());
            }
        } else {
            costs.addAll(List.of(1, 2, 3));
        }
        List<ResourceLocation> prereqs = new ArrayList<>();
        if (obj.has("prerequisites")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(obj, "prerequisites")) {
                prereqs.add(ResourceLocation.parse(el.getAsString()));
            }
        }
        int minBranchTotal = GsonHelper.getAsInt(obj, "min_branch_total_level", slotIndex == 3 ? 4 : 0);
        Map<String, List<Double>> effects = new LinkedHashMap<>();
        if (obj.has("effects") && obj.get("effects").isJsonObject()) {
            JsonObject effObj = obj.getAsJsonObject("effects");
            for (var effEntry : effObj.entrySet()) {
                JsonArray arr = effEntry.getValue().getAsJsonArray();
                List<Double> values = new ArrayList<>(arr.size());
                for (JsonElement v : arr) {
                    values.add(v.getAsDouble());
                }
                effects.put(effEntry.getKey(), List.copyOf(values));
            }
        }
        return new EngineeringNodeDefinition(
                id, branchOpt.get(), slotIndex, titleKey, descKey,
                maxLevel, costs, prereqs, minBranchTotal, effects);
    }
}
