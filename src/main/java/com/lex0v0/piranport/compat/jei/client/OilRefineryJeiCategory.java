package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.domain.expedition.OilRefineryMath;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

final class OilRefineryJeiCategory extends AbstractNavalJeiCategory<OilRefineryJeiCategory.OilRefineryJeiRecipe> {
    private static final int CRUDE_CENTER = 46, FUEL_CENTER = WIDTH - CRUDE_CENTER;
    private static final int TANK_MARGIN = 8, TANK_WIDTH = 18;

    record OilRefineryJeiRecipe(ResourceLocation id, int crudeMb, int fuelMb, int ticksPerCycle) {
        static final OilRefineryJeiRecipe DEFAULT = new OilRefineryJeiRecipe(
                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "crude_to_fuel"),
                OilRefineryMath.CRUDE_PER_CYCLE_MB, OilRefineryMath.FUEL_PER_CYCLE_MB, OilRefineryMath.TICKS_PER_CYCLE);
    }

    OilRefineryJeiCategory(IGuiHelper helper) {
        super(helper, "oil_refinery", OilRefineryJeiRecipe.class, ModItems.OIL_REFINERY_ITEM.get(), 72);
    }

    @Override public ResourceLocation getRegistryName(OilRefineryJeiRecipe recipe) { return recipe.id(); }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, OilRefineryJeiRecipe recipe, IFocusGroup focuses) {
        tank(builder, RecipeIngredientRole.INPUT, TANK_MARGIN, 7, TANK_WIDTH, 58,
                new FluidStack(ModFluids.CRUDE_OIL.get(), recipe.crudeMb()));
        tank(builder, RecipeIngredientRole.OUTPUT, WIDTH - TANK_MARGIN - TANK_WIDTH, 7, TANK_WIDTH, 58,
                new FluidStack(ModFluids.FUEL_OIL.get(), recipe.fuelMb()));
        // 油桶用于查找用途与来源，每轮实际处理的是上方登记的流体数量。
        input(builder, CRUDE_CENTER - 8, 21).addItemStack(new ItemStack(ModItems.CRUDE_OIL_BUCKET.get()))
                .addRichTooltipCallback((slot, tooltip) -> tooltip.add(Component.translatable(
                        "jei.piranport.oil_refinery.input", recipe.crudeMb()).withStyle(ChatFormatting.AQUA)));
        output(builder, FUEL_CENTER - 8, 21).addItemStack(new ItemStack(ModItems.FUEL_OIL_BUCKET.get()))
                .addRichTooltipCallback((slot, tooltip) -> tooltip.add(Component.translatable(
                        "jei.piranport.oil_refinery.output", recipe.fuelMb()).withStyle(ChatFormatting.AQUA)));
    }

    @Override
    public void draw(OilRefineryJeiRecipe recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        background(g);
        progressBar(g, 61, 24, 48);
        NavalGuiTheme.drawChevronRight(g, 112, 27, NavalGuiTheme.CYAN);
        number(g, recipe.crudeMb() + " mB", CRUDE_CENTER, 46, 36, NavalGuiTheme.TEXT_MAIN);
        number(g, recipe.fuelMb() + " mB", FUEL_CENTER, 46, 36, NavalGuiTheme.GOLD);
        clock(g, WIDTH / 2, 45, 42, recipe.ticksPerCycle() / 20.0);
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, OilRefineryJeiRecipe recipe, IRecipeSlotsView slots, double x, double y) {
        if (x >= 59 && x < 117 && y >= 21 && y < 56) {
            tooltip.add(Component.translatable("jei.piranport.oil_refinery.ratio", recipe.crudeMb(), recipe.fuelMb()));
            tooltip.add(Component.translatable("jei.piranport.oil_refinery.note", formatSeconds(recipe.ticksPerCycle() / 20.0)));
        }
    }
}
