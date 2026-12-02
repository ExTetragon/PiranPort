package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.food.FoodBonusData;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.network.payload.DataCatalogSyncPayload;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 零游戏启动数据化目录回归测试：验证内置 34 份 JSON 与 BUILTINS 数值完全等价、容错与挂点优先级。
class DataCatalogUnitTest {
    private static final Path DATA_ROOT = Path.of("src/main/resources/data/piranport/piranport");

    @Test
    void builtinShipJsonMatchesBuiltinsExactly() throws IOException {
        Map<ResourceLocation, JsonElement> raw = readJsonFolder(DATA_ROOT.resolve("ships"));
        assertEquals(ShipDefinitions.BUILTINS.size(), raw.size(), "内置舰船 JSON 数量应与 BUILTINS 一致");

        List<ShipDefinition> parsed = ShipDataLoader.parseAll(raw);
        assertEquals(ShipDefinitions.BUILTINS, parsed, "解析后的内置舰船目录应与 BUILTINS 顺序与字段完全一致");
    }

    @Test
    void builtinEquipmentJsonMatchesAllThreeBuiltinsCatalogs() throws IOException {
        Map<ResourceLocation, JsonElement> raw = readJsonFolder(DATA_ROOT.resolve("equipment"));
        assertEquals(EquipmentDefinitions.BUILTINS.size(), raw.size(), "内置装备 JSON 数量应与 BUILTINS 一致");

        EquipmentDataLoader.Bundle bundle = EquipmentDataLoader.parseAll(raw);
        assertEquals(EquipmentDefinitions.BUILTINS, bundle.definitions(),
                "解析后的装备定义应与 EquipmentDefinitions.BUILTINS 顺序与字段完全一致");

        assertEquals(WeaponCombatCatalog.BUILTINS.size(), bundle.weapons().size(), "武器战斗规格数量应一致");
        Map<ResourceLocation, WeaponCombatSpec> parsedWeapons = new LinkedHashMap<>();
        for (WeaponCombatSpec spec : bundle.weapons()) {
            parsedWeapons.put(spec.equipmentId(), spec);
        }
        for (WeaponCombatSpec expected : WeaponCombatCatalog.BUILTINS) {
            WeaponCombatSpec actual = parsedWeapons.get(expected.equipmentId());
            assertNotNull(actual, "缺少武器战斗规格: " + expected.equipmentId());
            assertEquals(expected, actual, "武器战斗规格不一致: " + expected.equipmentId());
        }

        assertEquals(AircraftCombatCatalog.BUILTINS.size(), bundle.aircraft().size(), "舰载机战斗规格数量应一致");
        Map<ResourceLocation, AircraftCombatSpec> parsedAircraft = new LinkedHashMap<>();
        for (AircraftCombatSpec spec : bundle.aircraft()) {
            parsedAircraft.put(spec.equipmentId(), spec);
        }
        for (AircraftCombatSpec expected : AircraftCombatCatalog.BUILTINS) {
            AircraftCombatSpec actual = parsedAircraft.get(expected.equipmentId());
            assertNotNull(actual, "缺少舰载机战斗规格: " + expected.equipmentId());
            assertEquals(expected, actual, "舰载机战斗规格不一致: " + expected.equipmentId());
        }
    }

    @Test
    void builtinRiggingMountJsonMatchesSizeDefaultsAndScale() throws IOException {
        Map<ResourceLocation, JsonElement> raw = readJsonFolder(DATA_ROOT.resolve("rigging_mounts"));
        assertEquals(3, raw.size(), "内置挂点布局 JSON 应包含三船型默认文件");

        RiggingMountLayout.DataSnapshot snapshot = RiggingMountDataLoader.parseAll(raw);
        assertEquals(RiggingMountLayout.LARGE_DEFAULT, snapshot.sizeLayouts().get(ShipSize.LARGE));
        assertEquals(RiggingMountLayout.MEDIUM_DEFAULT, snapshot.sizeLayouts().get(ShipSize.MEDIUM));
        assertEquals(RiggingMountLayout.SMALL_DEFAULT, snapshot.sizeLayouts().get(ShipSize.SMALL));
        assertEquals(1.0F, snapshot.sizeScales().get(ShipSize.LARGE));
        assertEquals(0.88F, snapshot.sizeScales().get(ShipSize.MEDIUM));
        assertEquals(0.76F, snapshot.sizeScales().get(ShipSize.SMALL));
    }

