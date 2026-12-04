package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

// 加载 data/<ns>/piranport/npc_trades/*.json（支持单条目或 offers[] 批声明）。
public final class NpcTradeDataLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "piranport/npc_trades";

    public NpcTradeDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, NpcTradeOffer> parsed = new LinkedHashMap<>();
        for (var entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject root = entry.getValue().getAsJsonObject();
                if (root.has("offers")) {
                    ResourceLocation defaultProfile = root.has("npc_profile")
                            ? ResourceLocation.parse(GsonHelper.getAsString(root, "npc_profile"))
                            : NpcCatalog.ELLA_PROFILE_ID;
                    for (JsonElement el : GsonHelper.getAsJsonArray(root, "offers")) {
                        JsonObject row = el.getAsJsonObject();
                        ResourceLocation offerId = ResourceLocation.parse(GsonHelper.getAsString(row, "id"));
                        try {
                            NpcTradeOffer offer = parseOffer(offerId, row, defaultProfile);
                            parsed.put(offer.id(), offer);
                        } catch (Exception rowEx) {
                            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid NPC trade {} in {}: {}", offerId, fileId, rowEx.getMessage());
                        }
                    }
                } else {
                    NpcTradeOffer offer = parseOffer(fileId, root, NpcCatalog.ELLA_PROFILE_ID);
                    parsed.put(offer.id(), offer);
                }
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid NPC trade file {}: {}", fileId, ex.getMessage());
            }
        }
        NpcCatalog.replaceTrades(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "npc_trades", "count", parsed.size());
    }

    private static NpcTradeOffer parseOffer(ResourceLocation id, JsonObject obj, ResourceLocation defaultProfile) {
        ResourceLocation profile = obj.has("npc_profile")
                ? ResourceLocation.parse(GsonHelper.getAsString(obj, "npc_profile"))
                : defaultProfile;
        String category = GsonHelper.getAsString(obj, "category", "general");
        String titleKey = GsonHelper.getAsString(obj, "title_key", "");
        NpcTradeOffer.CurrencyType currencyType = NpcTradeOffer.CurrencyType.parse(GsonHelper.getAsString(obj, "currency_type", "TROPHY"));
        int costTrophy = GsonHelper.getAsInt(obj, "cost_trophy", 0);
        List<NpcTradeOffer.ItemCost> extraCosts = new ArrayList<>();
        if (obj.has("extra_costs")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(obj, "extra_costs")) {
                JsonObject c = el.getAsJsonObject();
                ResourceLocation itemId = ResourceLocation.parse(GsonHelper.getAsString(c, "item"));
                int count = GsonHelper.getAsInt(c, "count", 1);
                if (count < 1) {
                    throw new IllegalArgumentException("extra_costs count must be >= 1");
                }
                extraCosts.add(new NpcTradeOffer.ItemCost(itemId, count));
            }
        }
        if (costTrophy < 0 || (costTrophy == 0 && extraCosts.isEmpty())) {
            throw new IllegalArgumentException("trade offer requires cost_trophy > 0 or non-empty extra_costs");
        }
        NpcTradeOffer.RewardType rewardType = NpcTradeOffer.RewardType.parse(GsonHelper.getAsString(obj, "reward_type", "ITEM"));
        ResourceLocation rewardTarget = ResourceLocation.parse(GsonHelper.getAsString(obj, "reward_target"));
        int rewardCount = GsonHelper.getAsInt(obj, "reward_count", 1);
        List<ResourceLocation> permits = new ArrayList<>();
        if (obj.has("blueprint_permits")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(obj, "blueprint_permits")) {
                permits.add(ResourceLocation.parse(el.getAsString()));
            }
        }
        NpcTradeOffer.LimitType limitType = NpcTradeOffer.LimitType.parse(GsonHelper.getAsString(obj, "limit_type", "NONE"));
        int limitCount = GsonHelper.getAsInt(obj, "limit_count", limitType == NpcTradeOffer.LimitType.NONE ? 0 : 1);
        String exclusiveGroup = GsonHelper.getAsString(obj, "exclusive_group", "");
        int minComm = GsonHelper.getAsInt(obj, "min_commissions_completed", 0);
        int sortOrder = GsonHelper.getAsInt(obj, "sort_order", 100);
        return new NpcTradeOffer(
                id, profile, category, titleKey, currencyType, costTrophy,
                rewardType, rewardTarget, rewardCount, permits,
                limitType, limitCount, exclusiveGroup, minComm, sortOrder, extraCosts);
    }
}
