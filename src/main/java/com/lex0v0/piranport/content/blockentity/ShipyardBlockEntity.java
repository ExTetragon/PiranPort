package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardBrowseState;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.menu.ShipyardMenu;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.state.BlockState;

// 单工位统一建造所有船型；许可按舰种检查，产物为对应舰装核心。
public final class ShipyardBlockEntity extends ManufacturingBlockEntity<ShipyardRecipe, ShipyardBrowseState> {
    public static final int FUEL_CAPACITY = 32000;

    public ShipyardBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.SHIPYARD.get(), pos, state, FUEL_CAPACITY); }

    @Override protected Item blueprintItem() { return ModItems.SHIP_BLUEPRINT.get(); }
    @Override protected RecipeType<ShipyardRecipe> recipeType() { return ModRecipeTypes.SHIPYARD.get(); }
    @Override protected boolean permittedTarget(ItemStack blueprint, ResourceLocation ship) {
        var definition = ShipDefinitions.byId(ship);
        return definition != null && BlueprintRules.allowsType(blueprint, BlueprintType.byId(definition.type().id()));
    }
    @Override protected ShipyardRecipe loadRecipe(CompoundTag snapshot) { return ShipyardRecipe.fromSnapshot(snapshot); }
    @Override protected ShipyardBrowseState newBrowseState() { return new ShipyardBrowseState(); }
    @Override protected ShipyardBrowseState loadBrowseState(CompoundTag tag) { return ShipyardBrowseState.load(tag); }
    @Override protected DataComponentType<CustomData> storageComponent() { return ModDataComponents.SHIPYARD_STORAGE.get(); }
    @Override protected int slotLimit(int slot) { return slot == OUTPUT_SLOT ? 1 : 64; }

    @Override
    public void onOutputTaken(ServerPlayer player, ItemStack output) {
        RiggingCoreRules.definition(output).ifPresent(ship -> {
            ModAdvancements.grant(player, ModAdvancements.FIRST_SHIP_BUILT);
            if (ship.size() == ShipSize.LARGE) {
                ModAdvancements.grant(player, ModAdvancements.CAPITAL_SHIP_BUILT);
            }
        });
    }

    @Override public Component getDisplayName() { return Component.translatable("block.piranport.shipyard"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) { return player.isSpectator() ? null : new ShipyardMenu(id, playerInventory, this); }
}
