package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalCompanionPlacement;
import com.lex0v0.piranport.content.worldgen.structure.ConfigurableSpreadPlacement;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册零 Mixin 可配置密度结构放置器类型（4.4 M3）。
public final class ModStructurePlacementTypes {
    public static final DeferredRegister<StructurePlacementType<?>> PLACEMENT_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, PiranPort.MODID);

    public static final DeferredHolder<StructurePlacementType<?>, StructurePlacementType<ConfigurableSpreadPlacement>> CONFIGURABLE_SPREAD =
            PLACEMENT_TYPES.register("configurable_spread", () -> () -> ConfigurableSpreadPlacement.CODEC);

    public static final DeferredHolder<StructurePlacementType<?>, StructurePlacementType<AbyssalCompanionPlacement>> ABYSSAL_COMPANION =
            PLACEMENT_TYPES.register("abyssal_companion", () -> () -> AbyssalCompanionPlacement.CODEC);

    private ModStructurePlacementTypes() {}

    public static void register(IEventBus bus) {
        PLACEMENT_TYPES.register(bus);
    }
}
