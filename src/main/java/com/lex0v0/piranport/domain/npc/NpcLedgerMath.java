package com.lex0v0.piranport.domain.npc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

// 纯领域账本与抽签数学：日常/周常双周期计算、确定性防 SL 委托抽签、互斥组与限购判定。
public final class NpcLedgerMath {
    public static final long TICKS_PER_DAY = 24_000L;

    private NpcLedgerMath() {}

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

    // 确定性选择 5 大菜系之一（优先匹配群系提示，无匹配按加权随机选定）。
    public static String pickVillagerVariant(
            long seed,
            ResourceLocation biomeId,
            List<VillagerTradePoolDefinition> pools) {
        if (pools == null || pools.isEmpty()) return "default";
        if (biomeId != null) {
            List<VillagerTradePoolDefinition> biomeMatches = pools.stream()
                    .filter(p -> p.biomeHints().contains(biomeId))
                    .toList();
            if (!biomeMatches.isEmpty()) {
                return pickWeightedVariant(seed, biomeMatches);
            }
        }
        return pickWeightedVariant(seed, pools);
    }

    private static String pickWeightedVariant(long seed, List<VillagerTradePoolDefinition> pools) {
        int total = 0;
        for (var p : pools) total += Math.max(1, p.variantWeight());
        int pick = (int) Long.remainderUnsigned(splitMix64(seed), total);
        int acc = 0;
        for (var p : pools) {
            acc += Math.max(1, p.variantWeight());
            if (pick < acc) return p.variantId();
        }
        return pools.getLast().variantId();
    }

    public static boolean canPurchaseOffer(
            NpcTradeOffer offer,
            Map<ResourceLocation, Integer> lifetimeCounts,
            Set<String> claimedExclusiveGroups,
            Map<ResourceLocation, Integer> dailyCounts,
            Map<ResourceLocation, Integer> weeklyCounts,
            Set<ResourceLocation> unlockedBriefings,
            int totalCommissionsCompleted) {
        if (offer == null) return false;
        if (totalCommissionsCompleted < offer.minCommissionsCompleted()) return false;
        if (offer.rewardType() == NpcTradeOffer.RewardType.BRIEFING
                && unlockedBriefings != null
                && unlockedBriefings.contains(offer.rewardTarget())) {
            return false;
        }
        if (offer.exclusiveGroup() != null
                && claimedExclusiveGroups != null
                && claimedExclusiveGroups.contains(offer.exclusiveGroup())) {
            return false;
        }
        return switch (offer.limitType()) {
            case NONE -> true;
            case ONE_TIME -> {
                int cap = Math.max(1, offer.limitCount());
                int used = lifetimeCounts == null ? 0 : lifetimeCounts.getOrDefault(offer.id(), 0);
                yield used < cap;
            }
            case PER_DAILY -> {
                int cap = Math.max(1, offer.limitCount());
                int used = dailyCounts == null ? 0 : dailyCounts.getOrDefault(offer.id(), 0);
                yield used < cap;
            }
            case PER_WEEKLY -> {
                int cap = Math.max(1, offer.limitCount());
                int used = weeklyCounts == null ? 0 : weeklyCounts.getOrDefault(offer.id(), 0);
                yield used < cap;
            }
        };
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
