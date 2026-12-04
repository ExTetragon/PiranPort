package com.lex0v0.piranport.domain.npc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;

// NPC、初始舰礼包与村民交易全数据化不可变目录，支持 /reload 原子切换与修订号校验。
public final class NpcCatalog {
    public static final ResourceLocation ELLA_PROFILE_ID = ResourceLocation.fromNamespaceAndPath("piranport", "port_ella");
    public static final ResourceLocation DEFAULT_STARTER_PACK_ID = ResourceLocation.fromNamespaceAndPath("piranport", "default_starter_pack");

    private static final AtomicLong REVISION_SEQ = new AtomicLong(1L);
    private static final Object WRITE_LOCK = new Object();

    private static volatile Snapshot active = Snapshot.EMPTY;

    private NpcCatalog() {}

    public record Snapshot(
            long revision,
            Map<ResourceLocation, NpcProfileDefinition> profiles,
            Map<ResourceLocation, NpcTradeOffer> trades,
            Map<ResourceLocation, NpcCommissionDefinition> commissions,
            Map<ResourceLocation, NpcBriefingDefinition> briefings,
            Map<ResourceLocation, StarterPackDefinition> starterPacks,
            Map<ResourceLocation, VillagerTradePoolDefinition> villagerPools) {

        public static final Snapshot EMPTY = new Snapshot(
                1L, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());

        public Snapshot {
            profiles = Map.copyOf(profiles);
            trades = Map.copyOf(trades);
            commissions = Map.copyOf(commissions);
            briefings = Map.copyOf(briefings);
            starterPacks = Map.copyOf(starterPacks);
            villagerPools = Map.copyOf(villagerPools);
        }
    }

    public static Snapshot snapshot() {
        return active;
    }

    public static long revision() {
        return active.revision();
    }

