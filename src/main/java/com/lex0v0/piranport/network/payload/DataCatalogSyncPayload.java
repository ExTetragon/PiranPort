package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipClientVisualSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipVisual;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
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
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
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
        Map<ResourceLocation, AbyssalShipClientVisualSpec> abyssalShips,
        List<RiggingFitExceptions.Rule> fitExceptions,
        long npcCatalogRevision,
        List<NpcProfileDefinition> npcProfiles,
        List<NpcTradeOffer> npcTrades,
        List<NpcCommissionDefinition> npcCommissions,
        List<NpcBriefingDefinition> npcBriefings,
        List<StarterPackDefinition> starterPacks,
        List<EngineeringNodeDefinition> engineeringNodes,
        List<CanteenCuisineDefinition> canteenCuisines,
        List<CanteenIngredientDefinition> canteenIngredients,
        List<CoreTacticDefinition> coreTactics,
        List<ExpeditionRouteDefinition> expeditions) implements CustomPacketPayload {

    public static final int MAX_LIST_SIZE = 8192;
    public static final int MAX_STRING_LENGTH = 256;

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
        engineeringNodes = engineeringNodes == null ? List.of() : List.copyOf(engineeringNodes);
        canteenCuisines = canteenCuisines == null ? List.of() : List.copyOf(canteenCuisines);
        canteenIngredients = canteenIngredients == null ? List.of() : List.copyOf(canteenIngredients);
        coreTactics = coreTactics == null ? List.of() : List.copyOf(coreTactics);
        expeditions = expeditions == null ? List.of() : List.copyOf(expeditions);
    }

    private static int readCount(RegistryFriendlyByteBuf buf, String field) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_LIST_SIZE) {
            throw new IllegalArgumentException("Invalid " + field + " count: " + count);
        }
        return count;
    }

    private static void writeUtf(RegistryFriendlyByteBuf buf, String value) {
        buf.writeUtf(value == null ? "" : value, MAX_STRING_LENGTH);
    }

    private static String readUtf(RegistryFriendlyByteBuf buf) {
        return buf.readUtf(MAX_STRING_LENGTH);
    }

    public static DataCatalogSyncPayload captureCurrent() {
        NpcCatalog.Snapshot npc = NpcCatalog.snapshot();
        return new DataCatalogSyncPayload(
                ShipDefinitions.all(),
                EquipmentDefinitions.all(),
                WeaponCombatCatalog.all(),
                AircraftCombatCatalog.all(),
                RiggingMountLayout.activeDataSnapshot(),
                AbyssalShipSpecCatalog.allClientVisuals(),
                RiggingFitExceptions.activeRules(),
                npc.revision(),
                List.copyOf(npc.profiles().values()),
                List.copyOf(npc.trades().values()),
                List.copyOf(npc.commissions().values()),
                List.copyOf(npc.briefings().values()),
                List.copyOf(npc.starterPacks().values()),
                List.copyOf(npc.engineeringNodes().values()),
                List.copyOf(npc.canteenCuisines().values()),
                List.copyOf(npc.canteenIngredients().values()),
                List.copyOf(npc.coreTactics().values()),
                ExpeditionCatalog.all());
    }

    public void applyToLocalCatalogs() {
        ShipDefinitions.replaceAll(ships);
        EquipmentDefinitions.replaceAll(equipment);
        WeaponCombatCatalog.replaceAll(weapons);
        AircraftCombatCatalog.replaceAll(aircraft);
        RiggingMountLayout.replaceDataLayouts(mounts);
        AbyssalShipSpecCatalog.replaceClientVisuals(abyssalShips);
        RiggingFitExceptions.replaceAll(fitExceptions);
        NpcCatalog.applySyncedClientCatalog(npcCatalogRevision, npcProfiles, npcTrades,
                npcCommissions, npcBriefings, starterPacks, engineeringNodes,
                canteenCuisines, canteenIngredients, coreTactics);
        Map<ResourceLocation, ExpeditionRouteDefinition> expMap = new LinkedHashMap<>();
        for (ExpeditionRouteDefinition route : expeditions) {
            expMap.put(route.id(), route);
        }
        ExpeditionCatalog.replaceAll(expMap);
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
        buf.writeVarInt(payload.expeditions.size());
        for (ExpeditionRouteDefinition route : payload.expeditions) {
            ExpeditionRouteDefinition.STREAM_CODEC.encode(buf, route);
        }
    }

    private static DataCatalogSyncPayload decode(RegistryFriendlyByteBuf buf) {
        int shipCount = readCount(buf, "ships");
        List<ShipDefinition> ships = new ArrayList<>(shipCount);
        for (int i = 0; i < shipCount; i++) ships.add(decodeShip(buf));

        int eqCount = readCount(buf, "equipment");
        List<EquipmentDefinition> equipment = new ArrayList<>(eqCount);
        for (int i = 0; i < eqCount; i++) equipment.add(decodeEquipment(buf));

        int weaponCount = readCount(buf, "weapons");
        List<WeaponCombatSpec> weapons = new ArrayList<>(weaponCount);
        for (int i = 0; i < weaponCount; i++) weapons.add(decodeWeapon(buf));

        int airCount = readCount(buf, "aircraft");
        List<AircraftCombatSpec> aircraft = new ArrayList<>(airCount);
        for (int i = 0; i < airCount; i++) aircraft.add(decodeAircraft(buf));

        RiggingMountLayout.DataSnapshot mounts = decodeMounts(buf);
        Map<ResourceLocation, AbyssalShipClientVisualSpec> abyssalShips = decodeAbyssalShips(buf);
        List<RiggingFitExceptions.Rule> fitExceptions = decodeFitExceptions(buf);
        long npcRev = buf.readVarLong();
        List<NpcProfileDefinition> npcProfiles = decodeNpcProfiles(buf);
        List<NpcTradeOffer> npcTrades = decodeNpcTrades(buf);
        List<NpcCommissionDefinition> npcCommissions = decodeNpcCommissions(buf);
        List<NpcBriefingDefinition> npcBriefings = decodeNpcBriefings(buf);
        List<StarterPackDefinition> starterPacks = decodeStarterPacks(buf);
        List<EngineeringNodeDefinition> engineeringNodes = decodeEngineeringNodes(buf);
        List<CanteenCuisineDefinition> canteenCuisines = decodeCanteenCuisines(buf);
        List<CanteenIngredientDefinition> canteenIngredients = decodeCanteenIngredients(buf);
        List<CoreTacticDefinition> coreTactics = decodeCoreTactics(buf);
        int expCount = readCount(buf, "expeditions");
        List<ExpeditionRouteDefinition> expeditions = new ArrayList<>(expCount);
        for (int i = 0; i < expCount; i++) {
            expeditions.add(ExpeditionRouteDefinition.STREAM_CODEC.decode(buf));
        }
        return new DataCatalogSyncPayload(ships, equipment, weapons, aircraft, mounts, abyssalShips, fitExceptions,
                npcRev, npcProfiles, npcTrades, npcCommissions, npcBriefings, starterPacks, engineeringNodes,
                canteenCuisines, canteenIngredients, coreTactics, expeditions);
    }

    private static void encodeShip(RegistryFriendlyByteBuf buf, ShipDefinition ship) {
        buf.writeResourceLocation(ship.id());
        buf.writeEnum(ship.type());
        buf.writeEnum(ship.nationality());
        writeStringList(buf, ship.searchNames());
        writeStats(buf, ship.baseStats());
        buf.writeEnum(ship.tier());
    }

    private static ShipDefinition decodeShip(RegistryFriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        ShipType type = buf.readEnum(ShipType.class);
        ShipNationality nat = buf.readEnum(ShipNationality.class);
        List<String> aliases = readStringList(buf);
        ShipStats stats = readStats(buf);
        NavalTier tier = buf.readEnum(NavalTier.class);
        return new ShipDefinition(id, type, nat, aliases, stats, tier);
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
        buf.writeEnum(def.tier());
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
        NavalTier tier = buf.readEnum(NavalTier.class);
        return new EquipmentDefinition(id, category, aliases, maxDamage, modifiers, fuelCapacity,
                gunClass, torpedoUse, armorClass, missileSpec, tier);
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
        int sizeCount = readCount(buf, "mount_sizes");
        Map<ShipSize, List<RiggingMountSlot>> sizes = new EnumMap<>(ShipSize.class);
        for (int i = 0; i < sizeCount; i++) {
            sizes.put(buf.readEnum(ShipSize.class), decodeMountSlots(buf));
        }
        int typeCount = readCount(buf, "mount_types");
        Map<ShipType, List<RiggingMountSlot>> types = new EnumMap<>(ShipType.class);
        for (int i = 0; i < typeCount; i++) {
            types.put(buf.readEnum(ShipType.class), decodeMountSlots(buf));
        }
        int shipCount = readCount(buf, "mount_ships");
        Map<ResourceLocation, List<RiggingMountSlot>> ships = new LinkedHashMap<>(shipCount);
        for (int i = 0; i < shipCount; i++) {
            ships.put(buf.readResourceLocation(), decodeMountSlots(buf));
        }
        int scaleCount = readCount(buf, "mount_scales");
        Map<ShipSize, Float> scales = new EnumMap<>(ShipSize.class);
        for (int i = 0; i < scaleCount; i++) {
            ShipSize size = buf.readEnum(ShipSize.class);
            float scale = buf.readFloat();
            if (!Float.isFinite(scale) || scale <= 0.0F) {
                throw new IllegalArgumentException("Invalid mount scale for " + size + ": " + scale);
            }
            scales.put(size, scale);
        }
        return new RiggingMountLayout.DataSnapshot(sizes, types, ships, scales);
    }

    private static void encodeMountSlots(RegistryFriendlyByteBuf buf, List<RiggingMountSlot> slots) {
        buf.writeVarInt(slots.size());
        for (RiggingMountSlot s : slots) {
            buf.writeVarInt(s.slotIndex());
            writeUtf(buf, s.boneName());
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
        int count = readCount(buf, "mount_slots");
        List<RiggingMountSlot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new RiggingMountSlot(
                    buf.readVarInt(), readUtf(buf),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readDouble()));
        }
        return List.copyOf(list);
    }

    private static void writeStringList(RegistryFriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) writeUtf(buf, s);
    }

    private static List<String> readStringList(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "aliases");
        List<String> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(readUtf(buf));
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

    private static void encodeAbyssalShips(RegistryFriendlyByteBuf buf,
                                           Map<ResourceLocation, AbyssalShipClientVisualSpec> specs) {
        buf.writeVarInt(specs.size());
        for (var e : specs.entrySet()) {
            buf.writeResourceLocation(e.getKey());
            AbyssalShipClientVisualSpec s = e.getValue();
            writeUtf(buf, s.id());
            buf.writeEnum(s.hullClass());
            buf.writeEnum(s.tier());
            writeUtf(buf, s.displayNameKey());
            AbyssalShipVisual vis = s.visual();
            writeOptionalRl(buf, vis.geoModel());
            writeOptionalRl(buf, vis.texture());
            writeOptionalRl(buf, vis.animation());
            buf.writeFloat(vis.renderScale());
            buf.writeFloat(vis.shadowRadius());
            buf.writeInt(vis.chargingTintArgb());
        }
    }

    private static Map<ResourceLocation, AbyssalShipClientVisualSpec> decodeAbyssalShips(RegistryFriendlyByteBuf buf) {
        int count = readCount(buf, "abyssal_ships");
        Map<ResourceLocation, AbyssalShipClientVisualSpec> map = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation key = buf.readResourceLocation();
            String id = readUtf(buf);
            AbyssalHullClass hullClass = buf.readEnum(AbyssalHullClass.class);
            AbyssalTier tier = buf.readEnum(AbyssalTier.class);
            String displayNameKey = readUtf(buf);
            ResourceLocation geo = readOptionalRl(buf);
            ResourceLocation tex = readOptionalRl(buf);
            ResourceLocation anim = readOptionalRl(buf);
            float scale = buf.readFloat();
            float shadow = buf.readFloat();
            int tint = buf.readInt();
            AbyssalShipVisual visual = new AbyssalShipVisual(geo, tex, anim, scale, shadow, tint);
            map.put(key, new AbyssalShipClientVisualSpec(id, hullClass, tier, displayNameKey, visual));
        }
        return Map.copyOf(map);
    }

    private static void writeOptionalRl(RegistryFriendlyByteBuf buf, @org.jetbrains.annotations.Nullable ResourceLocation rl) {
        buf.writeBoolean(rl != null);
        if (rl != null) {
            buf.writeResourceLocation(rl);
        }
    }

    private static @org.jetbrains.annotations.Nullable ResourceLocation readOptionalRl(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readResourceLocation() : null;
    }

    private static void encodeFitExceptions(RegistryFriendlyByteBuf buf, List<RiggingFitExceptions.Rule> rules) {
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
        int count = readCount(buf, "fit_exceptions");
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
            writeUtf(buf, pr.displayNameKey());
            buf.writeResourceLocation(pr.anchorBlock());
            buf.writeResourceLocation(pr.model());
            buf.writeResourceLocation(pr.texture());
            buf.writeResourceLocation(pr.animation());
            buf.writeVarInt(pr.greetingStages().size());
            for (var s : pr.greetingStages()) {
                writeUtf(buf, s.id());
                buf.writeVarInt(s.priority());
                writeUtf(buf, s.textKey());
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
            writeUtf(buf, t.category());
            writeUtf(buf, t.titleKey());
            buf.writeEnum(t.currencyType());
            buf.writeVarInt(t.costTrophy());
            buf.writeEnum(t.rewardType());
            buf.writeResourceLocation(t.rewardTarget());
            buf.writeVarInt(t.rewardCount());
            buf.writeVarInt(t.blueprintPermits().size());
            for (var permit : t.blueprintPermits()) buf.writeResourceLocation(permit);
            buf.writeEnum(t.limitType());
            buf.writeVarInt(t.limitCount());
            writeUtf(buf, t.exclusiveGroup());
            buf.writeVarInt(t.minCommissionsCompleted());
            buf.writeVarInt(t.sortOrder());
            buf.writeVarInt(t.extraItemCosts().size());
            for (var ec : t.extraItemCosts()) {
                buf.writeResourceLocation(ec.itemId());
                buf.writeVarInt(ec.count());
            }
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
            writeUtf(buf, c.titleKey());
            writeUtf(buf, c.descKey());
            buf.writeBoolean(c.returnEmptyContainer());
        }
        buf.writeVarInt(p.npcBriefings.size());
        for (var b : p.npcBriefings) {
            buf.writeResourceLocation(b.id());
            buf.writeResourceLocation(b.npcProfile());
            writeUtf(buf, b.titleKey());
            buf.writeVarInt(b.autoUnlockStructures().size());
            for (var st : b.autoUnlockStructures()) buf.writeResourceLocation(st);
            writeStringList(buf, b.sectionKeys());
            buf.writeVarInt(b.sortOrder());
            buf.writeVarInt(b.unlockCostTrophy());
        }
        buf.writeVarInt(p.starterPacks.size());
        for (var sp : p.starterPacks) {
            buf.writeResourceLocation(sp.id());
            buf.writeVarInt(sp.options().size());
            for (var o : sp.options()) {
                writeUtf(buf, o.optionId());
                buf.writeResourceLocation(o.shipId());
                writeUtf(buf, o.displayNameKey());
                writeUtf(buf, o.descKey());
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
        buf.writeVarInt(p.engineeringNodes.size());
        for (var node : p.engineeringNodes) {
            buf.writeResourceLocation(node.id());
            buf.writeEnum(node.branch());
            buf.writeVarInt(node.slotIndex());
            writeUtf(buf, node.titleKey());
            writeUtf(buf, node.descKey());
            buf.writeVarInt(node.maxLevel());
            buf.writeVarInt(node.levelCosts().size());
            for (int c : node.levelCosts()) buf.writeVarInt(c);
            buf.writeVarInt(node.prerequisiteNodes().size());
            for (var pr : node.prerequisiteNodes()) buf.writeResourceLocation(pr);
            buf.writeVarInt(node.minBranchTotalLevel());
            buf.writeVarInt(node.effects().size());
            for (var eff : node.effects().entrySet()) {
                writeUtf(buf, eff.getKey());
                buf.writeVarInt(eff.getValue().size());
                for (double v : eff.getValue()) buf.writeDouble(v);
            }
        }
        buf.writeVarInt(p.canteenCuisines.size());
        for (var cuisine : p.canteenCuisines) {
            writeUtf(buf, cuisine.id());
            writeUtf(buf, cuisine.titleKey());
            writeUtf(buf, cuisine.chefNameKey());
            buf.writeResourceLocation(cuisine.chefShipId());
            buf.writeResourceLocation(cuisine.skinTexture());
            writeUtf(buf, cuisine.greetingKey());
            buf.writeVarInt(cuisine.sortOrder());
            buf.writeVarInt(cuisine.dishes().size());
            for (var d : cuisine.dishes()) {
                buf.writeResourceLocation(d.id());
                buf.writeResourceLocation(d.itemId());
                buf.writeVarInt(d.tier());
                buf.writeVarInt(d.costPoints());
                buf.writeVarInt(d.count());
                buf.writeVarInt(d.sortOrder());
            }
        }
        buf.writeVarInt(p.canteenIngredients.size());
        for (var ing : p.canteenIngredients) {
            buf.writeResourceLocation(ing.itemId());
            buf.writeVarInt(ing.supplyPoints());
            buf.writeVarInt(ing.categoryOrder());
        }
        buf.writeVarInt(p.coreTactics.size());
        for (var ct : p.coreTactics) {
            buf.writeResourceLocation(ct.id());
            buf.writeEnum(ct.category());
            writeUtf(buf, ct.titleKey());
            writeUtf(buf, ct.summaryKey());
            writeUtf(buf, ct.triggerKey());
            writeUtf(buf, ct.descKey());
            buf.writeVarInt(ct.sortOrder());
            buf.writeVarInt(ct.enrollCosts().size());
            for (var cost : ct.enrollCosts()) {
                buf.writeResourceLocation(cost.itemId());
                buf.writeVarInt(cost.count());
            }
            buf.writeVarInt(ct.effects().size());
            for (var eff : ct.effects().entrySet()) {
                writeUtf(buf, eff.getKey());
                buf.writeDouble(eff.getValue());
            }
        }
    }

    private static List<NpcProfileDefinition> decodeNpcProfiles(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "npc_profiles");
        List<NpcProfileDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            String nameKey = readUtf(buf);
            ResourceLocation anchor = buf.readResourceLocation();
            ResourceLocation model = buf.readResourceLocation();
            ResourceLocation tex = buf.readResourceLocation();
            ResourceLocation anim = buf.readResourceLocation();
            int sn = readCount(buf, "npc_greeting_stages");
            List<NpcProfileDefinition.GreetingStage> stages = new ArrayList<>(sn);
            for (int j = 0; j < sn; j++) {
                String sid = readUtf(buf);
                int prio = buf.readVarInt();
                String tk = readUtf(buf);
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
        int n = readCount(buf, "npc_trades");
        List<NpcTradeOffer> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            ResourceLocation profile = buf.readResourceLocation();
            String cat = readUtf(buf);
            String title = readUtf(buf);
            NpcTradeOffer.CurrencyType currency = buf.readEnum(NpcTradeOffer.CurrencyType.class);
            int cost = buf.readVarInt();
            NpcTradeOffer.RewardType rt = buf.readEnum(NpcTradeOffer.RewardType.class);
            ResourceLocation target = buf.readResourceLocation();
            int count = buf.readVarInt();
            int pn = readCount(buf, "blueprint_permits");
            List<ResourceLocation> permits = new ArrayList<>(pn);
            for (int j = 0; j < pn; j++) permits.add(buf.readResourceLocation());
            NpcTradeOffer.LimitType lt = buf.readEnum(NpcTradeOffer.LimitType.class);
            int lc = buf.readVarInt();
            String ex = readUtf(buf);
            int minComm = buf.readVarInt();
            int sort = buf.readVarInt();
            int ecn = readCount(buf, "extra_item_costs");
            List<NpcTradeOffer.ItemCost> extraCosts = new ArrayList<>(ecn);
            for (int j = 0; j < ecn; j++) {
                extraCosts.add(new NpcTradeOffer.ItemCost(buf.readResourceLocation(), buf.readVarInt()));
            }
            list.add(new NpcTradeOffer(id, profile, cat, title, currency, cost, rt, target, count, permits, lt, lc, ex, minComm, sort, extraCosts));
        }
        return List.copyOf(list);
    }

    private static List<NpcCommissionDefinition> decodeNpcCommissions(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "npc_commissions");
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
                    readUtf(buf),
                    readUtf(buf),
                    buf.readBoolean()));
        }
        return List.copyOf(list);
    }

    private static List<NpcBriefingDefinition> decodeNpcBriefings(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "npc_briefings");
        List<NpcBriefingDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            ResourceLocation profile = buf.readResourceLocation();
            String title = readUtf(buf);
            int sn = readCount(buf, "briefing_structures");
            List<ResourceLocation> structs = new ArrayList<>(sn);
            for (int j = 0; j < sn; j++) structs.add(buf.readResourceLocation());
            List<String> sections = readStringList(buf);
            int sort = buf.readVarInt();
            int unlockCost = buf.readVarInt();
            list.add(new NpcBriefingDefinition(id, profile, title, structs, sections, sort, unlockCost));
        }
        return List.copyOf(list);
    }

    private static List<StarterPackDefinition> decodeStarterPacks(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "starter_packs");
        List<StarterPackDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            int on = readCount(buf, "starter_options");
            List<StarterPackDefinition.Option> opts = new ArrayList<>(on);
            for (int j = 0; j < on; j++) {
                String optId = readUtf(buf);
                ResourceLocation shipId = buf.readResourceLocation();
                String nameKey = readUtf(buf);
                String descKey = readUtf(buf);
                boolean enabled = buf.readBoolean();
                float fuel = buf.readFloat();
                int wn = readCount(buf, "starter_weapons");
                List<StarterPackDefinition.EquipmentEntry> weapons = new ArrayList<>(wn);
                for (int k = 0; k < wn; k++) weapons.add(new StarterPackDefinition.EquipmentEntry(buf.readResourceLocation()));
                int en = readCount(buf, "starter_equipment");
                List<StarterPackDefinition.ItemEntry> equip = new ArrayList<>(en);
                for (int k = 0; k < en; k++) equip.add(new StarterPackDefinition.ItemEntry(buf.readResourceLocation(), buf.readVarInt()));
                int an = readCount(buf, "starter_ammo");
                List<StarterPackDefinition.ItemEntry> ammo = new ArrayList<>(an);
                for (int k = 0; k < an; k++) ammo.add(new StarterPackDefinition.ItemEntry(buf.readResourceLocation(), buf.readVarInt()));
                opts.add(new StarterPackDefinition.Option(optId, shipId, nameKey, descKey, enabled, fuel, weapons, equip, ammo));
            }
            list.add(new StarterPackDefinition(id, opts));
        }
        return List.copyOf(list);
    }

    private static List<EngineeringNodeDefinition> decodeEngineeringNodes(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "engineering_nodes");
        List<EngineeringNodeDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            EngineeringBranch branch = buf.readEnum(EngineeringBranch.class);
            int slotIndex = buf.readVarInt();
            String titleKey = readUtf(buf);
            String descKey = readUtf(buf);
            int maxLevel = buf.readVarInt();
            int cn = readCount(buf, "level_costs");
            List<Integer> costs = new ArrayList<>(cn);
            for (int j = 0; j < cn; j++) costs.add(buf.readVarInt());
            int pn = readCount(buf, "prerequisites");
            List<ResourceLocation> prereqs = new ArrayList<>(pn);
            for (int j = 0; j < pn; j++) prereqs.add(buf.readResourceLocation());
            int minTotal = buf.readVarInt();
            int en = readCount(buf, "effects");
            Map<String, List<Double>> effects = new LinkedHashMap<>();
            for (int j = 0; j < en; j++) {
                String ek = readUtf(buf);
                int vn = readCount(buf, "effect_values");
                List<Double> vals = new ArrayList<>(vn);
                for (int k = 0; k < vn; k++) vals.add(buf.readDouble());
                effects.put(ek, vals);
            }
            list.add(new EngineeringNodeDefinition(id, branch, slotIndex, titleKey, descKey,
                    maxLevel, costs, prereqs, minTotal, effects));
        }
        return List.copyOf(list);
    }

    private static List<CanteenCuisineDefinition> decodeCanteenCuisines(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "canteen_cuisines");
        List<CanteenCuisineDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String id = readUtf(buf);
            String titleKey = readUtf(buf);
            String chefNameKey = readUtf(buf);
            ResourceLocation chefShipId = buf.readResourceLocation();
            ResourceLocation skinTex = buf.readResourceLocation();
            String greetingKey = readUtf(buf);
            int sortOrder = buf.readVarInt();
            int dn = readCount(buf, "canteen_dishes");
            List<CanteenCuisineDefinition.Dish> dishes = new ArrayList<>(dn);
            for (int j = 0; j < dn; j++) {
                dishes.add(new CanteenCuisineDefinition.Dish(
                        buf.readResourceLocation(),
                        buf.readResourceLocation(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt()));
            }
            list.add(new CanteenCuisineDefinition(id, titleKey, chefNameKey, chefShipId, skinTex, greetingKey, sortOrder, dishes));
        }
        return List.copyOf(list);
    }

    private static List<CanteenIngredientDefinition> decodeCanteenIngredients(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "canteen_ingredients");
        List<CanteenIngredientDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new CanteenIngredientDefinition(
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    buf.readVarInt()));
        }
        return List.copyOf(list);
    }

    private static List<CoreTacticDefinition> decodeCoreTactics(RegistryFriendlyByteBuf buf) {
        int n = readCount(buf, "core_tactics");
        List<CoreTacticDefinition> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ResourceLocation id = buf.readResourceLocation();
            CoreTacticDefinition.Category cat = buf.readEnum(CoreTacticDefinition.Category.class);
            String titleKey = readUtf(buf);
            String summaryKey = readUtf(buf);
            String triggerKey = readUtf(buf);
            String descKey = readUtf(buf);
            int sortOrder = buf.readVarInt();
            int cn = readCount(buf, "tactic_enroll_costs");
            List<CoreTacticDefinition.ItemCost> costs = new ArrayList<>(cn);
            for (int j = 0; j < cn; j++) {
                costs.add(new CoreTacticDefinition.ItemCost(buf.readResourceLocation(), buf.readVarInt()));
            }
            int en = readCount(buf, "tactic_effects");
            Map<String, Double> effects = new LinkedHashMap<>();
            for (int j = 0; j < en; j++) {
                effects.put(readUtf(buf), buf.readDouble());
            }
            list.add(new CoreTacticDefinition(id, cat, titleKey, summaryKey, triggerKey, descKey, sortOrder, costs, effects));
        }
        return List.copyOf(list);
    }
}
