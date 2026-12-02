package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端舰装逻辑挂点布局数据包加载器：读取 data/<ns>/piranport/rigging_mounts/*.json，支持船型/舰种/单舰三级覆写。
public final class RiggingMountDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/rigging_mounts";
    private static final Gson GSON = new GsonBuilder().create();

    public RiggingMountDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        RiggingMountLayout.DataSnapshot snapshot = parseAll(objects);
        RiggingMountLayout.replaceDataLayouts(snapshot);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "rigging_mounts",
                "sizes", snapshot.sizeLayouts().size(),
                "types", snapshot.typeLayouts().size(),
                "ships", snapshot.shipLayouts().size());
    }

    public static RiggingMountLayout.DataSnapshot parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) return RiggingMountLayout.DataSnapshot.EMPTY;
        Map<ShipSize, List<RiggingMountSlot>> sizes = new EnumMap<>(ShipSize.class);
        Map<ShipType, List<RiggingMountSlot>> types = new EnumMap<>(ShipType.class);
        Map<ResourceLocation, List<RiggingMountSlot>> ships = new LinkedHashMap<>();
        Map<ShipSize, Float> scales = new EnumMap<>(ShipSize.class);

        List<Map.Entry<ResourceLocation, JsonElement>> sorted = new ArrayList<>(objects.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (var entry : sorted) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (id == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping non-object rigging mount layout {}", id);
                continue;
            }
            try {
                JsonObject obj = element.getAsJsonObject();
                String scope = GsonHelper.getAsString(obj, "scope").trim().toLowerCase(Locale.ROOT);
                String target = GsonHelper.getAsString(obj, "target").trim();
                List<RiggingMountSlot> slots = parseSlots(id, obj);
                if (slots == null || slots.isEmpty()) continue;

                switch (scope) {
                    case "size" -> {
                        ShipSize size = parseShipSize(target);
                        if (size == null) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping mount layout {}: unknown ship size {}", id, target);
                            continue;
                        }
                        sizes.put(size, slots);
                        if (obj.has("scale")) {
                            float scale = GsonHelper.getAsFloat(obj, "scale");
                            if (Float.isFinite(scale) && scale > 0.0F) {
                                scales.put(size, scale);
                            }
                        }
                    }
                    case "type" -> {
                        ShipType type = ShipDataLoader.parseShipType(target);
                        if (type == null) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping mount layout {}: unknown ship type {}", id, target);
                            continue;
                        }
                        types.put(type, slots);
                    }
                    case "ship" -> {
                        ResourceLocation shipId = ResourceLocation.tryParse(target);
                        if (shipId == null) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping mount layout {}: invalid ship id {}", id, target);
                            continue;
                        }
                        ships.put(shipId, slots);
                    }
                    default -> ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping mount layout {}: unknown scope {}", id, scope);
                }
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Failed to parse rigging mount layout {}: {}", id, ex.getMessage());
            }
        }
        return new RiggingMountLayout.DataSnapshot(sizes, types, ships, scales);
    }

    private static @Nullable List<RiggingMountSlot> parseSlots(ResourceLocation id, JsonObject obj) {
        if (!obj.has("slots") || !obj.get("slots").isJsonArray()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping mount layout {}: missing slots array", id);
            return null;
        }
        JsonArray arr = obj.getAsJsonArray("slots");
        List<RiggingMountSlot> slots = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject s = el.getAsJsonObject();
            slots.add(new RiggingMountSlot(
                    GsonHelper.getAsInt(s, "slot"),
                    GsonHelper.getAsString(s, "bone"),
                    GsonHelper.getAsDouble(s, "x"),
                    GsonHelper.getAsDouble(s, "y"),
                    GsonHelper.getAsDouble(s, "z"),
                    GsonHelper.getAsFloat(s, "yaw_offset", 0.0F),
                    GsonHelper.getAsFloat(s, "pitch_offset", 0.0F),
                    GsonHelper.getAsFloat(s, "min_yaw", -110.0F),
                    GsonHelper.getAsFloat(s, "max_yaw", 110.0F),
                    GsonHelper.getAsFloat(s, "min_pitch", -35.0F),
                    GsonHelper.getAsFloat(s, "max_pitch", 45.0F),
                    GsonHelper.getAsDouble(s, "muzzle_forward", 0.55)));
        }
        return List.copyOf(slots);
    }

    private static @Nullable ShipSize parseShipSize(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ShipSize size : ShipSize.values()) {
            if (size.path().equals(norm) || size.name().equalsIgnoreCase(norm)) {
                return size;
            }
        }
        return null;
    }
}
