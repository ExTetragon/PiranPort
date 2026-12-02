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

// 0.3.0 / 0.3.1 主世界海洋结构无启动纯静态资源契约测试：验证全部 7 个 .nbt 模板、structure_set 互斥与配置一致性。
final class OverworldStructuresUnitTest {
    private static final List<String> ALL_TEMPLATES = List.of(
            "data/piranport/structure/abyssal_portal_ruin/surface_pillar.nbt",
            "data/piranport/structure/abyssal_portal_ruin/surface_pier.nbt",
            "data/piranport/structure/abyssal_portal_ruin/surface_arch.nbt",
            "data/piranport/structure/abyssal_portal_ruin/submerged_ruin.nbt",
            "data/piranport/structure/abyssal_supply_station/floating_berth.nbt",
            "data/piranport/structure/abyssal_supply_station/sunken_barge.nbt",
            "data/piranport/structure/abyssal_supply_station/fuel_depot.nbt"
    );

    @Test
    void allSevenStructureTemplatesAreValidGzipNbtResources() throws IOException {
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
    void structureSetExclusionPreventsOverlapWithoutOverSpacing() throws IOException {
        JsonObject portalSet = readJson("data/piranport/worldgen/structure_set/abyssal_portal_ruin.json");
        JsonObject supplySet = readJson("data/piranport/worldgen/structure_set/abyssal_supply_station.json");

        JsonObject portalPlacement = portalSet.getAsJsonObject("placement");
        assertEquals(34, portalPlacement.get("spacing").getAsInt());
        assertEquals(14, portalPlacement.get("separation").getAsInt());

        JsonObject supplyPlacement = supplySet.getAsJsonObject("placement");
        assertEquals(30, supplyPlacement.get("spacing").getAsInt());
        assertEquals(12, supplyPlacement.get("separation").getAsInt());

        JsonObject exclusion = supplyPlacement.getAsJsonObject("exclusion_zone");
        assertNotNull(exclusion, "supply_station must define exclusion_zone to prevent clipping into portal_ruin");
        assertEquals("piranport:abyssal_portal_ruin", exclusion.get("other_set").getAsString());
        assertEquals(1, exclusion.get("chunk_count").getAsInt());
    }

    private static JsonObject readJson(String path) throws IOException {
        try (InputStream in = OverworldStructuresUnitTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, "Missing resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
