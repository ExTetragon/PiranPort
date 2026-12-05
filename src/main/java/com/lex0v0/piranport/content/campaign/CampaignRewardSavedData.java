package com.lex0v0.piranport.content.campaign;

import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.decisive.DecisiveRewardMath;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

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
            extraItems = extraItems == null ? List.of() : List.copyOf(extraItems);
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

    private final List<PendingReward> pendingRewards = new ArrayList<>();
    // 维度级权威站点冷却与单站首通记录：即便胜利/撤退瞬间浮标区块已卸载，重载后仍严格生效，不丢冷却与首通。
    private final Map<BlockPos, Long> siteCooldownUntil = new HashMap<>();
    private final Map<BlockPos, Set<UUID>> siteFirstClears = new HashMap<>();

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
        Iterator<PendingReward> it = pendingRewards.iterator();
        while (it.hasNext()) {
            PendingReward reward = it.next();
            if (reward.sitePos().equals(sitePos) && reward.playerUuid().equals(player.getUUID())) {
                matched.add(reward);
                it.remove();
            }
        }
        if (matched.isEmpty()) {
            return ClaimResult.EMPTY;
        }
        setDirty();

        int totalTickets = 0;
        int extraStacks = 0;
        boolean grantedFirstRelay = false;
        int bonusRelayCores = 0;
        int totalMeritMedals = 0;
        boolean grantedFirstCoilgun = false;
        int bonusCoilguns = 0;
        int legendaryCores = 0;

        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        boolean ledgerChanged = false;
        RandomSource rng = level.getRandom();

        for (PendingReward reward : matched) {
            for (ItemStack extra : reward.extraItems()) {
                if (!extra.isEmpty()) {
                    InventoryUtil.giveOrDrop(player, extra.copy());
                    extraStacks++;
                }
            }
            if (reward.decisiveReward()) {
                // 决战主岛宝库严格独立分支：绝不触发 M3 跨维中继核心保底，专职结算功勋、首次实验电磁炮保底与 6★/T4 抽取。
                totalMeritMedals += Math.max(0, reward.meritMedals());
                boolean unweakened = reward.ominous();
                if (!ledger.firstDecisiveCoilgunClaimed()) {
                    InventoryUtil.giveOrDrop(player, EquipmentRules.create(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID));
                    ledger.markFirstDecisiveCoilgunClaimed();
                    ledgerChanged = true;
                    grantedFirstCoilgun = true;
                } else if (rng.nextDouble() < DecisiveRewardMath.bonusCoilgunChance(unweakened)) {
                    InventoryUtil.giveOrDrop(player, EquipmentRules.create(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID));
                    bonusCoilguns++;
                }
                if (rng.nextDouble() < DecisiveRewardMath.legendaryCoreChance(unweakened)) {
                    ResourceLocation shipId = DecisiveRewardMath.pickLegendaryShip(rng.nextDouble());
                    InventoryUtil.giveOrDrop(player, RiggingCoreRules.create(shipId));
                    legendaryCores++;
                }
                continue;
            }
            totalTickets += Math.max(0, reward.tickets());
            if (reward.abyssalDimension()) {
                if (!ledger.abyssalCampaignRelayClaimed()) {
                    InventoryUtil.giveOrDrop(player, new ItemStack(ModItems.DIMENSIONAL_RELAY_CORE.get(), 1));
                    ledger.markAbyssalCampaignRelayClaimed();
                    ledgerChanged = true;
                    grantedFirstRelay = true;
                } else if (rng.nextDouble() < CampaignRewardMath.FIRST_CLEAR_RELAY_FALLBACK_CHANCE) {
                    InventoryUtil.giveOrDrop(player, new ItemStack(ModItems.DIMENSIONAL_RELAY_CORE.get(), 1));
                    bonusRelayCores++;
                }
            }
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

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (PendingReward reward : pendingRewards) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("X", reward.sitePos().getX());
            entry.putInt("Y", reward.sitePos().getY());
            entry.putInt("Z", reward.sitePos().getZ());
            entry.putUUID("RunId", reward.runId());
            entry.putUUID("PlayerUuid", reward.playerUuid());
            entry.putString("CampaignId", reward.campaignId().toString());
            entry.putBoolean("AbyssalDim", reward.abyssalDimension());
            entry.putBoolean("Ominous", reward.ominous());
            entry.putBoolean("FirstClear", reward.firstClearAtSite());
            entry.putInt("Tickets", reward.tickets());
            entry.putBoolean("Decisive", reward.decisiveReward());
            entry.putInt("MeritMedals", reward.meritMedals());
            entry.putLong("Created", reward.createdGameTime());
            entry.putLong("Expires", reward.expiresAtGameTime());
            ListTag itemsTag = new ListTag();
            for (ItemStack stack : reward.extraItems()) {
                if (!stack.isEmpty()) {
                    itemsTag.add(stack.save(registries));
                }
            }
            entry.put("Extras", itemsTag);
            list.add(entry);
        }
        tag.put("PendingRewards", list);
        ListTag cooldownList = new ListTag();
        for (var entry : siteCooldownUntil.entrySet()) {
            CompoundTag ct = new CompoundTag();
            ct.putInt("X", entry.getKey().getX());
            ct.putInt("Y", entry.getKey().getY());
            ct.putInt("Z", entry.getKey().getZ());
            ct.putLong("Until", entry.getValue());
            cooldownList.add(ct);
        }
        tag.put("SiteCooldowns", cooldownList);
        ListTag firstClearList = new ListTag();
        for (var entry : siteFirstClears.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            CompoundTag ft = new CompoundTag();
            ft.putInt("X", entry.getKey().getX());
            ft.putInt("Y", entry.getKey().getY());
            ft.putInt("Z", entry.getKey().getZ());
            ListTag players = new ListTag();
            for (UUID uuid : entry.getValue()) {
                players.add(StringTag.valueOf(uuid.toString()));
            }
            ft.put("Players", players);
            firstClearList.add(ft);
        }
        tag.put("SiteFirstClears", firstClearList);
        return tag;
    }

    public static CampaignRewardSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        CampaignRewardSavedData data = new CampaignRewardSavedData();
        ListTag list = tag.getList("PendingRewards", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.hasUUID("RunId") || !entry.hasUUID("PlayerUuid")) {
                continue;
            }
            BlockPos sitePos = new BlockPos(entry.getInt("X"), entry.getInt("Y"), entry.getInt("Z"));
            UUID runId = entry.getUUID("RunId");
            UUID playerUuid = entry.getUUID("PlayerUuid");
            ResourceLocation campaignId = Objects.requireNonNullElse(
                    ResourceLocation.tryParse(entry.getString("CampaignId")),
                    ResourceLocation.fromNamespaceAndPath("piranport", "overworld_destroyer_raid"));
            boolean abyssalDim = entry.getBoolean("AbyssalDim");
            boolean ominous = entry.getBoolean("Ominous");
            boolean firstClear = entry.getBoolean("FirstClear");
            int tickets = Math.max(0, entry.getInt("Tickets"));
            boolean decisiveReward = entry.getBoolean("Decisive");
            int meritMedals = Math.max(0, entry.getInt("MeritMedals"));
            long created = entry.getLong("Created");
            long expires = entry.getLong("Expires");
            List<ItemStack> extras = new ArrayList<>();
            ListTag itemsTag = entry.getList("Extras", Tag.TAG_COMPOUND);
            for (int j = 0; j < itemsTag.size(); j++) {
                ItemStack parsed = ItemStack.parseOptional(registries, itemsTag.getCompound(j));
                if (!parsed.isEmpty()) {
                    extras.add(parsed);
                }
            }
            data.pendingRewards.add(new PendingReward(
                    sitePos, runId, playerUuid, campaignId, abyssalDim, ominous, firstClear,
                    tickets, created, expires, extras, decisiveReward, meritMedals));
        }
        ListTag cooldownList = tag.getList("SiteCooldowns", Tag.TAG_COMPOUND);
        for (int i = 0; i < cooldownList.size(); i++) {
            CompoundTag ct = cooldownList.getCompound(i);
            long until = ct.getLong("Until");
            if (until > 0L) {
                data.siteCooldownUntil.put(new BlockPos(ct.getInt("X"), ct.getInt("Y"), ct.getInt("Z")), until);
            }
        }
        ListTag firstClearList = tag.getList("SiteFirstClears", Tag.TAG_COMPOUND);
        for (int i = 0; i < firstClearList.size(); i++) {
            CompoundTag ft = firstClearList.getCompound(i);
            BlockPos sitePos = new BlockPos(ft.getInt("X"), ft.getInt("Y"), ft.getInt("Z"));
            ListTag players = ft.getList("Players", Tag.TAG_STRING);
            Set<UUID> set = new HashSet<>();
            for (int j = 0; j < players.size(); j++) {
                try {
                    set.add(UUID.fromString(players.getString(j)));
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (!set.isEmpty()) {
                data.siteFirstClears.put(sitePos, set);
            }
        }
        return data;
    }
}
