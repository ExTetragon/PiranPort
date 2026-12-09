package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftSortieStateMath;
import com.lex0v0.piranport.domain.combat.GuidanceKind;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.ArmorClass;
import com.lex0v0.piranport.domain.equipment.ArmorSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import com.lex0v0.piranport.domain.equipment.PropulsionSpec;
import com.lex0v0.piranport.domain.equipment.SensorSpec;
import com.lex0v0.piranport.domain.equipment.TorpedoUse;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端装备三表合一数据包加载器：读取 data/<ns>/piranport/equipment/*.json 并同步原子更新 Equipment / WeaponCombat / AircraftCombat 三目录。
public final class EquipmentDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/equipment";

    public record ParsedEquipment(int order, EquipmentDefinition definition,
                                  @Nullable WeaponCombatSpec weaponSpec,
                                  @Nullable AircraftCombatSpec aircraftSpec) {}

    public record Bundle(List<EquipmentDefinition> definitions,
                         List<WeaponCombatSpec> weapons,
                         List<AircraftCombatSpec> aircraft) {}

    private record SensorDto(
            @Nullable Double range, @Nullable Double converge,
            @Nullable Double secondary, @Nullable Double underwater) {}

    private record AircraftDto(
            AircraftRole role, @Nullable AmmunitionType ammoType,
            int minSortieAmmo, int maxSortieAmmo, int ammoPerAttack,
            @Nullable Float maxBattleHp, @Nullable Float perPlaneHp,
            int visualWingmen, int turnaroundTicks,
            double cruiseAltitude, double maxOperatingRadius, float cruiseSpeed, float diveSpeed,
            float primaryBaseDamage, float secondaryBaseDamage, float splashRadius, int strafeCooldownTicks,
            @Nullable Integer maxPasses, @Nullable Integer dropPerPass,
            @Nullable Integer rippleIntervalTicks, @Nullable Integer strafeBurstCount,
            @Nullable Integer regroupOrbitTicks, @Nullable Float regroupAaHitMultiplier,
            @Nullable Double autoRetargetRadius, @Nullable Float aswDamageMultiplier) {}

    private record WeaponDto(
            int barrels, int ammoCostPerShot, @Nullable Integer reloadTicks, int convergeTicks,
            @Nullable Float baseDamage, @Nullable Float secondaryDamage, @Nullable Float muzzleSpeed,
            float gravity, @Nullable Double effectiveRange, float spreadBaseDeg, float spreadFreeDeg,
            @Nullable Float heSplashRadius, float depthChargeWaterRadius, float apArmorIgnore,
            float aaProximityRadius, int durabilityCost, GuidanceKind guidance, boolean requiresLock,
            @Nullable Float guidedWaterSpeed, @Nullable Integer maxWaterTicks,
            @Nullable Double floodingDurationMultiplier, @Nullable Boolean canInterceptMissiles) {}

    private record RootDto(
            EquipmentCategory category, List<String> aliases, int maxDamage, ShipStats modifiers,
            int fuelCapacity, Optional<GunClass> gunClass, Optional<TorpedoUse> torpedoUse,
            Optional<ArmorClass> armorClass, Optional<MissileSpec> missileSpec, NavalTier tier,
            @Nullable Double armorToughness, @Nullable Double impactPoints, @Nullable Double floodingDurationReduction,
            @Nullable SensorDto sensor, @Nullable Double fuelConsumptionMultiplier,
            @Nullable AircraftDto aircraft, @Nullable WeaponDto combat, int order) {}

    private static final Codec<ShipStats> MODIFIERS_CODEC = RecordCodec.builder(ShipStats.class)
            .defaultValue("durability", 0.0).defaultValue("armor", 0.0).defaultValue("speed", 0.0).build();
    private static final Codec<MissileSpec> MISSILE_CODEC = RecordCodec.builder(MissileSpec.class)
            .defaultValue("submarineCapable", false).build();
    private static final Codec<SensorDto> SENSOR_CODEC = RecordCodec.builder(SensorDto.class)
            .allOptionalNullable()
            .alias("range", "range_weight")
            .alias("converge", "converge_weight")
            .alias("secondary", "secondary_range_weight")
            .alias("underwater", "underwater_weight")
            .build();
    private static final Codec<AircraftDto> AIRCRAFT_CODEC = RecordCodec.builder(AircraftDto.class)
            .nullable("ammoType", "maxBattleHp", "perPlaneHp", "maxPasses", "dropPerPass",
                    "rippleIntervalTicks", "strafeBurstCount", "regroupOrbitTicks",
                    "regroupAaHitMultiplier", "autoRetargetRadius", "aswDamageMultiplier")
            .defaultValue("minSortieAmmo", 0).defaultValue("maxSortieAmmo", 0).defaultValue("ammoPerAttack", 0)
            .defaultValue("visualWingmen", 1).defaultValue("turnaroundTicks", AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS)
            .defaultValue("primaryBaseDamage", 0.0F).defaultValue("secondaryBaseDamage", 0.0F)
            .defaultValue("splashRadius", 0.0F).defaultValue("strafeCooldownTicks", 0).build();
    private static final Codec<WeaponDto> WEAPON_CODEC = RecordCodec.builder(WeaponDto.class)
            .defaultValue("barrels", 1).defaultValue("ammoCostPerShot", 1).defaultValue("convergeTicks", 0)
            .defaultValue("gravity", 0.0F).defaultValue("spreadBaseDeg", 0.0F).defaultValue("spreadFreeDeg", 0.0F)
            .defaultValue("depthChargeWaterRadius", 0.0F).defaultValue("apArmorIgnore", 0.0F)
            .defaultValue("aaProximityRadius", 0.0F).defaultValue("durabilityCost", 1)
            .defaultValue("guidance", GuidanceKind.BALLISTIC).defaultValue("requiresLock", false)
            .nullable("reloadTicks", "baseDamage", "secondaryDamage", "muzzleSpeed", "effectiveRange",
                    "heSplashRadius", "guidedWaterSpeed", "maxWaterTicks", "floodingDurationMultiplier",
                    "canInterceptMissiles")
            .build();
    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .codec("modifiers", MODIFIERS_CODEC).defaultValue("modifiers", ShipStats.ZERO)
            .defaultValue("fuelCapacity", 0).codec("missileSpec", MISSILE_CODEC)
            .defaultValue("tier", NavalTier.T1)
            .codec("sensor", SENSOR_CODEC)
            .codec("aircraft", AIRCRAFT_CODEC).codec("combat", WEAPON_CODEC)
            .nullable("armorToughness", "impactPoints", "floodingDurationReduction",
                    "sensor", "fuelConsumptionMultiplier", "aircraft", "combat")
            .defaultValue("order", Integer.MAX_VALUE)
            .defaultEmptyCollections().build();

    public EquipmentDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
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
        List<ParsedEquipment> parsed = CodecDataLoader.parseList("equipment", objects, EquipmentDataLoader::parseEntry, false);
        if (parsed.isEmpty()) return new Bundle(List.of(), List.of(), List.of());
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
            RootDto d = CodecDataLoader.decode(ROOT_CODEC, obj);
            if (d.maxDamage <= 0) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "Skipping equipment {}: max_damage must be positive", id);
                return null;
            }
            Set<String> aliases = new LinkedHashSet<>();
            for (String a : d.aliases) {
                if (a != null && !a.isBlank()) aliases.add(a);
            }
            Optional<ArmorSpec> armorSpec = Optional.empty();
            if (d.armorToughness != null || d.impactPoints != null || d.floodingDurationReduction != null) {
                double defTough = d.armorClass.map(EquipmentSurvivalMath::armorToughnessBonus).orElse(0.0);
                double defImpact = d.armorClass.map(EquipmentSurvivalMath::armorImpactPoints).orElse(0.0);
                armorSpec = Optional.of(new ArmorSpec(
                        d.armorToughness != null ? d.armorToughness : defTough,
                        d.impactPoints != null ? d.impactPoints : defImpact,
                        d.floodingDurationReduction != null ? d.floodingDurationReduction : 0.0));
            }
            Optional<SensorSpec> sensorSpec = d.sensor == null ? Optional.empty()
                    : Optional.of(new SensorSpec(
                            d.sensor.range != null ? d.sensor.range : 0.0,
                            d.sensor.converge != null ? d.sensor.converge : 0.0,
                            d.sensor.secondary != null ? d.sensor.secondary : 0.0,
                            d.sensor.underwater != null ? d.sensor.underwater : 0.0));
            Optional<PropulsionSpec> propulsionSpec = d.fuelConsumptionMultiplier == null ? Optional.empty()
                    : Optional.of(new PropulsionSpec(d.fuelConsumptionMultiplier));
            EquipmentDefinition def = new EquipmentDefinition(
                    id, d.category, List.copyOf(aliases), d.maxDamage, d.modifiers, Math.max(0, d.fuelCapacity),
                    d.gunClass, d.torpedoUse, d.armorClass, d.missileSpec, d.tier,
                    armorSpec, sensorSpec, propulsionSpec);
            AircraftCombatSpec aircraft = d.aircraft == null ? null : toAircraft(id, d.category, d.aircraft);
            WeaponCombatSpec weapon = d.combat == null ? null : toWeapon(id, d.category, d.missileSpec, aircraft, d.combat);
            return new ParsedEquipment(d.order, def, weapon, aircraft);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "Failed to parse equipment {}: {}", id, ex.getMessage());
            return null;
        }
    }

    private static AircraftCombatSpec toAircraft(ResourceLocation id, EquipmentCategory cat, AircraftDto a) {
        int wingmen = Math.max(1, a.visualWingmen);
        float perPlaneHp;
        if (a.perPlaneHp != null) {
            if (a.maxBattleHp != null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG,
                        "Equipment {} defines both per_plane_hp and max_battle_hp; using per_plane_hp * visual_wingmen", id);
            }
            perPlaneHp = a.perPlaneHp;
        } else if (a.maxBattleHp != null) {
            perPlaneHp = a.maxBattleHp / wingmen;
        } else {
            throw new IllegalArgumentException("Aircraft spec requires per_plane_hp or max_battle_hp: " + id);
        }
        float totalHp = perPlaneHp * wingmen;
        int maxPasses = a.maxPasses != null ? a.maxPasses : (a.role == AircraftRole.RECONNAISSANCE ? 0 : 1);
        int dropPerPass = a.dropPerPass != null ? a.dropPerPass
                : (a.role == AircraftRole.RECONNAISSANCE ? 0
                : (a.role == AircraftRole.FIGHTER ? 1 : a.maxSortieAmmo));
        int rippleTicks = a.rippleIntervalTicks != null ? a.rippleIntervalTicks
                : AircraftSortieStateMath.defaultRippleIntervalTicks(a.role);
        int strafeBurst = a.strafeBurstCount != null ? a.strafeBurstCount
                : AircraftSortieStateMath.defaultStrafeBurstCount(a.role);
        int regroupTicks = a.regroupOrbitTicks != null ? a.regroupOrbitTicks
                : AircraftSortieStateMath.DEFAULT_REGROUP_ORBIT_TICKS;
        float regroupAaMult = a.regroupAaHitMultiplier != null ? a.regroupAaHitMultiplier
                : AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER;
        double retargetRadius = a.autoRetargetRadius != null ? a.autoRetargetRadius
                : AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS;
        float aswMult = a.aswDamageMultiplier != null ? a.aswDamageMultiplier : 1.0F;
        return new AircraftCombatSpec(
                id, cat, a.role, a.ammoType, a.minSortieAmmo, a.maxSortieAmmo, a.ammoPerAttack,
                totalHp, wingmen, a.turnaroundTicks, a.cruiseAltitude, a.maxOperatingRadius,
                a.cruiseSpeed, a.diveSpeed, a.primaryBaseDamage, a.secondaryBaseDamage,
                a.splashRadius, a.strafeCooldownTicks,
                perPlaneHp, maxPasses, dropPerPass, rippleTicks, strafeBurst,
                regroupTicks, regroupAaMult, retargetRadius, aswMult);
    }

    private static WeaponCombatSpec toWeapon(ResourceLocation id, EquipmentCategory cat,
                                             Optional<MissileSpec> missile, @Nullable AircraftCombatSpec ac, WeaponDto w) {
        return new WeaponCombatSpec(
                id, cat, w.barrels, w.ammoCostPerShot,
                w.reloadTicks != null ? w.reloadTicks : (ac != null ? ac.turnAroundCooldownTicks() : 40),
                w.convergeTicks,
                w.baseDamage != null ? w.baseDamage : (ac != null ? ac.primaryBaseDamage() : 0.0F),
                w.secondaryDamage != null ? w.secondaryDamage : (ac != null ? ac.secondaryBaseDamage() : 0.0F),
                w.muzzleSpeed != null ? w.muzzleSpeed : (ac != null ? ac.cruiseSpeedBlocksPerTick() : 1.0F),
                w.gravity,
                w.effectiveRange != null ? w.effectiveRange : (ac != null ? ac.maxOperatingRadius() : 32.0),
                w.spreadBaseDeg, w.spreadFreeDeg,
                w.heSplashRadius != null ? w.heSplashRadius : (ac != null ? ac.splashRadius() : 0.0F),
                w.depthChargeWaterRadius, w.apArmorIgnore, w.aaProximityRadius,
                w.durabilityCost, w.guidance, w.requiresLock, missile,
                w.guidedWaterSpeed != null ? w.guidedWaterSpeed : 0.0F,
                w.maxWaterTicks != null ? w.maxWaterTicks : 0,
                w.floodingDurationMultiplier != null ? w.floodingDurationMultiplier : 1.0,
                w.canInterceptMissiles != null ? w.canInterceptMissiles : true);
    }
}
