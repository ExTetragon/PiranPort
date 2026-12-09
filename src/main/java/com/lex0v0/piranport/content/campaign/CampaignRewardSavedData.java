package com.lex0v0.piranport.content.campaign;

import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.decisive.DecisiveRewardMath;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.util.SavedDataCodecs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

// 维度级海域战役解耦宝库：按 (sitePos, runId, playerUuid) 持久化待领战备券与补给，保留 2 个游戏日，绝不阻塞站点冷却与复刷。
public final class CampaignRewardSavedData extends SavedData {
    private static final String DATA_NAME = "piranport_campaign_rewards";

    public record PendingReward(
            BlockPos sitePos,
            UUID runId,
            UUID playerUuid,
            ResourceLocation campaignId,
            boolean abyssalDimension,
            boolean ominous,
            boolean firstClearAtSite,
            int tickets,
            long createdGameTime,
            long expiresAtGameTime,
            List<ItemStack> extraItems,
            boolean decisiveReward,
            int meritMedals
    ) {
        public PendingReward(
                BlockPos sitePos, UUID runId, UUID playerUuid, ResourceLocation campaignId,
                boolean abyssalDimension, boolean ominous, boolean firstClearAtSite,
                int tickets, long createdGameTime, long expiresAtGameTime, List<ItemStack> extraItems) {
            this(sitePos, runId, playerUuid, campaignId, abyssalDimension, ominous, firstClearAtSite,
                    tickets, createdGameTime, expiresAtGameTime, extraItems, false, 0);
        }

        public PendingReward {
            sitePos = sitePos.immutable();
            tickets = Math.max(0, tickets);
            extraItems = extraItems == null ? List.of() : extraItems.stream().filter(s -> s != null && !s.isEmpty()).toList();
            meritMedals = Math.max(0, meritMedals);
        }

        public boolean isExpired(long nowGameTime) {
            return nowGameTime >= expiresAtGameTime;
        }
    }

    public record ClaimResult(
            int claimedRuns,
            int totalTickets,
            boolean grantedFirstRelayCore,
            int bonusRelayCores,
            int extraStackCount,
            int totalMeritMedals,
            boolean grantedFirstCoilgun,
            int bonusCoilguns,
            int legendaryCores
    ) {
        public static final ClaimResult EMPTY = new ClaimResult(0, 0, false, 0, 0, 0, false, 0, 0);

        public boolean claimedAny() {
            return claimedRuns > 0;
        }
    }

