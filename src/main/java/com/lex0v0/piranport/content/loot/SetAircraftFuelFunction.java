package com.lex0v0.piranport.content.loot;

import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModLootFunctions;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;

// 0.3.2 战利品函数：按机内油箱容量比例区间为箱中舰载机预装随机燃油（默认按 50 mB 档位规整）。
public final class SetAircraftFuelFunction extends LootItemConditionalFunction {
    public static final MapCodec<SetAircraftFuelFunction> CODEC = RecordCodecBuilder.mapCodec(instance ->
            commonFields(instance).and(instance.group(
                    Codec.FLOAT.fieldOf("min_ratio").forGetter(f -> f.minRatio),
                    Codec.FLOAT.fieldOf("max_ratio").forGetter(f -> f.maxRatio)
            )).apply(instance, SetAircraftFuelFunction::new));

    private final float minRatio;
    private final float maxRatio;

    private SetAircraftFuelFunction(List<LootItemCondition> predicates, float minRatio, float maxRatio) {
        super(predicates);
        this.minRatio = Math.clamp(minRatio, 0.0F, 1.0F);
        this.maxRatio = Math.clamp(Math.max(this.minRatio, maxRatio), 0.0F, 1.0F);
    }

    @Override
    public LootItemFunctionType<? extends LootItemConditionalFunction> getType() {
        return ModLootFunctions.SET_AIRCRAFT_FUEL.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        int cap = EquipmentRules.fuelCapacity(stack);
        if (cap <= 0 || !EquipmentRules.isAircraft(stack)) {
            return stack;
        }
        float ratio = minRatio + context.getRandom().nextFloat() * (maxRatio - minRatio);
        setFuel(stack, fuelAmount(cap, ratio));
        return stack;
    }

    static void setFuel(ItemStack stack, int amount) {
        stack.set(ModDataComponents.FLUID_CONTENT.get(),
                SimpleFluidContent.copyOf(new FluidStack(ModFluids.FUEL_OIL.get(), amount)));
    }

    static int fuelAmount(int cap, float ratio) {
        int rawMb = Math.round(cap * ratio);
        return Math.clamp(((rawMb + 25) / 50) * 50, Math.min(cap, 50), cap);
    }
}
