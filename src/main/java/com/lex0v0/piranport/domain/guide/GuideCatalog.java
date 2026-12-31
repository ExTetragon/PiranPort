package com.lex0v0.piranport.domain.guide;

import com.lex0v0.piranport.domain.guide.GuideBlock.BulletList;
import com.lex0v0.piranport.domain.guide.GuideBlock.Callout;
import com.lex0v0.piranport.domain.guide.GuideBlock.CalloutKind;
import com.lex0v0.piranport.domain.guide.GuideBlock.FactRow;
import com.lex0v0.piranport.domain.guide.GuideBlock.FactTable;
import com.lex0v0.piranport.domain.guide.GuideBlock.ItemEntry;
import com.lex0v0.piranport.domain.guide.GuideBlock.ItemKind;
import com.lex0v0.piranport.domain.guide.GuideBlock.ItemStrip;
import com.lex0v0.piranport.domain.guide.GuideBlock.KeybindRow;
import com.lex0v0.piranport.domain.guide.GuideBlock.Paragraph;
import com.lex0v0.piranport.domain.guide.GuideBlock.QuickJump;
import com.lex0v0.piranport.domain.guide.GuideBlock.SubHeading;
import com.lex0v0.piranport.domain.guide.GuideChapterSpecs.Chapter;
import com.lex0v0.piranport.domain.guide.GuideChapterSpecs.Section;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 章序、节序和导航共用同一份目录。只保存语言键和引用，不依赖游戏会话。
public final class GuideCatalog {
    private static final List<Chapter> CHAPTERS = List.of(gettingStarted(), seaAirCombat(), militaryIndustry(),
            harborLogistics(), oceanExploration(), seaCampaigns());
    private static final Map<GuideLocation, Section> SECTIONS = index();
    private static final List<GuideLocation> ORDER = List.copyOf(SECTIONS.keySet());
    private static final Pattern FIELD = Pattern.compile("\\{([a-z_]+)}");
    public static final int BUILTIN_CAMPAIGNS = 12;
    private static final Map<String, Integer> BUILTINS = Map.ofEntries(
            Map.entry("ships", 24), Map.entry("equipment", 72), Map.entry("aircraft", 16),
            Map.entry("standard_ships", 21), Map.entry("standard_equipment", 67), Map.entry("exclusive_equipment", 5),
            Map.entry("engineering_nodes", 20), Map.entry("tactics", 10), Map.entry("dishes", 48),
            Map.entry("expeditions", 12), Map.entry("abyssal_ships", 52),
            Map.entry("campaigns", BUILTIN_CAMPAIGNS), Map.entry("min_fuel", 100));

    private GuideCatalog() {}

    private static Map<GuideLocation, Section> index() {
        Map<GuideLocation, Section> sections = new LinkedHashMap<>();
        for (Chapter chapter : CHAPTERS) {
            for (Section section : chapter.sections()) {
                GuideLocation location = new GuideLocation(chapter.id(), section.id());
                if (sections.put(location, section) != null) throw new IllegalStateException("Duplicate " + location);
            }
        }
        return sections;
    }

    public static List<Chapter> all() { return CHAPTERS; }
    public static List<GuideLocation> order() { return ORDER; }
    public static Chapter get(@Nullable GuideChapterId id) { return CHAPTERS.get(id == null ? 0 : id.ordinal()); }
    public static Section section(GuideLocation location) { return SECTIONS.get(location); }

    public static GuideLocation first(GuideChapterId chapter) {
        return new GuideLocation(chapter, get(chapter).sections().getFirst().id());
    }

    public static @Nullable GuideLocation find(GuideChapterId chapter, @Nullable String sectionId) {
        if (sectionId == null || sectionId.isBlank()) return first(chapter);
        GuideLocation target = new GuideLocation(chapter, sectionId);
        return SECTIONS.containsKey(target) ? target : null;
    }

    public static String interpolateLiveMetrics(String raw) {
        return interpolateLiveMetrics(raw, BUILTINS);
    }

    public static String interpolateLiveMetrics(String raw, Map<String, Integer> values) {
        if (raw == null || !raw.contains("{")) return raw == null ? "" : raw;
        return FIELD.matcher(raw).replaceAll(match -> {
            Integer value = values.get(match.group(1));
            return value == null ? "—" : value.toString();
        });
    }

    private static ResourceLocation adv(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    private static Chapter gettingStarted() {
        return new Chapter(GuideChapterId.GETTING_STARTED,
                ResourceLocation.fromNamespaceAndPath("piranport", "starter_ship_pack"),
                List.of(adv("story/root"),
                        adv("story/first_rigging_core"),
                        adv("combat/first_transform"),
                        adv("combat/first_abyssal_kill")),
                List.of(starterPackSection(),
                        riggingPanelSection(),
                        transformNavigationSection(),
                        hudWheelDisplaySection()));
    }

    private static Section starterPackSection() {
        return new Section("starter_pack",
                "guide.piranport.section.getting_started.starter_pack.title",
                "guide.piranport.section.getting_started.starter_pack.nav", List.of(
                new Paragraph("guide.piranport.section.getting_started.starter_pack.intro"),
                new SubHeading("guide.piranport.section.getting_started.starter_pack.heading.supplies"),
                new BulletList(List.of(
                        "guide.piranport.section.getting_started.starter_pack.bullet.loadout",
                        "guide.piranport.section.getting_started.starter_pack.bullet.help",
                        "guide.piranport.section.getting_started.starter_pack.bullet.hotkey")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("starter_ship_pack",
                                "guide.piranport.section.getting_started.starter_pack.item.starter_ship_pack"),
                        ItemEntry.ofItem("rigging_core", ItemKind.STARTER_CORE,
                                "guide.piranport.section.getting_started.starter_pack.item.rigging_core"),
                        ItemEntry.ofItem("fuel_oil_bucket",
                                "guide.piranport.section.getting_started.starter_pack.item.fuel_oil_bucket"),
                        ItemEntry.ofItem("high_explosive_shell",
                                "guide.piranport.section.getting_started.starter_pack.item.high_explosive_shell"))),
                new Callout(CalloutKind.INFO,
                        "guide.piranport.section.getting_started.starter_pack.callout.info.title",
                        "guide.piranport.section.getting_started.starter_pack.callout.info.body")));
    }

