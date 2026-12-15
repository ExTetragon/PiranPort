package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 收口 7 个仅由 PiranPortDataEvents 注册的 NpcCatalog JSON 重载加载器（档案/商店/委托/简报/初始舰礼包/餐厅菜系与食材）。
final class HarborCatalogDataLoaders {
    private static final ResourceLocation ANY_TARGET = ResourceLocation.parse("piranport:any");

    private record ProfileDto(@Nullable String displayNameKey, ResourceLocation anchorBlock, ResourceLocation model,
                              ResourceLocation texture, ResourceLocation animation,
                              List<NpcProfileDefinition.GreetingStage> greetingStages) {}

    private record OfferDto(@Nullable ResourceLocation npcProfile, String category, String titleKey,
                            String currencyType, int costTrophy, List<NpcTradeOffer.ItemCost> extraCosts,
                            String rewardType, ResourceLocation rewardTarget, int rewardCount,
                            List<ResourceLocation> blueprintPermits, String limitType,
                            @Nullable Integer limitCount, String exclusiveGroup,
                            int minCommissionsCompleted, int sortOrder) {}

    private record CommissionDto(@Nullable ResourceLocation npcProfile, String cycleType, int slotIndex,
                                 String objectiveType, ResourceLocation target, int requiredCount,
                                 int rewardTrophy, int rewardTicket, int weight, String titleKey, String descKey,
                                 boolean returnEmptyContainer) {}

    private record BriefingDto(ResourceLocation npcProfile, String titleKey, List<ResourceLocation> autoUnlockStructures,
                               List<String> sections, int sortOrder, int unlockCostTrophy) {}

    private record StarterOptionDto(String optionId, ResourceLocation shipId, @Nullable String displayNameKey,
                                    String descKey, boolean enabled, float fuelRatio,
                                    List<ResourceLocation> weapons,
                                    List<StarterPackDefinition.ItemEntry> equipment,
                                    List<StarterPackDefinition.ItemEntry> ammo) {}

    private record StarterRootDto(List<StarterOptionDto> options) {}

    private record DishDto(@Nullable ResourceLocation id, ResourceLocation item, int tier,
                           int costPoints, int count, @Nullable Integer sortOrder) {}

    private record CuisineDto(@Nullable String id, String titleKey, String chefNameKey,
                              ResourceLocation chefShipId, ResourceLocation skinTexture,
                              String greetingKey, int sortOrder, List<DishDto> dishes) {}

    private record IngredientDto(ResourceLocation item, int supplyPoints, @Nullable Integer categoryOrder) {}

    private static final Codec<NpcProfileDefinition.GreetingStage> STAGE_CODEC =
            RecordCodec.builder(NpcProfileDefinition.GreetingStage.class)
                    .defaultValue("id", "").defaultValue("priority", 0)
                    .key("requireItemId", "require_item").key("minCommissionsCompleted", "min_commissions")
                    .nullable("requireHasCore", "requireItemId", "requireUnlockedBriefing")
                    .defaultValue("minCommissionsCompleted", 0).build();
    private static final Codec<ProfileDto> PROFILE_CODEC = RecordCodec.builder(ProfileDto.class)
            .nullable("displayNameKey").codec("greetingStages", STAGE_CODEC.listOf()).defaultEmptyCollections().build();

    private static final Codec<NpcTradeOffer.ItemCost> COST_CODEC = RecordCodec.builder(NpcTradeOffer.ItemCost.class)
            .key("itemId", "item").defaultValue("count", 1).build();
    private static final Codec<OfferDto> OFFER_CODEC = RecordCodec.builder(OfferDto.class)
            .nullable("npcProfile", "limitCount")
            .defaultValue("category", "general").defaultValue("titleKey", "")
            .defaultValue("currencyType", "TROPHY").defaultValue("costTrophy", 0)
            .defaultValue("rewardType", "ITEM").defaultValue("rewardCount", 1)
            .defaultValue("limitType", "NONE").defaultValue("exclusiveGroup", "")
            .defaultValue("minCommissionsCompleted", 0).defaultValue("sortOrder", 100)
            .codec("extraCosts", COST_CODEC.listOf()).defaultEmptyCollections().build();

