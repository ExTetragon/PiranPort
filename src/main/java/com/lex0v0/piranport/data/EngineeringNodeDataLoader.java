package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端工程局科技树节点数据包加载器：读取 data/<ns>/piranport/engineering_nodes/*.json，校验无环可达后原子切换活跃目录。
public final class EngineeringNodeDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/engineering_nodes";

    private record Dto(@Nullable ResourceLocation id, EngineeringBranch branch, int slotIndex,
                       @Nullable String titleKey, @Nullable String descKey, int maxLevel,
                       @Nullable List<Integer> levelCosts, List<ResourceLocation> prerequisites,
                       @Nullable Integer minBranchTotalLevel, Map<String, List<Double>> effects) {}

    private static final Codec<Dto> CODEC = RecordCodec.builder(Dto.class)
            .nullable("id", "titleKey", "descKey", "levelCosts", "minBranchTotalLevel")
            .defaultValue("maxLevel", 3)
            .defaultEmptyCollections()
            .build();

    public EngineeringNodeDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        if (objects == null || objects.isEmpty()) {
            NpcCatalog.replaceEngineeringNodes(Map.of());
            ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "engineering_nodes", "count", 0);
            return;
        }
        Map<ResourceLocation, EngineeringNodeDefinition> parsed = parseAll(objects);
        if (parsed.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG,
                    "catalog", DIRECTORY, "reason", "All nodes invalid, keeping previous catalog");
            return;
        }
        List<String> dagErrors = EngineeringTechMath.validateDag(parsed.values());
        if (!dagErrors.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG,
                    "catalog", DIRECTORY, "dagWarnings", dagErrors.size(), "details", String.join("; ", dagErrors));
        }
        NpcCatalog.replaceEngineeringNodes(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "engineering_nodes", "count", parsed.size());
    }

    public static Map<ResourceLocation, EngineeringNodeDefinition> parseAll(Map<ResourceLocation, JsonElement> objects) {
        return CodecDataLoader.parseIdMap("engineering_nodes", objects, EngineeringNodeDataLoader::parseNode, EngineeringNodeDefinition::id, false);
    }

    public static EngineeringNodeDefinition parseNode(ResourceLocation fileId, JsonObject obj) {
        Dto d = CodecDataLoader.decode(CODEC, obj);
        ResourceLocation id = d.id != null ? d.id : fileId;
        String defaultKey = "engineering.piranport.node." + id.getPath();
        return new EngineeringNodeDefinition(
                id, d.branch, d.slotIndex,
                d.titleKey != null ? d.titleKey : defaultKey,
                d.descKey != null ? d.descKey : defaultKey + ".desc",
                d.maxLevel,
                d.levelCosts != null ? d.levelCosts : List.of(1, 2, 3),
                d.prerequisites,
                d.minBranchTotalLevel != null ? d.minBranchTotalLevel : (d.slotIndex == 3 ? 4 : 0),
                d.effects);
    }
}
