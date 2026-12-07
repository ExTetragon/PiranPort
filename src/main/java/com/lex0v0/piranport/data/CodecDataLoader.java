package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 统一数据目录 JSON 重载加载器与 Codec 解码工具：收口 GSON、有序遍历、异常隔离告警与空目录回退策略。
public final class CodecDataLoader extends SimpleJsonResourceReloadListener {
    public static final Gson GSON = new GsonBuilder().create();

    private final Consumer<Map<ResourceLocation, JsonElement>> applier;

    private CodecDataLoader(String directory, Consumer<Map<ResourceLocation, JsonElement>> applier) {
        super(GSON, directory);
        this.applier = applier;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        applier.accept(objects == null ? Map.of() : objects);
    }

    public static CodecDataLoader ofCustom(String directory, Consumer<Map<ResourceLocation, JsonElement>> applier) {
        return new CodecDataLoader(directory, applier);
    }

    public static <K, T> CodecDataLoader ofMap(
            String directory,
            String catalogName,
            BiFunction<ResourceLocation, JsonObject, @Nullable T> parser,
            Function<T, K> keyFn,
            Consumer<Map<K, T>> replacer,
            @Nullable Runnable onEmptyFallback) {
        return new CodecDataLoader(directory, objects -> {
            Map<K, T> loaded = parseKeyedMap(catalogName, objects, parser, keyFn, false);
            if (loaded.isEmpty() && onEmptyFallback != null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", directory, "reason", "empty, using fallback");
                onEmptyFallback.run();
            } else {
                replacer.accept(loaded);
            }
            ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", catalogName, "count", loaded.size());
        });
    }

    public static <T> CodecDataLoader ofIdMap(
            String directory,
            String catalogName,
            BiFunction<ResourceLocation, JsonObject, @Nullable T> parser,
            Function<T, ResourceLocation> keyFn,
            Consumer<Map<ResourceLocation, T>> replacer) {
        return ofMap(directory, catalogName, parser, keyFn, replacer, null);
    }

    public static <T> T decode(Codec<T> codec, JsonElement element) {
        return codec.parse(JsonOps.INSTANCE, element).getOrThrow(IllegalArgumentException::new);
    }

    public static <T> @Nullable T decodeOptional(Codec<T> codec, JsonObject parent, String key) {
        if (!parent.has(key) || parent.get(key).isJsonNull()) return null;
        return decode(codec, parent.get(key));
    }

    public static void forEachObject(
            String catalogName,
            Map<ResourceLocation, JsonElement> objects,
            boolean sorted,
            BiConsumer<ResourceLocation, JsonObject> consumer) {
        if (objects == null || objects.isEmpty()) return;
        Iterable<Map.Entry<ResourceLocation, JsonElement>> iter;
        if (sorted) {
            List<Map.Entry<ResourceLocation, JsonElement>> list = new ArrayList<>(objects.entrySet());
            list.sort(Comparator.comparing(e -> e.getKey().toString()));
            iter = list;
        } else {
            iter = objects.entrySet();
        }
        for (var entry : iter) {
            ResourceLocation id = entry.getKey();
            JsonElement el = entry.getValue();
            if (id == null || el == null || !el.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", catalogName, "id", String.valueOf(id), "error", "non-object json");
                continue;
            }
            try {
                consumer.accept(id, el.getAsJsonObject());
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", catalogName, "id", id.toString(), "error", ex.getMessage());
            }
        }
    }

    public static <K, T> Map<K, T> parseKeyedMap(
            String catalogName,
            Map<ResourceLocation, JsonElement> objects,
            BiFunction<ResourceLocation, JsonObject, @Nullable T> parser,
            Function<T, K> keyFn,
            boolean sorted) {
        Map<K, T> out = new LinkedHashMap<>();
        forEachObject(catalogName, objects, sorted, (id, obj) -> {
            T parsed = parser.apply(id, obj);
            if (parsed != null) {
                out.put(keyFn.apply(parsed), parsed);
            }
        });
        return out;
    }

    public static <T> Map<ResourceLocation, T> parseIdMap(
            String catalogName,
            Map<ResourceLocation, JsonElement> objects,
            BiFunction<ResourceLocation, JsonObject, @Nullable T> parser,
            Function<T, ResourceLocation> keyFn,
            boolean sorted) {
        return parseKeyedMap(catalogName, objects, parser, keyFn, sorted);
    }

    public static <T> List<T> parseList(
            String catalogName,
            Map<ResourceLocation, JsonElement> objects,
            BiFunction<ResourceLocation, JsonObject, @Nullable T> parser,
            boolean sorted) {
        List<T> out = new ArrayList<>();
        forEachObject(catalogName, objects, sorted, (id, obj) -> {
            T parsed = parser.apply(id, obj);
            if (parsed != null) {
                out.add(parsed);
            }
        });
        return out;
    }

    public static ResourceLocation parseIdOrDefault(JsonObject obj, String key, ResourceLocation fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        String raw = obj.get(key).getAsString();
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) throw new IllegalArgumentException("Invalid ResourceLocation for " + key + ": " + raw);
        return parsed;
    }
}
