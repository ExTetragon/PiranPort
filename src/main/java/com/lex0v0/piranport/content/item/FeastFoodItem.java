package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.domain.food.FoodBonusData;
import com.lex0v0.piranport.registry.ModDataMaps;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;

// 港区餐厅菜肴与饮品物品：统一支持饮用动画与 DataMap food_effects 动态食效提示。
public final class FeastFoodItem extends Item {
    private final boolean drink;

    public FeastFoodItem(Properties properties, boolean drink) {
        super(properties);
        this.drink = drink;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return drink ? UseAnim.DRINK : super.getUseAnimation(stack);
    }

    @Override
    public SoundEvent getEatingSound() {
        return drink ? SoundEvents.GENERIC_DRINK : super.getEatingSound();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        appendFoodEffectTooltip(stack, tooltip);
    }

    public static void appendFoodEffectTooltip(ItemStack stack, List<Component> tooltip) {
        FoodBonusData bonus = stack.getItemHolder().getData(ModDataMaps.FOOD_EFFECTS);
        if (bonus == null || bonus.isEmpty()) {
            return;
        }
        for (FoodBonusData.EffectEntry entry : bonus.effects()) {
            MutableComponent name = BuiltInRegistries.MOB_EFFECT.getOptional(entry.effectId())
                    .map(eff -> Component.translatable(eff.getDescriptionId()))
                    .orElseGet(() -> Component.literal(entry.effectId().getPath()));
            int seconds = Math.max(1, Math.round(entry.durationTicks() / 20.0F));
            MutableComponent line = Component.translatable(
                    "tooltip.piranport.food_effect.entry",
                    name, entry.amplifier() + 1, seconds);
            if (entry.probability() < 0.999F) {
                line.append(" ").append(Component.translatable(
                        "tooltip.piranport.food_effect.chance",
                        Math.round(entry.probability() * 100.0F)));
            }
            if (entry.transformedOnly()) {
                line.append(" ").append(Component.translatable("tooltip.piranport.food_effect.transformed_only"));
            }
            tooltip.add(line.withStyle(ChatFormatting.AQUA));
        }
        if (bonus.diveRestoreTicks() > 0) {
            int diveSec = Math.max(1, Math.round(bonus.diveRestoreTicks() / 20.0F));
            tooltip.add(Component.translatable("tooltip.piranport.food_effect.dive", diveSec)
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        if (bonus.transformedBonusHeal() > 0.0F) {
            tooltip.add(Component.translatable("tooltip.piranport.food_effect.heal",
                            formatHeal(bonus.transformedBonusHeal()))
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    private static String formatHeal(float heal) {
        return Math.abs(heal - Math.round(heal)) < 0.05F
                ? Integer.toString(Math.round(heal))
                : String.format(java.util.Locale.ROOT, "%.1f", heal);
    }
}
