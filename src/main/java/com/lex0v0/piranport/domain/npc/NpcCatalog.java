package com.lex0v0.piranport.domain.npc;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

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
    private static final ResourceLocation LEXINGTON_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "lexington_cv2");
    public static final ResourceLocation LEXINGTON_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/lexington_cv2.animation.json");
    private static final ResourceLocation CHANGCHUN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "changchun");
    public static final ResourceLocation CHANGCHUN_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/changchun.animation.json");
    private static final ResourceLocation VITTORIO_VENETO_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "vittorio_veneto");
    public static final ResourceLocation VITTORIO_VENETO_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/vittorio_veneto.animation.json");
    private static final ResourceLocation GLOWWORM_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "glowworm");
    public static final ResourceLocation GLOWWORM_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/glowworm.animation.json");
    private static final ResourceLocation PRINZ_EUGEN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "prinz_eugen");
    public static final ResourceLocation PRINZ_EUGEN_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/prinz_eugen.animation.json");
    private static final ResourceLocation QUINCY_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "quincy");
    public static final ResourceLocation QUINCY_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/quincy.animation.json");
    private static final ResourceLocation SARATOGA_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "saratoga");
    public static final ResourceLocation SARATOGA_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/saratoga.animation.json");
    private static final ResourceLocation BISMARCK_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "bismarck");
    public static final ResourceLocation BISMARCK_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/bismarck.animation.json");
    private static final ResourceLocation RICHELIEU_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "richelieu");
    public static final ResourceLocation RICHELIEU_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/richelieu.animation.json");
    private static final ResourceLocation HOOD_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "hood");
    public static final ResourceLocation HOOD_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/hood.animation.json");
    private static final ResourceLocation UNICORN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "unicorn");
    public static final ResourceLocation UNICORN_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/unicorn.animation.json");
    private static final ResourceLocation RENOWN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "renown");
    public static final ResourceLocation RENOWN_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/renown.animation.json");
    private static final ResourceLocation HELENA_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "helena");
    public static final ResourceLocation HELENA_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/helena.animation.json");
    private static final ResourceLocation YAT_SEN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "yat_sen");
    public static final ResourceLocation YAT_SEN_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/yat_sen.animation.json");
    private static final ResourceLocation KIROV_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "kirov");
    public static final ResourceLocation KIROV_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/kirov.animation.json");
    private static final ResourceLocation ALBACORE_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "albacore");
    public static final ResourceLocation ALBACORE_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/albacore.animation.json");
    private static final ResourceLocation TAIHOU_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "taihou");
    public static final ResourceLocation TAIHOU_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/taihou.animation.json");
    private static final ResourceLocation U47_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "u47");
    public static final ResourceLocation U47_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/u47.animation.json");
    private static final ResourceLocation Z16_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "z16");
    public static final ResourceLocation Z16_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/z16.animation.json");
    private static final ResourceLocation FUBUKI_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "fubuki");
    public static final ResourceLocation FUBUKI_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/fubuki.animation.json");
    private static final ResourceLocation SHIMAKAZE_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "shimakaze");
    public static final ResourceLocation SHIMAKAZE_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/shimakaze.animation.json");
    private static final ResourceLocation GEARING_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "gearing");
    public static final ResourceLocation GEARING_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/gearing.animation.json");
    private static final ResourceLocation MISSOURI_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "missouri");
    public static final ResourceLocation MISSOURI_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/missouri.animation.json");
    private static final ResourceLocation LION_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "lion");
    public static final ResourceLocation LION_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/lion.animation.json");
    // 日式主厨有独立人物模型，不占用舰娘核心或可出击舰船名额。
    private static final ResourceLocation AKAGI_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "akagi");
    private static final ResourceLocation AKAGI_ANIM =
            ResourceLocation.fromNamespaceAndPath("piranport", "animations/npc/akagi.animation.json");
    private static final Set<ResourceLocation> CUTE_SHIP_MODELS = Set.of(
            LEXINGTON_ID,
            CHANGCHUN_ID,
            VITTORIO_VENETO_ID,
            GLOWWORM_ID,
            PRINZ_EUGEN_ID,
            QUINCY_ID,
            SARATOGA_ID,
            BISMARCK_ID,
            RICHELIEU_ID,
            HOOD_ID,
            UNICORN_ID,
            RENOWN_ID,
            HELENA_ID,
            YAT_SEN_ID,
            KIROV_ID,
            ALBACORE_ID,
            TAIHOU_ID,
            U47_ID,
            Z16_ID,
            FUBUKI_ID,
            SHIMAKAZE_ID,
            GEARING_ID,
            MISSOURI_ID,
            LION_ID,
            AKAGI_ID);
    private static final Map<ResourceLocation, ResourceLocation> CUTE_SHIP_ANIMS = Map.ofEntries(
            Map.entry(LEXINGTON_ID, LEXINGTON_ANIM),
            Map.entry(CHANGCHUN_ID, CHANGCHUN_ANIM),
            Map.entry(VITTORIO_VENETO_ID, VITTORIO_VENETO_ANIM),
            Map.entry(GLOWWORM_ID, GLOWWORM_ANIM),
            Map.entry(PRINZ_EUGEN_ID, PRINZ_EUGEN_ANIM),
            Map.entry(QUINCY_ID, QUINCY_ANIM),
            Map.entry(SARATOGA_ID, SARATOGA_ANIM),
            Map.entry(BISMARCK_ID, BISMARCK_ANIM),
            Map.entry(RICHELIEU_ID, RICHELIEU_ANIM),
            Map.entry(HOOD_ID, HOOD_ANIM),
            Map.entry(UNICORN_ID, UNICORN_ANIM),
            Map.entry(RENOWN_ID, RENOWN_ANIM),
            Map.entry(HELENA_ID, HELENA_ANIM),
            Map.entry(YAT_SEN_ID, YAT_SEN_ANIM),
            Map.entry(KIROV_ID, KIROV_ANIM),
            Map.entry(ALBACORE_ID, ALBACORE_ANIM),
            Map.entry(TAIHOU_ID, TAIHOU_ANIM),
            Map.entry(U47_ID, U47_ANIM),
            Map.entry(Z16_ID, Z16_ANIM),
            Map.entry(FUBUKI_ID, FUBUKI_ANIM),
            Map.entry(SHIMAKAZE_ID, SHIMAKAZE_ANIM),
            Map.entry(GEARING_ID, GEARING_ANIM),
            Map.entry(MISSOURI_ID, MISSOURI_ANIM),
            Map.entry(LION_ID, LION_ANIM),
            Map.entry(AKAGI_ID, AKAGI_ANIM));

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
        if (!hasCuteShipModel(shipId)) {
            return defaultFallback;
        }
        return CUTE_SHIP_ANIMS.getOrDefault(shipId, CUTE_BASE_ANIM);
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

    private static final class Draft {
        Map<ResourceLocation, NpcProfileDefinition> profiles;
        Map<ResourceLocation, NpcTradeOffer> trades;
        Map<ResourceLocation, NpcCommissionDefinition> commissions;
        Map<ResourceLocation, NpcBriefingDefinition> briefings;
        Map<ResourceLocation, StarterPackDefinition> starterPacks;
        Map<ResourceLocation, EngineeringNodeDefinition> engineeringNodes;
        boolean engineeringNodesLoaded;
        Map<String, CanteenCuisineDefinition> canteenCuisines;
        Map<ResourceLocation, CanteenIngredientDefinition> canteenIngredients;
        Map<ResourceLocation, CoreTacticDefinition> coreTactics;
        boolean coreTacticsLoaded;

        Draft(Snapshot s) {
            this.profiles = s.profiles;
            this.trades = s.trades;
            this.commissions = s.commissions;
            this.briefings = s.briefings;
            this.starterPacks = s.starterPacks;
            this.engineeringNodes = s.engineeringNodes;
            this.engineeringNodesLoaded = s.engineeringNodesLoaded;
            this.canteenCuisines = s.canteenCuisines;
            this.canteenIngredients = s.canteenIngredients;
            this.coreTactics = s.coreTactics;
            this.coreTacticsLoaded = s.coreTacticsLoaded;
        }

        Snapshot freeze(long rev) {
            return new Snapshot(rev, profiles, trades, commissions, briefings, starterPacks,
                    engineeringNodes, engineeringNodesLoaded, canteenCuisines, canteenIngredients,
                    coreTactics, coreTacticsLoaded);
        }
    }

    private static void update(Consumer<Draft> mutator) {
        synchronized (WRITE_LOCK) {
            Draft draft = new Draft(active);
            mutator.accept(draft);
            active = draft.freeze(REVISION_SEQ.incrementAndGet());
        }
    }

    private static <T> List<T> filterSorted(Collection<T> source, Predicate<T> predicate, Comparator<T> order) {
        return source.stream().filter(predicate).sorted(order).toList();
    }

    public static void replaceProfiles(Map<ResourceLocation, NpcProfileDefinition> m) { update(d -> d.profiles = m); }
    public static void replaceTrades(Map<ResourceLocation, NpcTradeOffer> m) { update(d -> d.trades = m); }
    public static void replaceCommissions(Map<ResourceLocation, NpcCommissionDefinition> m) { update(d -> d.commissions = m); }
    public static void replaceBriefings(Map<ResourceLocation, NpcBriefingDefinition> m) { update(d -> d.briefings = m); }
    public static void replaceStarterPacks(Map<ResourceLocation, StarterPackDefinition> m) { update(d -> d.starterPacks = m); }
    public static void replaceEngineeringNodes(Map<ResourceLocation, EngineeringNodeDefinition> m) {
        update(d -> { d.engineeringNodes = m; d.engineeringNodesLoaded = true; });
    }
    public static void replaceCanteenCuisines(Map<String, CanteenCuisineDefinition> m) { update(d -> d.canteenCuisines = m); }
    public static void replaceCanteenIngredients(Map<ResourceLocation, CanteenIngredientDefinition> m) { update(d -> d.canteenIngredients = m); }
    public static void replaceCoreTactics(Map<ResourceLocation, CoreTacticDefinition> m) {
        update(d -> { d.coreTactics = m; d.coreTacticsLoaded = true; });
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
            active = new Snapshot(revision,
                    ReloadableCatalog.indexBy(profiles, NpcProfileDefinition::id),
                    ReloadableCatalog.indexBy(trades, NpcTradeOffer::id),
                    ReloadableCatalog.indexBy(commissions, NpcCommissionDefinition::id),
                    ReloadableCatalog.indexBy(briefings, NpcBriefingDefinition::id),
                    ReloadableCatalog.indexBy(starterPacks, StarterPackDefinition::id),
                    ReloadableCatalog.indexBy(engineeringNodes, EngineeringNodeDefinition::id), true,
                    ReloadableCatalog.indexBy(canteenCuisines, CanteenCuisineDefinition::id),
                    ReloadableCatalog.indexBy(canteenIngredients, CanteenIngredientDefinition::itemId),
                    ReloadableCatalog.indexBy(coreTactics, CoreTacticDefinition::id), true);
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

    public static Optional<CoreTacticDefinition> coreTactic(@Nullable ResourceLocation id) {
        if (id == null) return Optional.empty();
        if (active.coreTacticsLoaded()) {
            return Optional.ofNullable(active.coreTactics().get(id));
        }
        return CoreTacticMath.BUILTIN_TACTICS.stream().filter(t -> t.id().equals(id)).findFirst();
    }

    public static boolean isCoreTacticActiveInCatalog(@Nullable ResourceLocation id) {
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
        return filterSorted(active.trades().values(), o -> o.npcProfile().equals(profileId),
                Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
    }

    public static List<NpcTradeOffer> tradesForProfileAndCurrency(
            ResourceLocation profileId, NpcTradeOffer.CurrencyType currency) {
        return filterSorted(active.trades().values(),
                o -> o.npcProfile().equals(profileId) && o.currencyType() == currency,
                Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
    }

    public static Optional<NpcCommissionDefinition> commission(ResourceLocation id) {
        return Optional.ofNullable(active.commissions().get(id));
    }

    public static List<NpcCommissionDefinition> commissionsForProfile(
            ResourceLocation profileId, NpcCommissionDefinition.CycleType cycleType) {
        return filterSorted(active.commissions().values(),
                c -> c.npcProfile().equals(profileId) && c.cycleType() == cycleType,
                Comparator.comparingInt(NpcCommissionDefinition::slotIndex).thenComparing(c -> c.id().toString()));
    }

    public static Optional<NpcBriefingDefinition> briefing(ResourceLocation id) {
        return Optional.ofNullable(active.briefings().get(id));
    }

    public static List<NpcBriefingDefinition> briefingsForProfile(ResourceLocation profileId) {
        return filterSorted(active.briefings().values(), b -> b.npcProfile().equals(profileId),
                Comparator.comparingInt(NpcBriefingDefinition::sortOrder).thenComparing(b -> b.id().toString()));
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
