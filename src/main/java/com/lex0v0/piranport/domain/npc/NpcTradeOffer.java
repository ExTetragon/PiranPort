package com.lex0v0.piranport.domain.npc;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 港区独立 NPC 商店兑换条目定义（纯领域数据，支持战利品/功勋/战备券多币种分页与额外材料组合定价）。
public record NpcTradeOffer(
        ResourceLocation id,
        ResourceLocation npcProfile,
        String category,
        String titleKey,
        CurrencyType currencyType,
        int costTrophy,
        RewardType rewardType,
        ResourceLocation rewardTarget,
        int rewardCount,
        List<ResourceLocation> blueprintPermits,
        LimitType limitType,
        int limitCount,
        @Nullable String exclusiveGroup,
        int minCommissionsCompleted,
        int sortOrder,
        List<ItemCost> extraItemCosts) {

    public enum CurrencyType {
        TROPHY,
        MERIT,
        REQUISITION_TICKET
    }

    public record ItemCost(ResourceLocation itemId, int count) {
        public ItemCost {
            Objects.requireNonNull(itemId);
            if (count < 1) throw new IllegalArgumentException("Invalid item cost: " + count);
        }
    }

    public NpcTradeOffer(ResourceLocation id, ResourceLocation npcProfile, String category, String titleKey,
            int costTrophy, RewardType rewardType, ResourceLocation rewardTarget, int rewardCount,
            List<ResourceLocation> blueprintPermits, LimitType limitType, int limitCount,
            @Nullable String exclusiveGroup, int minCommissionsCompleted, int sortOrder) {
        this(id, npcProfile, category, titleKey, CurrencyType.TROPHY, costTrophy, rewardType, rewardTarget, rewardCount,
                blueprintPermits, limitType, limitCount, exclusiveGroup, minCommissionsCompleted, sortOrder, List.of());
    }

    public NpcTradeOffer(ResourceLocation id, ResourceLocation npcProfile, String category, String titleKey,
            int costTrophy, RewardType rewardType, ResourceLocation rewardTarget, int rewardCount,
            List<ResourceLocation> blueprintPermits, LimitType limitType, int limitCount,
            @Nullable String exclusiveGroup, int minCommissionsCompleted, int sortOrder,
            List<ItemCost> extraItemCosts) {
        this(id, npcProfile, category, titleKey, CurrencyType.TROPHY, costTrophy, rewardType, rewardTarget, rewardCount,
                blueprintPermits, limitType, limitCount, exclusiveGroup, minCommissionsCompleted, sortOrder, extraItemCosts);
    }

    public int costOfItem(ResourceLocation itemId) {
        return extraItemCosts.stream().filter(cost -> cost.itemId().equals(itemId)).mapToInt(ItemCost::count).sum();
    }

    public enum RewardType {
        ITEM,
        EQUIPMENT,
        RIGGING_CORE,
        SHIP_BLUEPRINT,
        EQUIPMENT_BLUEPRINT,
        SALVAGE_CRATE
    }

    public enum LimitType {
        NONE,
        ONE_TIME,
        PER_DAILY,
        PER_WEEKLY
    }

    public NpcTradeOffer {
        category = category == null ? "general" : category;
        titleKey = titleKey == null ? "" : titleKey;
        currencyType = currencyType == null ? CurrencyType.TROPHY : currencyType;
        costTrophy = Math.max(0, costTrophy);
        extraItemCosts = extraItemCosts == null ? List.of() : List.copyOf(extraItemCosts);
        if (costTrophy == 0 && extraItemCosts.isEmpty()) {
            throw new IllegalArgumentException("NPC trade requires a cost: " + id);
        }
        rewardType = rewardType == null ? RewardType.ITEM : rewardType;
        rewardCount = Math.max(1, rewardCount);
        blueprintPermits = blueprintPermits == null ? List.of() : List.copyOf(blueprintPermits);
        limitType = limitType == null ? LimitType.NONE : limitType;
        limitCount = Math.max(0, limitCount);
        exclusiveGroup = (exclusiveGroup == null || exclusiveGroup.isBlank()) ? null : exclusiveGroup.trim();
        minCommissionsCompleted = Math.max(0, minCommissionsCompleted);
    }
}
