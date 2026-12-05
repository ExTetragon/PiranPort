package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.campaign.CampaignDimensionScope;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.campaign.CampaignWaveSpec;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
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

// 纯服务端海域战役定义加载器：读取 data/<ns>/piranport/sea_campaigns/*.json 并原子替换 SeaCampaignCatalog。
public final class SeaCampaignDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/sea_campaigns";
    private static final Gson GSON = new GsonBuilder().create();

    public SeaCampaignDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, SeaCampaignDefinition> loaded = new LinkedHashMap<>();
        int skipped = 0;
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                if (!entry.getValue().isJsonObject()) {
                    skipped++;
                    continue;
                }
                SeaCampaignDefinition definition = parseDefinition(fileId, entry.getValue().getAsJsonObject());
                loaded.put(definition.id(), definition);
            } catch (Exception ex) {
                skipped++;
                ModLog.warn(ModLog.Event.DATA_CATALOG,
                        "catalog", "sea_campaigns",
                        "id", fileId.toString(),
                        "error", ex.getMessage());
            }
        }
        if (!loaded.isEmpty()) {
            SeaCampaignCatalog.replaceAll(loaded);
        } else {
            SeaCampaignCatalog.resetToBuiltins();
        }
        ModLog.debug(ModLog.Event.DATA_CATALOG,
                "catalog", "sea_campaigns",
                "loaded", loaded.size(),
                "totalActive", SeaCampaignCatalog.all().size(),
                "skipped", skipped);
    }

    public static SeaCampaignDefinition parseDefinition(ResourceLocation fileId, JsonObject root) {
        ResourceLocation id = fileId;
        if (root.has("id")) {
            ResourceLocation parsed = ResourceLocation.tryParse(GsonHelper.getAsString(root, "id"));
            if (parsed != null) {
                id = parsed;
            }
        }
        String titleKey = GsonHelper.getAsString(root, "title_key", "campaign." + id.getNamespace() + "." + id.getPath());
        CampaignDimensionScope scope = CampaignDimensionScope.parse(GsonHelper.getAsString(root, "dimension_scope"));
        int themeColor = GsonHelper.getAsInt(root, "theme_color", 0x4CC9FF) & 0xFFFFFF;
        CampaignOminousAffix affix = CampaignOminousAffix.parse(GsonHelper.getAsString(root, "ominous_affix"));
        int minTickets = Math.max(0, GsonHelper.getAsInt(root, "base_tickets_min", 3));
        int maxTickets = Math.max(minTickets, GsonHelper.getAsInt(root, "base_tickets_max", minTickets));
        int firstClearBonus = Math.max(0, GsonHelper.getAsInt(root, "first_clear_bonus_tickets", 2));
        double ominousMult = Math.max(1.0, GsonHelper.getAsDouble(root, "ominous_ticket_multiplier", 2.0));

        JsonArray waveArr = GsonHelper.getAsJsonArray(root, "waves");
        if (waveArr.isEmpty()) {
            throw new IllegalArgumentException("Sea campaign has no waves: " + id);
        }
        List<CampaignWaveSpec> waves = new ArrayList<>(waveArr.size());
        for (int i = 0; i < waveArr.size(); i++) {
            JsonObject waveObj = GsonHelper.convertToJsonObject(waveArr.get(i), "waves[" + i + "]");
            int waveIndex = GsonHelper.getAsInt(waveObj, "wave_index", i + 1);
            AbyssalFormationType formation = AbyssalFormationType.tryParse(
                    GsonHelper.getAsString(waveObj, "formation", "LINE_AHEAD"));
            if (formation == null) {
                throw new IllegalArgumentException("Unknown formation in campaign " + id + " wave " + waveIndex);
            }
            boolean allowHandover = GsonHelper.getAsBoolean(waveObj, "allow_flagship_handover", false);
            List<ResourceLocation> normalSpecs = parseSpecList(waveObj, "normal_specs", id);
            List<ResourceLocation> ominousSpecs = parseSpecList(waveObj, "ominous_specs", id);
            int minRadius = Math.max(16, GsonHelper.getAsInt(waveObj, "spawn_radius_min", 32));
            int maxRadius = Math.max(minRadius, GsonHelper.getAsInt(waveObj, "spawn_radius_max", 56));
            waves.add(new CampaignWaveSpec(waveIndex, formation, allowHandover, normalSpecs, ominousSpecs, minRadius, maxRadius));
        }
        waves.sort(Comparator.comparingInt(CampaignWaveSpec::waveIndex));
        return new SeaCampaignDefinition(id, titleKey, scope, themeColor, affix,
                minTickets, maxTickets, firstClearBonus, ominousMult, waves);
    }

    private static List<ResourceLocation> parseSpecList(JsonObject obj, String field, ResourceLocation campaignId) {
        JsonArray arr = GsonHelper.getAsJsonArray(obj, field);
        List<ResourceLocation> list = new ArrayList<>(arr.size());
        for (JsonElement elem : arr) {
            ResourceLocation parsed = ResourceLocation.tryParse(elem.getAsString());
            if (parsed == null) {
                throw new IllegalArgumentException("Invalid spec id in campaign " + campaignId + " field " + field);
            }
            list.add(parsed);
        }
        if (list.isEmpty()) {
            throw new IllegalArgumentException("Empty spec roster in campaign " + campaignId + " field " + field);
        }
        return list;
    }
}
