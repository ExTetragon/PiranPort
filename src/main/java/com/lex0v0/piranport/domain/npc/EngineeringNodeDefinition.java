package com.lex0v0.piranport.domain.npc;

import static com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath.MAX_ENGINEERING_NODE_LEVEL;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

// 节点定义及逐级增量；耗价与前置图由目录统一校验。
public record EngineeringNodeDefinition(
        ResourceLocation id, EngineeringBranch branch, int slotIndex, String titleKey, String descKey,
        int maxLevel, List<Integer> levelCosts, List<ResourceLocation> prerequisiteNodes,
        int minBranchTotalLevel, Map<String, List<Double>> effects) {

    public EngineeringNodeDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(branch);
        Objects.requireNonNull(titleKey);
        Objects.requireNonNull(descKey);
        if (slotIndex < 0 || slotIndex > 3 || maxLevel < 1 || maxLevel > MAX_ENGINEERING_NODE_LEVEL
                || minBranchTotalLevel < 0) {
            throw new IllegalArgumentException("Invalid engineering node: " + id);
        }
        levelCosts = List.copyOf(levelCosts);
        for (Integer cost : levelCosts) {
            if (cost == null || cost < 0 || cost > 1_000_000) {
                throw new IllegalArgumentException("Invalid engineering node cost in " + id + ": " + cost);
            }
        }
        prerequisiteNodes = List.copyOf(prerequisiteNodes);
        Map<String, List<Double>> copy = new HashMap<>();
        effects.forEach((key, values) -> {
            Objects.requireNonNull(key, "Null effect key in " + id);
            List<Double> copied = List.copyOf(values);
            for (Double v : copied) {
                if (v == null || !Double.isFinite(v) || Math.abs(v) > 10_000.0) {
                    throw new IllegalArgumentException("Invalid engineering node effect in " + id + "." + key + ": " + v);
                }
            }
            copy.put(key, copied);
        });
        effects = Map.copyOf(copy);
    }

    public int costForNextLevel(int currentLevel) {
        int level = Math.max(0, currentLevel);
        return level >= maxLevel || level >= levelCosts.size() ? -1 : levelCosts.get(level);
    }

    public double effectValue(String effectKey, int level) {
        List<Double> values = effects.getOrDefault(effectKey, List.of());
        int effectiveLevel = Math.min(level, Math.min(maxLevel, values.size()));
        return effectiveLevel <= 0 ? 0.0 : values.get(effectiveLevel - 1);
    }
}
