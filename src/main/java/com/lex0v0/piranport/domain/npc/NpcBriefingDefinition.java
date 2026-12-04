package com.lex0v0.piranport.domain.npc;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

// 零强载调查简报定义：亲临对应遗迹自动解锁或于提督府调查简报页直购战利品提前解锁，未来与模组手册共享同一数据源。
public record NpcBriefingDefinition(
        ResourceLocation id,
        ResourceLocation npcProfile,
        String titleKey,
        List<ResourceLocation> autoUnlockStructures,
        List<String> sectionKeys,
        int sortOrder,
        int unlockCostTrophy) {

    public NpcBriefingDefinition(
            ResourceLocation id,
            ResourceLocation npcProfile,
            String titleKey,
            List<ResourceLocation> autoUnlockStructures,
            List<String> sectionKeys,
            int sortOrder) {
        this(id, npcProfile, titleKey, autoUnlockStructures, sectionKeys, sortOrder, 1);
    }

    public NpcBriefingDefinition {
        titleKey = titleKey == null ? "" : titleKey;
        autoUnlockStructures = autoUnlockStructures == null ? List.of() : List.copyOf(autoUnlockStructures);
        sectionKeys = sectionKeys == null ? List.of() : List.copyOf(sectionKeys);
        unlockCostTrophy = Math.max(1, unlockCostTrophy);
    }
}
