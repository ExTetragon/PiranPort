package com.lex0v0.piranport.domain.npc;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 独立 NPC 战利品（胖次）商店兑换条目定义（纯领域数据）。
public record NpcTradeOffer(
        ResourceLocation id,
        ResourceLocation npcProfile,
        String category,
        String titleKey,
        int costTrophy,
        RewardType rewardType,
        ResourceLocation rewardTarget,
        int rewardCount,
        List<ResourceLocation> blueprintPermits,
        LimitType limitType,
        int limitCount,
        @Nullable String exclusiveGroup,
        int minCommissionsCompleted,
        int sortOrder) {

    public enum RewardType {
        ITEM,
        RIGGING_CORE,
        SHIP_BLUEPRINT,
        EQUIPMENT_BLUEPRINT,
        BRIEFING;

        public static RewardType parse(String raw) {
            if (raw == null || raw.isBlank()) return ITEM;
            try {
                return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return ITEM;
            }
        }
    }

    public enum LimitType {
        NONE,
        ONE_TIME,
        PER_DAILY,
        PER_WEEKLY;

        public static LimitType parse(String raw) {
            if (raw == null || raw.isBlank()) return NONE;
            try {
                return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NONE;
            }
        }
    }

    public NpcTradeOffer {
        category = category == null ? "general" : category;
        titleKey = titleKey == null ? "" : titleKey;
        costTrophy = Math.max(1, costTrophy);
        rewardType = rewardType == null ? RewardType.ITEM : rewardType;
        rewardCount = Math.max(1, rewardCount);
        blueprintPermits = blueprintPermits == null ? List.of() : List.copyOf(blueprintPermits);
        limitType = limitType == null ? LimitType.NONE : limitType;
        limitCount = Math.max(0, limitCount);
        exclusiveGroup = (exclusiveGroup == null || exclusiveGroup.isBlank()) ? null : exclusiveGroup.trim();
        minCommissionsCompleted = Math.max(0, minCommissionsCompleted);
    }
}