    public record PersistedCampaignRun(
            UUID runId,
            BlockPos buoyPos,
            ResourceLocation campaignId,
            boolean ominous,
            boolean abyssalDimension,
            List<UUID> participantUuids,
            List<UUID> waveEntityUuids,
            List<UUID> killedWaveEntities,
            int currentWaveIndex,
            boolean awaitingNextWave,
            int nextWaveRetryTicks,
            int nextWaveRetryCount,
            long lastActivityGameTime,
            int objectiveElapsedTicks,
            int objectiveTargetsSpawned,
            int objectiveTargetsKilled,
            int objectiveTargetsEscaped,
            long extraWaveOfferedUntilTick,
            boolean extraWaveActive,
            long startedGameTime,
            int totalKills,
            int playerDeaths,
            List<UUID> waveTargetUuids,
            List<UUID> killedTargetUuids,
            @Nullable UUID waveFlagshipUuid,
            int reinforceElapsedTicks
    ) {
        public PersistedCampaignRun(
                UUID runId, BlockPos buoyPos, ResourceLocation campaignId, boolean ominous,
                boolean abyssalDimension, List<UUID> participantUuids, List<UUID> waveEntityUuids,
                List<UUID> killedWaveEntities, int currentWaveIndex, boolean awaitingNextWave,
                int nextWaveRetryTicks, int nextWaveRetryCount, long lastActivityGameTime) {
            this(runId, buoyPos, campaignId, ominous, abyssalDimension,
                    participantUuids, waveEntityUuids, killedWaveEntities,
                    currentWaveIndex, awaitingNextWave, nextWaveRetryTicks, nextWaveRetryCount, lastActivityGameTime,
                    0, 0, 0, 0, 0L, false, lastActivityGameTime, 0, 0, List.of(), List.of(), null, 0);
        }

        public PersistedCampaignRun {
            buoyPos = buoyPos.immutable();
            participantUuids = participantUuids == null ? List.of() : List.copyOf(participantUuids);
            waveEntityUuids = waveEntityUuids == null ? List.of() : List.copyOf(waveEntityUuids);
            killedWaveEntities = killedWaveEntities == null ? List.of() : List.copyOf(killedWaveEntities);
            currentWaveIndex = Math.max(0, currentWaveIndex);
            nextWaveRetryTicks = Math.max(0, nextWaveRetryTicks);
            nextWaveRetryCount = Math.max(0, nextWaveRetryCount);
            lastActivityGameTime = Math.max(0L, lastActivityGameTime);
            objectiveElapsedTicks = Math.max(0, objectiveElapsedTicks);
            objectiveTargetsSpawned = Math.max(0, objectiveTargetsSpawned);
            objectiveTargetsKilled = Math.max(0, objectiveTargetsKilled);
            objectiveTargetsEscaped = Math.max(0, objectiveTargetsEscaped);
            extraWaveOfferedUntilTick = Math.max(0L, extraWaveOfferedUntilTick);
            startedGameTime = Math.max(0L, startedGameTime);
            totalKills = Math.max(0, totalKills);
            playerDeaths = Math.max(0, playerDeaths);
            waveTargetUuids = waveTargetUuids == null ? List.of() : List.copyOf(waveTargetUuids);
            killedTargetUuids = killedTargetUuids == null ? List.of() : List.copyOf(killedTargetUuids);
            reinforceElapsedTicks = Math.max(0, reinforceElapsedTicks);
        }
    }

    private final List<PendingReward> pendingRewards = new ArrayList<>();
    // 维度级权威站点冷却、单站首通、轻量最优用时与活跃战局元数据（冷重启无缝续战，防丢档/僵尸波次）。
    private final Map<BlockPos, Long> siteCooldownUntil = new HashMap<>();
    private final Map<BlockPos, Set<UUID>> siteFirstClears = new HashMap<>();
    private final Map<BlockPos, PersistedCampaignRun> activeRuns = new HashMap<>();
    private final Map<String, Long> bestClearTicks = new HashMap<>();

    public static SavedData.Factory<CampaignRewardSavedData> factory() {
        return new SavedData.Factory<>(CampaignRewardSavedData::new, CampaignRewardSavedData::load);
    }

    public static CampaignRewardSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public void setSiteCooldownUntil(BlockPos sitePos, long untilGameTime, long nowGameTime) {
        BlockPos key = sitePos.immutable();
        if (untilGameTime <= nowGameTime) {
            if (siteCooldownUntil.remove(key) != null) {
                setDirty();
            }
        } else {
            siteCooldownUntil.put(key, untilGameTime);
            setDirty();
        }
    }

    public long siteCooldownUntil(BlockPos sitePos, long nowGameTime) {
        Long until = siteCooldownUntil.get(sitePos);
        if (until == null) {
            return 0L;
        }
        if (until <= nowGameTime) {
            siteCooldownUntil.remove(sitePos);
            setDirty();
            return 0L;
        }
        return until;
    }

    public boolean hasFirstCleared(BlockPos sitePos, UUID playerUuid) {
        Set<UUID> cleared = siteFirstClears.get(sitePos);
        return cleared != null && cleared.contains(playerUuid);
    }

    public boolean markFirstClearIfAbsent(BlockPos sitePos, UUID playerUuid) {
        if (siteFirstClears.computeIfAbsent(sitePos.immutable(), k -> new HashSet<>()).add(playerUuid)) {
            setDirty();
            return true;
        }
        return false;
    }

