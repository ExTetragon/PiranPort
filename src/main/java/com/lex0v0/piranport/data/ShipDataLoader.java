package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端舰船目录数据包加载器：读取 data/<ns>/piranport/ships/*.json 并原子替换 ShipDefinitions 活跃快照。
public final class ShipDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/ships";
    private static final Gson GSON = new GsonBuilder().create();

    public record OrderedShip(int order, ShipDefinition definition) {}

    public ShipDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<ShipDefinition> loaded = parseAll(objects);
        if (loaded.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "No valid ship definitions loaded from {}, keeping builtin defaults", DIRECTORY);
            ShipDefinitions.resetToBuiltins();
            return;
        }
        ShipDefinitions.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "ships", "count", loaded.size());
    }

    public static List<ShipDefinition> parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) return List.of();
        List<OrderedShip> parsed = new ArrayList<>(objects.size());
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (id == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping non-object ship definition {}", id);
                continue;
            }
            OrderedShip ship = parseShip(id, element.getAsJsonObject());
            if (ship != null) {
                parsed.add(ship);
            }
        }
        parsed.sort(Comparator.comparingInt(OrderedShip::order)
                .thenComparing(o -> o.definition().id().toString()));
        List<ShipDefinition> result = new ArrayList<>(parsed.size());
        for (OrderedShip item : parsed) {
            result.add(item.definition());
        }
        return List.copyOf(result);
    }

    public static @Nullable OrderedShip parseShip(ResourceLocation id, JsonObject obj) {
        try {
            ShipType type = parseShipType(GsonHelper.getAsString(obj, "ship_type"));
            if (type == null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping ship {}: unknown ship_type", id);
                return null;
            }
            ShipNationality nationality = parseNationality(
                    GsonHelper.getAsString(obj, "nationality", "other"));
            if (nationality == null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "ship", id, "reason", "unknown nationality");
                return null;
            }
            List<String> aliases = parseStringList(obj, "aliases");
            double durability = GsonHelper.getAsDouble(obj, "durability");
            double armor = GsonHelper.getAsDouble(obj, "armor");
            double speed;
            if (obj.has("speed")) {
                speed = GsonHelper.getAsDouble(obj, "speed");
            } else if (obj.has("reference_speed")) {
                speed = ShipDefinitions.speedFromReferenceKnots(GsonHelper.getAsDouble(obj, "reference_speed"));
            } else {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping ship {}: missing speed or reference_speed", id);
                return null;
            }
            if (!Double.isFinite(durability) || durability < 0.0
                    || !Double.isFinite(armor) || armor < 0.0
                    || !Double.isFinite(speed) || speed < 0.0) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping ship {}: negative or non-finite stats", id);
                return null;
            }
            NavalTier tier = NavalTier.T1;
            if (obj.has("tier")) {
                var parsedTier = NavalTier.tryParse(GsonHelper.getAsString(obj, "tier"));
                if (parsedTier.isEmpty()) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping ship {}: unknown tier", id);
                    return null;
                }
                tier = parsedTier.get();
            }
            int order = GsonHelper.getAsInt(obj, "order", Integer.MAX_VALUE);
            return new OrderedShip(order, new ShipDefinition(id, type, nationality, aliases, new ShipStats(durability, armor, speed), tier));
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Failed to parse ship {}: {}", id, ex.getMessage());
            return null;
        }
    }

    static @Nullable ShipNationality parseNationality(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        ShipNationality byPath = ShipNationality.byPath(norm);
        if (byPath != null) return byPath;
        for (ShipNationality nat : ShipNationality.values()) {
            if (nat.name().equalsIgnoreCase(norm)) return nat;
        }
        return null;
    }

    static @Nullable ShipType parseShipType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ShipType type : ShipType.values()) {
            if (type.path().equals(norm) || type.name().equalsIgnoreCase(norm)) {
                return type;
            }
        }
        return null;
    }

    static List<String> parseStringList(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) return List.of();
        JsonArray arr = obj.getAsJsonArray(key);
        Set<String> unique = new LinkedHashSet<>();
        for (JsonElement el : arr) {
            if (el.isJsonPrimitive()) {
                String val = el.getAsString();
                if (!val.isBlank()) unique.add(val);
            }
        }
        return List.copyOf(unique);
    }
}
