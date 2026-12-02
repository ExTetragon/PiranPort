package com.lex0v0.piranport.content.item.equipment;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.content.item.DynamicFluidItemHandler;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.registry.ModFluids;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

// 飞机储油与核心复用不可变流体组件；异常身份和超额流体仍可抽取。
public final class AircraftFluidHandler extends DynamicFluidItemHandler {
    public AircraftFluidHandler(ItemStack stack) { super(stack, ModLog.Event.AIRCRAFT_FILL, ModLog.Event.AIRCRAFT_DRAIN); }
    @Override protected int dynamicCapacity() { return EquipmentRules.fuelCapacity(container); }
    @Override public FluidStack getFluid() {
        return container.getItem() instanceof EquipmentItem item && item.category().group() == EquipmentCategory.Group.AIRCRAFT
                ? super.getFluid() : FluidStack.EMPTY;
    }
    @Override public boolean canFillFluidType(FluidStack fluid) {
        return EquipmentRules.definition(container).filter(value -> value.category().group() == EquipmentCategory.Group.AIRCRAFT).isPresent()
                && fluid.is(ModFluids.FUEL_OIL.get());
    }
}
