package com.lex0v0.piranport.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.GuidanceKind;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.ArmorClass;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.equipment.MissileRole;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import com.lex0v0.piranport.domain.equipment.TorpedoUse;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端装备三表合一数据包加载器：读取 data/<ns>/piranport/equipment/*.json 并同步原子更新 Equipment / WeaponCombat / AircraftCombat 三目录。
public final class EquipmentDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/equipment";
    private static final Gson GSON = new GsonBuilder().create();

    public record ParsedEquipment(
            int order,
            EquipmentDefinition definition,
            @Nullable WeaponCombatSpec weaponSpec,
            @Nullable AircraftCombatSpec aircraftSpec) {}

    public record Bundle(
            List<EquipmentDefinition> definitions,
            List<WeaponCombatSpec> weapons,
            List<AircraftCombatSpec> aircraft) {}

    public EquipmentDataLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Bundle bundle = parseAll(objects);
        if (bundle.definitions().isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "No valid equipment definitions loaded from {}, keeping builtin defaults", DIRECTORY);
            EquipmentDefinitions.resetToBuiltins();
            WeaponCombatCatalog.resetToBuiltins();
            AircraftCombatCatalog.resetToBuiltins();
            return;
        }
        EquipmentDefinitions.replaceAll(bundle.definitions());
        WeaponCombatCatalog.replaceAll(bundle.weapons());
        AircraftCombatCatalog.replaceAll(bundle.aircraft());
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "equipment",
                "definitions", bundle.definitions().size(),
                "weapons", bundle.weapons().size(),
                "aircraft", bundle.aircraft().size());
    }

    public static Bundle parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) {
            return new Bundle(List.of(), List.of(), List.of());
        }
        List<ParsedEquipment> parsed = new ArrayList<>(objects.size());
        for (var entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (id == null || element == null || !element.isJsonObject()) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping non-object equipment definition {}", id);
                continue;
            }
            ParsedEquipment item = parseEntry(id, element.getAsJsonObject());
            if (item != null) {
                parsed.add(item);
            }
        }
        parsed.sort(Comparator.comparingInt(ParsedEquipment::order)
                .thenComparing(p -> p.definition().id().toString()));
        List<EquipmentDefinition> defs = new ArrayList<>(parsed.size());
        List<WeaponCombatSpec> weapons = new ArrayList<>();
        List<AircraftCombatSpec> aircraft = new ArrayList<>();
        for (ParsedEquipment item : parsed) {
            defs.add(item.definition());
            if (item.weaponSpec() != null) weapons.add(item.weaponSpec());
            if (item.aircraftSpec() != null) aircraft.add(item.aircraftSpec());
        }
        return new Bundle(List.copyOf(defs), List.copyOf(weapons), List.copyOf(aircraft));
    }

    public static @Nullable ParsedEquipment parseEntry(ResourceLocation id, JsonObject obj) {
        try {
            EquipmentCategory category = parseCategory(GsonHelper.getAsString(obj, "category"));
            if (category == null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping equipment {}: unknown category", id);
                return null;
            }
            List<String> aliases = ShipDataLoader.parseStringList(obj, "aliases");
            int maxDamage = GsonHelper.getAsInt(obj, "max_damage");
            if (maxDamage <= 0) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping equipment {}: max_damage must be positive", id);
                return null;
            }
            ShipStats modifiers = parseModifiers(obj);
            int fuelCapacity = Math.max(0, GsonHelper.getAsInt(obj, "fuel_capacity", 0));
            Optional<GunClass> gunClass = obj.has("gun_class")
                    ? Optional.ofNullable(parseEnum(GunClass.class, GsonHelper.getAsString(obj, "gun_class")))
                    : Optional.empty();
            Optional<TorpedoUse> torpedoUse = obj.has("torpedo_use")
                    ? Optional.ofNullable(parseEnum(TorpedoUse.class, GsonHelper.getAsString(obj, "torpedo_use")))
                    : Optional.empty();
            Optional<ArmorClass> armorClass = obj.has("armor_class")
                    ? Optional.ofNullable(parseEnum(ArmorClass.class, GsonHelper.getAsString(obj, "armor_class")))
                    : Optional.empty();
            Optional<MissileSpec> missileSpec = parseMissileSpec(obj);

            NavalTier tier = NavalTier.T1;
            if (obj.has("tier")) {
                var parsedTier = NavalTier.tryParse(GsonHelper.getAsString(obj, "tier"));
                if (parsedTier.isEmpty()) {
                    ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping equipment {}: unknown tier", id);
                    return null;
                }
                tier = parsedTier.get();
            }
            EquipmentDefinition def = new EquipmentDefinition(
                    id, category, aliases, maxDamage, modifiers, fuelCapacity,
                    gunClass, torpedoUse, armorClass, missileSpec, tier);

            AircraftCombatSpec aircraftSpec = null;
            if (obj.has("aircraft") && obj.get("aircraft").isJsonObject()) {
                aircraftSpec = parseAircraft(id, category, obj.getAsJsonObject("aircraft"));
                if (aircraftSpec == null) return null;
            }

            WeaponCombatSpec weaponSpec = null;
            if (obj.has("combat") && obj.get("combat").isJsonObject()) {
                weaponSpec = parseWeapon(id, category, missileSpec, aircraftSpec, obj.getAsJsonObject("combat"));
                if (weaponSpec == null) return null;
            }

            int order = GsonHelper.getAsInt(obj, "order", Integer.MAX_VALUE);
            return new ParsedEquipment(order, def, weaponSpec, aircraftSpec);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Failed to parse equipment {}: {}", id, ex.getMessage());
            return null;
        }
    }

    private static ShipStats parseModifiers(JsonObject root) {
        if (!root.has("modifiers") || !root.get("modifiers").isJsonObject()) {
            return ShipStats.ZERO;
        }
        JsonObject mod = root.getAsJsonObject("modifiers");
        return new ShipStats(
                GsonHelper.getAsDouble(mod, "durability", 0.0),
                GsonHelper.getAsDouble(mod, "armor", 0.0),
                GsonHelper.getAsDouble(mod, "speed", 0.0));
    }

    private static Optional<MissileSpec> parseMissileSpec(JsonObject root) {
        if (!root.has("missile_spec") || !root.get("missile_spec").isJsonObject()) {
            return Optional.empty();
        }
        JsonObject ms = root.getAsJsonObject("missile_spec");
        MissileRole role = parseEnum(MissileRole.class, GsonHelper.getAsString(ms, "role"));
        if (role == null) return Optional.empty();
        boolean subCapable = GsonHelper.getAsBoolean(ms, "submarine_capable", false);
        return Optional.of(new MissileSpec(role, subCapable));
    }

    private static @Nullable AircraftCombatSpec parseAircraft(ResourceLocation id, EquipmentCategory category, JsonObject obj) {
        AircraftRole role = parseEnum(AircraftRole.class, GsonHelper.getAsString(obj, "role"));
        if (role == null) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping aircraft {}: unknown role", id);
            return null;
        }
        AmmunitionType ammoType = null;
        if (obj.has("ammo_type") && !obj.get("ammo_type").isJsonNull()) {
            ammoType = parseAmmunitionType(GsonHelper.getAsString(obj, "ammo_type"));
            if (ammoType == null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping aircraft {}: unknown ammo_type", id);
                return null;
            }
        }
        return new AircraftCombatSpec(
                id,
                category,
                role,
                ammoType,
                GsonHelper.getAsInt(obj, "min_sortie_ammo", 0),
                GsonHelper.getAsInt(obj, "max_sortie_ammo", 0),
                GsonHelper.getAsInt(obj, "ammo_per_attack", 0),
                GsonHelper.getAsFloat(obj, "max_battle_hp"),
                GsonHelper.getAsInt(obj, "visual_wingmen", 1),
                GsonHelper.getAsInt(obj, "turnaround_ticks", AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS),
                GsonHelper.getAsDouble(obj, "cruise_altitude"),
                GsonHelper.getAsDouble(obj, "max_operating_radius"),
                GsonHelper.getAsFloat(obj, "cruise_speed"),
                GsonHelper.getAsFloat(obj, "dive_speed"),
                GsonHelper.getAsFloat(obj, "primary_base_damage", 0.0F),
                GsonHelper.getAsFloat(obj, "secondary_base_damage", 0.0F),
                GsonHelper.getAsFloat(obj, "splash_radius", 0.0F),
                GsonHelper.getAsInt(obj, "strafe_cooldown_ticks", 0));
    }

    private static @Nullable WeaponCombatSpec parseWeapon(ResourceLocation id, EquipmentCategory category,
                                                          Optional<MissileSpec> missileSpec,
                                                          @Nullable AircraftCombatSpec aircraft,
                                                          JsonObject obj) {
        GuidanceKind guidance = parseEnum(GuidanceKind.class, GsonHelper.getAsString(obj, "guidance", "ballistic"));
        if (guidance == null) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping weapon {}: unknown guidance", id);
            return null;
        }
        float defaultPrimary = aircraft != null ? aircraft.primaryBaseDamage() : 0.0F;
        float defaultSecondary = aircraft != null ? aircraft.secondaryBaseDamage() : 0.0F;
        float defaultSpeed = aircraft != null ? aircraft.cruiseSpeedBlocksPerTick() : 1.0F;
        double defaultRange = aircraft != null ? aircraft.maxOperatingRadius() : 32.0;
        float defaultSplash = aircraft != null ? aircraft.splashRadius() : 0.0F;
        int defaultReload = aircraft != null ? aircraft.turnAroundCooldownTicks() : 40;

        return new WeaponCombatSpec(
                id,
                category,
                GsonHelper.getAsInt(obj, "barrels", 1),
                GsonHelper.getAsInt(obj, "ammo_cost_per_shot", 1),
                GsonHelper.getAsInt(obj, "reload_ticks", defaultReload),
                GsonHelper.getAsInt(obj, "converge_ticks", 0),
                GsonHelper.getAsFloat(obj, "base_damage", defaultPrimary),
                GsonHelper.getAsFloat(obj, "secondary_damage", defaultSecondary),
                GsonHelper.getAsFloat(obj, "muzzle_speed", defaultSpeed),
                GsonHelper.getAsFloat(obj, "gravity", 0.0F),
                GsonHelper.getAsDouble(obj, "effective_range", defaultRange),
                GsonHelper.getAsFloat(obj, "spread_base_deg", 0.0F),
                GsonHelper.getAsFloat(obj, "spread_free_deg", 0.0F),
                GsonHelper.getAsFloat(obj, "he_splash_radius", defaultSplash),
                GsonHelper.getAsFloat(obj, "depth_charge_water_radius", 0.0F),
                GsonHelper.getAsFloat(obj, "ap_armor_ignore", 0.0F),
                GsonHelper.getAsFloat(obj, "aa_proximity_radius", 0.0F),
                GsonHelper.getAsInt(obj, "durability_cost", 1),
                guidance,
                GsonHelper.getAsBoolean(obj, "requires_lock", false),
                missileSpec);
    }

    private static @Nullable EquipmentCategory parseCategory(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (EquipmentCategory cat : EquipmentCategory.values()) {
            if (cat.path().equals(norm) || cat.name().equalsIgnoreCase(norm)) {
                return cat;
            }
        }
        return null;
    }

    private static @Nullable AmmunitionType parseAmmunitionType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (AmmunitionType type : AmmunitionType.values()) {
            if (type.id().getPath().equals(norm) || type.name().equalsIgnoreCase(norm)) {
                return type;
            }
        }
        return null;
    }

    private static <E extends Enum<E>> @Nullable E parseEnum(Class<E> enumType, String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
