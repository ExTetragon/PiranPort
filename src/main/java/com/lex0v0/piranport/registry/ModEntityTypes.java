package com.lex0v0.piranport.registry;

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
import com.lex0v0.piranport.content.entity.combat.AerialBombEntity;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册舰炮炮弹与深水炸弹弹体实体类型。
public final class ModEntityTypes {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, PiranPort.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<NavalShellEntity>> NAVAL_SHELL = ENTITIES.register(
            "naval_shell",
            () -> EntityType.Builder.<NavalShellEntity>of(NavalShellEntity::new, MobCategory.MISC)
                    .sized(0.35F, 0.35F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("piranport:naval_shell"));

    public static final DeferredHolder<EntityType<?>, EntityType<DepthChargeEntity>> DEPTH_CHARGE = ENTITIES.register(
            "depth_charge",
            () -> EntityType.Builder.<DepthChargeEntity>of(DepthChargeEntity::new, MobCategory.MISC)
                    .sized(0.45F, 0.45F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("piranport:depth_charge"));

    public static final DeferredHolder<EntityType<?>, EntityType<AerialBombEntity>> AERIAL_BOMB = ENTITIES.register(
            "aerial_bomb",
            () -> EntityType.Builder.<AerialBombEntity>of(AerialBombEntity::new, MobCategory.MISC)
                    .sized(0.38F, 0.38F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("piranport:aerial_bomb"));

    public static final DeferredHolder<EntityType<?>, EntityType<NavalTorpedoEntity>> NAVAL_TORPEDO = ENTITIES.register(
            "naval_torpedo",
            () -> EntityType.Builder.<NavalTorpedoEntity>of(NavalTorpedoEntity::new, MobCategory.MISC)
                    .sized(0.45F, 0.45F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("piranport:naval_torpedo"));

    public static final DeferredHolder<EntityType<?>, EntityType<NavalMissileEntity>> NAVAL_MISSILE = ENTITIES.register(
            "naval_missile",
            () -> EntityType.Builder.<NavalMissileEntity>of(NavalMissileEntity::new, MobCategory.MISC)
                    .sized(0.45F, 0.45F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("piranport:naval_missile"));

    public static final DeferredHolder<EntityType<?>, EntityType<NavalTargetDummyEntity>> NAVAL_TARGET_DUMMY = ENTITIES.register(
            "naval_target_dummy",
            () -> EntityType.Builder.of(NavalTargetDummyEntity::new, MobCategory.MISC)
                    .sized(1.4F, 1.3F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:naval_target_dummy"));

    public static final DeferredHolder<EntityType<?>, EntityType<AerialTargetDummyEntity>> AERIAL_TARGET_DUMMY = ENTITIES.register(
            "aerial_target_dummy",
            () -> EntityType.Builder.of(AerialTargetDummyEntity::new, MobCategory.MISC)
                    .sized(1.4F, 1.3F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:aerial_target_dummy"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalCruiserEntity>> ABYSSAL_CRUISER = ENTITIES.register(
            "abyssal_cruiser",
            () -> EntityType.Builder.of(AbyssalCruiserEntity::new, MobCategory.MONSTER)
                    .sized(1.0F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:abyssal_cruiser"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalLightCarrierEntity>> ABYSSAL_LIGHT_CARRIER = ENTITIES.register(
            "abyssal_light_carrier",
            () -> EntityType.Builder.of(AbyssalLightCarrierEntity::new, MobCategory.MONSTER)
                    .sized(1.0F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("piranport:abyssal_light_carrier"));

    // 4.2.2 补给站轻型深海编制（0.3.1）
    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalSupplyShipEntity>> ABYSSAL_SUPPLY_SHIP = ENTITIES.register(
            "abyssal_supply_ship",
            () -> EntityType.Builder.of(AbyssalSupplyShipEntity::new, MobCategory.MONSTER)
                    .sized(0.95F, 1.88F)
                    .eyeHeight(1.56F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:abyssal_supply_ship"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalDestroyerEntity>> ABYSSAL_DESTROYER = ENTITIES.register(
            "abyssal_destroyer",
            () -> EntityType.Builder.of(AbyssalDestroyerEntity::new, MobCategory.MONSTER)
                    .sized(0.9F, 1.85F)
                    .eyeHeight(1.54F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:abyssal_destroyer"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalLightCruiserEntity>> ABYSSAL_LIGHT_CRUISER = ENTITIES.register(
            "abyssal_light_cruiser",
            () -> EntityType.Builder.of(AbyssalLightCruiserEntity::new, MobCategory.MONSTER)
                    .sized(0.95F, 1.92F)
                    .eyeHeight(1.60F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:abyssal_light_cruiser"));

    // 4.2.3 前哨站深海战列巡洋舰（0.3.2）
    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalBattlecruiserEntity>> ABYSSAL_BATTLECRUISER = ENTITIES.register(
            "abyssal_battlecruiser",
            () -> EntityType.Builder.of(AbyssalBattlecruiserEntity::new, MobCategory.MONSTER)
                    .sized(1.05F, 2.02F)
                    .eyeHeight(1.68F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("piranport:abyssal_battlecruiser"));

    // 4.2.4 深海基地主力编制与要塞固定炮台（0.3.3）
    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalSubmarineEntity>> ABYSSAL_SUBMARINE = ENTITIES.register(
            "abyssal_submarine",
            () -> EntityType.Builder.of(AbyssalSubmarineEntity::new, MobCategory.MONSTER)
                    .sized(0.92F, 1.75F)
                    .eyeHeight(1.42F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:abyssal_submarine"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalBattleshipEntity>> ABYSSAL_BATTLESHIP = ENTITIES.register(
            "abyssal_battleship",
            () -> EntityType.Builder.of(AbyssalBattleshipEntity::new, MobCategory.MONSTER)
                    .sized(1.15F, 2.15F)
                    .eyeHeight(1.78F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("piranport:abyssal_battleship"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalCarrierEntity>> ABYSSAL_CARRIER = ENTITIES.register(
            "abyssal_carrier",
            () -> EntityType.Builder.of(AbyssalCarrierEntity::new, MobCategory.MONSTER)
                    .sized(1.10F, 2.08F)
                    .eyeHeight(1.72F)
                    .clientTrackingRange(14)
                    .updateInterval(2)
                    .build("piranport:abyssal_carrier"));

    public static final DeferredHolder<EntityType<?>, EntityType<AbyssalFortressTurretEntity>> ABYSSAL_FORTRESS_TURRET = ENTITIES.register(
            "abyssal_fortress_turret",
            () -> EntityType.Builder.of(AbyssalFortressTurretEntity::new, MobCategory.MONSTER)
                    .sized(1.55F, 1.85F)
                    .eyeHeight(1.45F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("piranport:abyssal_fortress_turret"));

    // 4.3.3 深海决战主岛首期 3 阶段区域 Boss「帕奇娜」（显式 1.3×2.5 碰撞箱）
    public static final DeferredHolder<EntityType<?>, EntityType<com.lex0v0.piranport.content.entity.abyssal.AbyssalDecisiveBossEntity>> ABYSSAL_DECISIVE_BOSS = ENTITIES.register(
            "abyssal_decisive_boss",
            () -> EntityType.Builder.of(com.lex0v0.piranport.content.entity.abyssal.AbyssalDecisiveBossEntity::new, MobCategory.MONSTER)
                    .sized(1.3F, 2.5F)
                    .eyeHeight(2.10F)
                    .clientTrackingRange(16)
                    .updateInterval(2)
                    .build("piranport:abyssal_decisive_boss"));

    public static final DeferredHolder<EntityType<?>, EntityType<NavalAircraftEntity>> NAVAL_AIRCRAFT = ENTITIES.register(
            "naval_aircraft",
            () -> EntityType.Builder.<NavalAircraftEntity>of(NavalAircraftEntity::new, MobCategory.MISC)
                    .sized(1.3F, 0.8F)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build("piranport:naval_aircraft"));

    // 4.1.1 港务官「艾拉」派生不落盘实体（0.6×1.95 村民标准碰撞箱，支持穿过单格门与走廊）
    public static final DeferredHolder<EntityType<?>, EntityType<com.lex0v0.piranport.content.entity.npc.PortEllaEntity>> PORT_ELLA = ENTITIES.register(
            "port_ella",
            () -> EntityType.Builder.of(com.lex0v0.piranport.content.entity.npc.PortEllaEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:port_ella"));

    // 4.1.2 工程局首席技师「夕张」派生不落盘实体（0.6×1.95 村民标准碰撞箱）
    public static final DeferredHolder<EntityType<?>, EntityType<com.lex0v0.piranport.content.entity.npc.PortYubariEntity>> PORT_YUBARI = ENTITIES.register(
            "port_yubari",
            () -> EntityType.Builder.of(com.lex0v0.piranport.content.entity.npc.PortYubariEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:port_yubari"));

    // 4.1.3 提督府秘书舰身份投影与港区餐厅五菜系舰娘主厨派生不落盘实体（0.6×1.95 村民标准碰撞箱）
    public static final DeferredHolder<EntityType<?>, EntityType<com.lex0v0.piranport.content.entity.npc.PortSecretaryEntity>> PORT_SECRETARY = ENTITIES.register(
            "port_secretary",
            () -> EntityType.Builder.of(com.lex0v0.piranport.content.entity.npc.PortSecretaryEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:port_secretary"));

    public static final DeferredHolder<EntityType<?>, EntityType<com.lex0v0.piranport.content.entity.npc.PortCanteenChefEntity>> PORT_CANTEEN_CHEF = ENTITIES.register(
            "port_canteen_chef",
            () -> EntityType.Builder.of(com.lex0v0.piranport.content.entity.npc.PortCanteenChefEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:port_canteen_chef"));

    // 4.1.4 港区学院教官「胜利号」派生不落盘实体（0.6×1.95 村民标准碰撞箱）
    public static final DeferredHolder<EntityType<?>, EntityType<com.lex0v0.piranport.content.entity.npc.PortVictoryEntity>> PORT_VICTORY = ENTITIES.register(
            "port_victory",
            () -> EntityType.Builder.of(com.lex0v0.piranport.content.entity.npc.PortVictoryEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("piranport:port_victory"));

    private ModEntityTypes() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }
}
