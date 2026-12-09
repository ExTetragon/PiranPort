package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;

// JEI 海军风定制配方类别共用基类：统一宽高、暗色面板绘制、图标与耗时文本格式化。
abstract class AbstractNavalJeiCategory<T> implements IRecipeCategory<T> {
    protected static final int PANEL_BG = 0xFF0E1D2F;
    protected static final int PANEL_BORDER = 0xFF28557A;
    protected static final int TEXT_MAIN = 0xFFEAF4FF;
    protected static final int TEXT_MUTED = 0xFF9BB8D3;
    protected static final int TEXT_GOLD = 0xFFF5C445;
    protected static final int TEXT_AQUA = 0xFF5CE1E6;

    private final RecipeType<T> recipeType;
    private final Component title;
    private final IDrawable icon;
    private final IDrawable slotDrawable;
    private final int width;
    private final int height;

    protected AbstractNavalJeiCategory(IGuiHelper guiHelper, String idPath, Class<? extends T> recipeClass,
                                       String titleKey, ItemLike iconItem, int width, int height) {
        this.recipeType = new RecipeType<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, idPath), recipeClass);
        this.title = Component.translatable(titleKey);
        this.icon = guiHelper.createDrawableItemLike(iconItem);
        this.slotDrawable = guiHelper.getSlotDrawable();
        this.width = width;
        this.height = height;
    }

    @Override
    public RecipeType<T> getRecipeType() {
        return recipeType;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    protected IDrawable slotDrawable() {
        return slotDrawable;
    }

    protected static void drawNavalCard(GuiGraphics g, int width, int height) {
        g.fill(0, 0, width, height, PANEL_BG);
        g.renderOutline(0, 0, width, height, PANEL_BORDER);
    }

    protected static void drawSlotBox(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF08121E);
        g.renderOutline(x - 1, y - 1, 18, 18, 0xFF346790);
    }

    protected static void drawArrowIcon(GuiGraphics g, int x, int y) {
        g.drawString(font(), "→", x, y, TEXT_AQUA, false);
    }

    protected static Font font() {
        return Minecraft.getInstance().font;
    }

    protected static String formatSeconds(double seconds) {
        return Math.abs(seconds - Math.round(seconds)) < 0.05
                ? Math.round(seconds) + "s"
                : String.format(java.util.Locale.ROOT, "%.1fs", seconds);
    }
}
