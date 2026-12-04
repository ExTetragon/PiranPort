package com.lex0v0.piranport.domain.rigging;

import com.lex0v0.piranport.domain.equipment.ArmorClass;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.equipment.MissileRole;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import com.lex0v0.piranport.domain.equipment.TorpedoUse;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域舰种适配与体型超重评估器：单入口产出槽位级不适配映射与船体级超重档位，绝不依赖具体物品栈或客户端类。
public final class RiggingFitEvaluator {
    public static final double UNFIT_RELOAD_MULTIPLIER = 1.35;
    public static final float UNFIT_DISPERSION_MULTIPLIER = 1.50F;

    public enum OverweightLevel {
        NONE(0, 1.0, 1.0, 1.0),
        LIGHT(1, 0.85, 1.20, 1.0),
        HEAVY(2, 0.70, 1.40, 1.15);

        private final int tier;
        private final double speedMultiplier;
        private final double fuelMultiplier;
        private final double reloadMultiplier;

        OverweightLevel(int tier, double speedMultiplier, double fuelMultiplier, double reloadMultiplier) {
            this.tier = tier;
            this.speedMultiplier = speedMultiplier;
            this.fuelMultiplier = fuelMultiplier;
            this.reloadMultiplier = reloadMultiplier;
        }

        public int tier() { return tier; }
        public double speedMultiplier() { return speedMultiplier; }
        public double fuelMultiplier() { return fuelMultiplier; }
        public double reloadMultiplier() { return reloadMultiplier; }
        public boolean isOverweight() { return this != NONE; }

        public static OverweightLevel fromOrdinal(int ordinal) {
            OverweightLevel[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : NONE;
        }
    }

    public enum SlotUnfitReason {
        MAIN_GUN_CALIBER,
        MAIN_GUN_FORBIDDEN,
        MAIN_GUN_LIMIT_EXCEEDED,
        AIRCRAFT_FORBIDDEN,
        COMBAT_AIRCRAFT_FORBIDDEN,
        TORPEDO_SUBMARINE_ONLY,
        TORPEDO_LIMIT_EXCEEDED,
        DEPTH_CHARGE_FORBIDDEN,
        DEPTH_CHARGE_LIMIT_EXCEEDED,
        MISSILE_FORBIDDEN,
        MISSILE_LIMIT_EXCEEDED
    }

    public enum ModelException {
        NONE,
        ALLOW,
        FORBID
    }

    @FunctionalInterface
    public interface ModelExceptionPolicy {
        ModelException check(ShipType shipType, ResourceLocation equipmentId);

        default ModelException check(ShipDefinition ship, EquipmentDefinition equipment) {
            return ship == null || equipment == null ? ModelException.NONE : check(ship.type(), equipment.id());
        }
    }

    public static final ModelExceptionPolicy DEFAULT_EXCEPTIONS = (shipType, equipmentId) -> ModelException.NONE;

    public record SlotEntry(int slot, EquipmentDefinition definition) {
        public SlotEntry {
            Objects.requireNonNull(definition);
        }
    }

    public record FitReport(Map<Integer, SlotUnfitReason> unfitWeapons, OverweightLevel overweightLevel) {
        public static final FitReport CLEAN = new FitReport(Map.of(), OverweightLevel.NONE);

        public FitReport {
            unfitWeapons = unfitWeapons == null || unfitWeapons.isEmpty()
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(unfitWeapons));
            overweightLevel = overweightLevel == null ? OverweightLevel.NONE : overweightLevel;
        }

        public boolean isWeaponUnfit(int slot) {
            return unfitWeapons.containsKey(slot);
        }

        public @Nullable SlotUnfitReason weaponUnfitReason(int slot) {
            return unfitWeapons.get(slot);
        }

        public byte unfitWeaponMask() {
            int mask = 0;
            for (int slot : unfitWeapons.keySet()) {
                if (slot >= 0 && slot < 6) mask |= (1 << slot);
            }
            return (byte) mask;
        }

        public double weaponReloadMultiplier(int slot) {
            return weaponReloadMultiplier(slot, true);
        }

        public FitReport withOverweight(OverweightLevel nextOverweight) {
            return new FitReport(unfitWeapons, nextOverweight);
        }

        // 重度超重 +15% 装填惩罚仅作用于主炮，深弹等其他武器不受重度超重装填倍率影响。
        public double weaponReloadMultiplier(int slot, boolean isMainGun) {
            return weaponReloadMultiplier(slot, isMainGun, false);
        }

        public double weaponReloadMultiplier(int slot, boolean isMainGun, boolean lightEquipmentActive) {
            double mult = isMainGun ? overweightLevel.reloadMultiplier() : 1.0;
            if (isWeaponUnfit(slot)) {
                mult *= CoreTacticMath.unfitReloadMultiplier(lightEquipmentActive);
            }
            return mult;
        }

        public float weaponDispersionMultiplier(int slot) {
            return weaponDispersionMultiplier(slot, false);
        }

