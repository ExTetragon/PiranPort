package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ChanceDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ForeignRawOreSpec;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ItemDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.Requirements;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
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

// 数据驱动远征航线加载器：读取 data/<ns>/piranport/expeditions/*.json 并原子替换 ExpeditionCatalog。
public final class ExpeditionDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/expeditions";
    private static final Gson GSON = new GsonBuilder().create();

    public ExpeditionDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, ExpeditionRouteDefinition> loaded = new LinkedHashMap<>();
        int skipped = 0;
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                if (!entry.getValue().isJsonObject()) {
                    skipped++;
                    continue;
                }
                ExpeditionRouteDefinition def = parseDefinition(fileId, entry.getValue().getAsJsonObject());
                loaded.put(def.id(), def);
            } catch (Exception ex) {
                skipped++;
                ModLog.warn(ModLog.Event.DATA_CATALOG,
                        "catalog", "expeditions",
                        "id", fileId.toString(),
                        "error", ex.getMessage());
            }
        }
        ExpeditionCatalog.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG,
                "catalog", "expeditions",
                "loaded", loaded.size(),
                "skipped", skipped);
    }

    public static ExpeditionRouteDefinition parseDefinition(ResourceLocation fileId, JsonObject root) {
        ResourceLocation id = fileId;
        if (root.has("id")) {
            ResourceLocation parsed = ResourceLocation.tryParse(GsonHelper.getAsString(root, "id"));
            if (parsed != null) id = parsed;
        }
        String code = GsonHelper.getAsString(root, "code", id.getPath().replace('_', '-'));
        int sortOrder = GsonHelper.getAsInt(root, "sort_order", 100);
        String titleKey = GsonHelper.getAsString(root, "title_key", "expedition." + id.getNamespace() + "." + id.getPath() + ".title");
        String descKey = GsonHelper.getAsString(root, "desc_key", "expedition." + id.getNamespace() + "." + id.getPath() + ".desc");
        int durationSeconds = Math.max(1, GsonHelper.getAsInt(root, "duration_seconds", 60));
        int fuelCostMb = Math.max(0, GsonHelper.getAsInt(root, "fuel_cost_mb", 0));
        int ammoPointsCost = Math.max(0, GsonHelper.getAsInt(root, "ammo_points_cost", 0));
        int proficiencyGain = Math.max(0, GsonHelper.getAsInt(root, "proficiency_gain", 1));
        boolean requireAbyssalWill = GsonHelper.getAsBoolean(root, "require_abyssal_will", false);
        List<String> tags = parseStringList(root, "tags");
        Requirements req = parseRequirements(root.has("requirements") ? GsonHelper.getAsJsonObject(root, "requirements") : null);
        Set<ShipType> bonusShipTypes = parseShipTypeSet(root, "bonus_ship_types");
        Set<ResourceLocation> bonusTactics = parseIdSet(root, "bonus_tactics");
        int crudeMb = Math.max(0, GsonHelper.getAsInt(root, "guaranteed_crude_oil_mb", 0));
        List<ItemDrop> guaranteedItems = parseItemDrops(root, "guaranteed_items");
        List<ChanceDrop> bonusDrops = parseChanceDrops(root, "bonus_drops");
        ForeignRawOreSpec foreign = root.has("foreign_raw_ore") && root.get("foreign_raw_ore").isJsonObject()
                ? parseForeignRawOre(root.getAsJsonObject("foreign_raw_ore")) : null;
        return new ExpeditionRouteDefinition(
                id, code, sortOrder, titleKey, descKey, durationSeconds, fuelCostMb, ammoPointsCost,
                proficiencyGain, requireAbyssalWill, tags, req, bonusShipTypes, bonusTactics,
                crudeMb, guaranteedItems, bonusDrops, foreign);
    }

    private static Requirements parseRequirements(@Nullable JsonObject obj) {
        if (obj == null) {
            return new Requirements(1, 0, 0, 0, 0, List.of(), 0, 0);
        }
        int minShips = Math.max(1, GsonHelper.getAsInt(obj, "min_ships", 1));
        int minSmall = Math.max(0, GsonHelper.getAsInt(obj, "min_small", 0));
        int minMedium = Math.max(0, GsonHelper.getAsInt(obj, "min_medium", 0));
        int minLarge = Math.max(0, GsonHelper.getAsInt(obj, "min_large", 0));
        int minMediumOrLarge = Math.max(0, GsonHelper.getAsInt(obj, "min_medium_or_large", 0));
        int minWeapons = Math.max(0, GsonHelper.getAsInt(obj, "min_weapons", 0));
        int minArmor = Math.max(0, GsonHelper.getAsInt(obj, "min_armor", 0));
        List<Set<ShipType>> anyOfGroups = new ArrayList<>();
        if (obj.has("required_any_of_types")) {
            JsonArray arr = GsonHelper.getAsJsonArray(obj, "required_any_of_types");
            for (JsonElement elem : arr) {
                JsonArray groupArr = GsonHelper.convertToJsonArray(elem, "required_any_of_types[]");
                Set<ShipType> group = EnumSet.noneOf(ShipType.class);
                for (JsonElement typeElem : groupArr) {
                    group.add(parseShipType(typeElem.getAsString()));
                }
                if (!group.isEmpty()) anyOfGroups.add(group);
            }
        }
        return new Requirements(minShips, minSmall, minMedium, minLarge, minMediumOrLarge, anyOfGroups, minWeapons, minArmor);
    }

    private static ForeignRawOreSpec parseForeignRawOre(JsonObject obj) {
        int slots = Math.max(1, GsonHelper.getAsInt(obj, "slots", 1));
        int minCount = Math.max(1, GsonHelper.getAsInt(obj, "min", 1));
        int maxCount = Math.max(minCount, GsonHelper.getAsInt(obj, "max", minCount));
        List<String> materials = parseStringList(obj, "materials");
        List<ItemDrop> half = parseItemDrops(obj, "half_fallback");
        List<ItemDrop> full = parseItemDrops(obj, "full_fallback");
        return new ForeignRawOreSpec(slots, minCount, maxCount, materials, full, half);
    }

    private static List<ItemDrop> parseItemDrops(JsonObject obj, String field) {
        if (!obj.has(field)) return List.of();
        JsonArray arr = GsonHelper.getAsJsonArray(obj, field);
        List<ItemDrop> out = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            JsonObject o = GsonHelper.convertToJsonObject(arr.get(i), field + "[" + i + "]");
            ResourceLocation itemId = requireId(GsonHelper.getAsString(o, "item"), field + ".item");
            int min = Math.max(1, GsonHelper.getAsInt(o, "min", 1));
            int max = Math.max(min, GsonHelper.getAsInt(o, "max", min));
            out.add(new ItemDrop(itemId, min, max));
        }
        return out;
    }

    private static List<ChanceDrop> parseChanceDrops(JsonObject obj, String field) {
        if (!obj.has(field)) return List.of();
        JsonArray arr = GsonHelper.getAsJsonArray(obj, field);
        List<ChanceDrop> out = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            JsonObject o = GsonHelper.convertToJsonObject(arr.get(i), field + "[" + i + "]");
            String pool = GsonHelper.getAsString(o, "pool", "item");
            double chance = Math.clamp(GsonHelper.getAsDouble(o, "chance", 0.0), 0.0, 1.0);
            ResourceLocation itemId = o.has("item") ? requireId(GsonHelper.getAsString(o, "item"), field + ".item") : null;
            int min = Math.max(1, GsonHelper.getAsInt(o, "min", 1));
            int max = Math.max(min, GsonHelper.getAsInt(o, "max", min));
            ChanceDrop drop = new ChanceDrop(itemId, min, max, chance, pool);
            drop.isBlueprintPool(); // validate poolKind eagerly
            out.add(drop);
        }
        return out;
    }

    private static List<String> parseStringList(JsonObject obj, String field) {
        if (!obj.has(field)) return List.of();
        JsonArray arr = GsonHelper.getAsJsonArray(obj, field);
        List<String> out = new ArrayList<>(arr.size());
        for (JsonElement elem : arr) {
            String s = elem.getAsString().trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static Set<ShipType> parseShipTypeSet(JsonObject obj, String field) {
        if (!obj.has(field)) return Set.of();
        JsonArray arr = GsonHelper.getAsJsonArray(obj, field);
        Set<ShipType> out = EnumSet.noneOf(ShipType.class);
        for (JsonElement elem : arr) {
            out.add(parseShipType(elem.getAsString()));
        }
        return out;
    }

    private static Set<ResourceLocation> parseIdSet(JsonObject obj, String field) {
        if (!obj.has(field)) return Set.of();
        JsonArray arr = GsonHelper.getAsJsonArray(obj, field);
        Set<ResourceLocation> out = new LinkedHashSet<>();
        for (JsonElement elem : arr) {
            out.add(requireId(elem.getAsString(), field));
        }
        return out;
    }

    private static ShipType parseShipType(String raw) {
        String norm = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        ResourceLocation id = norm.contains(":")
                ? ResourceLocation.tryParse(norm)
                : ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, norm.startsWith("ship/") ? norm : "ship/" + norm);
        ShipType type = id == null ? null : ShipType.byId(id);
        if (type == null) throw new IllegalArgumentException("Unknown ship type: " + raw);
        return type;
    }

    private static ResourceLocation requireId(String raw, String field) {
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) throw new IllegalArgumentException("Invalid ResourceLocation for " + field + ": " + raw);
        return parsed;
    }
}
