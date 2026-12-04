package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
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

// 加载 data/<ns>/piranport/starter_packs/*.json（进服初始舰礼包配置）。
public final class StarterPackDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/starter_packs";

    public StarterPackDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, StarterPackDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                JsonObject obj = entry.getValue().getAsJsonObject();
                List<StarterPackDefinition.Option> options = new ArrayList<>();
                for (JsonElement el : GsonHelper.getAsJsonArray(obj, "options")) {
                    JsonObject o = el.getAsJsonObject();
                    String optionId = GsonHelper.getAsString(o, "option_id");
                    ResourceLocation shipId = ResourceLocation.parse(GsonHelper.getAsString(o, "ship_id"));
                    String nameKey = GsonHelper.getAsString(o, "display_name_key", "ship.piranport." + optionId);
                    String descKey = GsonHelper.getAsString(o, "desc_key", "");
                    boolean enabled = GsonHelper.getAsBoolean(o, "enabled", false);
                    float fuelRatio = GsonHelper.getAsFloat(o, "fuel_ratio", 0.5F);
                    List<StarterPackDefinition.EquipmentEntry> weapons = new ArrayList<>();
                    if (o.has("weapons")) {
                        for (JsonElement w : GsonHelper.getAsJsonArray(o, "weapons")) {
                            weapons.add(new StarterPackDefinition.EquipmentEntry(ResourceLocation.parse(w.getAsString())));
                        }
                    }
                    List<StarterPackDefinition.ItemEntry> equipment = parseItemList(o, "equipment");
                    List<StarterPackDefinition.ItemEntry> ammo = parseItemList(o, "ammo");
                    options.add(new StarterPackDefinition.Option(
                            optionId, shipId, nameKey, descKey, enabled, fuelRatio, weapons, equipment, ammo));
                }
                parsed.put(id, new StarterPackDefinition(id, options));
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid starter pack {}: {}", id, ex.getMessage());
            }
        }
        NpcCatalog.replaceStarterPacks(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "starter_packs", "count", parsed.size());
    }

    private static List<StarterPackDefinition.ItemEntry> parseItemList(JsonObject parent, String key) {
        List<StarterPackDefinition.ItemEntry> list = new ArrayList<>();
        if (!parent.has(key)) return list;
        for (JsonElement el : GsonHelper.getAsJsonArray(parent, key)) {
            JsonObject row = el.getAsJsonObject();
            ResourceLocation itemId = ResourceLocation.parse(GsonHelper.getAsString(row, "item"));
            int count = GsonHelper.getAsInt(row, "count", 1);
            list.add(new StarterPackDefinition.ItemEntry(itemId, count));
        }
        return list;
    }
}
