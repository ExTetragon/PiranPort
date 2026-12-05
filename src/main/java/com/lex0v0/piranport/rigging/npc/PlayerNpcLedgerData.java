package com.lex0v0.piranport.rigging.npc;

import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

// 玩家全局港务权益账本（死亡完整保留，跨港/拆台/重招绝不丢失；包含商店限购、委托、简报、工程局等级与餐厅储备点/营业经验）。
public final class PlayerNpcLedgerData {
    public static final int DAILY_SLOT_COUNT = 3;
    public static final int WEEKLY_SLOT_COUNT = 2;

    public record CommissionSlotState(ResourceLocation commissionId, int progress, boolean claimed) {
        public static final Codec<CommissionSlotState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(CommissionSlotState::commissionId),
                Codec.INT.optionalFieldOf("progress", 0).forGetter(CommissionSlotState::progress),
                Codec.BOOL.optionalFieldOf("claimed", false).forGetter(CommissionSlotState::claimed)
        ).apply(instance, CommissionSlotState::new));

        public static final StreamCodec<FriendlyByteBuf, CommissionSlotState> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, CommissionSlotState::commissionId,
                ByteBufCodecs.VAR_INT, CommissionSlotState::progress,
                ByteBufCodecs.BOOL, CommissionSlotState::claimed,
                CommissionSlotState::new);

        public CommissionSlotState {
            progress = Math.max(0, progress);
        }
    }

    public static final Codec<PlayerNpcLedgerData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("starter_pack_granted", false).forGetter(PlayerNpcLedgerData::starterPackGranted),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("lifetime_counts", Map.of())
                    .forGetter(d -> d.lifetimeCounts),
            Codec.STRING.listOf().optionalFieldOf("claimed_exclusive_groups", List.of())
                    .forGetter(d -> List.copyOf(d.claimedExclusiveGroups)),
            Codec.LONG.optionalFieldOf("active_daily_cycle", -1L).forGetter(PlayerNpcLedgerData::activeDailyCycleIndex),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("daily_trade_counts", Map.of())
                    .forGetter(d -> d.dailyTradeCounts),
            CommissionSlotState.CODEC.listOf().optionalFieldOf("daily_commissions", List.of())
                    .forGetter(d -> List.copyOf(d.dailyCommissions)),
            Codec.LONG.optionalFieldOf("active_weekly_cycle", -1L).forGetter(PlayerNpcLedgerData::activeWeeklyCycleIndex),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("weekly_trade_counts", Map.of())
                    .forGetter(d -> d.weeklyTradeCounts),
            CommissionSlotState.CODEC.listOf().optionalFieldOf("weekly_commissions", List.of())
                    .forGetter(d -> List.copyOf(d.weeklyCommissions)),
            Codec.INT.optionalFieldOf("total_commissions_completed", 0).forGetter(PlayerNpcLedgerData::totalCommissionsCompleted),
            ResourceLocation.CODEC.listOf().optionalFieldOf("unlocked_briefings", List.of())
                    .forGetter(d -> List.copyOf(d.unlockedBriefings)),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("engineering_levels", Map.of())
                    .forGetter(d -> d.engineeringLevels),
            Codec.INT.optionalFieldOf("canteen_supply_points", 0).forGetter(PlayerNpcLedgerData::canteenSupplyPoints),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("canteen_cuisine_xp", Map.of())
                    .forGetter(d -> d.canteenCuisineXp),
            Codec.BOOL.optionalFieldOf("abyssal_campaign_relay_claimed", false)
                    .forGetter(PlayerNpcLedgerData::abyssalCampaignRelayClaimed),
            Codec.BOOL.optionalFieldOf("first_decisive_coilgun_claimed", false)
                    .forGetter(PlayerNpcLedgerData::firstDecisiveCoilgunClaimed)
    ).apply(instance, PlayerNpcLedgerData::fromCodec));

    private boolean starterPackGranted;
    private final Map<ResourceLocation, Integer> lifetimeCounts = new LinkedHashMap<>();
    private final Set<String> claimedExclusiveGroups = new LinkedHashSet<>();
    private long activeDailyCycleIndex = -1L;
    private final Map<ResourceLocation, Integer> dailyTradeCounts = new LinkedHashMap<>();
    private final List<CommissionSlotState> dailyCommissions = new ArrayList<>();
    private long activeWeeklyCycleIndex = -1L;
    private final Map<ResourceLocation, Integer> weeklyTradeCounts = new LinkedHashMap<>();
    private final List<CommissionSlotState> weeklyCommissions = new ArrayList<>();
    private int totalCommissionsCompleted;
    private final Set<ResourceLocation> unlockedBriefings = new LinkedHashSet<>();
    private final Map<ResourceLocation, Integer> engineeringLevels = new LinkedHashMap<>();
    private int canteenSupplyPoints;
    private final Map<String, Integer> canteenCuisineXp = new LinkedHashMap<>();
    private boolean abyssalCampaignRelayClaimed;
    private boolean firstDecisiveCoilgunClaimed;

    public static PlayerNpcLedgerData empty() {
        return new PlayerNpcLedgerData();
    }

    private static PlayerNpcLedgerData fromCodec(
            boolean starterPackGranted,
            Map<ResourceLocation, Integer> lifetimeCounts,
            List<String> claimedExclusiveGroups,
            long activeDailyCycleIndex,
            Map<ResourceLocation, Integer> dailyTradeCounts,
            List<CommissionSlotState> dailyCommissions,
            long activeWeeklyCycleIndex,
            Map<ResourceLocation, Integer> weeklyTradeCounts,
            List<CommissionSlotState> weeklyCommissions,
            int totalCommissionsCompleted,
            List<ResourceLocation> unlockedBriefings,
            Map<ResourceLocation, Integer> engineeringLevels,
            int canteenSupplyPoints,
            Map<String, Integer> canteenCuisineXp,
            boolean abyssalCampaignRelayClaimed,
            boolean firstDecisiveCoilgunClaimed) {
        PlayerNpcLedgerData data = new PlayerNpcLedgerData();
        data.starterPackGranted = starterPackGranted;
        data.lifetimeCounts.putAll(lifetimeCounts);
        data.claimedExclusiveGroups.addAll(claimedExclusiveGroups);
        data.activeDailyCycleIndex = activeDailyCycleIndex;
        data.dailyTradeCounts.putAll(dailyTradeCounts);
        data.dailyCommissions.addAll(dailyCommissions);
        data.activeWeeklyCycleIndex = activeWeeklyCycleIndex;
        data.weeklyTradeCounts.putAll(weeklyTradeCounts);
        data.weeklyCommissions.addAll(weeklyCommissions);
        data.totalCommissionsCompleted = Math.max(0, totalCommissionsCompleted);
        data.unlockedBriefings.addAll(unlockedBriefings);
        if (engineeringLevels != null) {
            engineeringLevels.forEach((k, v) -> {
                if (k != null && v != null && v > 0) data.engineeringLevels.put(k, v);
            });
        }
        data.canteenSupplyPoints = Math.max(0, canteenSupplyPoints);
        if (canteenCuisineXp != null) {
            canteenCuisineXp.forEach((k, v) -> {
                if (k != null && !k.isBlank() && v != null && v > 0) data.canteenCuisineXp.put(k, v);
            });
        }
        data.abyssalCampaignRelayClaimed = abyssalCampaignRelayClaimed;
        data.firstDecisiveCoilgunClaimed = firstDecisiveCoilgunClaimed;
        return data;
    }

    public PlayerNpcLedgerData copy() {
        return fromCodec(
                starterPackGranted, lifetimeCounts, List.copyOf(claimedExclusiveGroups),
                activeDailyCycleIndex, dailyTradeCounts, List.copyOf(dailyCommissions),
                activeWeeklyCycleIndex, weeklyTradeCounts, List.copyOf(weeklyCommissions),
                totalCommissionsCompleted, List.copyOf(unlockedBriefings), engineeringLevels,
                canteenSupplyPoints, canteenCuisineXp, abyssalCampaignRelayClaimed, firstDecisiveCoilgunClaimed);
    }

    public boolean starterPackGranted() { return starterPackGranted; }
    public void markStarterPackGranted() { this.starterPackGranted = true; }

    public Map<ResourceLocation, Integer> lifetimeCounts() { return Map.copyOf(lifetimeCounts); }
    public Set<String> claimedExclusiveGroups() { return Set.copyOf(claimedExclusiveGroups); }
    public long activeDailyCycleIndex() { return activeDailyCycleIndex; }
    public Map<ResourceLocation, Integer> dailyTradeCounts() { return Map.copyOf(dailyTradeCounts); }
    public List<CommissionSlotState> dailyCommissions() { return List.copyOf(dailyCommissions); }
    public long activeWeeklyCycleIndex() { return activeWeeklyCycleIndex; }
    public Map<ResourceLocation, Integer> weeklyTradeCounts() { return Map.copyOf(weeklyTradeCounts); }
    public List<CommissionSlotState> weeklyCommissions() { return List.copyOf(weeklyCommissions); }
    public int totalCommissionsCompleted() { return totalCommissionsCompleted; }
    public Set<ResourceLocation> unlockedBriefings() { return Set.copyOf(unlockedBriefings); }
    public Map<ResourceLocation, Integer> engineeringLevels() { return Map.copyOf(engineeringLevels); }
    public int canteenSupplyPoints() { return canteenSupplyPoints; }
    public Map<String, Integer> canteenCuisineXp() { return Map.copyOf(canteenCuisineXp); }
    public boolean abyssalCampaignRelayClaimed() { return abyssalCampaignRelayClaimed; }

    public boolean markAbyssalCampaignRelayClaimed() {
        if (abyssalCampaignRelayClaimed) return false;
        abyssalCampaignRelayClaimed = true;
        return true;
    }

    public boolean firstDecisiveCoilgunClaimed() { return firstDecisiveCoilgunClaimed; }

    public boolean markFirstDecisiveCoilgunClaimed() {
        if (firstDecisiveCoilgunClaimed) return false;
        firstDecisiveCoilgunClaimed = true;
        return true;
    }

    public void addCanteenSupplyPoints(int delta) {
        if (delta <= 0) return;
        canteenSupplyPoints = (int) Math.min(Integer.MAX_VALUE, (long) canteenSupplyPoints + delta);
    }

    public boolean consumeCanteenSupplyPoints(int cost) {
        if (cost <= 0 || canteenSupplyPoints < cost) return false;
        canteenSupplyPoints -= cost;
        return true;
    }

    public int canteenCuisineXp(String cuisineId) {
        if (cuisineId == null || cuisineId.isBlank()) return 0;
        return Math.max(0, canteenCuisineXp.getOrDefault(cuisineId, 0));
    }

    public void addCanteenCuisineXp(String cuisineId, int delta) {
        if (cuisineId == null || cuisineId.isBlank() || delta <= 0) return;
        int current = canteenCuisineXp(cuisineId);
        canteenCuisineXp.put(cuisineId, (int) Math.min(Integer.MAX_VALUE, (long) current + delta));
    }

    public int engineeringLevel(ResourceLocation nodeId) {
        if (nodeId == null) return 0;
        return Math.max(0, engineeringLevels.getOrDefault(nodeId, 0));
    }

    public void setEngineeringLevel(ResourceLocation nodeId, int level) {
        if (nodeId == null) return;
        if (level <= 0) {
            engineeringLevels.remove(nodeId);
        } else {
            engineeringLevels.put(nodeId, level);
        }
    }

    public boolean isBriefingUnlocked(ResourceLocation briefingId) {
        return unlockedBriefings.contains(briefingId);
    }

    public boolean unlockBriefing(ResourceLocation briefingId) {
        return briefingId != null && unlockedBriefings.add(briefingId);
    }

    public void recordPurchase(
            ResourceLocation offerId,
            com.lex0v0.piranport.domain.npc.NpcTradeOffer.LimitType limitType,
            String exclusiveGroup) {
        if (exclusiveGroup != null && !exclusiveGroup.isBlank()) {
            claimedExclusiveGroups.add(exclusiveGroup);
        }
        switch (limitType) {
            case ONE_TIME -> lifetimeCounts.merge(offerId, 1, Integer::sum);
            case PER_DAILY -> dailyTradeCounts.merge(offerId, 1, Integer::sum);
            case PER_WEEKLY -> weeklyTradeCounts.merge(offerId, 1, Integer::sum);
            case NONE -> {}
        }
    }

    // 同步日常与周常双周期：严格将日/周限购清空与 cycleIdx 变更绑定，与委托列表为空解耦（彻底堵住空委托数据包无限重置限购漏洞）。
    public boolean ensureCyclesRefreshed(
            long worldSeed,
            UUID playerUuid,
            long worldDayTime,
            int dailyDays,
            int weeklyDays,
            ResourceLocation profileId) {
        boolean changed = false;
        long dailyIdx = NpcLedgerMath.cycleIndex(worldDayTime, dailyDays);
        boolean dailyCycleChanged = dailyIdx != activeDailyCycleIndex;
        if (dailyCycleChanged) {
            activeDailyCycleIndex = dailyIdx;
            dailyTradeCounts.clear();
            dailyCommissions.clear();
            changed = true;
        }
        if (dailyCycleChanged || dailyCommissions.isEmpty()) {
            List<NpcCommissionDefinition> rolled = NpcLedgerMath.rollCommissions(
                    worldSeed, playerUuid, NpcCommissionDefinition.CycleType.DAILY, dailyIdx,
                    NpcCatalog.commissionsForProfile(profileId, NpcCommissionDefinition.CycleType.DAILY),
                    DAILY_SLOT_COUNT);
            if (!rolled.isEmpty()) {
                dailyCommissions.clear();
                for (var def : rolled) {
                    dailyCommissions.add(new CommissionSlotState(def.id(), 0, false));
                }
                changed = true;
            }
        }

        long weeklyIdx = NpcLedgerMath.cycleIndex(worldDayTime, weeklyDays);
        boolean weeklyCycleChanged = weeklyIdx != activeWeeklyCycleIndex;
        if (weeklyCycleChanged) {
            activeWeeklyCycleIndex = weeklyIdx;
            weeklyTradeCounts.clear();
            weeklyCommissions.clear();
            changed = true;
        }
        if (weeklyCycleChanged || weeklyCommissions.isEmpty()) {
            List<NpcCommissionDefinition> rolled = NpcLedgerMath.rollCommissions(
                    worldSeed, playerUuid, NpcCommissionDefinition.CycleType.WEEKLY, weeklyIdx,
                    NpcCatalog.commissionsForProfile(profileId, NpcCommissionDefinition.CycleType.WEEKLY),
                    WEEKLY_SLOT_COUNT);
            if (!rolled.isEmpty()) {
                weeklyCommissions.clear();
                for (var def : rolled) {
                    weeklyCommissions.add(new CommissionSlotState(def.id(), 0, false));
                }
                changed = true;
            }
        }
        return changed;
    }

    public boolean advanceMatchingCommissions(
            java.util.function.Predicate<NpcCommissionDefinition> matcher, int delta) {
        if (delta <= 0) return false;
        boolean changed = false;
        changed |= advanceList(dailyCommissions, matcher, delta);
        changed |= advanceList(weeklyCommissions, matcher, delta);
        return changed;
    }

    private static boolean advanceList(
            List<CommissionSlotState> list,
            java.util.function.Predicate<NpcCommissionDefinition> matcher,
            int delta) {
        boolean changed = false;
        for (int i = 0; i < list.size(); i++) {
            CommissionSlotState slot = list.get(i);
            if (slot.claimed()) continue;
            NpcCommissionDefinition def = NpcCatalog.commission(slot.commissionId()).orElse(null);
            if (def == null || !matcher.test(def)) continue;
            if (slot.progress() >= def.requiredCount()) continue;
            int next = Math.min(def.requiredCount(), slot.progress() + delta);
            list.set(i, new CommissionSlotState(slot.commissionId(), next, false));
            changed = true;
        }
        return changed;
    }

    public CommissionSlotState findCommission(ResourceLocation commissionId) {
        for (var s : dailyCommissions) {
            if (s.commissionId().equals(commissionId)) return s;
        }
        for (var s : weeklyCommissions) {
            if (s.commissionId().equals(commissionId)) return s;
        }
        return null;
    }

    public boolean markCommissionClaimed(ResourceLocation commissionId, int finalProgress) {
        for (int i = 0; i < dailyCommissions.size(); i++) {
            if (dailyCommissions.get(i).commissionId().equals(commissionId)) {
                if (dailyCommissions.get(i).claimed()) return false;
                dailyCommissions.set(i, new CommissionSlotState(commissionId, finalProgress, true));
                totalCommissionsCompleted++;
                return true;
            }
        }
        for (int i = 0; i < weeklyCommissions.size(); i++) {
            if (weeklyCommissions.get(i).commissionId().equals(commissionId)) {
                if (weeklyCommissions.get(i).claimed()) return false;
                weeklyCommissions.set(i, new CommissionSlotState(commissionId, finalProgress, true));
                totalCommissionsCompleted++;
                return true;
            }
        }
        return false;
    }

    // 客户端只读快照，供 S2C_PortNpcLedgerSyncPayload 传输与全部港区界面渲染。
    public record Snapshot(
            boolean starterPackGranted,
            Map<ResourceLocation, Integer> lifetimeCounts,
            Set<String> claimedExclusiveGroups,
            long activeDailyCycleIndex,
            Map<ResourceLocation, Integer> dailyTradeCounts,
            List<CommissionSlotState> dailyCommissions,
            long activeWeeklyCycleIndex,
            Map<ResourceLocation, Integer> weeklyTradeCounts,
            List<CommissionSlotState> weeklyCommissions,
            int totalCommissionsCompleted,
            Set<ResourceLocation> unlockedBriefings,
            int anchorCooldownSeconds,
            boolean npcAlive,
            UUID npcInstanceUuid,
            long catalogRevision,
            Map<ResourceLocation, Integer> engineeringLevels,
            ResourceLocation anchorProfileId,
            int canteenSupplyPoints,
            Map<String, Integer> canteenCuisineXp,
            HarborHubSnapshot harbor,
            boolean abyssalCampaignRelayClaimed) {

        public Snapshot {
            engineeringLevels = engineeringLevels == null ? Map.of() : Map.copyOf(engineeringLevels);
            anchorProfileId = anchorProfileId == null ? NpcCatalog.ADMIRALTY_PROFILE_ID : anchorProfileId;
            canteenSupplyPoints = Math.max(0, canteenSupplyPoints);
            canteenCuisineXp = canteenCuisineXp == null ? Map.of() : Map.copyOf(canteenCuisineXp);
            harbor = harbor == null ? HarborHubSnapshot.EMPTY : harbor;
        }

        public Snapshot(boolean starterPackGranted,
                        Map<ResourceLocation, Integer> lifetimeCounts,
                        Set<String> claimedExclusiveGroups,
                        long activeDailyCycleIndex,
                        Map<ResourceLocation, Integer> dailyTradeCounts,
                        List<CommissionSlotState> dailyCommissions,
                        long activeWeeklyCycleIndex,
                        Map<ResourceLocation, Integer> weeklyTradeCounts,
                        List<CommissionSlotState> weeklyCommissions,
                        int totalCommissionsCompleted,
                        Set<ResourceLocation> unlockedBriefings,
                        int anchorCooldownSeconds,
                        boolean npcAlive,
                        UUID npcInstanceUuid,
                        long catalogRevision,
                        Map<ResourceLocation, Integer> engineeringLevels,
                        ResourceLocation anchorProfileId,
                        int canteenSupplyPoints,
                        Map<String, Integer> canteenCuisineXp,
                        HarborHubSnapshot harbor) {
            this(starterPackGranted, lifetimeCounts, claimedExclusiveGroups,
                    activeDailyCycleIndex, dailyTradeCounts, dailyCommissions,
                    activeWeeklyCycleIndex, weeklyTradeCounts, weeklyCommissions,
                    totalCommissionsCompleted, unlockedBriefings, anchorCooldownSeconds,
                    npcAlive, npcInstanceUuid, catalogRevision, engineeringLevels,
                    anchorProfileId, canteenSupplyPoints, canteenCuisineXp, harbor, false);
        }

        public static final Snapshot EMPTY = new Snapshot(
                false, Map.of(), Set.of(), 0L, Map.of(), List.of(),
                0L, Map.of(), List.of(), 0, Set.of(), 0, false, new UUID(0L, 0L), 1L,
                Map.of(), NpcCatalog.ADMIRALTY_PROFILE_ID, 0, Map.of(), HarborHubSnapshot.EMPTY);

        public int engineeringLevel(ResourceLocation nodeId) {
            return nodeId == null ? 0 : Math.max(0, engineeringLevels.getOrDefault(nodeId, 0));
        }

        public int cuisineXp(String cuisineId) {
            return (cuisineId == null || cuisineId.isBlank()) ? 0 : Math.max(0, canteenCuisineXp.getOrDefault(cuisineId, 0));
        }
    }

    public Snapshot toSnapshot(int anchorCooldownSeconds, boolean npcAlive, UUID npcInstanceUuid, long catalogRevision) {
        return toSnapshot(anchorCooldownSeconds, npcAlive, npcInstanceUuid, catalogRevision,
                NpcCatalog.ADMIRALTY_PROFILE_ID, HarborHubSnapshot.EMPTY);
    }

    public Snapshot toSnapshot(int anchorCooldownSeconds, boolean npcAlive, UUID npcInstanceUuid,
                               long catalogRevision, ResourceLocation anchorProfileId, HarborHubSnapshot harbor) {
        return new Snapshot(
                starterPackGranted,
                lifetimeCounts(),
                claimedExclusiveGroups(),
                activeDailyCycleIndex,
                dailyTradeCounts(),
                dailyCommissions(),
                activeWeeklyCycleIndex,
                weeklyTradeCounts(),
                weeklyCommissions(),
                totalCommissionsCompleted,
                unlockedBriefings(),
                Math.max(0, anchorCooldownSeconds),
                npcAlive,
                npcInstanceUuid == null ? new UUID(0L, 0L) : npcInstanceUuid,
                catalogRevision,
                engineeringLevels(),
                anchorProfileId,
                canteenSupplyPoints,
                canteenCuisineXp(),
                harbor,
                abyssalCampaignRelayClaimed);
    }
}