    private static final Codec<CommissionDto> COMMISSION_CODEC = RecordCodec.builder(CommissionDto.class)
            .nullable("npcProfile").defaultValue("cycleType", "DAILY").defaultValue("slotIndex", 0)
            .defaultValue("target", ANY_TARGET).defaultValue("requiredCount", 1)
            .defaultValue("rewardTrophy", 1).defaultValue("rewardTicket", 0)
            .defaultValue("weight", 10).defaultValue("descKey", "").defaultValue("returnEmptyContainer", false).build();

    private static final Codec<BriefingDto> BRIEFING_CODEC = RecordCodec.builder(BriefingDto.class)
            .defaultValue("npcProfile", NpcCatalog.ADMIRALTY_PROFILE_ID).defaultEmptyCollections()
            .defaultValue("sortOrder", 100).defaultValue("unlockCostTrophy", 1).build();

    private static final Codec<StarterPackDefinition.ItemEntry> STARTER_ITEM_CODEC =
            RecordCodec.builder(StarterPackDefinition.ItemEntry.class)
                    .key("itemId", "item").defaultValue("count", 1).build();
    private static final Codec<StarterOptionDto> STARTER_OPTION_CODEC = RecordCodec.builder(StarterOptionDto.class)
            .nullable("displayNameKey").defaultValue("descKey", "")
            .defaultValue("enabled", false).defaultValue("fuelRatio", 0.5F)
            .codec("equipment", STARTER_ITEM_CODEC.listOf()).codec("ammo", STARTER_ITEM_CODEC.listOf())
            .defaultEmptyCollections().build();
    private static final Codec<StarterRootDto> STARTER_ROOT_CODEC = RecordCodec.builder(StarterRootDto.class)
            .codec("options", STARTER_OPTION_CODEC.listOf()).build();

    private static final Codec<DishDto> DISH_CODEC = RecordCodec.builder(DishDto.class)
            .nullable("id", "sortOrder").defaultValue("tier", 1).defaultValue("costPoints", 2).defaultValue("count", 2).build();
    private static final Codec<CuisineDto> CUISINE_CODEC = RecordCodec.builder(CuisineDto.class)
            .nullable("id").defaultValue("greetingKey", "").defaultValue("sortOrder", 100)
            .codec("dishes", DISH_CODEC.listOf()).defaultEmptyCollections().build();

    private static final Codec<IngredientDto> INGREDIENT_CODEC = RecordCodec.builder(IngredientDto.class)
            .defaultValue("supplyPoints", 1).nullable("categoryOrder").build();

    private HarborCatalogDataLoaders() {}

    static void registerAll(Consumer<CodecDataLoader> registrar) {
        registrar.accept(CodecDataLoader.ofIdMap("piranport/npc_profiles", "npc_profiles",
                HarborCatalogDataLoaders::parseProfile, NpcProfileDefinition::id, NpcCatalog::replaceProfiles));
        registrar.accept(CodecDataLoader.ofCustom("piranport/npc_trades", HarborCatalogDataLoaders::applyTrades));
        registrar.accept(CodecDataLoader.ofCustom("piranport/npc_commissions", HarborCatalogDataLoaders::applyCommissions));
        registrar.accept(CodecDataLoader.ofIdMap("piranport/npc_briefings", "npc_briefings",
                HarborCatalogDataLoaders::parseBriefing, NpcBriefingDefinition::id, NpcCatalog::replaceBriefings));
        registrar.accept(CodecDataLoader.ofIdMap("piranport/starter_packs", "starter_packs",
                HarborCatalogDataLoaders::parseStarterPack, StarterPackDefinition::id, NpcCatalog::replaceStarterPacks));
        registrar.accept(CodecDataLoader.ofMap("piranport/canteen_cuisines", "canteen_cuisines",
                HarborCatalogDataLoaders::parseCuisine, CanteenCuisineDefinition::id, NpcCatalog::replaceCanteenCuisines, null));
        registrar.accept(CodecDataLoader.ofCustom("piranport/canteen_ingredients", HarborCatalogDataLoaders::applyIngredients));
    }

    private static NpcProfileDefinition parseProfile(ResourceLocation id, JsonObject obj) {
        ProfileDto d = CodecDataLoader.decode(PROFILE_CODEC, obj);
        List<NpcProfileDefinition.GreetingStage> stages = new ArrayList<>(d.greetingStages);
        stages.sort(Comparator.comparingInt(NpcProfileDefinition.GreetingStage::priority).reversed());
        String nameKey = d.displayNameKey != null ? d.displayNameKey : "entity.piranport." + id.getPath();
        return new NpcProfileDefinition(id, nameKey, d.anchorBlock, d.model, d.texture, d.animation, stages);
    }

