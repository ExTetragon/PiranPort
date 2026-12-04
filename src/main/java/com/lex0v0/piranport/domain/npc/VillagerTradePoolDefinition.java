package com.lex0v0.piranport.domain.npc;

import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// 原版村民职业与多菜系变种交易池数据定义（支持 5 大菜系港区炊事员与海港工匠全 JSON 驱动）。
public record VillagerTradePoolDefinition(
        ResourceLocation id,
        ResourceLocation professionId,
        String variantId,
        String variantTitleKey,
        int variantWeight,
        List<ResourceLocation> biomeHints,
        Map<Integer, List<TradeEntry>> levels) {

    public VillagerTradePoolDefinition {
        variantId = (variantId == null || variantId.isBlank()) ? "default" : variantId.trim();
        variantTitleKey = variantTitleKey == null ? "" : variantTitleKey;
        variantWeight = Math.max(1, variantWeight);
        biomeHints = biomeHints == null ? List.of() : List.copyOf(biomeHints);
        levels = levels == null ? Map.of() : Map.copyOf(levels);
    }

    public record TradeEntry(
            ResourceLocation costItemId,
            int costCount,
            ResourceLocation resultItemId,
            int resultCount,
            int maxUses,
            int villagerXp,
            float priceMultiplier) {
        public TradeEntry {
            costCount = Math.max(1, costCount);
            resultCount = Math.max(1, resultCount);
            maxUses = Math.max(1, maxUses);
            villagerXp = Math.max(1, villagerXp);
            priceMultiplier = Math.max(0.0F, priceMultiplier);
        }
    }
}
