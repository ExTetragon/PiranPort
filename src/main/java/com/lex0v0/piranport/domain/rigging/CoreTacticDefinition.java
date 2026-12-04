package com.lex0v0.piranport.domain.rigging;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 单枚舰装核心战术的数据驱动纯领域定义（data/<ns>/piranport/core_tactics/*.json）。
public record CoreTacticDefinition(
        ResourceLocation id,
        Category category,
        String titleKey,
        String summaryKey,
        String triggerKey,
        String descKey,
        int sortOrder,
        List<ItemCost> enrollCosts,
        Map<String, Double> effects) {

    public enum Category {
        NAVIGATION("navigation", "gui.piranport.academy.cat.navigation"),
        COMBAT("combat", "gui.piranport.academy.cat.combat"),
        SURVIVAL("survival", "gui.piranport.academy.cat.survival"),
        FIT("fit", "gui.piranport.academy.cat.fit");

        private final String serializedName;
        private final String translationKey;

        Category(String serializedName, String translationKey) {
            this.serializedName = serializedName;
            this.translationKey = translationKey;
        }

        public String serializedName() { return serializedName; }
        public String translationKey() { return translationKey; }

        public static Optional<Category> tryParse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return Optional.empty();
            String norm = raw.trim().toLowerCase(Locale.ROOT);
            for (var c : values()) {
                if (c.serializedName.equals(norm) || c.name().equalsIgnoreCase(norm)) {
                    return Optional.of(c);
                }
            }
            return Optional.empty();
        }
    }

    public record ItemCost(ResourceLocation itemId, int count) {
        public ItemCost {
            Objects.requireNonNull(itemId, "itemId");
            if (count <= 0) {
                throw new IllegalArgumentException("ItemCost count must be > 0: " + itemId);
            }
        }
    }

    public CoreTacticDefinition {
        Objects.requireNonNull(id, "id");
        category = category == null ? Category.COMBAT : category;
        String base = "tactic.piranport." + id.getPath();
        titleKey = titleKey == null || titleKey.isBlank() ? base : titleKey;
        summaryKey = summaryKey == null || summaryKey.isBlank() ? base + ".summary" : summaryKey;
        triggerKey = triggerKey == null || triggerKey.isBlank() ? base + ".trigger" : triggerKey;
        descKey = descKey == null || descKey.isBlank() ? base + ".desc" : descKey;
        enrollCosts = enrollCosts == null ? List.of() : List.copyOf(enrollCosts);
        if (effects == null || effects.isEmpty()) {
            effects = Map.of();
        } else {
            Map<String, Double> clean = new LinkedHashMap<>();
            for (var entry : effects.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && Double.isFinite(entry.getValue())) {
                    clean.put(entry.getKey(), entry.getValue());
                }
            }
            effects = Map.copyOf(clean);
        }
    }

    public double effectOrDefault(String key, double fallback) {
        Double v = effects.get(key);
        return v != null && Double.isFinite(v) ? v : fallback;
    }
}
