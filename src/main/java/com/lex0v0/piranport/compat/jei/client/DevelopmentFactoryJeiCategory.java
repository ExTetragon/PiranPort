package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.content.recipe.FactoryEntry;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import java.util.Arrays;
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
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// JEI 开发工厂配方类别：展示装备蓝图类别、燃油、弹药点数、钢/铝成本与产出装备。
final class DevelopmentFactoryJeiCategory extends AbstractNavalJeiCategory<DevelopmentFactoryRecipe> {
    static final int WIDTH = 176;
    static final int HEIGHT = 58;

    private static final List<ItemStack> AMMO_OPTIONS = Arrays.stream(AmmunitionType.values())
            .map(t -> new ItemStack(ModItems.ammunition(t)))
            .toList();

    DevelopmentFactoryJeiCategory(IGuiHelper guiHelper) {
        super(guiHelper, "development_factory", DevelopmentFactoryRecipe.class,
                "jei.piranport.category.development_factory", ModItems.DEVELOPMENT_FACTORY.get(), WIDTH, HEIGHT);
    }

    @Override
    public @Nullable ResourceLocation getRegistryName(DevelopmentFactoryRecipe recipe) {
        return recipe.target();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, DevelopmentFactoryRecipe recipe, IFocusGroup focuses) {
        FactoryEntry entry = FactoryCatalog.byId(recipe.target());
        if (entry != null) {
            BlueprintType bpType = BlueprintType.forCategory(entry.category());
            if (bpType != null) {
                builder.addSlot(RecipeIngredientRole.INPUT, 6, 20)
                        .addItemStack(BlueprintRules.create(bpType));
            }
        }
        if (recipe.fuel() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 26, 20)
                    .setFluidRenderer(Math.max(500L, recipe.fuel()), false, 16, 16)
                    .addFluidStack(ModFluids.FUEL_OIL.get(), recipe.fuel())
                    .addRichTooltipCallback((view, tooltip) ->
                            tooltip.add(Component.translatable("jei.piranport.cost.fuel", recipe.fuel())
                                    .withStyle(ChatFormatting.GOLD)));
        }
        if (recipe.ammunition() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 46, 20)
                    .addItemStacks(AMMO_OPTIONS)
                    .addRichTooltipCallback((view, tooltip) ->
                            tooltip.add(Component.translatable("jei.piranport.cost.ammo_pts", recipe.ammunition())
                                    .withStyle(ChatFormatting.AQUA)));
        }
        if (recipe.steel() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 66, 20)
                    .addItemStack(new ItemStack(ModItems.STEEL_INGOT.get(), Math.min(64, recipe.steel())))
                    .addRichTooltipCallback((view, tooltip) ->
                            tooltip.add(Component.translatable("jei.piranport.cost.steel", recipe.steel())
                                    .withStyle(ChatFormatting.GRAY)));
        }
        if (recipe.aluminum() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 86, 20)
                    .addItemStack(new ItemStack(ModItems.ALUMINUM_INGOT.get(), Math.min(64, recipe.aluminum())))
                    .addRichTooltipCallback((view, tooltip) ->
                            tooltip.add(Component.translatable("jei.piranport.cost.aluminum", recipe.aluminum())
                                    .withStyle(ChatFormatting.WHITE)));
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 148, 20)
                .addItemStack(recipe.result());
    }

    @Override
    public void draw(DevelopmentFactoryRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        drawNavalCard(g, WIDTH, HEIGHT);
        for (int i = 0; i < 5; i++) {
            drawSlotBox(g, 6 + i * 20, 20);
        }
        drawSlotBox(g, 148, 20);
        drawArrowIcon(g, 120, 24);

        FactoryEntry entry = FactoryCatalog.byId(recipe.target());
        EquipmentDefinition eqDef = EquipmentDefinitions.find(recipe.target()).orElse(null);
        Component title = entry != null
                ? Component.translatable(entry.translationKey())
                : Component.literal(recipe.target().getPath());
        g.drawString(font(), font().plainSubstrByWidth(title.getString(), 134), 6, 6, TEXT_MAIN, false);
        if (eqDef != null) {
            String tier = eqDef.tier().starString();
            g.drawString(font(), tier, WIDTH - 6 - font().width(tier), 6, TEXT_GOLD, false);
        }
        String summary = Component.translatable("jei.piranport.workshop.summary",
                recipe.fuel(), recipe.ammunition(), recipe.steel(), recipe.aluminum(), formatSeconds(recipe.seconds())).getString();
        g.drawString(font(), font().plainSubstrByWidth(summary, WIDTH - 12), 6, 44, TEXT_MUTED, false);
    }
}
