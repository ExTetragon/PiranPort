package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.VillagerTradePoolDefinition;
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

// 加载 data/<ns>/piranport/villager_trades/*.json（港区炊事员 5 大菜系与海港工匠交易池）。
public final class VillagerTradeDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/villager_trades";

    public VillagerTradeDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, VillagerTradePoolDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                if (!entry.getValue().isJsonObject()) {
                    throw new IllegalArgumentException("Expected JSON object");
                }
                JsonObject obj = entry.getValue().getAsJsonObject();
                ResourceLocation professionId = ResourceLocation.parse(GsonHelper.getAsString(obj, "profession"));
                String variant = GsonHelper.getAsString(obj, "variant", "default");
                String titleKey = GsonHelper.getAsString(obj, "variant_title_key", "");
                int weight = Math.max(1, GsonHelper.getAsInt(obj, "variant_weight", 10));

                List<ResourceLocation> biomeHints = new ArrayList<>();
                if (obj.has("biome_hints")) {
                    for (JsonElement el : GsonHelper.getAsJsonArray(obj, "biome_hints")) {
                        biomeHints.add(ResourceLocation.parse(el.getAsString()));
                    }
                }

                Map<Integer, List<VillagerTradePoolDefinition.TradeEntry>> levels = new LinkedHashMap<>();
                JsonObject levelsObj = GsonHelper.getAsJsonObject(obj, "levels");
                for (int lv = 1; lv <= 5; lv++) {
                    String key = Integer.toString(lv);
                    if (!levelsObj.has(key)) continue;
                    List<VillagerTradePoolDefinition.TradeEntry> list = new ArrayList<>();
                    for (JsonElement el : GsonHelper.getAsJsonArray(levelsObj, key)) {
                        JsonObject row = el.getAsJsonObject();
                        ResourceLocation costItem = ResourceLocation.parse(GsonHelper.getAsString(row, "cost_item"));
                        int costCount = GsonHelper.getAsInt(row, "cost_count", 1);
                        ResourceLocation resultItem = ResourceLocation.parse(GsonHelper.getAsString(row, "result_item"));
                        int resultCount = GsonHelper.getAsInt(row, "result_count", 1);
                        int maxUses = GsonHelper.getAsInt(row, "max_uses", 12);
                        int xp = GsonHelper.getAsInt(row, "villager_xp", lv * 5);
                        float mult = GsonHelper.getAsFloat(row, "price_multiplier", 0.05F);
                        list.add(new VillagerTradePoolDefinition.TradeEntry(
                                costItem, costCount, resultItem, resultCount, maxUses, xp, mult));
                    }
                    levels.put(lv, List.copyOf(list));
                }
                if (levels.isEmpty()) {
                    throw new IllegalArgumentException("No valid levels defined");
                }
                parsed.put(id, new VillagerTradePoolDefinition(id, professionId, variant, titleKey, weight, biomeHints, levels));
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid villager trade pool {}: {}", id, ex.getMessage());
            }
        }
        NpcCatalog.replaceVillagerPools(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "villager_trades", "count", parsed.size());
    }
}
