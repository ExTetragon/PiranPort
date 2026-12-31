package com.lex0v0.piranport.client.gui.guide;

import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.domain.guide.GuideLocation;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

// 浏览章可以暂时没有结果。它与最近有效阅读位置分开，避免自动选择覆盖手动选择。
public final class GuideNavigation {
    public record Row(GuideChapterId chapter, @Nullable GuideLocation section, int y, int height) {}

    private GuideLocation last;
    private GuideChapterId chapter;
    private String query = "";
    private List<GuideLocation> matches = GuideCatalog.order();
    private final Map<GuideChapterId, List<GuideLocation>> byChapter = new EnumMap<>(GuideChapterId.class);
    private final List<Row> rows = new ArrayList<>();
    private int index;
    private int height;
    private Row selected;
    private boolean manualEmpty;

    public GuideNavigation(GuideLocation initial) {
        last = initial;
        chapter = initial.chapter();
        rebuild();
    }

    public GuideChapterId chapter() { return chapter; }
    public GuideLocation last() { return last; }
    public @Nullable GuideLocation current() { return index < 0 ? null : last; }
    public boolean searching() { return !query.isEmpty(); }
    public boolean empty() { return matches.isEmpty(); }
    public int count(GuideChapterId id) { return byChapter.get(id).size(); }
    public int height() { return height; }
    public List<Row> rows() { return rows; }

    public int reveal(int offset, int viewport) {
        return Math.clamp(offset, selected.y + selected.height - viewport, selected.y);
    }

    public void filter(GuideContent content, String input, boolean refresh) {
        query = input.strip().toLowerCase(Locale.ROOT);
        matches = content.matches(query);
        if (refresh && manualEmpty && searching()) {
            var first = matches.stream().filter(loc -> loc.chapter() == chapter).findFirst();
            if (first.isPresent()) select(first.get());
            else rebuild();
        } else if (matches.isEmpty()) {
            manualEmpty = false;
            rebuild();
        } else {
            boolean keep = !searching() || current() != null && matches.contains(last);
            select(keep ? last : matches.getFirst());
        }
    }

    public void jump(GuideLocation target) {
        query = "";
        matches = GuideCatalog.order();
        select(target);
    }

    public boolean selected(Row row) {
        return row.section == null ? chapter == row.chapter : row.section.equals(current());
    }

    public boolean canSelect(Row row) {
        if (row.section != null) return !selected(row);
        return chapter != row.chapter || searching() && !byChapter.get(chapter).isEmpty()
                && !byChapter.get(chapter).getFirst().equals(current());
    }

    public void choose(Row row) {
        if (row.section != null) select(row.section);
        else if (count(row.chapter) > 0) select(byChapter.get(row.chapter).getFirst());
        else {
            chapter = row.chapter;
            manualEmpty = true;
            rebuild();
        }
    }

    public @Nullable GuideLocation neighbor(int delta) {
        int next = index + delta;
        return index < 0 || next < 0 || next >= matches.size() ? null : matches.get(next);
    }

    public String position() {
        if (current() == null) return "";
        if (searching()) return (index + 1) + "/" + matches.size();
        var local = byChapter.get(chapter);
        return (chapter.ordinal() + 1) + " · " + (local.indexOf(last) + 1) + "/" + local.size();
    }

    public void select(GuideLocation location) {
        last = location;
        chapter = location.chapter();
        manualEmpty = false;
        rebuild();
    }

    private void rebuild() {
        index = manualEmpty ? -1 : matches.indexOf(last);
        rows.clear();
        height = 0;
        for (var ch : GuideCatalog.all()) {
            var id = ch.id();
            var local = matches.stream().filter(loc -> loc.chapter() == id).toList();
            byChapter.put(id, local);
            add(new Row(id, null, height, 22));
            if (searching() || chapter == id) {
                for (var loc : local) add(new Row(id, loc, height, 16));
            }
        }
    }

    private void add(Row row) {
        rows.add(row);
        if (selected(row)) selected = row;
        height += row.height;
    }
}
