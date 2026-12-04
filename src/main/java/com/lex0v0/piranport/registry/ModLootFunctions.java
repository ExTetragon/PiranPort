package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.loot.SetAircraftFuelFunction;
import com.lex0v0.piranport.content.loot.SetRandomRiggingCoreFunction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册模组自定义战利品函数（0.3.2 起用于为前哨站/深海基地箱中舰载机预装随机余油）。
public final class ModLootFunctions {
    public static final DeferredRegister<LootItemFunctionType<?>> LOOT_FUNCTIONS =
            DeferredRegister.create(Registries.LOOT_FUNCTION_TYPE, PiranPort.MODID);

    public static final DeferredHolder<LootItemFunctionType<?>, LootItemFunctionType<SetAircraftFuelFunction>> SET_AIRCRAFT_FUEL =
            LOOT_FUNCTIONS.register("set_aircraft_fuel", () -> new LootItemFunctionType<>(SetAircraftFuelFunction.CODEC));
    public static final DeferredHolder<LootItemFunctionType<?>, LootItemFunctionType<SetRandomRiggingCoreFunction>> SET_RANDOM_RIGGING_CORE =
            LOOT_FUNCTIONS.register("set_random_rigging_core", () -> new LootItemFunctionType<>(SetRandomRiggingCoreFunction.CODEC));

    private ModLootFunctions() {}

    public static void register(IEventBus bus) {
        LOOT_FUNCTIONS.register(bus);
    }
}
