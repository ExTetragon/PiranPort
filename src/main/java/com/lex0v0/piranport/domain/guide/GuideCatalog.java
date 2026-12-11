package com.lex0v0.piranport.domain.guide;

import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 《港区指南》静态不可变全书目录（6 章 + 动态运行期参数占位替换，避免数值调参后文案脱节）。
public final class GuideCatalog {
    private static final List<GuideChapterSpecs.Chapter> CHAPTERS = List.of(
            buildChapter1GettingStarted(),
            buildChapter2SeaAirCombat(),
            buildChapter3MilitaryIndustry(),
            buildChapter4HarborLogistics(),
            buildChapter5OceanExploration(),
            buildChapter6SeaCampaigns()
    );

    private static final Map<GuideChapterId, GuideChapterSpecs.Chapter> BY_ID = indexChapters(CHAPTERS);

    private GuideCatalog() {}

    public static List<GuideChapterSpecs.Chapter> all() {
        return CHAPTERS;
    }

    public static GuideChapterSpecs.Chapter get(@Nullable GuideChapterId id) {
        if (id == null) {
            return CHAPTERS.getFirst();
        }
        return BY_ID.getOrDefault(id, CHAPTERS.getFirst());
    }

    public static String interpolateLiveMetrics(String raw) {
        if (raw == null || !raw.contains("{")) {
            return raw == null ? "" : raw;
        }
        int shipCount = ShipDefinitions.all().size();
        int exclusiveShips = (int) ShipDefinitions.all().stream().filter(s -> s.tier() == NavalTier.T4).count();
        int equipCount = EquipmentDefinitions.all().size();
        int exclusiveEquip = (int) EquipmentDefinitions.all().stream().filter(e -> e.tier() == NavalTier.T4).count();
        int dishCount = Math.max(48, NpcCatalog.canteenCuisines().stream()
                .mapToInt(c -> c.dishes().size()).sum());
        return raw
                .replace("{ships}", Integer.toString(shipCount))
                .replace("{standard_ships}", Integer.toString(shipCount - exclusiveShips))
                .replace("{equipment}", Integer.toString(equipCount))
                .replace("{standard_equipment}", Integer.toString(equipCount - exclusiveEquip))
                .replace("{exclusive_equipment}", Integer.toString(exclusiveEquip))
                .replace("{aircraft}", Integer.toString(AircraftCombatCatalog.all().size()))
                .replace("{dishes}", Integer.toString(dishCount))
                .replace("{campaigns}", "12");
    }

    private static Map<GuideChapterId, GuideChapterSpecs.Chapter> indexChapters(List<GuideChapterSpecs.Chapter> list) {
        Map<GuideChapterId, GuideChapterSpecs.Chapter> map = new EnumMap<>(GuideChapterId.class);
        for (GuideChapterSpecs.Chapter chapter : list) {
            map.put(chapter.id(), chapter);
        }
        return Map.copyOf(map);
    }

