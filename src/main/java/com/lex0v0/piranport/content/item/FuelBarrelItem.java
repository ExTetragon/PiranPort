package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;

// 通过放置前的数据组件流程恢复桶内流体，并提供液位分档与悬浮储量提示。
public class FuelBarrelItem extends BlockItem {
    public static final int BUCKET_MB = 1_000;

    public FuelBarrelItem(Block block, Properties properties) {
        super(block, properties);
    }

    // 计算深海意志维度奖励储油桶的预装燃油量：取容量上限的 1/4–1/2 并约化到整桶（1000 mB 倍数）。
    public static int rollAbyssalRewardFuelMb(int capacityMb, double roll01) {
        int cap = Math.max(1, capacityMb);
        double u = Math.clamp(Double.isFinite(roll01) ? roll01 : 0.0, 0.0, 1.0 - 1.0E-12);
        if (cap >= BUCKET_MB) {
            int capBuckets = cap / BUCKET_MB;
            int minBuckets = Math.max(1, (int) Math.ceil(cap / 4_000.0));
            int maxBuckets = Math.max(minBuckets, Math.min(capBuckets, cap / 2_000));
            int picked = minBuckets + (int) Math.floor(u * (maxBuckets - minBuckets + 1));
            return Math.min(cap, picked * BUCKET_MB);
        }
        int minMb = Math.max(1, (int) Math.ceil(cap * 0.25));
        int maxMb = Math.max(minMb, (int) Math.floor(cap * 0.50));
        return minMb + (int) Math.floor(u * (maxMb - minMb + 1));
    }

    public static ItemStack createAbyssalRewardFuelBarrel(RandomSource rng) {
        int amount = rollAbyssalRewardFuelMb(Config.FUEL_BARREL_CAPACITY.get(), rng.nextDouble());
        ItemStack stack = new ItemStack(ModItems.FUEL_BARREL_ITEM.get(), 1);
        stack.set(ModDataComponents.FLUID_CONTENT.get(),
                SimpleFluidContent.copyOf(new FluidStack(ModFluids.FUEL_OIL.get(), amount)));
        return stack;
    }

    public static float fillTier(ItemStack stack) {
        SimpleFluidContent content = stack.get(ModDataComponents.FLUID_CONTENT.get());
        if (content == null || content.isEmpty()) return 0.0F;
        int amount = content.getAmount();
        if (amount <= 0) return 0.0F;
        int capacity = Math.max(1, Config.FUEL_BARREL_CAPACITY.get());
        double ratio = (double) amount / capacity;
        if (ratio <= 0.25) return 0.25F;
        if (ratio <= 0.50) return 0.50F;
        if (ratio <= 0.75) return 0.75F;
        return 1.0F;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        SimpleFluidContent content = stack.get(ModDataComponents.FLUID_CONTENT.get());
        int capacity = Config.FUEL_BARREL_CAPACITY.get();
        if (content == null || content.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.piranport.fuel_barrel.empty", String.format(java.util.Locale.ROOT, "%,d", capacity))
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        FluidStack fluid = content.copy();
        tooltip.add(Component.translatable("tooltip.piranport.fuel_barrel.stored",
                fluid.getHoverName(), String.format(java.util.Locale.ROOT, "%,d", fluid.getAmount()),
                String.format(java.util.Locale.ROOT, "%,d", capacity)).withStyle(ChatFormatting.AQUA));
    }
}
