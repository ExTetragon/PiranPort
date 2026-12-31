package com.lex0v0.piranport.content.loot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.loot.LootPreview.Entry;
import com.lex0v0.piranport.content.loot.LootPreview.Pool;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

// 用游戏的 Codec 读取已加载的表（含加载阶段修改），不扫描资源包路径，不执行任意战利品函数。
final class LootTablePreviewReader {
    private static final JsonArray EMPTY = new JsonArray();
    private final ReloadableServerRegistries.Holder registries;
    final DynamicOps<JsonElement> ops;
    private final Map<ResourceLocation, JsonObject> tables = new HashMap<>();
    private final Set<ResourceLocation> path = new HashSet<>();
    private int remaining;

    LootTablePreviewReader(ReloadableServerRegistries.Holder registries) {
        this.registries = registries;
        this.ops = registries.get().createSerializationContext(JsonOps.INSTANCE);
    }

    private JsonObject load(ResourceLocation key) {
        return tables.computeIfAbsent(key, id -> {
            LootTable table = registries.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
            return LootTable.DIRECT_CODEC.encodeStart(ops, table).getOrThrow().getAsJsonObject();
        });
    }

    void append(List<Pool> result, ResourceLocation id, double chance) {
        path.clear();
        path.add(id);
        remaining = 65536;
        try {
            var table = load(id);
            var functions = functions(table, List.of());
            for (var pool : array(table, "pools")) {
                var outcomes = readPool(pool.getAsJsonObject(), functions, 0);
                var entries = outcomes.values().stream().map(hit -> hit.entry(chance)).toList();
                if (!entries.isEmpty()) result.add(new Pool(entries));
            }
        } catch (RuntimeException e) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "action", "loot_preview", "table", id, "error", e.toString());
        }
    }

    private static JsonArray array(JsonObject object, String name) {
        return object.has(name) ? object.getAsJsonArray(name) : EMPTY;
    }

    private static List<JsonObject> functions(JsonObject object, List<JsonObject> outer) {
        if (!object.has("functions")) return outer;
        var all = new ArrayList<JsonObject>();
        for (var f : object.getAsJsonArray("functions")) all.add(f.getAsJsonObject());
        all.addAll(outer);
        return all;
    }

    static double conditions(JsonObject object, @Nullable ResourceLocation target) {
        double p = 1;
        for (var element : array(object, "conditions")) {
            var c = element.getAsJsonObject();
            switch (c.get("condition").getAsString()) {
                case "neoforge:loot_table_id" -> {
                    if (target == null) p = Double.NaN;
                    else if (!target.toString().equals(c.get("loot_table_id").getAsString())) return 0;
                }
                case "minecraft:random_chance" -> {
                    double chance = constant(c.get("chance"));
                    if (chance <= 0) return 0;
                    p *= Math.min(1, chance);
                }
                default -> p = Double.NaN;
            }
        }
        return p;
    }

    private static double constant(JsonElement value) {
        if (value.isJsonPrimitive()) return value.getAsDouble();
        var v = value.getAsJsonObject();
        return v.has("value") && v.get("value").isJsonPrimitive() ? v.get("value").getAsDouble() : Double.NaN;
    }

    private record Range(int min, int max) {
        static final Range ONE = new Range(1, 1);
        static final Range UNKNOWN = new Range(-1, -1);

        static Range read(JsonElement element, boolean percent) {
            double low = constant(element), high = low;
            if (Double.isNaN(low)) {
                var v = element.getAsJsonObject();
                if (!v.has("type") || !v.get("type").getAsString().equals("minecraft:uniform")) return UNKNOWN;
                low = constant(v.get("min"));
                high = constant(v.get("max"));
            }
            if (!Double.isFinite(low) || !Double.isFinite(high) || high < low || low < 0) return UNKNOWN;
            if (percent) return new Range((int) Math.round(low * 100), (int) Math.round(high * 100));
            return new Range((int) low, (int) high);
        }

        String text() {
            return min < 0 ? "" : min == max ? Integer.toString(min) : min + "–" + max;
        }
    }

    private record Key(Item item, DataComponentMap components) {
        Key(ItemStack stack) { this(stack.getItem(), stack.getComponents()); }
    }

    // 同一轮中的互斥选项相加，子表不同池独立抽取，通过补集计算至少获得一次的概率。
    private record Hit(ItemStack stack, double p, Range count, String durability, String fuel) {
        Hit scaled(double factor) { return new Hit(stack, p * factor, count, durability, fuel); }

        Hit merge(Hit other, boolean independent) {
            double probability = independent ? p + (1 - p) * other.p : p + other.p;
            int low = Math.min(count.min, other.count.min);
            long high = Math.max(count.max, other.count.max);
            if (independent) {
                high = (long) count.max + other.count.max;
                if (p == 1 || other.p == 1) low = (p == 1 ? count.min : 0) + (other.p == 1 ? other.count.min : 0);
            }
            Range combined = count.min < 0 || other.count.min < 0 || high > Integer.MAX_VALUE
                    ? Range.UNKNOWN : new Range(low, (int) high);
            return new Hit(stack, Math.min(1, probability), combined, durability.equals(other.durability) ? durability : "",
                    fuel.equals(other.fuel) ? fuel : "");
        }

        Hit repeat(Range rolls, double trigger) {
            if (rolls.min < 0) return new Hit(stack, Double.NaN, Range.UNKNOWN, durability, fuel);
            double probability = trigger * LootOdds.atLeastOnce(p, rolls.min, rolls.max);
            long high = (long) count.max * rolls.max;
            int low = p == 1 ? count.min * Math.max(1, rolls.min) : count.min;
            var total = count.min < 0 || high > Integer.MAX_VALUE ? Range.UNKNOWN : new Range(low, (int) high);
            return new Hit(stack, probability, total, durability, fuel);
        }

        Entry entry(double trigger) {
            var shown = stack.copyWithCount(Math.clamp(count.min, 1, stack.getMaxStackSize()));
            return new Entry(shown, Double.isFinite(p * trigger) ? Math.min(1, p * trigger) : -1,
                    count.text(), durability, fuel);
        }
    }

    private Map<Key, Hit> readPool(JsonObject pool, List<JsonObject> outer, int depth) {
        var result = new LinkedHashMap<Key, Hit>();
        double trigger = conditions(pool, null);
        var rolls = pool.has("bonus_rolls") && constant(pool.get("bonus_rolls")) != 0
                ? Range.UNKNOWN : Range.read(pool.get("rolls"), false);
        if (trigger == 0 || rolls.max == 0) return result;
        var choices = array(pool, "entries");
        remaining -= choices.size();
        if (remaining < 0 || depth > 32) throw new IllegalArgumentException("Loot preview expansion limit");
        double[] weights = new double[choices.size()], eligible = new double[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            var choice = choices.get(i).getAsJsonObject();
            weights[i] = choice.has("weight") ? Math.max(0, choice.get("weight").getAsInt()) : 1;
            eligible[i] = conditions(choice, null);
            if (eligible[i] == 0) continue;
            String type = choice.get("type").getAsString();
            if ((choice.has("quality") && choice.get("quality").getAsInt() != 0)
                    || !(type.equals("minecraft:item") || type.equals("minecraft:empty") || type.equals("minecraft:loot_table"))) {
                eligible[i] = Double.NaN;
            }
        }
        var shares = LootOdds.shares(weights, eligible);
        var inherited = functions(pool, outer);
        for (int i = 0; i < choices.size(); i++) {
            if (shares[i] == 0) continue;
            var choice = choices.get(i).getAsJsonObject();
            var effects = functions(choice, inherited);
            switch (choice.get("type").getAsString()) {
                case "minecraft:loot_table" -> {
                    var sub = nested(choice.get("value"), effects, depth + 1);
                    for (var hit : sub.values()) add(result, hit.scaled(shares[i]));
                }
                case "minecraft:item" -> item(result, ResourceLocation.parse(choice.get("name").getAsString()), effects, shares[i]);
            }
        }
        result.replaceAll((key, hit) -> hit.repeat(rolls, trigger));
        return result;
    }

    private static void add(Map<Key, Hit> result, Hit hit) {
        result.merge(new Key(hit.stack), hit, (a, b) -> a.merge(b, false));
    }

    private Map<Key, Hit> nested(JsonElement value, List<JsonObject> outer, int depth) {
        ResourceLocation key = value.isJsonPrimitive() ? ResourceLocation.parse(value.getAsString()) : null;
        if (key != null && !path.add(key)) return Map.of();
        try {
            var table = key == null ? value.getAsJsonObject() : load(key);
            var effects = functions(table, outer);
            var result = new LinkedHashMap<Key, Hit>();
            for (var pool : array(table, "pools")) {
                readPool(pool.getAsJsonObject(), effects, depth).forEach((k, v) -> result.merge(k, v, (a, b) -> a.merge(b, true)));
            }
            return result;
        } finally {
            if (key != null) path.remove(key);
        }
    }

    private void item(Map<Key, Hit> result, ResourceLocation id, List<JsonObject> effects, double share) {
        if (!id.getNamespace().equals(PiranPort.MODID)) return;
        var stack = BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (stack.isEmpty()) return;
        Range count = Range.ONE;
        String durability = "", fuel = "";
        for (var f : effects) {
            double when = conditions(f, null);
            if (when == 0) continue;
            if (when != 1) {
                share = Double.NaN;
                count = Range.UNKNOWN;
                continue;
            }
            switch (f.get("function").getAsString()) {
                case "piranport:set_random_rigging_core" -> {
                    var ids = new ArrayList<ResourceLocation>();
                    for (var ship : array(f, "ship_ids")) ids.add(ResourceLocation.parse(ship.getAsString()));
                    var candidates = SetRandomRiggingCoreFunction.resolveCandidates(ids,
                            f.has("ship_tier") ? f.get("ship_tier").getAsString() : "");
                    for (var ship : candidates) {
                        add(result, new Hit(RiggingCoreRules.create(ship.id()), share / candidates.size(), Range.ONE, "", ""));
                    }
                    return;
                }
                case "minecraft:set_components" -> {
                    var patch = DataComponentPatch.CODEC.parse(ops, f.get("components")).getOrThrow();
                    stack.applyComponents(patch);
                }
                case "minecraft:set_count" -> {
                    var amount = Range.read(f.get("count"), false);
                    if (f.has("add") && f.get("add").getAsBoolean()) {
                        count = count.min < 0 || amount.min < 0 ? Range.UNKNOWN
                                : new Range(Math.addExact(count.min, amount.min), Math.addExact(count.max, amount.max));
                    } else count = amount;
                }
                case "minecraft:set_damage" -> {
                    var ratio = Range.read(f.get("damage"), true);
                    if (ratio.min >= 0 && (!f.has("add") || !f.get("add").getAsBoolean())) {
                        durability = ratio.text() + "%";
                        if (stack.isDamageableItem()) stack.setDamageValue(Math.round(stack.getMaxDamage() * (1 - ratio.min / 100f)));
                    }
                }
                case "piranport:set_aircraft_fuel" -> {
                    int cap = EquipmentRules.fuelCapacity(stack);
                    if (cap <= 0 || !EquipmentRules.isAircraft(stack)) continue;
                    int low = SetAircraftFuelFunction.fuelAmount(cap, f.get("min_ratio").getAsFloat());
                    int high = SetAircraftFuelFunction.fuelAmount(cap, f.get("max_ratio").getAsFloat());
                    fuel = new Range(low, high).text();
                    SetAircraftFuelFunction.setFuel(stack, low);
                }
                default -> {
                    share = Double.NaN;
                    count = Range.UNKNOWN;
                }
            }
        }
        if (count.max == 0) return;
        if (count.min < 0) share = Double.NaN;
        if (count.min == 0) {
            share *= count.max / (count.max + 1.0);
            count = new Range(1, count.max);
        }
        add(result, new Hit(stack, share, count, durability, fuel));
    }
}
