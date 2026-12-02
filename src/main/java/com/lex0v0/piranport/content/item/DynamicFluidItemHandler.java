package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidHandlerItemStack;

// 单槽物品储罐：容量每次动态读取，降容或异常身份后保留超额流体并允许抽出，实际流量按事件汇总记录。
public abstract class DynamicFluidItemHandler extends FluidHandlerItemStack {
    private final ModLog.Event fillEvent, drainEvent;

    protected DynamicFluidItemHandler(ItemStack stack, ModLog.Event fillEvent, ModLog.Event drainEvent) {
        super(ModDataComponents.FLUID_CONTENT, stack, 0);
        this.fillEvent = fillEvent; this.drainEvent = drainEvent;
    }

    protected abstract int dynamicCapacity();

    protected static void checkTank(int tank) { if (tank != 0) throw new IllegalArgumentException("Tank out of range"); }
    @Override public FluidStack getFluidInTank(int tank) { checkTank(tank); return getFluid(); }
    @Override public int getTankCapacity(int tank) { checkTank(tank); return dynamicCapacity(); }
    @Override public boolean isFluidValid(int tank, FluidStack fluid) { checkTank(tank); return canFillFluidType(fluid); }

    @Override public int fill(FluidStack fluid, FluidAction action) {
        capacity = dynamicCapacity();
        // 原生实现以容量减存量计算余量，超额时会得到负数，必须先拒绝。
        int filled = getFluid().getAmount() >= capacity ? 0 : super.fill(fluid, action);
        if (action.execute() && filled > 0) ModLog.aggregate(fillEvent, filled, true);
        return filled;
    }

    @Override public FluidStack drain(int amount, FluidAction action) {
        FluidStack drained = super.drain(amount, action);
        if (action.execute() && !drained.isEmpty()) ModLog.aggregate(drainEvent, drained.getAmount(), true);
        return drained;
    }
}
