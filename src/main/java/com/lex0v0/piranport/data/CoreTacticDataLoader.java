package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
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

// 服务端单核核心战术数据包加载器：读取 data/<ns>/piranport/core_tactics/*.json，热重载原子切换目录。
public final class CoreTacticDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/core_tactics";

    public CoreTacticDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        if (objects == null || objects.isEmpty()) {
            NpcCatalog.replaceCoreTactics(Map.of());
            ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "core_tactics", "count", 0);
            return;
        }
        Map<ResourceLocation, CoreTacticDefinition> parsed = parseAll(objects);
        if (parsed.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "All core tactic files in {} were invalid; keeping previous catalog", DIRECTORY);
            return;
        }
        NpcCatalog.replaceCoreTactics(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "core_tactics", "count", parsed.size());
    }

    public static Map<ResourceLocation, CoreTacticDefinition> parseAll(Map<ResourceLocation, JsonElement> objects) {
        Map<ResourceLocation, CoreTacticDefinition> result = new LinkedHashMap<>();
        if (objects == null || objects.isEmpty()) return result;
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement el = entry.getValue();
            if (id == null || el == null || !el.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping non-object core tactic {}", id);
                continue;
            }
            try {
                CoreTacticDefinition def = parseTactic(id, el.getAsJsonObject());
                if (def != null) {
                    result.put(def.id(), def);
                }
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid core tactic {}: {}", id, ex.getMessage());
            }
        }
        return result;
    }

    public static CoreTacticDefinition parseTactic(ResourceLocation fileId, JsonObject obj) {
        ResourceLocation id = obj.has("id") ? ResourceLocation.parse(GsonHelper.getAsString(obj, "id")) : fileId;
        var category = CoreTacticDefinition.Category.tryParse(GsonHelper.getAsString(obj, "category", "combat"))
                .orElse(CoreTacticDefinition.Category.COMBAT);
        String base = "tactic.piranport." + id.getPath();
        String titleKey = GsonHelper.getAsString(obj, "title_key", base);
        String summaryKey = GsonHelper.getAsString(obj, "summary_key", base + ".summary");
        String triggerKey = GsonHelper.getAsString(obj, "trigger_key", base + ".trigger");
        String descKey = GsonHelper.getAsString(obj, "desc_key", base + ".desc");
        int sortOrder = GsonHelper.getAsInt(obj, "sort_order", 100);
        List<CoreTacticDefinition.ItemCost> costs = new ArrayList<>();
        if (obj.has("enroll_costs") && obj.get("enroll_costs").isJsonArray()) {
            for (JsonElement ce : GsonHelper.getAsJsonArray(obj, "enroll_costs")) {
                if (!ce.isJsonObject()) continue;
                JsonObject cObj = ce.getAsJsonObject();
                ResourceLocation itemId = ResourceLocation.parse(GsonHelper.getAsString(cObj, "item"));
                int count = GsonHelper.getAsInt(cObj, "count", 1);
                costs.add(new CoreTacticDefinition.ItemCost(itemId, count));
            }
        }
        Map<String, Double> effects = new LinkedHashMap<>();
        if (obj.has("effects") && obj.get("effects").isJsonObject()) {
            JsonObject effObj = obj.getAsJsonObject("effects");
            for (var effEntry : effObj.entrySet()) {
                if (effEntry.getValue().isJsonPrimitive()) {
                    effects.put(effEntry.getKey(), effEntry.getValue().getAsDouble());
                }
            }
        }
        return new CoreTacticDefinition(id, category, titleKey, summaryKey, triggerKey, descKey, sortOrder, costs, effects);
    }
}
