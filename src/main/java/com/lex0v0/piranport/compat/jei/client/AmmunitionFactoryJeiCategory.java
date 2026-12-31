package com.lex0v0.piranport.compat.jei.client;

import static com.lex0v0.piranport.util.ManufacturingText.NUGGETS_PER_INGOT;

import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionMaterials;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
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
import net.minecraft.world.item.Items;

// 与生产线右侧料仓相同，上进下出。每种金属占一列，整锭下方放余粒。
final class AmmunitionFactoryJeiCategory extends AbstractNavalJeiCategory<AmmunitionFactoryRecipe> {
    private static final int AXIS = 130;

    AmmunitionFactoryJeiCategory(IGuiHelper helper) {
        super(helper, "ammunition_factory", AmmunitionFactoryRecipe.class, ModItems.AMMUNITION_FACTORY.get(), 76);
    }

    @Override public ResourceLocation getRegistryName(AmmunitionFactoryRecipe recipe) { return recipe.target(); }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, AmmunitionFactoryRecipe recipe, IFocusGroup focuses) {
        int[] costs = {recipe.copper(), recipe.steel(), recipe.aluminum(), recipe.gunpowder()};
        Item[] nuggets = {ModItems.COPPER_NUGGET.get(), ModItems.STEEL_NUGGET.get(), ModItems.ALUMINUM_NUGGET.get()};
        Item[] ingots = {Items.COPPER_INGOT, ModItems.STEEL_INGOT.get(), ModItems.ALUMINUM_INGOT.get()};
        boolean twoRows = hasRemainderRow(recipe);
        int y = twoRows ? 5 : 7;
        int x = AXIS + 1;
        for (int cost : costs) if (cost > 0) x -= 9;
        for (int i = 0; i < nuggets.length; i++) {
            int total = costs[i];
            if (total == 0) continue;
            int whole = total / NUGGETS_PER_INGOT;
            int remainder = total % NUGGETS_PER_INGOT;
            String material = AmmunitionMaterials.MATERIALS.get(i);
            if (whole > 0) {
                metalInput(builder, x, y, nuggets[i], total).setSlotName(material).addItemStack(new ItemStack(ingots[i], whole));
            } else {
                builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemLike(ingots[i]);
            }
            if (remainder > 0) {
                metalInput(builder, x, whole > 0 ? y + 18 : y, nuggets[i], total)
                        .setSlotName(material + "_remainder")
                        .addItemStack(new ItemStack(nuggets[i], remainder));
            } else {
                builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemLike(nuggets[i]);
            }
            x += 18;
        }
        if (recipe.gunpowder() > 0) {
            input(builder, x, y).setSlotName("gunpowder").addItemStack(new ItemStack(Items.GUNPOWDER, recipe.gunpowder()))
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(
                            "jei.piranport.cost.exact_count", recipe.gunpowder(), Items.GUNPOWDER.getDescription())
                            .withStyle(ChatFormatting.YELLOW)));
        }

        output(builder, AXIS - 8, twoRows ? 55 : 53).setSlotName("product").addItemStack(recipe.result())
                .addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable("jei.piranport.ammo.batch",
                        recipe.count(), Component.translatable(recipe.ammunition().translationKey()),
                        totalPoints(recipe), formatSeconds(recipe.seconds())).withStyle(ChatFormatting.AQUA)));
    }

    private static boolean hasRemainderRow(AmmunitionFactoryRecipe recipe) {
        return split(recipe.copper()) || split(recipe.steel()) || split(recipe.aluminum());
    }

    private static boolean split(int total) {
        return total > NUGGETS_PER_INGOT && total % NUGGETS_PER_INGOT != 0;
    }

    private static long totalPoints(AmmunitionFactoryRecipe recipe) {
        return (long) recipe.count() * recipe.ammunition().materialPoints();
    }

    @Override
    public void draw(AmmunitionFactoryRecipe recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        background(g);
        ManufacturingGuiStyle.previewGrid(g, 7, 6, 73, 31);
        previewItem(g, slots, 31, 9, 25);
        String name = Component.translatable(recipe.ammunition().translationKey()).getString();
        List<String> lines = NavalGuiTheme.wrapText(font(), name, 78, 2);
        for (int i = 0; i < lines.size(); i++) {
            NavalGuiTheme.drawCentered(g, font(), lines.get(i), 44, 50 - 5 * lines.size() + 10 * i, NavalGuiTheme.TEXT_MAIN);
        }
        clock(g, 25, 61, 36, recipe.seconds());
        number(g, points(totalPoints(recipe)), 63, 62, 35, NavalGuiTheme.CYAN);
        g.fill(86, 6, 87, 70, NavalGuiTheme.DIVIDER);
        if (hasRemainderRow(recipe)) {
            g.pose().pushPose();
            g.pose().translate(AXIS, 42, 0);
            g.pose().scale(0.5F, 0.5F, 1F);
            ManufacturingGuiStyle.ammunitionArrow(g, 0, 0, progress());
            g.pose().popPose();
        } else {
            ManufacturingGuiStyle.ammunitionArrow(g, AXIS, 28, progress());
        }
    }
}
