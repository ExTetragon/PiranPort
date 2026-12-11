package com.lex0v0.piranport.mixin.client;

import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// 可选 JEI 槽位/批渲染作用域（由 PiranPortMixinPlugin 仅在加载 JEI 时启用；纯字符串目标且 require=0，满足 R19 并在上游改名时安全降级）。
@Pseudo
@Mixin(targets = "mezz.jei.library.render.ItemStackRenderer", remap = false)
public abstract class JeiItemStackRendererMixin {
    @WrapMethod(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/item/ItemStack;)V", require = 0)
    private void piranport$enableJeiRenderBackdrop(GuiGraphics guiGraphics, ItemStack ingredient, Operation<Void> original) {
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            original.call(guiGraphics, ingredient);
        }
    }

    @WrapMethod(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/item/ItemStack;II)V", require = 0)
    private void piranport$enableJeiPositionedRenderBackdrop(GuiGraphics guiGraphics, ItemStack ingredient, int posX, int posY, Operation<Void> original) {
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            original.call(guiGraphics, ingredient, posX, posY);
        }
    }

    @WrapMethod(method = "renderBatch(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List;)V", require = 0)
    private void piranport$enableJeiBatchRenderBackdrop(GuiGraphics guiGraphics, List<?> elements, Operation<Void> original) {
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            original.call(guiGraphics, elements);
        }
    }
}
