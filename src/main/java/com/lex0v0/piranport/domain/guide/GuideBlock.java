package com.lex0v0.piranport.domain.guide;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 数据驱动的指南正文块抽象：支持标题、动态正文、战术提示条、按键行、可点查 JEI 物品条、章节跳转，并预留 3D SceneSlot 扩展点。
public sealed interface GuideBlock permits
        GuideBlock.Heading,
        GuideBlock.Paragraph,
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

    record Callout(CalloutKind kind, String titleKey, String bodyKey) implements GuideBlock {
        public Callout {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(titleKey, "titleKey");
            Objects.requireNonNull(bodyKey, "bodyKey");
        }
    }

    record KeybindRow(String keyMappingId, String fallbackKeyLabelKey, String descKey) implements GuideBlock {
        public KeybindRow {
            Objects.requireNonNull(keyMappingId, "keyMappingId");
            Objects.requireNonNull(fallbackKeyLabelKey, "fallbackKeyLabelKey");
            Objects.requireNonNull(descKey, "descKey");
        }
    }

    record ItemEntry(ResourceLocation itemId, @Nullable ResourceLocation equipModelId, String labelKey) {
        public ItemEntry {
            Objects.requireNonNull(itemId, "itemId");
            Objects.requireNonNull(labelKey, "labelKey");
        }

        public static ItemEntry ofItem(String itemPath, String labelKey) {
            return new ItemEntry(ResourceLocation.fromNamespaceAndPath("piranport", itemPath), null, labelKey);
        }

        public static ItemEntry ofEquipment(String categoryItemPath, String modelPath, String labelKey) {
            return new ItemEntry(
                    ResourceLocation.fromNamespaceAndPath("piranport", categoryItemPath),
                    ResourceLocation.fromNamespaceAndPath("piranport", modelPath),
                    labelKey);
        }
    }

    record ItemStrip(List<ItemEntry> entries) implements GuideBlock {
        public ItemStrip {
            entries = List.copyOf(entries);
        }
    }

    record QuickJump(GuideChapterId targetChapter, String labelKey) implements GuideBlock {
        public QuickJump {
            Objects.requireNonNull(targetChapter, "targetChapter");
            Objects.requireNonNull(labelKey, "labelKey");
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
