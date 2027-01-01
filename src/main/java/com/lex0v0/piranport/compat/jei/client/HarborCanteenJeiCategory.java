package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 餐厅先存食材再消费储备点。流动的箭头表示兑换，没有虚构的加工时间。
final class HarborCanteenJeiCategory extends AbstractNavalJeiCategory<HarborCanteenJeiCategory.HarborCanteenJeiRecipe> {
    record HarborCanteenJeiRecipe(CanteenCuisineDefinition cuisine, CanteenCuisineDefinition.Dish dish,
                                  ItemStack outputStack) {}

    private final ItemStack wheat = new ItemStack(Items.WHEAT);
    private final List<ItemStack> ingredients;

    HarborCanteenJeiCategory(IGuiHelper helper) {
        super(helper, "harbor_canteen", HarborCanteenJeiRecipe.class, ModItems.HARBOR_CANTEEN_ITEM.get(), 64);
        ingredients = NpcCatalog.canteenIngredients().stream()
                .flatMap(ing -> BuiltInRegistries.ITEM.getOptional(ing.itemId()).stream())
                .map(ItemStack::new).toList();
    }

    static List<HarborCanteenJeiRecipe> dishes() {
        List<HarborCanteenJeiRecipe> dishes = new ArrayList<>();
        for (var cuisine : NpcCatalog.canteenCuisines()) {
            for (var dish : cuisine.dishes()) {
                BuiltInRegistries.ITEM.getOptional(dish.itemId()).ifPresent(item ->
                        dishes.add(new HarborCanteenJeiRecipe(cuisine, dish, new ItemStack(item, dish.count()))));
            }
        }
        return dishes;
    }

    @Override public ResourceLocation getRegistryName(HarborCanteenJeiRecipe recipe) { return recipe.dish().id(); }

    private static int supply(IRecipeSlotView slot) {
        return slot.getDisplayedItemStack()
                .flatMap(stack -> NpcCatalog.canteenIngredient(BuiltInRegistries.ITEM.getKey(stack.getItem())))
                .map(CanteenIngredientDefinition::supplyPoints).orElse(0);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, HarborCanteenJeiRecipe recipe, IFocusGroup focuses) {
        if (!ingredients.isEmpty()) {
            input(builder, 56, 27).setSlotName("deposit").addItemStacks(ingredients)
                    .addRichTooltipCallback((view, tooltip) -> {
                        tooltip.add(Component.translatable("gui.piranport.harbor_canteen.receive", supply(view))
                                .withStyle(ChatFormatting.GOLD));
                        tooltip.add(Component.translatable("jei.piranport.canteen.deposit").withStyle(ChatFormatting.GRAY));
                    });
        }
        output(builder, 148, 27).addItemStack(recipe.outputStack())
                .addRichTooltipCallback((view, tooltip) -> tooltip.add(header(recipe)));
    }

    private static Component header(HarborCanteenJeiRecipe recipe) {
        return Component.translatable("jei.piranport.canteen.header", Component.translatable(recipe.cuisine().titleKey()),
                recipe.dish().tier(), recipe.dish().costPoints());
    }

    @Override
    public void draw(HarborCanteenJeiRecipe recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        background(g);
        ManufacturingGuiStyle.previewGrid(g, 6, 6, 40, 38);
        ShipgirlSkinResolver.drawNpcAvatarOrListIcon(g, recipe.cuisine().chefShipId(), 10, 9, 32, 1F);
        number(g, Component.translatable(recipe.cuisine().titleKey()).getString(), 26, 49, 42, NavalGuiTheme.TEXT_MAIN);
        String dish = NavalGuiTheme.shorten(font(), recipe.outputStack().getHoverName().getString(), 84);
        g.drawString(font(), dish, 53, 8, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font(), "Lv." + recipe.dish().tier(), 143, 8, NavalGuiTheme.GOLD, false);
        g.fill(53, 20, 168, 21, NavalGuiTheme.DIVIDER);

        slots.findSlotByName("deposit").ifPresent(view -> {
            number(g, "+" + supply(view), 64, 49, 26, NavalGuiTheme.GREEN);
            chevrons(g, 76, 0);
        });
        boolean hover = mouseX >= 91 && mouseX < 129 && mouseY >= 26 && mouseY < 56;
        NavalGuiTheme.drawAnchorPill(g, font(), 91, 27, 38, 16, "", NavalGuiTheme.PILL_BG,
                0xff8c7438, NavalGuiTheme.GOLD, NavalGuiTheme.GOLD, hover);
        drawItem(g, wheat, 94, 29, 12);
        number(g, "-" + recipe.dish().costPoints(), 117, 31, 18, NavalGuiTheme.GOLD);
        chevrons(g, 132, 3);
    }

    private void chevrons(GuiGraphics g, int x, int phase) {
        int lit = (int) (progress() * 6);
        for (int i = 0; i < 3; i++) {
            NavalGuiTheme.drawChevronRight(g, x + i * 4, 33, lit == phase + i ? NavalGuiTheme.CYAN : NavalGuiTheme.DIVIDER);
        }
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, HarborCanteenJeiRecipe recipe, IRecipeSlotsView slots, double x, double y) {
        if (x < 47) {
            tooltip.add(Component.translatable(recipe.cuisine().chefNameKey()));
            tooltip.add(header(recipe));
        } else if (y <= 20) {
            tooltip.add(recipe.outputStack().getHoverName());
            tooltip.add(header(recipe));
        } else if (x >= 91 && x < 129 && y >= 26 && y < 56) {
            tooltip.add(header(recipe));
            tooltip.add(Component.translatable("jei.piranport.canteen.deposit").withStyle(ChatFormatting.GRAY));
        }
    }
}