    @Test
    void malformedEntriesAreSkippedWithoutDroppingValidEntries() {
        Map<ResourceLocation, JsonElement> shipInputs = new LinkedHashMap<>();
        shipInputs.put(id("good_dd"), JsonParser.parseString("""
                {
                  "order": 1,
                  "ship_type": "destroyer",
                  "nationality": "united_kingdom",
                  "aliases": ["Good DD"],
                  "durability": 12.0,
                  "armor": 4.0,
                  "reference_speed": 36.0
                }
                """));
        shipInputs.put(id("bad_type"), JsonParser.parseString("""
                { "ship_type": "space_battleship", "durability": 10, "armor": 5, "speed": 0.2 }
                """));
        shipInputs.put(id("bad_negative"), JsonParser.parseString("""
                { "ship_type": "destroyer", "durability": -1, "armor": 5, "speed": 0.2 }
                """));
        shipInputs.put(id("bad_primitive"), JsonParser.parseString("\"not-an-object\""));

        List<ShipDefinition> ships = ShipDataLoader.parseAll(shipInputs);
        assertEquals(1, ships.size());
        assertEquals(id("good_dd"), ships.getFirst().id());

        Map<ResourceLocation, JsonElement> eqInputs = new LinkedHashMap<>();
        eqInputs.put(id("good_radar"), JsonParser.parseString("""
                {
                  "order": 5,
                  "category": "radar",
                  "max_damage": 600,
                  "modifiers": { "durability": 1.0, "armor": 0.0, "speed": 0.0 }
                }
                """));
        eqInputs.put(id("bad_category"), JsonParser.parseString("""
                { "category": "laser_turret", "max_damage": 100 }
                """));
        eqInputs.put(id("bad_damage"), JsonParser.parseString("""
                { "category": "radar", "max_damage": 0 }
                """));

        EquipmentDataLoader.Bundle eqBundle = EquipmentDataLoader.parseAll(eqInputs);
        assertEquals(1, eqBundle.definitions().size());
        assertEquals(id("good_radar"), eqBundle.definitions().getFirst().id());
        assertTrue(eqBundle.weapons().isEmpty());
        assertTrue(eqBundle.aircraft().isEmpty());
    }

    @Test
    void riggingMountDataPriorityResolvesShipOverTypeOverSizeOverBuiltin() {
        ResourceLocation hoodId = id("hood");
        ResourceLocation venetoId = id("vittorio_veneto");
        Map<ResourceLocation, JsonElement> mountInputs = new LinkedHashMap<>();
        mountInputs.put(id("size_large"), JsonParser.parseString("""
                {
                  "scope": "size",
                  "target": "large",
                  "scale": 1.15,
                  "slots": [
                    { "slot": 0, "bone": "size_bone", "x": 1.0, "y": 1.0, "z": 0.0 }
                  ]
                }
                """));
        mountInputs.put(id("type_bc"), JsonParser.parseString("""
                {
                  "scope": "type",
                  "target": "battlecruiser",
                  "slots": [
                    { "slot": 0, "bone": "type_bone", "x": 2.0, "y": 1.0, "z": 0.0 }
                  ]
                }
                """));
        mountInputs.put(id("ship_hood"), JsonParser.parseString("""
                {
                  "scope": "ship",
                  "target": "piranport:hood",
                  "slots": [
                    { "slot": 0, "bone": "ship_bone", "x": 3.0, "y": 1.0, "z": 0.0 }
                  ]
                }
                """));
        mountInputs.put(id("bad_scope"), JsonParser.parseString("""
                { "scope": "fleet", "target": "any", "slots": [] }
                """));

        try {
            RiggingMountLayout.replaceDataLayouts(RiggingMountDataLoader.parseAll(mountInputs));

            List<RiggingMountSlot> hoodSlots = RiggingMountLayout.slotsFor(hoodId, ShipType.BATTLECRUISER, ShipSize.LARGE);
            assertEquals("ship_bone", hoodSlots.getFirst().boneName());

            List<RiggingMountSlot> otherBcSlots = RiggingMountLayout.slotsFor(id("custom_bc"), ShipType.BATTLECRUISER, ShipSize.LARGE);
            assertEquals("type_bone", otherBcSlots.getFirst().boneName());

            List<RiggingMountSlot> venetoSlots = RiggingMountLayout.slotsFor(venetoId, ShipType.BATTLESHIP, ShipSize.LARGE);
            assertEquals("size_bone", venetoSlots.getFirst().boneName());

            assertEquals(1.15F, RiggingMountLayout.defaultScale(ShipSize.LARGE));
        } finally {
            RiggingMountLayout.resetDataLayouts();
        }
        assertEquals(1.0F, RiggingMountLayout.defaultScale(ShipSize.LARGE));
    }

