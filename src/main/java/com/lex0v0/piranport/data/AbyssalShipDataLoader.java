package com.lex0v0.piranport.data;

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
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端深海具体型号与演习标靶规格加载器：统一采用嵌套 hull/combat/identity/weapons 结构（已移除旧扁平回退）。
public final class AbyssalShipDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/abyssal_ships";

    private record HullDto(double maxHealth, @Nullable Double armor, @Nullable Double armorToughness,
                           @Nullable Double knockbackResistance, @Nullable Double cruiseSpeed,
                           @Nullable Double sightRange, @Nullable Double bossImpactPoints) {}

    private record CombatDto(@Nullable Double minEngageRange, @Nullable Double maxEngageRange,
                             @Nullable Integer fireIntervalTicks, @Nullable Integer telegraphTicks,
                             @Nullable Integer volleySize, @Nullable Integer volleyStaggerTicks,
                             @Nullable Float shellDamage, @Nullable Float shellSpeed,
                             @Nullable Float shellGravity, @Nullable Float shellSplashRadius) {
        static final CombatDto EMPTY = new CombatDto(null, null, null, null, null, null, null, null, null, null);
    }

    private record IdentityDto(@Nullable AbyssalHullClass hullClass, @Nullable String modelCode,
                               @Nullable AbyssalTier tier, @Nullable String displayNameKey,
                               @Nullable Integer xpReward, @Nullable AbyssalKillRewardTier killRewardTier,
                               @Nullable String lootTable, @Nullable List<String> tags) {}

    private record VisualDto(@Nullable String geoModel, @Nullable String texture, @Nullable String animation,
                             @Nullable Float renderScale, @Nullable Float shadowRadius, @Nullable String chargingTint) {}

    private record DoctrineDto(@Nullable AbyssalDoctrineArchetype archetype, @Nullable Double minEngageRange,
                               @Nullable Double maxEngageRange, @Nullable String preferredRole,
                               @Nullable Double submergedCruiseDepth, @Nullable Double submergedEvadeDepth,
                               @Nullable Integer submergedEvadeTicks) {}

    private record FfDto(@Nullable AbyssalFriendlyFireMode mode, @Nullable Float damageMultiplier) {
        AbyssalFriendlyFireSpec toSpec() {
            return new AbyssalFriendlyFireSpec(
                    mode != null ? mode : AbyssalFriendlyFireMode.INHERIT,
                    damageMultiplier != null ? damageMultiplier : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER);
        }
    }

    private record MainBatteryDto(@Nullable AbyssalAmmoPolicy ammoPolicy, @Nullable Float apArmorIgnore,
                                  @Nullable Float adaptiveArmorThreshold, @Nullable Integer fireIntervalTicks,
                                  @Nullable Integer telegraphTicks, @Nullable Integer volleySize,
                                  @Nullable Integer volleyStaggerTicks, @Nullable Float damage,
                                  @Nullable Float splashRadius, @Nullable Float shellSpeed,
                                  @Nullable Float shellGravity, @Nullable Float dispersionDeg,
                                  @Nullable Double leadFactor, @Nullable Float visualScale,
                                  @Nullable Double minRange, @Nullable Double maxRange,
                                  @Nullable FfDto friendlyFire, @Nullable AbyssalTerrainDestructionMode terrainDestruction) {}

    private record SecondaryAaDto(@Nullable Double surfaceCloseRange, @Nullable Integer surfaceCooldownTicks,
                                  @Nullable Float surfaceDamage, @Nullable Float surfaceShellSpeed,
                                  @Nullable Float surfaceSplashRadius, @Nullable AbyssalAaMode aaMode,
                                  @Nullable Double aaRange, @Nullable Integer aaCooldownTicks,
                                  @Nullable Float aaDamage, @Nullable Float aaProximityRadius,
                                  @Nullable Boolean interceptMissiles,
                                  @Nullable FfDto friendlyFire, @Nullable AbyssalTerrainDestructionMode terrainDestruction) {}

    private record TorpedoDto(@Nullable Integer salvoCount, @Nullable Float spreadAngleDeg, @Nullable Boolean guided,
                              @Nullable Integer cooldownTicks, @Nullable Integer telegraphTicks,
                              @Nullable Double minRange, @Nullable Double maxRange, @Nullable Float damage,
                              @Nullable Float waterSpeed, @Nullable Integer maxWaterTicks,
                              @Nullable Double floodingDurationMult, @Nullable Boolean requireWaterTarget,
                              @Nullable FfDto friendlyFire, @Nullable AbyssalTerrainDestructionMode terrainDestruction) {}

    private record AswDto(@Nullable Boolean hasSonar, @Nullable Double sonarRange,
                          @Nullable Integer depthChargeCooldownTicks, @Nullable Double depthChargeRange,
                          @Nullable Float landDamage, @Nullable Float underwaterDamage,
                          @Nullable Float landRadius, @Nullable Float underwaterRadius,
                          @Nullable FfDto friendlyFire, @Nullable AbyssalTerrainDestructionMode terrainDestruction) {}

    private record AsmDto(@Nullable Integer cooldownTicks, @Nullable Integer telegraphTicks,
                          @Nullable Integer salvoCount, @Nullable Integer maxActive,
                          @Nullable Double minRange, @Nullable Double maxRange, @Nullable Float damage,
                          @Nullable Float armorIgnore, @Nullable FfDto friendlyFire,
                          @Nullable AbyssalTerrainDestructionMode terrainDestruction,
                          @Nullable Boolean submarineLaunch) {}

    private record SamDto(@Nullable Integer cooldownTicks, @Nullable Double range, @Nullable Float damage,
                          @Nullable Boolean interceptAircraft, @Nullable Boolean interceptMissiles,
                          @Nullable FfDto friendlyFire) {}

    private record MissilePodDto(@Nullable AsmDto antiShip, @Nullable SamDto antiAir) {}

    private record AirProfileDto(@Nullable Float hp, @Nullable Float speed, @Nullable Integer payloadCount,
                                 @Nullable Float damage, @Nullable Float splashRadius, @Nullable Integer patrolTicks,
                                 @Nullable String visualEquipmentId, @Nullable FfDto friendlyFire,
                                 @Nullable AbyssalTerrainDestructionMode terrainDestruction) {}

    private record AirWingDto(@Nullable Integer maxConcurrentWaves, @Nullable Integer launchCooldownTicks,
                              @Nullable Integer staggerCooldownTicks, @Nullable Integer telegraphTicks,
                              @Nullable List<AircraftRole> sortieCycle, @Nullable Map<AircraftRole, AirProfileDto> profiles) {}

    private record WeaponsDto(@Nullable MainBatteryDto mainBattery, @Nullable SecondaryAaDto secondaryAa,
                              @Nullable TorpedoDto torpedoTube, @Nullable AswDto aswSuite,
                              @Nullable MissilePodDto missilePod, @Nullable AirWingDto airWing) {}

    private record RootDto(@Nullable String id, HullDto hull, @Nullable CombatDto combat,
                           @Nullable IdentityDto identity, @Nullable VisualDto visual,
                           @Nullable DoctrineDto doctrine, @Nullable FfDto friendlyFire, @Nullable WeaponsDto weapons) {}

    private static final Codec<FfDto> FF_CODEC = RecordCodec.builder(FfDto.class).allOptionalNullable().build();
    private static final Codec<HullDto> HULL_CODEC = RecordCodec.builder(HullDto.class).allOptionalNullable().build();
    private static final Codec<CombatDto> COMBAT_CODEC = RecordCodec.builder(CombatDto.class).allOptionalNullable().build();
    private static final Codec<IdentityDto> ID_CODEC = RecordCodec.builder(IdentityDto.class).allOptionalNullable().build();
    private static final Codec<VisualDto> VIS_CODEC = RecordCodec.builder(VisualDto.class).allOptionalNullable().build();
    private static final Codec<DoctrineDto> DOC_CODEC = RecordCodec.builder(DoctrineDto.class).allOptionalNullable().build();
    private static final Codec<AirProfileDto> AIR_PROF_CODEC = RecordCodec.builder(AirProfileDto.class)
            .allOptionalNullable().alias("payloadCount", "bomb_count").codec("friendlyFire", FF_CODEC).build();
    private static final Codec<AirWingDto> AIR_WING_CODEC = RecordCodec.builder(AirWingDto.class)
            .allOptionalNullable()
            .codec("profiles", Codec.unboundedMap(RecordCodec.enumCodec(AircraftRole.class), AIR_PROF_CODEC))
            .build();
    private static final Codec<WeaponsDto> WEAPONS_CODEC = RecordCodec.builder(WeaponsDto.class)
            .allOptionalNullable()
            .codec("mainBattery", RecordCodec.builder(MainBatteryDto.class).allOptionalNullable().codec("friendlyFire", FF_CODEC).build())
            .codec("secondaryAa", RecordCodec.builder(SecondaryAaDto.class).allOptionalNullable().codec("friendlyFire", FF_CODEC).build())
            .codec("torpedoTube", RecordCodec.builder(TorpedoDto.class).allOptionalNullable().codec("friendlyFire", FF_CODEC).build())
            .codec("aswSuite", RecordCodec.builder(AswDto.class).allOptionalNullable().codec("friendlyFire", FF_CODEC).build())
            .codec("missilePod", RecordCodec.builder(MissilePodDto.class).allOptionalNullable()
                    .codec("antiShip", RecordCodec.builder(AsmDto.class).allOptionalNullable().codec("friendlyFire", FF_CODEC).build())
                    .codec("antiAir", RecordCodec.builder(SamDto.class).allOptionalNullable().codec("friendlyFire", FF_CODEC).build())
                    .build())
            .codec("airWing", AIR_WING_CODEC)
            .build();
    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .nullable("id", "combat", "identity", "visual", "doctrine", "friendlyFire", "weapons")
            .codec("hull", HULL_CODEC).codec("combat", COMBAT_CODEC).codec("identity", ID_CODEC)
            .codec("visual", VIS_CODEC).codec("doctrine", DOC_CODEC).codec("friendlyFire", FF_CODEC)
            .codec("weapons", WEAPONS_CODEC)
            .build();

    public AbyssalShipDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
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
        Map<ResourceLocation, AbyssalShipSpec> out = new LinkedHashMap<>();
        CodecDataLoader.forEachObject("abyssal_ships", objects, true, (id, obj) -> {
            AbyssalShipSpec spec = parseSpec(id, obj);
            if (spec != null) out.put(id, spec);
        });
        return Map.copyOf(out);
    }

    public static @Nullable AbyssalShipSpec parseSpec(ResourceLocation id, JsonObject obj) {
        try {
            RootDto r = CodecDataLoader.decode(ROOT_CODEC, obj);
            AbyssalShipSpec builtin = AbyssalShipSpecCatalog.BUILTINS.get(id);
            String specKey = r.id != null ? r.id : id.getPath();
            HullDto h = r.hull;
            CombatDto c = r.combat != null ? r.combat : CombatDto.EMPTY;
            double armor = val(h.armor, 0.0), toughness = val(h.armorToughness, 0.0);
            double kb = val(h.knockbackResistance, builtin != null ? builtin.knockbackResistance() : 0.5);
            double speed = val(h.cruiseSpeed, 0.10), sight = val(h.sightRange, 0.0);
            double minEng = val(c.minEngageRange, 0.0), maxEng = val(c.maxEngageRange, 0.0);
            int interval = val(c.fireIntervalTicks, 0), tele = val(c.telegraphTicks, 0);
            int volley = val(c.volleySize, 0), stagger = val(c.volleyStaggerTicks, 0);
            float dmg = val(c.shellDamage, 0.0F), spd = val(c.shellSpeed, 0.0F);
            float grav = val(c.shellGravity, 0.0F), splash = val(c.shellSplashRadius, 0.0F);

            AbyssalHullClass defHull = builtin != null ? builtin.hullClass() : AbyssalHullClass.fromLegacySpecId(specKey);
            int defXp = builtin != null ? builtin.identity().xpReward() : 20;
            AbyssalShipIdentity identity = buildIdentity(r.identity, defHull, specKey, defXp);
            AbyssalShipVisual visual = buildVisual(r.visual);
            AbyssalShipDoctrine doc = buildDoctrine(r.doctrine, identity.hullClass(), minEng, maxEng);
            AbyssalFriendlyFireSpec ff = r.friendlyFire != null ? r.friendlyFire.toSpec() : AbyssalFriendlyFireSpec.INHERIT;
            AbyssalWeaponLoadout weapons = buildWeapons(r.weapons, identity.hullClass(), sight,
                    doc.minEngageRange(), doc.maxEngageRange(), interval, tele, volley, stagger, dmg, spd, grav, splash);

            double bossImpact = val(h.bossImpactPoints, 0.0);
            return new AbyssalShipSpec(specKey, h.maxHealth, armor, toughness, kb, speed, sight,
                    doc.minEngageRange(), doc.maxEngageRange(), interval, tele, volley, stagger,
                    dmg, spd, grav, splash, identity, visual, doc, ff, weapons, bossImpact);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "abyssal_ship", id, "error", ex.getMessage());
            return null;
        }
    }

    private static AbyssalShipIdentity buildIdentity(@Nullable IdentityDto d, AbyssalHullClass defHull, String specKey, int defXp) {
        if (d == null) return AbyssalShipIdentity.defaultFor(defHull, specKey, defXp);
        AbyssalHullClass hull = d.hullClass != null ? d.hullClass : defHull;
        List<String> tags = new ArrayList<>();
        if (d.tags != null) {
            for (String s : d.tags) {
                String t = s.trim();
                if (!t.isEmpty() && !tags.contains(t)) tags.add(t);
            }
        }
        return new AbyssalShipIdentity(hull, d.modelCode != null ? d.modelCode : specKey,
                d.tier != null ? d.tier : AbyssalTier.TIER_1, d.displayNameKey != null ? d.displayNameKey : "",
                val(d.xpReward, defXp), d.killRewardTier != null ? d.killRewardTier : AbyssalKillRewardTier.defaultForHull(hull),
                optRl("loot_table", d.lootTable), List.copyOf(tags));
    }

    private static AbyssalShipVisual buildVisual(@Nullable VisualDto v) {
        if (v == null) return AbyssalShipVisual.INHERIT;
        int tint = v.chargingTint != null
                ? AbyssalShipVisual.parseHexTint(v.chargingTint, AbyssalShipVisual.DEFAULT_CHARGING_TINT)
                : AbyssalShipVisual.DEFAULT_CHARGING_TINT;
        return new AbyssalShipVisual(optRl("geo_model", v.geoModel), optRl("texture", v.texture),
                optRl("animation", v.animation), val(v.renderScale, 1.0F), val(v.shadowRadius, -1.0F), tint);
    }

    private static AbyssalShipDoctrine buildDoctrine(@Nullable DoctrineDto d, AbyssalHullClass hull, double defMin, double defMax) {
        if (d == null) return AbyssalShipDoctrine.defaultFor(hull, defMin, defMax);
        AbyssalDoctrineArchetype arch = d.archetype != null ? d.archetype : AbyssalDoctrineArchetype.defaultForHull(hull);
        double minE = val(d.minEngageRange, defMin);
        double maxE = val(d.maxEngageRange, Math.max(minE, defMax));
        double cDepth = val(d.submergedCruiseDepth, AbyssalShipDoctrine.DEFAULT_SUBMERGED_CRUISE_DEPTH);
        double eDepth = val(d.submergedEvadeDepth, Math.max(cDepth, AbyssalShipDoctrine.DEFAULT_SUBMERGED_EVADE_DEPTH));
        return new AbyssalShipDoctrine(arch, minE, maxE,
                d.preferredRole != null ? d.preferredRole : AbyssalShipDoctrine.defaultRoleForArchetype(arch),
                cDepth, eDepth, val(d.submergedEvadeTicks, AbyssalShipDoctrine.DEFAULT_SUBMERGED_EVADE_TICKS));
    }

    private static AbyssalWeaponLoadout buildWeapons(
            @Nullable WeaponsDto w, AbyssalHullClass hull, double sight, double minEng, double maxEng,
            int defInt, int defTele, int defVolley, int defStagger, float defDmg, float defSpd, float defGrav, float defSplash) {
        if (w == null) {
            return AbyssalWeaponLoadout.deriveLegacyDefault(hull, sight, minEng, maxEng,
                    defInt, defTele, defVolley, defStagger, defDmg, defSpd, defGrav, defSplash);
        }
        AbyssalWeaponLoadout.MainBatterySpec main = null;
        if (w.mainBattery != null) {
            var m = w.mainBattery;
            float defDisp = hull == AbyssalHullClass.HEAVY_CRUISER || hull == AbyssalHullClass.BATTLESHIP ? 1.6F : 2.0F;
            float defScale = hull == AbyssalHullClass.BATTLESHIP ? 1.30F : hull == AbyssalHullClass.DESTROYER ? 0.90F : 1.15F;
            main = new AbyssalWeaponLoadout.MainBatterySpec(
                    m.ammoPolicy != null ? m.ammoPolicy : AbyssalAmmoPolicy.HE_ONLY,
                    val(m.apArmorIgnore, 0.0F), val(m.adaptiveArmorThreshold, 12.0F),
                    val(m.fireIntervalTicks, Math.max(10, defInt)), val(m.telegraphTicks, defTele),
                    val(m.volleySize, Math.max(1, defVolley)), val(m.volleyStaggerTicks, defStagger),
                    val(m.damage, defDmg), val(m.splashRadius, Math.max(0.5F, defSplash)),
                    val(m.shellSpeed, defSpd > 0.0F ? defSpd : 1.55F), val(m.shellGravity, defGrav > 0.0F ? defGrav : 0.030F),
                    val(m.dispersionDeg, defDisp), val(m.leadFactor, 0.45), val(m.visualScale, defScale),
                    val(m.minRange, 0.0), val(m.maxRange, Math.max(16.0, sight)), ff(m.friendlyFire), td(m.terrainDestruction));
        }
        AbyssalWeaponLoadout.SecondaryAaSpec sec = null;
        if (w.secondaryAa != null) {
            var s = w.secondaryAa;
            double cr = val(s.surfaceCloseRange, 0.0);
            AbyssalAaMode aa = s.aaMode != null ? s.aaMode : AbyssalAaMode.NONE;
            sec = new AbyssalWeaponLoadout.SecondaryAaSpec(
                    cr, val(s.surfaceCooldownTicks, cr > 0.0 ? 36 : 0), val(s.surfaceDamage, cr > 0.0 ? 6.0F : 0.0F),
                    val(s.surfaceShellSpeed, 1.50F), val(s.surfaceSplashRadius, 1.5F), aa,
                    val(s.aaRange, aa == AbyssalAaMode.NONE ? 0.0 : Math.min(48.0, Math.max(28.0, sight))),
                    val(s.aaCooldownTicks, aa == AbyssalAaMode.NONE ? 0 : 24), val(s.aaDamage, aa == AbyssalAaMode.NONE ? 0.0F : 7.0F),
                    val(s.aaProximityRadius, 3.0F), val(s.interceptMissiles, false), ff(s.friendlyFire), td(s.terrainDestruction));
        }
        AbyssalWeaponLoadout.TorpedoTubeSpec torp = null;
        if (w.torpedoTube != null) {
            var t = w.torpedoTube;
            int salvo = val(t.salvoCount, 1);
            torp = new AbyssalWeaponLoadout.TorpedoTubeSpec(
                    salvo, val(t.spreadAngleDeg, salvo > 1 ? 6.0F : 0.0F), val(t.guided, false),
                    val(t.cooldownTicks, 160), val(t.telegraphTicks, 0), val(t.minRange, 6.0),
                    val(t.maxRange, Math.max(28.0, maxEng + 4.0)), val(t.damage, 14.0F), val(t.waterSpeed, 0.76F),
                    val(t.maxWaterTicks, 95), val(t.floodingDurationMult, 1.0), val(t.requireWaterTarget, true),
                    ff(t.friendlyFire), td(t.terrainDestruction));
        }
        AbyssalWeaponLoadout.AswSuiteSpec asw = null;
        if (w.aswSuite != null) {
            var a = w.aswSuite;
            int cd = val(a.depthChargeCooldownTicks, 0);
            asw = new AbyssalWeaponLoadout.AswSuiteSpec(
                    val(a.hasSonar, true), val(a.sonarRange, sight), cd,
                    val(a.depthChargeRange, cd > 0 ? 18.0 : 0.0), val(a.landDamage, cd > 0 ? 6.0F : 0.0F),
                    val(a.underwaterDamage, cd > 0 ? 16.0F : 0.0F), val(a.landRadius, 2.0F),
                    val(a.underwaterRadius, 4.0F), ff(a.friendlyFire), td(a.terrainDestruction));
        }
        AbyssalWeaponLoadout.MissilePodSpec mp = null;
        if (w.missilePod != null && (w.missilePod.antiShip != null || w.missilePod.antiAir != null)) {
            var a = w.missilePod.antiShip;
            var s = w.missilePod.antiAir;
            mp = new AbyssalWeaponLoadout.MissilePodSpec(
                    a == null ? null : new AbyssalWeaponLoadout.AntiShipMissileSpec(
                            val(a.cooldownTicks, 260), val(a.telegraphTicks, 20), val(a.salvoCount, 1),
                            val(a.maxActive, 1), val(a.minRange, 20.0), val(a.maxRange, 76.0),
                            val(a.damage, 24.0F), val(a.armorIgnore, 0.35F), ff(a.friendlyFire),
                            td(a.terrainDestruction), val(a.submarineLaunch, false)),
                    s == null ? null : new AbyssalWeaponLoadout.AntiAirMissileSpec(
                            val(s.cooldownTicks, 90), val(s.range, 60.0), val(s.damage, 16.0F),
                            val(s.interceptAircraft, true), val(s.interceptMissiles, true), ff(s.friendlyFire)));
        }
        AbyssalWeaponLoadout.AirWingSpec air = null;
        if (w.airWing != null) {
            var aw = w.airWing;
            int maxWaves = val(aw.maxConcurrentWaves, Math.clamp(defVolley > 0 ? defVolley : 1, 1, 4));
            List<AircraftRole> cycle = aw.sortieCycle != null && !aw.sortieCycle.isEmpty()
                    ? aw.sortieCycle : List.of(AircraftRole.BOMBER, AircraftRole.FIGHTER);
            EnumMap<AircraftRole, AbyssalAirWingProfile> profiles = new EnumMap<>(AircraftRole.class);
            if (aw.profiles != null) {
                for (var e : aw.profiles.entrySet()) {
                    AircraftRole role = e.getKey();
                    AirProfileDto p = e.getValue();
                    AbyssalAirWingProfile base = AbyssalAirWingProfile.defaultFor(role);
                    profiles.put(role, new AbyssalAirWingProfile(role, val(p.hp, base.battleHp()),
                            val(p.speed, base.speed()), val(p.payloadCount, base.payloadCount()),
                            val(p.damage, base.damage()), val(p.splashRadius, base.splashRadius()),
                            val(p.patrolTicks, base.patrolTicks()), optRl("visual_equipment_id", p.visualEquipmentId),
                            ff(p.friendlyFire), p.terrainDestruction != null ? p.terrainDestruction : base.terrainDestruction()));
                }
            }
            air = new AbyssalWeaponLoadout.AirWingSpec(maxWaves, val(aw.launchCooldownTicks, Math.max(40, defInt)),
                    val(aw.staggerCooldownTicks, maxWaves > 1 ? 45 : 0), val(aw.telegraphTicks, defTele), cycle, profiles);
        }
        return new AbyssalWeaponLoadout(main, sec, torp, asw, mp, air);
    }

    private static AbyssalFriendlyFireSpec ff(@Nullable FfDto d) {
        return d != null ? d.toSpec() : AbyssalFriendlyFireSpec.INHERIT;
    }

    private static AbyssalTerrainDestructionMode td(@Nullable AbyssalTerrainDestructionMode m) {
        return m != null ? m : AbyssalTerrainDestructionMode.INHERIT;
    }

    private static @Nullable ResourceLocation optRl(String key, @Nullable String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        ResourceLocation parsed = ResourceLocation.tryParse(trimmed);
        if (parsed == null) throw new IllegalArgumentException("Invalid ResourceLocation for " + key + ": " + raw);
        return parsed;
    }

    private static int val(@Nullable Integer v, int def) { return v != null ? v : def; }
    private static float val(@Nullable Float v, float def) { return v != null ? v : def; }
    private static double val(@Nullable Double v, double def) { return v != null ? v : def; }
    private static boolean val(@Nullable Boolean v, boolean def) { return v != null ? v : def; }
}
