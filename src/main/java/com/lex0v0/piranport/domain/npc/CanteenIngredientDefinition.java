package com.lex0v0.piranport.domain.npc;

import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

// 港区餐厅原版食材入库折算定义（纯领域数据）：投入原版食材直接转为玩家个人厨房食材储备点。
public record CanteenIngredientDefinition(
        ResourceLocation itemId,
        int supplyPoints,
        int categoryOrder) {

    public CanteenIngredientDefinition {
        Objects.requireNonNull(itemId, "ingredient itemId");
        if (supplyPoints < 1) {
            throw new IllegalArgumentException("Ingredient supplyPoints must be >= 1: " + itemId);
        }
    }
}
