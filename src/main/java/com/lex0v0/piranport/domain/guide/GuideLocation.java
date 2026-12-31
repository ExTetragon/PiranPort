package com.lex0v0.piranport.domain.guide;

import java.util.Objects;

// 章和节共同确定一个位置，节号及翻译不参与寻址。
public record GuideLocation(GuideChapterId chapter, String sectionId) {
    public GuideLocation {
        Objects.requireNonNull(chapter);
        if (sectionId.isBlank()) throw new IllegalArgumentException("Blank guide section ID");
    }
}
