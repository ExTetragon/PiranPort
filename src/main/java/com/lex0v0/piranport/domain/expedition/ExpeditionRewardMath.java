package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ChanceDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ForeignRawOreSpec;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ItemDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionSynergyMath.SynergySummary;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 根据冻结的航线和协同数值结算远征产物。
public final class ExpeditionRewardMath {
    public static final int PROFICIENCY_HARD_CAP = 100;
    public static final int MAX_BLUEPRINTS_PER_RUN = 1;
    public static final Set<ResourceLocation> FORBIDDEN_LOOT_IDS = Set.of(
            piranportId("requisition_ticket"), piranportId("merit_medal"), piranportId("naval_trophy"),
            piranportId("outfitting_blueprint"), piranportId("abyssal_resonance_core"), piranportId("chaotic_will_shard"),
            piranportId("abyssal_combat_archive"), piranportId("dimensional_relay_core"), piranportId("experimental_coilgun"));

    private ExpeditionRewardMath() {}

    public record RolledItem(ResourceLocation itemId, int count) {}

    public record RolledBlueprint(String poolKind) {}

    public record ExpeditionRollResult(boolean greatSuccess, int crudeOilMb,
                                       List<RolledItem> items, List<RolledBlueprint> blueprints) {
        public ExpeditionRollResult {
            items = List.copyOf(items);
            blueprints = List.copyOf(blueprints);
        }
    }

    public static int applyProficiencyGain(int currentProficiency, int baseGain, boolean greatSuccess) {
        if (currentProficiency >= PROFICIENCY_HARD_CAP) return currentProficiency;
        return (int) Math.min(PROFICIENCY_HARD_CAP,
                currentProficiency + (long) Math.max(0, baseGain) + (greatSuccess ? 1 : 0));
    }

    public static int scaleGuaranteedCount(int baseCount, boolean greatSuccess) {
        if (baseCount <= 0) return 0;
        if (!greatSuccess) return baseCount;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(baseCount + 1L,
                3L * baseCount / 2));
    }

    public static double scaleBonusChance(double baseChance, double radarBonus, boolean greatSuccess) {
        return Math.clamp((baseChance + radarBonus) * (greatSuccess ? 1.5 : 1.0), 0.0, 1.0);
    }

    public static List<ShipType> validShipBlueprintTypes(Collection<ShipType> shipTypesWithRecipes) {
        return shipTypesWithRecipes.stream().distinct().sorted().toList();
    }

    public static @Nullable ResourceLocation selectCanonicalTagItem(Collection<ResourceLocation> candidates) {
        return candidates.stream().min(Comparator.comparing(ResourceLocation::toString)).orElse(null);
    }

    public static ExpeditionRollResult roll(ExpeditionRouteDefinition route, SynergySummary synergy,
                                            Map<String, Collection<ResourceLocation>> foreignTagItems,
                                            RandomGenerator rng) {
        boolean greatSuccess = rng.nextDouble() < synergy.greatSuccessChance();
        int crudeOilMb = scaleGuaranteedCount(route.guaranteedCrudeOilMb(), greatSuccess);
        Map<ResourceLocation, Integer> items = new LinkedHashMap<>();
        List<RolledBlueprint> blueprints = new ArrayList<>();
        rollGuaranteedItems(items, route.guaranteedItems(), greatSuccess, rng);
        if (route.foreignRawOre() != null) {
            rollForeignRawOre(items, route.foreignRawOre(), foreignTagItems, greatSuccess, rng);
        }

        for (ChanceDrop drop : route.bonusDrops()) {
            boolean blueprint = drop.isBlueprintPool();
            ResourceLocation itemId = drop.itemId();
            boolean applyRadar = blueprint || itemId.getPath().contains("salvage_crate");
            double radarBonus = applyRadar ? synergy.radarBonus() : 0.0;
            if (!(rng.nextDouble() < scaleBonusChance(drop.chance(), radarBonus, greatSuccess))
                    || (itemId != null && FORBIDDEN_LOOT_IDS.contains(itemId))) continue;
            if (blueprint) {
                if (blueprints.size() < MAX_BLUEPRINTS_PER_RUN) blueprints.add(new RolledBlueprint(drop.poolKind()));
            } else {
                addItem(items, itemId, rollCount(drop.minCount(), drop.maxCount(), rng));
            }
        }

        List<RolledItem> rolledItems = items.entrySet().stream()
                .map(entry -> new RolledItem(entry.getKey(), entry.getValue())).toList();
        return new ExpeditionRollResult(greatSuccess, crudeOilMb, rolledItems, blueprints);
    }

    private static void rollForeignRawOre(Map<ResourceLocation, Integer> items, ForeignRawOreSpec spec,
                                          Map<String, Collection<ResourceLocation>> foreignTagItems,
                                          boolean greatSuccess, RandomGenerator rng) {
        Set<ResourceLocation> unique = new LinkedHashSet<>();
        for (String material : spec.materialNames()) {
            ResourceLocation canonical = selectCanonicalTagItem(foreignTagItems.getOrDefault(material, List.of()));
            if (canonical != null) unique.add(canonical);
        }

        List<ResourceLocation> candidates = new ArrayList<>(unique);
        int available = candidates.size();
        int count = Math.min(available, spec.slots());
        for (int index = 0; index < count; index++) {
            ResourceLocation selected = candidates.remove(available < spec.slots() ? 0 : rng.nextInt(candidates.size()));
            addItem(items, selected, scaleGuaranteedCount(rollCount(spec.minCount(), spec.maxCount(), rng), greatSuccess));
        }
        if (available == 0) {
            rollGuaranteedItems(items, spec.fullFallback(), greatSuccess, rng);
        } else if (available < spec.slots()) {
            rollGuaranteedItems(items, spec.halfFallback(), greatSuccess, rng);
        }
    }

    private static void rollGuaranteedItems(Map<ResourceLocation, Integer> items, List<ItemDrop> drops,
                                            boolean greatSuccess, RandomGenerator rng) {
        for (ItemDrop drop : drops) {
            int count = rollCount(drop.minCount(), drop.maxCount(), rng);
            addItem(items, drop.itemId(), scaleGuaranteedCount(count, greatSuccess));
        }
    }

    private static int rollCount(int min, int max, RandomGenerator rng) {
        return min == max ? min : (int) rng.nextLong(min, (long) max + 1);
    }

    private static void addItem(Map<ResourceLocation, Integer> items, ResourceLocation id, int count) {
        if (count > 0 && !FORBIDDEN_LOOT_IDS.contains(id)) items.merge(id, count, Integer::sum);
    }

    private static ResourceLocation piranportId(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }
}
