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

// 0.3.7 锻造模板式防绝版蓝图复刻（0.5.1 CL13 改为 3×3 无序：2 钢锭 + 2 铝锭 + 3 纸 + 1 蓝染料 + 1 原蓝图 → 2 张同许可蓝图）。
public final class BlueprintExpandRecipe extends CustomRecipe {
    public static final TagKey<Item> PAPERS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:papers"));
    public static final TagKey<Item> BLUE_DYES = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:dyes/blue"));
    public static final TagKey<Item> STEEL_INGOTS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:ingots/steel"));
    public static final TagKey<Item> ALUMINUM_INGOTS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:ingots/aluminum"));

    public BlueprintExpandRecipe(CraftingBookCategory category) { super(category); }

    private static ItemStack findExpandableBlueprint(CraftingInput input) {
        if (input.ingredientCount() != 9 || input.width() != 3 || input.height() != 3) {
            return ItemStack.EMPTY;
        }
        ItemStack blueprint = ItemStack.EMPTY;
        int blueprints = 0;
        int steels = 0;
        int aluminums = 0;
        int papers = 0;
        int blueDyes = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) continue;
            if (BlueprintRules.isValid(stack)) {
                blueprints++;
                blueprint = stack;
            } else if (stack.is(STEEL_INGOTS)) {
                steels++;
            } else if (stack.is(ALUMINUM_INGOTS)) {
                aluminums++;
            } else if (stack.is(BLUE_DYES)) {
                blueDyes++;
            } else if (stack.is(PAPERS)) {
                papers++;
            } else {
                return ItemStack.EMPTY;
            }
        }
        return blueprints == 1 && steels == 2 && aluminums == 2 && papers == 3 && blueDyes == 1
                ? blueprint : ItemStack.EMPTY;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) { return !findExpandableBlueprint(input).isEmpty(); }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack blueprint = findExpandableBlueprint(input);
        return blueprint.isEmpty() ? ItemStack.EMPTY : blueprint.copyWithCount(2);
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) { return NonNullList.withSize(input.size(), ItemStack.EMPTY); }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return width >= 3 && height >= 3; }

    @Override
    public RecipeSerializer<?> getSerializer() { return ModRecipeSerializers.BLUEPRINT_EXPAND.get(); }
}
