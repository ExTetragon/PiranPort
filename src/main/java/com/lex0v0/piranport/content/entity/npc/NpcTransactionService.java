package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.blockentity.HarborLiaisonBlockEntity;
import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

// 服务端港务原子事务引擎：统一校验 8 格距离、锚点、实例 UUID、目录修订号、限购/互斥与材料扣缴，缺一即拒不吞币。
public final class NpcTransactionService {
    private NpcTransactionService() {}

    public static boolean handleAction(ServerPlayer player, PortNpcActionPayload payload) {
        if (player == null || payload == null || player.isSpectator()) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel sl)) {
            return false;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(payload.anchorPos())) > 64.0D) {
            return false;
        }
        if (!sl.isLoaded(payload.anchorPos())
                || !(sl.getBlockEntity(payload.anchorPos()) instanceof HarborLiaisonBlockEntity be)) {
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

        // 交易与委托领奖强制校验目录修订号与当前在场驻员 UUID（防 /reload 改价与双人并发旧窗误成交）。
        if (payload.expectedCatalogRevision() != NpcCatalog.revision()) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.stale_catalog"), true);
            NpcNetworking.syncLedgerTo(player, be);
            return false;
        }
        PortEllaEntity managed = be.getManagedNpc();
        UUID currentUuid = managed != null ? managed.getUUID() : null;
        if (currentUuid == null || !currentUuid.equals(payload.expectedInstanceUuid())) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.npc_unavailable"), true);
            NpcNetworking.syncLedgerTo(player, be);
            return false;
        }

        boolean success = switch (payload.action()) {
            case BUY_OFFER -> executeBuyOffer(player, ledger, payload.entryId());
            case CLAIM_COMMISSION -> executeClaimCommission(player, ledger, payload.entryId());
            default -> false;
        };
        NpcNetworking.syncLedgerTo(player, be);
        return success;
    }

    private static boolean executeBuyOffer(ServerPlayer player, PlayerNpcLedgerData ledger, ResourceLocation offerId) {
        NpcTradeOffer offer = NpcCatalog.trade(offerId).orElse(null);
        if (offer == null) {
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

        Item trophyItem = ModItems.NAVAL_TROPHY.get();
        if (countMatching(player.getInventory(), stack -> stack.is(trophyItem)) < offer.costTrophy()) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_trophy"), true);
            return false;
        }

        // 先构建奖励验证合法，再原子扣币并落账。
        ItemStack rewardStack = ItemStack.EMPTY;
        if (offer.rewardType() != NpcTradeOffer.RewardType.BRIEFING) {
            rewardStack = buildOfferReward(offer);
            if (rewardStack.isEmpty()) {
                return false;
            }
        }

        if (!consumeMatching(player.getInventory(), stack -> stack.is(trophyItem), offer.costTrophy())) {
            return false;
        }
        ledger.recordPurchase(offer.id(), offer.limitType(), offer.exclusiveGroup());

        if (offer.rewardType() == NpcTradeOffer.RewardType.BRIEFING) {
            ledger.unlockBriefing(offer.rewardTarget());
            player.displayClientMessage(Component.translatable("message.piranport.briefing.unlocked",
                    NpcCatalog.briefing(offer.rewardTarget())
                            .map(b -> Component.translatable(b.titleKey()))
                            .orElse(Component.literal(offer.rewardTarget().toString()))), true);
        } else {
            StarterShipPackItem.giveOrDrop(player, rewardStack);
        }
        return true;
    }

    private static ItemStack buildOfferReward(NpcTradeOffer offer) {
        return switch (offer.rewardType()) {
            case ITEM -> {
                Item item = BuiltInRegistries.ITEM.getOptional(offer.rewardTarget()).orElse(Items.AIR);
                yield item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, offer.rewardCount());
            }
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
