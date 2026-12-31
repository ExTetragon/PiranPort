package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.screen.UiFrame;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.List;
import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.fluids.FluidStack;

// 保留 JEI 原生槽位的检索、轮换与悬停，底板与控件直接使用港区 GUI 的绘制方法。
abstract class AbstractNavalJeiCategory<T> implements IRecipeCategory<T> {
    static final int WIDTH = 176;
    private static final String[] CLOCK = {
            "..#####..", ".#.....#.", "#...#...#", "#...#...#", "#...###.#",
            "#.......#", "#.......#", ".#.....#.", "..#####.."
    };
    private final RecipeType<T> recipeType;
    private final Component title;
    final ItemLike iconItem;
    private final IDrawable icon;
    private final int height;
    private final ITickTimer timer;

    protected AbstractNavalJeiCategory(IGuiHelper helper, String id, Class<? extends T> type,
                                       ItemLike machine, int height) {
        recipeType = new RecipeType<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, id), type);
        title = Component.translatable("jei.piranport.category." + id);
        iconItem = machine;
        icon = helper.createDrawableItemLike(machine);
        this.height = height;
        // JEI 中统一用三秒演示一个周期，避免半秒闪烁或数分钟不动。时钟始终显示真实配方时间。
        timer = helper.createTickTimer(60, 100, false);
    }

    @Override public RecipeType<T> getRecipeType() { return recipeType; }
    @Override public Component getTitle() { return title; }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return WIDTH; }
    @Override public int getHeight() { return height; }
    @Override public boolean needsRecipeBorder() { return false; }

    protected final float progress() {
        return timer.getValue() / (float) timer.getMaxValue();
    }

    protected final void flow(GuiGraphics g, int x, int y, int color) {
        int lit = (int) (progress() * 6) % 3;
        for (int i = 0; i < 3; i++) {
            NavalGuiTheme.drawChevronRight(g, x + i * 6, y, i == lit ? color : NavalGuiTheme.DIVIDER);
        }
    }

    protected static String percent(double rate) {
        if (rate > 0 && rate < 0.0001) return "<0.01%";
        return java.math.BigDecimal.valueOf(Math.round(rate * 10000), 2).stripTrailingZeros().toPlainString() + "%";
    }

    // 与 abyssal_humanoid_body 的头部及外层正面 UV 一致。
    protected static void abyssalFace(GuiGraphics g, ResourceLocation skin, int x, int y, int color) {
        g.blit(skin, x, y, 32, 32, 8, 8, 8, 8, 128, 128);
        g.blit(skin, x, y, 32, 32, 40, 8, 8, 8, 128, 128);
        NavalGuiTheme.drawOutline(g, x - 1, y - 1, 34, 34, color);
    }

    protected final void background(GuiGraphics g) {
        // 窄版只保留菱纹、暗角和短角标，避免整幅角花压住底部数字。
        ManufacturingGuiStyle.backdrop(g, 0, 0, WIDTH, height, false);
        NavalGuiTheme.drawOutline(g, 0, 0, WIDTH, height, NavalGuiTheme.OUTER_EDGE);
        g.fill(1, 1, 13, 2, NavalGuiTheme.ACCENT_CYAN);
        g.fill(1, 2, 2, 7, NavalGuiTheme.ACCENT_CYAN);
        g.fill(WIDTH - 13, height - 2, WIDTH - 1, height - 1, NavalGuiTheme.ACCENT_CYAN);
        g.fill(WIDTH - 2, height - 7, WIDTH - 1, height - 2, NavalGuiTheme.ACCENT_CYAN);
    }

    private enum Slot implements IDrawable {
        INPUT, OUTPUT, BONUS;

        @Override public int getWidth() { return 18; }
        @Override public int getHeight() { return 18; }
        @Override public void draw(GuiGraphics g, int x, int y) {
            NavalGuiTheme.drawSlot(g, x, y);
            if (this != INPUT) {
                NavalGuiTheme.drawOutline(g, x - 1, y - 1, 20, 20,
                        this == BONUS ? NavalGuiTheme.GOLD : NavalGuiTheme.ACCENT_CYAN);
            }
        }
    }

    protected static IRecipeSlotBuilder input(IRecipeLayoutBuilder builder, int x, int y) {
        return builder.addInputSlot(x, y).setBackground(Slot.INPUT, -1, -1);
    }

    protected static IRecipeSlotBuilder metalInput(IRecipeLayoutBuilder builder, int x, int y, Item nugget, int total) {
        return input(builder, x, y).addRichTooltipCallback((view, tooltip) ->
                tooltip.add(Component.translatable("jei.piranport.metal", total, nugget.getDescription())
                        .withStyle(ChatFormatting.YELLOW)));
    }

    protected static IRecipeSlotBuilder output(IRecipeLayoutBuilder builder, int x, int y) {
        return builder.addOutputSlot(x, y).setBackground(Slot.OUTPUT, -1, -1);
    }

    protected static IRecipeSlotBuilder bonus(IRecipeLayoutBuilder builder, int x, int y) {
        return builder.addOutputSlot(x, y).setBackground(Slot.BONUS, -1, -1);
    }

    // 用真实的流体槽承载刻度罐，槽内数量是配方毫桶数。液面只演示进出方向。
    protected final void tank(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y,
                              int width, int height, FluidStack fluid) {
        builder.addSlot(role, x, y).setSlotName(role == RecipeIngredientRole.INPUT ? "fuel" : "product")
                .setCustomRenderer(NeoForgeTypes.FLUID_STACK, new Tank(width, height, timer, role))
                .addIngredient(NeoForgeTypes.FLUID_STACK, fluid);
    }

    private record Tank(int width, int height, ITickTimer timer, RecipeIngredientRole role)
            implements IIngredientRenderer<FluidStack> {
        @Override public int getWidth() { return width; }
        @Override public int getHeight() { return height; }

        @Override public void render(GuiGraphics g, FluidStack stack) {
            int level = role == RecipeIngredientRole.OUTPUT ? timer.getValue() : timer.getMaxValue() - timer.getValue();
            if (stack.getFluid() == ModFluids.CRUDE_OIL.get()) {
                UiFrame.drawFluidTank(g, 0, 0, width, height, level, timer.getMaxValue(), 0xff282d38, 0xff475063);
            } else {
                ManufacturingGuiStyle.verticalFuel(g, 0, 0, width, height, level, timer.getMaxValue());
            }
        }

        @Override public List<Component> getTooltip(FluidStack stack, TooltipFlag flag) {
            String key = role == RecipeIngredientRole.OUTPUT ? "jei.piranport.fluid.output" : "jei.piranport.fluid.input";
            return List.of(Component.translatable(key, stack.getAmount(), stack.getHoverName()));
        }
    }

    protected static void drawItem(GuiGraphics g, ItemStack stack, int x, int y, int size) {
        g.pose().pushPose();
        try {
            g.pose().translate(x, y, 0);
            g.pose().scale(size / 16F, size / 16F, 1);
            g.renderFakeItem(stack, 0, 0);
        } finally {
            g.pose().popPose();
        }
    }

    protected static void previewItem(GuiGraphics g, IRecipeSlotsView slots, int x, int y, int size) {
        slots.findSlotByName("product").flatMap(slot -> slot.getDisplayedItemStack()).ifPresent(stack -> {
            try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                drawItem(g, stack, x, y, size);
            }
        });
    }

    protected static Font font() { return Minecraft.getInstance().font; }

    protected static void number(GuiGraphics g, String value, int cx, int y, int maxWidth, int color) {
        float scale = Math.min(1F, maxWidth / (float) Math.max(1, font().width(value)));
        NavalGuiTheme.drawScaledCentered(g, font(), value, cx, y, scale, color, false);
    }

    protected static String points(long value) {
        return Component.translatable("jei.piranport.points", value).getString();
    }

    protected static String formatSeconds(double seconds) {
        String value = seconds == Math.round(seconds) ? Long.toString(Math.round(seconds)) : Double.toString(seconds);
        return Component.translatable("jei.piranport.duration", value).getString();
    }

    protected static void clock(GuiGraphics g, int cx, int y, int maxWidth, double seconds) {
        String time = formatSeconds(seconds);
        int w = Math.min(maxWidth - 12, font().width(time));
        int x = cx - (w + 12) / 2;
        NavalGuiTheme.drawBitmap(g, x, y, CLOCK, NavalGuiTheme.CYAN);
        number(g, time, x + 12 + w / 2, y + 1, maxWidth - 12, NavalGuiTheme.TEXT_MAIN);
    }

    protected final void progressBar(GuiGraphics g, int x, int y, int width) {
        ManufacturingGuiStyle.drawGradientProgressBar(g, x + 1, y + 1, width - 2, 8, progress());
        NavalGuiTheme.drawOutline(g, x, y, width, 10, NavalGuiTheme.ACCENT_CYAN);
    }
}
