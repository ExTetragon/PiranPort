package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.content.recipe.FactoryEntry;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.registry.ModItems;
import mezz.jei.api.helpers.IGuiHelper;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

final class DevelopmentFactoryJeiCategory extends ManufacturingJeiCategory<DevelopmentFactoryRecipe> {
    DevelopmentFactoryJeiCategory(IGuiHelper helper) {
        super(helper, "development_factory", DevelopmentFactoryRecipe.class, ModItems.DEVELOPMENT_FACTORY.get());
    }

    @Override protected @Nullable BlueprintType blueprint(DevelopmentFactoryRecipe recipe) {
        FactoryEntry entry = FactoryCatalog.byId(recipe.target());
        return entry == null ? null : BlueprintType.forCategory(entry.category());
    }

    @Override protected @Nullable NavalTier tier(DevelopmentFactoryRecipe recipe) {
        return EquipmentDefinitions.find(recipe.target()).map(EquipmentDefinition::tier).orElse(null);
    }

    @Override protected Component name(DevelopmentFactoryRecipe recipe) {
        FactoryEntry entry = FactoryCatalog.byId(recipe.target());
        return entry == null ? Component.literal(recipe.target().getPath()) : Component.translatable(entry.translationKey());
    }
}