    private static String bestClearKey(ResourceLocation campaignId, UUID playerUuid) {
        return campaignId + "|" + playerUuid;
    }

    public long getBestClearTicks(ResourceLocation campaignId, UUID playerUuid) {
        return bestClearTicks.getOrDefault(bestClearKey(campaignId, playerUuid), 0L);
    }

    public boolean recordBestClearIfFaster(ResourceLocation campaignId, UUID playerUuid, long clearTicks) {
        if (campaignId == null || playerUuid == null || clearTicks <= 0L) {
            return false;
        }
        String key = bestClearKey(campaignId, playerUuid);
        Long existing = bestClearTicks.get(key);
        if (existing == null || clearTicks < existing) {
            bestClearTicks.put(key, clearTicks);
            setDirty();
            return true;
        }
        return false;
    }

    public List<PersistedCampaignRun> activeRuns() {
        return activeRuns.isEmpty() ? List.of() : List.copyOf(activeRuns.values());
    }

    public void putActiveRun(PersistedCampaignRun run) {
        Objects.requireNonNull(run);
        activeRuns.put(run.buoyPos().immutable(), run);
        setDirty();
    }

    public void removeActiveRun(BlockPos buoyPos) {
        if (buoyPos != null && activeRuns.remove(buoyPos) != null) {
            setDirty();
        }
    }

    public int purgeExpired(long nowGameTime) {
        int removed = 0;
        Iterator<PendingReward> it = pendingRewards.iterator();
        while (it.hasNext()) {
            if (it.next().isExpired(nowGameTime)) {
                it.remove();
                removed++;
            }
        }
        boolean cooldownCleaned = siteCooldownUntil.entrySet().removeIf(e -> e.getValue() <= nowGameTime);
        if (removed > 0 || cooldownCleaned) {
            setDirty();
        }
        return removed;
    }

    public void addPending(PendingReward reward, long nowGameTime) {
        purgeExpired(nowGameTime);
        pendingRewards.removeIf(existing ->
                existing.sitePos().equals(reward.sitePos())
                        && existing.runId().equals(reward.runId())
                        && existing.playerUuid().equals(reward.playerUuid()));
        pendingRewards.add(reward);
        setDirty();
    }

