package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipClientVisualSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 服务端向客户端全量同步数据化核心目录（通过 RecordStreamCodec 紧凑二进制编码，零 NBT 且分配前严格限长）。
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
            RecordStreamCodec.of(DataCatalogSyncPayload.class, MAX_LIST_SIZE, MAX_STRING_LENGTH);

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
    public Type<DataCatalogSyncPayload> type() {
        return TYPE;
    }
}
