package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端单核核心战术数据包加载器：读取 data/<ns>/piranport/core_tactics/*.json，热重载原子切换目录。
public final class CoreTacticDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/core_tactics";

    private static final Codec<CoreTacticDefinition.ItemCost> COST_CODEC =
            RecordCodec.builder(CoreTacticDefinition.ItemCost.class)
                    .key("itemId", "item").defaultValue("count", 1).build();

    private record Dto(@Nullable ResourceLocation id, @Nullable String category,
                       @Nullable String titleKey, @Nullable String summaryKey,
                       @Nullable String triggerKey, @Nullable String descKey,
                       int sortOrder, List<CoreTacticDefinition.ItemCost> enrollCosts,
                       Map<String, Double> effects) {}

    private static final Codec<Dto> CODEC = RecordCodec.builder(Dto.class)
            .nullable("id", "category", "titleKey", "summaryKey", "triggerKey", "descKey")
            .defaultValue("sortOrder", 100)
            .codec("enrollCosts", COST_CODEC.listOf())
            .defaultEmptyCollections()
            .build();

    public CoreTacticDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        if (objects == null || objects.isEmpty()) {
            NpcCatalog.replaceCoreTactics(Map.of());
            ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "core_tactics", "count", 0);
            return;
        }
        Map<ResourceLocation, CoreTacticDefinition> parsed = parseAll(objects);
        if (parsed.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG,
                    "catalog", DIRECTORY, "reason", "All core tactics invalid, keeping previous catalog");
            return;
        }
        NpcCatalog.replaceCoreTactics(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "core_tactics", "count", parsed.size());
    }

    public static Map<ResourceLocation, CoreTacticDefinition> parseAll(Map<ResourceLocation, JsonElement> objects) {
        return CodecDataLoader.parseIdMap("core_tactics", objects, CoreTacticDataLoader::parseTactic, CoreTacticDefinition::id, false);
    }

    public static CoreTacticDefinition parseTactic(ResourceLocation fileId, JsonObject obj) {
        Dto d = CodecDataLoader.decode(CODEC, obj);
        ResourceLocation id = d.id != null ? d.id : fileId;
        var category = CoreTacticDefinition.Category.tryParse(d.category != null ? d.category : "combat")
                .orElse(CoreTacticDefinition.Category.COMBAT);
        String base = "tactic.piranport." + id.getPath();
        return new CoreTacticDefinition(id, category,
                d.titleKey != null ? d.titleKey : base,
                d.summaryKey != null ? d.summaryKey : base + ".summary",
                d.triggerKey != null ? d.triggerKey : base + ".trigger",
                d.descKey != null ? d.descKey : base + ".desc",
                d.sortOrder, d.enrollCosts, d.effects);
    }
}
