package com.lex0v0.piranport.content.recipe;

import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.registry.ModRecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

// 0.3.7 锻造模板式防绝版蓝图复刻：固定 3×3（2 钢锭 + 2 铝锭 + 3 纸 + 1 蓝染料 + 1 原蓝图 → 2 张同许可蓝图）。
public final class BlueprintExpandRecipe extends CustomRecipe {
    public static final TagKey<Item> PAPERS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:papers"));
    public static final TagKey<Item> BLUE_DYES = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:dyes/blue"));
    public static final TagKey<Item> STEEL_INGOTS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:ingots/steel"));
    public static final TagKey<Item> ALUMINUM_INGOTS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:ingots/aluminum"));

    public BlueprintExpandRecipe(CraftingBookCategory category) { super(category); }

    private boolean validLayout(CraftingInput input) {
        if (input.width() != 3 || input.height() != 3) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = input.getItem(i);
            if (i == 4) {
                if (!BlueprintRules.isValid(stack)) return false;
                continue;
            }
            if (stack.isEmpty()) return false;
            TagKey<Item> required = switch (i) {
                case 0, 8 -> STEEL_INGOTS;
                case 2, 6 -> ALUMINUM_INGOTS;
                case 1 -> BLUE_DYES;
                default -> PAPERS;
            };
            if (!stack.is(required)) return false;
        }
        return true;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) { return validLayout(input); }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return validLayout(input) ? input.getItem(4).copyWithCount(2) : ItemStack.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) { return NonNullList.withSize(input.size(), ItemStack.EMPTY); }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return width >= 3 && height >= 3; }

    @Override
    public RecipeSerializer<?> getSerializer() { return ModRecipeSerializers.BLUEPRINT_EXPAND.get(); }
}
