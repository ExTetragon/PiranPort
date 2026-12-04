package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalAaMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalAmmoPolicy;
import com.lex0v0.piranport.domain.abyssal.AbyssalDoctrineArchetype;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalKillRewardTier;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipDoctrine;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipIdentity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipVisual;
import com.lex0v0.piranport.domain.abyssal.AbyssalTerrainDestructionMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponLoadout;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端深海具体型号与演习标靶规格加载器：读取 data/<ns>/piranport/abyssal_ships/*.json（兼容 v2 结构化与扁平写法）并原子替换 AbyssalShipSpecCatalog。
public final class AbyssalShipDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/abyssal_ships";
    private static final Gson GSON = new GsonBuilder().create();

    public AbyssalShipDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, AbyssalShipSpec> loaded = parseAll(objects);
        if (loaded.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", DIRECTORY, "reason", "empty, keeping builtins");
            AbyssalShipSpecCatalog.resetToBuiltins();
            return;
        }
        AbyssalShipSpecCatalog.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "abyssal_ships", "count", loaded.size());
    }

    public static Map<ResourceLocation, AbyssalShipSpec> parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) return Map.of();
        List<Map.Entry<ResourceLocation, JsonElement>> sorted = new ArrayList<>(objects.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));
        Map<ResourceLocation, AbyssalShipSpec> out = new LinkedHashMap<>();
        for (var entry : sorted) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (id == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "abyssal_ship", id, "reason", "non-object json");
                continue;
            }
            AbyssalShipSpec spec = parseSpec(id, element.getAsJsonObject());
            if (spec != null) {
                out.put(id, spec);
            }
        }
        return Map.copyOf(out);
    }

    public static @Nullable AbyssalShipSpec parseSpec(ResourceLocation id, JsonObject obj) {
        try {
            AbyssalShipSpec builtin = AbyssalShipSpecCatalog.BUILTINS.get(id);
            String specKey = GsonHelper.getAsString(obj, "id", id.getPath());

            JsonObject hullObj = obj.has("hull") && obj.get("hull").isJsonObject()
                    ? obj.getAsJsonObject("hull") : obj;
            JsonObject combatObj = obj.has("combat") && obj.get("combat").isJsonObject()
                    ? obj.getAsJsonObject("combat") : obj;

            double maxHealth = GsonHelper.getAsDouble(hullObj, "max_health");
            double armor = GsonHelper.getAsDouble(hullObj, "armor", 0.0);
            double armorToughness = GsonHelper.getAsDouble(hullObj, "armor_toughness", 0.0);
            double defaultKb = builtin != null ? builtin.knockbackResistance() : 0.5;
            double knockbackRes = GsonHelper.getAsDouble(hullObj, "knockback_resistance", defaultKb);
            double cruiseSpeed = GsonHelper.getAsDouble(hullObj, "cruise_speed", 0.10);
            double sightRange = GsonHelper.getAsDouble(hullObj, "sight_range", 0.0);

            double minEngageRange = GsonHelper.getAsDouble(combatObj, "min_engage_range", 0.0);
            double maxEngageRange = GsonHelper.getAsDouble(combatObj, "max_engage_range", 0.0);
            int fireIntervalTicks = GsonHelper.getAsInt(combatObj, "fire_interval_ticks", 0);
            int telegraphTicks = GsonHelper.getAsInt(combatObj, "telegraph_ticks", 0);
            int volleySize = GsonHelper.getAsInt(combatObj, "volley_size", 0);
            int volleyStaggerTicks = GsonHelper.getAsInt(combatObj, "volley_stagger_ticks", 0);
            float shellDamage = GsonHelper.getAsFloat(combatObj, "shell_damage", 0.0F);
            float shellSpeed = GsonHelper.getAsFloat(combatObj, "shell_speed", 0.0F);
            float shellGravity = GsonHelper.getAsFloat(combatObj, "shell_gravity", 0.0F);
            float shellSplashRadius = GsonHelper.getAsFloat(combatObj, "shell_splash_radius", 0.0F);

            AbyssalShipIdentity identity = parseIdentity(id, specKey, obj, builtin);
            AbyssalShipVisual visual = parseVisual(obj);
            AbyssalShipDoctrine doctrine = parseDoctrine(obj, identity.hullClass(), minEngageRange, maxEngageRange);
            double effectiveMinEngage = doctrine.minEngageRange();
            double effectiveMaxEngage = doctrine.maxEngageRange();
            AbyssalFriendlyFireSpec friendlyFire = parseFriendlyFire(obj, "friendly_fire");
            AbyssalWeaponLoadout weapons = parseWeapons(
                    obj, identity.hullClass(), sightRange, effectiveMinEngage, effectiveMaxEngage,
                    fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                    shellDamage, shellSpeed, shellGravity, shellSplashRadius);

            return new AbyssalShipSpec(
                    specKey,
                    maxHealth, armor, armorToughness, knockbackRes, cruiseSpeed, sightRange,
                    effectiveMinEngage, effectiveMaxEngage,
                    fireIntervalTicks, telegraphTicks, volleySize, volleyStaggerTicks,
                    shellDamage, shellSpeed, shellGravity, shellSplashRadius,
                    identity, visual, doctrine, friendlyFire, weapons);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "abyssal_ship", id, "error", ex.getMessage());
            return null;
        }
    }

    private static AbyssalShipIdentity parseIdentity(ResourceLocation id, String specKey,
                                                     JsonObject root, @Nullable AbyssalShipSpec builtin) {
        JsonObject idObj = root.has("identity") && root.get("identity").isJsonObject()
                ? root.getAsJsonObject("identity") : null;
        AbyssalHullClass defaultHull = builtin != null
                ? builtin.hullClass() : AbyssalHullClass.fromLegacySpecId(specKey);
        int defaultXp = builtin != null ? builtin.identity().xpReward() : 20;

        if (idObj == null) {
            return AbyssalShipIdentity.defaultFor(defaultHull, specKey, defaultXp);
        }

        AbyssalHullClass hullClass = defaultHull;
        if (idObj.has("hull_class")) {
            AbyssalHullClass parsedHull = AbyssalHullClass.tryParse(GsonHelper.getAsString(idObj, "hull_class"));
            if (parsedHull == null) {
                throw new IllegalArgumentException("Unknown hull_class: " + idObj.get("hull_class"));
            }
            hullClass = parsedHull;
        }

        String modelCode = GsonHelper.getAsString(idObj, "model_code", specKey);

        AbyssalTier tier = AbyssalTier.TIER_1;
        if (idObj.has("tier")) {
            AbyssalTier parsedTier = AbyssalTier.tryParse(GsonHelper.getAsString(idObj, "tier"));
            if (parsedTier == null) {
                throw new IllegalArgumentException("Unknown tier: " + idObj.get("tier"));
            }
            tier = parsedTier;
        }

        String displayNameKey = GsonHelper.getAsString(idObj, "display_name_key", "");
        int xpReward = GsonHelper.getAsInt(idObj, "xp_reward", defaultXp);

        AbyssalKillRewardTier rewardTier = AbyssalKillRewardTier.defaultForHull(hullClass);
        if (idObj.has("kill_reward_tier")) {
            AbyssalKillRewardTier parsedReward = AbyssalKillRewardTier.tryParse(
                    GsonHelper.getAsString(idObj, "kill_reward_tier"));
            if (parsedReward == null) {
                throw new IllegalArgumentException("Unknown kill_reward_tier: " + idObj.get("kill_reward_tier"));
            }
            rewardTier = parsedReward;
        }

        ResourceLocation lootTable = parseOptionalResourceLocation(idObj, "loot_table");
        List<String> tags = parseStringList(idObj, "tags");
        return new AbyssalShipIdentity(hullClass, modelCode, tier, displayNameKey, xpReward, rewardTier, lootTable, tags);
    }

    private static AbyssalShipVisual parseVisual(JsonObject root) {
        if (!root.has("visual") || !root.get("visual").isJsonObject()) {
            return AbyssalShipVisual.INHERIT;
        }
        JsonObject visObj = root.getAsJsonObject("visual");
        ResourceLocation geoModel = parseOptionalResourceLocation(visObj, "geo_model");
        ResourceLocation texture = parseOptionalResourceLocation(visObj, "texture");
        ResourceLocation animation = parseOptionalResourceLocation(visObj, "animation");
        float renderScale = GsonHelper.getAsFloat(visObj, "render_scale", 1.0F);
        float shadowRadius = GsonHelper.getAsFloat(visObj, "shadow_radius", -1.0F);
        int chargingTint = visObj.has("charging_tint")
                ? AbyssalShipVisual.parseHexTint(GsonHelper.getAsString(visObj, "charging_tint"),
                AbyssalShipVisual.DEFAULT_CHARGING_TINT)
                : AbyssalShipVisual.DEFAULT_CHARGING_TINT;
        return new AbyssalShipVisual(geoModel, texture, animation, renderScale, shadowRadius, chargingTint);
    }

    private static AbyssalShipDoctrine parseDoctrine(
            JsonObject root, AbyssalHullClass hullClass, double defaultMinEngage, double defaultMaxEngage) {
        if (!root.has("doctrine") || !root.get("doctrine").isJsonObject()) {
            return AbyssalShipDoctrine.defaultFor(hullClass, defaultMinEngage, defaultMaxEngage);
        }
        JsonObject doc = root.getAsJsonObject("doctrine");
        AbyssalDoctrineArchetype archetype = AbyssalDoctrineArchetype.defaultForHull(hullClass);
        if (doc.has("archetype")) {
            AbyssalDoctrineArchetype parsed = AbyssalDoctrineArchetype.tryParse(GsonHelper.getAsString(doc, "archetype"));
            if (parsed == null) {
                throw new IllegalArgumentException("Unknown doctrine archetype: " + doc.get("archetype"));
            }
            archetype = parsed;
        }
        double minEngage = GsonHelper.getAsDouble(doc, "min_engage_range", defaultMinEngage);
        double maxEngage = GsonHelper.getAsDouble(doc, "max_engage_range", Math.max(minEngage, defaultMaxEngage));
        String role = GsonHelper.getAsString(doc, "preferred_role", AbyssalShipDoctrine.defaultRoleForArchetype(archetype));
        double cruiseDepth = GsonHelper.getAsDouble(doc, "submerged_cruise_depth", AbyssalShipDoctrine.DEFAULT_SUBMERGED_CRUISE_DEPTH);
        double evadeDepth = GsonHelper.getAsDouble(doc, "submerged_evade_depth", Math.max(cruiseDepth, AbyssalShipDoctrine.DEFAULT_SUBMERGED_EVADE_DEPTH));
        int evadeTicks = GsonHelper.getAsInt(doc, "submerged_evade_ticks", AbyssalShipDoctrine.DEFAULT_SUBMERGED_EVADE_TICKS);
        return new AbyssalShipDoctrine(archetype, minEngage, maxEngage, role, cruiseDepth, evadeDepth, evadeTicks);
    }

    private static AbyssalFriendlyFireSpec parseFriendlyFire(JsonObject parent, String key) {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) {
            return AbyssalFriendlyFireSpec.INHERIT;
        }
        JsonObject ff = parent.getAsJsonObject(key);
        AbyssalFriendlyFireMode mode = AbyssalFriendlyFireMode.INHERIT;
        if (ff.has("mode")) {
            AbyssalFriendlyFireMode parsed = AbyssalFriendlyFireMode.tryParse(GsonHelper.getAsString(ff, "mode"));
            if (parsed == null) {
                throw new IllegalArgumentException("Unknown friendly_fire mode: " + ff.get("mode"));
            }
            mode = parsed;
        }
        float mult = ff.has("damage_multiplier")
                ? GsonHelper.getAsFloat(ff, "damage_multiplier")
                : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        return new AbyssalFriendlyFireSpec(mode, mult);
    }

    private static AbyssalTerrainDestructionMode parseTerrainMode(JsonObject obj, AbyssalTerrainDestructionMode fallback) {
        if (!obj.has("terrain_destruction")) return fallback;
        AbyssalTerrainDestructionMode parsed = AbyssalTerrainDestructionMode.tryParse(GsonHelper.getAsString(obj, "terrain_destruction"));
        if (parsed == null) {
            throw new IllegalArgumentException("Unknown terrain_destruction mode: " + obj.get("terrain_destruction"));
        }
        return parsed;
    }

    private static AbyssalWeaponLoadout parseWeapons(
            JsonObject root, AbyssalHullClass hullClass, double sightRange, double minEngage, double maxEngage,
            int fireInterval, int telegraph, int volleySize, int volleyStagger,
            float shellDamage, float shellSpeed, float shellGravity, float shellSplashRadius) {
        if (!root.has("weapons") || !root.get("weapons").isJsonObject()) {
            return AbyssalWeaponLoadout.deriveLegacyDefault(
                    hullClass, sightRange, minEngage, maxEngage,
                    fireInterval, telegraph, volleySize, volleyStagger,
                    shellDamage, shellSpeed, shellGravity, shellSplashRadius);
        }
        JsonObject w = root.getAsJsonObject("weapons");
        AbyssalWeaponLoadout.MainBatterySpec main = parseMainBattery(w, hullClass, sightRange,
                fireInterval, telegraph, volleySize, volleyStagger, shellDamage, shellSpeed, shellGravity, shellSplashRadius);
        AbyssalWeaponLoadout.SecondaryAaSpec secondary = parseSecondaryAa(w, sightRange);
        AbyssalWeaponLoadout.TorpedoTubeSpec torpedo = parseTorpedoTube(w, maxEngage);
        AbyssalWeaponLoadout.AswSuiteSpec asw = parseAswSuite(w, sightRange);
        AbyssalWeaponLoadout.MissilePodSpec missile = parseMissilePod(w);
        AbyssalWeaponLoadout.AirWingSpec air = parseAirWing(w, fireInterval, telegraph, volleySize);
        return new AbyssalWeaponLoadout(main, secondary, torpedo, asw, missile, air);
    }

    private static @Nullable AbyssalWeaponLoadout.MainBatterySpec parseMainBattery(
            JsonObject w, AbyssalHullClass hull, double sightRange,
            int defInterval, int defTelegraph, int defVolley, int defStagger,
            float defDamage, float defSpeed, float defGravity, float defSplash) {
        if (!w.has("main_battery") || !w.get("main_battery").isJsonObject()) return null;
        JsonObject mb = w.getAsJsonObject("main_battery");
        AbyssalAmmoPolicy policy = AbyssalAmmoPolicy.HE_ONLY;
        if (mb.has("ammo_policy")) {
            AbyssalAmmoPolicy parsed = AbyssalAmmoPolicy.tryParse(GsonHelper.getAsString(mb, "ammo_policy"));
            if (parsed == null) throw new IllegalArgumentException("Unknown ammo_policy: " + mb.get("ammo_policy"));
            policy = parsed;
        }
        float apIgnore = GsonHelper.getAsFloat(mb, "ap_armor_ignore", 0.0F);
        float adaptiveArmor = GsonHelper.getAsFloat(mb, "adaptive_armor_threshold", 12.0F);
        int interval = GsonHelper.getAsInt(mb, "fire_interval_ticks", Math.max(10, defInterval));
        int tele = GsonHelper.getAsInt(mb, "telegraph_ticks", defTelegraph);
        int volley = GsonHelper.getAsInt(mb, "volley_size", Math.max(1, defVolley));
        int stagger = GsonHelper.getAsInt(mb, "volley_stagger_ticks", defStagger);
        float damage = GsonHelper.getAsFloat(mb, "damage", defDamage);
        float splash = GsonHelper.getAsFloat(mb, "splash_radius", Math.max(0.5F, defSplash));
        float speed = GsonHelper.getAsFloat(mb, "shell_speed", defSpeed > 0.0F ? defSpeed : 1.55F);
        float gravity = GsonHelper.getAsFloat(mb, "shell_gravity", defGravity > 0.0F ? defGravity : 0.030F);
        float defaultDisp = hull == AbyssalHullClass.HEAVY_CRUISER || hull == AbyssalHullClass.BATTLESHIP ? 1.6F : 2.0F;
        float dispersion = GsonHelper.getAsFloat(mb, "dispersion_deg", defaultDisp);
        double lead = GsonHelper.getAsDouble(mb, "lead_factor", 0.45);
        float defaultScale = hull == AbyssalHullClass.BATTLESHIP ? 1.30F : hull == AbyssalHullClass.DESTROYER ? 0.90F : 1.15F;
        float scale = GsonHelper.getAsFloat(mb, "visual_scale", defaultScale);
        double minR = GsonHelper.getAsDouble(mb, "min_range", 0.0);
        double maxR = GsonHelper.getAsDouble(mb, "max_range", Math.max(16.0, sightRange));
        AbyssalFriendlyFireSpec ff = parseFriendlyFire(mb, "friendly_fire");
        AbyssalTerrainDestructionMode td = parseTerrainMode(mb, AbyssalTerrainDestructionMode.INHERIT);
        return new AbyssalWeaponLoadout.MainBatterySpec(
                policy, apIgnore, adaptiveArmor, interval, tele, volley, stagger,
                damage, splash, speed, gravity, dispersion, lead, scale, minR, maxR, ff, td);
    }

    private static @Nullable AbyssalWeaponLoadout.SecondaryAaSpec parseSecondaryAa(JsonObject w, double sightRange) {
        if (!w.has("secondary_aa") || !w.get("secondary_aa").isJsonObject()) return null;
        JsonObject sec = w.getAsJsonObject("secondary_aa");
        double closeRange = GsonHelper.getAsDouble(sec, "surface_close_range", 0.0);
        int closeCd = GsonHelper.getAsInt(sec, "surface_cooldown_ticks", closeRange > 0.0 ? 36 : 0);
        float closeDmg = GsonHelper.getAsFloat(sec, "surface_damage", closeRange > 0.0 ? 6.0F : 0.0F);
        float closeSpeed = GsonHelper.getAsFloat(sec, "surface_shell_speed", 1.50F);
        float closeSplash = GsonHelper.getAsFloat(sec, "surface_splash_radius", 1.5F);
        AbyssalAaMode aaMode = AbyssalAaMode.NONE;
        if (sec.has("aa_mode")) {
            AbyssalAaMode parsed = AbyssalAaMode.tryParse(GsonHelper.getAsString(sec, "aa_mode"));
            if (parsed == null) throw new IllegalArgumentException("Unknown aa_mode: " + sec.get("aa_mode"));
            aaMode = parsed;
        }
        double aaRange = GsonHelper.getAsDouble(sec, "aa_range", aaMode == AbyssalAaMode.NONE ? 0.0 : Math.min(48.0, Math.max(28.0, sightRange)));
        int aaCd = GsonHelper.getAsInt(sec, "aa_cooldown_ticks", aaMode == AbyssalAaMode.NONE ? 0 : 24);
        float aaDmg = GsonHelper.getAsFloat(sec, "aa_damage", aaMode == AbyssalAaMode.NONE ? 0.0F : 7.0F);
        float aaProx = GsonHelper.getAsFloat(sec, "aa_proximity_radius", 3.0F);
        boolean interceptMissiles = GsonHelper.getAsBoolean(sec, "intercept_missiles", false);
        AbyssalFriendlyFireSpec ff = parseFriendlyFire(sec, "friendly_fire");
        AbyssalTerrainDestructionMode td = parseTerrainMode(sec, AbyssalTerrainDestructionMode.INHERIT);
        return new AbyssalWeaponLoadout.SecondaryAaSpec(
                closeRange, closeCd, closeDmg, closeSpeed, closeSplash,
                aaMode, aaRange, aaCd, aaDmg, aaProx, interceptMissiles, ff, td);
    }

    private static @Nullable AbyssalWeaponLoadout.TorpedoTubeSpec parseTorpedoTube(JsonObject w, double maxEngage) {
        if (!w.has("torpedo_tube") || !w.get("torpedo_tube").isJsonObject()) return null;
        JsonObject tt = w.getAsJsonObject("torpedo_tube");
        int salvo = GsonHelper.getAsInt(tt, "salvo_count", 1);
        float spread = GsonHelper.getAsFloat(tt, "spread_angle_deg", salvo > 1 ? 6.0F : 0.0F);
        boolean guided = GsonHelper.getAsBoolean(tt, "guided", false);
        int cd = GsonHelper.getAsInt(tt, "cooldown_ticks", 160);
        int tele = GsonHelper.getAsInt(tt, "telegraph_ticks", 0);
        double minR = GsonHelper.getAsDouble(tt, "min_range", 6.0);
        double maxR = GsonHelper.getAsDouble(tt, "max_range", Math.max(28.0, maxEngage + 4.0));
        float dmg = GsonHelper.getAsFloat(tt, "damage", 14.0F);
        float speed = GsonHelper.getAsFloat(tt, "water_speed", 0.76F);
        int maxTicks = GsonHelper.getAsInt(tt, "max_water_ticks", 95);
        double floodMult = GsonHelper.getAsDouble(tt, "flooding_duration_mult", 1.0);
        boolean reqWater = GsonHelper.getAsBoolean(tt, "require_water_target", true);
        AbyssalFriendlyFireSpec ff = parseFriendlyFire(tt, "friendly_fire");
        AbyssalTerrainDestructionMode td = parseTerrainMode(tt, AbyssalTerrainDestructionMode.INHERIT);
        return new AbyssalWeaponLoadout.TorpedoTubeSpec(
                salvo, spread, guided, cd, tele, minR, maxR, dmg, speed, maxTicks, floodMult, reqWater, ff, td);
    }

    private static @Nullable AbyssalWeaponLoadout.AswSuiteSpec parseAswSuite(JsonObject w, double sightRange) {
        if (!w.has("asw_suite") || !w.get("asw_suite").isJsonObject()) return null;
        JsonObject asw = w.getAsJsonObject("asw_suite");
        boolean hasSonar = GsonHelper.getAsBoolean(asw, "has_sonar", true);
        double sonarRange = GsonHelper.getAsDouble(asw, "sonar_range", sightRange);
        int dcCd = GsonHelper.getAsInt(asw, "depth_charge_cooldown_ticks", 0);
        double dcRange = GsonHelper.getAsDouble(asw, "depth_charge_range", dcCd > 0 ? 18.0 : 0.0);
        float landDmg = GsonHelper.getAsFloat(asw, "land_damage", dcCd > 0 ? 6.0F : 0.0F);
        float uwDmg = GsonHelper.getAsFloat(asw, "underwater_damage", dcCd > 0 ? 16.0F : 0.0F);
        float landRad = GsonHelper.getAsFloat(asw, "land_radius", 2.0F);
        float uwRad = GsonHelper.getAsFloat(asw, "underwater_radius", 4.0F);
        AbyssalFriendlyFireSpec ff = parseFriendlyFire(asw, "friendly_fire");
        AbyssalTerrainDestructionMode td = parseTerrainMode(asw, AbyssalTerrainDestructionMode.INHERIT);
        return new AbyssalWeaponLoadout.AswSuiteSpec(
                hasSonar, sonarRange, dcCd, dcRange, landDmg, uwDmg, landRad, uwRad, ff, td);
    }

    private static @Nullable AbyssalWeaponLoadout.MissilePodSpec parseMissilePod(JsonObject w) {
        if (!w.has("missile_pod") || !w.get("missile_pod").isJsonObject()) return null;
        JsonObject mp = w.getAsJsonObject("missile_pod");
        AbyssalWeaponLoadout.AntiShipMissileSpec asm = null;
        if (mp.has("anti_ship") && mp.get("anti_ship").isJsonObject()) {
            JsonObject a = mp.getAsJsonObject("anti_ship");
            asm = new AbyssalWeaponLoadout.AntiShipMissileSpec(
                    GsonHelper.getAsInt(a, "cooldown_ticks", 260),
                    GsonHelper.getAsInt(a, "telegraph_ticks", 20),
                    GsonHelper.getAsInt(a, "salvo_count", 1),
                    GsonHelper.getAsInt(a, "max_active", 1),
                    GsonHelper.getAsDouble(a, "min_range", 20.0),
                    GsonHelper.getAsDouble(a, "max_range", 76.0),
                    GsonHelper.getAsFloat(a, "damage", 24.0F),
                    GsonHelper.getAsFloat(a, "armor_ignore", 0.35F),
                    parseFriendlyFire(a, "friendly_fire"),
                    parseTerrainMode(a, AbyssalTerrainDestructionMode.INHERIT));
        }
        AbyssalWeaponLoadout.AntiAirMissileSpec sam = null;
        if (mp.has("anti_air") && mp.get("anti_air").isJsonObject()) {
            JsonObject a = mp.getAsJsonObject("anti_air");
            sam = new AbyssalWeaponLoadout.AntiAirMissileSpec(
                    GsonHelper.getAsInt(a, "cooldown_ticks", 90),
                    GsonHelper.getAsDouble(a, "range", 60.0),
                    GsonHelper.getAsFloat(a, "damage", 16.0F),
                    GsonHelper.getAsBoolean(a, "intercept_aircraft", true),
                    GsonHelper.getAsBoolean(a, "intercept_missiles", true),
                    parseFriendlyFire(a, "friendly_fire"));
        }
        if (asm == null && sam == null) return null;
        return new AbyssalWeaponLoadout.MissilePodSpec(asm, sam);
    }

    private static @Nullable AbyssalWeaponLoadout.AirWingSpec parseAirWing(
            JsonObject w, int defInterval, int defTelegraph, int defVolley) {
        if (!w.has("air_wing") || !w.get("air_wing").isJsonObject()) return null;
        JsonObject aw = w.getAsJsonObject("air_wing");
        int maxWaves = GsonHelper.getAsInt(aw, "max_concurrent_waves", Math.clamp(defVolley > 0 ? defVolley : 1, 1, 4));
        int launchCd = GsonHelper.getAsInt(aw, "launch_cooldown_ticks", Math.max(40, defInterval));
        int staggerCd = GsonHelper.getAsInt(aw, "stagger_cooldown_ticks", maxWaves > 1 ? 45 : 0);
        int tele = GsonHelper.getAsInt(aw, "telegraph_ticks", defTelegraph);
        List<AircraftRole> cycle = new ArrayList<>();
        if (aw.has("sortie_cycle") && aw.get("sortie_cycle").isJsonArray()) {
            for (JsonElement el : aw.getAsJsonArray("sortie_cycle")) {
                if (el != null && el.isJsonPrimitive()) {
                    cycle.add(parseAircraftRole(el.getAsString()));
                }
            }
        }
        if (cycle.isEmpty()) {
            cycle.add(AircraftRole.BOMBER);
            cycle.add(AircraftRole.FIGHTER);
        }
        EnumMap<AircraftRole, AbyssalAirWingProfile> profiles = new EnumMap<>(AircraftRole.class);
        if (aw.has("profiles") && aw.get("profiles").isJsonObject()) {
            JsonObject pObj = aw.getAsJsonObject("profiles");
            for (var entry : pObj.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                AircraftRole role = parseAircraftRole(entry.getKey());
                AbyssalAirWingProfile base = AbyssalAirWingProfile.defaultFor(role);
                JsonObject po = entry.getValue().getAsJsonObject();
                profiles.put(role, new AbyssalAirWingProfile(
                        role,
                        GsonHelper.getAsFloat(po, "hp", base.battleHp()),
                        GsonHelper.getAsFloat(po, "speed", base.speed()),
                        GsonHelper.getAsInt(po, "payload_count", GsonHelper.getAsInt(po, "bomb_count", base.payloadCount())),
                        GsonHelper.getAsFloat(po, "damage", base.damage()),
                        GsonHelper.getAsFloat(po, "splash_radius", base.splashRadius()),
                        GsonHelper.getAsInt(po, "patrol_ticks", base.patrolTicks()),
                        parseOptionalResourceLocation(po, "visual_equipment_id"),
                        parseFriendlyFire(po, "friendly_fire"),
                        parseTerrainMode(po, base.terrainDestruction())));
            }
        }
        return new AbyssalWeaponLoadout.AirWingSpec(maxWaves, launchCd, staggerCd, tele, cycle, profiles);
    }

    private static AircraftRole parseAircraftRole(String raw) {
        String norm = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        for (AircraftRole r : AircraftRole.values()) {
            if (r.name().equals(norm)) return r;
        }
        throw new IllegalArgumentException("Unknown AircraftRole: " + raw);
    }

    private static @Nullable ResourceLocation parseOptionalResourceLocation(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return null;
        String raw = GsonHelper.getAsString(obj, key).trim();
        if (raw.isEmpty()) return null;
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) {
            throw new IllegalArgumentException("Invalid ResourceLocation for " + key + ": " + raw);
        }
        return parsed;
    }

    private static List<String> parseStringList(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) return List.of();
        JsonArray arr = obj.getAsJsonArray(key);
        List<String> list = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (el != null && el.isJsonPrimitive()) {
                String s = el.getAsString().trim();
                if (!s.isEmpty() && !list.contains(s)) {
                    list.add(s);
                }
            }
        }
        return List.copyOf(list);
    }
}
