package com.lex0v0.piranport.domain.expedition;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 保存精炼配方的原料、产物和加工参数。
public record PortRefineryRecipeDefinition(
        ResourceLocation id,
        List<IngredientSpec> inputs,
        ResourceLocation outputItem,
        int outputCount,
        @Nullable ResourceLocation nuggetItem,
        @Nullable String nuggetTag,
        int baseTicks,
        int fuelCostMb,
        boolean allowBonusYield
) {
    public PortRefineryRecipeDefinition {
        inputs = List.copyOf(inputs);
        if (inputs.isEmpty() || outputCount < 1 || baseTicks < 1 || fuelCostMb < 0) {
            throw new IllegalArgumentException("Invalid refinery recipe: " + id);
        }
    }

    public record IngredientSpec(@Nullable ResourceLocation itemId, @Nullable String tagId, int count) {
        public IngredientSpec {
            if (count < 1 || (itemId == null) == (tagId == null)) {
                throw new IllegalArgumentException("Refinery ingredient requires one item or tag and a positive count");
            }
        }
    }
}
