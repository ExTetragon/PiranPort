package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.domain.expedition.PortRefineryMath;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import java.util.Arrays;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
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
import net.neoforged.neoforge.fluids.FluidStack;

// 保留加工页的左侧油罐、输入区、进度条和右侧产物，金框加号专用于值班增产。
final class PortRefineryJeiCategory extends AbstractNavalJeiCategory<PortRefineryRecipeDefinition> {
    PortRefineryJeiCategory(IGuiHelper helper) {
        super(helper, "port_refinery", PortRefineryRecipeDefinition.class, ModItems.PORT_REFINERY_ITEM.get(), 66);
    }

    @Override public ResourceLocation getRegistryName(PortRefineryRecipeDefinition recipe) { return recipe.id(); }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, PortRefineryRecipeDefinition recipe, IFocusGroup focuses) {
        if (recipe.fuelCostMb() > 0) {
            tank(builder, RecipeIngredientRole.INPUT, 12, 7, 14, 37,
                    new FluidStack(ModFluids.FUEL_OIL.get(), recipe.fuelCostMb()));
        }
        int size = Math.min(PortRefineryMath.INPUT_SLOTS, recipe.inputs().size());
        int columns = Math.min(4, size);
        int rows = Math.ceilDiv(size, columns);
        int center = inputCenter(recipe);
        for (int i = 0; i < size; i++) {
            var spec = recipe.inputs().get(i);
            int x = center - columns * 9 + 1 + (i % columns) * 18;
            int y = (rows == 3 ? 33 : 26) - rows * 9 + 1 + (i / columns) * 18;
            var slot = input(builder, x, y).setSlotName("input_" + i);
            if (spec.itemId() != null) {
                BuiltInRegistries.ITEM.getOptional(spec.itemId()).ifPresent(item ->
                        slot.addItemStack(new ItemStack(item, spec.count())));
            } else {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(spec.tagId()));
                slot.addItemStacks(Arrays.stream(Ingredient.of(tag).getItems())
                        .map(stack -> stack.copyWithCount(spec.count())).toList());
            }
            if (spec.count() > 1) {
                slot.addRichTooltipCallback((view, tooltip) -> view.getDisplayedItemStack().ifPresent(stack ->
                        tooltip.add(Component.translatable("jei.piranport.cost.exact_count", spec.count(),
                                stack.getHoverName()).withStyle(ChatFormatting.YELLOW))));
            }
        }

        BuiltInRegistries.ITEM.getOptional(recipe.outputItem()).ifPresent(item -> {
            Item extra = recipe.allowBonusYield() ? PortRefineryBlockEntity.resolveNuggetItem(recipe) : null;
            var main = output(builder, extra != null ? 127 : 138, 18).addItemStack(new ItemStack(item, recipe.outputCount()));
            if (recipe.outputCount() > 64) {
                main.addRichTooltipCallback((view, tooltip) -> tooltip.add(
                        Component.translatable("jei.piranport.output", recipe.outputCount(), item.getDescription())));
            }
            if (extra != null) {
                bonus(builder, 151, 18).setSlotName("bonus").addItemStack(new ItemStack(extra))
                        .addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(
                                "jei.piranport.port_refinery.bonus_hint").withStyle(ChatFormatting.GOLD)));
            } else if (recipe.allowBonusYield()) {
                main.addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(
                        "jei.piranport.port_refinery.extra_item", item.getDescription()).withStyle(ChatFormatting.GOLD)));
            }
        });
    }

    private static int inputCenter(PortRefineryRecipeDefinition recipe) {
        if (recipe.fuelCostMb() == 0) return 45;
        return recipe.inputs().size() > 2 ? 66 : 58;
    }

    @Override
    public void draw(PortRefineryRecipeDefinition recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        background(g);
        int start = barStart(recipe);
        progressBar(g, start, 21, 119 - start);
        clock(g, recipe.inputs().size() > 4 ? 136 : (start + 119) / 2, 45, 52, recipe.baseTicks() / 20.0);
        if (recipe.fuelCostMb() > 0) {
            boolean crowded = recipe.inputs().size() > 4;
            number(g, recipe.fuelCostMb() + " mB", crowded ? 16 : 20, 48, crowded ? 25 : 34, NavalGuiTheme.GOLD);
        }
        if (slots.findSlotByName("bonus").isPresent()) {
            g.drawString(font(), "+", 156, 6, NavalGuiTheme.GOLD, false);
        }
    }

    private static int barStart(PortRefineryRecipeDefinition recipe) {
        return inputCenter(recipe) + Math.min(4, recipe.inputs().size()) * 9 + 5;
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, PortRefineryRecipeDefinition recipe, IRecipeSlotsView slots,
                           double x, double y) {
        if (x >= barStart(recipe) && x < 119 && y >= 14 && y < 38) {
            tooltip.add(Component.translatable(recipe.allowBonusYield()
                    ? "jei.piranport.port_refinery.bonus" : "jei.piranport.port_refinery.fixed"));
        }
    }
}
