package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalGarrisonSite;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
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
import org.jetbrains.annotations.Nullable;

// 纯服务端深海编队模板加载器：读取 data/<ns>/piranport/abyssal_fleets/*.json 并原子替换 AbyssalFleetCatalog。
public final class AbyssalFleetDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/abyssal_fleets";
    private static final Gson GSON = new GsonBuilder().create();

    public AbyssalFleetDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, AbyssalFleetTemplate> loaded = new LinkedHashMap<>();
        int skipped = 0;
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                if (!entry.getValue().isJsonObject()) {
                    skipped++;
                    continue;
                }
                AbyssalFleetTemplate template = parseTemplate(fileId, entry.getValue().getAsJsonObject());
                if (template == null) {
                    skipped++;
                    continue;
                }
                loaded.put(template.id(), template);
            } catch (Exception ex) {
                skipped++;
                ModLog.warn(ModLog.Event.DATA_CATALOG,
                        "catalog", "abyssal_fleets",
                        "id", fileId.toString(),
                        "error", ex.getMessage());
            }
        }
        AbyssalFleetCatalog.replaceFromData(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG,
                "catalog", "abyssal_fleets",
                "loaded", loaded.size(),
                "totalActive", AbyssalFleetCatalog.allMap().size(),
                "skipped", skipped);
    }

    public static @Nullable AbyssalFleetTemplate parseTemplate(ResourceLocation fileId, JsonObject root) {
        ResourceLocation id = fileId;
        if (root.has("id")) {
            ResourceLocation parsed = ResourceLocation.tryParse(GsonHelper.getAsString(root, "id"));
            if (parsed != null) id = parsed;
        }
        AbyssalFormationType formation = AbyssalFormationType.tryParse(GsonHelper.getAsString(root, "formation", "DOUBLE_LINE"));
        if (formation == null) {
            throw new IllegalArgumentException("Unknown formation in fleet template " + id);
        }
        boolean allowHandover = GsonHelper.getAsBoolean(root, "allow_flagship_handover", false);
        AbyssalFriendlyFireSpec ffSpec = parseFriendlyFire(root);

        JsonArray memberArr = GsonHelper.getAsJsonArray(root, "members", null);
        if (memberArr == null || memberArr.isEmpty()) {
            throw new IllegalArgumentException("Fleet template has no members: " + id);
        }
        List<AbyssalFleetMemberSpec> members = new ArrayList<>(memberArr.size());
        for (JsonElement elem : memberArr) {
            if (!elem.isJsonObject()) continue;
            JsonObject obj = elem.getAsJsonObject();
            AbyssalFormationRole role = AbyssalFormationRole.tryParse(GsonHelper.getAsString(obj, "role", "MAIN_LINE"));
            if (role == null) {
                throw new IllegalArgumentException("Unknown member role in fleet template " + id);
            }
            boolean required = GsonHelper.getAsBoolean(obj, "required", true);
            int minDiff = AbyssalFleetMemberSpec.parseMinDifficulty(GsonHelper.getAsString(obj, "min_difficulty", "EASY"));
            boolean flagshipCandidate = GsonHelper.getAsBoolean(obj, "flagship_candidate", role == AbyssalFormationRole.FLAGSHIP);

            if (obj.has("spec") && !obj.get("spec").isJsonNull()) {
                ResourceLocation specId = ResourceLocation.tryParse(GsonHelper.getAsString(obj, "spec"));
                if (specId == null) {
                    throw new IllegalArgumentException("Invalid spec id in fleet template " + id);
                }
                members.add(new AbyssalFleetMemberSpec(role, specId, null, null, flagshipCandidate, required, minDiff));
            } else {
                AbyssalHullClass hull = AbyssalHullClass.tryParse(GsonHelper.getAsString(obj, "hull", ""));
                if (hull == null || hull == AbyssalHullClass.TARGET_DUMMY) {
                    throw new IllegalArgumentException("Invalid or missing hull in fleet template " + id);
                }
                AbyssalGarrisonSite site = AbyssalGarrisonSite.tryParse(GsonHelper.getAsString(obj, "garrison_site", "OUTPOST"));
                if (site == null) site = AbyssalGarrisonSite.OUTPOST;
                members.add(new AbyssalFleetMemberSpec(role, null, hull, site, flagshipCandidate, required, minDiff));
            }
        }
        if (members.isEmpty()) return null;
        return new AbyssalFleetTemplate(id, formation, allowHandover, ffSpec, members);
    }

    private static AbyssalFriendlyFireSpec parseFriendlyFire(JsonObject root) {
        if (!root.has("friendly_fire_override") || root.get("friendly_fire_override").isJsonNull()) {
            return AbyssalFriendlyFireSpec.INHERIT;
        }
        JsonElement elem = root.get("friendly_fire_override");
        if (elem.isJsonPrimitive()) {
            AbyssalFriendlyFireMode mode = AbyssalFriendlyFireMode.tryParse(elem.getAsString());
            return mode == null ? AbyssalFriendlyFireSpec.INHERIT
                    : new AbyssalFriendlyFireSpec(mode, AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER);
        }
        if (elem.isJsonObject()) {
            JsonObject obj = elem.getAsJsonObject();
            AbyssalFriendlyFireMode mode = AbyssalFriendlyFireMode.tryParse(GsonHelper.getAsString(obj, "mode", "INHERIT"));
            float mult = obj.has("damage_multiplier")
                    ? GsonHelper.getAsFloat(obj, "damage_multiplier")
                    : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
            return new AbyssalFriendlyFireSpec(mode == null ? AbyssalFriendlyFireMode.INHERIT : mode, mult);
        }
        return AbyssalFriendlyFireSpec.INHERIT;
    }
}
