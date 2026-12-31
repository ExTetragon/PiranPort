package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.domain.guide.GuideLocation;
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

    // 目标只解析一次。条件入口在绘制和点击时分别取得当前状态。
    public enum Target {
        STARTER(GuideChapterId.GETTING_STARTED, "starter_pack"),
        RIGGING(GuideChapterId.GETTING_STARTED, "rigging_panel"),
        HUD(GuideChapterId.GETTING_STARTED, "hud_wheel_display"),
        ARTILLERY(GuideChapterId.SEA_AIR_COMBAT, "artillery"),
        OIL(GuideChapterId.MILITARY_INDUSTRY, "minerals_oil"),
        SHIPYARD(GuideChapterId.MILITARY_INDUSTRY, "shipyard"),
        DEVELOPMENT(GuideChapterId.MILITARY_INDUSTRY, "development_factory"),
        AMMUNITION(GuideChapterId.MILITARY_INDUSTRY, "ammunition_factory"),
        ADMIRALTY(GuideChapterId.HARBOR_LOGISTICS, "admiralty_terminal"),
        SHOP(GuideChapterId.HARBOR_LOGISTICS, "currencies_shop"),
        ENGINEERING(GuideChapterId.HARBOR_LOGISTICS, "engineering_bureau"),
        ACADEMY(GuideChapterId.HARBOR_LOGISTICS, "harbor_academy"),
        CANTEEN(GuideChapterId.HARBOR_LOGISTICS, "harbor_canteen"),
        EXPEDITION(GuideChapterId.HARBOR_LOGISTICS, "expedition"),
        REFINERY(GuideChapterId.HARBOR_LOGISTICS, "wireless_refinery");

        private final GuideLocation location;

        Target(GuideChapterId chapter, String section) {
            var resolved = GuideCatalog.find(chapter, section);
            location = resolved == null ? GuideCatalog.first(chapter) : resolved;
        }

        private void open() {
            HarborGuideScreen.open(location.chapter(), location.sectionId());
        }

        private Component tooltip() {
            return Component.translatable("gui.piranport.guide.help_tooltip",
                    Component.translatable(GuideCatalog.section(location).titleKey()));
        }
    }

    public static void drawHelpButton(UiFrame ui, int x, int y, Target target) {
        ui.button(x, y, SIZE, SIZE, Component.literal("?"), true, true, target::open);
        ui.tooltip(x, y, SIZE, SIZE, () -> List.of(target.tooltip()));
    }

    public static Button createWidget(int x, int y, Supplier<Target> targetSupplier) {
        return new HelpButton(x, y, targetSupplier);
    }

    private static final class HelpButton extends Button {
        private final Supplier<Target> targetSupplier;
        private Target lastTarget;
        private net.minecraft.locale.Language lastLanguage;

        private HelpButton(int x, int y, Supplier<Target> targetSupplier) {
            super(x, y, SIZE, SIZE, Component.literal("?"),
                    btn -> targetSupplier.get().open(), DEFAULT_NARRATION);
            this.targetSupplier = targetSupplier;
            syncTooltip(targetSupplier.get());
        }

        private void syncTooltip(Target target) {
            var language = net.minecraft.locale.Language.getInstance();
            if (lastTarget != target || lastLanguage != language) {
                lastTarget = target;
                lastLanguage = language;
                setTooltip(Tooltip.create(target.tooltip()));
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
