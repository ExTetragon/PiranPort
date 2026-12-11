package com.lex0v0.piranport.mixin.client;

import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;

// 仅在容器真实 Slot 绘制期间开启稀有度底板与装备偏移柔影；renderFloatingItem（鼠标抓取浮空件）不包裹故保持纯裸图。
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
    @WrapMethod(method = "renderSlot(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/inventory/Slot;)V")
    private void piranport$enableSlotBackdrop(GuiGraphics guiGraphics, Slot slot, Operation<Void> original) {
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            original.call(guiGraphics, slot);
        }
    }
}
