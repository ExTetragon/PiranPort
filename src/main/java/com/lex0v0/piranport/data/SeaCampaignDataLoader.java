package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.campaign.CampaignDimensionScope;
import com.lex0v0.piranport.domain.campaign.CampaignObjectiveMode;
import com.lex0v0.piranport.domain.campaign.CampaignObjectiveParams;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.campaign.CampaignWaveSpec;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 纯服务端海域战役定义加载器：读取 data/<ns>/piranport/sea_campaigns/*.json 并原子替换 SeaCampaignCatalog。
public final class SeaCampaignDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/sea_campaigns";

    private record WaveDto(@Nullable Integer waveIndex, AbyssalFormationType formation, boolean allowFlagshipHandover,
                           List<ResourceLocation> normalSpecs, List<ResourceLocation> ominousSpecs,
                           int spawnRadiusMin, int spawnRadiusMax) {}
    private record ObjectiveParamsDto(double targetHpMultiplier, int escapeTicks,
                                      int reinforceIntervalTicks, int maxAliveCap) {}
    private record RootDto(@Nullable String id, @Nullable String titleKey, String dimensionScope, int themeColor,
                           String ominousAffix, int baseTicketsMin, @Nullable Integer baseTicketsMax,
                           int firstClearBonusTickets, double ominousTicketMultiplier,
                           @Nullable String objectiveMode, @Nullable ObjectiveParamsDto objectiveParams,
                           List<WaveDto> waves) {}

    private static final Codec<WaveDto> WAVE_CODEC = RecordCodec.builder(WaveDto.class)
            .nullable("waveIndex").defaultValue("formation", AbyssalFormationType.LINE_AHEAD)
            .defaultValue("allowFlagshipHandover", false).defaultValue("spawnRadiusMin", 32)
            .defaultValue("spawnRadiusMax", 56).build();
    private static final Codec<ObjectiveParamsDto> OBJECTIVE_PARAMS_CODEC = RecordCodec.builder(ObjectiveParamsDto.class)
            .defaultValue("targetHpMultiplier", 1.0)
            .defaultValue("escapeTicks", 2400)
            .defaultValue("reinforceIntervalTicks", 900)
            .defaultValue("maxAliveCap", 6)
            .build();
    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .nullable("id", "titleKey", "baseTicketsMax", "objectiveMode", "objectiveParams")
            .defaultValue("themeColor", 0x4CC9FF)
            .defaultValue("baseTicketsMin", 3).defaultValue("firstClearBonusTickets", 2)
            .defaultValue("ominousTicketMultiplier", 2.0)
            .codec("objectiveParams", OBJECTIVE_PARAMS_CODEC)
            .codec("waves", WAVE_CODEC.listOf()).build();

    public SeaCampaignDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, SeaCampaignDefinition> loaded = CodecDataLoader.parseIdMap(
                "sea_campaigns", objects, SeaCampaignDataLoader::parseDefinition, SeaCampaignDefinition::id, false);
        if (!loaded.isEmpty()) SeaCampaignCatalog.replaceAll(loaded);
        else SeaCampaignCatalog.resetToBuiltins();
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "sea_campaigns", "loaded", loaded.size(),
                "totalActive", SeaCampaignCatalog.all().size());
    }

    public static SeaCampaignDefinition parseDefinition(ResourceLocation fileId, JsonObject root) {
        RootDto d = CodecDataLoader.decode(ROOT_CODEC, root);
        ResourceLocation parsedId = d.id != null ? ResourceLocation.tryParse(d.id) : null;
        ResourceLocation id = parsedId != null ? parsedId : fileId;
        if (d.waves.isEmpty()) throw new IllegalArgumentException("Sea campaign has no waves: " + id);
        List<CampaignWaveSpec> waves = new ArrayList<>(d.waves.size());
        for (int i = 0; i < d.waves.size(); i++) {
            WaveDto w = d.waves.get(i);
            if (w.normalSpecs.isEmpty() || w.ominousSpecs.isEmpty()) {
                throw new IllegalArgumentException("Empty spec roster in campaign " + id);
            }
            int minR = Math.max(16, w.spawnRadiusMin);
            waves.add(new CampaignWaveSpec(w.waveIndex != null ? w.waveIndex : i + 1, w.formation,
                    w.allowFlagshipHandover, w.normalSpecs, w.ominousSpecs, minR, Math.max(minR, w.spawnRadiusMax)));
        }
        waves.sort(Comparator.comparingInt(CampaignWaveSpec::waveIndex));
        int minT = Math.max(0, d.baseTicketsMin);
        int maxT = Math.max(minT, d.baseTicketsMax != null ? d.baseTicketsMax : minT);
        CampaignObjectiveMode mode = CampaignObjectiveMode.parse(d.objectiveMode);
        CampaignObjectiveParams params = d.objectiveParams != null
                ? new CampaignObjectiveParams(
                        d.objectiveParams.targetHpMultiplier(),
                        d.objectiveParams.escapeTicks(),
                        d.objectiveParams.reinforceIntervalTicks(),
                        d.objectiveParams.maxAliveCap())
                : CampaignObjectiveParams.DEFAULT;
        return new SeaCampaignDefinition(
                id, d.titleKey != null ? d.titleKey : "campaign." + id.getNamespace() + "." + id.getPath(),
                CampaignDimensionScope.parse(d.dimensionScope), d.themeColor & 0xFFFFFF,
                CampaignOminousAffix.parse(d.ominousAffix), minT, maxT,
                Math.max(0, d.firstClearBonusTickets), Math.max(1.0, d.ominousTicketMultiplier),
                waves, mode, params);
    }
}
