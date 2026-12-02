package com.lex0v0.piranport.content.worldgen.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

// 0.3.0 / 0.3.1 / 0.3.2 主世界海洋与沿海结构无启动纯静态契约测试：
// 验证全部 17 份 .nbt 模板、structure_set 互斥与 3D 低频斑块噪声的连续非均匀分布。
final class OverworldStructuresUnitTest {
    private static final List<String> ALL_TEMPLATES = List.of(
            "data/piranport/structure/abyssal_portal_ruin/surface_pillar.nbt",
            "data/piranport/structure/abyssal_portal_ruin/surface_pier.nbt",
            "data/piranport/structure/abyssal_portal_ruin/surface_arch.nbt",
            "data/piranport/structure/abyssal_portal_ruin/submerged_ruin.nbt",
            "data/piranport/structure/abyssal_supply_station/floating_berth.nbt",
            "data/piranport/structure/abyssal_supply_station/sunken_barge.nbt",
            "data/piranport/structure/abyssal_supply_station/fuel_depot.nbt",
            "data/piranport/structure/abyssal_outpost/runway_pier.nbt",
            "data/piranport/structure/abyssal_outpost/runway_quay.nbt",
            "data/piranport/structure/abyssal_outpost/wing_tower_a.nbt",
            "data/piranport/structure/abyssal_outpost/wing_tower_b.nbt",
            "data/piranport/structure/abyssal_outpost/wing_hangar_a.nbt",
            "data/piranport/structure/abyssal_outpost/wing_hangar_b.nbt",
            "data/piranport/structure/abyssal_outpost/wing_berth_a.nbt",
            "data/piranport/structure/abyssal_outpost/wing_berth_b.nbt",
            "data/piranport/structure/abyssal_outpost/wing_landgate_a.nbt",
            "data/piranport/structure/abyssal_outpost/wing_landgate_b.nbt",
            "data/piranport/structure/abyssal_base/core_citadel.nbt",
            "data/piranport/structure/abyssal_base/wing_runway_b.nbt",
            "data/piranport/structure/abyssal_base/wing_heavy_hangar.nbt",
            "data/piranport/structure/abyssal_base/wing_sub_pen_a.nbt",
            "data/piranport/structure/abyssal_base/wing_sub_pen_b.nbt",
            "data/piranport/structure/abyssal_base/wing_berth_heavy.nbt",
            "data/piranport/structure/abyssal_base/wing_baffle_a.nbt",
            "data/piranport/structure/abyssal_base/wing_baffle_b.nbt"
    );

    @Test
    void allSeventeenStructureTemplatesAreValidGzipNbtResources() throws IOException {
        ClassLoader cl = OverworldStructuresUnitTest.class.getClassLoader();
        for (String path : ALL_TEMPLATES) {
            try (InputStream raw = cl.getResourceAsStream(path)) {
                assertNotNull(raw, "Missing structure template on classpath: " + path);
                try (GZIPInputStream gzip = new GZIPInputStream(raw)) {
                    byte[] payload = gzip.readAllBytes();
                    assertTrue(payload.length > 64, "Template NBT payload unexpectedly small: " + path);
                    assertEquals(10, payload[0], "Root NBT tag must be TAG_Compound (10) in " + path);
                }
            }
        }
    }

