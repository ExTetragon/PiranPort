package com.lex0v0.piranport.domain.abyssal;

import com.lex0v0.piranport.domain.combat.AircraftRole;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

// 深海舰船 6 槽模块化武器负载定义（主炮 / 防空副炮 / 鱼雷管 / 声呐反潜 / 舰载导弹 / 舰载机联队），纯领域零 MC 实体依赖。
public record AbyssalWeaponLoadout(
        @Nullable MainBatterySpec mainBattery,
        @Nullable SecondaryAaSpec secondaryAa,
        @Nullable TorpedoTubeSpec torpedoTube,
        @Nullable AswSuiteSpec aswSuite,
        @Nullable MissilePodSpec missilePod,
        @Nullable AirWingSpec airWing) {

    public static final AbyssalWeaponLoadout EMPTY = new AbyssalWeaponLoadout(null, null, null, null, null, null);

    public boolean hasSonar() {
        return aswSuite != null && aswSuite.hasSonar();
    }

    public double effectiveSonarRange(double fallbackSightRange) {
        if (aswSuite == null || !aswSuite.hasSonar()) return 0.0;
        return aswSuite.sonarRange() > 0.0 ? aswSuite.sonarRange() : fallbackSightRange;
    }

    public record MainBatterySpec(
            AbyssalAmmoPolicy ammoPolicy,
            float apArmorIgnore,
            float adaptiveArmorThreshold,
            int fireIntervalTicks,
            int telegraphTicks,
            int volleySize,
            int volleyStaggerTicks,
            float damage,
            float splashRadius,
            float shellSpeed,
            float shellGravity,
            float dispersionDeg,
            double leadFactor,
            float visualScale,
            double minRange,
            double maxRange,
            AbyssalFriendlyFireSpec friendlyFire,
            AbyssalTerrainDestructionMode terrainDestruction) {

        public MainBatterySpec {
            ammoPolicy = ammoPolicy == null ? AbyssalAmmoPolicy.HE_ONLY : ammoPolicy;
            if (!Float.isFinite(apArmorIgnore) || apArmorIgnore < 0.0F || apArmorIgnore > 0.85F
                    || !Float.isFinite(adaptiveArmorThreshold) || adaptiveArmorThreshold < 0.0F
                    || fireIntervalTicks < 1 || telegraphTicks < 0 || volleySize < 1 || volleyStaggerTicks < 0
                    || !Float.isFinite(damage) || damage < 0.0F
                    || !Float.isFinite(splashRadius) || splashRadius < 0.0F
                    || !Float.isFinite(shellSpeed) || shellSpeed <= 0.0F
                    || !Float.isFinite(shellGravity) || shellGravity < 0.0F
                    || !Float.isFinite(dispersionDeg) || dispersionDeg < 0.0F
                    || !Double.isFinite(leadFactor) || leadFactor < 0.0 || leadFactor > 1.2
                    || !Float.isFinite(visualScale) || visualScale < 0.4F || visualScale > 2.0F
                    || !Double.isFinite(minRange) || minRange < 0.0
                    || !Double.isFinite(maxRange) || maxRange < minRange) {
                throw new IllegalArgumentException("Invalid MainBatterySpec parameters");
            }
            friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
            terrainDestruction = terrainDestruction == null ? AbyssalTerrainDestructionMode.INHERIT : terrainDestruction;
        }
    }

    public record SecondaryAaSpec(
            double surfaceCloseRange,
            int surfaceCooldownTicks,
            float surfaceDamage,
            float surfaceShellSpeed,
            float surfaceSplashRadius,
            AbyssalAaMode aaMode,
            double aaRange,
            int aaCooldownTicks,
            float aaDamage,
            float aaProximityRadius,
            boolean interceptMissiles,
            AbyssalFriendlyFireSpec friendlyFire,
            AbyssalTerrainDestructionMode terrainDestruction) {

        public SecondaryAaSpec {
            aaMode = aaMode == null ? AbyssalAaMode.NONE : aaMode;
            if (!Double.isFinite(surfaceCloseRange) || surfaceCloseRange < 0.0
                    || surfaceCooldownTicks < 0
                    || !Float.isFinite(surfaceDamage) || surfaceDamage < 0.0F
                    || !Float.isFinite(surfaceShellSpeed) || surfaceShellSpeed < 0.0F
                    || !Float.isFinite(surfaceSplashRadius) || surfaceSplashRadius < 0.0F
                    || !Double.isFinite(aaRange) || aaRange < 0.0
                    || aaCooldownTicks < 0
                    || !Float.isFinite(aaDamage) || aaDamage < 0.0F
                    || !Float.isFinite(aaProximityRadius) || aaProximityRadius < 0.0F) {
                throw new IllegalArgumentException("Invalid SecondaryAaSpec parameters");
            }
            friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
            terrainDestruction = terrainDestruction == null ? AbyssalTerrainDestructionMode.INHERIT : terrainDestruction;
        }

        public boolean hasSurfaceDefense() {
            return surfaceCloseRange > 0.5 && surfaceDamage > 0.0F && surfaceCooldownTicks > 0;
        }

        public boolean hasAntiAir() {
            return aaMode != AbyssalAaMode.NONE && aaRange > 1.0 && aaDamage > 0.0F && aaCooldownTicks > 0;
        }
    }

    public record TorpedoTubeSpec(
            int salvoCount,
            float spreadAngleDeg,
            boolean guided,
            int cooldownTicks,
            int telegraphTicks,
            double minRange,
            double maxRange,
            float damage,
            float waterSpeed,
            int maxWaterTicks,
            double floodingDurationMult,
            boolean requireWaterTarget,
            AbyssalFriendlyFireSpec friendlyFire,
            AbyssalTerrainDestructionMode terrainDestruction) {

        public TorpedoTubeSpec {
            if (salvoCount < 1 || salvoCount > 8
                    || !Float.isFinite(spreadAngleDeg) || spreadAngleDeg < 0.0F || spreadAngleDeg > 45.0F
                    || cooldownTicks < 10 || telegraphTicks < 0
                    || !Double.isFinite(minRange) || minRange < 0.0
                    || !Double.isFinite(maxRange) || maxRange < minRange
                    || !Float.isFinite(damage) || damage <= 0.0F
                    || !Float.isFinite(waterSpeed) || waterSpeed < 0.45F || waterSpeed > 1.15F
                    || maxWaterTicks < 20 || maxWaterTicks > 240
                    || !Double.isFinite(floodingDurationMult) || floodingDurationMult <= 0.0 || floodingDurationMult > 3.0) {
                throw new IllegalArgumentException("Invalid TorpedoTubeSpec parameters");
            }
            friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
            terrainDestruction = terrainDestruction == null ? AbyssalTerrainDestructionMode.INHERIT : terrainDestruction;
        }
    }

    public record AswSuiteSpec(
            boolean hasSonar,
            double sonarRange,
            int depthChargeCooldownTicks,
            double depthChargeRange,
            float landDamage,
            float underwaterDamage,
            float landRadius,
            float underwaterRadius,
            AbyssalFriendlyFireSpec friendlyFire,
            AbyssalTerrainDestructionMode terrainDestruction) {

        public AswSuiteSpec {
            if (!Double.isFinite(sonarRange) || sonarRange < 0.0
                    || depthChargeCooldownTicks < 0
                    || !Double.isFinite(depthChargeRange) || depthChargeRange < 0.0
                    || !Float.isFinite(landDamage) || landDamage < 0.0F
                    || !Float.isFinite(underwaterDamage) || underwaterDamage < 0.0F
                    || !Float.isFinite(landRadius) || landRadius < 0.0F
                    || !Float.isFinite(underwaterRadius) || underwaterRadius < 0.0F) {
                throw new IllegalArgumentException("Invalid AswSuiteSpec parameters");
            }
            friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
            terrainDestruction = terrainDestruction == null ? AbyssalTerrainDestructionMode.INHERIT : terrainDestruction;
        }

        public boolean hasDepthCharge() {
            return depthChargeCooldownTicks > 0 && depthChargeRange > 1.0 && underwaterDamage > 0.0F;
        }
    }

    public record AntiShipMissileSpec(
            int cooldownTicks,
            int telegraphTicks,
            int salvoCount,
            int maxActive,
            double minRange,
            double maxRange,
            float damage,
            float armorIgnore,
            AbyssalFriendlyFireSpec friendlyFire,
            AbyssalTerrainDestructionMode terrainDestruction,
            boolean submarineLaunch) {

        public AntiShipMissileSpec(
                int cooldownTicks, int telegraphTicks, int salvoCount, int maxActive,
                double minRange, double maxRange, float damage, float armorIgnore,
                AbyssalFriendlyFireSpec friendlyFire, AbyssalTerrainDestructionMode terrainDestruction) {
            this(cooldownTicks, telegraphTicks, salvoCount, maxActive, minRange, maxRange,
                    damage, armorIgnore, friendlyFire, terrainDestruction, false);
        }

        public AntiShipMissileSpec {
            if (cooldownTicks < 40 || telegraphTicks < 0
                    || salvoCount < 1 || salvoCount > 3
                    || maxActive < 1 || maxActive > 4
                    || !Double.isFinite(minRange) || minRange < 0.0
                    || !Double.isFinite(maxRange) || maxRange < minRange
                    || !Float.isFinite(damage) || damage <= 0.0F
                    || !Float.isFinite(armorIgnore) || armorIgnore < 0.0F || armorIgnore > 0.85F) {
                throw new IllegalArgumentException("Invalid AntiShipMissileSpec parameters");
            }
            friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
            terrainDestruction = terrainDestruction == null ? AbyssalTerrainDestructionMode.INHERIT : terrainDestruction;
        }
    }

    public record AntiAirMissileSpec(
            int cooldownTicks,
            double range,
            float damage,
            boolean interceptAircraft,
            boolean interceptMissiles,
            AbyssalFriendlyFireSpec friendlyFire) {

        public AntiAirMissileSpec {
            if (cooldownTicks < 20
                    || !Double.isFinite(range) || range < 4.0
                    || !Float.isFinite(damage) || damage <= 0.0F) {
                throw new IllegalArgumentException("Invalid AntiAirMissileSpec parameters");
            }
            friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.NEVER : friendlyFire;
        }
    }

    public record MissilePodSpec(
            @Nullable AntiShipMissileSpec antiShip,
            @Nullable AntiAirMissileSpec antiAir) {
        public boolean isEmpty() {
            return antiShip == null && antiAir == null;
        }
    }

    public record AirWingSpec(
            int maxConcurrentWaves,
            int launchCooldownTicks,
            int staggerCooldownTicks,
            int telegraphTicks,
            List<AircraftRole> sortieCycle,
            Map<AircraftRole, AbyssalAirWingProfile> profiles) {

        public AirWingSpec {
            if (maxConcurrentWaves < 1 || maxConcurrentWaves > 4
                    || launchCooldownTicks < 20
                    || staggerCooldownTicks < 0
                    || telegraphTicks < 0) {
                throw new IllegalArgumentException("Invalid AirWingSpec parameters");
            }
            sortieCycle = (sortieCycle == null || sortieCycle.isEmpty())
                    ? List.of(AircraftRole.BOMBER, AircraftRole.FIGHTER)
                    : List.copyOf(sortieCycle);
            if (profiles == null || profiles.isEmpty()) {
                profiles = Map.of();
            } else {
                EnumMap<AircraftRole, AbyssalAirWingProfile> copy = new EnumMap<>(AircraftRole.class);
                copy.putAll(profiles);
                profiles = Map.copyOf(copy);
            }
        }

        public AbyssalAirWingProfile profileFor(AircraftRole role) {
            AircraftRole key = role == null ? AircraftRole.BOMBER : role;
            AbyssalAirWingProfile custom = profiles.get(key);
            return custom != null ? custom : AbyssalAirWingProfile.defaultFor(key);
        }
    }

    // 为缺省 weapons 子块的旧版/内置规格自动推导完全等价的默认武器负载，保持零回归。
    public static AbyssalWeaponLoadout deriveLegacyDefault(
            AbyssalHullClass hull, double sightRange, double minEngage, double maxEngage,
            int fireInterval, int telegraph, int volleySize, int volleyStagger,
            float shellDamage, float shellSpeed, float shellGravity, float shellSplashRadius) {
        if (hull == null || hull == AbyssalHullClass.TARGET_DUMMY) {
            return EMPTY;
        }
        return switch (hull) {
            case SUBMARINE -> new AbyssalWeaponLoadout(
                    null, null,
                    new TorpedoTubeSpec(
                            1, 0.0F, true,
                            Math.max(40, fireInterval), telegraph,
                            0.0, Math.max(24.0, maxEngage + 4.0),
                            Math.max(1.0F, shellDamage),
                            Math.clamp(shellSpeed > 0.0F ? shellSpeed : 0.78F, 0.45F, 1.15F),
                            95, 1.0, true,
                            AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT),
                    new AswSuiteSpec(true, sightRange, 0, 0.0, 0.0F, 0.0F, 0.0F, 0.0F,
                            AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.NEVER),
                    null, null);
            case LIGHT_CARRIER, CARRIER -> {
                int cap = hull == AbyssalHullClass.CARRIER ? 2 : 1;
                int waves = Math.clamp(volleySize > 0 ? volleySize : cap, 1, cap);
                double closeRange = hull == AbyssalHullClass.CARRIER ? 18.0 : 16.0;
                int closeCd = hull == AbyssalHullClass.CARRIER ? 36 : 40;
                SecondaryAaSpec sec = shellSpeed > 0.0F && shellDamage > 0.0F
                        ? new SecondaryAaSpec(
                                closeRange, closeCd, shellDamage, shellSpeed, Math.max(0.5F, shellSplashRadius),
                                AbyssalAaMode.NONE, 0.0, 0, 0.0F, 0.0F, false,
                                AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT)
                        : null;
                AirWingSpec air = new AirWingSpec(
                        waves, Math.max(40, fireInterval), cap > 1 ? 45 : 0, telegraph,
                        List.of(AircraftRole.BOMBER, AircraftRole.FIGHTER), Map.of());
                yield new AbyssalWeaponLoadout(null, sec, null, null, null, air);
            }
            case FORTRESS_TURRET -> {
                MainBatterySpec main = (volleySize > 0 && shellSpeed > 0.0F)
                        ? new MainBatterySpec(
                                AbyssalAmmoPolicy.HE_ONLY, 0.0F, 12.0F,
                                Math.max(20, fireInterval), telegraph, volleySize, volleyStagger,
                                shellDamage, Math.max(0.5F, shellSplashRadius), shellSpeed, shellGravity,
                                1.6F, 0.45, 1.15F, 0.0, Math.max(24.0, sightRange),
                                AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT)
                        : null;
                SecondaryAaSpec flak = new SecondaryAaSpec(
                        0.0, 0, 0.0F, 0.0F, 0.0F,
                        AbyssalAaMode.FLAK_BURST, Math.max(24.0, sightRange), 24, 9.0F, 3.0F, false,
                        AbyssalFriendlyFireSpec.NEVER, AbyssalTerrainDestructionMode.NEVER);
                yield new AbyssalWeaponLoadout(main, flak, null, null, null, null);
            }
            case DESTROYER -> {
                MainBatterySpec main = buildLegacyMain(hull, sightRange, fireInterval, telegraph, volleySize,
                        volleyStagger, shellDamage, shellSpeed, shellGravity, shellSplashRadius, 0.0F, AbyssalAmmoPolicy.HE_ONLY);
                TorpedoTubeSpec torp = new TorpedoTubeSpec(
                        1, 0.0F, false, 180, 0, 6.0, 28.0,
                        12.0F, 0.72F, 95, 1.0, true,
                        AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT);
                yield new AbyssalWeaponLoadout(main, null, torp, null, null, null);
            }
            case SUPPLY_SHIP -> {
                MainBatterySpec main = buildLegacyMain(hull, 24.0, fireInterval, telegraph, volleySize,
                        volleyStagger, shellDamage, shellSpeed, shellGravity, shellSplashRadius, 0.0F, AbyssalAmmoPolicy.HE_ONLY);
                yield new AbyssalWeaponLoadout(main, null, null, null, null, null);
            }
            case LIGHT_CRUISER, HEAVY_CRUISER, BATTLECRUISER, BATTLESHIP, DECISIVE_BOSS -> {
                MainBatterySpec main = buildLegacyMain(hull, sightRange, fireInterval, telegraph, volleySize,
                        volleyStagger, shellDamage, shellSpeed, shellGravity, shellSplashRadius, 0.0F, AbyssalAmmoPolicy.HE_ONLY);
                yield new AbyssalWeaponLoadout(main, null, null, null, null, null);
            }
            case TARGET_DUMMY -> EMPTY;
        };
    }

    private static @Nullable MainBatterySpec buildLegacyMain(
            AbyssalHullClass hull, double maxRange, int fireInterval, int telegraph, int volleySize, int volleyStagger,
            float shellDamage, float shellSpeed, float shellGravity, float shellSplashRadius,
            float apIgnore, AbyssalAmmoPolicy policy) {
        if (volleySize <= 0 || shellSpeed <= 0.0F) return null;
        float disp = hull == AbyssalHullClass.HEAVY_CRUISER || hull == AbyssalHullClass.BATTLESHIP ? 1.6F : 2.0F;
        double lead = hull == AbyssalHullClass.HEAVY_CRUISER || hull == AbyssalHullClass.BATTLECRUISER ? 0.45 : 0.42;
        float scale = hull == AbyssalHullClass.BATTLESHIP ? 1.30F : hull == AbyssalHullClass.DESTROYER ? 0.90F : 1.15F;
        return new MainBatterySpec(
                policy, apIgnore, 12.0F,
                Math.max(10, fireInterval), telegraph, volleySize, volleyStagger,
                shellDamage, Math.max(0.5F, shellSplashRadius), shellSpeed, shellGravity,
                disp, lead, scale, 0.0, Math.max(16.0, maxRange),
                AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT);
    }
}
