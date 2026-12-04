package com.lex0v0.piranport.domain.npc;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

// 港区餐厅国别菜系定义（纯领域数据）：1 菜系对应 1 名值班舰娘主厨与 3 档营业菜单。
public record CanteenCuisineDefinition(
        String id,
        String titleKey,
        String chefNameKey,
        ResourceLocation chefShipId,
        ResourceLocation skinTexture,
        String greetingKey,
        int sortOrder,
        List<Dish> dishes) {

    public record Dish(
            ResourceLocation id,
            ResourceLocation itemId,
            int tier,
            int costPoints,
            int count,
            int sortOrder) {
        public Dish {
            Objects.requireNonNull(id, "dish id");
            Objects.requireNonNull(itemId, "dish itemId");
            if (tier < 1 || tier > 3) {
                throw new IllegalArgumentException("Dish tier must be 1..3: " + id + " tier=" + tier);
            }
            if (costPoints < 1) {
                throw new IllegalArgumentException("Dish costPoints must be >= 1: " + id);
            }
            if (count < 1 || count > 64) {
                throw new IllegalArgumentException("Dish count must be 1..64: " + id);
            }
        }
    }

    public CanteenCuisineDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Cuisine id cannot be blank");
        }
        titleKey = titleKey == null ? "" : titleKey;
        chefNameKey = chefNameKey == null ? "" : chefNameKey;
        Objects.requireNonNull(chefShipId, "chefShipId");
        Objects.requireNonNull(skinTexture, "skinTexture");
        greetingKey = greetingKey == null ? "" : greetingKey;
        dishes = dishes == null ? List.of() : dishes.stream()
                .sorted(Comparator.comparingInt(Dish::tier)
                        .thenComparingInt(Dish::sortOrder)
                        .thenComparing(d -> d.id().toString()))
                .toList();
    }

    public List<Dish> dishesForTier(int tier) {
        return dishes.stream().filter(d -> d.tier() == tier).toList();
    }
}
