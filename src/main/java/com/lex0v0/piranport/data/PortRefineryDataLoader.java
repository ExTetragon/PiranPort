package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition.IngredientSpec;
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

// 服务端港务分选精炼台白名单配方加载器：读取 data/<ns>/piranport/port_refinery/*.json。
public final class PortRefineryDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/port_refinery";
    private static final Gson GSON = new GsonBuilder().create();

    public PortRefineryDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, PortRefineryRecipeDefinition> loaded = new LinkedHashMap<>();
        int skipped = 0;
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                if (!entry.getValue().isJsonObject()) {
                    skipped++;
                    continue;
                }
                PortRefineryRecipeDefinition def = parse(fileId, entry.getValue().getAsJsonObject());
                loaded.put(def.id(), def);
            } catch (Exception ex) {
                skipped++;
                ModLog.warn(ModLog.Event.DATA_CATALOG,
                        "catalog", "port_refinery",
                        "id", fileId.toString(),
                        "error", ex.getMessage());
            }
        }
        PortRefineryCatalog.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG,
                "catalog", "port_refinery",
                "loaded", loaded.size(),
                "skipped", skipped);
    }

    public static PortRefineryRecipeDefinition parse(ResourceLocation fileId, JsonObject root) {
        JsonArray inArr = GsonHelper.getAsJsonArray(root, "inputs");
        List<IngredientSpec> inputs = new ArrayList<>(inArr.size());
        for (int i = 0; i < inArr.size(); i++) {
            JsonObject io = GsonHelper.convertToJsonObject(inArr.get(i), "inputs[" + i + "]");
            int count = Math.max(1, GsonHelper.getAsInt(io, "count", 1));
            if (io.has("item")) {
                ResourceLocation itemId = ResourceLocation.tryParse(GsonHelper.getAsString(io, "item"));
                if (itemId == null) throw new IllegalArgumentException("Invalid input item in " + fileId);
                inputs.add(new IngredientSpec(itemId, null, count));
            } else if (io.has("tag")) {
                String tagId = GsonHelper.getAsString(io, "tag").trim();
                if (tagId.startsWith("#")) tagId = tagId.substring(1);
                if (ResourceLocation.tryParse(tagId) == null) throw new IllegalArgumentException("Invalid input tag in " + fileId);
                inputs.add(new IngredientSpec(null, tagId, count));
            } else {
                throw new IllegalArgumentException("Input missing item/tag in " + fileId);
            }
        }
        JsonObject outObj = GsonHelper.getAsJsonObject(root, "output");
        ResourceLocation outItem = ResourceLocation.tryParse(GsonHelper.getAsString(outObj, "item"));
        if (outItem == null) throw new IllegalArgumentException("Invalid output item in " + fileId);
        int outCount = Math.max(1, GsonHelper.getAsInt(outObj, "count", 1));
        ResourceLocation nuggetItem = root.has("nugget_item")
                ? ResourceLocation.tryParse(GsonHelper.getAsString(root, "nugget_item")) : null;
        String nuggetTag = root.has("nugget_tag") ? GsonHelper.getAsString(root, "nugget_tag").trim() : null;
        int baseTicks = Math.max(1, GsonHelper.getAsInt(root, "base_ticks", 20));
        int fuelCost = Math.max(0, GsonHelper.getAsInt(root, "fuel_cost_mb", 0));
        boolean allowBonus = GsonHelper.getAsBoolean(root, "allow_bonus_yield", false);
        return new PortRefineryRecipeDefinition(fileId, inputs, outItem, outCount, nuggetItem, nuggetTag,
                baseTicks, fuelCost, allowBonus);
    }
}
