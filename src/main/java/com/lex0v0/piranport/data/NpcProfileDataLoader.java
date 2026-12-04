package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

// 加载 data/<ns>/piranport/npc_profiles/*.json（独立 NPC 角色档案与声明式条件台词）。
public final class NpcProfileDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/npc_profiles";

    public NpcProfileDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, NpcProfileDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                JsonObject obj = entry.getValue().getAsJsonObject();
                String nameKey = GsonHelper.getAsString(obj, "display_name_key", "entity.piranport." + id.getPath());
                ResourceLocation anchor = ResourceLocation.parse(GsonHelper.getAsString(obj, "anchor_block"));
                ResourceLocation model = ResourceLocation.parse(GsonHelper.getAsString(obj, "model"));
                ResourceLocation texture = ResourceLocation.parse(GsonHelper.getAsString(obj, "texture"));
                ResourceLocation animation = ResourceLocation.parse(GsonHelper.getAsString(obj, "animation"));
                List<NpcProfileDefinition.GreetingStage> stages = new ArrayList<>();
                if (obj.has("greeting_stages")) {
                    for (JsonElement el : GsonHelper.getAsJsonArray(obj, "greeting_stages")) {
                        JsonObject s = el.getAsJsonObject();
                        String stageId = GsonHelper.getAsString(s, "id", "");
                        int priority = GsonHelper.getAsInt(s, "priority", 0);
                        String textKey = GsonHelper.getAsString(s, "text_key");
                        Boolean requireCore = s.has("require_has_core") ? GsonHelper.getAsBoolean(s, "require_has_core") : null;
                        ResourceLocation requireItem = s.has("require_item")
                                ? ResourceLocation.parse(GsonHelper.getAsString(s, "require_item")) : null;
                        ResourceLocation requireBriefing = s.has("require_unlocked_briefing")
                                ? ResourceLocation.parse(GsonHelper.getAsString(s, "require_unlocked_briefing")) : null;
                        int minComm = GsonHelper.getAsInt(s, "min_commissions", 0);
                        stages.add(new NpcProfileDefinition.GreetingStage(
                                stageId, priority, textKey, requireCore, requireItem, requireBriefing, minComm));
                    }
                }
                stages.sort(Comparator.comparingInt(NpcProfileDefinition.GreetingStage::priority).reversed());
                parsed.put(id, new NpcProfileDefinition(id, nameKey, anchor, model, texture, animation, stages));
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid NPC profile {}: {}", id, ex.getMessage());
            }
        }
        NpcCatalog.replaceProfiles(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "npc_profiles", "count", parsed.size());
    }
}
