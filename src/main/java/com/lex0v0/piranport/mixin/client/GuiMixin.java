package com.lex0v0.piranport.mixin.client;

import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

// 原版底部快捷栏与副手槽位绘制期间开启稀有度底板与装备偏移柔影。
@Mixin(Gui.class)
public abstract class GuiMixin {
    @WrapMethod(method = "renderSlot(Lnet/minecraft/client/gui/GuiGraphics;IILnet/minecraft/client/DeltaTracker;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;I)V")
    private void piranport$enableHotbarSlotBackdrop(GuiGraphics guiGraphics, int x, int y, DeltaTracker deltaTracker,
                                                    Player player, ItemStack stack, int seed, Operation<Void> original) {
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            original.call(guiGraphics, x, y, deltaTracker, player, stack, seed);
        }
    }
}
