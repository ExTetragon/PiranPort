package com.lex0v0.piranport.domain.npc;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 独立港区 NPC 角色档案与声明式节点条件台词定义（纯领域模型，支持数据包热重载）。
public record NpcProfileDefinition(
        ResourceLocation id,
        String displayNameKey,
        ResourceLocation anchorBlock,
        ResourceLocation model,
        ResourceLocation texture,
        ResourceLocation animation,
        List<GreetingStage> greetingStages) {

    public NpcProfileDefinition {
        greetingStages = greetingStages == null ? List.of() : List.copyOf(greetingStages);
    }

    // 声明式台词节点：按 priority 从高到低匹配第一个满足条件的节点。
    public record GreetingStage(
            String id,
            int priority,
            String textKey,
            @Nullable Boolean requireHasCore,
            @Nullable ResourceLocation requireItemId,
            @Nullable ResourceLocation requireUnlockedBriefing,
            int minCommissionsCompleted) {
        public GreetingStage {
            id = id == null ? "" : id;
            textKey = textKey == null ? "" : textKey;
            minCommissionsCompleted = Math.max(0, minCommissionsCompleted);
        }
    }
}
