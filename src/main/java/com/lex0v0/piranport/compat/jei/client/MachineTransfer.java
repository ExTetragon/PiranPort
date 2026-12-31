package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.content.menu.MachineFill;
import com.lex0v0.piranport.network.payload.MachineFillPayload;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

record MachineTransfer<C extends AbstractContainerMenu, R>(Class<C> menuClass, MenuType<C> menuType,
        AbstractNavalJeiCategory<R> category, IRecipeTransferHandlerHelper helper) implements IRecipeTransferHandler<C, R> {

    static <C extends AbstractContainerMenu, R> void register(IRecipeTransferRegistration registration,
            Class<C> menu, MenuType<C> type, AbstractNavalJeiCategory<R> category) {
        registration.addRecipeTransferHandler(new MachineTransfer<>(menu, type, category, registration.getTransferHelper()),
                category.getRecipeType());
    }

    @Override public Class<C> getContainerClass() { return menuClass; }
    @Override public Optional<MenuType<C>> getMenuType() { return Optional.of(menuType); }
    @Override public RecipeType<R> getRecipeType() { return category.getRecipeType(); }

    @Override
    public @Nullable IRecipeTransferError transferRecipe(C menu, R recipe, IRecipeSlotsView slots, Player player,
                                                         boolean maxTransfer, boolean doTransfer) {
        var connection = Minecraft.getInstance().getConnection();
        var target = category.getRegistryName(recipe);
        if (connection == null || !connection.hasChannel(MachineFillPayload.TYPE) || target == null
                || player.containerMenu != menu || player.isSpectator()) return helper.createInternalError();

        var result = MachineFill.preview(menu, player, target, recipe);
        if (!result.allowed()) {
            var message = result.lines().getFirst();
            if (!result.missing().isEmpty()) {
                var missing = slots.getSlotViews(RecipeIngredientRole.INPUT).stream()
                        .filter(slot -> slot.getSlotName().filter(name -> name.equals(result.missing())
                                || name.equals(result.missing() + "_remainder")).isPresent()).toList();
                if (!missing.isEmpty()) return helper.createUserErrorForMissingSlots(message, missing);
            }
            return helper.createUserErrorWithTooltip(message);
        }
        if (!doTransfer) return new Hint(result.lines());
        // 当前普通点击和 Shift 都只备一批，实际消耗由机器开工逻辑处理。
        PacketDistributor.sendToServer(new MachineFillPayload(menu.containerId, target));
        return null;
    }

    private record Hint(List<Component> lines) implements IRecipeTransferError {
        @Override public Type getType() { return Type.COSMETIC; }
        @Override public int getButtonHighlightColor() { return 0; }
        @Override public void getTooltip(ITooltipBuilder tooltip) { tooltip.addAll(lines); }
    }
}
