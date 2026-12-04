package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册自定义兴趣点（POI），由 PiranPort 构造器显式挂接（遵守 ArchUnit R8，零 Mixin）。
public final class ModPoiTypes {
    public static final DeferredRegister<PoiType> POI_TYPES =
            DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, PiranPort.MODID);

    public static final DeferredHolder<PoiType, PoiType> ABYSSAL_PORTAL = POI_TYPES.register(
            "abyssal_portal",
            () -> new PoiType(
                    Set.copyOf(ModBlocks.ABYSSAL_PORTAL.get().getStateDefinition().getPossibleStates()),
                    0,
                    1));

    private ModPoiTypes() {}

    public static void register(IEventBus modEventBus) {
        POI_TYPES.register(modEventBus);
    }
}
