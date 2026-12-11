package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.util.ClassificationText;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

// 纯查询构建详情，客户端只负责决定是否按下 Shift。
public final class RiggingTooltips {
    private RiggingTooltips() {}
    private static Component line(String field, Object... values) {
        return Component.translatable("tooltip.piranport.rigging." + field, values).withStyle(ChatFormatting.GRAY);
    }
    private static final ThreadLocal<DecimalFormat> NUMBER_FORMAT =
            ThreadLocal.withInitial(() -> new DecimalFormat("0.######", DecimalFormatSymbols.getInstance(Locale.ROOT)));
    private static String number(double value) { return NUMBER_FORMAT.get().format(value); }
    public static boolean hasProgressSummary(ItemStack core) {
        int prof = RiggingCoreRules.getProficiency(core);
        var tactics = RiggingCoreRules.tactics(core);
        return prof > 0 || !tactics.equippedTactics().isEmpty() || tactics.activeTraining().isPresent();
    }

    public static List<Component> details(ItemStack core) {
        var lines = new ArrayList<Component>();
        var definition = RiggingCoreRules.definition(core);
        int prof = RiggingCoreRules.getProficiency(core);
        if (definition.isEmpty()) {
            lines.add(line("invalid." + RiggingCoreRules.status(core).name().toLowerCase(Locale.ROOT)));
            var identity = core.get(ModDataComponents.RIGGING_IDENTITY);
            if (identity != null) lines.add(line("raw_identity", identity.shipId().toString(), identity.typeId().toString()));
            if (prof > 0) lines.add(line("proficiency", prof, RiggingProficiency.MAX));
            return lines;
        }
        var ship = definition.orElseThrow();
        lines.add(Component.translatable("ship_class_line."+ship.id().getNamespace()+"."+ship.id().getPath()).withStyle(ChatFormatting.GRAY));
        lines.add(ClassificationText.ship(ship).withStyle(ChatFormatting.GRAY));
        if (prof > 0 && !hasProgressSummary(core)) {
            lines.add(line("proficiency", prof, RiggingProficiency.MAX));
        }
        var stats = RiggingStatsCalculator.calculate(core).orElseThrow();
        lines.add(line("durability", number(stats.durability())));
        lines.add(line("armor", number(stats.armor())));
        lines.add(line("speed", String.format(Locale.ROOT, "%.2f", stats.speed())));
        int fuelAmount = RiggingCoreRules.fuel(core).getFluid().getAmount();
        if (fuelAmount > 0) {
            lines.add(line("fuel", fuelAmount, ship.size().fuel()));
        }
        for (var region : RiggingRegion.values()) {
            int occupied = RiggingCoreRules.inventory(core, region).occupiedSlots();
            if (occupied > 0) {
                lines.add(line(region.name().toLowerCase(Locale.ROOT), occupied, region.capacity(ship.size())));
            }
        }
        return lines;
    }
}
