package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.util.ModLog;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

// 加载 data/<ns>/piranport/npc_commissions/*.json（日常 + 周常双轨委托池）。
public final class NpcCommissionDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/npc_commissions";

    public NpcCommissionDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, NpcCommissionDefinition> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject root = entry.getValue().getAsJsonObject();
                if (root.has("commissions")) {
                    ResourceLocation defaultProfile = root.has("npc_profile")
                            ? ResourceLocation.parse(GsonHelper.getAsString(root, "npc_profile"))
                            : NpcCatalog.ADMIRALTY_PROFILE_ID;
                    for (JsonElement el : GsonHelper.getAsJsonArray(root, "commissions")) {
                        JsonObject row = el.getAsJsonObject();
                        ResourceLocation cid = ResourceLocation.parse(GsonHelper.getAsString(row, "id"));
                        NpcCommissionDefinition def = parseCommission(cid, row, defaultProfile);
                        parsed.put(def.id(), def);
                    }
                } else {
                    NpcCommissionDefinition def = parseCommission(fileId, root, NpcCatalog.ADMIRALTY_PROFILE_ID);
                    parsed.put(def.id(), def);
                }
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid NPC commission file {}: {}", fileId, ex.getMessage());
            }
        }
        NpcCatalog.replaceCommissions(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "npc_commissions", "count", parsed.size());
    }

    private static NpcCommissionDefinition parseCommission(
            ResourceLocation id, JsonObject obj, ResourceLocation defaultProfile) {
        ResourceLocation profile = obj.has("npc_profile")
                ? ResourceLocation.parse(GsonHelper.getAsString(obj, "npc_profile"))
                : defaultProfile;
        NpcCommissionDefinition.CycleType cycleType =
                NpcCommissionDefinition.CycleType.parse(GsonHelper.getAsString(obj, "cycle_type", "DAILY"));
        int slotIndex = GsonHelper.getAsInt(obj, "slot_index", 0);
        NpcCommissionDefinition.ObjectiveType objectiveType =
                NpcCommissionDefinition.ObjectiveType.parse(GsonHelper.getAsString(obj, "objective_type"));
        ResourceLocation target = ResourceLocation.parse(GsonHelper.getAsString(obj, "target", "piranport:any"));
        int required = GsonHelper.getAsInt(obj, "required_count", 1);
        int reward = GsonHelper.getAsInt(obj, "reward_trophy", 1);
        int weight = GsonHelper.getAsInt(obj, "weight", 10);
        String titleKey = GsonHelper.getAsString(obj, "title_key");
        String descKey = GsonHelper.getAsString(obj, "desc_key", "");
        boolean returnEmpty = GsonHelper.getAsBoolean(obj, "return_empty_container", false);
        return new NpcCommissionDefinition(
                id, profile, cycleType, slotIndex, objectiveType, target,
                required, reward, weight, titleKey, descKey, returnEmpty);
    }
}
