package com.lex0v0.piranport.client.gui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jetbrains.annotations.Nullable;

// 共用小窗等比缩放容器基类：统一逆缩放命中判定、框外顶签丢物保护，以及按真实屏幕尺寸在缩放栈外渲染 Tooltip。
public abstract class ScaledContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected float screenScale = 1.0F;
    protected int rawScreenWidth;
    protected int rawScreenHeight;
    private int scaledCallDepth;
    protected int rawMouseX;
    protected int rawMouseY;

    protected ScaledContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    protected final void initScale(int visualWidth, int visualHeight) {
        rawScreenWidth = width;
        rawScreenHeight = height;
        screenScale = Math.max(0.25F, Math.min(1.0F,
                Math.min((width - 12) / (float) visualWidth, (height - 12) / (float) visualHeight)));
        width = (int) (width / screenScale);
        height = (int) (height / screenScale);
    }

    protected final float screenScale() { return screenScale; }
    protected final int rawMouseX() { return rawMouseX; }
    protected final int rawMouseY() { return rawMouseY; }

    // 临时恢复真实屏幕宽高绘制缩放外 Tooltip，避免 screenScale < 1 时右/下边缘自动翻折失效。
    protected final void runWithRawScreenSize(Runnable action) {
        if (screenScale >= 1.0F || rawScreenWidth <= 0 || rawScreenHeight <= 0) {
            action.run();
            return;
        }
        int savedW = width;
        int savedH = height;
        width = rawScreenWidth;
        height = rawScreenHeight;
        try {
            action.run();
        } finally {
            width = savedW;
            height = savedH;
        }
    }

    protected final void superRenderScaled(GuiGraphics g, int mx, int my, float partialTick) {
        scaledCallDepth++;
        try { super.render(g, mx, my, partialTick); } finally { scaledCallDepth--; }
    }

    protected final boolean superMouseClickedScaled(double x, double y, int button) {
        scaledCallDepth++;
        try { return super.mouseClicked(x, y, button); } finally { scaledCallDepth--; }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }

    protected final boolean superMouseDraggedScaled(double x, double y, int button, double dx, double dy) {
        scaledCallDepth++;
        try { return super.mouseDragged(x, y, button, dx, dy); } finally { scaledCallDepth--; }
    }

    protected final boolean superMouseReleasedScaled(double x, double y, int button) {
        scaledCallDepth++;
        try { return super.mouseReleased(x, y, button); } finally { scaledCallDepth--; }
    }

    protected final boolean superMouseScrolledScaled(double x, double y, double horizontal, double vertical) {
        scaledCallDepth++;
        try { return super.mouseScrolled(x, y, horizontal, vertical); } finally { scaledCallDepth--; }
    }

    protected final void renderScaledInside(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderScaled(g, mouseX, mouseY, partialTick, null);
    }

    protected final void renderScaled(
            GuiGraphics g, int mouseX, int mouseY, float partialTick, @Nullable Runnable extraTooltips) {
        rawMouseX = mouseX;
        rawMouseY = mouseY;
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        if (screenScale < 1.0F) {
            g.pose().pushPose();
            try {
                g.pose().scale(screenScale, screenScale, 1.0F);
                superRenderScaled(g, smx, smy, partialTick);
            } finally {
                g.pose().popPose();
            }
        } else {
            super.render(g, mouseX, mouseY, partialTick);
        }
        runWithRawScreenSize(() -> {
            renderTooltip(g, mouseX, mouseY);
            if (extraTooltips != null) extraTooltips.run();
        });
    }

    protected boolean blocksExternalHover() { return false; }

    // 子类按实际绘制位置提供相对窗口的配方入口。外部查看器用原始鼠标坐标减去未缩放的窗口原点。
    protected @Nullable Rect2i recipeArea() { return null; }

    public final @Nullable Rect2i recipeClickArea() {
        if (blocksExternalHover()) return null;
        Rect2i area = recipeArea();
        if (area == null || screenScale == 1F) return area;
        int x = leftPos + area.getX(), y = topPos + area.getY();
        int left = Math.round(x * screenScale), top = Math.round(y * screenScale);
        return new Rect2i(left - leftPos, top - topPos,
                Math.round((x + area.getWidth()) * screenScale) - left,
                Math.round((y + area.getHeight()) * screenScale) - top);
    }

    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
        if (scaledCallDepth == 0) {
            if (blocksExternalHover()) return false;
            if (screenScale < 1.0F) { mouseX /= screenScale; mouseY /= screenScale; }
        }
        return super.isHovering(x, y, width, height, mouseX, mouseY);
    }

    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return false;
    }

    // 首尾顶部框外页签组成的连续包络条（含页签间窄缝），避免持物切页、右键或点偏到缝隙时触发框外丢弃。
    protected static boolean isInsideTopTabStrip(
            double mouseX, double mouseY, int guiLeft, int guiTop,
            int startX, int offsetY, int count, int tabW, int tabH, int stride) {
        if (count <= 0) return false;
        double x0 = guiLeft + startX;
        double y0 = guiTop + offsetY;
        double totalW = (count - 1) * (double) stride + tabW;
        return mouseX >= x0 && mouseX < x0 + totalW && mouseY >= y0 && mouseY < y0 + tabH;
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
        if (scaledCallDepth == 0 && screenScale < 1.0F) { mouseX /= screenScale; mouseY /= screenScale; }
        if (isInsideExtraBounds(mouseX, mouseY, guiLeft, guiTop)) return false;
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton);
    }
}
