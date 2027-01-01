package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition.IngredientSpec;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeValidator;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端港务分选精炼台白名单配方加载器：读取 data/<ns>/piranport/port_refinery/*.json。
public final class PortRefineryDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/port_refinery";

    private record InDto(@Nullable ResourceLocation item, @Nullable String tag, int count) {}
    private record OutDto(ResourceLocation item, int count) {}
    private record RootDto(List<InDto> inputs, OutDto output, @Nullable ResourceLocation nuggetItem,
                           @Nullable String nuggetTag, int baseTicks, int fuelCostMb, boolean allowBonusYield) {}

    private static final Codec<InDto> IN_CODEC = RecordCodec.builder(InDto.class)
            .nullable("item", "tag").defaultValue("count", 1).build();
    private static final Codec<OutDto> OUT_CODEC = RecordCodec.builder(OutDto.class)
            .defaultValue("count", 1).build();
    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .codec("inputs", IN_CODEC.listOf(1, RecordStreamCodec.DEFAULT_MAX_COLLECTION)).codec("output", OUT_CODEC)
            .nullable("nuggetItem", "nuggetTag")
            .defaultValue("baseTicks", 20).defaultValue("fuelCostMb", 0).defaultValue("allowBonusYield", false)
            .build();

    public PortRefineryDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, PortRefineryRecipeDefinition> loaded = CodecDataLoader.parseIdMap(
                "port_refinery", objects, PortRefineryDataLoader::parse, PortRefineryRecipeDefinition::id, false);
        var validated = PortRefineryRecipeValidator.validate(loaded);
        for (var rej : validated.rejected()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", "port_refinery",
                    "rejected", rej.id(), "reason", rej.reason());
        }
        if (validated.accepted().size() > RecordStreamCodec.DEFAULT_MAX_COLLECTION) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", "port_refinery",
                    "reason", "too many recipes to sync", "count", validated.accepted().size());
            return;
        }
        PortRefineryCatalog.replaceAll(validated.accepted());
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "port_refinery",
                "loaded", validated.accepted().size(), "rejected", validated.rejected().size());
    }

    public static PortRefineryRecipeDefinition parse(ResourceLocation fileId, JsonObject root) {
        RootDto d = CodecDataLoader.decode(ROOT_CODEC, root);
        List<IngredientSpec> inputs = d.inputs.stream().map(io -> {
            int count = Math.max(1, io.count);
            if (io.item != null) return new IngredientSpec(io.item, null, count);
            if (io.tag != null) {
                String tagId = io.tag.trim();
                if (tagId.startsWith("#")) tagId = tagId.substring(1);
                if (ResourceLocation.tryParse(tagId) == null) throw new IllegalArgumentException("Invalid input tag in " + fileId);
                return new IngredientSpec(null, checkedTag(tagId), count);
            }
            throw new IllegalArgumentException("Input missing item/tag in " + fileId);
        }).toList();
        return new PortRefineryRecipeDefinition(fileId, inputs, d.output.item, Math.max(1, d.output.count),
                d.nuggetItem, d.nuggetTag != null ? checkedTag(d.nuggetTag.trim()) : null,
                Math.max(1, d.baseTicks), Math.max(0, d.fuelCostMb), d.allowBonusYield);
    }

    private static String checkedTag(String tag) {
        if (tag.length() > RecordStreamCodec.DEFAULT_MAX_STRING) {
            throw new IllegalArgumentException("Refinery tag exceeds sync limit of " + RecordStreamCodec.DEFAULT_MAX_STRING);
        }
        return tag;
    }
}
