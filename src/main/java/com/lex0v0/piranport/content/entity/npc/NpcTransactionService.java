package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.blockentity.EngineeringBureauBlockEntity;
import com.lex0v0.piranport.content.blockentity.HarborLiaisonBlockEntity;
import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.EngineeringBureauMenu;
import com.lex0v0.piranport.content.menu.PortNpcMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 服务端港务原子事务引擎：按当前打开的锚点容器校验距离/在场状态、限购/互斥与材料扣缴，缺一即拒不吞币。
public final class NpcTransactionService {
    private NpcTransactionService() {}

    // 核验玩家当前打开的锚点菜单与容器会话 ID，直接返回对应已加载锚点方块实体。
    private static @Nullable AbstractPortNpcAnchorBlockEntity resolveOpenAnchor(ServerPlayer player, int containerId) {
        if (player == null || player.isSpectator() || player.containerMenu == null
                || player.containerMenu.containerId != containerId
                || !(player.level() instanceof ServerLevel sl)) {
            return null;
        }
        BlockPos anchorPos;
        Class<? extends AbstractPortNpcAnchorBlockEntity> expectedBe;
        if (player.containerMenu instanceof PortNpcMenu pm) {
            if (!pm.stillValid(player)) return null;
            anchorPos = pm.anchorPos();
            expectedBe = HarborLiaisonBlockEntity.class;
        } else if (player.containerMenu instanceof EngineeringBureauMenu em) {
            if (!em.stillValid(player)) return null;
            anchorPos = em.anchorPos();
            expectedBe = EngineeringBureauBlockEntity.class;
        } else {
            return null;
        }
        if (!sl.isLoaded(anchorPos)) return null;
        return expectedBe.isInstance(sl.getBlockEntity(anchorPos))
                ? expectedBe.cast(sl.getBlockEntity(anchorPos))
                : null;
    }

    public static boolean handleAction(ServerPlayer player, PortNpcActionPayload payload) {
        if (payload == null) return false;
        AbstractPortNpcAnchorBlockEntity be = resolveOpenAnchor(player, payload.containerId());
        if (be == null || !(player.level() instanceof ServerLevel sl)) {
            return false;
        }

        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ELLA_PROFILE_ID);

        if (payload.action() == PortNpcActionPayload.ActionType.SUMMON_NPC) {
            boolean ok = be.trySummonOrRecall(sl, player);
            NpcNetworking.syncLedgerTo(player, be);
            return ok;
        }

