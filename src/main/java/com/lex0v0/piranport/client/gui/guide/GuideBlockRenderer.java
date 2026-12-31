package com.lex0v0.piranport.client.gui.guide;

import com.lex0v0.piranport.client.gui.screen.UiFrame;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.domain.guide.GuideBlock;
import com.lex0v0.piranport.domain.guide.GuideLocation;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 每次排版只生成当前节的绘制行。滚动复用折行和行高，交互区域只取视口内的部分。
public final class GuideBlockRenderer {
    @FunctionalInterface
    public interface SceneRenderer {
        int render(GuiGraphics g, Font font, int x, int y, int width, int preferredHeight,
                   int mouseX, int mouseY, GuideBlock.SceneSlot slot);
    }

    private static final Map<ResourceLocation, SceneRenderer> SCENES = new ConcurrentHashMap<>();
    public static void registerSceneRenderer(ResourceLocation sceneId, SceneRenderer renderer) {
        if (sceneId != null && renderer != null) SCENES.put(sceneId, renderer);
    }

    private record View(UiFrame ui, int top, int bottom, int mouseX, int mouseY,
                        Consumer<GuideLocation> jump, @Nullable Predicate<ItemStack> lookup) {}

    @FunctionalInterface
    private interface Paint {
        void draw(GuiGraphics g, int x, int y, View view);
    }

    private record Row(int offset, int height, Paint paint) {}
    private record Cell(List<FormattedCharSequence> name, List<FormattedCharSequence> value, int height) {}
    private record Tile(ItemStack stack, List<FormattedCharSequence> label) {}

    private final List<Row> rows = new ArrayList<>();
    private final Font font;
    private final int width;
    private final int lineHeight;
    private final GuideContent content;
    private int height;

    public GuideBlockRenderer(Font font, int width, GuideContent content, GuideContent.Page page) {
        this.font = font;
        this.width = width;
        this.content = content;
        lineHeight = font.lineHeight + 1;
        for (GuideBlock block : page.blocks()) {
            switch (block) {
                case GuideBlock.Heading h -> heading(h.titleKey());
                case GuideBlock.SubHeading h -> heading(h.titleKey());
                case GuideBlock.Paragraph p -> paragraph(p.textKey(), false);
                case GuideBlock.BulletList list -> {
                    for (String key : list.textKeys()) paragraph(key, true);
                }
                case GuideBlock.FactTable table -> table(table);
                case GuideBlock.Callout c -> callout(c);
                case GuideBlock.KeybindRow k -> keybind(k);
                case GuideBlock.ItemStrip s -> items(s);
                case GuideBlock.QuickJump q -> jump(q);
                case GuideBlock.SceneSlot scene -> scene(scene);
            }
            height += 5;
        }
    }

    public int height() { return height; }

    public void render(GuiGraphics g, UiFrame ui, int x, int y, int viewportHeight, int scroll,
                       int mouseX, int mouseY, Consumer<GuideLocation> jump, @Nullable Predicate<ItemStack> lookup) {
        View view = new View(ui, y, y + viewportHeight, mouseX, mouseY, jump, lookup);
        for (Row row : rows) {
            int ry = y + row.offset - scroll;
            if (ry >= view.bottom) break;
            if (ry + row.height > y) row.paint.draw(g, x, ry, view);
        }
    }

    private void add(int h, Paint paint) {
        rows.add(new Row(height, h, paint));
        height += h;
    }

    private List<FormattedCharSequence> lines(String key, int w) {
        String raw = content.text(key);
        if (!NavalGuiTheme.hasCjk(raw) || font.width(raw) <= w) return font.split(Component.literal(raw), w);

        // 原版按空格断行会让夹在中文中的数字独占一行。保留数字、英文单词和成对标点的断行边界。
        var breaks = BreakIterator.getLineInstance(Locale.CHINESE);
        breaks.setText(raw);
        var result = new ArrayList<FormattedCharSequence>();
        for (int start = 0; start < raw.length();) {
            int limit = start + font.plainSubstrByWidth(raw.substring(start), w).length();
            int end = limit < raw.length() ? breaks.preceding(limit + 1) : limit;
            if (end <= start) end = limit > start ? limit : raw.offsetByCodePoints(start, 1);
            if (raw.codePointCount(end, raw.length()) == 1) {
                int earlier = breaks.preceding(end);
                if (earlier > start && font.width(raw.substring(earlier).strip()) <= w) end = earlier;
            }
            String line = raw.substring(start, end).strip();
            if (!line.isEmpty()) result.add(Component.literal(line).getVisualOrderText());
            start = end;
        }
        return result;
    }