    @Test
    void structureSetExclusionsMatch030To032Design() throws IOException {
        JsonObject portalSet = readJson("data/piranport/worldgen/structure_set/abyssal_portal_ruin.json");
        JsonObject supplySet = readJson("data/piranport/worldgen/structure_set/abyssal_supply_station.json");
        JsonObject outpostSet = readJson("data/piranport/worldgen/structure_set/abyssal_outpost.json");
        JsonObject coastalSet = readJson("data/piranport/worldgen/structure_set/abyssal_coastal_outpost.json");

        assertEquals(34, portalSet.getAsJsonObject("placement").get("spacing").getAsInt());
        assertEquals(14, portalSet.getAsJsonObject("placement").get("separation").getAsInt());

        JsonObject supplyPlacement = supplySet.getAsJsonObject("placement");
        assertEquals(30, supplyPlacement.get("spacing").getAsInt());
        assertEquals(12, supplyPlacement.get("separation").getAsInt());
        assertEquals("piranport:abyssal_portal_ruin",
                supplyPlacement.getAsJsonObject("exclusion_zone").get("other_set").getAsString());

        JsonObject outpostPlacement = outpostSet.getAsJsonObject("placement");
        assertEquals(48, outpostPlacement.get("spacing").getAsInt());
        assertEquals(20, outpostPlacement.get("separation").getAsInt());
        assertEquals(2, outpostPlacement.getAsJsonObject("exclusion_zone").get("chunk_count").getAsInt());

        JsonObject coastalPlacement = coastalSet.getAsJsonObject("placement");
        assertEquals(26, coastalPlacement.get("spacing").getAsInt());
        assertEquals(10, coastalPlacement.get("separation").getAsInt());
        assertEquals("piranport:abyssal_outpost",
                coastalPlacement.getAsJsonObject("exclusion_zone").get("other_set").getAsString());
        assertEquals(6, coastalPlacement.getAsJsonObject("exclusion_zone").get("chunk_count").getAsInt());

        JsonObject baseSet = readJson("data/piranport/worldgen/structure_set/abyssal_base.json");
        JsonObject basePlacement = baseSet.getAsJsonObject("placement");
        assertEquals(56, basePlacement.get("spacing").getAsInt());
        assertEquals(24, basePlacement.get("separation").getAsInt());
        assertEquals("piranport:abyssal_outpost",
                basePlacement.getAsJsonObject("exclusion_zone").get("other_set").getAsString());
        assertEquals(4, basePlacement.getAsJsonObject("exclusion_zone").get("chunk_count").getAsInt());
    }

    @Test
    void abyssalWatersBiomeNoiseHasCoherentDeepOceanCoverage() {
        int hits = 0;
        int total = 0;
        long seed = 918273645L;
        for (int qx = -400; qx < 400; qx += 8) {
            for (int qz = -400; qz < 400; qz += 8) {
                float v = com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection.sampleRegionNoise(qx, qz, seed);
                assertTrue(v >= 0.0F && v <= 1.0F);
                if (com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection.isAbyssalRegion(qx, qz, seed)) {
                    hits++;
                }
                total++;
            }
        }
        double ratio = (double) hits / total;
        // 零前置深渊海域斑块应占据约 8%–24% 的深海面积，且完全可复现。
        assertTrue(ratio >= 0.08 && ratio <= 0.24, "Expected abyssal_waters coverage in 8%-24%, got " + ratio);
        assertEquals(
                com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection.sampleRegionNoise(42, -88, seed),
                com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection.sampleRegionNoise(42, -88, seed));
    }

    @Test
    void patchWeatheringNoiseIsSpatiallyClusteredNotWhiteNoise() {
        int cleanCount = 0;
        int weatheredCount = 0;
        double adjDiffSum = 0.0;
        int samples = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                float v = AbyssalMarineWeatheringProcessor.samplePatchNoise(x, 65, z);
                assertTrue(v >= 0.0F && v <= 1.0F);
                if (v < 0.45F) cleanCount++;
                if (v > 0.65F) weatheredCount++;
                float vx = AbyssalMarineWeatheringProcessor.samplePatchNoise(x + 1, 65, z);
                adjDiffSum += Math.abs(v - vx);
                samples++;
            }
        }
        double meanAdjDiff = adjDiffSum / samples;
        // 纯白噪声相邻差均值约 0.33；尺度 4.5 格的三线性低频斑块噪声相邻差应显著小于 0.14，且同时具备整洁区与斑块区。
        assertTrue(meanAdjDiff < 0.14, "Patch noise must be spatially smooth/clustered, got meanAdjDiff=" + meanAdjDiff);
        assertTrue(cleanCount > 150 && weatheredCount > 80,
                "Patch noise must leave both clean zones and weathered clusters: clean=" + cleanCount + ", weathered=" + weatheredCount);
    }

    private static JsonObject readJson(String path) throws IOException {
        try (InputStream in = OverworldStructuresUnitTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, "Missing resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
