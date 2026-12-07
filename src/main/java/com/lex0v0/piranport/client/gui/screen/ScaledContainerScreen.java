package com.lex0v0.piranport.client.gui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

// 共用小窗等比缩放容器基类（仅用于总高 > 240px 的制造与舰装界面，避免重复维护 scaledCallDepth）。
public abstract class ScaledContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected float screenScale = 1.0F;
    private int scaledCallDepth;
    protected int rawMouseX;
    protected int rawMouseY;

    protected ScaledContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    protected final void initScale(int visualWidth, int visualHeight) {
        screenScale = Math.max(0.25F, Math.min(1.0F,
                Math.min((width - 12) / (float) visualWidth, (height - 12) / (float) visualHeight)));
        width = (int) (width / screenScale);
        height = (int) (height / screenScale);
    }

    protected final float screenScale() { return screenScale; }
    protected final int rawMouseX() { return rawMouseX; }
    protected final int rawMouseY() { return rawMouseY; }

    protected final void superRenderScaled(GuiGraphics g, int mx, int my, float partialTick) {
        scaledCallDepth++;
        try { super.render(g, mx, my, partialTick); } finally { scaledCallDepth--; }
    }

    protected final boolean superMouseClickedScaled(double x, double y, int button) {
        scaledCallDepth++;
        try { return super.mouseClicked(x, y, button); } finally { scaledCallDepth--; }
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
        rawMouseX = mouseX;
        rawMouseY = mouseY;
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        if (screenScale < 1.0F) {
            g.pose().pushPose();
            try {
                g.pose().scale(screenScale, screenScale, 1.0F);
                superRenderScaled(g, smx, smy, partialTick);
                renderTooltip(g, smx, smy);
            } finally {
                g.pose().popPose();
            }
        } else {
            super.render(g, mouseX, mouseY, partialTick);
            renderTooltip(g, mouseX, mouseY);
        }
    }

    protected boolean blocksExternalHover() { return false; }

    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
        if (scaledCallDepth == 0) {
            if (blocksExternalHover()) return false;
            if (screenScale < 1.0F) { mouseX /= screenScale; mouseY /= screenScale; }
        }
        return super.isHovering(x, y, width, height, mouseX, mouseY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
        if (scaledCallDepth == 0 && screenScale < 1.0F) { mouseX /= screenScale; mouseY /= screenScale; }
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton);
    }
}
