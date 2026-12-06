package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import java.util.List;

// 先用余点，再按入参顺序消耗整枚弹药。
public final class AmmoPointMath {
    private AmmoPointMath() {}

    public record AmmoSlotView(int slotIndex, AmmunitionType type, int count) {}

    public record AmmoDeductionPlan(boolean sufficient, int[] consumeCounts, int nextResidualPoints) {}

    public static int totalAvailablePoints(int currentResidualPoints, List<AmmoSlotView> slots) {
        long total = Math.max(0, currentResidualPoints);
        for (AmmoSlotView slot : slots) {
            total += (long) slot.count() * slot.type().materialPoints();
        }
        return (int) Math.min(total, Integer.MAX_VALUE);
    }

    public static AmmoDeductionPlan planDeduction(
            int requiredPoints, int currentResidualPoints, List<AmmoSlotView> slots) {
        int[] consumeCounts = new int[slots.size()];
        long remaining = Math.max(0, requiredPoints) - Math.max(0, currentResidualPoints);
        for (int index = 0; index < slots.size() && remaining > 0; index++) {
            AmmoSlotView slot = slots.get(index);
            int points = slot.type().materialPoints();
            int count = (int) Math.min(slot.count(), Math.ceilDiv(remaining, points));
            consumeCounts[index] = count;
            remaining -= (long) count * points;
        }
        if (remaining > 0) {
            return new AmmoDeductionPlan(false, new int[slots.size()], currentResidualPoints);
        }
        return new AmmoDeductionPlan(true, consumeCounts, (int) -remaining);
    }
}
