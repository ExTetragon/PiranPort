package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.food.FoodBonusData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

// 注册 NeoForge DataMap（由 PiranPort 在 Mod 总线显式注册，支持数据包与跨模组物品标签扩展并自动同步客户端）。
public final class ModDataMaps {
    public static final DataMapType<Item, FoodBonusData> FOOD_EFFECTS = DataMapType.builder(
                    ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "food_effects"),
                    Registries.ITEM,
                    FoodBonusData.CODEC)
            .synced(FoodBonusData.CODEC, true)
            .build();

    private ModDataMaps() {}

    @SubscribeEvent
    public static void registerDataMaps(RegisterDataMapTypesEvent event) {
        event.register(FOOD_EFFECTS);
    }
}
