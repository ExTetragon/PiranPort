package com.lex0v0.piranport.registry;

import com.google.common.collect.ImmutableSet;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.VillagerTradePoolDefinition;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

// 注册轨 1 原版双职业村民（港区炊事员 / 海港工匠）、独立 POI 及数据驱动变种交易挂接。
public final class ModVillagers {
    public static final ResourceLocation PORT_CHEF_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_chef");
    public static final ResourceLocation HARBOR_ARTISAN_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "harbor_artisan");
    private static final ResourceLocation EMERALD_ID = ResourceLocation.withDefaultNamespace("emerald");

    public static final DeferredRegister<PoiType> POI_TYPES =
            DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, PiranPort.MODID);
    public static final DeferredRegister<VillagerProfession> PROFESSIONS =
            DeferredRegister.create(Registries.VILLAGER_PROFESSION, PiranPort.MODID);

    public static final DeferredHolder<PoiType, PoiType> NAVAL_POT_POI = POI_TYPES.register("naval_pot",
            () -> new PoiType(ImmutableSet.copyOf(ModBlocks.NAVAL_POT.get().getStateDefinition().getPossibleStates()), 1, 1));

    public static final DeferredHolder<PoiType, PoiType> HARBOR_DRAFTING_TABLE_POI = POI_TYPES.register("harbor_drafting_table",
            () -> new PoiType(ImmutableSet.copyOf(ModBlocks.HARBOR_DRAFTING_TABLE.get().getStateDefinition().getPossibleStates()), 1, 1));

    public static final DeferredHolder<VillagerProfession, VillagerProfession> PORT_CHEF = PROFESSIONS.register("port_chef",
            () -> new VillagerProfession(
                    "port_chef",
                    holder -> holder.is(NAVAL_POT_POI.getKey()),
                    holder -> holder.is(NAVAL_POT_POI.getKey()),
                    ImmutableSet.of(),
                    ImmutableSet.of(),
                    SoundEvents.VILLAGER_WORK_BUTCHER));

    public static final DeferredHolder<VillagerProfession, VillagerProfession> HARBOR_ARTISAN = PROFESSIONS.register("harbor_artisan",
            () -> new VillagerProfession(
                    "harbor_artisan",
                    holder -> holder.is(HARBOR_DRAFTING_TABLE_POI.getKey()),
                    holder -> holder.is(HARBOR_DRAFTING_TABLE_POI.getKey()),
                    ImmutableSet.of(),
                    ImmutableSet.of(),
                    SoundEvents.VILLAGER_WORK_MASON));

    private ModVillagers() {}

    public static void register(IEventBus modEventBus) {
        POI_TYPES.register(modEventBus);
        PROFESSIONS.register(modEventBus);
    }

    // 挂接 Game 总线 VillagerTradesEvent：由 NpcCatalog 数据驱动生成 1..5 级变种交易。
    public static void onVillagerTrades(VillagerTradesEvent event) {
        VillagerProfession prof = event.getType();
        if (prof == PORT_CHEF.get()) {
            registerDataDrivenLevels(event, PORT_CHEF_ID);
        } else if (prof == HARBOR_ARTISAN.get()) {
            registerDataDrivenLevels(event, HARBOR_ARTISAN_ID);
        }
    }

    private static void registerDataDrivenLevels(VillagerTradesEvent event, ResourceLocation professionId) {
        for (int level = 1; level <= 5; level++) {
            List<VillagerTrades.ItemListing> list = event.getTrades().get(level);
            // 每级放 1 个收购槽 + 2 个特产出售槽（原版每次升级抽 2 条，确保稳定产出对应菜系/港建商品且不重复）。
            list.add(new DataDrivenTradeListing(professionId, level, true));
            list.add(new DataDrivenTradeListing(professionId, level, false));
            list.add(new DataDrivenTradeListing(professionId, level, false));
        }
    }

    // 若旧存档中已有港区炊事员/海港工匠因历史空目录缓存而保存了空交易表，在交互前按当前等级无损补齐对应变种交易。
    public static boolean repairEmptyOffersIfNeeded(Villager villager) {
        VillagerProfession prof = villager.getVillagerData().getProfession();
        ResourceLocation profId;
        if (prof == PORT_CHEF.get()) {
            profId = PORT_CHEF_ID;
        } else if (prof == HARBOR_ARTISAN.get()) {
            profId = HARBOR_ARTISAN_ID;
        } else {
            return false;
        }
        if (NpcCatalog.villagerPoolsFor(profId).isEmpty()) {
            return false;
        }
        MerchantOffers offers = villager.getOffers();
        if (!offers.isEmpty()) {
            return false;
        }
        var byLevel = VillagerTrades.TRADES.get(prof);
        if (byLevel == null || byLevel.isEmpty()) {
            return false;
        }
        int maxLevel = Math.max(1, Math.min(5, villager.getVillagerData().getLevel()));
        RandomSource random = villager.getRandom();
        for (int lv = 1; lv <= maxLevel; lv++) {
            VillagerTrades.ItemListing[] listings = byLevel.get(lv);
            if (listings == null || listings.length == 0) continue;
            List<VillagerTrades.ItemListing> pool = new ArrayList<>(List.of(listings));
            int added = 0;
            while (added < 2 && !pool.isEmpty()) {
                VillagerTrades.ItemListing listing = pool.remove(random.nextInt(pool.size()));
                MerchantOffer offer = listing.getOffer(villager, random);
                if (offer != null) {
                    offers.add(offer);
                    added++;
                }
            }
        }
        return !offers.isEmpty();
    }

    // 解析或首次锁定村民的变种 ID（如港区炊事员的 5 大菜系）；未成交退职时会重置以便重选。
    public static String resolveOrAssignVariant(Villager villager, ResourceLocation professionId) {
        List<VillagerTradePoolDefinition> pools = NpcCatalog.villagerPoolsFor(professionId);
        if (pools.isEmpty()) {
            return "default";
        }
        String existing = villager.getData(ModAttachments.VILLAGER_VARIANT);
        if (existing != null && !existing.isBlank() && NpcCatalog.villagerPool(professionId, existing).isPresent()) {
            return existing;
        }
        ResourceLocation biomeId = villager.level().getBiome(villager.blockPosition())
                .unwrapKey()
                .map(net.minecraft.resources.ResourceKey::location)
                .orElse(null);
        long seed = villager.getUUID().getMostSignificantBits()
                ^ villager.getUUID().getLeastSignificantBits()
                ^ villager.level().getGameTime();
        String chosen = NpcLedgerMath.pickVillagerVariant(seed, biomeId, pools);
        villager.setData(ModAttachments.VILLAGER_VARIANT, chosen);
        applyVariantDisplayName(villager, professionId, chosen);
        return chosen;
    }

    private static void applyVariantDisplayName(Villager villager, ResourceLocation professionId, String variantId) {
        if (villager.hasCustomName()) {
            return;
        }
        NpcCatalog.villagerPool(professionId, variantId).ifPresent(pool -> {
            if (!pool.variantTitleKey().isBlank() && !"default".equals(variantId)) {
                villager.setCustomName(Component.translatable(pool.variantTitleKey()));
            }
        });
    }

    // 动态读取 NpcCatalog 的村民交易条目：确保 /reload 生效、5 菜系严格独立且不重复推入相同商品。
    private static final class DataDrivenTradeListing implements VillagerTrades.ItemListing {
        private final ResourceLocation professionId;
        private final int level;
        private final boolean buyEmeraldSlot;

        private DataDrivenTradeListing(ResourceLocation professionId, int level, boolean buyEmeraldSlot) {
            this.professionId = professionId;
            this.level = level;
            this.buyEmeraldSlot = buyEmeraldSlot;
        }

        @Override
        public @Nullable MerchantOffer getOffer(Entity trader, RandomSource random) {
            String variant = (trader instanceof Villager villager)
                    ? resolveOrAssignVariant(villager, professionId)
                    : "default";
            VillagerTradePoolDefinition pool = NpcCatalog.villagerPool(professionId, variant)
                    .or(() -> {
                        var all = NpcCatalog.villagerPoolsFor(professionId);
                        return all.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(all.getFirst());
                    })
                    .orElse(null);
            if (pool == null) {
                return null;
            }
            List<VillagerTradePoolDefinition.TradeEntry> levelEntries = pool.levels().get(level);
            if (levelEntries == null || levelEntries.isEmpty()) {
                return null;
            }

            List<VillagerTradePoolDefinition.TradeEntry> matching = new ArrayList<>();
            for (var entry : levelEntries) {
                boolean isBuyForEmerald = EMERALD_ID.equals(entry.resultItemId());
                if (isBuyForEmerald == buyEmeraldSlot) {
                    matching.add(entry);
                }
            }
            if (matching.isEmpty()) {
                matching.addAll(levelEntries);
            }

            MerchantOffers existingOffers = (trader instanceof Villager v) ? v.getOffers() : null;
            List<VillagerTradePoolDefinition.TradeEntry> nonDuplicate = new ArrayList<>();
            for (var entry : matching) {
                if (!hasSimilarOffer(existingOffers, entry)) {
                    nonDuplicate.add(entry);
                }
            }
            List<VillagerTradePoolDefinition.TradeEntry> candidates = nonDuplicate.isEmpty() ? matching : nonDuplicate;
            VillagerTradePoolDefinition.TradeEntry picked = candidates.get(random.nextInt(candidates.size()));

            Item costItem = BuiltInRegistries.ITEM.getOptional(picked.costItemId()).orElse(Items.AIR);
            Item resultItem = BuiltInRegistries.ITEM.getOptional(picked.resultItemId()).orElse(Items.AIR);
            if (costItem == Items.AIR || resultItem == Items.AIR) {
                return null;
            }
            return new MerchantOffer(
                    new ItemCost(costItem, picked.costCount()),
                    new ItemStack(resultItem, picked.resultCount()),
                    picked.maxUses(),
                    picked.villagerXp(),
                    picked.priceMultiplier());
        }

        private static boolean hasSimilarOffer(@Nullable MerchantOffers offers, VillagerTradePoolDefinition.TradeEntry entry) {
            if (offers == null || offers.isEmpty()) return false;
            Item cost = BuiltInRegistries.ITEM.getOptional(entry.costItemId()).orElse(Items.AIR);
            Item result = BuiltInRegistries.ITEM.getOptional(entry.resultItemId()).orElse(Items.AIR);
            for (MerchantOffer offer : offers) {
                if (offer.getBaseCostA().is(cost) && offer.getResult().is(result)) {
                    return true;
                }
            }
            return false;
        }
    }
}
