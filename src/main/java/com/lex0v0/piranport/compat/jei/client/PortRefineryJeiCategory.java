package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

// JEI 港务分选精炼台配方类别：展示 PortRefineryCatalog 原料/Tag、供热油耗、产物与增产标识。
final class PortRefineryJeiCategory extends AbstractNavalJeiCategory<PortRefineryRecipeDefinition> {
    static final int WIDTH = 176;
    static final int HEIGHT = 64;

    PortRefineryJeiCategory(IGuiHelper guiHelper) {
        super(guiHelper, "port_refinery", PortRefineryRecipeDefinition.class,
                "jei.piranport.category.port_refinery", ModItems.PORT_REFINERY_ITEM.get(), WIDTH, HEIGHT);
    }

    @Override
    public @Nullable ResourceLocation getRegistryName(PortRefineryRecipeDefinition recipe) {
        return recipe.id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, PortRefineryRecipeDefinition recipe, IFocusGroup focuses) {
        List<PortRefineryRecipeDefinition.IngredientSpec> inputs = recipe.inputs();
        for (int i = 0; i < Math.min(2, inputs.size()); i++) {
            PortRefineryRecipeDefinition.IngredientSpec spec = inputs.get(i);
            var slot = builder.addSlot(RecipeIngredientRole.INPUT, 6 + i * 22, 18);
            if (spec.itemId() != null) {
                BuiltInRegistries.ITEM.getOptional(spec.itemId()).ifPresent(item ->
                        slot.addItemStack(new ItemStack(item, Math.min(64, spec.count()))));
            } else if (spec.tagId() != null) {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(spec.tagId()));
                slot.addItemStacks(java.util.Arrays.stream(Ingredient.of(tag).getItems())
                        .map(stack -> stack.copyWithCount(Math.min(spec.count(), stack.getMaxStackSize())))
                        .toList());
            }
            if (spec.count() > 1) {
                slot.addRichTooltipCallback((view, tooltip) -> view.getDisplayedItemStack().ifPresent(stack ->
                        tooltip.add(Component.translatable("jei.piranport.cost.exact_count", spec.count(),
                                stack.getHoverName()).withStyle(ChatFormatting.YELLOW))));
            }
        }
        if (recipe.fuelCostMb() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 54, 18)
                    .setFluidRenderer(Math.max(250L, recipe.fuelCostMb()), false, 16, 16)
                    .addFluidStack(ModFluids.FUEL_OIL.get(), recipe.fuelCostMb())
                    .addRichTooltipCallback((view, tooltip) ->
                            tooltip.add(Component.translatable("jei.piranport.cost.fuel", recipe.fuelCostMb())
                                    .withStyle(ChatFormatting.GOLD)));
        }

        BuiltInRegistries.ITEM.getOptional(recipe.outputItem()).ifPresent(outItem -> {
            var output = builder.addSlot(RecipeIngredientRole.OUTPUT, 126, 18)
                    .addItemStack(new ItemStack(outItem, Math.min(64, recipe.outputCount())));
            if (recipe.outputCount() > 64) {
                output.addRichTooltipCallback((view, tooltip) -> tooltip.add(
                        Component.translatable("jei.piranport.output", recipe.outputCount(), outItem.getDescription())));
            }
        });

        if (recipe.allowBonusYield() && recipe.nuggetItem() != null) {
            BuiltInRegistries.ITEM.getOptional(recipe.nuggetItem()).ifPresent(nugget ->
                    builder.addSlot(RecipeIngredientRole.OUTPUT, 148, 18)
                            .addItemStack(new ItemStack(nugget, 1))
                            .addRichTooltipCallback((view, tooltip) ->
                                    tooltip.add(Component.translatable("jei.piranport.port_refinery.bonus_hint")
                                            .withStyle(ChatFormatting.AQUA))));
        }
    }

    @Override
    public void draw(PortRefineryRecipeDefinition recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        drawNavalCard(g, WIDTH, HEIGHT);
        drawSlotBox(g, 6, 18);
        drawSlotBox(g, 28, 18);
        drawSlotBox(g, 54, 18);
        drawSlotBox(g, 126, 18);
        if (recipe.allowBonusYield() && recipe.nuggetItem() != null) {
            drawSlotBox(g, 148, 18);
        }
        drawArrowIcon(g, 92, 22);

        String title = BuiltInRegistries.ITEM.getOptional(recipe.outputItem())
                .map(i -> Component.translatable(i.getDescriptionId()).getString())
                .orElse(recipe.id().getPath());
        g.drawString(font(), font().plainSubstrByWidth(title, WIDTH - 12), 6, 5, TEXT_MAIN, false);
        Component mode = Component.translatable(recipe.allowBonusYield()
                ? "jei.piranport.port_refinery.bonus"
                : "jei.piranport.port_refinery.fixed");
        String time = formatSeconds(recipe.baseTicks() / 20.0);
        String cost = recipe.fuelCostMb() == 0 ? "" : " · " + Component.translatable(
                "jei.piranport.cost.fuel", recipe.fuelCostMb()).getString();
        if (recipe.allowBonusYield()) {
            drawLine(g, time + cost, 40, TEXT_MUTED);
            drawLine(g, mode.getString(), 51, TEXT_AQUA);
        } else {
            drawLine(g, time + cost + " · " + mode.getString(), 40, TEXT_MUTED);
        }
    }
}
