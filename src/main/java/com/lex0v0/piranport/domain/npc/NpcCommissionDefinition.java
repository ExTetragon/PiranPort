package com.lex0v0.piranport.domain.npc;

import net.minecraft.resources.ResourceLocation;

// 舰R风格「日常 + 周常」双轨港务委托定义（纯领域模型）。
public record NpcCommissionDefinition(
        ResourceLocation id,
        ResourceLocation npcProfile,
        CycleType cycleType,
        int slotIndex,
        ObjectiveType objectiveType,
        ResourceLocation target,
        int requiredCount,
        int rewardTrophy,
        int rewardTicket,
        int weight,
        String titleKey,
        String descKey,
        boolean returnEmptyContainer) {

    public NpcCommissionDefinition(
            ResourceLocation id,
            ResourceLocation npcProfile,
            CycleType cycleType,
            int slotIndex,
            ObjectiveType objectiveType,
            ResourceLocation target,
            int requiredCount,
            int rewardTrophy,
            int weight,
            String titleKey,
            String descKey,
            boolean returnEmptyContainer) {
        this(id, npcProfile, cycleType, slotIndex, objectiveType, target, requiredCount,
                rewardTrophy, 0, weight, titleKey, descKey, returnEmptyContainer);
    }

    public enum CycleType {
        DAILY,
        WEEKLY;

        public static CycleType parse(String raw) {
            if (raw == null || raw.isBlank()) return DAILY;
            return "WEEKLY".equalsIgnoreCase(raw.trim()) ? WEEKLY : DAILY;
        }
    }

    public enum ObjectiveType {
        KILL_ENTITY_TAG,
        KILL_ENTITY_TYPE,
        KILL_ABYSSAL_TIER,
        KILL_ABYSSAL_SPEC,
        KILL_HOSTILE_AIRCRAFT,
        CRAFT_SHIPYARD_OR_FACTORY,
        DELIVER_ITEM,
        DELIVER_ITEM_TAG,
        DELIVER_BLUEPRINT;

        public static ObjectiveType parse(String raw) {
            if (raw == null || raw.isBlank()) return KILL_ENTITY_TAG;
            try {
                return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return KILL_ENTITY_TAG;
            }
        }
    }

    public NpcCommissionDefinition {
        cycleType = cycleType == null ? CycleType.DAILY : cycleType;
        slotIndex = Math.max(0, slotIndex);
        objectiveType = objectiveType == null ? ObjectiveType.KILL_ENTITY_TAG : objectiveType;
        requiredCount = Math.max(1, requiredCount);
        rewardTrophy = Math.max(0, rewardTrophy);
        rewardTicket = Math.max(0, rewardTicket);
        if (rewardTrophy == 0 && rewardTicket == 0) {
            rewardTrophy = 1;
        }
        weight = Math.max(1, weight);
        titleKey = titleKey == null ? "" : titleKey;
        descKey = descKey == null ? "" : descKey;
    }
}
