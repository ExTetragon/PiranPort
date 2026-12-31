package com.lex0v0.piranport.domain.guide;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

// 《港区指南》不可变章/节记录体。
public final class GuideChapterSpecs {
    private GuideChapterSpecs() {}

    public record Section(String id, String titleKey, String navTitleKey, List<GuideBlock> blocks) {
        public Section {
            if (id.isBlank()) throw new IllegalArgumentException("Blank guide section ID");
            Objects.requireNonNull(navTitleKey, "navTitleKey");
            Objects.requireNonNull(titleKey, "titleKey");
            blocks = List.copyOf(blocks);
        }
    }

    public record Chapter(
            GuideChapterId id,
            ResourceLocation iconItemId,
            List<ResourceLocation> advancementIds,
            List<Section> sections) {

        public Chapter {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(iconItemId, "iconItemId");
            advancementIds = List.copyOf(advancementIds);
            sections = List.copyOf(sections);
        }
    }
}
