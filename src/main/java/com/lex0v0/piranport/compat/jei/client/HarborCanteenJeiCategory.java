package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.domain.food.FoodBonusData;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModDataMaps;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// JEI 公共食堂菜谱类别：展示 5 大菜系 × 48 道菜肴的品阶、储备点单价、出餐份数与食效概述。
final class HarborCanteenJeiCategory extends AbstractNavalJeiCategory<HarborCanteenJeiCategory.HarborCanteenJeiRecipe> {
    static final int WIDTH = 176;
    static final int HEIGHT = 56;

    record HarborCanteenJeiRecipe(
            CanteenCuisineDefinition cuisine,
            CanteenCuisineDefinition.Dish dish,
            ItemStack outputStack) {}

    private static final List<ItemStack> INGREDIENT_SAMPLES = NpcCatalog.canteenIngredients().stream()
            .limit(12)
            .flatMap(ing -> BuiltInRegistries.ITEM.getOptional(ing.itemId()).stream())
            .map(ItemStack::new)
            .toList();

    HarborCanteenJeiCategory(IGuiHelper guiHelper) {
        super(guiHelper, "harbor_canteen", HarborCanteenJeiRecipe.class,
                "jei.piranport.category.harbor_canteen", ModItems.HARBOR_CANTEEN_ITEM.get(), WIDTH, HEIGHT);
    }

    @Override
    public @Nullable ResourceLocation getRegistryName(HarborCanteenJeiRecipe recipe) {
        return recipe.dish().id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, HarborCanteenJeiRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.CATALYST, 6, 19)
                .addItemStack(new ItemStack(ModItems.HARBOR_CANTEEN_ITEM.get()));
        if (!INGREDIENT_SAMPLES.isEmpty()) {
            builder.addSlot(RecipeIngredientRole.INPUT, 28, 19)
                    .addItemStacks(INGREDIENT_SAMPLES);
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 148, 19)
                .addItemStack(recipe.outputStack());
    }

    @Override
    public void draw(HarborCanteenJeiRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        drawNavalCard(g, WIDTH, HEIGHT);
        drawSlotBox(g, 6, 19);
        drawSlotBox(g, 28, 19);
        drawSlotBox(g, 148, 19);
        drawArrowIcon(g, 118, 23);

        String title = Component.translatable("jei.piranport.canteen.header",
                Component.translatable(recipe.cuisine().titleKey()),
                recipe.dish().tier(),
                recipe.dish().costPoints(),
                recipe.dish().count()).getString();
        g.drawString(font(), font().plainSubstrByWidth(title, WIDTH - 12), 6, 5, TEXT_GOLD, false);

        String line = summarizeBonus(recipe.outputStack());
        g.drawString(font(), font().plainSubstrByWidth(line, 66), 50, 23, TEXT_AQUA, false);
        String dishName = recipe.outputStack().getHoverName().getString();
        g.drawString(font(), font().plainSubstrByWidth(dishName, WIDTH - 12), 6, 42, TEXT_MAIN, false);
    }

    private static String summarizeBonus(ItemStack stack) {
        FoodBonusData bonus = stack.getItemHolder().getData(ModDataMaps.FOOD_EFFECTS);
        if (bonus == null || bonus.isEmpty()) {
            return Component.translatable("jei.piranport.canteen.satiety_only").getString();
        }
        if (!bonus.effects().isEmpty()) {
            var first = bonus.effects().getFirst();
            return BuiltInRegistries.MOB_EFFECT.getOptional(first.effectId())
                    .map(e -> Component.translatable(e.getDescriptionId()).getString())
                    .orElse(first.effectId().getPath());
        }
        if (bonus.diveRestoreTicks() > 0) {
            return "+" + Math.max(1, bonus.diveRestoreTicks() / 20) + "s dive";
        }
        return "+" + bonus.transformedBonusHeal() + " HP";
    }
}