    public boolean hasAnyPendingAtSite(BlockPos sitePos, long nowGameTime) {
        for (PendingReward reward : pendingRewards) {
            if (reward.sitePos().equals(sitePos) && !reward.isExpired(nowGameTime)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasPendingForPlayer(BlockPos sitePos, UUID playerUuid, long nowGameTime) {
        for (PendingReward reward : pendingRewards) {
            if (reward.sitePos().equals(sitePos)
                    && reward.playerUuid().equals(playerUuid)
                    && !reward.isExpired(nowGameTime)) {
                return true;
            }
        }
        return false;
    }

    public int pendingCountForPlayer(BlockPos sitePos, UUID playerUuid, long nowGameTime) {
        int count = 0;
        for (PendingReward reward : pendingRewards) {
            if (reward.sitePos().equals(sitePos)
                    && reward.playerUuid().equals(playerUuid)
                    && !reward.isExpired(nowGameTime)) {
                count++;
            }
        }
        return count;
    }

    public ClaimResult claimAllForPlayerAtSite(ServerLevel level, BlockPos sitePos, ServerPlayer player) {
        long now = level.getGameTime();
        purgeExpired(now);

        List<PendingReward> matched = new ArrayList<>();
        for (PendingReward reward : pendingRewards) {
            if (reward.sitePos().equals(sitePos) && reward.playerUuid().equals(player.getUUID())) {
                matched.add(reward);
            }
        }
        if (matched.isEmpty()) {
            return ClaimResult.EMPTY;
        }

        int totalTickets = 0;
        int extraStacks = 0;
        boolean grantedFirstRelay = false;
        int bonusRelayCores = 0;
        int totalMeritMedals = 0;
        boolean grantedFirstCoilgun = false;
        int bonusCoilguns = 0;
        int legendaryCores = 0;

        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        boolean firstCoilgunClaimed = ledger.firstDecisiveCoilgunClaimed();
        boolean firstRelayClaimed = ledger.abyssalCampaignRelayClaimed();
        boolean markFirstCoilgun = false;
        boolean markFirstRelay = false;
        List<ItemStack> toGrant = new ArrayList<>();
        RandomSource rng = level.getRandom();

        // 原子预构建全部待发物品，校验 /reload 后目录定义是否仍存在，成功后再扣减 pendingRewards 并 setDirty()。
        for (PendingReward reward : matched) {
            for (ItemStack extra : reward.extraItems()) {
                if (!extra.isEmpty()) {
                    toGrant.add(extra.copy());
                    extraStacks++;
                }
            }
            if (reward.decisiveReward()) {
                // 决战主岛宝库严格独立分支：绝不触发 M3 跨维中继核心保底，专职结算功勋、首次实验电磁炮保底与各院长 6★/T4 抽取。
                totalMeritMedals += Math.max(0, reward.meritMedals());
                boolean unweakened = reward.ominous();
                var bossVariant = com.lex0v0.piranport.domain.decisive.DecisiveBossVariant.bySpecId(reward.campaignId());
                if (!firstCoilgunClaimed) {
                    if (EquipmentDefinitions.find(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID).isPresent()) {
                        toGrant.add(EquipmentRules.create(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID));
                        firstCoilgunClaimed = true;
                        markFirstCoilgun = true;
                        grantedFirstCoilgun = true;
                    } else {
                        ModLog.warn(ModLog.Event.DECISIVE_BATTLE, "action", "claim_missing_equipment",
                                "id", DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID, "site", sitePos.toShortString());
                    }
                } else if (rng.nextDouble() < DecisiveRewardMath.bonusWeaponChance(unweakened)) {
                    ResourceLocation weaponId = DecisiveRewardMath.pickBossWeaponReward(bossVariant, rng.nextDouble());
                    if (EquipmentDefinitions.find(weaponId).isPresent()) {
                        toGrant.add(EquipmentRules.create(weaponId));
                        bonusCoilguns++;
                    } else {
                        ModLog.warn(ModLog.Event.DECISIVE_BATTLE, "action", "claim_missing_equipment",
                                "id", weaponId, "site", sitePos.toShortString());
                    }
                }
                if (rng.nextDouble() < DecisiveRewardMath.legendaryCoreChance(unweakened)) {
                    ResourceLocation shipId = DecisiveRewardMath.pickLegendaryShip(bossVariant);
                    if (ShipDefinitions.byId(shipId) != null) {
                        toGrant.add(RiggingCoreRules.create(shipId));
                        legendaryCores++;
                    } else {
                        ModLog.warn(ModLog.Event.DECISIVE_BATTLE, "action", "claim_missing_ship",
                                "id", shipId, "site", sitePos.toShortString());
                    }
                }
                continue;
            }
            totalTickets += Math.max(0, reward.tickets());
            if (reward.abyssalDimension()) {
                if (!firstRelayClaimed) {
                    toGrant.add(new ItemStack(ModItems.DIMENSIONAL_RELAY_CORE.get(), 1));
                    firstRelayClaimed = true;
                    markFirstRelay = true;
                    grantedFirstRelay = true;
                } else if (rng.nextDouble() < CampaignRewardMath.FIRST_CLEAR_RELAY_FALLBACK_CHANCE) {
                    toGrant.add(new ItemStack(ModItems.DIMENSIONAL_RELAY_CORE.get(), 1));
                    bonusRelayCores++;
                }
            }
        }

        // 所有物品构建完成后再原子移除记录并落盘。
        Iterator<PendingReward> it = pendingRewards.iterator();
        while (it.hasNext()) {
            PendingReward reward = it.next();
            if (reward.sitePos().equals(sitePos) && reward.playerUuid().equals(player.getUUID())) {
                it.remove();
            }
        }
        setDirty();

        boolean ledgerChanged = false;
        if (markFirstCoilgun) {
            ledger.markFirstDecisiveCoilgunClaimed();
            ledgerChanged = true;
        }
        if (markFirstRelay) {
            ledger.markAbyssalCampaignRelayClaimed();
            ledgerChanged = true;
        }
        for (ItemStack grant : toGrant) {
            InventoryUtil.giveOrDrop(player, grant);
        }
        if (totalTickets > 0) {
            InventoryUtil.giveOrDropCount(player, new ItemStack(ModItems.REQUISITION_TICKET.get()), totalTickets);
        }
        if (totalMeritMedals > 0) {
            InventoryUtil.giveOrDropCount(player, new ItemStack(ModItems.MERIT_MEDAL.get()), totalMeritMedals);
        }
        if (ledgerChanged) {
            NpcNetworking.syncLedgerTo(player, null);
        }
        return new ClaimResult(matched.size(), totalTickets, grantedFirstRelay, bonusRelayCores, extraStacks,
                totalMeritMedals, grantedFirstCoilgun, bonusCoilguns, legendaryCores);
    }

    public static List<ItemStack> buildDecisiveVictoryExtras(boolean unweakened, RandomSource rng) {
        List<ItemStack> extras = new ArrayList<>();
        int fuelBuckets = unweakened ? 4 : 3;
        for (int i = 0; i < fuelBuckets; i++) {
            extras.add(new ItemStack(ModItems.FUEL_OIL_BUCKET.get(), 1));
        }
        Item[] ammoPool = {
                ModItems.ARMOR_PIERCING_SHELL.get(),
                ModItems.GUIDED_TORPEDO.get(),
                ModItems.ANTI_SHIP_MISSILE.get()
        };
        extras.add(new ItemStack(ammoPool[rng.nextInt(ammoPool.length)], unweakened ? 32 : 24));
        extras.add(new ItemStack(ModItems.QUICK_REPAIR.get(), unweakened ? 4 : 3));
        extras.add(new ItemStack(ModItems.DAMAGE_CONTROL.get(), unweakened ? 2 : 1));
        extras.add(new ItemStack(ModItems.OUTFITTING_BLUEPRINT.get(), unweakened ? 3 : 2));
        return extras;
    }

    // 按维度与难度生成战地续航微盈补给及高难附加掉落（严禁产出 6★ 核心、T4 实验装备或功勋）。
    public static List<ItemStack> buildVictoryExtras(boolean abyssalDimension, boolean ominous, RandomSource rng) {
        List<ItemStack> extras = new ArrayList<>();
        int fuelBuckets = abyssalDimension ? (ominous ? 3 : 2) : (ominous ? 2 : 1);
        for (int i = 0; i < fuelBuckets; i++) {
            extras.add(new ItemStack(ModItems.FUEL_OIL_BUCKET.get(), 1));
        }

        Item[] overworldAmmo = {
                ModItems.HIGH_EXPLOSIVE_SHELL.get(),
                ModItems.ARMOR_PIERCING_SHELL.get(),
                ModItems.STRAIGHT_RUNNING_TORPEDO.get()
        };
        Item[] abyssalAmmo = {
                ModItems.ARMOR_PIERCING_SHELL.get(),
                ModItems.GUIDED_TORPEDO.get(),
                ModItems.ANTI_SHIP_MISSILE.get()
        };
        Item chosenAmmo = abyssalDimension
                ? abyssalAmmo[rng.nextInt(abyssalAmmo.length)]
                : overworldAmmo[rng.nextInt(overworldAmmo.length)];
        int ammoCount = abyssalDimension
                ? (ominous ? 24 + rng.nextInt(13) : 16 + rng.nextInt(9))
                : (ominous ? 18 + rng.nextInt(7) : 12 + rng.nextInt(5));
        extras.add(new ItemStack(chosenAmmo, ammoCount));

        int quickRepairs = abyssalDimension
                ? (ominous ? 3 + rng.nextInt(3) : 2 + rng.nextInt(2))
                : (ominous ? 2 + rng.nextInt(2) : 1 + rng.nextInt(2));
        extras.add(new ItemStack(ModItems.QUICK_REPAIR.get(), quickRepairs));

        if (ominous) {
            int blueprints = abyssalDimension ? 2 + rng.nextInt(2) : 1;
            int damageControls = abyssalDimension ? 1 + rng.nextInt(2) : 1;
            extras.add(new ItemStack(ModItems.OUTFITTING_BLUEPRINT.get(), blueprints));
            extras.add(new ItemStack(ModItems.DAMAGE_CONTROL.get(), damageControls));

            double equipChance = abyssalDimension ? 0.25 : 0.20;
            NavalTier targetTier = abyssalDimension ? NavalTier.T3 : NavalTier.T2;
            if (rng.nextDouble() < equipChance) {
                List<EquipmentDefinition> pool = EquipmentDefinitions.all().stream()
                        .filter(def -> def.tier() == targetTier)
                        .toList();
                if (!pool.isEmpty()) {
                    EquipmentDefinition picked = pool.get(rng.nextInt(pool.size()));
                    extras.add(EquipmentRules.create(picked.id()));
                }
            }
        }
        return extras;
    }

    private record CooldownEntry(BlockPos pos, long until) {}
    private record FirstClearEntry(BlockPos pos, List<UUID> players) {}
    private record BestClearEntry(String key, long ticks) {}

    private static final ResourceLocation DEFAULT_CAMPAIGN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "overworld_destroyer_raid");
    private static final Codec<PendingReward> REWARD_CODEC = RecordCodec.builder(PendingReward.class)
            .codec("sitePos", SavedDataCodecs.PACKED_POS)
            .defaultValue("campaignId", DEFAULT_CAMPAIGN_ID)
            .defaultValue("abyssalDimension", false).defaultValue("ominous", false)
            .defaultValue("firstClearAtSite", false).defaultValue("tickets", 0)
            .codec("extraItems", SavedDataCodecs.lenientList(ItemStack.CODEC, "CampaignReward.extraItems"))
            .defaultValue("extraItems", List.of())
            .defaultValue("decisiveReward", false).defaultValue("meritMedals", 0).build();
    private static final Codec<CooldownEntry> COOLDOWN_CODEC = RecordCodec.builder(CooldownEntry.class)
            .codec("pos", SavedDataCodecs.PACKED_POS).build();
    private static final Codec<FirstClearEntry> FIRST_CLEAR_CODEC = RecordCodec.builder(FirstClearEntry.class)
            .codec("pos", SavedDataCodecs.PACKED_POS)
            .codec("players", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "CampaignReward.players"))
            .defaultValue("players", List.of()).build();
    private static final Codec<PersistedCampaignRun> ACTIVE_RUN_CODEC = RecordCodec.builder(PersistedCampaignRun.class)
            .codec("buoyPos", SavedDataCodecs.PACKED_POS)
            .codec("participantUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "CampaignRun.participants"))
            .defaultValue("participantUuids", List.of())
            .codec("waveEntityUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "CampaignRun.waveEntities"))
            .defaultValue("waveEntityUuids", List.of())
            .codec("killedWaveEntities", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "CampaignRun.killedEntities"))
            .defaultValue("killedWaveEntities", List.of())
            .defaultValue("ominous", false)
            .defaultValue("abyssalDimension", false)
            .defaultValue("currentWaveIndex", 0)
            .defaultValue("awaitingNextWave", false)
            .defaultValue("nextWaveRetryTicks", 0)
            .defaultValue("nextWaveRetryCount", 0)
            .defaultValue("lastActivityGameTime", 0L)
            .defaultValue("objectiveElapsedTicks", 0)
            .defaultValue("objectiveTargetsSpawned", 0)
            .defaultValue("objectiveTargetsKilled", 0)
            .defaultValue("objectiveTargetsEscaped", 0)
            .defaultValue("extraWaveOfferedUntilTick", 0L)
            .defaultValue("extraWaveActive", false)
            .defaultValue("startedGameTime", 0L)
            .defaultValue("totalKills", 0)
            .defaultValue("playerDeaths", 0)
            .codec("waveTargetUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "CampaignRun.waveTargets"))
            .defaultValue("waveTargetUuids", List.of())
            .codec("killedTargetUuids", SavedDataCodecs.lenientList(UUIDUtil.STRING_CODEC, "CampaignRun.killedTargets"))
            .defaultValue("killedTargetUuids", List.of())
            .nullable("waveFlagshipUuid")
            .defaultValue("reinforceElapsedTicks", 0)
            .build();
    private static final Codec<BestClearEntry> BEST_CLEAR_CODEC = RecordCodec.builder(BestClearEntry.class).build();

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        SavedDataCodecs.writeList(tag, "PendingRewards", REWARD_CODEC, pendingRewards, registries);
        List<CooldownEntry> cooldowns = new ArrayList<>(siteCooldownUntil.size());
        siteCooldownUntil.forEach((pos, until) -> cooldowns.add(new CooldownEntry(pos, until)));
        SavedDataCodecs.writeList(tag, "SiteCooldowns", COOLDOWN_CODEC, cooldowns);
        List<FirstClearEntry> firstClears = new ArrayList<>(siteFirstClears.size());
        siteFirstClears.forEach((pos, players) -> {
            if (!players.isEmpty()) firstClears.add(new FirstClearEntry(pos, List.copyOf(players)));
        });
        SavedDataCodecs.writeList(tag, "SiteFirstClears", FIRST_CLEAR_CODEC, firstClears);
        SavedDataCodecs.writeList(tag, "ActiveCampaignRuns", ACTIVE_RUN_CODEC, activeRuns.values());
        List<BestClearEntry> bestEntries = new ArrayList<>(bestClearTicks.size());
        bestClearTicks.forEach((k, v) -> bestEntries.add(new BestClearEntry(k, v)));
        SavedDataCodecs.writeList(tag, "BestClearTicks", BEST_CLEAR_CODEC, bestEntries);
        return tag;
    }

    public static CampaignRewardSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        CampaignRewardSavedData data = new CampaignRewardSavedData();
        data.pendingRewards.addAll(SavedDataCodecs.readList(tag, "PendingRewards", REWARD_CODEC, registries));
        for (CooldownEntry entry : SavedDataCodecs.readList(tag, "SiteCooldowns", COOLDOWN_CODEC)) {
            if (entry.until() > 0L) data.siteCooldownUntil.put(entry.pos().immutable(), entry.until());
        }
        for (FirstClearEntry entry : SavedDataCodecs.readList(tag, "SiteFirstClears", FIRST_CLEAR_CODEC)) {
            if (!entry.players().isEmpty()) data.siteFirstClears.put(entry.pos().immutable(), new HashSet<>(entry.players()));
        }
        for (PersistedCampaignRun run : SavedDataCodecs.readList(tag, "ActiveCampaignRuns", ACTIVE_RUN_CODEC)) {
            if (run.runId() != null && run.buoyPos() != null && run.campaignId() != null) {
                data.activeRuns.put(run.buoyPos().immutable(), run);
            }
        }
        for (BestClearEntry entry : SavedDataCodecs.readList(tag, "BestClearTicks", BEST_CLEAR_CODEC)) {
            if (entry.key() != null && !entry.key().isBlank() && entry.ticks() > 0L) {
                data.bestClearTicks.put(entry.key(), entry.ticks());
            }
        }
        return data;
    }
}
