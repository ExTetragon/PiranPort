package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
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

// 服务端深海敌舰与演习标靶规格加载器：读取 data/<ns>/piranport/abyssal_ships/*.json 并原子替换 AbyssalShipSpecCatalog。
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
            double maxHealth = GsonHelper.getAsDouble(obj, "max_health");
            double armor = GsonHelper.getAsDouble(obj, "armor", 0.0);
            double armorToughness = GsonHelper.getAsDouble(obj, "armor_toughness", 0.0);
            double cruiseSpeed = GsonHelper.getAsDouble(obj, "cruise_speed", 0.10);
            double sightRange = GsonHelper.getAsDouble(obj, "sight_range", 0.0);
            double minEngageRange = GsonHelper.getAsDouble(obj, "min_engage_range", 0.0);
            double maxEngageRange = GsonHelper.getAsDouble(obj, "max_engage_range", 0.0);
            int fireIntervalTicks = GsonHelper.getAsInt(obj, "fire_interval_ticks", 0);
            int telegraphTicks = GsonHelper.getAsInt(obj, "telegraph_ticks", 0);
            int volleySize = GsonHelper.getAsInt(obj, "volley_size", 0);
            int volleyStaggerTicks = GsonHelper.getAsInt(obj, "volley_stagger_ticks", 0);
            float shellDamage = GsonHelper.getAsFloat(obj, "shell_damage", 0.0F);
            float shellSpeed = GsonHelper.getAsFloat(obj, "shell_speed", 0.0F);
            float shellGravity = GsonHelper.getAsFloat(obj, "shell_gravity", 0.0F);
            float shellSplashRadius = GsonHelper.getAsFloat(obj, "shell_splash_radius", 0.0F);
            String specKey = GsonHelper.getAsString(obj, "id", id.getPath());
            return new AbyssalShipSpec(specKey, maxHealth, armor, armorToughness, cruiseSpeed,
                    sightRange, minEngageRange, maxEngageRange,
                    fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                    shellDamage, shellSpeed, shellGravity, shellSplashRadius);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "abyssal_ship", id, "error", ex.getMessage());
            return null;
        }
    }
}
