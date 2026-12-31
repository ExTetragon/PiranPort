package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.recipe.ManufacturingRecipe;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ManufacturingText;
import java.util.Arrays;
import java.util.List;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

// 对应 ManufacturingScreen 的左侧预览、图纸到成品的工序以及下方油罐和材料缓存。
abstract class ManufacturingJeiCategory<T extends ManufacturingRecipe> extends AbstractNavalJeiCategory<T> {
    private static final int FUEL = 28, AMMO = 73, STEEL = 113, ALUMINUM = 153;
    private static final int MATERIAL_Y = 57;
    private final List<ItemStack> ammunition = Arrays.stream(AmmunitionType.values())
            .map(type -> new ItemStack(ModItems.ammunition(type))).toList();

    protected ManufacturingJeiCategory(IGuiHelper helper, String id, Class<T> type, ItemLike machine) {
        super(helper, id, type, machine, 90);
    }

    protected abstract @Nullable BlueprintType blueprint(T recipe);
    protected abstract @Nullable NavalTier tier(T recipe);
    protected abstract Component name(T recipe);

    protected void drawPreview(GuiGraphics g, IRecipeSlotsView slots, T recipe) {
        previewItem(g, slots, 14, 8, 32);
    }

    @Override public ResourceLocation getRegistryName(T recipe) { return recipe.target(); }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, T recipe, IFocusGroup focuses) {
        BlueprintType type = blueprint(recipe);
        if (type != null) {
            var slot = input(builder, 61, 32).setSlotName("blueprint").addItemStack(BlueprintRules.create(type));
            if (type.subclass().types().size() > 1) {
                slot.addItemStack(BlueprintRules.create(type.subclass()));
            }
            slot.addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(
                    "jei.piranport.permission", Component.translatable(type.translationKey())).withStyle(ChatFormatting.AQUA)));
        }
        output(builder, 150, 32).setSlotName("product").addItemStack(recipe.result());
        if (recipe.fuel() > 0) {
            tank(builder, RecipeIngredientRole.INPUT, FUEL - 7, MATERIAL_Y - 1, 14, 18,
                    new FluidStack(ModFluids.FUEL_OIL.get(), recipe.fuel()));
        }
        if (recipe.ammunition() > 0) {
            input(builder, AMMO - 8, MATERIAL_Y).setSlotName("ammo").addItemStacks(ammunition)
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(
                            "jei.piranport.cost.ammo_pts", recipe.ammunition()).withStyle(ChatFormatting.AQUA)));
        }
        metal(builder, STEEL, ModItems.STEEL_NUGGET.get(), ModItems.STEEL_INGOT.get(), recipe.steel());
        metal(builder, ALUMINUM, ModItems.ALUMINUM_NUGGET.get(), ModItems.ALUMINUM_INGOT.get(), recipe.aluminum());
    }

    // 船坞和开发工厂的配方直接记录整锭数。数量绘在图标下方，超过一组也完整显示。
    private static void metal(IRecipeLayoutBuilder builder, int center, Item nugget, Item ingot, int ingots) {
        if (ingots <= 0) return;
        metalInput(builder, center - 8, MATERIAL_Y, nugget, ingots * ManufacturingText.NUGGETS_PER_INGOT)
                .setSlotName(ingot == ModItems.STEEL_INGOT.get() ? "steel" : "aluminum").addItemLike(ingot);
        builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemLike(nugget);
    }

    @Override
    public void draw(T recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        background(g);
        ManufacturingGuiStyle.previewGrid(g, 6, 5, 48, 46);
        drawPreview(g, slots, recipe);
        NavalTier tier = tier(recipe);
        if (tier != null) number(g, tier.starString(), 30, 41, 42, tier.colorRgb());
        String label = NavalGuiTheme.shorten(font(), name(recipe).getString(), 109);
        NavalGuiTheme.drawCentered(g, font(), label, 114, 7, tier == null ? NavalGuiTheme.TEXT_MAIN : tier.colorRgb());
        clock(g, 114, 19, 107, recipe.seconds());
        ManufacturingGuiStyle.manufacturingArrow(g, 82, 33, 62, progress());

        g.fill(7, 53, WIDTH - 7, 54, NavalGuiTheme.DIVIDER);
        if (recipe.fuel() > 0) number(g, recipe.fuel() + " mB", FUEL, 77, 48, NavalGuiTheme.GOLD);
        if (recipe.ammunition() > 0) number(g, points(recipe.ammunition()), AMMO, 77, 38, NavalGuiTheme.CYAN);
        if (recipe.steel() > 0) number(g, Integer.toString(recipe.steel()), STEEL, 77, 36, NavalGuiTheme.TEXT_MAIN);
        if (recipe.aluminum() > 0) number(g, Integer.toString(recipe.aluminum()), ALUMINUM, 77, 36, NavalGuiTheme.TEXT_MAIN);
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, T recipe, IRecipeSlotsView slots, double x, double y) {
        if ((x >= 58 && x <= 169 && y >= 5 && y < 18) || (x >= 6 && x < 54 && y >= 5 && y < 52)) {
            tooltip.add(name(recipe));
            BlueprintType type = blueprint(recipe);
            if (type != null) tooltip.add(Component.translatable(type.translationKey()).withStyle(ChatFormatting.GRAY));
        }
    }
}
