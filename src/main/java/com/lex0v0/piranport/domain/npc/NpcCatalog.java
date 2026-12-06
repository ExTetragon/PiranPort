package com.lex0v0.piranport.domain.npc;

import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;

// 港区 NPC、初始舰礼包、工程局科技树与港区餐厅全数据化不可变目录，支持 /reload 并发安全原子切换与修订号校验。
public final class NpcCatalog {
    public static final ResourceLocation ADMIRALTY_PROFILE_ID = ResourceLocation.fromNamespaceAndPath("piranport", "admiralty");
    public static final ResourceLocation YUBARI_PROFILE_ID = ResourceLocation.fromNamespaceAndPath("piranport", "port_yubari");
    public static final ResourceLocation ELLA_PROFILE_ID = ResourceLocation.fromNamespaceAndPath("piranport", "port_ella");
    public static final ResourceLocation CANTEEN_PROFILE_ID = ResourceLocation.fromNamespaceAndPath("piranport", "harbor_canteen");
    public static final ResourceLocation VICTORY_PROFILE_ID = ResourceLocation.fromNamespaceAndPath("piranport", "port_victory");
    public static final ResourceLocation DEFAULT_STARTER_PACK_ID = ResourceLocation.fromNamespaceAndPath("piranport", "default_starter_pack");
    public static final ResourceLocation CUTE_BASE_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/shipgirl_cute_base.animation.json");
    private static final Set<ResourceLocation> CUTE_SHIP_MODELS = Set.of(
            ResourceLocation.fromNamespaceAndPath("piranport", "lexington_cv2"));

    public static boolean hasCuteShipModel(ResourceLocation shipId) {
        return shipId != null && CUTE_SHIP_MODELS.contains(shipId);
    }

    public static ResourceLocation shipGeoModel(ResourceLocation shipId, ResourceLocation slimFallback) {
        if (hasCuteShipModel(shipId)) {
            return ResourceLocation.fromNamespaceAndPath(
                    shipId.getNamespace(), "geo/npc/" + shipId.getPath() + ".geo.json");
        }
        return slimFallback;
    }

    public static ResourceLocation shipAnimation(ResourceLocation shipId, ResourceLocation defaultFallback) {
        return hasCuteShipModel(shipId) ? CUTE_BASE_ANIM : defaultFallback;
    }

    private static final AtomicLong REVISION_SEQ = new AtomicLong(1L);
    private static final Object WRITE_LOCK = new Object();

    private static volatile Snapshot active = Snapshot.EMPTY;

    private NpcCatalog() {}

    public record Snapshot(
            long revision,
            Map<ResourceLocation, NpcProfileDefinition> profiles,
            Map<ResourceLocation, NpcTradeOffer> trades,
            Map<ResourceLocation, NpcCommissionDefinition> commissions,
            Map<ResourceLocation, NpcBriefingDefinition> briefings,
            Map<ResourceLocation, StarterPackDefinition> starterPacks,
            Map<ResourceLocation, EngineeringNodeDefinition> engineeringNodes,
            boolean engineeringNodesLoaded,
            Map<String, CanteenCuisineDefinition> canteenCuisines,
            Map<ResourceLocation, CanteenIngredientDefinition> canteenIngredients,
            Map<ResourceLocation, CoreTacticDefinition> coreTactics,
            boolean coreTacticsLoaded) {

        public static final Snapshot EMPTY = new Snapshot(
                1L, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), false, Map.of(), Map.of(), Map.of(), false);

