package com.lex0v0.piranport.domain.guide;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public sealed interface GuideBlock permits
        GuideBlock.Heading,
        GuideBlock.Paragraph,
        GuideBlock.SubHeading,
        GuideBlock.BulletList,
        GuideBlock.FactTable,
        GuideBlock.Callout,
        GuideBlock.KeybindRow,
        GuideBlock.ItemStrip,
        GuideBlock.QuickJump,
        GuideBlock.SceneSlot {

    enum CalloutKind {
        INFO,
        WARNING,
        INTEGRATION
    }

    record Heading(String titleKey) implements GuideBlock {
        public Heading {
            Objects.requireNonNull(titleKey, "titleKey");
        }
    }

    record Paragraph(String textKey) implements GuideBlock {
        public Paragraph {
            Objects.requireNonNull(textKey, "textKey");
        }
    }

    record SubHeading(String titleKey) implements GuideBlock {}

    record BulletList(List<String> textKeys) implements GuideBlock {
        public BulletList {
            textKeys = List.copyOf(textKeys);
        }
    }

    record FactRow(String nameKey, String valueKey) {}

    record FactTable(List<FactRow> rows) implements GuideBlock {
        public FactTable {
            rows = List.copyOf(rows);
        }
    }

    record Callout(CalloutKind kind, String titleKey, String bodyKey) implements GuideBlock {
        public Callout {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(titleKey, "titleKey");
            Objects.requireNonNull(bodyKey, "bodyKey");
        }
    }

    record KeybindRow(String keyMappingId, @Nullable String templateKey, String descKey) implements GuideBlock {}

    // 附带身份的图标只描述选择条件，实际展示栈由客户端根据有效目录生成。
    enum ItemKind {
        PLAIN, CATEGORY, MODEL, STARTER_CORE, SHIPYARD_CORE,
        SHIP_PLAN, EQUIPMENT_PLAN, SHIPYARD_PLAN, DEVELOPMENT_PLAN, CRATE
    }

    record ItemEntry(ResourceLocation itemId, ItemKind kind, @Nullable ResourceLocation equipModelId, String labelKey) {
        public static ItemEntry ofItem(String itemPath, String labelKey) {
            return ofItem(itemPath, ItemKind.PLAIN, labelKey);
        }

        public static ItemEntry ofItem(String itemPath, ItemKind kind, String labelKey) {
            return new ItemEntry(ResourceLocation.fromNamespaceAndPath("piranport", itemPath), kind, null, labelKey);
        }

        public static ItemEntry ofEquipment(String categoryItemPath, String modelPath, String labelKey) {
            return new ItemEntry(ResourceLocation.fromNamespaceAndPath("piranport", categoryItemPath), ItemKind.MODEL,
                    ResourceLocation.fromNamespaceAndPath("piranport", modelPath), labelKey);
        }
    }

    record ItemStrip(List<ItemEntry> entries) implements GuideBlock {
        public ItemStrip {
            entries = List.copyOf(entries);
        }
    }

    record QuickJump(GuideChapterId targetChapter, @Nullable String sectionId, String labelKey) implements GuideBlock {
        public @Nullable GuideLocation target() {
            return GuideCatalog.find(targetChapter, sectionId);
        }
    }

    // 预留的页内 3D 场景渲染扩展块：未注册对应客户端场景渲染器时静默退化为轻量说明条，未来零重构扩展。
    record SceneSlot(ResourceLocation sceneId, int preferredHeight, String captionKey) implements GuideBlock {
        public SceneSlot {
            Objects.requireNonNull(sceneId, "sceneId");
            Objects.requireNonNull(captionKey, "captionKey");
        }
    }
}
