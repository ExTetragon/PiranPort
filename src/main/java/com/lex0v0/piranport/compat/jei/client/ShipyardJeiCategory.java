package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import java.util.Arrays;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// JEI 船坞建造配方类别：展示舰船蓝图许可、燃油流体、弹药点数、钢/铝消耗与产出核心。
final class ShipyardJeiCategory extends AbstractNavalJeiCategory<ShipyardRecipe> {
    static final int WIDTH = 176;
    static final int HEIGHT = 58;

    private static final List<ItemStack> AMMO_OPTIONS = Arrays.stream(AmmunitionType.values())
            .map(t -> new ItemStack(ModItems.ammunition(t)))
            .toList();

    ShipyardJeiCategory(IGuiHelper guiHelper) {
        super(guiHelper, "shipyard", ShipyardRecipe.class,
                "jei.piranport.category.shipyard", ModItems.SHIPYARD.get(), WIDTH, HEIGHT);
    }

    @Override
    public @Nullable ResourceLocation getRegistryName(ShipyardRecipe recipe) {
        return recipe.ship();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ShipyardRecipe recipe, IFocusGroup focuses) {
        ShipDefinition ship = ShipDefinitions.byId(recipe.ship());
        if (ship != null) {
            BlueprintType bpType = BlueprintType.byId(ship.type().id());
            if (bpType != null) {
                builder.addSlot(RecipeIngredientRole.INPUT, 6, 20)
                        .addItemStack(BlueprintRules.create(bpType));
            }
        }
        if (recipe.fuel() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 26, 20)
                    .setFluidRenderer(Math.max(1000L, recipe.fuel()), false, 16, 16)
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
    public void draw(ShipyardRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        drawNavalCard(g, WIDTH, HEIGHT);
        for (int i = 0; i < 5; i++) {
            drawSlotBox(g, 6 + i * 20, 20);
        }
        drawSlotBox(g, 148, 20);
        drawArrowIcon(g, 120, 24);

        ShipDefinition ship = ShipDefinitions.byId(recipe.ship());
        Component title = ship != null ? Component.translatable(ship.translationKey()) : Component.literal(recipe.ship().getPath());
        g.drawString(font(), font().plainSubstrByWidth(title.getString(), 120), 6, 6, TEXT_MAIN, false);
        if (ship != null) {
            String badge = ship.tier().starString() + " · " + Component.translatable(ship.type().translationKey()).getString();
            g.drawString(font(), badge, WIDTH - 6 - font().width(badge), 6, TEXT_GOLD, false);
        }
        String summary = Component.translatable("jei.piranport.workshop.summary",
                recipe.fuel(), recipe.ammunition(), recipe.steel(), recipe.aluminum(), formatSeconds(recipe.seconds())).getString();
        g.drawString(font(), font().plainSubstrByWidth(summary, WIDTH - 12), 6, 44, TEXT_MUTED, false);
    }
}
