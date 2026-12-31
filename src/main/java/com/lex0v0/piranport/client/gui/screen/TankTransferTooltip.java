package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE;

final class TankTransferTooltip {
    private TankTransferTooltip() {}

    static void fuel(List<Component> lines, ItemStack carried, int amount, int capacity, boolean canDrain) {
        fuel(lines, carried, new FluidStack(ModFluids.FUEL_OIL.get(), amount), capacity, canDrain);
    }

    static void fuel(List<Component> lines, ItemStack carried, FluidStack stored, int capacity, boolean canDrain) {
        var tank = new FluidTank(capacity, stack -> stack.is(ModFluids.FUEL_OIL.get()));
        tank.setFluid(stored);
        append(lines, carried, tank, true, canDrain);
    }

    static void crude(List<Component> lines, ItemStack carried, int amount, int capacity) {
        var tank = new FluidTank(capacity, stack -> stack.is(ModFluids.CRUDE_OIL.get()));
        tank.setFluid(new FluidStack(ModFluids.CRUDE_OIL.get(), amount));
        append(lines, carried, tank, false, true);
    }

    private static void append(List<Component> lines, ItemStack carried, FluidTank tank, boolean fuel, boolean canDrain) {
        if (carried.isEmpty()) {
            lines.add(Component.translatable(fuel ? "gui.piranport.rigging.fuel_tooltip.container"
                    : "gui.piranport.expedition_desk.crude_container").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (EquipmentRules.isAircraft(carried)) {
            lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.aircraft_blocked").withStyle(ChatFormatting.GOLD));
            return;
        }
        var container = FluidUtil.getFluidHandler(carried.copyWithCount(1)).orElse(null);
        var player = Minecraft.getInstance().player;
        boolean creative = fuel && player != null && player.hasInfiniteMaterials();
        boolean topUp = creative && Screen.hasShiftDown();
        int inject = fuel && container != null ? injection(tank, container, creative, topUp) : 0;
        int drain = container == null ? 0 : FluidUtil.tryFluidTransfer(container, tank, Integer.MAX_VALUE, false).getAmount();
        if (inject > 0) {
            lines.add(Component.translatable(topUp ? "gui.piranport.rigging.fuel_tooltip.creative_fill"
                    : "gui.piranport.rigging.fuel_tooltip.left_fill", number(inject)).withStyle(ChatFormatting.GRAY));
        }
        if (drain > 0 && canDrain) {
            lines.add(Component.translatable(fuel ? "gui.piranport.rigging.fuel_tooltip.right_drain"
                    : "gui.piranport.expedition_desk.crude_drain", number(drain)).withStyle(ChatFormatting.GRAY));
        } else if (drain > 0 && inject == 0) {
            lines.add(Component.translatable("gui.piranport.rigging.fuel_tooltip.drain_locked").withStyle(ChatFormatting.GOLD));
        } else if (inject == 0) {
            lines.add(Component.translatable(fuel ? "gui.piranport.rigging.fuel_tooltip.unavailable"
                    : "gui.piranport.expedition_desk.crude_unavailable").withStyle(ChatFormatting.GRAY));
        }
    }

    private static int injection(FluidTank tank, IFluidHandler container, boolean creative, boolean topUp) {
        if (creative) {
            FluidStack contained = container.drain(Integer.MAX_VALUE, SIMULATE);
            if (contained.isEmpty() || !tank.isFluidValid(contained)) return 0;
            int missing = tank.getCapacity() - tank.getFluidAmount();
            return tank.fill(new FluidStack(contained.getFluid(), topUp ? missing : Math.min(missing, contained.getAmount())), SIMULATE);
        }
        // FluidUtil 只按接收端余量截短模拟值，标准桶可能拒绝倒出不足一桶的量。
        FluidStack proposed = FluidUtil.tryFluidTransfer(tank, container, Integer.MAX_VALUE, false);
        return proposed.isEmpty() ? 0 : container.drain(proposed, SIMULATE).getAmount();
    }

    static String number(int amount) {
        return String.format(Locale.ROOT, "%,d", amount);
    }
}
