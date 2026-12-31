package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.content.item.blueprint.BlueprintContent;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintSubclass;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.recipe.BlueprintExpandRecipe;
import com.lex0v0.piranport.content.recipe.BlueprintMergeRecipe;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import java.util.stream.Stream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.advanced.ISimpleRecipeManagerPlugin;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

// 原配方由 JEI 工作台收录。按当前图纸生成示例，避免枚举所有可能的许可组合。
final class BlueprintCrafting implements ICraftingCategoryExtension<CraftingRecipe>,
        ISimpleRecipeManagerPlugin<RecipeHolder<CraftingRecipe>> {
    private final SequencedMap<RecipeHolder<CraftingRecipe>, Integer> inputCounts = new LinkedHashMap<>();

    BlueprintCrafting(RecipeManager manager) {
        for (var holder : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            if (holder.value() instanceof BlueprintExpandRecipe) {
                inputCounts.putFirst(holder, 1);
            } else if (holder.value() instanceof BlueprintMergeRecipe) {
                // 两张沿用原配方，三张和四张仅增加 JEI 展示，不写入游戏配方表。
                inputCounts.put(holder, 2);
                for (int n = 3; n <= 4; n++) {
                    ResourceLocation id = holder.id().withSuffix("/jei_" + n);
                    inputCounts.put(new RecipeHolder<>(id, holder.value()), n);
                }
            }
        }
    }

    @Override public boolean isHandledInput(ITypedIngredient<?> input) {
        return !inputCounts.isEmpty() && input.getItemStack().filter(BlueprintRules::isValid).isPresent();
    }

    @Override public boolean isHandledOutput(ITypedIngredient<?> output) { return isHandledInput(output); }
    @Override public List<RecipeHolder<CraftingRecipe>> getAllRecipes() { return List.copyOf(inputCounts.keySet()); }

    @Override
    public List<RecipeHolder<CraftingRecipe>> getRecipesForInput(ITypedIngredient<?> input) {
        var owned = BlueprintRules.getAllowedTypes(input.getItemStack().orElse(ItemStack.EMPTY));
        return owned.isEmpty() ? List.of() : examples(1 + missingTypes(owned).count());
    }

    @Override
    public List<RecipeHolder<CraftingRecipe>> getRecipesForOutput(ITypedIngredient<?> output) {
        return examples(BlueprintRules.getAllowedTypes(output.getItemStack().orElse(ItemStack.EMPTY)).size());
    }

    // 查询与合成表使用相同的候选许可，保证每张原料都能贡献新许可。
    private static Stream<BlueprintType> missingTypes(Set<BlueprintType> owned) {
        var family = owned.iterator().next().family();
        return Arrays.stream(BlueprintType.values()).filter(t -> t.family() == family && !owned.contains(t));
    }

    private List<RecipeHolder<CraftingRecipe>> examples(long maxInputs) {
        return inputCounts.entrySet().stream().filter(e -> e.getValue() <= maxInputs).map(Map.Entry::getKey).toList();
    }

    @Override
    public void setRecipe(RecipeHolder<CraftingRecipe> holder, IRecipeLayoutBuilder builder,
            ICraftingGridHelper grid, IFocusGroup focuses) {
        var focus = focuses.getItemStackFocuses()
                .filter(f -> BlueprintRules.isValid(f.getTypedValue().getIngredient())).findFirst();
        ItemStack plan = focus.map(f -> f.getTypedValue().getIngredient().copyWithCount(1)).orElse(ItemStack.EMPTY);
        if (holder.value() instanceof BlueprintExpandRecipe) {
            expand(builder, grid, plan);
            return;
        }
        int count = inputCounts.get(holder);
        boolean source = focus.filter(f -> f.getRole() == RecipeIngredientRole.OUTPUT).isPresent();
        List<ItemStack> inputs = source && BlueprintRules.getAllowedTypes(plan).size() >= count
                ? splitPermissions(plan, count) : combineWith(plan, count);
        grid.createAndSetInputs(builder, inputs.stream().map(List::of).toList(), 0, 0);
        grid.createAndSetOutputs(builder, List.of(BlueprintRules.merge(inputs)))
                .addRichTooltipCallback((slot, tip) -> tip.add(Component.translatable("jei.piranport.blueprint.permissions")
                        .withStyle(ChatFormatting.AQUA)));
    }

    private static void expand(IRecipeLayoutBuilder builder, ICraftingGridHelper grid, ItemStack plan) {
        List<ItemStack> plans = plan.isEmpty()
                ? Arrays.stream(BlueprintSubclass.values()).map(BlueprintRules::create).toList() : List.of(plan);
        var slots = grid.createAndSetInputs(builder, List.of(), 0, 0);
        Ingredient steel = Ingredient.of(BlueprintExpandRecipe.STEEL_INGOTS);
        Ingredient aluminum = Ingredient.of(BlueprintExpandRecipe.ALUMINUM_INGOTS);
        Ingredient paper = Ingredient.of(BlueprintExpandRecipe.PAPERS);
        slots.get(0).addIngredients(steel);
        slots.get(1).addIngredients(Ingredient.of(BlueprintExpandRecipe.BLUE_DYES));
        slots.get(2).addIngredients(steel);
        slots.get(3).addIngredients(aluminum);
        slots.get(4).addItemStacks(plans);
        slots.get(5).addIngredients(aluminum);
        for (int i = 6; i < 9; i++) slots.get(i).addIngredients(paper);
        var output = grid.createAndSetOutputs(builder, plans.stream().map(p -> p.copyWithCount(2)).toList());
        builder.createFocusLink(slots.get(4), output);
    }

    private static List<ItemStack> splitPermissions(ItemStack plan, int count) {
        List<BlueprintType> types = List.copyOf(BlueprintRules.getAllowedTypes(plan));
        List<ItemStack> inputs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int end = i == count - 1 ? types.size() : i + 1;
            inputs.add(withPermissions(plan, types.subList(i, end)));
        }
        return inputs;
    }

    private static List<ItemStack> combineWith(ItemStack plan, int count) {
        var base = plan.isEmpty() ? BlueprintRules.create(BlueprintType.MAIN_GUN) : plan;
        List<ItemStack> inputs = new ArrayList<>();
        inputs.add(base);
        missingTypes(BlueprintRules.getAllowedTypes(base)).limit(count - 1)
                .forEach(type -> inputs.add(withPermissions(base, List.of(type))));
        return inputs;
    }

    private static ItemStack withPermissions(ItemStack plan, List<BlueprintType> types) {
        ItemStack copy = plan.copyWithCount(1);
        copy.set(ModDataComponents.BLUEPRINT_CONTENT.get(), new BlueprintContent(types.stream().map(BlueprintType::id).toList()));
        return copy;
    }

    @Override
    public void drawInfo(RecipeHolder<CraftingRecipe> recipe, int width, int height, GuiGraphics g, double x, double y) {
        String key = recipe.value() instanceof BlueprintExpandRecipe
                ? "jei.piranport.blueprint.expand" : "jei.piranport.blueprint.merge";
        var font = Minecraft.getInstance().font;
        Component label = Component.translatable(key);
        g.drawString(font, label, 73 - font.width(label) / 2, 5, 0xff404040, false);
    }
}