    // 全部写入必须加锁串行化：Minecraft 单人建档加载数据包时 6 个 ReloadListener 会在 ForkJoinPool 并行 apply，无锁覆写会导致其余 5 个目录被清空。
    public static void replaceProfiles(Map<ResourceLocation, NpcProfileDefinition> profiles) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    new LinkedHashMap<>(profiles), prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.villagerPools());
        }
    }

    public static void replaceTrades(Map<ResourceLocation, NpcTradeOffer> trades) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), new LinkedHashMap<>(trades), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), prev.villagerPools());
        }
    }

    public static void replaceCommissions(Map<ResourceLocation, NpcCommissionDefinition> commissions) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), new LinkedHashMap<>(commissions),
                    prev.briefings(), prev.starterPacks(), prev.villagerPools());
        }
    }

    public static void replaceBriefings(Map<ResourceLocation, NpcBriefingDefinition> briefings) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    new LinkedHashMap<>(briefings), prev.starterPacks(), prev.villagerPools());
        }
    }

    public static void replaceStarterPacks(Map<ResourceLocation, StarterPackDefinition> starterPacks) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), new LinkedHashMap<>(starterPacks), prev.villagerPools());
        }
    }

    public static void replaceVillagerPools(Map<ResourceLocation, VillagerTradePoolDefinition> villagerPools) {
        synchronized (WRITE_LOCK) {
            Snapshot prev = active;
            active = new Snapshot(REVISION_SEQ.incrementAndGet(),
                    prev.profiles(), prev.trades(), prev.commissions(),
                    prev.briefings(), prev.starterPacks(), new LinkedHashMap<>(villagerPools));
        }
    }

    // 供客户端同步整包覆盖（不覆盖服务端村民池以外的本地字段）。
    public static void applySyncedClientCatalog(
            long revision,
            List<NpcProfileDefinition> profiles,
            List<NpcTradeOffer> trades,
            List<NpcCommissionDefinition> commissions,
            List<NpcBriefingDefinition> briefings,
            List<StarterPackDefinition> starterPacks) {
        synchronized (WRITE_LOCK) {
            Map<ResourceLocation, NpcProfileDefinition> pMap = new LinkedHashMap<>();
            for (var p : profiles) pMap.put(p.id(), p);
            Map<ResourceLocation, NpcTradeOffer> tMap = new LinkedHashMap<>();
            for (var t : trades) tMap.put(t.id(), t);
            Map<ResourceLocation, NpcCommissionDefinition> cMap = new LinkedHashMap<>();
            for (var c : commissions) cMap.put(c.id(), c);
            Map<ResourceLocation, NpcBriefingDefinition> bMap = new LinkedHashMap<>();
            for (var b : briefings) bMap.put(b.id(), b);
            Map<ResourceLocation, StarterPackDefinition> sMap = new LinkedHashMap<>();
            for (var s : starterPacks) sMap.put(s.id(), s);
            active = new Snapshot(revision, pMap, tMap, cMap, bMap, sMap, active.villagerPools());
        }
    }

    public static void reset() {
        synchronized (WRITE_LOCK) {
            active = Snapshot.EMPTY;
        }
    }

    public static Optional<NpcProfileDefinition> profile(ResourceLocation id) {
        return Optional.ofNullable(active.profiles().get(id));
    }

    public static Optional<NpcTradeOffer> trade(ResourceLocation id) {
        return Optional.ofNullable(active.trades().get(id));
    }

    public static List<NpcTradeOffer> tradesForProfile(ResourceLocation profileId) {
        List<NpcTradeOffer> list = new ArrayList<>();
        for (var offer : active.trades().values()) {
            if (offer.npcProfile().equals(profileId)) {
                list.add(offer);
            }
        }
        list.sort(Comparator.comparingInt(NpcTradeOffer::sortOrder).thenComparing(o -> o.id().toString()));
        return list;
    }

    public static Optional<NpcCommissionDefinition> commission(ResourceLocation id) {
        return Optional.ofNullable(active.commissions().get(id));
    }

    public static List<NpcCommissionDefinition> commissionsForProfile(
            ResourceLocation profileId, NpcCommissionDefinition.CycleType cycleType) {
        List<NpcCommissionDefinition> list = new ArrayList<>();
        for (var c : active.commissions().values()) {
            if (c.npcProfile().equals(profileId) && c.cycleType() == cycleType) {
                list.add(c);
            }
        }
        list.sort(Comparator.comparingInt(NpcCommissionDefinition::slotIndex).thenComparing(c -> c.id().toString()));
        return list;
    }

    public static Optional<NpcBriefingDefinition> briefing(ResourceLocation id) {
        return Optional.ofNullable(active.briefings().get(id));
    }

    public static List<NpcBriefingDefinition> briefingsForProfile(ResourceLocation profileId) {
        List<NpcBriefingDefinition> list = new ArrayList<>();
        for (var b : active.briefings().values()) {
            if (b.npcProfile().equals(profileId)) {
                list.add(b);
            }
        }
        list.sort(Comparator.comparingInt(NpcBriefingDefinition::sortOrder).thenComparing(b -> b.id().toString()));
        return list;
    }

    public static Optional<StarterPackDefinition> defaultStarterPack() {
        StarterPackDefinition def = active.starterPacks().get(DEFAULT_STARTER_PACK_ID);
        if (def != null) return Optional.of(def);
        return active.starterPacks().values().stream().findFirst();
    }

    public static List<VillagerTradePoolDefinition> villagerPoolsFor(ResourceLocation professionId) {
        List<VillagerTradePoolDefinition> list = new ArrayList<>();
        for (var pool : active.villagerPools().values()) {
            if (pool.professionId().equals(professionId)) {
                list.add(pool);
            }
        }
        list.sort(Comparator.comparing(VillagerTradePoolDefinition::variantId));
        return list;
    }

    public static Optional<VillagerTradePoolDefinition> villagerPool(ResourceLocation professionId, String variantId) {
        for (var pool : active.villagerPools().values()) {
            if (pool.professionId().equals(professionId) && pool.variantId().equals(variantId)) {
                return Optional.of(pool);
            }
        }
        return Optional.empty();
    }
}
