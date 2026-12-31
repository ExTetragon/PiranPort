package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.gui.screen.HarborGuideScreen;
import java.util.List;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// CL07 《港区指南》JEI 配方直达桥接（隔离于 compat.jei.client，满足 ArchUnit R19）。
final class JeiGuideBridge {
    private static volatile @Nullable IJeiRuntime runtime;

    private JeiGuideBridge() {}

    static void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        HarborGuideScreen.registerJeiRecipeLookup(JeiGuideBridge::openRecipe);
    }

    static void onRuntimeUnavailable() {
        runtime = null;
        HarborGuideScreen.registerJeiRecipeLookup(null);
    }

    static void closeOutdatedRecipes() {
        var current = runtime;
        var screen = Minecraft.getInstance().screen;
        if (current != null && screen != null && screen == current.getRecipesGui()) screen.onClose();
    }

    private static boolean openRecipe(ItemStack stack) {
        IJeiRuntime rt = runtime;
        if (rt == null || stack == null || stack.isEmpty()) {
            return false;
        }
        var focusFactory = rt.getJeiHelpers().getFocusFactory();
        var outputFocus = focusFactory.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack);
        var inputFocus = focusFactory.createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, stack);
        rt.getRecipesGui().show(List.of(outputFocus, inputFocus));
        return true;
    }
}