    private static Section riggingPanelSection() {
        return new Section("rigging_panel",
                "guide.piranport.section.getting_started.rigging_panel.title",
                "guide.piranport.section.getting_started.rigging_panel.nav", List.of(
                new Paragraph("guide.piranport.section.getting_started.rigging_panel.intro"),
                new KeybindRow("key.piranport.open_rigging", null,
                        "guide.piranport.section.getting_started.rigging_panel.key.panel.description"),
                new SubHeading("guide.piranport.section.getting_started.rigging_panel.heading.capacity"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.getting_started.rigging_panel.table.capacity.small.name",
                                "guide.piranport.section.getting_started.rigging_panel.table.capacity.small.value"),
                        new FactRow("guide.piranport.section.getting_started.rigging_panel.table.capacity.medium.name",
                                "guide.piranport.section.getting_started.rigging_panel.table.capacity.medium.value"),
                        new FactRow("guide.piranport.section.getting_started.rigging_panel.table.capacity.large.name",
                                "guide.piranport.section.getting_started.rigging_panel.table.capacity.large.value"))),
                new SubHeading("guide.piranport.section.getting_started.rigging_panel.heading.upkeep"),
                new BulletList(List.of(
                        "guide.piranport.section.getting_started.rigging_panel.bullet.compatibility",
                        "guide.piranport.section.getting_started.rigging_panel.bullet.warmup",
                        "guide.piranport.section.getting_started.rigging_panel.bullet.cargo",
                        "guide.piranport.section.getting_started.rigging_panel.bullet.proficiency")),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.getting_started.rigging_panel.callout.warning.title",
                        "guide.piranport.section.getting_started.rigging_panel.callout.warning.body")));
    }

    private static Section transformNavigationSection() {
        return new Section("transform_navigation",
                "guide.piranport.section.getting_started.transform_navigation.title",
                "guide.piranport.section.getting_started.transform_navigation.nav", List.of(
                new Paragraph("guide.piranport.section.getting_started.transform_navigation.intro"),
                new KeybindRow("key.piranport.toggle_fire_control", "guide.piranport.section.getting_started.transform_navigation.key.transform.label",
                        "guide.piranport.section.getting_started.transform_navigation.key.transform.description"),
                new KeybindRow("key.piranport.toggle_fire_control", "guide.piranport.section.getting_started.transform_navigation.key.combat.label",
                        "guide.piranport.section.getting_started.transform_navigation.key.combat.description"),
                new KeybindRow("key.piranport.sub_dive", null,
                        "guide.piranport.section.getting_started.transform_navigation.key.dive.description"),
                new SubHeading("guide.piranport.section.getting_started.transform_navigation.heading.sailing"),
                new BulletList(List.of(
                        "guide.piranport.section.getting_started.transform_navigation.bullet.movement",
                        "guide.piranport.section.getting_started.transform_navigation.bullet.jump",
                        "guide.piranport.section.getting_started.transform_navigation.bullet.fire",
                        "guide.piranport.section.getting_started.transform_navigation.bullet.dive")),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.getting_started.transform_navigation.callout.warning.title",
                        "guide.piranport.section.getting_started.transform_navigation.callout.warning.body")));
    }

    private static Section hudWheelDisplaySection() {
        return new Section("hud_wheel_display",
                "guide.piranport.section.getting_started.hud_wheel_display.title",
                "guide.piranport.section.getting_started.hud_wheel_display.nav", List.of(
                new Paragraph("guide.piranport.section.getting_started.hud_wheel_display.intro"),
                new KeybindRow("key.piranport.tactical_wheel", "guide.piranport.section.getting_started.hud_wheel_display.key.wheel.label",
                        "guide.piranport.section.getting_started.hud_wheel_display.key.wheel.description"),
                new SubHeading("guide.piranport.section.getting_started.hud_wheel_display.heading.wheel"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.getting_started.hud_wheel_display.table.wheel.weapons.name",
                                "guide.piranport.section.getting_started.hud_wheel_display.table.wheel.weapons.value"),
                        new FactRow("guide.piranport.section.getting_started.hud_wheel_display.table.wheel.aviation.name",
                                "guide.piranport.section.getting_started.hud_wheel_display.table.wheel.aviation.value"),
                        new FactRow("guide.piranport.section.getting_started.hud_wheel_display.table.wheel.switches.name",
                                "guide.piranport.section.getting_started.hud_wheel_display.table.wheel.switches.value"),
                        new FactRow("guide.piranport.section.getting_started.hud_wheel_display.table.wheel.rigging.name",
                                "guide.piranport.section.getting_started.hud_wheel_display.table.wheel.rigging.value"))),
                new SubHeading("guide.piranport.section.getting_started.hud_wheel_display.heading.layout"),
                new BulletList(List.of(
                        "guide.piranport.section.getting_started.hud_wheel_display.bullet.editor",
                        "guide.piranport.section.getting_started.hud_wheel_display.bullet.appearance"))));
    }

    private static Chapter seaAirCombat() {
        return new Chapter(GuideChapterId.SEA_AIR_COMBAT,
                ResourceLocation.fromNamespaceAndPath("piranport", "main_gun"),
                List.of(adv("story/first_equipment"),
                        adv("combat/torpedo_flood"),
                        adv("combat/asw_hunter"),
                        adv("combat/air_sortie"),
                        adv("combat/air_defense_ace"),
                        adv("combat/missile_strike"),
                        adv("combat/damage_control_save"),
                        adv("combat/capital_slayer")),
                List.of(artillerySection(),
                        torpedoSection(),
                        aircraftSection(),
                        aswSection(),
                        airDefenseMissilesSection(),
                        armorSurvivalSection(),
                        sensorsWeatherSection()));
    }

    private static Section artillerySection() {
        return new Section("artillery",
                "guide.piranport.section.sea_air_combat.artillery.title",
                "guide.piranport.section.sea_air_combat.artillery.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.artillery.intro"),
                new KeybindRow("key.piranport.lock_target", null,
                        "guide.piranport.section.sea_air_combat.artillery.key.lock.description"),
                new SubHeading("guide.piranport.section.sea_air_combat.artillery.heading.shells"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.artillery.bullet.ammo",
                        "guide.piranport.section.sea_air_combat.artillery.bullet.arc",
                        "guide.piranport.section.sea_air_combat.artillery.bullet.terrain")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("main_gun", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.artillery.item.main_gun"),
                        ItemEntry.ofItem("high_explosive_shell",
                                "guide.piranport.section.sea_air_combat.artillery.item.high_explosive_shell"),
                        ItemEntry.ofItem("armor_piercing_shell",
                                "guide.piranport.section.sea_air_combat.artillery.item.armor_piercing_shell"),
                        ItemEntry.ofItem("anti_aircraft_shell",
                                "guide.piranport.section.sea_air_combat.artillery.item.anti_aircraft_shell"))),
                new Callout(CalloutKind.INFO,
                        "guide.piranport.section.sea_air_combat.artillery.callout.info.title",
                        "guide.piranport.section.sea_air_combat.artillery.callout.info.body")));
    }

    private static Section torpedoSection() {
        return new Section("torpedo",
                "guide.piranport.section.sea_air_combat.torpedo.title",
                "guide.piranport.section.sea_air_combat.torpedo.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.torpedo.intro"),
                new SubHeading("guide.piranport.section.sea_air_combat.torpedo.heading.launch"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.torpedo.bullet.guidance",
                        "guide.piranport.section.sea_air_combat.torpedo.bullet.flooding",
                        "guide.piranport.section.sea_air_combat.torpedo.bullet.exposure")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("torpedo_launcher", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.torpedo.item.torpedo_launcher"),
                        ItemEntry.ofItem("straight_running_torpedo",
                                "guide.piranport.section.sea_air_combat.torpedo.item.straight_running_torpedo"),
                        ItemEntry.ofItem("guided_torpedo",
                                "guide.piranport.section.sea_air_combat.torpedo.item.guided_torpedo")))));
    }

    private static Section aircraftSection() {
        return new Section("aircraft",
                "guide.piranport.section.sea_air_combat.aircraft.title",
                "guide.piranport.section.sea_air_combat.aircraft.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.aircraft.intro"),
                new SubHeading("guide.piranport.section.sea_air_combat.aircraft.heading.operations"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.aircraft.bullet.patrol",
                        "guide.piranport.section.sea_air_combat.aircraft.bullet.retask",
                        "guide.piranport.section.sea_air_combat.aircraft.bullet.fuel")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("fighter", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.aircraft.item.fighter"),
                        ItemEntry.ofItem("bomber", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.aircraft.item.bomber"),
                        ItemEntry.ofItem("torpedo_bomber", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.aircraft.item.torpedo_bomber"),
                        ItemEntry.ofItem("reconnaissance_aircraft", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.aircraft.item.reconnaissance_aircraft")))));
    }

    private static Section aswSection() {
        return new Section("asw",
                "guide.piranport.section.sea_air_combat.asw.title",
                "guide.piranport.section.sea_air_combat.asw.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.asw.intro"),
                new SubHeading("guide.piranport.section.sea_air_combat.asw.heading.attack"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.asw.bullet.charges",
                        "guide.piranport.section.sea_air_combat.asw.bullet.aircraft",
                        "guide.piranport.section.sea_air_combat.asw.bullet.sonar")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("depth_charge_projector", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.asw.item.depth_charge_projector"),
                        ItemEntry.ofItem("depth_charge",
                                "guide.piranport.section.sea_air_combat.asw.item.depth_charge"),
                        ItemEntry.ofItem("sonar", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.asw.item.sonar")))));
    }

    private static Section airDefenseMissilesSection() {
        return new Section("air_defense_missiles",
                "guide.piranport.section.sea_air_combat.air_defense_missiles.title",
                "guide.piranport.section.sea_air_combat.air_defense_missiles.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.air_defense_missiles.intro"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.air_defense_missiles.bullet.strike",
                        "guide.piranport.section.sea_air_combat.air_defense_missiles.bullet.guns",
                        "guide.piranport.section.sea_air_combat.air_defense_missiles.bullet.missiles",
                        "guide.piranport.section.sea_air_combat.air_defense_missiles.bullet.warning")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("missile_launcher", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.air_defense_missiles.item.missile_launcher"),
                        ItemEntry.ofItem("anti_ship_missile",
                                "guide.piranport.section.sea_air_combat.air_defense_missiles.item.anti_ship_missile"),
                        ItemEntry.ofItem("anti_aircraft_missile",
                                "guide.piranport.section.sea_air_combat.air_defense_missiles.item.anti_aircraft_missile"),
                        ItemEntry.ofItem("secondary_gun", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.air_defense_missiles.item.secondary_gun")))));
    }

    private static Section armorSurvivalSection() {
        return new Section("armor_survival",
                "guide.piranport.section.sea_air_combat.armor_survival.title",
                "guide.piranport.section.sea_air_combat.armor_survival.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.armor_survival.intro"),
                new SubHeading("guide.piranport.section.sea_air_combat.armor_survival.heading.repair"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.sea_air_combat.armor_survival.table.repair.balanced.name",
                                "guide.piranport.section.sea_air_combat.armor_survival.table.repair.balanced.value"),
                        new FactRow("guide.piranport.section.sea_air_combat.armor_survival.table.repair.early.name",
                                "guide.piranport.section.sea_air_combat.armor_survival.table.repair.early.value"),
                        new FactRow("guide.piranport.section.sea_air_combat.armor_survival.table.repair.manual.name",
                                "guide.piranport.section.sea_air_combat.armor_survival.table.repair.manual.value"))),
                new SubHeading("guide.piranport.section.sea_air_combat.armor_survival.heading.protection"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.armor_survival.bullet.armor",
                        "guide.piranport.section.sea_air_combat.armor_survival.bullet.manual",
                        "guide.piranport.section.sea_air_combat.armor_survival.bullet.automatic")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("armor", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.armor_survival.item.armor"),
                        ItemEntry.ofItem("quick_repair",
                                "guide.piranport.section.sea_air_combat.armor_survival.item.quick_repair"),
                        ItemEntry.ofItem("damage_control",
                                "guide.piranport.section.sea_air_combat.armor_survival.item.damage_control"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.sea_air_combat.armor_survival.callout.warning.title",
                        "guide.piranport.section.sea_air_combat.armor_survival.callout.warning.body")));
    }

    private static Section sensorsWeatherSection() {
        return new Section("sensors_weather",
                "guide.piranport.section.sea_air_combat.sensors_weather.title",
                "guide.piranport.section.sea_air_combat.sensors_weather.nav", List.of(
                new Paragraph("guide.piranport.section.sea_air_combat.sensors_weather.intro"),
                new SubHeading("guide.piranport.section.sea_air_combat.sensors_weather.heading.sensors"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_air_combat.sensors_weather.bullet.radar",
                        "guide.piranport.section.sea_air_combat.sensors_weather.bullet.indicators",
                        "guide.piranport.section.sea_air_combat.sensors_weather.bullet.zoom")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("radar", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.sensors_weather.item.radar"),
                        ItemEntry.ofItem("sonar", ItemKind.CATEGORY,
                                "guide.piranport.section.sea_air_combat.sensors_weather.item.sonar"))),
                new Callout(CalloutKind.INFO,
                        "guide.piranport.section.sea_air_combat.sensors_weather.callout.info.title",
                        "guide.piranport.section.sea_air_combat.sensors_weather.callout.info.body")));
    }

    private static Chapter militaryIndustry() {
        return new Chapter(GuideChapterId.MILITARY_INDUSTRY,
                ResourceLocation.fromNamespaceAndPath("piranport", "shipyard"),
                List.of(adv("story/gather_minerals"),
                        adv("industry/smelt_alloys"),
                        adv("story/refine_fuel"),
                        adv("story/oil_refinery"),
                        adv("story/military_industry"),
                        adv("industry/first_ship_built"),
                        adv("industry/capital_ship_built"),
                        adv("story/full_military_trio")),
                List.of(mineralsOilSection(),
                        blueprintsSection(),
                        shipyardSection(),
                        developmentFactorySection(),
                        ammunitionFactorySection()));
    }

    private static Section mineralsOilSection() {
        return new Section("minerals_oil",
                "guide.piranport.section.military_industry.minerals_oil.title",
                "guide.piranport.section.military_industry.minerals_oil.nav", List.of(
                new Paragraph("guide.piranport.section.military_industry.minerals_oil.intro"),
                new SubHeading("guide.piranport.section.military_industry.minerals_oil.heading.resources"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.military_industry.minerals_oil.table.resources.metals.name",
                                "guide.piranport.section.military_industry.minerals_oil.table.resources.metals.value"),
                        new FactRow("guide.piranport.section.military_industry.minerals_oil.table.resources.propellants.name",
                                "guide.piranport.section.military_industry.minerals_oil.table.resources.propellants.value"),
                        new FactRow("guide.piranport.section.military_industry.minerals_oil.table.resources.oil.name",
                                "guide.piranport.section.military_industry.minerals_oil.table.resources.oil.value"))),
                new BulletList(List.of(
                        "guide.piranport.section.military_industry.minerals_oil.bullet.refining",
                        "guide.piranport.section.military_industry.minerals_oil.bullet.storage")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("bauxite_ore",
                                "guide.piranport.section.military_industry.minerals_oil.item.bauxite_ore"),
                        ItemEntry.ofItem("aluminum_ingot",
                                "guide.piranport.section.military_industry.minerals_oil.item.aluminum_ingot"),
                        ItemEntry.ofItem("saltpeter",
                                "guide.piranport.section.military_industry.minerals_oil.item.saltpeter"),
                        ItemEntry.ofItem("steel_ingot",
                                "guide.piranport.section.military_industry.minerals_oil.item.steel_ingot"),
                        ItemEntry.ofItem("crude_oil_bucket",
                                "guide.piranport.section.military_industry.minerals_oil.item.crude_oil_bucket"),
                        ItemEntry.ofItem("oil_refinery",
                                "guide.piranport.section.military_industry.minerals_oil.item.oil_refinery"),
                        ItemEntry.ofItem("fuel_oil_bucket",
                                "guide.piranport.section.military_industry.minerals_oil.item.fuel_oil_bucket"),
                        ItemEntry.ofItem("fuel_barrel",
                                "guide.piranport.section.military_industry.minerals_oil.item.fuel_barrel")))));
    }

    private static Section blueprintsSection() {
        return new Section("blueprints",
                "guide.piranport.section.military_industry.blueprints.title",
                "guide.piranport.section.military_industry.blueprints.nav", List.of(
                new Paragraph("guide.piranport.section.military_industry.blueprints.intro"),
                new SubHeading("guide.piranport.section.military_industry.blueprints.heading.management"),
                new BulletList(List.of(
                        "guide.piranport.section.military_industry.blueprints.bullet.sources",
                        "guide.piranport.section.military_industry.blueprints.bullet.copy",
                        "guide.piranport.section.military_industry.blueprints.bullet.merge")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("ship_blueprint", ItemKind.SHIP_PLAN,
                                "guide.piranport.section.military_industry.blueprints.item.ship_blueprint"),
                        ItemEntry.ofItem("equipment_blueprint", ItemKind.EQUIPMENT_PLAN,
                                "guide.piranport.section.military_industry.blueprints.item.equipment_blueprint"),
                        ItemEntry.ofItem("outfitting_blueprint",
                                "guide.piranport.section.military_industry.blueprints.item.outfitting_blueprint"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.military_industry.blueprints.callout.warning.title",
                        "guide.piranport.section.military_industry.blueprints.callout.warning.body")));
    }

    private static Section shipyardSection() {
        return new Section("shipyard",
                "guide.piranport.section.military_industry.shipyard.title",
                "guide.piranport.section.military_industry.shipyard.nav", List.of(
                new Paragraph("guide.piranport.section.military_industry.shipyard.intro"),
                new BulletList(List.of(
                        "guide.piranport.section.military_industry.shipyard.bullet.construction",
                        "guide.piranport.section.military_industry.shipyard.bullet.costs",
                        "guide.piranport.section.military_industry.shipyard.bullet.exclusive")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("shipyard",
                                "guide.piranport.section.military_industry.shipyard.item.shipyard"),
                        ItemEntry.ofItem("ship_blueprint", ItemKind.SHIPYARD_PLAN,
                                "guide.piranport.section.military_industry.shipyard.item.ship_blueprint"),
                        ItemEntry.ofItem("rigging_core", ItemKind.SHIPYARD_CORE,
                                "guide.piranport.section.military_industry.shipyard.item.rigging_core"))),
                new Callout(CalloutKind.INTEGRATION,
                        "guide.piranport.section.military_industry.shipyard.callout.integration.title",
                        "guide.piranport.section.military_industry.shipyard.callout.integration.body")));
    }

    private static Section developmentFactorySection() {
        return new Section("development_factory",
                "guide.piranport.section.military_industry.development_factory.title",
                "guide.piranport.section.military_industry.development_factory.nav", List.of(
                new Paragraph("guide.piranport.section.military_industry.development_factory.intro"),
                new SubHeading("guide.piranport.section.military_industry.development_factory.heading.tabs"),
                new BulletList(List.of(
                        "guide.piranport.section.military_industry.development_factory.bullet.develop",
                        "guide.piranport.section.military_industry.development_factory.bullet.repair",
                        "guide.piranport.section.military_industry.development_factory.bullet.dismantle")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("development_factory",
                                "guide.piranport.section.military_industry.development_factory.item.development_factory"),
                        ItemEntry.ofItem("equipment_blueprint", ItemKind.DEVELOPMENT_PLAN,
                                "guide.piranport.section.military_industry.development_factory.item.equipment_blueprint"),
                        ItemEntry.ofItem("naval_trophy",
                                "guide.piranport.section.military_industry.development_factory.item.naval_trophy"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.military_industry.development_factory.callout.warning.title",
                        "guide.piranport.section.military_industry.development_factory.callout.warning.body"),
                new Callout(CalloutKind.INTEGRATION,
                        "guide.piranport.section.military_industry.development_factory.callout.integration.title",
                        "guide.piranport.section.military_industry.development_factory.callout.integration.body"),
                new QuickJump(GuideChapterId.HARBOR_LOGISTICS, "currencies_shop",
                        "guide.piranport.section.military_industry.development_factory.jump")));
    }

    private static Section ammunitionFactorySection() {
        return new Section("ammunition_factory",
                "guide.piranport.section.military_industry.ammunition_factory.title",
                "guide.piranport.section.military_industry.ammunition_factory.nav", List.of(
                new Paragraph("guide.piranport.section.military_industry.ammunition_factory.intro"),
                new BulletList(List.of(
                        "guide.piranport.section.military_industry.ammunition_factory.bullet.rounds",
                        "guide.piranport.section.military_industry.ammunition_factory.bullet.modes",
                        "guide.piranport.section.military_industry.ammunition_factory.bullet.logistics")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("ammunition_factory",
                                "guide.piranport.section.military_industry.ammunition_factory.item.ammunition_factory"),
                        ItemEntry.ofItem("high_explosive_shell",
                                "guide.piranport.section.military_industry.ammunition_factory.item.high_explosive_shell"),
                        ItemEntry.ofItem("armor_piercing_shell",
                                "guide.piranport.section.military_industry.ammunition_factory.item.armor_piercing_shell"),
                        ItemEntry.ofItem("guided_torpedo",
                                "guide.piranport.section.military_industry.ammunition_factory.item.guided_torpedo"),
                        ItemEntry.ofItem("anti_ship_missile",
                                "guide.piranport.section.military_industry.ammunition_factory.item.anti_ship_missile"))),
                new Callout(CalloutKind.INTEGRATION,
                        "guide.piranport.section.military_industry.ammunition_factory.callout.integration.title",
                        "guide.piranport.section.military_industry.ammunition_factory.callout.integration.body")));
    }

    private static Chapter harborLogistics() {
        return new Chapter(GuideChapterId.HARBOR_LOGISTICS,
                ResourceLocation.fromNamespaceAndPath("piranport", "admiralty"),
                List.of(adv("story/build_admiralty"),
                        adv("story/all_harbor_buildings"),
                        adv("harbor/admiralty_terminal"),
                        adv("harbor/cross_dim_terminal"),
                        adv("story/taste_canteen"),
                        adv("harbor/flagship_blessing"),
                        adv("harbor/outfitting_plan"),
                        adv("harbor/engineering_first"),
                        adv("harbor/academy_graduate"),
                        adv("harbor/land_navigation"),
                        adv("exploration/first_expedition"),
                        adv("story/port_automation")),
                List.of(admiraltyTerminalSection(),
                        currenciesShopSection(),
                        engineeringBureauSection(),
                        harborAcademySection(),
                        harborCanteenSection(),
                        expeditionSection(),
                        wirelessRefinerySection()));
    }

    private static Section admiraltyTerminalSection() {
        return new Section("admiralty_terminal",
                "guide.piranport.section.harbor_logistics.admiralty_terminal.title",
                "guide.piranport.section.harbor_logistics.admiralty_terminal.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.admiralty_terminal.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.admiralty_terminal.heading.domain"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.bullet.territory",
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.bullet.secretary",
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.bullet.staff")),
                new SubHeading("guide.piranport.section.harbor_logistics.admiralty_terminal.heading.terminal"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.bullet.bind",
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.bullet.chunks")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("admiralty",
                                "guide.piranport.section.harbor_logistics.admiralty_terminal.item.admiralty"),
                        ItemEntry.ofItem("admiralty_terminal",
                                "guide.piranport.section.harbor_logistics.admiralty_terminal.item.admiralty_terminal"),
                        ItemEntry.ofItem("dimensional_relay_core",
                                "guide.piranport.section.harbor_logistics.admiralty_terminal.item.dimensional_relay_core"))),
                new Callout(CalloutKind.INFO,
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.callout.info.title",
                        "guide.piranport.section.harbor_logistics.admiralty_terminal.callout.info.body")));
    }

    private static Section currenciesShopSection() {
        return new Section("currencies_shop",
                "guide.piranport.section.harbor_logistics.currencies_shop.title",
                "guide.piranport.section.harbor_logistics.currencies_shop.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.currencies_shop.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.currencies_shop.heading.currencies"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.trophy.name",
                                "guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.trophy.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.ticket.name",
                                "guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.ticket.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.blueprint.name",
                                "guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.blueprint.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.merit.name",
                                "guide.piranport.section.harbor_logistics.currencies_shop.table.currencies.merit.value"))),
                new SubHeading("guide.piranport.section.harbor_logistics.currencies_shop.heading.exchange"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.currencies_shop.bullet.commissions",
                        "guide.piranport.section.harbor_logistics.currencies_shop.bullet.shop",
                        "guide.piranport.section.harbor_logistics.currencies_shop.bullet.delivery")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("harbor_shop",
                                "guide.piranport.section.harbor_logistics.currencies_shop.item.harbor_shop"),
                        ItemEntry.ofItem("naval_trophy",
                                "guide.piranport.section.harbor_logistics.currencies_shop.item.naval_trophy"),
                        ItemEntry.ofItem("requisition_ticket",
                                "guide.piranport.section.harbor_logistics.currencies_shop.item.requisition_ticket"),
                        ItemEntry.ofItem("outfitting_blueprint",
                                "guide.piranport.section.harbor_logistics.currencies_shop.item.outfitting_blueprint"),
                        ItemEntry.ofItem("merit_medal",
                                "guide.piranport.section.harbor_logistics.currencies_shop.item.merit_medal")))));
    }

    private static Section engineeringBureauSection() {
        return new Section("engineering_bureau",
                "guide.piranport.section.harbor_logistics.engineering_bureau.title",
                "guide.piranport.section.harbor_logistics.engineering_bureau.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.engineering_bureau.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.engineering_bureau.heading.branches"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.general.name",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.general.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.logistics.name",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.logistics.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.small.name",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.small.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.medium.name",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.medium.value"),
                        new FactRow("guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.large.name",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.table.branches.large.value"))),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.engineering_bureau.bullet.prerequisites",
                        "guide.piranport.section.harbor_logistics.engineering_bureau.bullet.priority")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("engineering_bureau",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.item.engineering_bureau"),
                        ItemEntry.ofItem("outfitting_blueprint",
                                "guide.piranport.section.harbor_logistics.engineering_bureau.item.outfitting_blueprint")))));
    }

    private static Section harborAcademySection() {
        return new Section("harbor_academy",
                "guide.piranport.section.harbor_logistics.harbor_academy.title",
                "guide.piranport.section.harbor_logistics.harbor_academy.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.harbor_academy.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.harbor_academy.heading.training"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.harbor_academy.bullet.enroll",
                        "guide.piranport.section.harbor_logistics.harbor_academy.bullet.practice",
                        "guide.piranport.section.harbor_logistics.harbor_academy.bullet.equip",
                        "guide.piranport.section.harbor_logistics.harbor_academy.bullet.land")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("harbor_academy",
                                "guide.piranport.section.harbor_logistics.harbor_academy.item.harbor_academy"),
                        ItemEntry.ofItem("outfitting_blueprint",
                                "guide.piranport.section.harbor_logistics.harbor_academy.item.outfitting_blueprint"),
                        ItemEntry.ofItem("merit_medal",
                                "guide.piranport.section.harbor_logistics.harbor_academy.item.merit_medal"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.harbor_logistics.harbor_academy.callout.warning.title",
                        "guide.piranport.section.harbor_logistics.harbor_academy.callout.warning.body")));
    }

    private static Section harborCanteenSection() {
        return new Section("harbor_canteen",
                "guide.piranport.section.harbor_logistics.harbor_canteen.title",
                "guide.piranport.section.harbor_logistics.harbor_canteen.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.harbor_canteen.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.harbor_canteen.heading.ordering"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.harbor_canteen.bullet.supply",
                        "guide.piranport.section.harbor_logistics.harbor_canteen.bullet.orders",
                        "guide.piranport.section.harbor_logistics.harbor_canteen.bullet.effects",
                        "guide.piranport.section.harbor_logistics.harbor_canteen.bullet.delivery")),
                new SubHeading("guide.piranport.section.harbor_logistics.harbor_canteen.heading.blessing"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.harbor_canteen.bullet.activate")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("harbor_canteen",
                                "guide.piranport.section.harbor_logistics.harbor_canteen.item.harbor_canteen"),
                        ItemEntry.ofItem("naval_trophy",
                                "guide.piranport.section.harbor_logistics.harbor_canteen.item.naval_trophy"),
                        ItemEntry.ofItem("merit_medal",
                                "guide.piranport.section.harbor_logistics.harbor_canteen.item.merit_medal")))));
    }

    private static Section expeditionSection() {
        return new Section("expedition",
                "guide.piranport.section.harbor_logistics.expedition.title",
                "guide.piranport.section.harbor_logistics.expedition.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.expedition.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.expedition.heading.requirements"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.expedition.bullet.routes",
                        "guide.piranport.section.harbor_logistics.expedition.bullet.supplies",
                        "guide.piranport.section.harbor_logistics.expedition.bullet.crates")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("expedition_desk",
                                "guide.piranport.section.harbor_logistics.expedition.item.expedition_desk"),
                        ItemEntry.ofItem("salvage_crate", ItemKind.CRATE,
                                "guide.piranport.section.harbor_logistics.expedition.item.salvage_crate"),
                        ItemEntry.ofItem("fuel_oil_bucket",
                                "guide.piranport.section.harbor_logistics.expedition.item.fuel_oil_bucket"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.harbor_logistics.expedition.callout.warning.title",
                        "guide.piranport.section.harbor_logistics.expedition.callout.warning.body")));
    }

    private static Section wirelessRefinerySection() {
        return new Section("wireless_refinery",
                "guide.piranport.section.harbor_logistics.wireless_refinery.title",
                "guide.piranport.section.harbor_logistics.wireless_refinery.nav", List.of(
                new Paragraph("guide.piranport.section.harbor_logistics.wireless_refinery.intro"),
                new SubHeading("guide.piranport.section.harbor_logistics.wireless_refinery.heading.network"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.wireless_refinery.bullet.nodes",
                        "guide.piranport.section.harbor_logistics.wireless_refinery.bullet.oil")),
                new SubHeading("guide.piranport.section.harbor_logistics.wireless_refinery.heading.refinery"),
                new BulletList(List.of(
                        "guide.piranport.section.harbor_logistics.wireless_refinery.bullet.processing",
                        "guide.piranport.section.harbor_logistics.wireless_refinery.bullet.duty")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("port_refinery",
                                "guide.piranport.section.harbor_logistics.wireless_refinery.item.port_refinery"),
                        ItemEntry.ofItem("admiralty_terminal",
                                "guide.piranport.section.harbor_logistics.wireless_refinery.item.admiralty_terminal"),
                        ItemEntry.ofItem("salvage_crate", ItemKind.CRATE,
                                "guide.piranport.section.harbor_logistics.wireless_refinery.item.salvage_crate")))));
    }

    private static Chapter oceanExploration() {
        return new Chapter(GuideChapterId.OCEAN_EXPLORATION,
                ResourceLocation.fromNamespaceAndPath("piranport", "abyssal_portal_frame"),
                List.of(adv("exploration/sea_chart"),
                        adv("exploration/discover_portal_ruin"),
                        adv("exploration/bind_homing_buoy"),
                        adv("exploration/discover_supply_station"),
                        adv("exploration/conquer_outpost"),
                        adv("exploration/conquer_base"),
                        adv("exploration/craft_abyssal_compass"),
                        adv("exploration/enter_abyssal_will"),
                        adv("exploration/abyssal_biomes")),
                List.of(abyssalFleetsSection(),
                        seaChartSection(),
                        overworldRuinsSection(),
                        abyssalPortalSection()));
    }

    private static Section abyssalFleetsSection() {
        return new Section("abyssal_fleets",
                "guide.piranport.section.ocean_exploration.abyssal_fleets.title",
                "guide.piranport.section.ocean_exploration.abyssal_fleets.nav", List.of(
                new Paragraph("guide.piranport.section.ocean_exploration.abyssal_fleets.intro"),
                new BulletList(List.of(
                        "guide.piranport.section.ocean_exploration.abyssal_fleets.bullet.spawning",
                        "guide.piranport.section.ocean_exploration.abyssal_fleets.bullet.groups",
                        "guide.piranport.section.ocean_exploration.abyssal_fleets.bullet.timing"))));
    }

    private static Section seaChartSection() {
        return new Section("sea_chart",
                "guide.piranport.section.ocean_exploration.sea_chart.title",
                "guide.piranport.section.ocean_exploration.sea_chart.nav", List.of(
                new Paragraph("guide.piranport.section.ocean_exploration.sea_chart.intro"),
                new BulletList(List.of(
                        "guide.piranport.section.ocean_exploration.sea_chart.bullet.overworld",
                        "guide.piranport.section.ocean_exploration.sea_chart.bullet.abyssal",
                        "guide.piranport.section.ocean_exploration.sea_chart.bullet.configuration")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("sea_chart_locator",
                                "guide.piranport.section.ocean_exploration.sea_chart.item.sea_chart_locator")))));
    }

    private static Section overworldRuinsSection() {
        return new Section("overworld_ruins",
                "guide.piranport.section.ocean_exploration.overworld_ruins.title",
                "guide.piranport.section.ocean_exploration.overworld_ruins.nav", List.of(
                new Paragraph("guide.piranport.section.ocean_exploration.overworld_ruins.intro"),
                new SubHeading("guide.piranport.section.ocean_exploration.overworld_ruins.heading.structures"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.portal.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.portal.value"),
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.supply.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.supply.value"),
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.outpost.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.outpost.value"),
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.base.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.structures.base.value"))),
                new SubHeading("guide.piranport.section.ocean_exploration.overworld_ruins.heading.spawn_modes"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.spawn_modes.limited.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.spawn_modes.limited.value"),
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.spawn_modes.disabled.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.spawn_modes.disabled.value"),
                        new FactRow("guide.piranport.section.ocean_exploration.overworld_ruins.table.spawn_modes.vanilla.name",
                                "guide.piranport.section.ocean_exploration.overworld_ruins.table.spawn_modes.vanilla.value"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.ocean_exploration.overworld_ruins.callout.warning.title",
                        "guide.piranport.section.ocean_exploration.overworld_ruins.callout.warning.body")));
    }

    private static Section abyssalPortalSection() {
        return new Section("abyssal_portal",
                "guide.piranport.section.ocean_exploration.abyssal_portal.title",
                "guide.piranport.section.ocean_exploration.abyssal_portal.nav", List.of(
                new Paragraph("guide.piranport.section.ocean_exploration.abyssal_portal.intro"),
                new SubHeading("guide.piranport.section.ocean_exploration.abyssal_portal.heading.activation"),
                new BulletList(List.of(
                        "guide.piranport.section.ocean_exploration.abyssal_portal.bullet.frame",
                        "guide.piranport.section.ocean_exploration.abyssal_portal.bullet.key",
                        "guide.piranport.section.ocean_exploration.abyssal_portal.bullet.danger",
                        "guide.piranport.section.ocean_exploration.abyssal_portal.bullet.storage")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("abyssal_portal_frame",
                                "guide.piranport.section.ocean_exploration.abyssal_portal.item.abyssal_portal_frame"),
                        ItemEntry.ofItem("abyssal_portal_fragment",
                                "guide.piranport.section.ocean_exploration.abyssal_portal.item.abyssal_portal_fragment"),
                        ItemEntry.ofItem("abyssal_tuning_key",
                                "guide.piranport.section.ocean_exploration.abyssal_portal.item.abyssal_tuning_key"),
                        ItemEntry.ofItem("homing_buoy",
                                "guide.piranport.section.ocean_exploration.abyssal_portal.item.homing_buoy"),
                        ItemEntry.ofItem("sea_chart_locator",
                                "guide.piranport.section.ocean_exploration.abyssal_portal.item.sea_chart_locator"),
                        ItemEntry.ofItem("fuel_barrel",
                                "guide.piranport.section.ocean_exploration.abyssal_portal.item.fuel_barrel"))),
                new Callout(CalloutKind.WARNING,
                        "guide.piranport.section.ocean_exploration.abyssal_portal.callout.warning.title",
                        "guide.piranport.section.ocean_exploration.abyssal_portal.callout.warning.body"),
                new QuickJump(GuideChapterId.SEA_CAMPAIGNS, "sea_campaigns",
                        "guide.piranport.section.ocean_exploration.abyssal_portal.jump")));
    }

    private static Chapter seaCampaigns() {
        return new Chapter(GuideChapterId.SEA_CAMPAIGNS,
                ResourceLocation.fromNamespaceAndPath("piranport", "abyssal_combat_archive"),
                List.of(adv("exploration/first_sea_campaign"),
                        adv("exploration/ominous_sea_campaign"),
                        adv("exploration/abyssal_sea_campaign"),
                        adv("exploration/destroy_sub_island"),
                        adv("exploration/first_decisive_victory"),
                        adv("exploration/defeat_all_dames"),
                        adv("exploration/decisive_unweakened_clear")),
                List.of(seaCampaignsSection(),
                        decisiveClusterSection(),
                        decisiveBossesSection()));
    }

    private static Section seaCampaignsSection() {
        return new Section("sea_campaigns",
                "guide.piranport.section.sea_campaigns.sea_campaigns.title",
                "guide.piranport.section.sea_campaigns.sea_campaigns.nav", List.of(
                new Paragraph("guide.piranport.section.sea_campaigns.sea_campaigns.intro"),
                new SubHeading("guide.piranport.section.sea_campaigns.sea_campaigns.heading.campaign"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_campaigns.sea_campaigns.bullet.start",
                        "guide.piranport.section.sea_campaigns.sea_campaigns.bullet.difficulty",
                        "guide.piranport.section.sea_campaigns.sea_campaigns.bullet.rewards",
                        "guide.piranport.section.sea_campaigns.sea_campaigns.bullet.victory")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("campaign_command_buoy",
                                "guide.piranport.section.sea_campaigns.sea_campaigns.item.campaign_command_buoy"),
                        ItemEntry.ofItem("abyssal_combat_archive",
                                "guide.piranport.section.sea_campaigns.sea_campaigns.item.abyssal_combat_archive"),
                        ItemEntry.ofItem("requisition_ticket",
                                "guide.piranport.section.sea_campaigns.sea_campaigns.item.requisition_ticket"),
                        ItemEntry.ofItem("outfitting_blueprint",
                                "guide.piranport.section.sea_campaigns.sea_campaigns.item.outfitting_blueprint"),
                        ItemEntry.ofItem("dimensional_relay_core",
                                "guide.piranport.section.sea_campaigns.sea_campaigns.item.dimensional_relay_core")))));
    }

    private static Section decisiveClusterSection() {
        return new Section("decisive_cluster",
                "guide.piranport.section.sea_campaigns.decisive_cluster.title",
                "guide.piranport.section.sea_campaigns.decisive_cluster.nav", List.of(
                new Paragraph("guide.piranport.section.sea_campaigns.decisive_cluster.intro"),
                new BulletList(List.of(
                        "guide.piranport.section.sea_campaigns.decisive_cluster.bullet.challenge",
                        "guide.piranport.section.sea_campaigns.decisive_cluster.bullet.reward",
                        "guide.piranport.section.sea_campaigns.decisive_cluster.bullet.repeat")),
                new ItemStrip(List.of(
                        ItemEntry.ofItem("decisive_command_beacon",
                                "guide.piranport.section.sea_campaigns.decisive_cluster.item.decisive_command_beacon"),
                        ItemEntry.ofItem("abyssal_combat_archive",
                                "guide.piranport.section.sea_campaigns.decisive_cluster.item.abyssal_combat_archive"),
                        ItemEntry.ofItem("merit_medal",
                                "guide.piranport.section.sea_campaigns.decisive_cluster.item.merit_medal"),
                        ItemEntry.ofEquipment("main_gun", "experimental_coilgun",
                                "guide.piranport.section.sea_campaigns.decisive_cluster.item.experimental_coilgun"),
                        ItemEntry.ofEquipment("bomber", "b25_doolittle",
                                "guide.piranport.section.sea_campaigns.decisive_cluster.item.b25_doolittle")))));
    }

    private static Section decisiveBossesSection() {
        return new Section("decisive_bosses",
                "guide.piranport.section.sea_campaigns.decisive_bosses.title",
                "guide.piranport.section.sea_campaigns.decisive_bosses.nav", List.of(
                new Paragraph("guide.piranport.section.sea_campaigns.decisive_bosses.intro"),
                new SubHeading("guide.piranport.section.sea_campaigns.decisive_bosses.heading.drops"),
                new FactTable(List.of(
                        new FactRow("guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.pachina.name",
                                "guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.pachina.value"),
                        new FactRow("guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.shinano.name",
                                "guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.shinano.value"),
                        new FactRow("guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.erika.name",
                                "guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.erika.value"),
                        new FactRow("guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.shop.name",
                                "guide.piranport.section.sea_campaigns.decisive_bosses.table.drops.shop.value"))),
                new Callout(CalloutKind.INFO,
                        "guide.piranport.section.sea_campaigns.decisive_bosses.callout.info.title",
                        "guide.piranport.section.sea_campaigns.decisive_bosses.callout.info.body"),
                new QuickJump(GuideChapterId.GETTING_STARTED, "starter_pack",
                        "guide.piranport.section.sea_campaigns.decisive_bosses.jump")));
    }
}
