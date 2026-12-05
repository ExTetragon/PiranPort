package com.lex0v0.piranport.content.recipe;

import com.lex0v0.piranport.content.item.AdmiraltyTerminalItem;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

// 提督终端 + 跨维中继核心无序升级配方：原样保留既有 ADMIRALTY_LINK，并写入独立跨维组件 TERMINAL_CROSS_DIMENSIONAL=true。
public final class CrossDimensionalTerminalRecipe extends CustomRecipe {
    public CrossDimensionalTerminalRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !findUpgradeTarget(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack terminal = findUpgradeTarget(input);
        if (terminal.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack upgraded = terminal.copyWithCount(1);
        upgraded.set(ModDataComponents.TERMINAL_CROSS_DIMENSIONAL.get(), Boolean.TRUE);
        return upgraded;
    }

    private static ItemStack findUpgradeTarget(CraftingInput input) {
        ItemStack terminal = ItemStack.EMPTY;
        int relayCores = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.is(ModItems.ADMIRALTY_TERMINAL.get())) {
                if (!terminal.isEmpty() || AdmiraltyTerminalItem.isCrossDimensional(stack)) {
                    return ItemStack.EMPTY;
                }
                terminal = stack;
            } else if (stack.is(ModItems.DIMENSIONAL_RELAY_CORE.get())) {
                relayCores++;
            } else {
                return ItemStack.EMPTY;
            }
        }
        return (!terminal.isEmpty() && relayCores == 1) ? terminal : ItemStack.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        return NonNullList.withSize(input.size(), ItemStack.EMPTY);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.CROSS_DIMENSIONAL_TERMINAL.get();
    }
}
