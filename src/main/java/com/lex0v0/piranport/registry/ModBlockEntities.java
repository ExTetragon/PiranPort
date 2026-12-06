package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.blockentity.ShipyardBlockEntity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册燃料桶等方块实体类型。
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, PiranPort.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FuelBarrelBlockEntity>> FUEL_BARREL =
            BLOCK_ENTITIES.register("fuel_barrel", () -> BlockEntityType.Builder
                    .of(FuelBarrelBlockEntity::new, ModBlocks.FUEL_BARREL.get())
                    .build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShipyardBlockEntity>> SHIPYARD =
            BLOCK_ENTITIES.register("shipyard", () -> BlockEntityType.Builder.of(ShipyardBlockEntity::new, ModBlocks.SHIPYARD.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.DevelopmentFactoryBlockEntity>> DEVELOPMENT_FACTORY =
            BLOCK_ENTITIES.register("development_factory", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.DevelopmentFactoryBlockEntity::new, ModBlocks.DEVELOPMENT_FACTORY.get()).build(null));

    private ModBlockEntities() {
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity>> AMMUNITION_FACTORY =
            BLOCK_ENTITIES.register("ammunition_factory", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity::new, ModBlocks.AMMUNITION_FACTORY.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity>> TARGET_BEACON =
            BLOCK_ENTITIES.register("target_beacon", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity::new, ModBlocks.TARGET_BEACON.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity>> ADMIRALTY =
            BLOCK_ENTITIES.register("admiralty", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity::new, ModBlocks.ADMIRALTY.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.HarborShopBlockEntity>> HARBOR_SHOP =
            BLOCK_ENTITIES.register("harbor_shop", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.HarborShopBlockEntity::new, ModBlocks.HARBOR_SHOP.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity>> HARBOR_CANTEEN =
            BLOCK_ENTITIES.register("harbor_canteen", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity::new, ModBlocks.HARBOR_CANTEEN.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.EngineeringBureauBlockEntity>> ENGINEERING_BUREAU =
            BLOCK_ENTITIES.register("engineering_bureau", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.EngineeringBureauBlockEntity::new, ModBlocks.ENGINEERING_BUREAU.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.HarborAcademyBlockEntity>> HARBOR_ACADEMY =
            BLOCK_ENTITIES.register("harbor_academy", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.HarborAcademyBlockEntity::new, ModBlocks.HARBOR_ACADEMY.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity>> CAMPAIGN_COMMAND_BUOY =
            BLOCK_ENTITIES.register("campaign_command_buoy", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity::new, ModBlocks.CAMPAIGN_COMMAND_BUOY.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity>> DECISIVE_COMMAND_BEACON =
            BLOCK_ENTITIES.register("decisive_command_beacon", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity::new, ModBlocks.DECISIVE_COMMAND_BEACON.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity>> OIL_REFINERY =
            BLOCK_ENTITIES.register("oil_refinery", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity::new, ModBlocks.OIL_REFINERY.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity>> EXPEDITION_DESK =
            BLOCK_ENTITIES.register("expedition_desk", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity::new, ModBlocks.EXPEDITION_DESK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity>> PORT_REFINERY =
            BLOCK_ENTITIES.register("port_refinery", () -> BlockEntityType.Builder.of(com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity::new, ModBlocks.PORT_REFINERY.get()).build(null));

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
    }
}
