package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.registry.ModItems;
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
import org.jetbrains.annotations.Nullable;

// JEI 弹药生产线配方类别：展示铜锭、钢粒、铝粒与火药原料消耗及产出弹药点数。
final class AmmunitionFactoryJeiCategory extends AbstractNavalJeiCategory<AmmunitionFactoryRecipe> {
    static final int WIDTH = 176;
    static final int HEIGHT = 54;

    AmmunitionFactoryJeiCategory(IGuiHelper guiHelper) {
        super(guiHelper, "ammunition_factory", AmmunitionFactoryRecipe.class,
                "jei.piranport.category.ammunition_factory", ModItems.AMMUNITION_FACTORY.get(), WIDTH, HEIGHT);
    }

    @Override
    public @Nullable ResourceLocation getRegistryName(AmmunitionFactoryRecipe recipe) {
        return recipe.target();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, AmmunitionFactoryRecipe recipe, IFocusGroup focuses) {
        int slotIdx = 0;
        slotIdx = addMaterial(builder, slotIdx, Items.COPPER_INGOT, recipe.copper());
        slotIdx = addMaterial(builder, slotIdx, ModItems.STEEL_NUGGET.get(), recipe.steel());
        slotIdx = addMaterial(builder, slotIdx, ModItems.ALUMINUM_NUGGET.get(), recipe.aluminum());
        addMaterial(builder, slotIdx, Items.GUNPOWDER, recipe.gunpowder());

        builder.addSlot(RecipeIngredientRole.OUTPUT, 148, 18)
                .addItemStack(recipe.result());
    }

    private static int addMaterial(IRecipeLayoutBuilder builder, int idx, Item item, int count) {
        if (count <= 0) {
            return idx;
        }
        builder.addSlot(RecipeIngredientRole.INPUT, 6 + idx * 22, 18)
                .addItemStack(new ItemStack(item, Math.min(64, count)))
                .addRichTooltipCallback((view, tooltip) ->
                        tooltip.add(Component.translatable("jei.piranport.cost.exact_count", count)
                                .withStyle(ChatFormatting.YELLOW)));
        return idx + 1;
    }

    @Override
    public void draw(AmmunitionFactoryRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        drawNavalCard(g, WIDTH, HEIGHT);
        for (int i = 0; i < 4; i++) {
            drawSlotBox(g, 6 + i * 22, 18);
        }
        drawSlotBox(g, 148, 18);
        drawArrowIcon(g, 118, 22);

        AmmunitionType type = recipe.ammunition();
        Component title = type != null ? Component.translatable(type.translationKey()) : Component.literal(recipe.target().getPath());
        g.drawString(font(), font().plainSubstrByWidth(title.getString(), WIDTH - 12), 6, 5, TEXT_MAIN, false);
        int ptsPerBatch = type != null ? type.materialPoints() * recipe.count() : recipe.count();
        String footer = Component.translatable("jei.piranport.ammo.batch",
                recipe.count(), ptsPerBatch, formatSeconds(recipe.seconds())).getString();
        g.drawString(font(), font().plainSubstrByWidth(footer, WIDTH - 12), 6, 40, TEXT_MUTED, false);
    }
}
