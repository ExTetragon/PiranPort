package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.OilRefineryMath;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// JEI 原油精炼釜类别：展示 10:9 无煤炭纯原油自热精炼流程。
final class OilRefineryJeiCategory extends AbstractNavalJeiCategory<OilRefineryJeiCategory.OilRefineryJeiRecipe> {
    static final int WIDTH = 164;
    static final int HEIGHT = 50;

    record OilRefineryJeiRecipe(ResourceLocation id, int crudeMb, int fuelMb, int ticksPerCycle) {
        static final OilRefineryJeiRecipe DEFAULT = new OilRefineryJeiRecipe(
                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "crude_to_fuel"),
                OilRefineryMath.CRUDE_PER_CYCLE_MB,
                OilRefineryMath.FUEL_PER_CYCLE_MB,
                OilRefineryMath.TICKS_PER_CYCLE);
    }

    OilRefineryJeiCategory(IGuiHelper guiHelper) {
        super(guiHelper, "oil_refinery", OilRefineryJeiRecipe.class,
                "jei.piranport.category.oil_refinery", ModItems.OIL_REFINERY_ITEM.get(), WIDTH, HEIGHT);
    }

    @Override
    public @Nullable ResourceLocation getRegistryName(OilRefineryJeiRecipe recipe) {
        return recipe.id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, OilRefineryJeiRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 10, 16)
                .setFluidRenderer(Math.max(1000L, recipe.crudeMb()), false, 16, 16)
                .addFluidStack(ModFluids.CRUDE_OIL.get(), recipe.crudeMb());
        builder.addSlot(RecipeIngredientRole.INPUT, 30, 16)
                .addItemStack(new ItemStack(ModItems.CRUDE_OIL_BUCKET.get()));

        builder.addSlot(RecipeIngredientRole.OUTPUT, 114, 16)
                .setFluidRenderer(Math.max(1000L, recipe.fuelMb()), false, 16, 16)
                .addFluidStack(ModFluids.FUEL_OIL.get(), recipe.fuelMb());
        builder.addSlot(RecipeIngredientRole.OUTPUT, 134, 16)
                .addItemStack(new ItemStack(ModItems.FUEL_OIL_BUCKET.get()));
    }

    @Override
    public void draw(OilRefineryJeiRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        drawNavalCard(g, WIDTH, HEIGHT);
        drawSlotBox(g, 10, 16);
        drawSlotBox(g, 30, 16);
        drawSlotBox(g, 114, 16);
        drawSlotBox(g, 134, 16);
        drawArrowIcon(g, 74, 20);

        g.drawString(font(), Component.translatable("jei.piranport.oil_refinery.ratio",
                recipe.crudeMb(), recipe.fuelMb()), 6, 4, TEXT_MAIN, false);
        g.drawString(font(), Component.translatable("jei.piranport.oil_refinery.note",
                formatSeconds(recipe.ticksPerCycle() / 20.0)), 6, 37, TEXT_MUTED, false);
    }
}
