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
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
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

// 服务端向客户端全量同步数据化核心目录（舰船、装备、武器战斗、舰载机、舰装逻辑挂点、深海规格、配装特许例外与 NPC 港务目录）。
public record DataCatalogSyncPayload(
        List<ShipDefinition> ships,
        List<EquipmentDefinition> equipment,
        List<WeaponCombatSpec> weapons,
        List<AircraftCombatSpec> aircraft,
        RiggingMountLayout.DataSnapshot mounts,
        Map<ResourceLocation, AbyssalShipSpec> abyssalShips,
        List<RiggingFitExceptions.Rule> fitExceptions,
        long npcCatalogRevision,
        List<NpcProfileDefinition> npcProfiles,
        List<NpcTradeOffer> npcTrades,
        List<NpcCommissionDefinition> npcCommissions,
        List<NpcBriefingDefinition> npcBriefings,
        List<StarterPackDefinition> starterPacks) implements CustomPacketPayload {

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
    public static final int MAX_NPC_ENTRIES = 1024;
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
        npcProfiles = npcProfiles == null ? List.of() : List.copyOf(npcProfiles);
        npcTrades = npcTrades == null ? List.of() : List.copyOf(npcTrades);
        npcCommissions = npcCommissions == null ? List.of() : List.copyOf(npcCommissions);
        npcBriefings = npcBriefings == null ? List.of() : List.copyOf(npcBriefings);
        starterPacks = starterPacks == null ? List.of() : List.copyOf(starterPacks);
        validatePayloadBounds(ships, equipment, weapons, aircraft, mounts, abyssalShips, fitExceptions,
                npcProfiles, npcTrades, npcCommissions, npcBriefings, starterPacks);
    }

    public DataCatalogSyncPayload(
            List<ShipDefinition> ships,
            List<EquipmentDefinition> equipment,
            List<WeaponCombatSpec> weapons,
            List<AircraftCombatSpec> aircraft,
            RiggingMountLayout.DataSnapshot mounts,
            Map<ResourceLocation, AbyssalShipSpec> abyssalShips,
            List<RiggingFitExceptions.Rule> fitExceptions) {
        this(ships, equipment, weapons, aircraft, mounts, abyssalShips, fitExceptions,
                NpcCatalog.revision(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static void validatePayloadBounds(
            List<ShipDefinition> ships,
            List<EquipmentDefinition> equipment,
            List<WeaponCombatSpec> weapons,
            List<AircraftCombatSpec> aircraft,
            RiggingMountLayout.DataSnapshot mounts,
            Map<ResourceLocation, AbyssalShipSpec> abyssalShips,
            List<RiggingFitExceptions.Rule> fitExceptions,
            List<NpcProfileDefinition> npcProfiles,
            List<NpcTradeOffer> npcTrades,
            List<NpcCommissionDefinition> npcCommissions,
            List<NpcBriefingDefinition> npcBriefings,
            List<StarterPackDefinition> starterPacks) {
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
        requireCountInBounds("npc_profiles", npcProfiles.size(), MAX_NPC_ENTRIES);
        requireCountInBounds("npc_trades", npcTrades.size(), MAX_NPC_ENTRIES);
        requireCountInBounds("npc_commissions", npcCommissions.size(), MAX_NPC_ENTRIES);
        requireCountInBounds("npc_briefings", npcBriefings.size(), MAX_NPC_ENTRIES);
        requireCountInBounds("starter_packs", starterPacks.size(), MAX_NPC_ENTRIES);
        long total = (long) ships.size() + equipment.size() + weapons.size() + aircraft.size()
                + mounts.sizeLayouts().size() + mounts.typeLayouts().size() + mounts.shipLayouts().size()
                + abyssalShips.size() + fitExceptions.size()
                + npcProfiles.size() + npcTrades.size() + npcCommissions.size() + npcBriefings.size() + starterPacks.size();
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
        NpcCatalog.Snapshot npc = NpcCatalog.snapshot();
        return new DataCatalogSyncPayload(
                ShipDefinitions.all(),
                EquipmentDefinitions.all(),
                WeaponCombatCatalog.all(),
                AircraftCombatCatalog.all(),
                RiggingMountLayout.activeDataSnapshot(),
                AbyssalShipSpecCatalog.allMap(),
                RiggingFitExceptions.activeRules(),
                npc.revision(),
                List.copyOf(npc.profiles().values()),
                List.copyOf(npc.trades().values()),
                List.copyOf(npc.commissions().values()),
                List.copyOf(npc.briefings().values()),
                List.copyOf(npc.starterPacks().values()));
    }

    public void applyToLocalCatalogs() {
        ShipDefinitions.replaceAll(ships);
        EquipmentDefinitions.replaceAll(equipment);
        WeaponCombatCatalog.replaceAll(weapons);
        AircraftCombatCatalog.replaceAll(aircraft);
        RiggingMountLayout.replaceDataLayouts(mounts);
        AbyssalShipSpecCatalog.replaceAll(abyssalShips);
        RiggingFitExceptions.replaceAll(fitExceptions);
        NpcCatalog.applySyncedClientCatalog(npcCatalogRevision, npcProfiles, npcTrades, npcCommissions, npcBriefings, starterPacks);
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
        encodeNpcCatalog(buf, payload);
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
        long npcRev = buf.readVarLong();
        List<NpcProfileDefinition> npcProfiles = decodeNpcProfiles(buf);
        List<NpcTradeOffer> npcTrades = decodeNpcTrades(buf);
        List<NpcCommissionDefinition> npcCommissions = decodeNpcCommissions(buf);
        List<NpcBriefingDefinition> npcBriefings = decodeNpcBriefings(buf);
        List<StarterPackDefinition> starterPacks = decodeStarterPacks(buf);
        return new DataCatalogSyncPayload(ships, equipment, weapons, aircraft, mounts, abyssalShips, fitExceptions,
                npcRev, npcProfiles, npcTrades, npcCommissions, npcBriefings, starterPacks);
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

    private static void encodeNpcCatalog(RegistryFriendlyByteBuf buf, DataCatalogSyncPayload p) {
        buf.writeVarLong(p.npcCatalogRevision);
        buf.writeVarInt(p.npcProfiles.size());
        for (var pr : p.npcProfiles) {
            buf.writeResourceLocation(pr.id());
            writeBoundedUtf(buf, pr.displayNameKey());
            buf.writeResourceLocation(pr.anchorBlock());
            buf.writeResourceLocation(pr.model());
            buf.writeResourceLocation(pr.texture());
            buf.writeResourceLocation(pr.animation());
            buf.writeVarInt(pr.greetingStages().size());
            for (var s : pr.greetingStages()) {
                writeBoundedUtf(buf, s.id());
                buf.writeVarInt(s.priority());
                writeBoundedUtf(buf, s.textKey());
                buf.writeByte(s.requireHasCore() == null ? 0 : (s.requireHasCore() ? 1 : 2));
                buf.writeBoolean(s.requireItemId() != null);
                if (s.requireItemId() != null) buf.writeResourceLocation(s.requireItemId());
                buf.writeBoolean(s.requireUnlockedBriefing() != null);
                if (s.requireUnlockedBriefing() != null) buf.writeResourceLocation(s.requireUnlockedBriefing());
                buf.writeVarInt(s.minCommissionsCompleted());
            }
        }
        buf.writeVarInt(p.npcTrades.size());
        for (var t : p.npcTrades) {
            buf.writeResourceLocation(t.id());
            buf.writeResourceLocation(t.npcProfile());
            writeBoundedUtf(buf, t.category());
            writeBoundedUtf(buf, t.titleKey());
            buf.writeVarInt(t.costTrophy());
            buf.writeEnum(t.rewardType());
            buf.writeResourceLocation(t.rewardTarget());
            buf.writeVarInt(t.rewardCount());
            buf.writeVarInt(t.blueprintPermits().size());
            for (var bp : t.blueprintPermits()) buf.writeResourceLocation(bp);
            buf.writeEnum(t.limitType());
            buf.writeVarInt(t.limitCount());
            writeBoundedUtf(buf, t.exclusiveGroup() == null ? "" : t.exclusiveGroup());
            buf.writeVarInt(t.minCommissionsCompleted());
            buf.writeVarInt(t.sortOrder());
        }
        buf.writeVarInt(p.npcCommissions.size());
        for (var c : p.npcCommissions) {
            buf.writeResourceLocation(c.id());
            buf.writeResourceLocation(c.npcProfile());
            buf.writeEnum(c.cycleType());
            buf.writeVarInt(c.slotIndex());
            buf.writeEnum(c.objectiveType());
            buf.writeResourceLocation(c.target());
            buf.writeVarInt(c.requiredCount());
            buf.writeVarInt(c.rewardTrophy());
            buf.writeVarInt(c.weight());
            writeBoundedUtf(buf, c.titleKey());
            writeBoundedUtf(buf, c.descKey());
            buf.writeBoolean(c.returnEmptyContainer());
        }
        buf.writeVarInt(p.npcBriefings.size());
        for (var b : p.npcBriefings) {
            buf.writeResourceLocation(b.id());
            buf.writeResourceLocation(b.npcProfile());
            writeBoundedUtf(buf, b.titleKey());
            buf.writeVarInt(b.autoUnlockStructures().size());
            for (var st : b.autoUnlockStructures()) buf.writeResourceLocation(st);
            writeStringList(buf, b.sectionKeys());
            buf.writeVarInt(b.sortOrder());
        }
        buf.writeVarInt(p.starterPacks.size());
        for (var sp : p.starterPacks) {
            buf.writeResourceLocation(sp.id());
            buf.writeVarInt(sp.options().size());
            for (var o : sp.options()) {
                writeBoundedUtf(buf, o.optionId());
                buf.writeResourceLocation(o.shipId());
                writeBoundedUtf(buf, o.displayNameKey());
                writeBoundedUtf(buf, o.descKey());
                buf.writeBoolean(o.enabled());
                buf.writeFloat(o.fuelRatio());
                buf.writeVarInt(o.weapons().size());
                for (var w : o.weapons()) buf.writeResourceLocation(w.equipmentModelId());
                buf.writeVarInt(o.equipmentItems().size());
                for (var e : o.equipmentItems()) {
                    buf.writeResourceLocation(e.itemId());
                    buf.writeVarInt(e.count());
                }
                buf.writeVarInt(o.ammoItems().size());
                for (var a : o.ammoItems()) {
                    buf.writeResourceLocation(a.itemId());
                    buf.writeVarInt(a.count());
                }
            }
        }
    }

    private static List<NpcProfileDefinition> decodeNpcProfiles(RegistryFriendlyByteBuf buf) {
        int n = readBoundedCount(buf, "npc_profiles", MAX_NPC_ENTRIES, 4);
        List<NpcProfileDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            String nameKey = readBoundedUtf(buf);
            ResourceLocation anchor = buf.readResourceLocation();
            ResourceLocation model = buf.readResourceLocation();
            ResourceLocation tex = buf.readResourceLocation();
            ResourceLocation anim = buf.readResourceLocation();
            int sn = readBoundedCount(buf, "npc_greeting_stages", 64, 1);
            List<NpcProfileDefinition.GreetingStage> stages = new ArrayList<>(sn);
            for (int j = 0; j < sn; j++) {
                String sid = readBoundedUtf(buf);
                int prio = buf.readVarInt();
                String tk = readBoundedUtf(buf);
                byte coreFlag = buf.readByte();
                Boolean reqCore = coreFlag == 0 ? null : (coreFlag == 1);
                ResourceLocation reqItem = buf.readBoolean() ? buf.readResourceLocation() : null;
                ResourceLocation reqBrief = buf.readBoolean() ? buf.readResourceLocation() : null;
                int minComm = buf.readVarInt();
                stages.add(new NpcProfileDefinition.GreetingStage(sid, prio, tk, reqCore, reqItem, reqBrief, minComm));
            }
            list.add(new NpcProfileDefinition(id, nameKey, anchor, model, tex, anim, stages));
        }
        return List.copyOf(list);
    }

    private static List<NpcTradeOffer> decodeNpcTrades(RegistryFriendlyByteBuf buf) {
        int n = readBoundedCount(buf, "npc_trades", MAX_NPC_ENTRIES, 4);
        List<NpcTradeOffer> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            ResourceLocation profile = buf.readResourceLocation();
            String cat = readBoundedUtf(buf);
            String title = readBoundedUtf(buf);
            int cost = buf.readVarInt();
            NpcTradeOffer.RewardType rt = buf.readEnum(NpcTradeOffer.RewardType.class);
            ResourceLocation target = buf.readResourceLocation();
            int count = buf.readVarInt();
            int pn = readBoundedCount(buf, "blueprint_permits", 64, 1);
            List<ResourceLocation> permits = new ArrayList<>(pn);
            for (int j = 0; j < pn; j++) permits.add(buf.readResourceLocation());
            NpcTradeOffer.LimitType lt = buf.readEnum(NpcTradeOffer.LimitType.class);
            int lc = buf.readVarInt();
            String ex = readBoundedUtf(buf);
            int minComm = buf.readVarInt();
            int sort = buf.readVarInt();
            list.add(new NpcTradeOffer(id, profile, cat, title, cost, rt, target, count, permits, lt, lc, ex, minComm, sort));
        }
        return List.copyOf(list);
    }

    private static List<NpcCommissionDefinition> decodeNpcCommissions(RegistryFriendlyByteBuf buf) {
        int n = readBoundedCount(buf, "npc_commissions", MAX_NPC_ENTRIES, 4);
        List<NpcCommissionDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new NpcCommissionDefinition(
                    buf.readResourceLocation(),
                    buf.readResourceLocation(),
                    buf.readEnum(NpcCommissionDefinition.CycleType.class),
                    buf.readVarInt(),
                    buf.readEnum(NpcCommissionDefinition.ObjectiveType.class),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    readBoundedUtf(buf),
                    readBoundedUtf(buf),
                    buf.readBoolean()));
        }
        return List.copyOf(list);
    }

    private static List<NpcBriefingDefinition> decodeNpcBriefings(RegistryFriendlyByteBuf buf) {
        int n = readBoundedCount(buf, "npc_briefings", MAX_NPC_ENTRIES, 4);
        List<NpcBriefingDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            ResourceLocation profile = buf.readResourceLocation();
            String title = readBoundedUtf(buf);
            int sn = readBoundedCount(buf, "briefing_structures", 32, 1);
            List<ResourceLocation> structs = new ArrayList<>(sn);
            for (int j = 0; j < sn; j++) structs.add(buf.readResourceLocation());
            List<String> sections = readStringList(buf);
            int sort = buf.readVarInt();
            list.add(new NpcBriefingDefinition(id, profile, title, structs, sections, sort));
        }
        return List.copyOf(list);
    }

    private static List<StarterPackDefinition> decodeStarterPacks(RegistryFriendlyByteBuf buf) {
        int n = readBoundedCount(buf, "starter_packs", MAX_NPC_ENTRIES, 4);
        List<StarterPackDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            int on = readBoundedCount(buf, "starter_options", 32, 1);
            List<StarterPackDefinition.Option> opts = new ArrayList<>(on);
            for (int j = 0; j < on; j++) {
                String optId = readBoundedUtf(buf);
                ResourceLocation shipId = buf.readResourceLocation();
                String nameKey = readBoundedUtf(buf);
                String descKey = readBoundedUtf(buf);
                boolean enabled = buf.readBoolean();
                float fuel = buf.readFloat();
                int wn = readBoundedCount(buf, "starter_weapons", 16, 1);
                List<StarterPackDefinition.EquipmentEntry> weapons = new ArrayList<>(wn);
                for (int k = 0; k < wn; k++) weapons.add(new StarterPackDefinition.EquipmentEntry(buf.readResourceLocation()));
                int en = readBoundedCount(buf, "starter_equipment", 16, 1);
                List<StarterPackDefinition.ItemEntry> equip = new ArrayList<>(en);
                for (int k = 0; k < en; k++) equip.add(new StarterPackDefinition.ItemEntry(buf.readResourceLocation(), buf.readVarInt()));
                int an = readBoundedCount(buf, "starter_ammo", 16, 1);
                List<StarterPackDefinition.ItemEntry> ammo = new ArrayList<>(an);
                for (int k = 0; k < an; k++) ammo.add(new StarterPackDefinition.ItemEntry(buf.readResourceLocation(), buf.readVarInt()));
                opts.add(new StarterPackDefinition.Option(optId, shipId, nameKey, descKey, enabled, fuel, weapons, equip, ammo));
            }
            list.add(new StarterPackDefinition(id, opts));
        }
        return List.copyOf(list);
    }
}
