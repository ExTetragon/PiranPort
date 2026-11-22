package com.lex0v0.piranport.blockentity;

import com.lex0v0.piranport.blockentity.developmentfactory.FactoryBrowseState;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.item.blueprint.BlueprintType;
import com.lex0v0.piranport.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.state.BlockState;

// 单工位开发装备；许可按装备类别检查，产物由开发目录创建。
public final class DevelopmentFactoryBlockEntity extends ManufacturingBlockEntity<DevelopmentFactoryRecipe, FactoryBrowseState> {
    public static final int FUEL_CAPACITY = 16000;

    public DevelopmentFactoryBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.DEVELOPMENT_FACTORY.get(), pos, state, FUEL_CAPACITY); }

    @Override protected Item blueprintItem() { return ModItems.EQUIPMENT_BLUEPRINT.get(); }
    @Override protected RecipeType<DevelopmentFactoryRecipe> recipeType() { return ModRecipeTypes.DEVELOPMENT_FACTORY.get(); }
    @Override protected boolean permittedTarget(ItemStack blueprint, ResourceLocation entry) {
        var definition = FactoryCatalog.byId(entry);
        return definition != null && BlueprintRules.allowsType(blueprint, BlueprintType.forCategory(definition.category()));
    }
    @Override protected DevelopmentFactoryRecipe loadRecipe(CompoundTag snapshot) { return DevelopmentFactoryRecipe.fromSnapshot(snapshot); }
    @Override protected FactoryBrowseState newBrowseState() { return new FactoryBrowseState(); }
    @Override protected FactoryBrowseState loadBrowseState(CompoundTag tag) { return FactoryBrowseState.load(tag); }
    @Override protected DataComponentType<CustomData> storageComponent() { return ModDataComponents.DEVELOPMENT_FACTORY_STORAGE.get(); }

    @Override public Component getDisplayName() { return Component.translatable("block.piranport.development_factory"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) { return new DevelopmentFactoryMenu(id, playerInventory, this); }
}
