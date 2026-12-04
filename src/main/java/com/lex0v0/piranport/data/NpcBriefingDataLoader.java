package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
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

// 加载 data/<ns>/piranport/npc_briefings/*.json（零强载遗迹调查简报，供艾拉与未来手册共享）。
public final class NpcBriefingDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/npc_briefings";

    public NpcBriefingDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, NpcBriefingDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                JsonObject obj = entry.getValue().getAsJsonObject();
                ResourceLocation profile = obj.has("npc_profile")
                        ? ResourceLocation.parse(GsonHelper.getAsString(obj, "npc_profile"))
                        : NpcCatalog.ADMIRALTY_PROFILE_ID;
                String titleKey = GsonHelper.getAsString(obj, "title_key");
                List<ResourceLocation> structures = new ArrayList<>();
                if (obj.has("auto_unlock_structures")) {
                    for (JsonElement el : GsonHelper.getAsJsonArray(obj, "auto_unlock_structures")) {
                        structures.add(ResourceLocation.parse(el.getAsString()));
                    }
                }
                List<String> sections = new ArrayList<>();
                if (obj.has("sections")) {
                    for (JsonElement el : GsonHelper.getAsJsonArray(obj, "sections")) {
                        sections.add(el.getAsString());
                    }
                }
                int sortOrder = GsonHelper.getAsInt(obj, "sort_order", 100);
                int unlockCostTrophy = GsonHelper.getAsInt(obj, "unlock_cost_trophy", 1);
                parsed.put(id, new NpcBriefingDefinition(id, profile, titleKey, structures, sections, sortOrder, unlockCostTrophy));
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid NPC briefing {}: {}", id, ex.getMessage());
            }
        }
        NpcCatalog.replaceBriefings(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "npc_briefings", "count", parsed.size());
    }
}
