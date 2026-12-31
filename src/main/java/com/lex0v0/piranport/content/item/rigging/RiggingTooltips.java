package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.domain.ship.ShipSize;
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

    public static void appendCapacity(List<Component> lines, ShipSize size, int fuelAmount,
                                      int weapons, int equipment, int ammo, int cargo) {
        if (size.fuel() > 0) {
            lines.add(line("fuel", String.format(Locale.ROOT, "%,d", fuelAmount), String.format(Locale.ROOT, "%,d", size.fuel())));
        }
        lines.add(line("weapons_equipment", weapons, size.weapons(), equipment, size.equipment()));
        lines.add(line("ammunition_cargo", ammo, size.ammunition(), cargo, size.cargo()));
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
        var stats = RiggingStatsCalculator.calculate(core).orElseThrow();
        lines.add(line("durability", number(stats.durability())));
        lines.add(line("armor", number(stats.armor())));
        lines.add(line("speed", String.format(Locale.ROOT, "%.2f", stats.speed())));
        appendCapacity(lines, ship.size(), RiggingCoreRules.fuel(core).getFluid().getAmount(),
                RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS).occupiedSlots(),
                RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT).occupiedSlots(),
                RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION).occupiedSlots(),
                RiggingCoreRules.inventory(core, RiggingRegion.CARGO).occupiedSlots());
        return lines;
    }
}
