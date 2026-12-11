package com.lex0v0.piranport.client.gui.screen;

import static com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle.outline;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingFilter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

// 筛选弹窗只编辑临时条件，应用后交给主界面同步与保存；两台设施各自保留布局坐标。
public abstract class ManufacturingFilterDialog<F extends ManufacturingFilter> {
    protected static final int WHITE = ManufacturingGuiStyle.TEXT, MUTED = ManufacturingGuiStyle.MUTED;
    public record Layout(int width, int height, int top, int inputWidth, int boxWidth, int matchesY, int labelMargin) {}
    public final EditBox input;
    public Button apply;
    protected final Font font;
    protected final int x, y;
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final Layout layout;
    private final String prefix;
    private final ToIntFunction<F> count;
    private final boolean all;

    protected ManufacturingFilterDialog(Font font, int centerX, int centerY, Layout layout, String prefix, F initial, boolean all, ToIntFunction<F> count, int maxLength) {
        this.font = font; this.layout = layout; this.prefix = prefix; this.count = count; this.all = all;
        this.x = centerX - layout.width() / 2; this.y = centerY - layout.top();
        input = new EditBox(font, x + 16, y + 28, layout.inputWidth(), 12, tr("search_hint"));
        input.setBordered(false); input.setTextColor(WHITE); input.setMaxLength(maxLength);
        input.setHint(tr("search_hint")); input.setValue(initial.text()); widgets.add(input);
    }

    protected final Component tr(String key, Object... args) { return Component.translatable(prefix + key, args); }
    public abstract F value();
    // 当前启用的分类条件，按显示顺序排列；关键词由基类追加。
    protected abstract List<Component> conditions();
    protected abstract void drawLabels(GuiGraphics g);
    protected List<Component> extraTooltip(double mx, double my) { return List.of(); }

    public List<AbstractWidget> widgets() { return List.copyOf(widgets); }

    public Component summary() {
        var conditions = new ArrayList<>(conditions());
        if (!input.getValue().isBlank()) conditions.add(ManufacturingFilterSummary.keyword(value().text()));
        return ManufacturingFilterSummary.compose(tr(all ? "scope_all" : "scope_permitted"), conditions);
    }

    protected final Button button(int left, int top, int width, int height, Component label, Runnable pressed, BooleanSupplier checked) {
        var button = new FilterButton(x + left, y + top, width, height, label, pressed, checked);
        widgets.add(button); return button;
    }

    // 底部重置、返回、应用三按钮等宽，间距6像素。
    protected final void bottomRow(int top, int buttonWidth, Runnable reset, Runnable closed, Consumer<F> applied) {
        button(12, top, buttonWidth, 18, tr("reset"), reset, () -> false);
        button(18 + buttonWidth, top, buttonWidth, 18, tr("return"), closed, () -> false);
        apply = button(24 + 2 * buttonWidth, top, buttonWidth, 18, tr("apply"), () -> applied.accept(value()), () -> false);
    }

    public void render(GuiGraphics g, int mx, int my, float tick) {
        ManufacturingGuiStyle.modal(g, x, y, layout.width(), layout.height());
        center(g, tr("search"), y + 10, WHITE);
        g.fill(x + 12, y + 24, x + 12 + layout.boxWidth(), y + 40, 0xff142b3d);
        outline(g, x + 12, y + 24, layout.boxWidth(), 16, input.isFocused() ? 0xff67b4e7 : 0xff58788f);
        ManufacturingFilterSummary.draw(g, font, summary(), x + 12, y + 47, layout.width() - 24, MUTED);
        drawLabels(g);
        center(g, tr("matches", count.applyAsInt(value())), y + layout.matchesY(), MUTED);
        widgets.forEach(widget -> widget.render(g, mx, my, tick));
    }

    public List<Component> tooltip(double mx, double my) {
        if (mx >= x + 12 && mx < x + layout.width() - 12 && my >= y + 45 && my < y + 58) return List.of(summary());
        return extraTooltip(mx, my);
    }

    private void center(GuiGraphics g, Component text, int top, int color) {
        g.drawString(font, text, x + (layout.width() - font.width(text)) / 2, top, color, false);
    }

    private final class FilterButton extends Button {
        private final BooleanSupplier checked;
        private FilterButton(int x, int y, int w, int h, Component label, Runnable pressed, BooleanSupplier checked) {
            super(x, y, w, h, label, b -> pressed.run(), DEFAULT_NARRATION); this.checked = checked;
        }
        @Override public void playDownSound(SoundManager soundManager) {
            UiFrame.playClick();
        }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight(); boolean selected = checked.getAsBoolean();
            ManufacturingGuiStyle.button(g, x, y, w, h, true, isHoveredOrFocused() || selected);
            if (selected) { g.fillGradient(x + 1, y + 2, x + w - 1, y + h - 1, 0xff28658a, 0xff174465); outline(g, x, y, w, h, ManufacturingGuiStyle.SELECTED); }
            String label = NavalGuiTheme.shorten(font, getMessage().getString(), w - layout.labelMargin());
            g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, WHITE, false);
        }
    }
}
