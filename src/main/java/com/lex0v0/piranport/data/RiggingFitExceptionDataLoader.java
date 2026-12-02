package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端配装特许例外加载器：读取 data/<ns>/piranport/rigging_fit_exceptions/*.json 并原子替换 RiggingFitExceptions。
public final class RiggingFitExceptionDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/rigging_fit_exceptions";
    private static final Gson GSON = new GsonBuilder().create();

    public RiggingFitExceptionDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<RiggingFitExceptions.Rule> rules = parseAll(objects);
        RiggingFitExceptions.replaceAll(rules);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "rigging_fit_exceptions", "count", rules.size());
    }

    public static List<RiggingFitExceptions.Rule> parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) return List.of();
        List<Map.Entry<ResourceLocation, JsonElement>> sorted = new ArrayList<>(objects.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));
        List<RiggingFitExceptions.Rule> out = new ArrayList<>();
        for (var entry : sorted) {
            ResourceLocation fileId = entry.getKey();
            JsonElement element = entry.getValue();
            if (fileId == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "non-object json");
                continue;
            }
            JsonObject root = element.getAsJsonObject();
            if (root.has("rules") && root.get("rules").isJsonArray()) {
                JsonArray arr = root.getAsJsonArray("rules");
                for (int i = 0; i < arr.size(); i++) {
                    JsonElement item = arr.get(i);
                    if (!item.isJsonObject()) continue;
                    RiggingFitExceptions.Rule rule = parseRule(fileId, item.getAsJsonObject());
                    if (rule != null) out.add(rule);
                }
            } else if (root.has("action")) {
                RiggingFitExceptions.Rule rule = parseRule(fileId, root);
                if (rule != null) out.add(rule);
            }
        }
        return List.copyOf(out);
    }

    private static @Nullable RiggingFitExceptions.Rule parseRule(ResourceLocation fileId, JsonObject obj) {
        try {
            String actionRaw = GsonHelper.getAsString(obj, "action").trim().toLowerCase(Locale.ROOT);
            RiggingFitEvaluator.ModelException action = switch (actionRaw) {
                case "allow" -> RiggingFitEvaluator.ModelException.ALLOW;
                case "forbid" -> RiggingFitEvaluator.ModelException.FORBID;
                default -> null;
            };
            if (action == null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "invalid action " + actionRaw);
                return null;
            }

            RiggingFitExceptions.Scope scope;
            ResourceLocation shipId = null;
            ShipType shipType = null;
            if (obj.has("ship")) {
                scope = RiggingFitExceptions.Scope.SHIP;
                shipId = ResourceLocation.tryParse(GsonHelper.getAsString(obj, "ship"));
                if (shipId == null) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "invalid ship id");
                    return null;
                }
            } else if (obj.has("ship_type")) {
                scope = RiggingFitExceptions.Scope.SHIP_TYPE;
                shipType = ShipDataLoader.parseShipType(GsonHelper.getAsString(obj, "ship_type"));
                if (shipType == null) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "unknown ship_type");
                    return null;
                }
            } else {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "missing ship or ship_type");
                return null;
            }

            RiggingFitExceptions.TargetKind targetKind;
            ResourceLocation equipmentId = null;
            EquipmentCategory category = null;
            if (obj.has("equipment")) {
                targetKind = RiggingFitExceptions.TargetKind.EQUIPMENT;
                equipmentId = ResourceLocation.tryParse(GsonHelper.getAsString(obj, "equipment"));
                if (equipmentId == null) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "invalid equipment id");
                    return null;
                }
            } else if (obj.has("category")) {
                targetKind = RiggingFitExceptions.TargetKind.CATEGORY;
                category = parseCategory(GsonHelper.getAsString(obj, "category"));
                if (category == null) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "unknown equipment category");
                    return null;
                }
            } else {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "reason", "missing equipment or category");
                return null;
            }

            return new RiggingFitExceptions.Rule(scope, shipId, shipType, targetKind, equipmentId, category, action);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "error", ex.getMessage());
            return null;
        }
    }

    private static @Nullable EquipmentCategory parseCategory(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (EquipmentCategory cat : EquipmentCategory.values()) {
            if (cat.path().equals(norm) || cat.name().equalsIgnoreCase(norm)) {
                return cat;
            }
        }
        return null;
    }
}
