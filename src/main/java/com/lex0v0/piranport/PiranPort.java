package com.lex0v0.piranport;

import com.lex0v0.piranport.data.gen.ModDataGenerators;
import com.lex0v0.piranport.event.AbyssalEvents;
import com.lex0v0.piranport.network.AmmunitionFactoryNetworking;
import com.lex0v0.piranport.network.DataCatalogNetworking;
import com.lex0v0.piranport.network.ManufacturingNetworking;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.RiggingMenuNetworking;
import com.lex0v0.piranport.network.SeaChartNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModCapabilities;
import com.lex0v0.piranport.registry.ModCreativeTabs;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModDataMaps;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModFeatures;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModLootFunctions;
import com.lex0v0.piranport.registry.ModMobEffects;
import com.lex0v0.piranport.registry.ModPoiTypes;
import com.lex0v0.piranport.registry.ModRecipeSerializers;
import com.lex0v0.piranport.registry.ModItemPredicates;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import com.lex0v0.piranport.registry.ModMenus;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import com.lex0v0.piranport.registry.ModStructurePlacementTypes;
import com.lex0v0.piranport.registry.ModStructureProcessors;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.lex0v0.piranport.util.ModLog;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

// 挂接模组注册、公共配置和生命周期事件。
@Mod(PiranPort.MODID)
public class PiranPort {
    // 模组命名空间，与元数据保持一致。
    public static final String MODID = "piranport";

    public PiranPort(IEventBus modEventBus, ModContainer modContainer) {
        // 按依赖顺序挂接注册器，流体先于方块和桶物品。
        ModFluids.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModPoiTypes.register(modEventBus);
        ModDataComponents.register(modEventBus);
        ModAttachments.register(modEventBus);
        ModEntityTypes.register(modEventBus);
        ModMobEffects.register(modEventBus);
        ModFeatures.register(modEventBus);
        ModStructureProcessors.register(modEventBus);
        ModStructurePieceTypes.register(modEventBus);
        ModStructurePlacementTypes.register(modEventBus);
        ModStructureTypes.register(modEventBus);
        ModLootFunctions.register(modEventBus);
        ModItems.register(modEventBus);
        ModRecipeSerializers.register(modEventBus);
        ModRecipeTypes.register(modEventBus);
        ModMenus.register(modEventBus);
        ModSounds.register(modEventBus);
        ModItemPredicates.register(modEventBus);
        ModCreativeTabs.register(modEventBus);

        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        // 显式注册全部 Mod 总线监听器，兼容 NeoForge 21.1.0–21.1.259+ 全系版本（旧版 @EventBusSubscriber 默认仅挂 Game 总线）。
        modEventBus.register(ModCapabilities.class);
        modEventBus.register(ModDataMaps.class);
        modEventBus.register(ModDataGenerators.class);
        modEventBus.register(AbyssalEvents.class);
        modEventBus.register(AmmunitionFactoryNetworking.class);
        modEventBus.register(DataCatalogNetworking.class);
        modEventBus.addListener(com.lex0v0.piranport.network.LootPreviewNetworking::onConfigReload);
        modEventBus.register(ManufacturingNetworking.class);
        modEventBus.register(com.lex0v0.piranport.network.NpcNetworking.class);
        modEventBus.register(com.lex0v0.piranport.network.ExpeditionNetworking.class);
        modEventBus.register(RiggingMenuNetworking.class);
        modEventBus.register(SeaChartNetworking.class);
        modEventBus.addListener(PlayerRiggingNetworking::register);
        modEventBus.addListener(com.lex0v0.piranport.content.harbor.HarborChunkLoadManager::registerTicketControllers);
        modEventBus.addListener(com.lex0v0.piranport.content.harbor.HarborChunkLoadManager::onConfigReload);

        ModLog.register(modEventBus, modContainer);
    }
}
