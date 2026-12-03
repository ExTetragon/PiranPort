package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import com.lex0v0.piranport.content.worldgen.chart.SeaChartScanner;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

// 0.3.4 纯手持雷达海图定位仪（零全屏 GUI）：
// 手持主/副手直接以原版藏宝图形态呈现深海战术海图；右键切缩放半径（256/512/1024/2048，默认 512），Shift+右键切北向上/航向向上。
public class SeaChartLocatorItem extends Item {
    public SeaChartLocatorItem(Properties properties) {
        super(properties);
    }

    public static SeaChartSettings getSettings(ItemStack stack) {
        SeaChartSettings settings = stack.get(ModDataComponents.SEA_CHART_SETTINGS.get());
        return settings != null ? settings : SeaChartSettings.DEFAULT;
    }

    public static void setSettings(ItemStack stack, SeaChartSettings settings) {
        stack.set(ModDataComponents.SEA_CHART_SETTINGS.get(), settings);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        SeaChartSettings current = getSettings(stack);
        if (!level.isClientSide) {
            SeaChartSettings next;
            if (player.isSecondaryUseActive()) {
                next = current.toggleHeadingUp();
                setSettings(stack, next);
                player.displayClientMessage(Component.translatable(
                        next.headingUp()
                                ? "message.piranport.sea_chart_locator.mode_heading_up"
                                : "message.piranport.sea_chart_locator.mode_north_up"), true);
            } else {
                next = current.nextScale();
                setSettings(stack, next);
                player.displayClientMessage(Component.translatable(
                        "message.piranport.sea_chart_locator.scale", next.scaleBlocks()), true);
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 0.55F, 1.35F);
            if (player instanceof ServerPlayer sp) {
                SeaChartScanner.forceRefresh(sp, next);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        SeaChartSettings settings = getSettings(stack);
        tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator").withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable(
                "tooltip.piranport.sea_chart_locator.status",
                settings.scaleBlocks(),
                Component.translatable(settings.headingUp()
                        ? "tooltip.piranport.sea_chart_locator.heading_up"
                        : "tooltip.piranport.sea_chart_locator.north_up")
        ).withStyle(ChatFormatting.AQUA));
        if (tooltipFlag.hasShiftDown()) {
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.legend_header").withStyle(ChatFormatting.GOLD));
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.legend_portal").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.legend_supply").withStyle(ChatFormatting.YELLOW));
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.legend_outpost").withStyle(ChatFormatting.GOLD));
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.legend_base").withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.legend_vanilla").withStyle(ChatFormatting.GRAY));
        } else {
            tooltipComponents.add(Component.translatable("tooltip.piranport.sea_chart_locator.shift_hint").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
