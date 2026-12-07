package com.lex0v0.piranport.domain.expedition;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 依序选择首条命中的物品或标签覆盖规则。
public record RouteOverrideRule(boolean isTag, @Nullable ResourceLocation targetId, int nodeId) {
    public RouteOverrideRule {
        nodeId = Math.max(0, nodeId);
    }

    public boolean isActive() {
        return nodeId > 0 && targetId != null;
    }

    public static int resolveNodeId(List<RouteOverrideRule> rules, ResourceLocation itemId,
                                    Predicate<ResourceLocation> matchesTag, int categoryNodeId, int overflowNodeId) {
        for (RouteOverrideRule rule : rules) {
            if (!rule.isActive()) continue;
            if (rule.isTag() ? matchesTag.test(rule.targetId()) : rule.targetId().equals(itemId)) {
                return rule.nodeId();
            }
        }
        return categoryNodeId > 0 ? categoryNodeId : Math.max(0, overflowNodeId);
    }
}
