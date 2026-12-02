package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.content.item.DynamicFluidItemHandler;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.registry.ModFluids;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

// 只灌入燃油，动态读取容量，异常身份和降容超额流体仍能抽取。
public final class RiggingFluidHandler extends DynamicFluidItemHandler {
    public RiggingFluidHandler(ItemStack core) { super(core, ModLog.Event.CORE_FILL, ModLog.Event.CORE_DRAIN); }
    @Override protected int dynamicCapacity() { return RiggingCoreRules.fuelCapacity(container); }
    @Override public FluidStack getFluid() { return RiggingCoreRules.isCore(container) ? super.getFluid() : FluidStack.EMPTY; }
    @Override public boolean canFillFluidType(FluidStack fluid) {
        return RiggingCoreRules.status(container) == RiggingCoreRules.IdentityStatus.VALID && fluid.is(ModFluids.FUEL_OIL.get());
    }
}