        public float weaponDispersionMultiplier(int slot, boolean lightEquipmentActive) {
            return isWeaponUnfit(slot) ? CoreTacticMath.unfitDispersionMultiplier(lightEquipmentActive) : 1.0F;
        }
    }

    private RiggingFitEvaluator() {}

    public static FitReport evaluate(ShipDefinition ship, List<SlotEntry> weapons, List<SlotEntry> equipment) {
        return evaluate(ship, weapons, equipment, RiggingFitExceptions.activePolicy());
    }

    // 判定优先级：单型号特许例外表 -> 舰种适配表（主炮向下兼容） -> 船体体型越级超重（方案 A）。
    public static FitReport evaluate(ShipDefinition ship, List<SlotEntry> weapons, List<SlotEntry> equipment,
                                     ModelExceptionPolicy exceptions) {
        if (ship == null) return FitReport.CLEAN;
        ModelExceptionPolicy policy = exceptions == null ? DEFAULT_EXCEPTIONS : exceptions;
        ShipType type = ship.type();
        ShipSize size = ship.size();
        Map<Integer, SlotUnfitReason> unfit = new LinkedHashMap<>();

        int validMainGunCount = 0;
        int validTorpedoCount = 0;
        int validDepthChargeCount = 0;
        int validAntiShipMissileCount = 0;
        int validAntiAirMissileCount = 0;
        int maxOverstep = 0;

        if (weapons != null) {
            List<SlotEntry> orderedWeapons = new ArrayList<>();
            for (SlotEntry entry : weapons) {
                if (entry != null) orderedWeapons.add(entry);
            }
            orderedWeapons.sort(Comparator.comparingInt(SlotEntry::slot));
            for (SlotEntry entry : orderedWeapons) {
                EquipmentDefinition def = entry.definition();
                ModelException override = policy.check(ship, def);
                if (override == ModelException.FORBID) {
                    unfit.put(entry.slot(), defaultForbidReason(def.category()));
                } else {
                    SlotUnfitReason reason = override == ModelException.ALLOW ? null
                            : evaluateWeaponSlot(type, def, validMainGunCount, validTorpedoCount,
                                    validDepthChargeCount, validAntiShipMissileCount, validAntiAirMissileCount);
                    if (reason != null) {
                        unfit.put(entry.slot(), reason);
                    } else {
                        switch (def.category()) {
                            case MAIN_GUN -> validMainGunCount++;
                            case TORPEDO_LAUNCHER -> validTorpedoCount++;
                            case DEPTH_CHARGE_PROJECTOR -> validDepthChargeCount++;
                            case MISSILE_LAUNCHER -> {
                                MissileSpec ms = def.missileSpec().orElse(MissileSpec.SURFACE_ANTI_SHIP);
                                if (ms.isAntiAir()) {
                                    validAntiAirMissileCount++;
                                } else {
                                    validAntiShipMissileCount++;
                                }
                            }
                            default -> {}
                        }
                    }
                }
                maxOverstep = Math.max(maxOverstep, weaponSizeOverstep(type, size, def));
            }
        }

        if (equipment != null) {
            for (SlotEntry entry : equipment) {
                if (entry == null) continue;
                maxOverstep = Math.max(maxOverstep, equipmentSizeOverstep(size, entry.definition()));
            }
        }

        OverweightLevel overweight = maxOverstep <= 0 ? OverweightLevel.NONE
                : maxOverstep == 1 ? OverweightLevel.LIGHT : OverweightLevel.HEAVY;
        return new FitReport(unfit, overweight);
    }

    public static int gunCaliberRank(GunClass gunClass) {
        return switch (gunClass) {
            case SMALL -> 1;
            case MEDIUM_LIGHT -> 2;
            case MEDIUM_HEAVY -> 3;
            case LARGE -> 4;
        };
    }

    public static int hullSizeRank(ShipSize size) {
        return switch (size) {
            case SMALL -> 0;
            case MEDIUM -> 1;
            case LARGE -> 2;
        };
    }

