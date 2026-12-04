package com.lex0v0.piranport.content.blockentity.manufacturing;

import com.lex0v0.piranport.content.recipe.ManufacturingRecipe;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

// 保存开工快照和原始弹药，不重新读取配方估算退款。
public final class ManufacturingJob<R extends ManufacturingRecipe> {
    public final UUID id;
    public final R recipe;
    public final ItemStack blueprint;
    public final List<ItemStack> ammunition;
    public final FluidStack fuel;
    public final int totalTicks;
    private int elapsed;

    public ManufacturingJob(R recipe, ItemStack blueprint, List<ItemStack> ammunition, FluidStack fuel) {
        this(UUID.randomUUID(), recipe, blueprint, ammunition, fuel, 0, recipe.ticks());
    }

    public ManufacturingJob(R recipe, ItemStack blueprint, List<ItemStack> ammunition, FluidStack fuel, int totalTicks) {
        this(UUID.randomUUID(), recipe, blueprint, ammunition, fuel, 0, totalTicks);
    }

    private ManufacturingJob(UUID id, R recipe, ItemStack blueprint, List<ItemStack> ammunition, FluidStack fuel, int elapsed, int totalTicks) {
        this.id = id; this.recipe = recipe; this.blueprint = blueprint.copyWithCount(1);
        this.ammunition = ammunition.stream().map(ItemStack::copy).toList(); this.fuel = fuel.copy();
        this.totalTicks = Math.max(1, totalTicks);
        this.elapsed = Math.clamp(elapsed, 0, this.totalTicks);
    }

    public int elapsed() { return elapsed; }
    public int totalTicks() { return totalTicks; }
    public void tick() { if (elapsed < totalTicks) elapsed++; }
    public boolean finished() { return elapsed >= totalTicks; }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Job", id); recipe.writeSnapshot(tag);
        tag.putInt("Elapsed", elapsed);
        if (totalTicks != recipe.ticks()) tag.putInt("TotalTicks", totalTicks);
        tag.put("Blueprint", blueprint.saveOptional(registries));
        tag.put("Fuel", fuel.saveOptional(registries));
        ListTag spent = new ListTag();
        for (ItemStack stack : ammunition) spent.add(stack.saveOptional(registries));
        tag.put("SpentAmmo", spent); return tag;
    }

    public static <R extends ManufacturingRecipe> ManufacturingJob<R> load(CompoundTag tag, HolderLookup.Provider registries, Function<CompoundTag, R> recipes) {
        if (!tag.hasUUID("Job")) return null;
        R recipe = recipes.apply(tag);
        if (recipe == null) return null;
        List<ItemStack> spent = tag.getList("SpentAmmo", Tag.TAG_COMPOUND).stream()
                .map(entry -> ItemStack.parseOptional(registries, (CompoundTag) entry)).filter(stack -> !stack.isEmpty()).toList();
        int totalTicks = tag.contains("TotalTicks", Tag.TAG_INT) ? Math.max(1, tag.getInt("TotalTicks")) : recipe.ticks();
        return new ManufacturingJob<>(tag.getUUID("Job"), recipe, ItemStack.parseOptional(registries, tag.getCompound("Blueprint")),
                spent, FluidStack.parseOptional(registries, tag.getCompound("Fuel")), tag.getInt("Elapsed"), totalTicks);
    }
}