        if (be.getManagedNpc() == null) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.npc_unavailable"), true);
            NpcNetworking.syncLedgerTo(player, be);
            return false;
        }

        boolean success = switch (payload.action()) {
            case BUY_OFFER -> executeBuyOffer(player, ledger, be, payload.entryId());
            case CLAIM_COMMISSION -> NpcCatalog.ELLA_PROFILE_ID.equals(be.profileId())
                    && executeClaimCommission(player, ledger, payload.entryId());
            case UPGRADE_ENGINEERING_NODE -> (be instanceof EngineeringBureauBlockEntity)
                    && executeUpgradeEngineeringNode(player, ledger, payload.entryId());
            default -> false;
        };
        NpcNetworking.syncLedgerTo(player, be);
        return success;
    }

    private static boolean executeBuyOffer(ServerPlayer player, PlayerNpcLedgerData ledger,
                                           AbstractPortNpcAnchorBlockEntity anchor, ResourceLocation offerId) {
        NpcTradeOffer offer = NpcCatalog.trade(offerId).orElse(null);
        if (offer == null || !offer.npcProfile().equals(anchor.profileId())) {
            return false;
        }
        if (!NpcLedgerMath.canPurchaseOffer(
                offer,
                ledger.lifetimeCounts(),
                ledger.claimedExclusiveGroups(),
                ledger.dailyTradeCounts(),
                ledger.weeklyTradeCounts(),
                ledger.unlockedBriefings(),
                ledger.totalCommissionsCompleted())) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.limit_reached"), true);
            return false;
        }

        Map<Item, Integer> aggregatedCosts = new LinkedHashMap<>();
        Item trophyItem = ModItems.NAVAL_TROPHY.get();
        if (offer.costTrophy() > 0) {
            aggregatedCosts.put(trophyItem, offer.costTrophy());
        }
        for (var extra : offer.extraItemCosts()) {
            if (extra.count() <= 0) return false;
            Item item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(Items.AIR);
            if (item == Items.AIR) return false;
            aggregatedCosts.merge(item, extra.count(), Integer::sum);
        }
        if (aggregatedCosts.isEmpty()) return false;
        for (var entry : aggregatedCosts.entrySet()) {
            if (countMatching(player.getInventory(), stack -> stack.is(entry.getKey())) < entry.getValue()) {
                String msgKey = entry.getKey() == trophyItem
                        ? "message.piranport.harbor_desk.insufficient_trophy"
                        : "message.piranport.harbor_desk.insufficient_items";
                player.displayClientMessage(Component.translatable(msgKey), true);
                return false;
            }
        }

        // 先构建奖励验证合法，再原子扣材并落账。
        ItemStack rewardStack = ItemStack.EMPTY;
        if (offer.rewardType() != NpcTradeOffer.RewardType.BRIEFING) {
            rewardStack = buildOfferReward(offer);
            if (rewardStack.isEmpty()) {
                return false;
            }
        }

        for (var entry : aggregatedCosts.entrySet()) {
            Item item = entry.getKey();
            int needed = entry.getValue();
            if (!consumeMatching(player.getInventory(), stack -> stack.is(item), needed)) {
                return false;
            }
        }
        ledger.recordPurchase(offer.id(), offer.limitType(), offer.exclusiveGroup());

        if (offer.rewardType() == NpcTradeOffer.RewardType.BRIEFING) {
            ledger.unlockBriefing(offer.rewardTarget());
            player.displayClientMessage(Component.translatable("message.piranport.briefing.unlocked",
                    NpcCatalog.briefing(offer.rewardTarget())
                            .map(b -> Component.translatable(b.titleKey()))
                            .orElse(Component.literal(offer.rewardTarget().toString()))), true);
        } else if (rewardStack.getMaxStackSize() == 1 && offer.rewardCount() > 1) {
            for (int i = 0; i < offer.rewardCount(); i++) {
                StarterShipPackItem.giveOrDrop(player, buildOfferReward(offer));
            }
        } else {
            StarterShipPackItem.giveOrDrop(player, rewardStack);
        }
        return true;
    }

    private static boolean executeUpgradeEngineeringNode(ServerPlayer player, PlayerNpcLedgerData ledger,
                                                         ResourceLocation nodeId) {
        if (nodeId == null) return false;
        EngineeringNodeDefinition node = NpcCatalog.engineeringNode(nodeId).orElse(null);
        if (node == null) return false;
        if (!EngineeringTechMath.canUpgrade(node, ledger.engineeringLevels(), NpcCatalog.allEngineeringNodes())) {
            player.displayClientMessage(Component.translatable("message.piranport.engineering_bureau.locked_or_maxed"), true);
            return false;
        }
        int currentLv = ledger.engineeringLevel(node.id());
        int cost = EngineeringTechMath.upgradeCost(node, currentLv);
        if (cost <= 0) return false;

        Item bpItem = ModItems.OUTFITTING_BLUEPRINT.get();
        if (countMatching(player.getInventory(), stack -> stack.is(bpItem)) < cost) {
            player.displayClientMessage(Component.translatable("message.piranport.engineering_bureau.insufficient_blueprints", cost), true);
            return false;
        }
        if (!consumeMatching(player.getInventory(), stack -> stack.is(bpItem), cost)) {
            return false;
        }
        int nextLv = currentLv + 1;
        ledger.setEngineeringLevel(node.id(), nextLv);
        // 严守零回血原则：仅即时重算属性上限与修饰符，绝不主动回血或重启整备恢复。
        EngineeringAttributeApplier.reapply(player);

        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 0.55F, 1.25F);
        player.displayClientMessage(Component.translatable("message.piranport.engineering_bureau.upgraded",
                Component.translatable(node.titleKey()), nextLv, node.maxLevel()), true);
        ModLog.debug(ModLog.Event.ENGINEERING_TECH, "player", player.getUUID(),
                "node", node.id(), "level", nextLv, "cost", cost);
        return true;
    }

    private static ItemStack buildOfferReward(NpcTradeOffer offer) {
        return switch (offer.rewardType()) {
            case ITEM -> {
                if (EquipmentDefinitions.find(offer.rewardTarget()).isPresent()) {
                    yield EquipmentRules.create(offer.rewardTarget());
                }
                Item item = BuiltInRegistries.ITEM.getOptional(offer.rewardTarget()).orElse(Items.AIR);
                yield item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, offer.rewardCount());
            }
            case EQUIPMENT -> EquipmentDefinitions.find(offer.rewardTarget()).isPresent()
                    ? EquipmentRules.create(offer.rewardTarget()) : ItemStack.EMPTY;
            case RIGGING_CORE -> ShipDefinitions.byId(offer.rewardTarget()) != null
                    ? RiggingCoreRules.create(offer.rewardTarget()) : ItemStack.EMPTY;
            case SHIP_BLUEPRINT, EQUIPMENT_BLUEPRINT -> {
                List<BlueprintType> types = new ArrayList<>();
                for (ResourceLocation permit : offer.blueprintPermits()) {
                    BlueprintType bt = BlueprintType.byId(permit);
                    if (bt != null) types.add(bt);
                }
                if (types.isEmpty()) yield ItemStack.EMPTY;
                BlueprintFamily fam = offer.rewardType() == NpcTradeOffer.RewardType.SHIP_BLUEPRINT
                        ? BlueprintFamily.SHIP : BlueprintFamily.EQUIPMENT;
                ItemStack bp = BlueprintRules.create(fam, types);
                bp.setCount(offer.rewardCount());
                yield bp;
            }
            case BRIEFING -> ItemStack.EMPTY;
        };
    }

    private static boolean executeClaimCommission(
            ServerPlayer player, PlayerNpcLedgerData ledger, ResourceLocation commissionId) {
        PlayerNpcLedgerData.CommissionSlotState slot = ledger.findCommission(commissionId);
        if (slot == null || slot.claimed()) {
            return false;
        }
        NpcCommissionDefinition def = NpcCatalog.commission(commissionId).orElse(null);
        if (def == null) {
            return false;
        }

        switch (def.objectiveType()) {
            case DELIVER_ITEM -> {
                Item target = BuiltInRegistries.ITEM.getOptional(def.target()).orElse(Items.AIR);
                if (target == Items.AIR) return false;
                if (countMatching(player.getInventory(), s -> s.is(target)) < def.requiredCount()) {
                    player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_items"), true);
                    return false;
                }
                if (!consumeMatching(player.getInventory(), s -> s.is(target), def.requiredCount())) {
                    return false;
                }
                if (def.returnEmptyContainer()) {
                    Item remainder = target.getCraftingRemainingItem();
                    if (remainder != null && remainder != Items.AIR) {
                        StarterShipPackItem.giveOrDrop(player, new ItemStack(remainder, def.requiredCount()));
                    }
                }
            }
            case DELIVER_ITEM_TAG -> {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, def.target());
                if (countMatching(player.getInventory(), s -> s.is(tag)) < def.requiredCount()) {
                    player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_items"), true);
                    return false;
                }
                if (!consumeMatching(player.getInventory(), s -> s.is(tag), def.requiredCount())) {
                    return false;
                }
            }
            case DELIVER_BLUEPRINT -> {
                if (countMatching(player.getInventory(), BlueprintRules::isValid) < def.requiredCount()) {
                    player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_items"), true);
                    return false;
                }
                if (!consumeMatching(player.getInventory(), BlueprintRules::isValid, def.requiredCount())) {
                    return false;
                }
            }
            case KILL_ENTITY_TAG, KILL_ENTITY_TYPE, KILL_HOSTILE_AIRCRAFT, CRAFT_SHIPYARD_OR_FACTORY -> {
                if (slot.progress() < def.requiredCount()) {
                    return false;
                }
            }
        }

        if (!ledger.markCommissionClaimed(commissionId, def.requiredCount())) {
            return false;
        }
        StarterShipPackItem.giveOrDrop(player, new ItemStack(ModItems.NAVAL_TROPHY.get(), def.rewardTrophy()));
        player.displayClientMessage(
                Component.translatable("message.piranport.commission.claimed", def.rewardTrophy()), true);
        return true;
    }

    public static int countMatching(Inventory inv, java.util.function.Predicate<ItemStack> predicate) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && predicate.test(s)) {
                total += s.getCount();
            }
        }
        return total;
    }

    private static boolean consumeMatching(Inventory inv, java.util.function.Predicate<ItemStack> predicate, int needed) {
        if (countMatching(inv, predicate) < needed) return false;
        int remaining = needed;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && predicate.test(s)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
        inv.setChanged();
        return remaining == 0;
    }
}
