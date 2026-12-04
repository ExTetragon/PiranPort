package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

// 加载 data/<ns>/piranport/canteen_cuisines/*.json（五大国别菜系、舰娘主厨与 3 档菜单，强校验食物/资源隔离红线）。
public final class CanteenCuisineDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/canteen_cuisines";

    public CanteenCuisineDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<String, CanteenCuisineDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject obj = entry.getValue().getAsJsonObject();
                String id = GsonHelper.getAsString(obj, "id", fileId.getPath());
                String titleKey = GsonHelper.getAsString(obj, "title_key");
                String chefNameKey = GsonHelper.getAsString(obj, "chef_name_key");
                ResourceLocation chefShipId = ResourceLocation.parse(GsonHelper.getAsString(obj, "chef_ship_id"));
                ResourceLocation skinTexture = ResourceLocation.parse(GsonHelper.getAsString(obj, "skin_texture"));
                String greetingKey = GsonHelper.getAsString(obj, "greeting_key", "");
                int sortOrder = GsonHelper.getAsInt(obj, "sort_order", 100);
                List<CanteenCuisineDefinition.Dish> dishes = new ArrayList<>();
                if (obj.has("dishes")) {
                    int idx = 0;
                    for (JsonElement el : GsonHelper.getAsJsonArray(obj, "dishes")) {
                        JsonObject row = el.getAsJsonObject();
                        ResourceLocation itemId = ResourceLocation.parse(GsonHelper.getAsString(row, "item"));
                        ResourceLocation dishId = row.has("id")
                                ? ResourceLocation.parse(GsonHelper.getAsString(row, "id"))
                                : ResourceLocation.fromNamespaceAndPath(fileId.getNamespace(), id + "_" + itemId.getPath());
                        int tier = GsonHelper.getAsInt(row, "tier", 1);
                        int cost = GsonHelper.getAsInt(row, "cost_points", 2);
                        int count = GsonHelper.getAsInt(row, "count", 2);
                        int dishSort = GsonHelper.getAsInt(row, "sort_order", idx * 10);
                        idx++;
                        if (CanteenMath.isForbiddenMilitaryOrCurrencyItem(itemId)) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Rejecting forbidden military/currency dish {} in {}", itemId, fileId);
                            continue;
                        }
                        Item item = BuiltInRegistries.ITEM.getOptional(itemId).orElse(Items.AIR);
                        if (item == Items.AIR) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping unknown dish item {} in {}", itemId, fileId);
                            continue;
                        }
                        if (!item.getDefaultInstance().has(DataComponents.FOOD)
                                && !CanteenMath.ROYAL_NAVAL_SALTED_BEEF_ID.equals(itemId)) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Rejecting non-food dish {} in {}", itemId, fileId);
                            continue;
                        }
                        dishes.add(new CanteenCuisineDefinition.Dish(dishId, itemId, tier, cost, count, dishSort));
                    }
                }
                parsed.put(id, new CanteenCuisineDefinition(
                        id, titleKey, chefNameKey, chefShipId, skinTexture, greetingKey, sortOrder, dishes));
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid canteen cuisine {}: {}", fileId, ex.getMessage());
            }
        }
        NpcCatalog.replaceCanteenCuisines(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "canteen_cuisines", "count", parsed.size());
    }
}
