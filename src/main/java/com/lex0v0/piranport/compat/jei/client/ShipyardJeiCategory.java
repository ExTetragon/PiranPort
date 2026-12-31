package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModItems;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

final class ShipyardJeiCategory extends ManufacturingJeiCategory<ShipyardRecipe> {
    ShipyardJeiCategory(IGuiHelper helper) {
        super(helper, "shipyard", ShipyardRecipe.class, ModItems.SHIPYARD.get());
    }

    @Override protected @Nullable BlueprintType blueprint(ShipyardRecipe recipe) {
        ShipDefinition ship = ShipDefinitions.byId(recipe.ship());
        return ship == null ? null : BlueprintType.byId(ship.type().id());
    }

    @Override protected @Nullable NavalTier tier(ShipyardRecipe recipe) {
        ShipDefinition ship = ShipDefinitions.byId(recipe.ship());
        return ship == null ? null : ship.tier();
    }

    @Override protected Component name(ShipyardRecipe recipe) {
        ShipDefinition ship = ShipDefinitions.byId(recipe.ship());
        return ship == null ? Component.literal(recipe.ship().getPath()) : Component.translatable(ship.translationKey());
    }

    @Override protected void drawPreview(GuiGraphics g, IRecipeSlotsView slots, ShipyardRecipe recipe) {
        if (!ShipgirlSkinResolver.drawShipListIcon(g, recipe.ship(), 14, 8, 32, 1F)) {
            super.drawPreview(g, slots, recipe);
        }
    }
}
