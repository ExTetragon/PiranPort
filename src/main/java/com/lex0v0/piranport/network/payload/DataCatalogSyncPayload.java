package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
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
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 服务端向客户端全量同步数据化核心目录（舰船、装备、武器战斗、舰载机、舰装逻辑挂点、深海规格与配装特许例外）。
public record DataCatalogSyncPayload(
        List<ShipDefinition> ships,
        List<EquipmentDefinition> equipment,
        List<WeaponCombatSpec> weapons,
        List<AircraftCombatSpec> aircraft,
        RiggingMountLayout.DataSnapshot mounts,
        Map<ResourceLocation, AbyssalShipSpec> abyssalShips,
        List<RiggingFitExceptions.Rule> fitExceptions) implements CustomPacketPayload {

    public static final int MAX_SHIPS = 4096;
    public static final int MAX_EQUIPMENT = 4096;
    public static final int MAX_WEAPONS = 4096;
    public static final int MAX_AIRCRAFT = 4096;
    public static final int MAX_MOUNT_SIZES = 16;
    public static final int MAX_MOUNT_TYPES = 64;
    public static final int MAX_MOUNT_SHIPS = 4096;
    public static final int MAX_MOUNT_SLOTS = 64;
    public static final int MAX_ABYSSAL_SHIPS = 4096;
    public static final int MAX_FIT_EXCEPTIONS = 8192;
    public static final int MAX_ALIASES = 64;
    public static final int MAX_STRING_LENGTH = 256;
    public static final int MAX_TOTAL_ENTRIES = 32_768;

    public static final Type<DataCatalogSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "data_catalog_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DataCatalogSyncPayload> STREAM_CODEC =
            StreamCodec.of(DataCatalogSyncPayload::encode, DataCatalogSyncPayload::decode);

    public DataCatalogSyncPayload {
        ships = ships == null ? List.of() : List.copyOf(ships);
        equipment = equipment == null ? List.of() : List.copyOf(equipment);
        weapons = weapons == null ? List.of() : List.copyOf(weapons);
        aircraft = aircraft == null ? List.of() : List.copyOf(aircraft);
        mounts = mounts == null ? RiggingMountLayout.DataSnapshot.EMPTY : mounts;
        abyssalShips = abyssalShips == null || abyssalShips.isEmpty() ? Map.of() : Map.copyOf(abyssalShips);
        fitExceptions = fitExceptions == null ? List.of() : List.copyOf(fitExceptions);
        validatePayloadBounds(ships, equipment, weapons, aircraft, mounts, abyssalShips, fitExceptions);
    }

    private static void validatePayloadBounds(
            List<ShipDefinition> ships,
            List<EquipmentDefinition> equipment,
            List<WeaponCombatSpec> weapons,
            List<AircraftCombatSpec> aircraft,
            RiggingMountLayout.DataSnapshot mounts,
            Map<ResourceLocation, AbyssalShipSpec> abyssalShips,
            List<RiggingFitExceptions.Rule> fitExceptions) {
        requireCountInBounds("ships", ships.size(), MAX_SHIPS);
        requireCountInBounds("equipment", equipment.size(), MAX_EQUIPMENT);
        requireCountInBounds("weapons", weapons.size(), MAX_WEAPONS);
        requireCountInBounds("aircraft", aircraft.size(), MAX_AIRCRAFT);
        requireCountInBounds("mount_sizes", mounts.sizeLayouts().size(), MAX_MOUNT_SIZES);
        requireCountInBounds("mount_types", mounts.typeLayouts().size(), MAX_MOUNT_TYPES);
        requireCountInBounds("mount_ships", mounts.shipLayouts().size(), MAX_MOUNT_SHIPS);
        requireCountInBounds("mount_scales", mounts.sizeScales().size(), MAX_MOUNT_SIZES);
        requireCountInBounds("abyssal_ships", abyssalShips.size(), MAX_ABYSSAL_SHIPS);
        requireCountInBounds("fit_exceptions", fitExceptions.size(), MAX_FIT_EXCEPTIONS);
        long total = (long) ships.size() + equipment.size() + weapons.size() + aircraft.size()
                + mounts.sizeLayouts().size() + mounts.typeLayouts().size() + mounts.shipLayouts().size()
                + abyssalShips.size() + fitExceptions.size();
        if (total > MAX_TOTAL_ENTRIES) {
            throw new IllegalArgumentException("Catalog sync total entries exceed limit: " + total + " > " + MAX_TOTAL_ENTRIES);
        }
    }

    private static void requireCountInBounds(String field, int count, int maxAllowed) {
        if (count < 0 || count > maxAllowed) {
            throw new IllegalArgumentException("Invalid " + field + " count: " + count + " (max " + maxAllowed + ")");
        }
    }

    private static int readBoundedCount(RegistryFriendlyByteBuf buf, String field, int maxAllowed, int minBytesPerItem) {
        int count = buf.readVarInt();
        requireCountInBounds(field, count, maxAllowed);
        if (minBytesPerItem > 0 && (long) count * minBytesPerItem > buf.readableBytes()) {
            throw new IllegalArgumentException("Truncated " + field + " list: count=" + count
                    + ", readableBytes=" + buf.readableBytes());
        }
        return count;
    }

    private static void writeBoundedUtf(RegistryFriendlyByteBuf buf, String value) {
        if (value == null) {
            buf.writeUtf("", MAX_STRING_LENGTH);
            return;
        }
        if (value.length() > MAX_STRING_LENGTH) {
            throw new IllegalArgumentException("Catalog sync string exceeds max length " + MAX_STRING_LENGTH);
        }
        buf.writeUtf(value, MAX_STRING_LENGTH);
    }

    private static String readBoundedUtf(RegistryFriendlyByteBuf buf) {
        return buf.readUtf(MAX_STRING_LENGTH);
    }

    public DataCatalogSyncPayload(
            List<ShipDefinition> ships,
            List<EquipmentDefinition> equipment,
            List<WeaponCombatSpec> weapons,
            List<AircraftCombatSpec> aircraft,
            RiggingMountLayout.DataSnapshot mounts) {
        this(ships, equipment, weapons, aircraft, mounts,
                AbyssalShipSpecCatalog.allMap(), RiggingFitExceptions.activeRules());
    }

    public static DataCatalogSyncPayload captureCurrent() {
        return new DataCatalogSyncPayload(
                ShipDefinitions.all(),
                EquipmentDefinitions.all(),
                WeaponCombatCatalog.all(),
                AircraftCombatCatalog.all(),
                RiggingMountLayout.activeDataSnapshot(),
                AbyssalShipSpecCatalog.allMap(),
                RiggingFitExceptions.activeRules());
    }

    public void applyToLocalCatalogs() {
        ShipDefinitions.replaceAll(ships);
        EquipmentDefinitions.replaceAll(equipment);
        WeaponCombatCatalog.replaceAll(weapons);
        AircraftCombatCatalog.replaceAll(aircraft);
        RiggingMountLayout.replaceDataLayouts(mounts);
        AbyssalShipSpecCatalog.replaceAll(abyssalShips);
        RiggingFitExceptions.replaceAll(fitExceptions);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void encode(RegistryFriendlyByteBuf buf, DataCatalogSyncPayload payload) {
        buf.writeVarInt(payload.ships.size());
        for (ShipDefinition ship : payload.ships) {
            encodeShip(buf, ship);
        }
        buf.writeVarInt(payload.equipment.size());
        for (EquipmentDefinition def : payload.equipment) {
            encodeEquipment(buf, def);
        }
        buf.writeVarInt(payload.weapons.size());
        for (WeaponCombatSpec spec : payload.weapons) {
            encodeWeapon(buf, spec);
        }
        buf.writeVarInt(payload.aircraft.size());
        for (AircraftCombatSpec spec : payload.aircraft) {
            encodeAircraft(buf, spec);
        }
        encodeMounts(buf, payload.mounts);
        encodeAbyssalShips(buf, payload.abyssalShips);
        encodeFitExceptions(buf, payload.fitExceptions);
    }

    private static DataCatalogSyncPayload decode(RegistryFriendlyByteBuf buf) {
        int shipCount = readBoundedCount(buf, "ships", MAX_SHIPS, 28);
        List<ShipDefinition> ships = new ArrayList<>(shipCount);
        for (int i = 0; i < shipCount; i++) ships.add(decodeShip(buf));

        int eqCount = readBoundedCount(buf, "equipment", MAX_EQUIPMENT, 32);
        List<EquipmentDefinition> equipment = new ArrayList<>(eqCount);
        for (int i = 0; i < eqCount; i++) equipment.add(decodeEquipment(buf));

        int weaponCount = readBoundedCount(buf, "weapons", MAX_WEAPONS, 56);
        List<WeaponCombatSpec> weapons = new ArrayList<>(weaponCount);
        for (int i = 0; i < weaponCount; i++) weapons.add(decodeWeapon(buf));

        int airCount = readBoundedCount(buf, "aircraft", MAX_AIRCRAFT, 48);
        List<AircraftCombatSpec> aircraft = new ArrayList<>(airCount);
        for (int i = 0; i < airCount; i++) aircraft.add(decodeAircraft(buf));

        RiggingMountLayout.DataSnapshot mounts = decodeMounts(buf);
        Map<ResourceLocation, AbyssalShipSpec> abyssalShips = decodeAbyssalShips(buf);
        List<RiggingFitExceptions.Rule> fitExceptions = decodeFitExceptions(buf);
        return new DataCatalogSyncPayload(ships, equipment, weapons, aircraft, mounts, abyssalShips, fitExceptions);
    }

    private static void encodeShip(RegistryFriendlyByteBuf buf, ShipDefinition ship) {
        buf.writeResourceLocation(ship.id());
        buf.writeEnum(ship.type());
        buf.writeEnum(ship.nationality());
        writeStringList(buf, ship.searchNames());
        writeStats(buf, ship.baseStats());
    }

    private static ShipDefinition decodeShip(RegistryFriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        ShipType type = buf.readEnum(ShipType.class);
        ShipNationality nat = buf.readEnum(ShipNationality.class);
        List<String> aliases = readStringList(buf);
        ShipStats stats = readStats(buf);
        return new ShipDefinition(id, type, nat, aliases, stats);
    }

    private static void encodeEquipment(RegistryFriendlyByteBuf buf, EquipmentDefinition def) {
        buf.writeResourceLocation(def.id());
        buf.writeEnum(def.category());
        writeStringList(buf, def.searchNames());
        buf.writeVarInt(def.maxDurability());
        writeStats(buf, def.modifiers());
        buf.writeVarInt(def.fuelCapacity());
        writeOptionalEnum(buf, def.gunClass());
        writeOptionalEnum(buf, def.torpedoUse());
        writeOptionalEnum(buf, def.armorClass());
        buf.writeBoolean(def.missileSpec().isPresent());
        def.missileSpec().ifPresent(ms -> {
            buf.writeEnum(ms.role());
            buf.writeBoolean(ms.submarineCapable());
        });
    }

    private static EquipmentDefinition decodeEquipment(RegistryFriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        EquipmentCategory category = buf.readEnum(EquipmentCategory.class);
        List<String> aliases = readStringList(buf);
        int maxDamage = buf.readVarInt();
        ShipStats modifiers = readStats(buf);
        int fuelCapacity = buf.readVarInt();
        Optional<GunClass> gunClass = readOptionalEnum(buf, GunClass.class);
        Optional<TorpedoUse> torpedoUse = readOptionalEnum(buf, TorpedoUse.class);
        Optional<ArmorClass> armorClass = readOptionalEnum(buf, ArmorClass.class);
        Optional<MissileSpec> missileSpec = buf.readBoolean()
                ? Optional.of(new MissileSpec(buf.readEnum(MissileRole.class), buf.readBoolean()))
                : Optional.empty();
        return new EquipmentDefinition(id, category, aliases, maxDamage, modifiers, fuelCapacity,
                gunClass, torpedoUse, armorClass, missileSpec);
    }

    private static void encodeWeapon(RegistryFriendlyByteBuf buf, WeaponCombatSpec spec) {
        buf.writeResourceLocation(spec.equipmentId());
        buf.writeEnum(spec.category());
        buf.writeVarInt(spec.barrels());
        buf.writeVarInt(spec.ammoCostPerShot());
        buf.writeVarInt(spec.reloadTicks());
        buf.writeVarInt(spec.convergeTicks());
        buf.writeFloat(spec.baseDamage());
        buf.writeFloat(spec.underwaterDamage());
        buf.writeFloat(spec.muzzleSpeed());
        buf.writeFloat(spec.gravity());
        buf.writeDouble(spec.effectiveRange());
        buf.writeFloat(spec.lockedSigmaDeg());
        buf.writeFloat(spec.freeSigmaDeg());
        buf.writeFloat(spec.heSplashRadius());
        buf.writeFloat(spec.underwaterSplashRadius());
        buf.writeFloat(spec.apArmorIgnore());
        buf.writeFloat(spec.aaProximityRadius());
        buf.writeVarInt(spec.durabilityCost());
        buf.writeEnum(spec.guidanceKind());
        buf.writeBoolean(spec.requiresFullLock());
        buf.writeBoolean(spec.missileSpec().isPresent());
        spec.missileSpec().ifPresent(ms -> {
            buf.writeEnum(ms.role());
            buf.writeBoolean(ms.submarineCapable());
        });
    }

    private static WeaponCombatSpec decodeWeapon(RegistryFriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        EquipmentCategory cat = buf.readEnum(EquipmentCategory.class);
        int barrels = buf.readVarInt();
        int ammoCost = buf.readVarInt();
        int reload = buf.readVarInt();
        int converge = buf.readVarInt();
        float baseDmg = buf.readFloat();
        float secDmg = buf.readFloat();
        float speed = buf.readFloat();
        float gravity = buf.readFloat();
        double range = buf.readDouble();
        float spreadBase = buf.readFloat();
        float spreadFree = buf.readFloat();
        float heSplash = buf.readFloat();
        float dcRadius = buf.readFloat();
        float apIgnore = buf.readFloat();
        float aaProx = buf.readFloat();
        int durCost = buf.readVarInt();
        GuidanceKind guidance = buf.readEnum(GuidanceKind.class);
        boolean requiresLock = buf.readBoolean();
        Optional<MissileSpec> missileSpec = buf.readBoolean()
                ? Optional.of(new MissileSpec(buf.readEnum(MissileRole.class), buf.readBoolean()))
                : Optional.empty();
        return new WeaponCombatSpec(id, cat, barrels, ammoCost, reload, converge, baseDmg, secDmg,
                speed, gravity, range, spreadBase, spreadFree, heSplash, dcRadius, apIgnore, aaProx,
                durCost, guidance, requiresLock, missileSpec);
    }

    private static void encodeAircraft(RegistryFriendlyByteBuf buf, AircraftCombatSpec spec) {
        buf.writeResourceLocation(spec.equipmentId());
        buf.writeEnum(spec.category());
        buf.writeEnum(spec.role());
        buf.writeBoolean(spec.ammoType() != null);
        if (spec.ammoType() != null) buf.writeEnum(spec.ammoType());
        buf.writeVarInt(spec.minSortieAmmo());
        buf.writeVarInt(spec.maxSortieAmmo());
        buf.writeVarInt(spec.ammoPerEngagement());
        buf.writeFloat(spec.maxBattleHp());
        buf.writeVarInt(spec.maxVisualWingmen());
        buf.writeVarInt(spec.turnAroundCooldownTicks());
        buf.writeDouble(spec.cruiseAltitudeAboveWater());
        buf.writeDouble(spec.maxOperatingRadius());
        buf.writeFloat(spec.cruiseSpeedBlocksPerTick());
        buf.writeFloat(spec.boostSpeedBlocksPerTick());
        buf.writeFloat(spec.primaryBaseDamage());
        buf.writeFloat(spec.secondaryBaseDamage());
        buf.writeFloat(spec.splashRadius());
        buf.writeVarInt(spec.airCombatIntervalTicks());
    }

    private static AircraftCombatSpec decodeAircraft(RegistryFriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        EquipmentCategory cat = buf.readEnum(EquipmentCategory.class);
        AircraftRole role = buf.readEnum(AircraftRole.class);
        AmmunitionType ammoType = buf.readBoolean() ? buf.readEnum(AmmunitionType.class) : null;
        return new AircraftCombatSpec(
                id, cat, role, ammoType,
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readFloat(), buf.readVarInt(), buf.readVarInt(),
                buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readVarInt());
    }

    private static void encodeMounts(RegistryFriendlyByteBuf buf, RiggingMountLayout.DataSnapshot mounts) {
        buf.writeVarInt(mounts.sizeLayouts().size());
        for (var e : mounts.sizeLayouts().entrySet()) {
            buf.writeEnum(e.getKey());
            encodeMountSlots(buf, e.getValue());
        }
        buf.writeVarInt(mounts.typeLayouts().size());
        for (var e : mounts.typeLayouts().entrySet()) {
            buf.writeEnum(e.getKey());
            encodeMountSlots(buf, e.getValue());
        }
        buf.writeVarInt(mounts.shipLayouts().size());
        for (var e : mounts.shipLayouts().entrySet()) {
            buf.writeResourceLocation(e.getKey());
            encodeMountSlots(buf, e.getValue());
        }
        buf.writeVarInt(mounts.sizeScales().size());
        for (var e : mounts.sizeScales().entrySet()) {
            buf.writeEnum(e.getKey());
            buf.writeFloat(e.getValue());
        }
    }

    private static RiggingMountLayout.DataSnapshot decodeMounts(RegistryFriendlyByteBuf buf) {
        int sizeCount = readBoundedCount(buf, "mount_sizes", MAX_MOUNT_SIZES, 2);
        Map<ShipSize, List<RiggingMountSlot>> sizes = new EnumMap<>(ShipSize.class);
        for (int i = 0; i < sizeCount; i++) {
            sizes.put(buf.readEnum(ShipSize.class), decodeMountSlots(buf));
        }
        int typeCount = readBoundedCount(buf, "mount_types", MAX_MOUNT_TYPES, 2);
        Map<ShipType, List<RiggingMountSlot>> types = new EnumMap<>(ShipType.class);
        for (int i = 0; i < typeCount; i++) {
            types.put(buf.readEnum(ShipType.class), decodeMountSlots(buf));
        }
        int shipCount = readBoundedCount(buf, "mount_ships", MAX_MOUNT_SHIPS, 2);
        Map<ResourceLocation, List<RiggingMountSlot>> ships = new LinkedHashMap<>(shipCount);
        for (int i = 0; i < shipCount; i++) {
            ships.put(buf.readResourceLocation(), decodeMountSlots(buf));
        }
        int scaleCount = readBoundedCount(buf, "mount_scales", MAX_MOUNT_SIZES, 5);
        Map<ShipSize, Float> scales = new EnumMap<>(ShipSize.class);
        for (int i = 0; i < scaleCount; i++) {
            ShipSize size = buf.readEnum(ShipSize.class);
            float scale = buf.readFloat();
            if (!Float.isFinite(scale) || scale <= 0.0F || scale > 16.0F) {
                throw new IllegalArgumentException("Invalid mount scale for " + size + ": " + scale);
            }
            scales.put(size, scale);
        }
        return new RiggingMountLayout.DataSnapshot(sizes, types, ships, scales);
    }

    private static void encodeMountSlots(RegistryFriendlyByteBuf buf, List<RiggingMountSlot> slots) {
        requireCountInBounds("mount_slots", slots.size(), MAX_MOUNT_SLOTS);
        buf.writeVarInt(slots.size());
        for (RiggingMountSlot s : slots) {
            buf.writeVarInt(s.slotIndex());
            writeBoundedUtf(buf, s.boneName());
            buf.writeDouble(s.offsetX());
            buf.writeDouble(s.offsetY());
            buf.writeDouble(s.offsetZ());
            buf.writeFloat(s.neutralYawDeg());
            buf.writeFloat(s.neutralPitchDeg());
            buf.writeFloat(s.minYawDeg());
            buf.writeFloat(s.maxYawDeg());
            buf.writeFloat(s.minPitchDeg());
            buf.writeFloat(s.maxPitchDeg());
            buf.writeDouble(s.barrelLength());
        }
    }

    private static List<RiggingMountSlot> decodeMountSlots(RegistryFriendlyByteBuf buf) {
        int count = readBoundedCount(buf, "mount_slots", MAX_MOUNT_SLOTS, 56);
        List<RiggingMountSlot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new RiggingMountSlot(
                    buf.readVarInt(), readBoundedUtf(buf),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readDouble()));
        }
        return List.copyOf(list);
    }

    private static void writeStringList(RegistryFriendlyByteBuf buf, List<String> list) {
        requireCountInBounds("aliases", list.size(), MAX_ALIASES);
        buf.writeVarInt(list.size());
        for (String s : list) writeBoundedUtf(buf, s);
    }

    private static List<String> readStringList(RegistryFriendlyByteBuf buf) {
        int n = readBoundedCount(buf, "aliases", MAX_ALIASES, 1);
        List<String> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(readBoundedUtf(buf));
        return List.copyOf(list);
    }

    private static void writeStats(RegistryFriendlyByteBuf buf, ShipStats stats) {
        buf.writeDouble(stats.durability());
        buf.writeDouble(stats.armor());
        buf.writeDouble(stats.speed());
    }

    private static ShipStats readStats(RegistryFriendlyByteBuf buf) {
        return new ShipStats(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    private static <E extends Enum<E>> void writeOptionalEnum(RegistryFriendlyByteBuf buf, Optional<E> opt) {
        buf.writeBoolean(opt.isPresent());
        opt.ifPresent(buf::writeEnum);
    }

    private static <E extends Enum<E>> Optional<E> readOptionalEnum(RegistryFriendlyByteBuf buf, Class<E> cls) {
        return buf.readBoolean() ? Optional.of(buf.readEnum(cls)) : Optional.empty();
    }

    private static void encodeAbyssalShips(RegistryFriendlyByteBuf buf, Map<ResourceLocation, AbyssalShipSpec> specs) {
        requireCountInBounds("abyssal_ships", specs.size(), MAX_ABYSSAL_SHIPS);
        buf.writeVarInt(specs.size());
        for (var e : specs.entrySet()) {
            buf.writeResourceLocation(e.getKey());
            AbyssalShipSpec s = e.getValue();
            writeBoundedUtf(buf, s.id());
            buf.writeDouble(s.maxHealth());
            buf.writeDouble(s.armor());
            buf.writeDouble(s.armorToughness());
            buf.writeDouble(s.cruiseSpeed());
            buf.writeDouble(s.sightRange());
            buf.writeDouble(s.minEngageRange());
            buf.writeDouble(s.maxEngageRange());
            buf.writeVarInt(s.fireIntervalTicks());
            buf.writeVarInt(s.telegraphTicks());
            buf.writeVarInt(s.volleySize());
            buf.writeVarInt(s.volleyStaggerTicks());
            buf.writeFloat(s.shellDamage());
            buf.writeFloat(s.shellSpeed());
            buf.writeFloat(s.shellGravity());
            buf.writeFloat(s.shellSplashRadius());
        }
    }

    private static Map<ResourceLocation, AbyssalShipSpec> decodeAbyssalShips(RegistryFriendlyByteBuf buf) {
        int count = readBoundedCount(buf, "abyssal_ships", MAX_ABYSSAL_SHIPS, 76);
        Map<ResourceLocation, AbyssalShipSpec> map = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation key = buf.readResourceLocation();
            AbyssalShipSpec spec = new AbyssalShipSpec(
                    readBoundedUtf(buf),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
            map.put(key, spec);
        }
        return Map.copyOf(map);
    }

    private static void encodeFitExceptions(RegistryFriendlyByteBuf buf, List<RiggingFitExceptions.Rule> rules) {
        requireCountInBounds("fit_exceptions", rules.size(), MAX_FIT_EXCEPTIONS);
        buf.writeVarInt(rules.size());
        for (RiggingFitExceptions.Rule r : rules) {
            buf.writeEnum(r.scope());
            if (r.scope() == RiggingFitExceptions.Scope.SHIP) {
                buf.writeResourceLocation(r.shipId());
            } else {
                buf.writeEnum(r.shipType());
            }
            buf.writeEnum(r.targetKind());
            if (r.targetKind() == RiggingFitExceptions.TargetKind.EQUIPMENT) {
                buf.writeResourceLocation(r.equipmentId());
            } else {
                buf.writeEnum(r.category());
            }
            buf.writeEnum(r.action());
        }
    }

    private static List<RiggingFitExceptions.Rule> decodeFitExceptions(RegistryFriendlyByteBuf buf) {
        int count = readBoundedCount(buf, "fit_exceptions", MAX_FIT_EXCEPTIONS, 5);
        List<RiggingFitExceptions.Rule> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            RiggingFitExceptions.Scope scope = buf.readEnum(RiggingFitExceptions.Scope.class);
            ResourceLocation shipId = scope == RiggingFitExceptions.Scope.SHIP ? buf.readResourceLocation() : null;
            ShipType shipType = scope == RiggingFitExceptions.Scope.SHIP_TYPE ? buf.readEnum(ShipType.class) : null;
            RiggingFitExceptions.TargetKind targetKind = buf.readEnum(RiggingFitExceptions.TargetKind.class);
            ResourceLocation equipId = targetKind == RiggingFitExceptions.TargetKind.EQUIPMENT ? buf.readResourceLocation() : null;
            EquipmentCategory cat = targetKind == RiggingFitExceptions.TargetKind.CATEGORY ? buf.readEnum(EquipmentCategory.class) : null;
            RiggingFitEvaluator.ModelException action = buf.readEnum(RiggingFitEvaluator.ModelException.class);
            list.add(new RiggingFitExceptions.Rule(scope, shipId, shipType, targetKind, equipId, cat, action));
        }
        return List.copyOf(list);
    }
}
