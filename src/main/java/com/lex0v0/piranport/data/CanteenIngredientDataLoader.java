package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.util.ModLog;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Items;

// 加载 data/<ns>/piranport/canteen_ingredients/*.json（原版农渔畜食材投料折算表，严格拒绝绿宝石及军事/经济材料）。
public final class CanteenIngredientDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/canteen_ingredients";

    public CanteenIngredientDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, CanteenIngredientDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject root = entry.getValue().getAsJsonObject();
                if (root.has("ingredients")) {
                    for (JsonElement el : GsonHelper.getAsJsonArray(root, "ingredients")) {
                        parseRow(el.getAsJsonObject(), fileId, parsed);
                    }
                } else {
                    parseRow(root, fileId, parsed);
                }
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid canteen ingredient file {}: {}", fileId, ex.getMessage());
            }
        }
        NpcCatalog.replaceCanteenIngredients(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "canteen_ingredients", "count", parsed.size());
    }

    private static void parseRow(JsonObject row, ResourceLocation fileId, Map<ResourceLocation, CanteenIngredientDefinition> out) {
        ResourceLocation itemId = ResourceLocation.parse(GsonHelper.getAsString(row, "item"));
        int points = GsonHelper.getAsInt(row, "supply_points", 1);
        int categoryOrder = GsonHelper.getAsInt(row, "category_order", points >= 6 ? 3 : (points >= 3 ? 2 : 1));
        if (CanteenMath.isForbiddenMilitaryOrCurrencyItem(itemId)) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Rejecting forbidden canteen ingredient {} in {}", itemId, fileId);
            return;
        }
        if (BuiltInRegistries.ITEM.getOptional(itemId).orElse(Items.AIR) == Items.AIR) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping unknown canteen ingredient {} in {}", itemId, fileId);
            return;
        }
        out.put(itemId, new CanteenIngredientDefinition(itemId, points, categoryOrder));
    }
}