    private void text(GuiGraphics g, List<FormattedCharSequence> lines, int x, int y, int color) {
        for (var line : lines) {
            g.drawString(font, line, x, y, color, false);
            y += lineHeight;
        }
    }

    private void heading(String key) {
        var title = lines(key, width - 6);
        int h = title.size() * lineHeight + 4;
        add(h, (g, x, y, view) -> {
            g.fill(x, y, x + 2, y + h - 3, NavalGuiTheme.ACCENT_CYAN);
            text(g, title, x + 6, y, NavalGuiTheme.TEXT_MAIN);
            g.fill(x, y + h - 1, x + width, y + h, NavalGuiTheme.SUB_DIVIDER);
        });
    }

    private void paragraph(String key, boolean bullet) {
        int indent = bullet ? 9 : 0;
        var lines = lines(key, width - indent);
        add(lines.size() * lineHeight + (bullet ? 3 : 0), (g, x, y, view) -> {
            if (bullet) g.fill(x + 1, y + 3, x + 4, y + 6, NavalGuiTheme.ACCENT_CYAN);
            text(g, lines, x + indent, y, bullet ? NavalGuiTheme.TEXT_MUTED : NavalGuiTheme.TEXT_MAIN);
        });
    }

    private void table(GuideBlock.FactTable table) {
        int usable = width - 16;
        int bestWidth = 0, bestHeight = Integer.MAX_VALUE;
        List<Cell> cells = List.of();
        for (int percent = 22; percent <= 38; percent++) {
            int left = usable * percent / 100;
            int total = 0;
            var candidate = new ArrayList<Cell>();
            for (var row : table.rows()) {
                var name = lines(row.nameKey(), left);
                var value = lines(row.valueKey(), usable - left);
                int h = Math.max(name.size(), value.size()) * lineHeight + 5;
                candidate.add(new Cell(name, value, h));
                total += h;
            }
            if (total < bestHeight || total == bestHeight && Math.abs(3 * left - usable) < Math.abs(3 * bestWidth - usable)) {
                bestWidth = left;
                bestHeight = total;
                cells = candidate;
            }
        }
        int split = bestWidth + 12;
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            int bg = i % 2 == 0 ? NavalGuiTheme.BAND_TINT : 0x441A4668;
            add(cell.height, (g, x, y, view) -> {
                g.fill(x, y, x + width, y + cell.height, bg);
                text(g, cell.name, x + 4, y + 2, NavalGuiTheme.CYAN);
                text(g, cell.value, x + split, y + 2, NavalGuiTheme.TEXT_MAIN);
                g.fill(x, y + cell.height - 1, x + width, y + cell.height, NavalGuiTheme.SUB_DIVIDER);
            });
        }
    }

    private void callout(GuideBlock.Callout block) {
        int color = switch (block.kind()) {
            case INFO -> NavalGuiTheme.ACCENT_CYAN;
            case WARNING -> NavalGuiTheme.AMBER;
            case INTEGRATION -> NavalGuiTheme.GREEN;
        };
        int bg = switch (block.kind()) {
            case INFO -> 0x8F0E263A;
            case WARNING -> 0x8F2F210D;
            case INTEGRATION -> 0x8F0E2D22;
        };
        var title = lines(block.titleKey(), width - 12);
        var body = lines(block.bodyKey(), width - 12);
        int h = 10 + (title.size() + body.size()) * lineHeight;
        add(h, (g, x, y, view) -> {
            g.fill(x, y, x + width, y + h, bg);
            g.fill(x, y, x + 2, y + h, color);
            text(g, title, x + 6, y + 4, color);
            text(g, body, x + 6, y + 6 + title.size() * lineHeight, NavalGuiTheme.TEXT_MAIN);
        });
    }

    private void keybind(GuideBlock.KeybindRow block) {
        String label = content.keycap(block);
        int w = Math.clamp(font.width(label) + 10, 36, width / 2);
        var cap = font.split(Component.literal(label), w - 6);
        int capH = cap.size() * lineHeight + 4;
        var desc = lines(block.descKey(), width - w - 12);
        int h = Math.max(capH, desc.size() * lineHeight) + 6;
        add(h, (g, x, y, view) -> {
            g.fill(x, y, x + width, y + h, NavalGuiTheme.BAND_TINT);
            int cy = y + (h - capH) / 2;
            g.fill(x + 3, cy, x + 3 + w, cy + capH, 0xFF1A4668);
            NavalGuiTheme.drawOutline(g, x + 3, cy, w, capH, NavalGuiTheme.ACCENT_CYAN);
            for (var line : cap) {
                g.drawString(font, line, x + 3 + (w - font.width(line)) / 2, cy + 2, NavalGuiTheme.TEXT_MAIN, false);
                cy += lineHeight;
            }
            text(g, desc, x + w + 9, y + (h - desc.size() * lineHeight) / 2, NavalGuiTheme.TEXT_MUTED);
        });
    }

    private void items(GuideBlock.ItemStrip strip) {
        int count = strip.entries().size();
        if (count == 0) return;
        int columns = Math.min(count, 3);
        int tileW = (width + 4) / columns - 4;
        for (int start = 0; start < count; start += columns) {
            if (start != 0) height += 4;
            var tiles = new ArrayList<Tile>();
            int rowHeight = 22;
            for (int i = start; i < Math.min(count, start + columns); i++) {
                var entry = strip.entries().get(i);
                var label = lines(entry.labelKey(), tileW - 25);
                rowHeight = Math.max(rowHeight, label.size() * lineHeight + 6);
                tiles.add(new Tile(content.item(entry), label));
            }
            int h = rowHeight;
            add(h, (g, x, y, view) -> {
                for (var tile : tiles) {
                    drawTile(g, view, tile, x, y, tileW, h);
                    x += tileW + 4;
                }
            });
        }
    }

    private void drawTile(GuiGraphics g, View view, Tile tile, int x, int y, int w, int h) {
        int top = Math.max(y, view.top);
        int visible = Math.min(y + h, view.bottom) - top;
        boolean active = !tile.stack.isEmpty();
        boolean hover = active && view.ui.hovered(x, top, w, visible);
        g.fill(x, y, x + w, y + h, hover ? 0xCC1A4360 : 0x780A1D2D);
        if (hover) NavalGuiTheme.drawOutline(g, x, y, w, h, NavalGuiTheme.ACCENT_CYAN);
        text(g, tile.label, x + 22, y + (h - tile.label.size() * lineHeight) / 2,
                hover ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);
        if (!active) return;
        int iy = y + (h - 16) / 2;
        NavalGuiTheme.drawSlot(g, x + 2, iy - 1);
        try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
            g.renderItem(tile.stack, x + 3, iy);
        }
        view.ui.customTooltip(x, top, w, visible, (graphics, f, sx, sy) -> {
            var tip = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), tile.stack));
            if (view.lookup != null) {
                tip.add(Component.translatable("gui.piranport.guide.item.jei_click").withStyle(ChatFormatting.AQUA));
            }
            graphics.renderTooltip(f, tip, tile.stack.getTooltipImage(), tile.stack, sx, sy);
        });
        if (view.lookup != null) {
            view.ui.onClick(x, top, w, visible, true, false, () -> view.lookup.test(tile.stack.copy()));
        }
    }

    private void jump(GuideBlock.QuickJump jump) {
        GuideLocation target = jump.target();
        var label = lines(jump.labelKey(), width - 12);
        int w = Math.min(width, Math.max(120, font.width(content.text(jump.labelKey())) + 16));
        int h = label.size() * lineHeight + 6;
        add(h, (g, x, y, view) -> {
            int top = Math.max(y, view.top);
            int visible = Math.min(y + h, view.bottom) - top;
            boolean hover = view.ui.hovered(x, top, w, visible);
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, w, h,
                    Component.empty(), hover, target != null, true);
            int ty = y + 3;
            for (var line : label) {
                g.drawString(font, line, x + (w - font.width(line)) / 2, ty,
                        target == null ? NavalGuiTheme.TEXT_DISABLED : NavalGuiTheme.TEXT_MAIN, false);
                ty += lineHeight;
            }
            if (target != null) view.ui.onClick(x, top, w, visible, true, false, () -> view.jump.accept(target));
        });
    }

    private void scene(GuideBlock.SceneSlot slot) {
        SceneRenderer renderer = SCENES.get(slot.sceneId());
        if (renderer == null) {
            paragraph(slot.captionKey(), false);
            return;
        }
        add(slot.preferredHeight(), (g, x, y, view) -> renderer.render(g, font, x, y, width,
                slot.preferredHeight(), view.mouseX, view.mouseY, slot));
    }
}