    private static Map<ResourceLocation, JsonElement> readJsonFolder(Path dir) throws IOException {
        Map<ResourceLocation, JsonElement> out = new LinkedHashMap<>();
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> files = stream.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList();
            for (Path file : files) {
                String name = file.getFileName().toString();
                String stem = name.substring(0, name.length() - ".json".length());
                String content = Files.readString(file, StandardCharsets.UTF_8);
                out.put(id(stem), JsonParser.parseString(content));
            }
        }
        return out;
    }

    @Test
    void builtinAbyssalShipJsonMatchesBuiltinsExactlyAndSkipsInvalid() throws IOException {
        Map<ResourceLocation, JsonElement> raw = readJsonFolder(DATA_ROOT.resolve("abyssal_ships"));
        assertEquals(AbyssalShipSpecCatalog.BUILTINS.size(), raw.size());
        Map<ResourceLocation, AbyssalShipSpec> parsed = AbyssalShipDataLoader.parseAll(raw);
        assertEquals(AbyssalShipSpecCatalog.BUILTINS, parsed);

        Map<ResourceLocation, JsonElement> mixed = new LinkedHashMap<>(raw);
        mixed.put(id("broken_boss"), JsonParser.parseString("""
                { "max_health": -50.0, "armor": 10.0 }
                """));
        Map<ResourceLocation, AbyssalShipSpec> safe = AbyssalShipDataLoader.parseAll(mixed);
        assertEquals(AbyssalShipSpecCatalog.BUILTINS.size(), safe.size());
    }

    @Test
    void riggingFitExceptionsPriorityAndEvaluatorIntegration() throws IOException {
        Map<ResourceLocation, JsonElement> builtinRaw = readJsonFolder(DATA_ROOT.resolve("rigging_fit_exceptions"));
        assertTrue(RiggingFitExceptionDataLoader.parseAll(builtinRaw).isEmpty());

        Map<ResourceLocation, JsonElement> customRaw = new LinkedHashMap<>();
        customRaw.put(id("custom_rules"), JsonParser.parseString("""
                {
                  "rules": [
                    { "ship_type": "destroyer", "category": "main_gun", "action": "forbid" },
                    { "ship": "piranport:glowworm", "equipment": "piranport:us_triple_mk6_16in", "action": "allow" },
                    { "ship_type": "aircraft_carrier", "equipment": "piranport:experimental_coilgun", "action": "forbid" }
                  ]
                }
                """));
        ShipDefinition glowworm = ShipDefinitions.byId(id("glowworm"));
        ShipDefinition changchun = ShipDefinitions.byId(id("changchun"));
        EquipmentDefinition mk6 = EquipmentDefinitions.find(id("us_triple_mk6_16in")).orElseThrow();
        EquipmentDefinition coilgun = EquipmentDefinitions.find(id("experimental_coilgun")).orElseThrow();

        try {
            RiggingFitExceptions.replaceAll(RiggingFitExceptionDataLoader.parseAll(customRaw));
            // 单舰+装备 ALLOW 应胜过舰种+类别 FORBID，放行萤火虫的 MK6，同时仍拦截长春的小型主炮。
            RiggingFitEvaluator.FitReport glowReport = RiggingFitEvaluator.evaluate(
                    glowworm, List.of(new RiggingFitEvaluator.SlotEntry(0, mk6)), List.of());
            assertFalse(glowReport.isWeaponUnfit(0), "单舰特许 ALLOW 应免除不适配");
            RiggingFitEvaluator.FitReport changReport = RiggingFitEvaluator.evaluate(
                    changchun, List.of(new RiggingFitEvaluator.SlotEntry(0, coilgun)), List.of());
            assertTrue(changReport.isWeaponUnfit(0), "舰种 FORBID 应对同舰种其他舰生效");
        } finally {
            RiggingFitExceptions.resetToBuiltins();
        }
    }

    @Test
    void foodBonusDataCodecParsesBuiltinDataMapEntries() throws IOException {
        Path file = Path.of("src/main/resources/data/piranport/data_maps/item/food_effects.json");
        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject values = root.getAsJsonObject("values");
        FoodBonusData borscht = FoodBonusData.CODEC.parse(JsonOps.INSTANCE, values.get("piranport:borscht")).getOrThrow();
        assertEquals(2.0F, borscht.transformedBonusHeal());
        assertEquals(1, borscht.effects().size());
        assertEquals(ResourceLocation.parse("minecraft:regeneration"), borscht.effects().getFirst().effectId());

        FoodBonusData kvass = FoodBonusData.CODEC.parse(JsonOps.INSTANCE, values.get("piranport:kvass")).getOrThrow();
        assertEquals(200, kvass.diveRestoreTicks());
        assertTrue(kvass.effects().getFirst().transformedOnly());
    }

    @Test
    void aircraftVisualsJsonOverridesAndIsolatesHostileModels() {
        JsonObject layer = JsonParser.parseString("""
                {
                  "aircraft": {
                    "roles": {
                      "fighter": { "wingSpan": 1.05, "bodyColor": "#112233" }
                    },
                    "models": {
                      "piranport:phantom_fg1": { "wingSpan": 1.25, "accentColor": "#FFAA00", "wingmanScale": 0.95 }
                    },
                    "hostileRoles": {
                      "fighter": { "wingSpan": 0.90, "accentColor": "#CC1122" }
                    }
                  }
                }
                """).getAsJsonObject();
        RiggingAssetRegistry.VisualCatalog catalog = RiggingAssetRegistry.parseCatalogLayers(List.of(layer));

        RiggingAssetRegistry.AircraftVisualDef phantom =
                RiggingAssetRegistry.resolveAircraft(catalog, id("phantom_fg1"), AircraftRole.FIGHTER, false);
        assertEquals(1.25F, phantom.wingSpan());
        assertEquals(0xFF112233, phantom.bodyColor());
        assertEquals(0xFFFFAA00, phantom.accentColor());
        assertEquals(0.95F, phantom.wingmanScale());

        RiggingAssetRegistry.AircraftVisualDef customFighter =
                RiggingAssetRegistry.resolveAircraft(catalog, id("custom_zero"), AircraftRole.FIGHTER, false);
        assertEquals(1.05F, customFighter.wingSpan());
        assertEquals(0xFF112233, customFighter.bodyColor());

        // 敌方战机即使共享 phantom_fg1 ID，也绝不能被友方 models 覆盖污染。
        RiggingAssetRegistry.AircraftVisualDef hostileFighter =
                RiggingAssetRegistry.resolveAircraft(catalog, id("phantom_fg1"), AircraftRole.FIGHTER, true);
        assertEquals(0.90F, hostileFighter.wingSpan());
        assertEquals(0xFFCC1122, hostileFighter.accentColor());
    }

    @Test
    void dataCatalogSyncPayloadRoundTripAndRejectsOversizedOrTruncatedCounts() {
        DataCatalogSyncPayload original = DataCatalogSyncPayload.captureCurrent();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        try {
            DataCatalogSyncPayload.STREAM_CODEC.encode(buf, original);
            DataCatalogSyncPayload decoded = DataCatalogSyncPayload.STREAM_CODEC.decode(buf);
            assertEquals(original, decoded);
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }

        // 超大长度必须在分配 ArrayList 前被拒绝。
        RegistryFriendlyByteBuf oversized = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        try {
            oversized.writeVarInt(1_000_000);
            assertThrows(IllegalArgumentException.class, () -> DataCatalogSyncPayload.STREAM_CODEC.decode(oversized));
        } finally {
            oversized.release();
        }

        // 负数长度必须被拒绝。
        RegistryFriendlyByteBuf negative = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        try {
            negative.writeVarInt(-5);
            assertThrows(IllegalArgumentException.class, () -> DataCatalogSyncPayload.STREAM_CODEC.decode(negative));
        } finally {
            negative.release();
        }

        // 合法上限内但剩余字节明显不足的截断包必须被拒绝。
        RegistryFriendlyByteBuf truncated = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        try {
            truncated.writeVarInt(128);
            assertThrows(IllegalArgumentException.class, () -> DataCatalogSyncPayload.STREAM_CODEC.decode(truncated));
        } finally {
            truncated.release();
        }
    }

    @Test
    void equipmentDataLoaderRejectsOutOfRangeWeaponAndAircraftSpecs() {
        Map<ResourceLocation, JsonElement> inputs = new LinkedHashMap<>();
        inputs.put(id("oom_torpedo"), JsonParser.parseString("""
                {
                  "category": "torpedo_launcher",
                  "max_damage": 600,
                  "torpedo_use": "universal",
                  "combat": {
                    "barrels": 999999,
                    "ammo_cost_per_shot": 1,
                    "reload_ticks": 100,
                    "muzzle_speed": 0.85,
                    "effective_range": 80.0
                  }
                }
                """));
        inputs.put(id("bad_aircraft_ammo_order"), JsonParser.parseString("""
                {
                  "category": "fighter",
                  "max_damage": 600,
                  "fuel_capacity": 2000,
                  "aircraft": {
                    "role": "fighter",
                    "ammo_type": "anti_aircraft_shell",
                    "min_sortie_ammo": 5,
                    "max_sortie_ammo": 2,
                    "ammo_per_attack": 1,
                    "max_battle_hp": 20.0,
                    "cruise_altitude": 12.0,
                    "max_operating_radius": 96.0,
                    "cruise_speed": 1.4,
                    "dive_speed": 1.8
                  }
                }
                """));
        inputs.put(id("bad_aircraft_dive_speed"), JsonParser.parseString("""
                {
                  "category": "fighter",
                  "max_damage": 600,
                  "fuel_capacity": 2000,
                  "aircraft": {
                    "role": "fighter",
                    "ammo_type": "anti_aircraft_shell",
                    "min_sortie_ammo": 1,
                    "max_sortie_ammo": 2,
                    "ammo_per_attack": 1,
                    "max_battle_hp": 20.0,
                    "cruise_altitude": 12.0,
                    "max_operating_radius": 96.0,
                    "cruise_speed": 2.0,
                    "dive_speed": 1.0
                  }
                }
                """));

        EquipmentDataLoader.Bundle bundle = EquipmentDataLoader.parseAll(inputs);
        assertTrue(bundle.definitions().isEmpty());
        assertTrue(bundle.weapons().isEmpty());
        assertTrue(bundle.aircraft().isEmpty());
    }

    @Test
    void activeSortieRecordPersistsCreativeFreeFlag() {
        var creativeSortie = new PlayerRiggingData.ActiveSortieRecord(
                0, id("phantom_fg1"), AircraftTacticalMode.CAP,
                Optional.of(AmmunitionType.ANTI_AIRCRAFT_SHELL), 6, 24.0F, 24.0F, 120L, 2000, true);
        JsonElement encoded = PlayerRiggingData.ActiveSortieRecord.CODEC.encodeStart(JsonOps.INSTANCE, creativeSortie).getOrThrow();
        var decoded = PlayerRiggingData.ActiveSortieRecord.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(creativeSortie, decoded);
        assertTrue(decoded.creativeFree());

        // 缺省 creative_free 默认按生存实付（false）解析。
        JsonObject legacyObj = encoded.getAsJsonObject().deepCopy();
        legacyObj.remove("creative_free");
        var decodedDefault = PlayerRiggingData.ActiveSortieRecord.CODEC.parse(JsonOps.INSTANCE, legacyObj).getOrThrow();
        assertFalse(decodedDefault.creativeFree());
    }

    @Test
    void abyssalCatalogRevisionBumpsAndSpecValidatesBounds() {
        long rev0 = AbyssalShipSpecCatalog.revision();
        try {
            AbyssalShipSpecCatalog.replaceAll(AbyssalShipSpecCatalog.BUILTINS);
            long rev1 = AbyssalShipSpecCatalog.revision();
            assertTrue(rev1 > rev0);
        } finally {
            AbyssalShipSpecCatalog.resetToBuiltins();
        }
        assertTrue(AbyssalShipSpecCatalog.revision() > rev0 + 1);

        // telegraph_ticks == 0 允许（即时攻击），极端越界/NaN 参数被构造器拒绝。
        AbyssalShipSpec zeroTelegraph = new AbyssalShipSpec(
                "instant_cruiser", 200.0, 10.0, 2.0, 0.10,
                40.0, 15.0, 35.0, 60, 0, 2, 4, 10.0F, 1.5F, 0.03F, 1.8F);
        assertEquals(0, zeroTelegraph.telegraphTicks());
        assertThrows(IllegalArgumentException.class, () -> new AbyssalShipSpec(
                "bad_volley", 200.0, 10.0, 2.0, 0.10,
                40.0, 15.0, 35.0, 60, 10, 999, 4, 10.0F, 1.5F, 0.03F, 1.8F));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }
}