    private static @Nullable SlotUnfitReason evaluateWeaponSlot(ShipType type, EquipmentDefinition def,
                                                                int mainGuns, int torpedoes,
                                                                int depthCharges,
                                                                int antiShipMissiles, int antiAirMissiles) {
        EquipmentCategory cat = def.category();
        if (cat == EquipmentCategory.MAIN_GUN) {
            GunClass gun = def.gunClass().orElse(GunClass.SMALL);
            if (type == ShipType.SUBMARINE) return SlotUnfitReason.MAIN_GUN_FORBIDDEN;
            GunClass maxAllowed = maxMainGunCaliber(type);
            if (gunCaliberRank(gun) > gunCaliberRank(maxAllowed)) {
                return SlotUnfitReason.MAIN_GUN_CALIBER;
            }
            if ((type == ShipType.AIRCRAFT_CARRIER || type == ShipType.LIGHT_AIRCRAFT_CARRIER) && mainGuns >= 1) {
                return SlotUnfitReason.MAIN_GUN_LIMIT_EXCEEDED;
            }
            return null;
        }
        if (cat.group() == EquipmentCategory.Group.AIRCRAFT) {
            if (type == ShipType.DESTROYER || type == ShipType.SUBMARINE) {
                return SlotUnfitReason.AIRCRAFT_FORBIDDEN;
            }
            if (type != ShipType.AIRCRAFT_CARRIER && type != ShipType.LIGHT_AIRCRAFT_CARRIER
                    && cat != EquipmentCategory.RECONNAISSANCE_AIRCRAFT) {
                return SlotUnfitReason.COMBAT_AIRCRAFT_FORBIDDEN;
            }
            return null;
        }
        if (cat == EquipmentCategory.TORPEDO_LAUNCHER) {
            if (type == ShipType.SUBMARINE) {
                return def.torpedoUse().orElse(TorpedoUse.GENERAL) == TorpedoUse.SUBMARINE
                        ? null : SlotUnfitReason.TORPEDO_SUBMARINE_ONLY;
            }
            if ((type == ShipType.BATTLESHIP || type == ShipType.BATTLECRUISER) && torpedoes >= 1) {
                return SlotUnfitReason.TORPEDO_LIMIT_EXCEEDED;
            }
            return null;
        }
        if (cat == EquipmentCategory.DEPTH_CHARGE_PROJECTOR) {
            if (type == ShipType.SUBMARINE) return SlotUnfitReason.DEPTH_CHARGE_FORBIDDEN;
            if ((type == ShipType.BATTLESHIP || type == ShipType.BATTLECRUISER) && depthCharges >= 1) {
                return SlotUnfitReason.DEPTH_CHARGE_LIMIT_EXCEEDED;
            }
            return null;
        }
        if (cat == EquipmentCategory.MISSILE_LAUNCHER) {
            MissileSpec missileSpec = def.missileSpec().orElse(MissileSpec.SURFACE_ANTI_SHIP);
            if (type == ShipType.SUBMARINE) {
                return missileSpec.submarineCapable() ? null : SlotUnfitReason.MISSILE_FORBIDDEN;
            }
            if (type == ShipType.AIRCRAFT_CARRIER || type == ShipType.LIGHT_AIRCRAFT_CARRIER) {
                int usedForRole = missileSpec.role() == MissileRole.ANTI_AIR ? antiAirMissiles : antiShipMissiles;
                if (usedForRole >= 1) {
                    return SlotUnfitReason.MISSILE_LIMIT_EXCEEDED;
                }
            }
            return null;
        }
        return null;
    }

    private static GunClass maxMainGunCaliber(ShipType type) {
        return switch (type) {
            case BATTLESHIP, BATTLECRUISER, MONITOR -> GunClass.LARGE;
            case HEAVY_CRUISER -> GunClass.MEDIUM_HEAVY;
            case LIGHT_CRUISER, AIRCRAFT_CARRIER, LIGHT_AIRCRAFT_CARRIER -> GunClass.MEDIUM_LIGHT;
            case DESTROYER, SUBMARINE -> GunClass.SMALL;
        };
    }

    private static int weaponSizeOverstep(ShipType type, ShipSize hull, EquipmentDefinition def) {
        if (def.category() != EquipmentCategory.MAIN_GUN) return 0;
        // 重炮（BM）本职带大型主炮，完全豁免主炮体型越级超重。
        if (type == ShipType.MONITOR) return 0;
        GunClass gun = def.gunClass().orElse(GunClass.SMALL);
        int itemRank = switch (gun) {
            case SMALL -> 0;
            case MEDIUM_LIGHT, MEDIUM_HEAVY -> 1;
            case LARGE -> 2;
        };
        return Math.max(0, itemRank - hullSizeRank(hull));
    }

    private static int equipmentSizeOverstep(ShipSize hull, EquipmentDefinition def) {
        if (def.category() != EquipmentCategory.ARMOR) return 0;
        ArmorClass armor = def.armorClass().orElse(ArmorClass.SMALL);
        int itemRank = switch (armor) {
            case SMALL -> 0;
            case MEDIUM -> 1;
            case LARGE -> 2;
        };
        return Math.max(0, itemRank - hullSizeRank(hull));
    }

    private static SlotUnfitReason defaultForbidReason(EquipmentCategory category) {
        return switch (category) {
            case MAIN_GUN -> SlotUnfitReason.MAIN_GUN_FORBIDDEN;
            case DEPTH_CHARGE_PROJECTOR -> SlotUnfitReason.DEPTH_CHARGE_FORBIDDEN;
            case MISSILE_LAUNCHER -> SlotUnfitReason.MISSILE_FORBIDDEN;
            default -> category.group() == EquipmentCategory.Group.AIRCRAFT
                    ? SlotUnfitReason.AIRCRAFT_FORBIDDEN : SlotUnfitReason.MAIN_GUN_FORBIDDEN;
        };
    }
}
