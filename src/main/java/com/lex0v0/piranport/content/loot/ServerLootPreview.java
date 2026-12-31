package com.lex0v0.piranport.content.loot;

import com.google.gson.JsonObject;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.content.loot.LootPreview.Pool;
import com.lex0v0.piranport.content.loot.LootPreview.Source;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalBasePiece;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalOutpostPiece;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalPortalRuinPiece;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSupplyStationPiece;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.mixin.NeoForgeLootAccessor;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.neoforged.neoforge.common.loot.AddTableLootModifier;
import org.jetbrains.annotations.Nullable;

// 服务器成功载入数据包后读取有效注册表。只解析与港区有关的来源，不触发随机抽取或生成实体。
public final class ServerLootPreview {
    private record Addition(ResourceLocation table, JsonObject rule) {}
    private record Group(ResourceLocation table, ResourceLocation entity) {}

    private final LootTablePreviewReader reader;
    private final List<Addition> additions = new ArrayList<>();

    private ServerLootPreview(MinecraftServer server) {
        reader = new LootTablePreviewReader(server.reloadableRegistries());
        for (var modifier : NeoForgeLootAccessor.piranport$lootModifiers().getAllLootMods()) {
            if (modifier instanceof AddTableLootModifier add) {
                try {
                    var json = AddTableLootModifier.CODEC.codec().encodeStart(reader.ops, add).getOrThrow();
                    additions.add(new Addition(add.table().location(), json.getAsJsonObject()));
                } catch (RuntimeException e) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "action", "loot_modifier_preview", "error", e.toString());
                }
            }
        }
    }

    public static LootPreview capture(MinecraftServer server) {
        var preview = new ServerLootPreview(server);
        return new LootPreview(preview.chests(), preview.enemies());
    }

    private List<Pool> pools(ResourceLocation table) {
        var pools = new ArrayList<Pool>();
        reader.append(pools, table, 1);
        // add_table 对目标表追加原始子表，不再对子表递归应用全局修改器。
        for (var addition : additions) {
            double chance = LootTablePreviewReader.conditions(addition.rule(), table);
            if (chance != 0) reader.append(pools, addition.table(), chance);
        }
        return pools;
    }

    private List<Source> chests() {
        var result = new ArrayList<Source>();
        var targets = new LinkedHashMap<ResourceLocation, ResourceLocation>();
        targets.put(id("blueprints/shipwreck"), BuiltInLootTables.SHIPWRECK_TREASURE.location());
        targets.put(id("blueprints/buried_treasure"), BuiltInLootTables.BURIED_TREASURE.location());
        for (var key : List.of(AbyssalSupplyStationPiece.SUPPLY_STATION_LOOT, AbyssalOutpostPiece.COMMAND_LOOT,
                AbyssalOutpostPiece.SUPPLY_LOOT, AbyssalBasePiece.ARMORY_LOOT, AbyssalBasePiece.VAULT_LOOT,
                AbyssalPortalRuinPiece.PORTAL_RUIN_LOOT)) {
            targets.put(key.location(), key.location());
        }
        targets.put(id("chests/end_city_core_bonus"), BuiltInLootTables.END_CITY_TREASURE.location());
        targets.forEach((source, table) -> pages(result, source,
                "jei.piranport.chest." + source.getPath().split("/")[1], pools(table), List.of(), List.of(), null));
        return List.copyOf(result);
    }

    private List<Source> enemies() {
        Map<Group, List<AbyssalShipSpec>> groups = new TreeMap<>(Comparator.comparing(Group::table).thenComparing(Group::entity));
        for (var spec : AbyssalShipSpecCatalog.allMap().values()) {
            var identity = spec.identity();
            if (identity.hullClass() == AbyssalHullClass.DECISIVE_BOSS) continue;
            var type = AbyssalShipSpawner.entityTypeForHull(identity.hullClass());
            if (type == null) continue;
            var table = identity.lootTableOverride();
            if (table == null) table = type.getDefaultLootTable().location();
            var entity = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
            groups.computeIfAbsent(new Group(table, entity), key -> new ArrayList<>()).add(spec);
        }
        var result = new ArrayList<Source>();
        for (var group : groups.entrySet()) {
            var key = group.getKey();
            var ships = group.getValue();
            ships.sort(Comparator.comparing((AbyssalShipSpec s) -> s.identity().tier()).thenComparing(AbyssalShipSpec::id));
            var models = ships.stream().map(s -> s.identity().displayNameKey()).filter(k -> !k.isBlank()).distinct().toList();
            var tiers = ships.stream().map(s -> s.identity().tier()).distinct().toList();
            String hull = key.entity().getPath();
            var skin = ships.getFirst().visual().texture();
            if (hull.endsWith("fortress_turret")) skin = null;
            else if (skin == null) skin = id("textures/abyssal/" + hull + ".png");
            // 同一外部表可绑定给多个舰种，保证每种头像有独立的 JEI 标识。
            var source = key.table();
            if (!source.getNamespace().equals(PiranPort.MODID) || !source.getPath().matches("entities/" + hull + "(_tier[0-9]+)?")) {
                source = id("enemy/" + hull + "/" + source.getNamespace() + "/" + source.getPath());
            }
            pages(result, source, key.entity().toLanguageKey("entity"), pools(key.table()), models, tiers, skin);
        }
        return List.copyOf(result);
    }

    private static void pages(List<Source> result, ResourceLocation id, String name, List<Pool> pools,
                              List<String> models, List<AbyssalTier> tiers, @Nullable ResourceLocation skin) {
        int capacity = tiers.isEmpty() ? 8 : 4;
        for (int start = 0; start < pools.size(); start += capacity) {
            var page = start == 0 ? id : id.withSuffix("/page_" + (start / capacity + 1));
            var slice = pools.subList(start, Math.min(start + capacity, pools.size()));
            result.add(new Source(page, name, List.copyOf(slice), models, tiers, skin));
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }
}