    private static ResourceLocation adv(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    private static GuideChapterSpecs.Chapter buildChapter1GettingStarted() {
        return new GuideChapterSpecs.Chapter(
                GuideChapterId.GETTING_STARTED,
                ResourceLocation.fromNamespaceAndPath("piranport", "starter_ship_pack"),
                List.of(adv("story/root"), adv("story/first_rigging_core")),
                List.of(
                        new GuideChapterSpecs.Section(
                                "arrival",
                                "guide.piranport.ch1.s1.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch1.s1.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch1.s1.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("starter_ship_pack", "guide.piranport.item.starter_pack"),
                                                GuideBlock.ItemEntry.ofItem("rigging_core", "guide.piranport.item.rigging_core"),
                                                GuideBlock.ItemEntry.ofItem("fuel_oil_bucket", "guide.piranport.item.fuel_oil"),
                                                GuideBlock.ItemEntry.ofItem("high_explosive_shell", "guide.piranport.item.he_shell")
                                        ))
                                )),
                        new GuideChapterSpecs.Section(
                                "controls",
                                "guide.piranport.ch1.s2.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch1.s2.heading"),
                                        new GuideBlock.KeybindRow("key.piranport.open_rigging", "guide.piranport.key.open_rigging", "guide.piranport.ch1.key.open_rigging"),
                                        new GuideBlock.KeybindRow("key.piranport.toggle_fire_control", "guide.piranport.key.transform", "guide.piranport.ch1.key.transform"),
                                        new GuideBlock.KeybindRow("key.piranport.toggle_fire_control", "guide.piranport.key.fire_control", "guide.piranport.ch1.key.fire_control"),
                                        new GuideBlock.Callout(GuideBlock.CalloutKind.WARNING, "guide.piranport.ch1.callout.title", "guide.piranport.ch1.callout.body")
                                ))
                ));
    }

    private static GuideChapterSpecs.Chapter buildChapter2SeaAirCombat() {
        return new GuideChapterSpecs.Chapter(
                GuideChapterId.SEA_AIR_COMBAT,
                ResourceLocation.fromNamespaceAndPath("piranport", "main_gun"),
                List.of(adv("story/first_equipment")),
                List.of(
                        new GuideChapterSpecs.Section(
                                "ordnance",
                                "guide.piranport.ch2.s1.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch2.s1.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch2.s1.body"),
                                        new GuideBlock.KeybindRow("key.piranport.tactical_wheel", "guide.piranport.key.wheel", "guide.piranport.ch2.key.wheel"),
                                        new GuideBlock.KeybindRow("key.piranport.lock_target", "guide.piranport.key.lock", "guide.piranport.ch2.key.lock"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("high_explosive_shell", "guide.piranport.item.he_shell"),
                                                GuideBlock.ItemEntry.ofItem("armor_piercing_shell", "guide.piranport.item.ap_shell"),
                                                GuideBlock.ItemEntry.ofItem("straight_running_torpedo", "guide.piranport.item.torp_straight"),
                                                GuideBlock.ItemEntry.ofItem("guided_torpedo", "guide.piranport.item.torp_guided")
                                        ))
                                )),
                        new GuideChapterSpecs.Section(
                                "air_sub",
                                "guide.piranport.ch2.s2.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch2.s2.heading"),
                                        new GuideBlock.KeybindRow("key.piranport.sub_dive", "guide.piranport.key.sub_dive", "guide.piranport.ch2.key.sub_dive"),
                                        new GuideBlock.Paragraph("guide.piranport.ch2.s2.body"),
                                        new GuideBlock.Callout(GuideBlock.CalloutKind.INFO, "guide.piranport.ch2.callout.title", "guide.piranport.ch2.callout.body")
                                ))
                ));
    }

    private static GuideChapterSpecs.Chapter buildChapter3MilitaryIndustry() {
        return new GuideChapterSpecs.Chapter(
                GuideChapterId.MILITARY_INDUSTRY,
                ResourceLocation.fromNamespaceAndPath("piranport", "shipyard"),
                List.of(
                        adv("story/gather_minerals"),
                        adv("story/oil_refinery"),
                        adv("story/refine_fuel"),
                        adv("story/military_industry"),
                        adv("story/full_military_trio")),
                List.of(
                        new GuideChapterSpecs.Section(
                                "resources",
                                "guide.piranport.ch3.s1.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch3.s1.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch3.s1.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("crude_oil_bucket", "guide.piranport.item.crude_oil"),
                                                GuideBlock.ItemEntry.ofItem("fuel_oil_bucket", "guide.piranport.item.fuel_oil"),
                                                GuideBlock.ItemEntry.ofItem("oil_refinery", "guide.piranport.item.oil_refinery"),
                                                GuideBlock.ItemEntry.ofItem("fuel_barrel", "guide.piranport.item.fuel_barrel")
                                        ))
                                )),
                        new GuideChapterSpecs.Section(
                                "workshops",
                                "guide.piranport.ch3.s2.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch3.s2.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch3.s2.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("shipyard", "guide.piranport.item.shipyard"),
                                                GuideBlock.ItemEntry.ofItem("development_factory", "guide.piranport.item.dev_factory"),
                                                GuideBlock.ItemEntry.ofItem("ammunition_factory", "guide.piranport.item.ammo_factory"),
                                                GuideBlock.ItemEntry.ofItem("ship_blueprint", "guide.piranport.item.ship_bp"),
                                                GuideBlock.ItemEntry.ofItem("equipment_blueprint", "guide.piranport.item.equip_bp")
                                        )),
                                        new GuideBlock.Callout(GuideBlock.CalloutKind.INTEGRATION, "guide.piranport.ch3.callout.title", "guide.piranport.ch3.callout.body")
                                ))
                ));
    }

    private static GuideChapterSpecs.Chapter buildChapter4HarborLogistics() {
        return new GuideChapterSpecs.Chapter(
                GuideChapterId.HARBOR_LOGISTICS,
                ResourceLocation.fromNamespaceAndPath("piranport", "admiralty"),
                List.of(
                        adv("story/build_admiralty"),
                        adv("story/taste_canteen"),
                        adv("story/port_automation"),
                        adv("story/all_harbor_buildings")),
                List.of(
                        new GuideChapterSpecs.Section(
                                "admiralty",
                                "guide.piranport.ch4.s1.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch4.s1.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch4.s1.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("admiralty", "guide.piranport.item.admiralty"),
                                                GuideBlock.ItemEntry.ofItem("admiralty_terminal", "guide.piranport.item.terminal"),
                                                GuideBlock.ItemEntry.ofItem("port_refinery", "guide.piranport.item.port_refinery"),
                                                GuideBlock.ItemEntry.ofItem("expedition_desk", "guide.piranport.item.expedition")
                                        ))
                                )),
                        new GuideChapterSpecs.Section(
                                "facilities",
                                "guide.piranport.ch4.s2.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch4.s2.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch4.s2.body")
                                )),
                        new GuideChapterSpecs.Section(
                                "canteen",
                                "guide.piranport.ch4.s3.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch4.s3.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch4.s3.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("harbor_canteen", "guide.piranport.item.canteen"),
                                                GuideBlock.ItemEntry.ofItem("engineering_bureau", "guide.piranport.item.engineering"),
                                                GuideBlock.ItemEntry.ofItem("harbor_shop", "guide.piranport.item.shop"),
                                                GuideBlock.ItemEntry.ofItem("harbor_academy", "guide.piranport.item.academy")
                                        ))
                                ))
                ));
    }

    private static GuideChapterSpecs.Chapter buildChapter5OceanExploration() {
        return new GuideChapterSpecs.Chapter(
                GuideChapterId.OCEAN_EXPLORATION,
                ResourceLocation.fromNamespaceAndPath("piranport", "abyssal_portal_frame"),
                List.of(
                        adv("exploration/discover_portal_ruin"),
                        adv("exploration/bind_homing_buoy"),
                        adv("exploration/enter_abyssal_will"),
                        adv("exploration/first_expedition")),
                List.of(
                        new GuideChapterSpecs.Section(
                                "ruins",
                                "guide.piranport.ch5.s1.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch5.s1.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch5.s1.body")
                                )),
                        new GuideChapterSpecs.Section(
                                "portal",
                                "guide.piranport.ch5.s2.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch5.s2.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch5.s2.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("abyssal_portal_frame", "guide.piranport.item.portal_frame"),
                                                GuideBlock.ItemEntry.ofItem("abyssal_portal_fragment", "guide.piranport.item.portal_fragment"),
                                                GuideBlock.ItemEntry.ofItem("homing_buoy", "guide.piranport.item.homing_buoy"),
                                                GuideBlock.ItemEntry.ofItem("sea_chart_locator", "guide.piranport.item.sea_chart")
                                        )),
                                        new GuideBlock.Callout(GuideBlock.CalloutKind.WARNING, "guide.piranport.ch5.callout.title", "guide.piranport.ch5.callout.body"),
                                        new GuideBlock.QuickJump(GuideChapterId.SEA_CAMPAIGNS, "guide.piranport.jump.ch6")
                                ))
                ));
    }

    private static GuideChapterSpecs.Chapter buildChapter6SeaCampaigns() {
        return new GuideChapterSpecs.Chapter(
                GuideChapterId.SEA_CAMPAIGNS,
                ResourceLocation.fromNamespaceAndPath("piranport", "abyssal_combat_archive"),
                List.of(
                        adv("exploration/first_sea_campaign"),
                        adv("exploration/ominous_sea_campaign"),
                        adv("exploration/first_decisive_victory"),
                        adv("exploration/decisive_unweakened_clear")),
                List.of(
                        new GuideChapterSpecs.Section(
                                "campaigns",
                                "guide.piranport.ch6.s1.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch6.s1.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch6.s1.body"),
                                        new GuideBlock.ItemStrip(List.of(
                                                GuideBlock.ItemEntry.ofItem("abyssal_combat_archive", "guide.piranport.item.archive"),
                                                GuideBlock.ItemEntry.ofItem("naval_target_buoy", "guide.piranport.item.target_beacon"),
                                                GuideBlock.ItemEntry.ofEquipment("main_gun", "experimental_coilgun", "guide.piranport.item.coilgun"),
                                                GuideBlock.ItemEntry.ofEquipment("bomber", "b25_doolittle", "guide.piranport.item.b25")
                                        ))
                                )),
                        new GuideChapterSpecs.Section(
                                "decisive",
                                "guide.piranport.ch6.s2.heading",
                                List.of(
                                        new GuideBlock.Heading("guide.piranport.ch6.s2.heading"),
                                        new GuideBlock.Paragraph("guide.piranport.ch6.s2.body"),
                                        new GuideBlock.QuickJump(GuideChapterId.GETTING_STARTED, "guide.piranport.jump.ch1")
                                ))
                ));
    }
}
