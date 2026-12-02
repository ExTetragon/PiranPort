package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalMarineWeatheringProcessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册海洋遗迹自定义方块肌理处理器（0.3.0+）。
public final class ModStructureProcessors {
    public static final DeferredRegister<StructureProcessorType<?>> STRUCTURE_PROCESSORS =
            DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, PiranPort.MODID);

    public static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<AbyssalMarineWeatheringProcessor>> ABYSSAL_MARINE_WEATHERING =
            STRUCTURE_PROCESSORS.register("abyssal_marine_weathering",
                    () -> () -> AbyssalMarineWeatheringProcessor.CODEC);

    private ModStructureProcessors() {}

    public static void register(IEventBus bus) {
        STRUCTURE_PROCESSORS.register(bus);
    }
}
