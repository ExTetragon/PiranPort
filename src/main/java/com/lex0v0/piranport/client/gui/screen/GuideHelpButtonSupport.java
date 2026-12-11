package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

// 统一界面右上角 `?` 指南直达按钮助手：同时支持 UiFrame 即时绘制界面与 AbstractContainerScreen 控件界面。
public final class GuideHelpButtonSupport {
    public static final int SIZE = 14;
    public static final int OFFSET_RIGHT = NavalGuiTheme.HELP_OFFSET_RIGHT;
    public static final int OFFSET_Y = NavalGuiTheme.HEADER_BTN_Y;

    private GuideHelpButtonSupport() {}

    public static void drawHelpButton(UiFrame ui, Font font, int x, int y, GuideChapterId target) {
        ui.button(x, y, SIZE, SIZE, Component.literal("?"), true, true, () -> HarborGuideScreen.open(target));
        ui.tooltip(x, y, SIZE, SIZE, () -> List.of(
                Component.translatable("gui.piranport.guide.help_tooltip",
                        Component.translatable(target.titleKey()))));
    }

    public static Button createWidget(int x, int y, Supplier<GuideChapterId> targetSupplier) {
        return new HelpButton(x, y, targetSupplier);
    }

    private static final class HelpButton extends Button {
        private final Supplier<GuideChapterId> targetSupplier;
        private GuideChapterId lastTooltipChapter;

        private HelpButton(int x, int y, Supplier<GuideChapterId> targetSupplier) {
            super(x, y, SIZE, SIZE, Component.literal("?"),
                    btn -> HarborGuideScreen.open(targetSupplier.get()), DEFAULT_NARRATION);
            this.targetSupplier = targetSupplier;
            syncTooltip(targetSupplier.get());
        }

        private void syncTooltip(GuideChapterId chapter) {
            if (chapter != lastTooltipChapter) {
                lastTooltipChapter = chapter;
                setTooltip(Tooltip.create(Component.translatable("gui.piranport.guide.help_tooltip",
                        Component.translatable(chapter.titleKey()))));
            }
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
            UiFrame.playClick();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            syncTooltip(targetSupplier.get());
            Font font = Minecraft.getInstance().font;
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY,
                    getX(), getY(), width, height, getMessage(), isHoveredOrFocused(), active, true);
        }
    }
}
