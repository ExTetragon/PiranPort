package com.lex0v0.piranport.content.campaign;

import com.lex0v0.piranport.content.item.FuelBarrelItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.SavedDataCodecs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

// 维度级海域战役状态存档：维护站点冷却、单站首通、最优用时与活跃战局元数据，并提供战役/决战奖励箱附加物品构建。
public final class CampaignRewardSavedData extends SavedData {
    private static final String DATA_NAME = "piranport_campaign_rewards";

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
        int before = siteCooldownUntil.size();
        if (siteCooldownUntil.entrySet().removeIf(e -> e.getValue() <= nowGameTime)) {
            setDirty();
            return before - siteCooldownUntil.size();
        }
        return 0;
    }

    public static int computeCampaignBlueprints(boolean abyssalDimension, boolean ominous, boolean firstClear, boolean partialConvoySink) {
        int base = (abyssalDimension ? (ominous ? 4 : 2) : (ominous ? 2 : 1)) + (firstClear ? 1 : 0);
        return partialConvoySink ? Math.max(1, (int) Math.ceil(base * 0.70)) : base;
    }

    public static int computeDecisiveBlueprints(boolean rematch, boolean unweakened) {
        return rematch ? 3 : (unweakened ? 5 : 3);
    }

    private static int nextRange(RandomSource rng, int minInclusive, int maxInclusive) {
        return minInclusive + rng.nextInt(Math.max(1, maxInclusive - minInclusive + 1));
    }

    public static List<ItemStack> buildDecisiveVictoryExtras(boolean rematch, boolean unweakened, RandomSource rng) {
        List<ItemStack> extras = new ArrayList<>();
        extras.add(FuelBarrelItem.createAbyssalRewardFuelBarrel(rng));
        Item[] ammoPool = {
                ModItems.ARMOR_PIERCING_SHELL.get(),
                ModItems.GUIDED_TORPEDO.get(),
                ModItems.ANTI_SHIP_MISSILE.get()
        };
        extras.add(new ItemStack(ammoPool[rng.nextInt(ammoPool.length)], unweakened ? 32 : 24));
        extras.add(new ItemStack(ModItems.QUICK_REPAIR.get(), unweakened ? 4 : 3));
        extras.add(new ItemStack(ModItems.DAMAGE_CONTROL.get(), unweakened ? 2 : 1));
        RewardChestSupport.addChunked(extras, ModItems.OUTFITTING_BLUEPRINT.get(), computeDecisiveBlueprints(rematch, unweakened));
        // 原版战利品补给：与高强度决战投入匹配，含随机 0–2 下界合金锭。
        RewardChestSupport.addChunked(extras, Items.IRON_BLOCK, nextRange(rng, 8, 12));
        RewardChestSupport.addChunked(extras, Items.GOLD_BLOCK, nextRange(rng, 3, 5));
        RewardChestSupport.addChunked(extras, Items.DIAMOND, unweakened ? nextRange(rng, 12, 18) : nextRange(rng, 8, 14));
        RewardChestSupport.addChunked(extras, Items.EMERALD, nextRange(rng, 16, 24));
        RewardChestSupport.addChunked(extras, Items.ANCIENT_DEBRIS, unweakened ? nextRange(rng, 4, 6) : nextRange(rng, 2, 4));
        int netheriteIngots = nextRange(rng, 0, 2);
        if (netheriteIngots > 0) {
            RewardChestSupport.addChunked(extras, Items.NETHERITE_INGOT, netheriteIngots);
        }
        RewardChestSupport.addChunked(extras, Items.EXPERIENCE_BOTTLE, nextRange(rng, 32, 48));
        return extras;
    }

    // 按维度与难度生成海域战役奖励箱中的固定舾装图纸、续航补给、原版战利品与凶兆附加掉落（严禁产出 6★ 核心、T4 实验装备或功勋）。
    public static List<ItemStack> buildVictoryExtras(boolean abyssalDimension, boolean ominous, int blueprints, RandomSource rng) {
        List<ItemStack> extras = new ArrayList<>();
        RewardChestSupport.addChunked(extras, ModItems.OUTFITTING_BLUEPRINT.get(), blueprints);

        if (abyssalDimension) {
            extras.add(FuelBarrelItem.createAbyssalRewardFuelBarrel(rng));
        } else {
            int fuelBuckets = ominous ? 2 : 1;
            for (int i = 0; i < fuelBuckets; i++) {
                extras.add(new ItemStack(ModItems.FUEL_OIL_BUCKET.get(), 1));
            }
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

        addCampaignVanillaSupply(extras, abyssalDimension, ominous, rng);

        if (ominous) {
            int damageControls = abyssalDimension ? 1 + rng.nextInt(2) : 1;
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

    private static void addCampaignVanillaSupply(List<ItemStack> extras, boolean abyssalDimension, boolean ominous, RandomSource rng) {
        if (!abyssalDimension) {
            Item[] overworldSpecialty = {Items.REDSTONE, Items.LAPIS_LAZULI, Items.GOLD_INGOT};
            Item picked = overworldSpecialty[rng.nextInt(overworldSpecialty.length)];
            if (ominous) {
                RewardChestSupport.addChunked(extras, Items.IRON_INGOT, nextRange(rng, 36, 54));
                RewardChestSupport.addChunked(extras, Items.COPPER_INGOT, nextRange(rng, 36, 54));
                RewardChestSupport.addChunked(extras, Items.COAL, nextRange(rng, 36, 54));
                RewardChestSupport.addChunked(extras, Items.EMERALD, nextRange(rng, 6, 12));
                RewardChestSupport.addChunked(extras, picked, nextRange(rng, 24, 36));
                RewardChestSupport.addChunked(extras, Items.EXPERIENCE_BOTTLE, nextRange(rng, 12, 18));
                RewardChestSupport.addChunked(extras, Items.DIAMOND, nextRange(rng, 2, 4));
                RewardChestSupport.addChunked(extras, Items.OBSIDIAN, nextRange(rng, 6, 10));
            } else {
                RewardChestSupport.addChunked(extras, Items.IRON_INGOT, nextRange(rng, 24, 36));
                RewardChestSupport.addChunked(extras, Items.COPPER_INGOT, nextRange(rng, 24, 36));
                RewardChestSupport.addChunked(extras, Items.COAL, nextRange(rng, 24, 36));
                RewardChestSupport.addChunked(extras, Items.EMERALD, nextRange(rng, 4, 8));
                RewardChestSupport.addChunked(extras, picked, nextRange(rng, 16, 24));
                RewardChestSupport.addChunked(extras, Items.EXPERIENCE_BOTTLE, nextRange(rng, 8, 12));
            }
            return;
        }
        Item abyssalMineral = rng.nextBoolean() ? Items.REDSTONE : Items.QUARTZ;
        if (ominous) {
            RewardChestSupport.addChunked(extras, Items.IRON_BLOCK, nextRange(rng, 6, 9));
            RewardChestSupport.addChunked(extras, Items.GOLD_INGOT, nextRange(rng, 27, 42));
            RewardChestSupport.addChunked(extras, abyssalMineral, nextRange(rng, 48, 72));
            RewardChestSupport.addChunked(extras, Items.DIAMOND, nextRange(rng, 5, 8));
            RewardChestSupport.addChunked(extras, Items.EMERALD, nextRange(rng, 12, 21));
            RewardChestSupport.addChunked(extras, Items.EXPERIENCE_BOTTLE, nextRange(rng, 24, 36));
            RewardChestSupport.addChunked(extras, Items.ANCIENT_DEBRIS, nextRange(rng, 1, 2));
            RewardChestSupport.addChunked(extras, rng.nextBoolean() ? Items.BLAZE_ROD : Items.ENDER_PEARL, nextRange(rng, 6, 10));
        } else {
            RewardChestSupport.addChunked(extras, Items.IRON_BLOCK, nextRange(rng, 4, 6));
            RewardChestSupport.addChunked(extras, Items.GOLD_INGOT, nextRange(rng, 18, 28));
            RewardChestSupport.addChunked(extras, abyssalMineral, nextRange(rng, 32, 48));
            RewardChestSupport.addChunked(extras, Items.DIAMOND, nextRange(rng, 3, 5));
            RewardChestSupport.addChunked(extras, Items.EMERALD, nextRange(rng, 8, 14));
            RewardChestSupport.addChunked(extras, Items.EXPERIENCE_BOTTLE, nextRange(rng, 16, 24));
        }
    }

    private record CooldownEntry(BlockPos pos, long until) {}
    private record FirstClearEntry(BlockPos pos, List<UUID> players) {}
    private record BestClearEntry(String key, long ticks) {}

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
