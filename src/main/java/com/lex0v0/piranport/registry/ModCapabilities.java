package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.item.DynamicFluidItemHandler;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.util.ModLog;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

// 为燃料桶与舰装核心暴露存储能力（由 PiranPort 在 Mod 总线显式注册）。
public final class ModCapabilities {
    private ModCapabilities() {
    }

    @SubscribeEvent
    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.AMMUNITION_FACTORY.get(), (entity, side) -> entity.items(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.FUEL_BARREL.get(),
                (blockEntity, side) -> blockEntity.getFluidHandler(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.SHIPYARD.get(), (entity, side) -> entity.fluid(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.SHIPYARD.get(), (entity, side) -> entity.items(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.DEVELOPMENT_FACTORY.get(), (entity, side) -> entity.fluid(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.DEVELOPMENT_FACTORY.get(), (entity, side) -> entity.items(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.OIL_REFINERY.get(), (entity, side) -> entity.fluid(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.EXPEDITION_DESK.get(), (entity, side) -> entity.fluid(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.EXPEDITION_DESK.get(), (entity, side) -> entity.items(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.PORT_REFINERY.get(), (entity, side) -> entity.fluid(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.PORT_REFINERY.get(), (entity, side) -> entity.items(side));
        event.registerItem(Capabilities.ItemHandler.ITEM, (stack, context) -> RiggingCoreRules.inventory(stack), ModItems.RIGGING_CORE.get());
        event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> RiggingCoreRules.fuel(stack), ModItems.RIGGING_CORE.get());
        event.registerItem(Capabilities.FluidHandler.ITEM,
                (stack, context) -> new DynamicFluidItemHandler(stack, ModLog.Event.BARREL_ITEM_FILL,
                        ModLog.Event.BARREL_ITEM_DRAIN, s -> Config.FUEL_BARREL_CAPACITY.get()),
                ModItems.FUEL_BARREL_ITEM.get());
        for (var category : com.lex0v0.piranport.domain.equipment.EquipmentCategory.values()) {
            if (category.group() == com.lex0v0.piranport.domain.equipment.EquipmentCategory.Group.AIRCRAFT)
                event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> com.lex0v0.piranport.content.item.equipment.EquipmentRules.fuel(stack), ModItems.equipment(category));
        }
    }
}