    private static void applyTrades(Map<ResourceLocation, JsonElement> objects) {
        Map<ResourceLocation, NpcTradeOffer> parsed = new LinkedHashMap<>();
        CodecDataLoader.forEachObject("npc_trades", objects, false, (fileId, root) -> {
            if (root.has("offers")) {
                ResourceLocation defProfile = CodecDataLoader.parseIdOrDefault(root, "npc_profile", NpcCatalog.ELLA_PROFILE_ID);
                for (JsonElement el : GsonHelper.getAsJsonArray(root, "offers")) {
                    JsonObject row = el.getAsJsonObject();
                    ResourceLocation offerId = ResourceLocation.parse(GsonHelper.getAsString(row, "id"));
                    try {
                        NpcTradeOffer offer = parseOffer(offerId, row, defProfile);
                        parsed.put(offer.id(), offer);
                    } catch (RuntimeException rowEx) {
                        ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping invalid NPC trade {} in {}: {}", offerId, fileId, rowEx.getMessage());
                    }
                }
            } else {
                NpcTradeOffer offer = parseOffer(fileId, root, NpcCatalog.ELLA_PROFILE_ID);
                parsed.put(offer.id(), offer);
            }
        });
        NpcCatalog.replaceTrades(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "npc_trades", "count", parsed.size());
    }

    private static NpcTradeOffer parseOffer(ResourceLocation id, JsonObject obj, ResourceLocation defaultProfile) {
        OfferDto d = CodecDataLoader.decode(OFFER_CODEC, obj);
        for (NpcTradeOffer.ItemCost c : d.extraCosts) {
            if (c.count() < 1) throw new IllegalArgumentException("extra_costs count must be >= 1");
        }
        if (d.costTrophy < 0 || (d.costTrophy == 0 && d.extraCosts.isEmpty())) {
            throw new IllegalArgumentException("trade offer requires cost_trophy > 0 or non-empty extra_costs");
        }
        NpcTradeOffer.LimitType limitType = NpcTradeOffer.LimitType.parse(d.limitType);
        int limitCount = d.limitCount != null ? d.limitCount : (limitType == NpcTradeOffer.LimitType.NONE ? 0 : 1);
        return new NpcTradeOffer(
                id, d.npcProfile != null ? d.npcProfile : defaultProfile, d.category, d.titleKey,
                NpcTradeOffer.CurrencyType.parse(d.currencyType), d.costTrophy,
                NpcTradeOffer.RewardType.parse(d.rewardType), d.rewardTarget, d.rewardCount,
                d.blueprintPermits, limitType, limitCount, d.exclusiveGroup,
                d.minCommissionsCompleted, d.sortOrder, d.extraCosts);
    }

    private static void applyCommissions(Map<ResourceLocation, JsonElement> objects) {
        Map<ResourceLocation, NpcCommissionDefinition> parsed = new LinkedHashMap<>();
        CodecDataLoader.forEachObject("npc_commissions", objects, false, (fileId, root) -> {
            if (root.has("commissions")) {
                ResourceLocation defProfile = CodecDataLoader.parseIdOrDefault(root, "npc_profile", NpcCatalog.ADMIRALTY_PROFILE_ID);
                for (JsonElement el : GsonHelper.getAsJsonArray(root, "commissions")) {
                    JsonObject row = el.getAsJsonObject();
                    ResourceLocation cid = ResourceLocation.parse(GsonHelper.getAsString(row, "id"));
                    NpcCommissionDefinition def = parseCommission(cid, row, defProfile);
                    parsed.put(def.id(), def);
                }
            } else {
                NpcCommissionDefinition def = parseCommission(fileId, root, NpcCatalog.ADMIRALTY_PROFILE_ID);
                parsed.put(def.id(), def);
            }
        });
        NpcCatalog.replaceCommissions(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "npc_commissions", "count", parsed.size());
    }

    private static NpcCommissionDefinition parseCommission(ResourceLocation id, JsonObject obj, ResourceLocation defProfile) {
        CommissionDto d = CodecDataLoader.decode(COMMISSION_CODEC, obj);
        return new NpcCommissionDefinition(
                id, d.npcProfile != null ? d.npcProfile : defProfile,
                NpcCommissionDefinition.CycleType.parse(d.cycleType), d.slotIndex,
                NpcCommissionDefinition.ObjectiveType.parse(d.objectiveType), d.target,
                d.requiredCount, d.rewardTrophy, d.rewardTicket, d.weight, d.titleKey, d.descKey, d.returnEmptyContainer);
    }

