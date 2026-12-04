package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalKillRewardTier;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipIdentity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipVisual;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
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
import org.jetbrains.annotations.Nullable;

// 服务端深海具体型号与演习标靶规格加载器：读取 data/<ns>/piranport/abyssal_ships/*.json（兼容 v2 结构化与扁平写法）并原子替换 AbyssalShipSpecCatalog。
public final class AbyssalShipDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/abyssal_ships";
    private static final Gson GSON = new GsonBuilder().create();

    public AbyssalShipDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, AbyssalShipSpec> loaded = parseAll(objects);
        if (loaded.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", DIRECTORY, "reason", "empty, keeping builtins");
            AbyssalShipSpecCatalog.resetToBuiltins();
            return;
        }
        AbyssalShipSpecCatalog.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "abyssal_ships", "count", loaded.size());
    }

    public static Map<ResourceLocation, AbyssalShipSpec> parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) return Map.of();
        List<Map.Entry<ResourceLocation, JsonElement>> sorted = new ArrayList<>(objects.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));
        Map<ResourceLocation, AbyssalShipSpec> out = new LinkedHashMap<>();
        for (var entry : sorted) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (id == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "abyssal_ship", id, "reason", "non-object json");
                continue;
            }
            AbyssalShipSpec spec = parseSpec(id, element.getAsJsonObject());
            if (spec != null) {
                out.put(id, spec);
            }
        }
        return Map.copyOf(out);
    }

    public static @Nullable AbyssalShipSpec parseSpec(ResourceLocation id, JsonObject obj) {
        try {
            AbyssalShipSpec builtin = AbyssalShipSpecCatalog.BUILTINS.get(id);
            String specKey = GsonHelper.getAsString(obj, "id", id.getPath());

            JsonObject hullObj = obj.has("hull") && obj.get("hull").isJsonObject()
                    ? obj.getAsJsonObject("hull") : obj;
            JsonObject combatObj = obj.has("combat") && obj.get("combat").isJsonObject()
                    ? obj.getAsJsonObject("combat") : obj;

            double maxHealth = GsonHelper.getAsDouble(hullObj, "max_health");
            double armor = GsonHelper.getAsDouble(hullObj, "armor", 0.0);
            double armorToughness = GsonHelper.getAsDouble(hullObj, "armor_toughness", 0.0);
            double defaultKb = builtin != null ? builtin.knockbackResistance() : 0.5;
            double knockbackRes = GsonHelper.getAsDouble(hullObj, "knockback_resistance", defaultKb);
            double cruiseSpeed = GsonHelper.getAsDouble(hullObj, "cruise_speed", 0.10);
            double sightRange = GsonHelper.getAsDouble(hullObj, "sight_range", 0.0);

            double minEngageRange = GsonHelper.getAsDouble(combatObj, "min_engage_range", 0.0);
            double maxEngageRange = GsonHelper.getAsDouble(combatObj, "max_engage_range", 0.0);
            int fireIntervalTicks = GsonHelper.getAsInt(combatObj, "fire_interval_ticks", 0);
            int telegraphTicks = GsonHelper.getAsInt(combatObj, "telegraph_ticks", 0);
            int volleySize = GsonHelper.getAsInt(combatObj, "volley_size", 0);
            int volleyStaggerTicks = GsonHelper.getAsInt(combatObj, "volley_stagger_ticks", 0);
            float shellDamage = GsonHelper.getAsFloat(combatObj, "shell_damage", 0.0F);
            float shellSpeed = GsonHelper.getAsFloat(combatObj, "shell_speed", 0.0F);
            float shellGravity = GsonHelper.getAsFloat(combatObj, "shell_gravity", 0.0F);
            float shellSplashRadius = GsonHelper.getAsFloat(combatObj, "shell_splash_radius", 0.0F);

            AbyssalShipIdentity identity = parseIdentity(id, specKey, obj, builtin);
            AbyssalShipVisual visual = parseVisual(obj);

            return new AbyssalShipSpec(
                    specKey,
                    maxHealth, armor, armorToughness, knockbackRes, cruiseSpeed, sightRange,
                    minEngageRange, maxEngageRange,
                    fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                    shellDamage, shellSpeed, shellGravity, shellSplashRadius,
                    identity, visual);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "abyssal_ship", id, "error", ex.getMessage());
            return null;
        }
    }

    private static AbyssalShipIdentity parseIdentity(ResourceLocation id, String specKey,
                                                     JsonObject root, @Nullable AbyssalShipSpec builtin) {
        JsonObject idObj = root.has("identity") && root.get("identity").isJsonObject()
                ? root.getAsJsonObject("identity") : null;
        AbyssalHullClass defaultHull = builtin != null
                ? builtin.hullClass() : AbyssalHullClass.fromLegacySpecId(specKey);
        int defaultXp = builtin != null ? builtin.identity().xpReward() : 20;

        if (idObj == null) {
            return AbyssalShipIdentity.defaultFor(defaultHull, specKey, defaultXp);
        }

        AbyssalHullClass hullClass = defaultHull;
        if (idObj.has("hull_class")) {
            AbyssalHullClass parsedHull = AbyssalHullClass.tryParse(GsonHelper.getAsString(idObj, "hull_class"));
            if (parsedHull == null) {
                throw new IllegalArgumentException("Unknown hull_class: " + idObj.get("hull_class"));
            }
            hullClass = parsedHull;
        }

        String modelCode = GsonHelper.getAsString(idObj, "model_code", specKey);

        AbyssalTier tier = AbyssalTier.TIER_1;
        if (idObj.has("tier")) {
            AbyssalTier parsedTier = AbyssalTier.tryParse(GsonHelper.getAsString(idObj, "tier"));
            if (parsedTier == null) {
                throw new IllegalArgumentException("Unknown tier: " + idObj.get("tier"));
            }
            tier = parsedTier;
        }

        String displayNameKey = GsonHelper.getAsString(idObj, "display_name_key", "");
        int xpReward = GsonHelper.getAsInt(idObj, "xp_reward", defaultXp);

        AbyssalKillRewardTier rewardTier = AbyssalKillRewardTier.defaultForHull(hullClass);
        if (idObj.has("kill_reward_tier")) {
            AbyssalKillRewardTier parsedReward = AbyssalKillRewardTier.tryParse(
                    GsonHelper.getAsString(idObj, "kill_reward_tier"));
            if (parsedReward == null) {
                throw new IllegalArgumentException("Unknown kill_reward_tier: " + idObj.get("kill_reward_tier"));
            }
            rewardTier = parsedReward;
        }

        ResourceLocation lootTable = parseOptionalResourceLocation(idObj, "loot_table");
        List<String> tags = parseStringList(idObj, "tags");
        return new AbyssalShipIdentity(hullClass, modelCode, tier, displayNameKey, xpReward, rewardTier, lootTable, tags);
    }

    private static AbyssalShipVisual parseVisual(JsonObject root) {
        if (!root.has("visual") || !root.get("visual").isJsonObject()) {
            return AbyssalShipVisual.INHERIT;
        }
        JsonObject visObj = root.getAsJsonObject("visual");
        ResourceLocation geoModel = parseOptionalResourceLocation(visObj, "geo_model");
        ResourceLocation texture = parseOptionalResourceLocation(visObj, "texture");
        ResourceLocation animation = parseOptionalResourceLocation(visObj, "animation");
        float renderScale = GsonHelper.getAsFloat(visObj, "render_scale", 1.0F);
        float shadowRadius = GsonHelper.getAsFloat(visObj, "shadow_radius", -1.0F);
        int chargingTint = visObj.has("charging_tint")
                ? AbyssalShipVisual.parseHexTint(GsonHelper.getAsString(visObj, "charging_tint"),
                AbyssalShipVisual.DEFAULT_CHARGING_TINT)
                : AbyssalShipVisual.DEFAULT_CHARGING_TINT;
        return new AbyssalShipVisual(geoModel, texture, animation, renderScale, shadowRadius, chargingTint);
    }

    private static @Nullable ResourceLocation parseOptionalResourceLocation(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return null;
        String raw = GsonHelper.getAsString(obj, key).trim();
        if (raw.isEmpty()) return null;
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) {
            throw new IllegalArgumentException("Invalid ResourceLocation for " + key + ": " + raw);
        }
        return parsed;
    }

    private static List<String> parseStringList(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) return List.of();
        JsonArray arr = obj.getAsJsonArray(key);
        List<String> list = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (el != null && el.isJsonPrimitive()) {
                String s = el.getAsString().trim();
                if (!s.isEmpty() && !list.contains(s)) {
                    list.add(s);
                }
            }
        }
        return List.copyOf(list);
    }
}