        public Snapshot {
            profiles = Map.copyOf(profiles);
            trades = Map.copyOf(trades);
            commissions = Map.copyOf(commissions);
            briefings = Map.copyOf(briefings);
            starterPacks = Map.copyOf(starterPacks);
            engineeringNodes = Map.copyOf(engineeringNodes);
            canteenCuisines = Map.copyOf(canteenCuisines);
            canteenIngredients = Map.copyOf(canteenIngredients);
            coreTactics = Map.copyOf(coreTactics);
        }
    }

    public static Snapshot snapshot() {
        return active;
    }

    public static long revision() {
        return active.revision();
    }

    public static void replaceProfiles(Map<ResourceLocation, NpcProfileDefinition> profiles) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    profiles, prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceTrades(Map<ResourceLocation, NpcTradeOffer> trades) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), trades, prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceCommissions(Map<ResourceLocation, NpcCommissionDefinition> commissions) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), commissions,
                    prev.briefings(), prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceBriefings(Map<ResourceLocation, NpcBriefingDefinition> briefings) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    briefings, prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceStarterPacks(Map<ResourceLocation, StarterPackDefinition> starterPacks) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), starterPacks, prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceEngineeringNodes(Map<ResourceLocation, EngineeringNodeDefinition> engineeringNodes) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), engineeringNodes,
                    true, prev.canteenCuisines(), prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceCanteenCuisines(Map<String, CanteenCuisineDefinition> cuisines) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), cuisines, prev.canteenIngredients(),
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceCanteenIngredients(Map<ResourceLocation, CanteenIngredientDefinition> ingredients) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), ingredients,
                    prev.coreTactics(), prev.coreTacticsLoaded());
        }
    }

    public static void replaceCoreTactics(Map<ResourceLocation, CoreTacticDefinition> tactics) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.engineeringNodes(),
                    prev.engineeringNodesLoaded(), prev.canteenCuisines(), prev.canteenIngredients(),
                    tactics, true);
        }
    }

    public static void applySyncedClientCatalog(
            long revision,
            List<NpcProfileDefinition> profiles,
            List<NpcTradeOffer> trades,
            List<NpcCommissionDefinition> commissions,
            List<NpcBriefingDefinition> briefings,
            List<StarterPackDefinition> starterPacks,
            List<EngineeringNodeDefinition> engineeringNodes,
            List<CanteenCuisineDefinition> canteenCuisines,
            List<CanteenIngredientDefinition> canteenIngredients) {
        applySyncedClientCatalog(revision, profiles, trades, commissions, briefings, starterPacks,
                engineeringNodes, canteenCuisines, canteenIngredients, List.of());
    }

    public static void applySyncedClientCatalog(
            long revision,
            List<NpcProfileDefinition> profiles,
            List<NpcTradeOffer> trades,
            List<NpcCommissionDefinition> commissions,
            List<NpcBriefingDefinition> briefings,
            List<StarterPackDefinition> starterPacks,
            List<EngineeringNodeDefinition> engineeringNodes,
            List<CanteenCuisineDefinition> canteenCuisines,
            List<CanteenIngredientDefinition> canteenIngredients,
            List<CoreTacticDefinition> coreTactics) {
        synchronized (WRITE_LOCK) {
            Map<ResourceLocation, NpcProfileDefinition> pMap = new LinkedHashMap<>();
            for (var p : profiles) pMap.put(p.id(), p);
            Map<ResourceLocation, NpcTradeOffer> tMap = new LinkedHashMap<>();
            for (var t : trades) tMap.put(t.id(), t);
            Map<ResourceLocation, NpcCommissionDefinition> cMap = new LinkedHashMap<>();
            for (var c : commissions) cMap.put(c.id(), c);
            Map<ResourceLocation, NpcBriefingDefinition> bMap = new LinkedHashMap<>();
            for (var b : briefings) bMap.put(b.id(), b);
            Map<ResourceLocation, StarterPackDefinition> sMap = new LinkedHashMap<>();
            for (var s : starterPacks) sMap.put(s.id(), s);
            Map<ResourceLocation, EngineeringNodeDefinition> eMap = new LinkedHashMap<>();
            for (var node : engineeringNodes) eMap.put(node.id(), node);
            Map<String, CanteenCuisineDefinition> cuMap = new LinkedHashMap<>();
            for (var cu : canteenCuisines) cuMap.put(cu.id(), cu);
            Map<ResourceLocation, CanteenIngredientDefinition> inMap = new LinkedHashMap<>();
            for (var in : canteenIngredients) inMap.put(in.itemId(), in);
            Map<ResourceLocation, CoreTacticDefinition> ctMap = new LinkedHashMap<>();
            for (var ct : coreTactics) ctMap.put(ct.id(), ct);
            active = new Snapshot(revision, pMap, tMap, cMap, bMap, sMap, eMap, true, cuMap, inMap, ctMap, true);
        }
    }

    public static boolean isCoreTacticsLoaded() {
        return active.coreTacticsLoaded();
    }

    public static List<CoreTacticDefinition> allCoreTactics() {
        return active.coreTactics().values().stream()
                .sorted(Comparator.comparingInt(CoreTacticDefinition::sortOrder)
                        .thenComparing(t -> t.id().toString()))
                .toList();
    }

    public static List<CoreTacticDefinition> effectiveCoreTactics() {
        return active.coreTacticsLoaded() ? allCoreTactics() : CoreTacticMath.BUILTIN_TACTICS;
    }

    public static Optional<CoreTacticDefinition> coreTactic(@org.jetbrains.annotations.Nullable ResourceLocation id) {
        if (id == null) return Optional.empty();
        if (active.coreTacticsLoaded()) {
            return Optional.ofNullable(active.coreTactics().get(id));
        }
        return CoreTacticMath.BUILTIN_TACTICS.stream().filter(t -> t.id().equals(id)).findFirst();
    }

    public static boolean isCoreTacticActiveInCatalog(@org.jetbrains.annotations.Nullable ResourceLocation id) {
        return coreTactic(id).isPresent();
    }

    public static boolean isEngineeringNodesLoaded() {
        return active.engineeringNodesLoaded();
    }

    public static List<EngineeringNodeDefinition> effectiveEngineeringNodes() {
        return active.engineeringNodesLoaded() ? allEngineeringNodes() : EngineeringTechMath.BUILTIN_NODES;
    }

    public static Optional<EngineeringNodeDefinition> engineeringNode(ResourceLocation id) {
        return Optional.ofNullable(active.engineeringNodes().get(id));
    }

    public static List<EngineeringNodeDefinition> engineeringNodesForBranch(EngineeringBranch branch) {
        return allEngineeringNodes().stream().filter(node -> node.branch() == branch).toList();
    }

    public static List<EngineeringNodeDefinition> allEngineeringNodes() {
        return active.engineeringNodes().values().stream()
                .sorted(Comparator.comparing(EngineeringNodeDefinition::branch)
                        .thenComparingInt(EngineeringNodeDefinition::slotIndex)
                        .thenComparing(EngineeringNodeDefinition::id))
                .toList();
    }

    public static void reset() {
        synchronized (WRITE_LOCK) {
            active = Snapshot.EMPTY;
        }
    }

    public static Optional<NpcProfileDefinition> profile(ResourceLocation id) {
        return Optional.ofNullable(active.profiles().get(id));
    }

    public static Optional<NpcTradeOffer> trade(ResourceLocation id) {
        return Optional.ofNullable(active.trades().get(id));
    }

    public static List<NpcTradeOffer> tradesForProfile(ResourceLocation profileId) {
        List<NpcTradeOffer> list = new ArrayList<>();
        for (var offer : active.trades().values()) {
            if (offer.npcProfile().equals(profileId)) {
                list.add(offer);
            }
        }
        list.sort(Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
        return list;
    }

    public static List<NpcTradeOffer> tradesForProfileAndCurrency(
            ResourceLocation profileId, NpcTradeOffer.CurrencyType currency) {
        List<NpcTradeOffer> list = new ArrayList<>();
        for (var offer : active.trades().values()) {
            if (offer.npcProfile().equals(profileId) && offer.currencyType() == currency) {
                list.add(offer);
            }
        }
        list.sort(Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
        return list;
    }

    public static Optional<NpcCommissionDefinition> commission(ResourceLocation id) {
        return Optional.ofNullable(active.commissions().get(id));
    }

    public static List<NpcCommissionDefinition> commissionsForProfile(
            ResourceLocation profileId, NpcCommissionDefinition.CycleType cycleType) {
        List<NpcCommissionDefinition> list = new ArrayList<>();
        for (var c : active.commissions().values()) {
            if (c.npcProfile().equals(profileId) && c.cycleType() == cycleType) {
                list.add(c);
            }
        }
        list.sort(Comparator.comparingInt(NpcCommissionDefinition::slotIndex).thenComparing(c -> c.id().toString()));
        return list;
    }

    public static Optional<NpcBriefingDefinition> briefing(ResourceLocation id) {
        return Optional.ofNullable(active.briefings().get(id));
    }

    public static List<NpcBriefingDefinition> briefingsForProfile(ResourceLocation profileId) {
        List<NpcBriefingDefinition> list = new ArrayList<>();
        for (var b : active.briefings().values()) {
            if (b.npcProfile().equals(profileId)) {
                list.add(b);
            }
        }
        list.sort(Comparator.comparingInt(NpcBriefingDefinition::sortOrder).thenComparing(b -> b.id().toString()));
        return list;
    }

    public static Optional<StarterPackDefinition> defaultStarterPack() {
        StarterPackDefinition def = active.starterPacks().get(DEFAULT_STARTER_PACK_ID);
        if (def != null) return Optional.of(def);
        return active.starterPacks().values().stream().findFirst();
    }

    public static List<CanteenCuisineDefinition> canteenCuisines() {
        return active.canteenCuisines().values().stream()
                .sorted(Comparator.comparingInt(CanteenCuisineDefinition::sortOrder)
                        .thenComparing(CanteenCuisineDefinition::id))
                .toList();
    }

    public static Optional<CanteenCuisineDefinition> canteenCuisine(String cuisineId) {
        if (cuisineId == null || cuisineId.isBlank()) return Optional.empty();
        return Optional.ofNullable(active.canteenCuisines().get(cuisineId));
    }

    public static Optional<CanteenCuisineDefinition> findCuisineForDish(ResourceLocation dishId) {
        if (dishId == null) return Optional.empty();
        for (var cuisine : active.canteenCuisines().values()) {
            for (var dish : cuisine.dishes()) {
                if (dish.id().equals(dishId)) return Optional.of(cuisine);
            }
        }
        return Optional.empty();
    }

    public static Optional<CanteenCuisineDefinition.Dish> findCanteenDish(ResourceLocation dishId) {
        if (dishId == null) return Optional.empty();
        for (var cuisine : active.canteenCuisines().values()) {
            for (var dish : cuisine.dishes()) {
                if (dish.id().equals(dishId)) return Optional.of(dish);
            }
        }
        return Optional.empty();
    }

    public static List<CanteenIngredientDefinition> canteenIngredients() {
        return active.canteenIngredients().values().stream()
                .sorted(Comparator.comparingInt(CanteenIngredientDefinition::categoryOrder)
                        .thenComparingInt(CanteenIngredientDefinition::supplyPoints)
                        .thenComparing(i -> i.itemId().toString()))
                .toList();
    }

    public static Optional<CanteenIngredientDefinition> canteenIngredient(ResourceLocation itemId) {
        if (itemId == null) return Optional.empty();
        return Optional.ofNullable(active.canteenIngredients().get(itemId));
    }
}
