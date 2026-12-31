package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.content.item.AdmiraltyTerminalItem;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.registry.ModDataComponents;
import net.minecraft.world.level.Level;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingTooltips;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

// 客户端改写核心标题颜色并切换详情，归属行由通用提示事件处理。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class RiggingClientEvents {
    private RiggingClientEvents() {}
    @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        if (stack.getItem() instanceof AdmiraltyTerminalItem && stack.has(ModDataComponents.ADMIRALTY_LINK.get())) {
            boolean away = event.getEntity() != null && event.getEntity().level().dimension() != Level.OVERWORLD;
            String key = ClientRiggingCache.self().fireControlActive() ? "combat"
                    : away && !AdmiraltyTerminalItem.isCrossDimensional(stack) ? "return" : "use_hint";
            event.getToolTip().add(Component.translatable("tooltip.piranport.admiralty_terminal." + key));
        }
        applyTooltip(stack, event.getToolTip(), Screen.hasShiftDown());
    }
    public static void applyTooltip(ItemStack stack, List<Component> lines, boolean shift) {
        if (!RiggingCoreRules.isCore(stack) || lines.isEmpty()) return;
        int titleColor = RiggingCoreRules.definition(stack)
                .map(ship -> ship.tier().colorRgb())
                .orElse(RiggingCoreItem.NAME_COLOR);
        lines.set(0, lines.getFirst().copy().withStyle(style -> style.withColor(titleColor)));
        if (!shift) return;
        lines.removeIf(l -> l.getContents() instanceof TranslatableContents text
                && text.getKey().equals("tooltip.piranport.equipment.hold_shift"));
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).getContents() instanceof TranslatableContents text && text.getKey().equals("item.piranport.rigging_core")) {
                lines.remove(i);
                lines.addAll(i, RiggingTooltips.details(stack));
                return;
            }
        }
    }
}
