package com.lex0v0.piranport.domain.npc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

// 纯领域港务账本与数学：提督府 25×25×25（±12 格）对称领域判定、日常/周常双周期与确定性防 SL 委托抽签、互斥组与限购判定。
public final class NpcLedgerMath {
    public static final long TICKS_PER_DAY = 24_000L;
    public static final int HARBOR_RADIUS = HarborInfrastructureMath.DEFAULT_RADIUS;
    public static final int MAX_PURCHASE_BATCH = 10;
    public static final int HIGH_PRICE_CONFIRM_THRESHOLD = 20;

    private NpcLedgerMath() {}

    public static boolean isWithinHarborBounds(int ax, int ay, int az, int bx, int by, int bz) {
        return isWithinHarborBounds(ax, ay, az, bx, by, bz, HARBOR_RADIUS);
    }

    public static boolean isWithinHarborBounds(int ax, int ay, int az, int bx, int by, int bz, int radius) {
        return HarborInfrastructureMath.isWithinBounds(ax, ay, az, bx, by, bz, radius);
    }

    public static long cycleIndex(long worldDayTime, int cycleDays) {
        int safeDays = Math.max(1, cycleDays);
        long safeTime = Math.max(0L, worldDayTime);
        return Math.floorDiv(safeTime, TICKS_PER_DAY * safeDays);
    }

    // 基于 (worldSeed, playerUuid, cycleType, cycleIndex, slotIndex) 确定性加权抽取，杜绝拆台/重登刷单。
    public static List<NpcCommissionDefinition> rollCommissions(
            long worldSeed,
            UUID playerUuid,
            NpcCommissionDefinition.CycleType cycleType,
            long cycleIndex,
            List<NpcCommissionDefinition> pool,
            int slotCount) {
        if (pool == null || pool.isEmpty() || slotCount <= 0) {
            return List.of();
        }
        List<NpcCommissionDefinition> selected = new ArrayList<>(slotCount);
        Set<ResourceLocation> usedIds = new HashSet<>();
        for (int slot = 0; slot < slotCount; slot++) {
            final int targetSlot = slot;
            List<NpcCommissionDefinition> candidates = pool.stream()
                    .filter(c -> c.slotIndex() == targetSlot && !usedIds.contains(c.id()))
                    .sorted(Comparator.comparing(c -> c.id().toString()))
                    .toList();
            if (candidates.isEmpty()) {
                candidates = pool.stream()
                        .filter(c -> !usedIds.contains(c.id()))
                        .sorted(Comparator.comparing(c -> c.id().toString()))
                        .toList();
            }
            if (candidates.isEmpty()) break;
            int totalWeight = 0;
            for (var c : candidates) totalWeight += Math.max(1, c.weight());
            long mix = mixHash(worldSeed, playerUuid, cycleType.ordinal(), cycleIndex, slot);
            int pick = (int) Long.remainderUnsigned(mix, totalWeight);
            NpcCommissionDefinition chosen = candidates.getLast();
            int acc = 0;
            for (var c : candidates) {
                acc += Math.max(1, c.weight());
                if (pick < acc) {
                    chosen = c;
                    break;
                }
            }
            selected.add(chosen);
            usedIds.add(chosen.id());
        }
        return List.copyOf(selected);
    }

    public static int clampPurchaseBatch(int requestedAmount) {
        return Math.clamp(requestedAmount, 1, MAX_PURCHASE_BATCH);
    }

    public static boolean requiresPurchaseConfirm(NpcTradeOffer offer, long totalPrimaryCost) {
        if (offer == null) return false;
        if (totalPrimaryCost >= HIGH_PRICE_CONFIRM_THRESHOLD) return true;
        return offer.limitType() == NpcTradeOffer.LimitType.ONE_TIME
                && (offer.rewardType() == NpcTradeOffer.RewardType.RIGGING_CORE
                        || offer.rewardType() == NpcTradeOffer.RewardType.EQUIPMENT);
    }

    public static int remainingOfferPurchases(
            NpcTradeOffer offer,
            Map<ResourceLocation, Integer> lifetimeCounts,
            Set<String> claimedExclusiveGroups,
            Map<ResourceLocation, Integer> dailyCounts,
            Map<ResourceLocation, Integer> weeklyCounts,
            int totalCommissionsCompleted) {
        if (offer == null) return 0;
        if (totalCommissionsCompleted < offer.minCommissionsCompleted()) return 0;
        if (offer.exclusiveGroup() != null
                && claimedExclusiveGroups != null
                && claimedExclusiveGroups.contains(offer.exclusiveGroup())) {
            return 0;
        }
        int remaining = switch (offer.limitType()) {
            case NONE -> Integer.MAX_VALUE;
            case ONE_TIME -> remainingInMap(offer, lifetimeCounts);
            case PER_DAILY -> remainingInMap(offer, dailyCounts);
            case PER_WEEKLY -> remainingInMap(offer, weeklyCounts);
        };
        return offer.exclusiveGroup() != null ? Math.min(1, remaining) : remaining;
    }

    private static int remainingInMap(NpcTradeOffer offer, Map<ResourceLocation, Integer> counts) {
        int cap = Math.max(1, offer.limitCount());
        int used = counts == null ? 0 : Math.max(0, counts.getOrDefault(offer.id(), 0));
        return Math.max(0, cap - used);
    }

    public static boolean canPurchaseOffer(
            NpcTradeOffer offer,
            Map<ResourceLocation, Integer> lifetimeCounts,
            Set<String> claimedExclusiveGroups,
            Map<ResourceLocation, Integer> dailyCounts,
            Map<ResourceLocation, Integer> weeklyCounts,
            int totalCommissionsCompleted) {
        return remainingOfferPurchases(
                offer, lifetimeCounts, claimedExclusiveGroups, dailyCounts, weeklyCounts, totalCommissionsCompleted) > 0;
    }

    private static long mixHash(long worldSeed, UUID playerUuid, int cycleKind, long cycleIndex, int slot) {
        long h = worldSeed;
        h = splitMix64(h ^ (playerUuid == null ? 0L : playerUuid.getMostSignificantBits()));
        h = splitMix64(h ^ (playerUuid == null ? 0L : playerUuid.getLeastSignificantBits()));
        h = splitMix64(h ^ (((long) cycleKind << 32) ^ cycleIndex));
        return splitMix64(h ^ (slot * 0x9E3779B97F4A7C15L));
    }

    private static long splitMix64(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
