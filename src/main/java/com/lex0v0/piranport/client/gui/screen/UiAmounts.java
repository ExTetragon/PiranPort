package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ManufacturingText;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

final class UiAmounts {
    private UiAmounts() {}

    static Component amount(long count, Item item) {
        return Component.translatable("gui.piranport.ui.amount", count, item.getDescription());
    }

    static Component metal(String name, long units) {
        return switch (name) {
            case "steel" -> metal(units, ModItems.STEEL_INGOT.get(), ModItems.STEEL_NUGGET.get());
            case "aluminum" -> metal(units, ModItems.ALUMINUM_INGOT.get(), ModItems.ALUMINUM_NUGGET.get());
            case "copper" -> metal(units, Items.COPPER_INGOT, ModItems.COPPER_NUGGET.get());
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static Component metal(long units, Item ingot, Item nugget) {
        return Component.literal(ManufacturingText.metalParts(units, ingot.getDescription().getString(),
                nugget.getDescription().getString(), Component.translatable("gui.piranport.ui.sep").getString()));
    }

    static Component cost(Component amount) {
        return Component.translatable("gui.piranport.ui.consume", amount).withStyle(ChatFormatting.GOLD);
    }

    static Component missing(Component amount) {
        return Component.translatable("gui.piranport.ui.short", amount).withStyle(ChatFormatting.RED);
    }

    static Component gain(long count, Component item) {
        return Component.translatable("gui.piranport.ui.gain",
                Component.translatable("gui.piranport.ui.amount", count, item)).withStyle(ChatFormatting.GREEN);
    }

    static Component join(List<Component> parts) {
        var text = Component.empty();
        for (var part : parts) {
            if (!text.getSiblings().isEmpty()) text.append(Component.translatable("gui.piranport.ui.sep"));
            text.append(part);
        }
        return text;
    }
}
