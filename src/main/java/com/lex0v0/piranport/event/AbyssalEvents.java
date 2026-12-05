package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalBattlecruiserEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalBattleshipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalCarrierEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalCruiserEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalDestroyerEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalLightCarrierEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalLightCruiserEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSubmarineEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSupplyShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;

// 注册演习标靶与原型深海重巡的基础属性及自然生成位置校验规则（由 PiranPort 在 Mod 总线显式注册）。
public final class AbyssalEvents {
    private AbyssalEvents() {}

    @SubscribeEvent
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntityTypes.NAVAL_TARGET_DUMMY.get(), NavalTargetDummyEntity.createAttributes().build());
        event.put(ModEntityTypes.AERIAL_TARGET_DUMMY.get(), AerialTargetDummyEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_CRUISER.get(), AbyssalCruiserEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get(), AbyssalLightCarrierEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get(), AbyssalSupplyShipEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_DESTROYER.get(), AbyssalDestroyerEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get(), AbyssalLightCruiserEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_BATTLECRUISER.get(), AbyssalBattlecruiserEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_SUBMARINE.get(), AbyssalSubmarineEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_BATTLESHIP.get(), AbyssalBattleshipEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_CARRIER.get(), AbyssalCarrierEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get(), AbyssalFortressTurretEntity.createAttributes().build());
        event.put(ModEntityTypes.ABYSSAL_DECISIVE_BOSS.get(),
                com.lex0v0.piranport.content.entity.abyssal.AbyssalDecisiveBossEntity.createAttributes().build());
        event.put(ModEntityTypes.PORT_ELLA.get(), com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity.createPortNpcAttributes().build());
        event.put(ModEntityTypes.PORT_YUBARI.get(), com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity.createPortNpcAttributes().build());
        event.put(ModEntityTypes.PORT_SECRETARY.get(), com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity.createPortNpcAttributes().build());
        event.put(ModEntityTypes.PORT_CANTEEN_CHEF.get(), com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity.createPortNpcAttributes().build());
        event.put(ModEntityTypes.PORT_VICTORY.get(), com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity.createPortNpcAttributes().build());
    }

    @SubscribeEvent
    public static void registerSpawnPlacements(RegisterSpawnPlacementsEvent event) {
        event.register(
                ModEntityTypes.ABYSSAL_CRUISER.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalCruiserEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalLightCarrierEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalSupplyShipEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_DESTROYER.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalDestroyerEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalLightCruiserEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_BATTLECRUISER.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalBattlecruiserEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_SUBMARINE.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalSubmarineEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_BATTLESHIP.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalBattleshipEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(
                ModEntityTypes.ABYSSAL_CARRIER.get(),
                SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                AbyssalCarrierEntity::checkNaturalSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }
}
