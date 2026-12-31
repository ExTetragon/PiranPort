package com.lex0v0.piranport.client.gui.guide;

import com.lex0v0.piranport.domain.guide.GuideBlock;
import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.domain.guide.GuideLocation;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

// 先解析可见内容，再建立逐节索引。翻页和搜索共用解析好的文字与物品。
public final class GuideContent {
    public record Chapter(String title, String nav, ItemStack icon) {}
    public record Page(String title, String nav, List<GuideBlock> blocks, String index) {}

    private final Map<GuideChapterId, Chapter> chapters = new EnumMap<>(GuideChapterId.class);
    private final Map<GuideLocation, Page> pages = new HashMap<>();
    private final Map<String, String> strings = new HashMap<>();
    private final Map<GuideBlock.ItemEntry, ItemStack> items = new HashMap<>();
    private final Map<String, String> keycaps = new HashMap<>();
    private final Map<KeyMapping, String> bindings = new HashMap<>();
    private final GuideData data;

    public GuideContent(GuideData data, boolean jei) {
        this.data = data;
        for (var chapter : GuideCatalog.all()) {
            var id = chapter.id();
            chapters.put(id, new Chapter(text(id.titleKey()), text(id.navTitleKey()), data.icon(chapter.iconItemId())));
        }
        for (var location : GuideCatalog.order()) {
            var section = GuideCatalog.section(location);
            var chapter = chapters.get(location.chapter());
            var fields = new ArrayList<>(List.of(chapter.title(), chapter.nav(),
                    text(section.titleKey()), text(section.navTitleKey())));
            var blocks = new ArrayList<GuideBlock>();
            for (var block : section.blocks()) {
                if (block instanceof GuideBlock.Heading h && h.titleKey().equals(section.titleKey())) continue;
                if (block instanceof GuideBlock.Callout c && c.kind() == GuideBlock.CalloutKind.INTEGRATION && !jei) continue;
                blocks.add(block);
                collect(block, fields);
            }
            pages.put(location, new Page(text(section.titleKey()), text(section.navTitleKey()), List.copyOf(blocks),
                    String.join("\n", fields).replace("—", " ").toLowerCase(Locale.ROOT)));
        }
    }

    public Chapter chapter(GuideChapterId id) { return chapters.get(id); }
    public Page page(GuideLocation location) { return pages.get(location); }
    public List<GuideLocation> matches(String query) {
        if (query.isEmpty()) return GuideCatalog.order();
        return GuideCatalog.order().stream().filter(loc -> page(loc).index().contains(query)).toList();
    }

    String text(String key) {
        return strings.computeIfAbsent(key, k -> {
            String translated = Component.translatable(k).getString();
            return translated.equals(k) ? "" : data.interpolate(translated);
        });
    }

    ItemStack item(GuideBlock.ItemEntry entry) { return items.get(entry); }
    String keycap(GuideBlock.KeybindRow row) { return keycaps.get(row.descKey()); }

    private void collect(GuideBlock block, List<String> fields) {
        switch (block) {
            case GuideBlock.Heading h -> fields.add(text(h.titleKey()));
            case GuideBlock.SubHeading h -> fields.add(text(h.titleKey()));
            case GuideBlock.Paragraph p -> fields.add(text(p.textKey()));
            case GuideBlock.BulletList list -> list.textKeys().forEach(key -> fields.add(text(key)));
            case GuideBlock.FactTable table -> table.rows().forEach(row -> {
                fields.add(text(row.nameKey()));
                fields.add(text(row.valueKey()));
            });
            case GuideBlock.Callout c -> {
                fields.add(text(c.titleKey()));
                fields.add(text(c.bodyKey()));
            }
            case GuideBlock.KeybindRow row -> {
                String cap = resolveKey(row);
                keycaps.put(row.descKey(), cap);
                fields.add(cap);
                fields.add(text(row.descKey()));
            }
            case GuideBlock.ItemStrip strip -> strip.entries().forEach(entry -> {
                fields.add(text(entry.labelKey()));
                var stack = items.computeIfAbsent(entry, data::resolve);
                if (!stack.isEmpty()) fields.add(stack.getHoverName().getString());
            });
            case GuideBlock.QuickJump jump -> fields.add(text(jump.labelKey()));
            case GuideBlock.SceneSlot scene -> fields.add(text(scene.captionKey()));
        }
    }

    private static String binding(KeyMapping key) {
        return key.isUnbound() ? "" : key.getTranslatedKeyMessage().getString();
    }

    public boolean bindingsChanged() {
        for (var entry : bindings.entrySet()) {
            if (!binding(entry.getKey()).equals(entry.getValue())) return true;
        }
        return false;
    }

    private String resolveKey(GuideBlock.KeybindRow row) {
        for (var key : Minecraft.getInstance().options.keyMappings) {
            if (!key.getName().equals(row.keyMappingId())) continue;
            String name = bindings.computeIfAbsent(key, GuideContent::binding);
            if (name.isEmpty()) break;
            return row.templateKey() == null ? name : Component.translatable(row.templateKey(), name).getString();
        }
        return text("gui.piranport.guide.key_unbound_short");
    }
}
