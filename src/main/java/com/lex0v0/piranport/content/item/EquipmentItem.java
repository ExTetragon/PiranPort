package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.content.item.equipment.EquipmentFunctions;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.equipment.EquipmentTooltips;
import com.lex0v0.piranport.content.item.rigging.RiggingEquipment;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

// 一类注册物品对应多个型号，耐久和燃油随具体物品保存。
public final class EquipmentItem extends Item implements RiggingEquipment, EquipmentFunctions {
    // 飞机燃油条采用燃油金色，通过客户端 IItemDecorator 独立绘制；满耐久居底（y=13），受损抬至 y=10 在 y=12 净留 1px 底板透空缝防黑底粘连。
    public static final int AIRCRAFT_FUEL_BAR_COLOR = 0xE4B949;
    public static final int BAR_OFFSET_Y_BOTTOM = 13;
    public static final int BAR_OFFSET_Y_STACKED = 10;
    private final EquipmentCategory category;
    public EquipmentItem(EquipmentCategory category, Properties properties) { super(properties.stacksTo(1).setNoRepair()); this.category = category; }
    public EquipmentCategory category() { return category; }

    public static boolean isAircraftFuelBarVisible(ItemStack stack) {
        return stack.getItem() instanceof EquipmentItem item
                && item.category.group() == EquipmentCategory.Group.AIRCRAFT
                && EquipmentRules.fuelCapacity(stack) > 0;
    }

    public static int aircraftFuelBarWidth(int fuelAmount, int capacity) {
        if (capacity <= 0 || fuelAmount <= 0) return 0;
        return Math.clamp((int) Math.max(1L, Math.round(fuelAmount * 13.0 / capacity)), 1, 13);
    }

    public static int aircraftFuelBarWidth(ItemStack stack) {
        if (!isAircraftFuelBarVisible(stack)) return 0;
        return aircraftFuelBarWidth(EquipmentRules.fuel(stack).getFluid().getAmount(), EquipmentRules.fuelCapacity(stack));
    }

    public static int aircraftFuelBarOffsetY(boolean durabilityBarVisible) {
        return durabilityBarVisible ? BAR_OFFSET_Y_STACKED : BAR_OFFSET_Y_BOTTOM;
    }
    @Override public Component getName(ItemStack stack) {
        return EquipmentRules.definition(stack).map(value ->
                        (Component) Component.translatable(value.translationKey())
                                .withStyle(style -> style.withColor(value.tier().colorRgb())))
                .orElseGet(() -> Component.translatable("equipment.piranport." + (EquipmentRules.status(stack) == EquipmentRules.IdentityStatus.MISSING ? "uninitialized" : "invalid"),
                        Component.translatable(category.translationKey())));
    }
    @Override public ShipStats riggingStats(ItemStack stack) {
        return EquipmentRules.operational(stack) ? EquipmentRules.definition(stack).orElseThrow().modifiers() : ShipStats.ZERO;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.addAll(EquipmentTooltips.summary(stack));
    }
    @Override public void setDamage(ItemStack stack, int damage) {
        // 原版耗损继续结算时不得把刚保留的损坏件回退一格；维修将使用独立接口。
        if (stack.getMaxDamage() > 0 && stack.getDamageValue() >= stack.getMaxDamage() && damage < stack.getMaxDamage()) return;
        int before = EquipmentRules.remainingDurability(stack);
        super.setDamage(stack, damage);
        int after = EquipmentRules.remainingDurability(stack);
        if (before != after && EquipmentRules.definition(stack).isPresent())
            ModLog.debug(ModLog.Event.WEAR, "model", EquipmentRules.definition(stack).orElseThrow().id(),
                    "from", before, "to", after, "destroyed", after == 0 && !Config.RETAIN_BROKEN_EQUIPMENT.get());
    }
    @Override public <T extends LivingEntity> int damageItem(ItemStack stack, int amount, @Nullable T entity, Consumer<Item> onBroken) {
        if (entity != null && entity.hasInfiniteMaterials()) return 0;
        if (EquipmentRules.definition(stack).isEmpty()) return stack.getDamageValue() >= stack.getMaxDamage() ? -1 : 0;
        if (amount <= 0) return EquipmentRules.broken(stack) ? -1 : 0;
        int remaining = EquipmentRules.remainingDurability(stack);
        if (Config.RETAIN_BROKEN_EQUIPMENT.get() && amount >= remaining) {
            EquipmentRules.damage(stack, amount);
            // 原版随后以 max-1 进行耗尽判定，setDamage 保留 max，避免缩减堆叠。
            return -1;
        }
        return Math.min(amount, remaining);
    }
}