    private static NpcBriefingDefinition parseBriefing(ResourceLocation id, JsonObject obj) {
        BriefingDto d = CodecDataLoader.decode(BRIEFING_CODEC, obj);
        return new NpcBriefingDefinition(id, d.npcProfile, d.titleKey, d.autoUnlockStructures, d.sections, d.sortOrder, d.unlockCostTrophy);
    }

    private static StarterPackDefinition parseStarterPack(ResourceLocation id, JsonObject obj) {
        StarterRootDto root = CodecDataLoader.decode(STARTER_ROOT_CODEC, obj);
        List<StarterPackDefinition.Option> opts = root.options.stream()
                .map(o -> new StarterPackDefinition.Option(
                        o.optionId, o.shipId,
                        o.displayNameKey != null ? o.displayNameKey : "ship.piranport." + o.optionId,
                        o.descKey, o.enabled, o.fuelRatio,
                        o.weapons.stream().map(StarterPackDefinition.EquipmentEntry::new).toList(),
                        o.equipment, o.ammo))
                .toList();
        return new StarterPackDefinition(id, opts);
    }

    private static CanteenCuisineDefinition parseCuisine(ResourceLocation fileId, JsonObject obj) {
        CuisineDto d = CodecDataLoader.decode(CUISINE_CODEC, obj);
        String id = d.id != null ? d.id : fileId.getPath();
        List<CanteenCuisineDefinition.Dish> dishes = new ArrayList<>(d.dishes.size());
        for (int i = 0; i < d.dishes.size(); i++) {
            DishDto r = d.dishes.get(i);
            if (CanteenMath.isForbiddenMilitaryOrCurrencyItem(r.item)) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Rejecting forbidden military/currency dish {} in {}", r.item, fileId);
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getOptional(r.item).orElse(Items.AIR);
            if (item == Items.AIR || !item.getDefaultInstance().has(DataComponents.FOOD)) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping unknown or non-food dish {} in {}", r.item, fileId);
                continue;
            }
            ResourceLocation dishId = r.id != null ? r.id
                    : ResourceLocation.fromNamespaceAndPath(fileId.getNamespace(), id + "_" + r.item.getPath());
            dishes.add(new CanteenCuisineDefinition.Dish(
                    dishId, r.item, r.tier, r.costPoints, r.count, r.sortOrder != null ? r.sortOrder : i * 10));
        }
        return new CanteenCuisineDefinition(id, d.titleKey, d.chefNameKey, d.chefShipId,
                d.skinTexture, d.greetingKey, d.sortOrder, dishes);
    }

    private static void applyIngredients(Map<ResourceLocation, JsonElement> objects) {
        Map<ResourceLocation, CanteenIngredientDefinition> parsed = new LinkedHashMap<>();
        CodecDataLoader.forEachObject("canteen_ingredients", objects, false, (fileId, root) -> {
            if (root.has("ingredients")) {
                for (JsonElement el : GsonHelper.getAsJsonArray(root, "ingredients")) {
                    parseIngredientRow(el.getAsJsonObject(), fileId, parsed);
                }
            } else {
                parseIngredientRow(root, fileId, parsed);
            }
        });
        NpcCatalog.replaceCanteenIngredients(parsed);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "canteen_ingredients", "count", parsed.size());
    }

    private static void parseIngredientRow(JsonObject row, ResourceLocation fileId,
                                           Map<ResourceLocation, CanteenIngredientDefinition> out) {
        IngredientDto d = CodecDataLoader.decode(INGREDIENT_CODEC, row);
        int order = d.categoryOrder != null ? d.categoryOrder : (d.supplyPoints >= 6 ? 3 : (d.supplyPoints >= 3 ? 2 : 1));
        if (CanteenMath.isForbiddenMilitaryOrCurrencyItem(d.item)) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Rejecting forbidden canteen ingredient {} in {}", d.item, fileId);
            return;
        }
        if (BuiltInRegistries.ITEM.getOptional(d.item).orElse(Items.AIR) == Items.AIR) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping unknown canteen ingredient {} in {}", d.item, fileId);
            return;
        }
        out.put(d.item, new CanteenIngredientDefinition(d.item, d.supplyPoints, order));
    }
}
