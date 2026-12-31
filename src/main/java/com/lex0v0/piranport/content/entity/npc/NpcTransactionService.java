package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
import com.lex0v0.piranport.content.blockentity.HarborCanteenBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborFacilityOpener;
import com.lex0v0.piranport.content.harbor.HarborLogisticsEngine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingTacticsData;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenIngredientDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.domain.npc.NpcLedgerMath;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.rigging.ExperienceMath;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.OpenHarborDeregisterConfirmPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import com.lex0v0.piranport.util.ModLog;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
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

// 服务端港区原子事务引擎：基于 AbstractHarborFacilityMenu 统一处理本地直开、提督府一站式跳转与提督终端零强载远程操作。
public final class NpcTransactionService {
    public static final ResourceLocation EQUIPPED_CORE_SENTINEL =
            ResourceLocation.fromNamespaceAndPath("piranport", "equipped_core");

    private NpcTransactionService() {}

    public static boolean handleAction(ServerPlayer player, PortNpcActionPayload payload) {
        if (player == null || payload == null || player.isSpectator()
                || !(player.level() instanceof ServerLevel sl)
                || !(player.containerMenu instanceof AbstractHarborFacilityMenu menu)
                || menu.containerId != payload.containerId()
                || !menu.stillValid(player)) {
            return false;
        }

        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ADMIRALTY_PROFILE_ID);

        // 零区块强载：远程模式下严禁解析任何锚点方块实体；本地模式统一走 getChunkNow，绝不触发半加载区块同步阻塞。
        AbstractPortNpcAnchorBlockEntity localAnchor = null;
        if (!menu.remoteMode()) {
            var anchorChunk = sl.getChunkSource().getChunkNow(menu.anchorPos().getX() >> 4, menu.anchorPos().getZ() >> 4);
            if (anchorChunk != null
                    && anchorChunk.getBlockEntity(menu.anchorPos()) instanceof AbstractPortNpcAnchorBlockEntity loaded
                    && loaded.facilityType() == menu.facilityType()) {
                localAnchor = loaded;
            }
        }

        // 跨设施切换、餐厅槽位切换与港区注销请求不受本地驻员死亡冷却阻断。
        if (payload.action() == PortNpcActionPayload.ActionType.SWITCH_FACILITY) {
            return executeSwitchFacility(player, sl, menu, payload.entryId());
        }
        if (payload.action() == PortNpcActionPayload.ActionType.SELECT_CANTEEN_SLOT) {
            if (menu.facilityType() != HarborFacilityType.CANTEEN) return false;
            int idx = payload.amount() - 1;
            BlockPos pinned = null;
            if (menu.admiraltyPos() != null) {
                var recOpt = HarborRegistrySavedData.findRecord(sl, menu.admiraltyPos());
                if (recOpt.isPresent() && idx >= 0 && idx < recOpt.get().canteens().size()) {
                    pinned = recOpt.get().canteens().get(idx).pos();
                }
            }
            menu.setSelectedCanteen(idx, pinned);
            NpcNetworking.syncLedgerTo(player, localAnchor);
            return true;
        }
        if (payload.action() == PortNpcActionPayload.ActionType.DEREGISTER_HARBOR) {
            return executeRequestDeregisterHarbor(player, sl, menu);
        }
        if (payload.action() == PortNpcActionPayload.ActionType.TOGGLE_HARBOR_CHUNK_LOADING) {
            boolean ok = executeToggleHarborChunkLoading(player, sl, menu);
            NpcNetworking.syncLedgerTo(player, localAnchor);
            if (ok) {
                menu.broadcastChanges();
            }
            return ok;
        }

        if (payload.action() == PortNpcActionPayload.ActionType.SUMMON_NPC) {
            if (menu.remoteMode() || localAnchor == null) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty.local_only"), true);
                NpcNetworking.syncLedgerTo(player, null);
                return false;
            }
            boolean ok = localAnchor.trySummonOrRecall(sl, player);
            NpcNetworking.syncLedgerTo(player, localAnchor);
            return ok;
        }

        // 0.6.5 统一 5 设施远程只读门禁：通过提督终端打开且目标母港区块未加载时，所有业务写操作统一拦截并提示一键开启常载。
        if (menu.remoteMode()) {
            ServerLevel overworld = sl.getServer().overworld();
            if (!com.lex0v0.piranport.content.harbor.HarborChunkLoadManager.isHarborChunkLoaded(overworld, menu.admiraltyPos())) {
                    showReadOnlyReason(player, overworld, menu.admiraltyPos());
                NpcNetworking.syncLedgerTo(player, null);
                return false;
            }
        }

        // 仅在本地锚点处于驻员被击杀后的休整冷却期时拦截操作；严禁用 npcAlive==false 阻断空岗提督府或跨建筑跳转！
        if (!menu.remoteMode() && localAnchor != null && localAnchor.remainingCooldownTicks(sl) > 0L) {
            int cdSec = localAnchor.remainingCooldownSeconds(sl);
            player.displayClientMessage(Component.translatable(
                    "message.piranport.harbor_anchor.cooldown", localAnchor.npcDisplayTitle(), cdSec), true);
            NpcNetworking.syncLedgerTo(player, localAnchor);
            return false;
        }

        menu.syncCargoCoreIfChanged();
        boolean cargoFirst = menu.cargoBridge().cargoViewActive();

        int inventoryChanges = player.getInventory().getTimesChanged();
        boolean success = switch (payload.action()) {
            case BUY_OFFER -> executeBuyOffer(player, ledger, menu.facilityType(), payload.entryId(), payload.amount(), cargoFirst);
            case CLAIM_COMMISSION -> menu.facilityType() == HarborFacilityType.ADMIRALTY
                    && executeClaimCommission(player, ledger, payload.entryId(), cargoFirst);
            case UNLOCK_BRIEFING -> menu.facilityType() == HarborFacilityType.ADMIRALTY
                    && executeUnlockBriefing(player, ledger, payload.entryId(), cargoFirst);
            case UPGRADE_ENGINEERING_NODE -> menu.facilityType() == HarborFacilityType.ENGINEERING
                    && executeUpgradeEngineeringNode(player, ledger, payload.entryId(), cargoFirst);
            case SET_SECRETARY -> executeSetSecretary(player, sl, menu, localAnchor, payload.entryId());
            case CLEAR_SECRETARY -> executeClearSecretary(player, sl, menu, localAnchor);
            case SELECT_CUISINE -> executeSelectCuisine(player, sl, menu, localAnchor, payload.entryId());
            case CANTEEN_DEPOSIT_INGREDIENT -> menu.facilityType() == HarborFacilityType.CANTEEN
                    && executeCanteenDeposit(player, sl, menu, localAnchor, payload.entryId(), payload.amount(), cargoFirst);
            case CANTEEN_ORDER_DISH -> menu.facilityType() == HarborFacilityType.CANTEEN
                    && executeCanteenOrder(player, sl, menu, localAnchor, payload.entryId(), payload.amount());
            case UPGRADE_HARBOR -> menu.facilityType() == HarborFacilityType.ADMIRALTY
                    && executeUpgradeHarbor(player, sl, menu, localAnchor, cargoFirst);
            case ADJUST_HARBOR_RADIUS -> menu.facilityType() == HarborFacilityType.ADMIRALTY
                    && executeAdjustHarborRadius(player, sl, menu, localAnchor, payload.amount());
            case ACADEMY_START_TRAINING -> menu.facilityType() == HarborFacilityType.ACADEMY
                    && executeAcademyStartTraining(player, payload.entryId(), cargoFirst);
            case ACADEMY_XP_BOOST -> menu.facilityType() == HarborFacilityType.ACADEMY
                    && executeAcademyXpBoost(player, payload.entryId(), payload.amount());
            case ACADEMY_TOGGLE_EQUIP -> menu.facilityType() == HarborFacilityType.ACADEMY
                    && executeAcademyToggleEquip(player, payload.entryId());
            case ACADEMY_DRILL -> menu.facilityType() == HarborFacilityType.ACADEMY
                    && executeAcademyDrill(player, cargoFirst);
            case TROPHY_FULL_REFIT -> menu.facilityType() == HarborFacilityType.ADMIRALTY
                    && executeTrophyFullRefit(player, cargoFirst);
            case CANTEEN_BUY_POINTS_TROPHY -> menu.facilityType() == HarborFacilityType.CANTEEN
                    && executeCanteenBuyPointsWithTrophy(player, sl, menu, localAnchor, payload.amount(), cargoFirst);
            case ACADEMY_MERIT_BOOST -> menu.facilityType() == HarborFacilityType.ACADEMY
                    && executeAcademyMeritBoost(player, cargoFirst);
            case ACTIVATE_FLAGSHIP_BLESSING -> (menu.facilityType() == HarborFacilityType.ADMIRALTY
                    || menu.facilityType() == HarborFacilityType.SHOP)
                    && executeActivateFlagshipBlessing(player, cargoFirst);
            default -> false;
        };
        // 无物品槽的港区界面收不到背包主栏的普通单槽更新。扣款和收货合并刷新原版窗口 0。
        if (!menu.hasInventorySlots() && inventoryChanges != player.getInventory().getTimesChanged()) {
            player.inventoryMenu.sendAllDataToRemote();
        }
        NpcNetworking.syncLedgerTo(player, localAnchor);
        if (success) {
            menu.broadcastChanges();
        }
        return success;
    }

    private static boolean executeSwitchFacility(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu, ResourceLocation targetId) {
        HarborFacilityType target = HarborFacilityType.byActionId(targetId);
        if (target == null || !target.implemented()) {
            return false;
        }
        BlockPos admPos = menu.admiraltyPos();
        if (admPos == null) {
            return false;
        }
        if (!menu.remoteMode() && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(admPos)) > 64.0D) {
            return false;
        }
        var recOpt = HarborRegistrySavedData.findRecord(sl, admPos);
        if (recOpt.isEmpty() || !target.isPresentIn(recOpt.get().facilitiesMask())) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.facility_missing"), true);
            return false;
        }
        if (menu.remoteMode()) {
            return HarborFacilityOpener.openFacility(player, target, admPos, admPos, true);
        }
        // 本地模式下优先定位领域内已加载的目标锚点，若不在已加载区块则回退绑定提督府坐标（绝不强载）。
        BlockPos targetAnchor = HarborRegistrySavedData.findLoadedFacilityPos(sl, admPos, target);
        return HarborFacilityOpener.openFacility(
                player, target, targetAnchor != null ? targetAnchor : admPos, admPos, false);
    }

    private static boolean executeSetSecretary(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor, ResourceLocation shipOrSentinel) {
        if (menu.facilityType() != HarborFacilityType.ADMIRALTY) return false;
        if (menu.remoteMode() || !(localAnchor instanceof AdmiraltyBlockEntity admBe)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.local_only"), true);
            return false;
        }
        ResourceLocation resolvedShipId = null;
        if (EQUIPPED_CORE_SENTINEL.equals(shipOrSentinel)) {
            ItemStack equippedCore = player.getData(ModAttachments.PLAYER_RIGGING).coreCopy();
            if (RiggingCoreRules.status(equippedCore) == RiggingCoreRules.IdentityStatus.VALID) {
                resolvedShipId = RiggingCoreRules.definition(equippedCore).map(d -> d.id()).orElse(null);
            }
            if (resolvedShipId == null) {
                // 兼容手持有效核心直接点击任命
                ItemStack main = player.getMainHandItem();
                if (RiggingCoreRules.status(main) == RiggingCoreRules.IdentityStatus.VALID) {
                    resolvedShipId = RiggingCoreRules.definition(main).map(d -> d.id()).orElse(null);
                }
            }
        } else if (shipOrSentinel != null && ShipDefinitions.byId(shipOrSentinel) != null) {
            // 校验玩家身上（已穿戴核心或背包内）确实持有对应 shipId 的合法舰装核心
            ItemStack equippedCore = player.getData(ModAttachments.PLAYER_RIGGING).coreCopy();
            boolean owns = RiggingCoreRules.status(equippedCore) == RiggingCoreRules.IdentityStatus.VALID
                    && RiggingCoreRules.definition(equippedCore).map(d -> d.id().equals(shipOrSentinel)).orElse(false);
            if (!owns) {
                owns = InventoryUtil.countMatching(player.getInventory(), stack ->
                        RiggingCoreRules.status(stack) == RiggingCoreRules.IdentityStatus.VALID
                                && RiggingCoreRules.definition(stack).map(d -> d.id().equals(shipOrSentinel)).orElse(false)) > 0;
            }
            if (owns) {
                resolvedShipId = shipOrSentinel;
            }
        }
        if (resolvedShipId == null) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.invalid_core"), true);
            return false;
        }
        return admBe.appointSecretary(sl, resolvedShipId, player);
    }

    private static boolean executeClearSecretary(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor) {
        if (menu.facilityType() != HarborFacilityType.ADMIRALTY) return false;
        if (menu.remoteMode() || !(localAnchor instanceof AdmiraltyBlockEntity admBe)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.local_only"), true);
            return false;
        }
        return admBe.clearSecretary(sl, player);
    }

    private static void showReadOnlyReason(ServerPlayer player, ServerLevel overworld, BlockPos pos) {
        var rec = HarborRegistrySavedData.findRecord(overworld, pos).orElse(null);
        String reason = HarborHubSnapshot.readOnlyReasonKey(rec == null || rec.ownerUuid() == null,
                rec != null && rec.chunkLoadingEnabled(), Config.isAdmiraltyChunkLoadingEnabled(),
                HarborLogisticsEngine.canManageHarborStructure(rec, player));
        player.displayClientMessage(Component.translatable(reason), false);
    }

    private static boolean executeUnlockBriefing(
            ServerPlayer player, PlayerNpcLedgerData ledger, ResourceLocation briefingId, boolean cargoFirst) {
        if (briefingId == null) return false;
        NpcBriefingDefinition briefing = NpcCatalog.briefing(briefingId).orElse(null);
        if (briefing == null) return false;
        if (ledger.isBriefingUnlocked(briefing.id())) {
            return false;
        }
        int cost = briefing.unlockCostTrophy();
        Item trophyItem = ModItems.NAVAL_TROPHY.get();
        if (countAvailable(player, s -> s.is(trophyItem)) < cost) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_trophy"), true);
            return false;
        }
        if (!consumeAvailable(player, s -> s.is(trophyItem), cost, cargoFirst)) {
            return false;
        }
        ledger.unlockBriefing(briefing.id());
        player.displayClientMessage(Component.translatable("message.piranport.briefing.unlocked",
                Component.translatable(briefing.titleKey())), true);
        return true;
    }

    private static boolean executeUpgradeHarbor(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor, boolean cargoFirst) {
        if (menu.remoteMode() || !(localAnchor instanceof AdmiraltyBlockEntity admBe)
                || sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.local_only"), true);
            return false;
        }
        HarborRegistrySavedData reg = HarborRegistrySavedData.get(sl);
        var recOpt = HarborRegistrySavedData.findRecord(sl, admBe.getBlockPos());
        if (recOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        var rec = recOpt.get();
        if (!HarborLogisticsEngine.canOperateHarbor(rec, player)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
            return false;
        }
        if (rec.harborLevel() >= HarborInfrastructureMath.MAX_LEVEL) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.upgrade_maxed"), true);
            return false;
        }
        List<HarborInfrastructureMath.UpgradeCostItem> costs =
                HarborInfrastructureMath.upgradeCostsForNextLevel(rec.harborLevel());
        ConsumedBatch consumedBatch = null;
        if (!player.isCreative()) {
            Map<Item, Integer> aggregated = new LinkedHashMap<>();
            for (var c : costs) {
                Item item = BuiltInRegistries.ITEM.getOptional(c.itemId()).orElse(Items.AIR);
                if (item == Items.AIR || !tryAddCost(aggregated, item, c.count())) return false;
            }
            for (var e : aggregated.entrySet()) {
                if (countAvailable(player, s -> s.is(e.getKey())) < e.getValue()) {
                    player.displayClientMessage(Component.translatable("message.piranport.admiralty.upgrade_insufficient"), true);
                    return false;
                }
            }
            consumedBatch = consumeAllOrRollback(player, aggregated, cargoFirst);
            if (consumedBatch == null) {
                return false;
            }
        }
        var updatedOpt = reg.upgradeHarborLevel(sl, admBe.getBlockPos());
        if (updatedOpt.isEmpty()) {
            rollbackBatch(player, consumedBatch);
            return false;
        }
        var updated = updatedOpt.get();
        admBe.applyStateFromRecord(updated);
        sl.playSound(null, admBe.getBlockPos(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.7F, 1.15F);
        player.displayClientMessage(Component.translatable(
                "message.piranport.admiralty.upgraded",
                updated.harborLevel(),
                Component.translatable("gui.piranport.admiralty.tier." + updated.harborLevel()),
                updated.maxRadius(),
                updated.maxBoundContainers(),
                updated.maxActiveExpeditions()), true);
        return true;
    }

    private static boolean executeAdjustHarborRadius(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor, int requestedRadius) {
        if (menu.remoteMode() || !(localAnchor instanceof AdmiraltyBlockEntity admBe)
                || sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.local_only"), true);
            return false;
        }
        var recOpt = HarborRegistrySavedData.findRecord(sl, admBe.getBlockPos());
        if (recOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        if (!HarborLogisticsEngine.canManageHarborStructure(recOpt.get(), player)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
            return false;
        }
        var updatedOpt = HarborRegistrySavedData.get(sl).setActiveRadius(sl, admBe.getBlockPos(), requestedRadius);
        if (updatedOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        var updated = updatedOpt.get();
        admBe.applyStateFromRecord(updated);
        player.displayClientMessage(Component.translatable(
                "message.piranport.admiralty.radius_changed", updated.activeRadius()), true);
        return true;
    }

    private static boolean executeRequestDeregisterHarbor(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu) {
        if (menu.facilityType() != HarborFacilityType.ADMIRALTY) return false;
        if (!menu.remoteMode() && sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return false;
        }
        BlockPos admPos = menu.admiraltyPos() != null ? menu.admiraltyPos() : menu.anchorPos();
        var recOpt = HarborRegistrySavedData.findRecord(sl, admPos);
        if (recOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        var rec = recOpt.get();
        if (!HarborLogisticsEngine.canDeregisterHarbor(rec, player)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.deregister_forbidden"), true);
            return false;
        }
        int owned = HarborRegistrySavedData.get(sl).ownedCount(player.getUUID());
        int max = Config.MAX_ADMIRALTIES_PER_PLAYER.get();
        int bound = HarborLogisticsSavedData.get(sl).nodes(rec.harborId()).size();
        NpcNetworking.sendDeregisterPrompt(player, new OpenHarborDeregisterConfirmPayload(
                rec.harborId(), rec.customName(), owned, max, bound, true));
        return true;
    }

    public static boolean handleDeregisterHarbor(ServerPlayer player, @Nullable UUID harborId) {
        if (player == null || harborId == null || player.isSpectator()
                || !(player.level() instanceof ServerLevel sl)) {
            return false;
        }
        ServerLevel overworld = sl.getServer().overworld();
        HarborRegistrySavedData reg = HarborRegistrySavedData.get(overworld);
        var recOpt = HarborRegistrySavedData.findByHarborId(overworld, harborId);
        if (recOpt.isEmpty()) {
            return false;
        }
        var rec = recOpt.get();
        if (!HarborLogisticsEngine.canDeregisterHarbor(rec, player)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.deregister_forbidden"), true);
            return false;
        }
        HarborRegistrySavedData.HarborRecord removed = reg.deregisterHarbor(overworld, harborId);
        if (removed == null) return false;
        String displayName = removed.customName().isEmpty()
                ? Component.translatable("gui.piranport.admiralty.default_name").getString()
                : removed.customName();
        player.displayClientMessage(Component.translatable("message.piranport.admiralty.deregistered", displayName), true);
        if (player.containerMenu instanceof AbstractHarborFacilityMenu hm
                && removed.admiraltyPos().equals(hm.admiraltyPos() != null ? hm.admiraltyPos() : hm.anchorPos())) {
            player.closeContainer();
        }
        return true;
    }

    public static boolean handleRenameHarbor(ServerPlayer player, int containerId, String rawName) {
        if (player == null || player.isSpectator()
                || !(player.level() instanceof ServerLevel sl)
                || !(player.containerMenu instanceof AbstractHarborFacilityMenu menu)
                || menu.containerId != containerId
                || menu.facilityType() != HarborFacilityType.ADMIRALTY
                || !menu.stillValid(player)) {
            return false;
        }
        if (!menu.remoteMode() && sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return false;
        }
        BlockPos admPos = menu.admiraltyPos() != null ? menu.admiraltyPos() : menu.anchorPos();
        ServerLevel overworld = sl.getServer().overworld();
        if (menu.remoteMode()
                && !com.lex0v0.piranport.content.harbor.HarborChunkLoadManager.isHarborChunkLoaded(overworld, admPos)) {
            showReadOnlyReason(player, overworld, admPos);
            NpcNetworking.syncLedgerTo(player, null);
            return false;
        }
        var recOpt = HarborRegistrySavedData.findRecord(overworld, admPos);
        if (recOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        if (!HarborLogisticsEngine.canManageHarborStructure(recOpt.get(), player)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
            return false;
        }
        var updatedOpt = HarborRegistrySavedData.get(overworld).renameHarbor(admPos, rawName);
        if (updatedOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        var updated = updatedOpt.get();
        var chunk = overworld.getChunkSource().getChunkNow(admPos.getX() >> 4, admPos.getZ() >> 4);
        AdmiraltyBlockEntity loadedAdm = null;
        if (chunk != null && chunk.getBlockEntity(admPos) instanceof AdmiraltyBlockEntity admBe) {
            admBe.applyStateFromRecord(updated);
            loadedAdm = admBe;
        }
        if (updated.customName().isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.renamed_default"), true);
        } else {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.renamed", updated.customName()), true);
        }
        NpcNetworking.syncLedgerTo(player, menu.remoteMode() ? null : loadedAdm);
        return true;
    }

    private static @Nullable HarborCanteenBlockEntity resolveTargetCanteen(
            ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor) {
        if (!menu.remoteMode() && localAnchor instanceof HarborCanteenBlockEntity cBe) {
            return cBe;
        }
        BlockPos admPos = menu.admiraltyPos();
        if (admPos == null) return null;
        var recOpt = HarborRegistrySavedData.findRecord(sl, admPos);
        if (recOpt.isEmpty() || recOpt.get().canteens().isEmpty()) return null;
        var rec = recOpt.get();
        var slots = rec.canteens();
        BlockPos pinned = menu.selectedCanteenPos();
        BlockPos cPos = null;
        if (pinned != null) {
            for (var s : slots) {
                if (s.pos().equals(pinned)) {
                    cPos = pinned;
                    break;
                }
            }
            if (cPos == null) return null; // 原选中餐厅已被拆除或移出绑定，绝不静默漂移到其他餐厅。
        } else {
            int idx = Math.clamp(menu.selectedCanteenIndex(), 0, slots.size() - 1);
            cPos = slots.get(idx).pos();
            menu.setSelectedCanteen(idx, cPos);
        }
        if (!HarborInfrastructureMath.isWithinBounds(
                rec.admiraltyPos().getX(), rec.admiraltyPos().getY(), rec.admiraltyPos().getZ(),
                cPos.getX(), cPos.getY(), cPos.getZ(), rec.activeRadius())) {
            return null;
        }
        ServerLevel overworld = sl.getServer().overworld();
        var chunk = overworld.getChunkSource().getChunkNow(cPos.getX() >> 4, cPos.getZ() >> 4);
        if (chunk != null && chunk.getBlockEntity(cPos) instanceof HarborCanteenBlockEntity cBe) {
            return cBe;
        }
        return null;
    }

    private static boolean executeSelectCuisine(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor, ResourceLocation cuisineEntry) {
        if (menu.facilityType() != HarborFacilityType.CANTEEN || cuisineEntry == null) return false;
        String cuisineId = cuisineEntry.getPath();
        if (NpcCatalog.canteenCuisine(cuisineId).isEmpty()) return false;
        if (menu.remoteMode()) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.remote_switch_forbidden"), true);
            return false;
        }
        if (localAnchor instanceof HarborCanteenBlockEntity canteenBe) {
            boolean ok = canteenBe.setActiveCuisine(sl, cuisineId);
            if (ok) {
                sl.playSound(null, canteenBe.getBlockPos(), SoundEvents.UI_BUTTON_CLICK.value(),
                        SoundSource.BLOCKS, 0.45F, 1.15F);
            }
            return ok;
        }
        return false;
    }

    private static boolean executeCanteenDeposit(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor,
            ResourceLocation ingredientItemId, int requestedAmount, boolean cargoFirst) {
        if (ingredientItemId == null || CanteenMath.isForbiddenMilitaryOrCurrencyItem(ingredientItemId)) {
            return false;
        }
        HarborCanteenBlockEntity canteenBe = resolveTargetCanteen(sl, menu, localAnchor);
        if (canteenBe == null) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.remote_unloaded"), true);
            return false;
        }
        CanteenIngredientDefinition def = NpcCatalog.canteenIngredient(ingredientItemId).orElse(null);
        if (def == null || def.supplyPoints() <= 0) return false;
        Item item = BuiltInRegistries.ITEM.getOptional(def.itemId()).orElse(Items.AIR);
        if (item == Items.AIR) return false;

        int maxBatch = CanteenMath.clampDepositBatch(requestedAmount);
        long available = countAvailable(player, s -> s.is(item));
        int actual = (int) Math.min(maxBatch, available);
        if (actual <= 0) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.no_ingredient"), true);
            return false;
        }
        if (!consumeAvailable(player, s -> s.is(item), actual, cargoFirst)) {
            return false;
        }
        // 退回容器（如牛奶桶 -> 空桶、蜂蜜瓶 -> 玻璃瓶），走 giveOrDrop 防满包吞件。
        Item remainder = item.getCraftingRemainingItem();
        if (remainder != null && remainder != Items.AIR) {
            InventoryUtil.giveOrDropCount(player, new ItemStack(remainder), actual);
        }
        int gained = (int) Math.min(Integer.MAX_VALUE, (long) actual * def.supplyPoints());
        ServerLevel canteenLevel = canteenBe.getLevel() instanceof ServerLevel cl ? cl : sl.getServer().overworld();
        canteenBe.addSupplyPoints(canteenLevel, gained);
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS, 0.40F, 1.35F);
        player.displayClientMessage(Component.translatable(
                "message.piranport.canteen.deposited", actual, item.getDescription(), gained), true);
        return true;
    }

    private static boolean executeCanteenOrder(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor,
            ResourceLocation dishId, int requestedBatches) {
        if (dishId == null) return false;
        HarborCanteenBlockEntity canteenBe = resolveTargetCanteen(sl, menu, localAnchor);
        if (canteenBe == null) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.remote_unloaded"), true);
            return false;
        }
        CanteenCuisineDefinition cuisine = NpcCatalog.findCuisineForDish(dishId).orElse(null);
        CanteenCuisineDefinition.Dish dish = NpcCatalog.findCanteenDish(dishId).orElse(null);
        if (cuisine == null || dish == null) return false;
        if (CanteenMath.isForbiddenMilitaryOrCurrencyItem(dish.itemId())) return false;

        // 原子校验目标餐厅当前值班菜系与所点菜品一致（含本地多人并发切厨与远程直写）。
        if (!canteenBe.activeCuisineId().equals(cuisine.id())) {
            var current = NpcCatalog.canteenCuisine(canteenBe.activeCuisineId()).orElse(null);
            player.displayClientMessage(current == null
                    ? Component.translatable("message.piranport.canteen.cuisine_changed")
                    : Component.translatable("message.piranport.canteen.wrong_cuisine",
                            Component.translatable(current.chefNameKey()), Component.translatable(current.titleKey())), true);
            return false;
        }

        Item item = BuiltInRegistries.ITEM.getOptional(dish.itemId()).orElse(Items.AIR);
        if (item == Items.AIR) return false;
        if (!item.getDefaultInstance().has(net.minecraft.core.component.DataComponents.FOOD)) {
            return false;
        }

        int batches = CanteenMath.clampOrderBatch(requestedBatches);
        int cuisineXp = canteenBe.cuisineXp(cuisine.id());
        if (dish.tier() > CanteenMath.cuisineLevel(cuisineXp)) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.tier_locked", dish.tier()), true);
            return false;
        }
        long totalCostLong = (long) dish.costPoints() * batches;
        if (totalCostLong <= 0L || totalCostLong > Integer.MAX_VALUE) return false;
        int totalCost = (int) totalCostLong;
        if (canteenBe.supplyPoints() < totalCost) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.insufficient_points",
                    totalCost - canteenBe.supplyPoints()), true);
            return false;
        }
        long totalOutputLong = (long) dish.count() * batches;
        if (totalOutputLong <= 0L || totalOutputLong > Integer.MAX_VALUE) return false;
        int totalOutput = (int) totalOutputLong;
        ServerLevel canteenLevel = canteenBe.getLevel() instanceof ServerLevel cl ? cl : sl.getServer().overworld();
        if (!canteenBe.consumeSupplyPoints(canteenLevel, totalCost)) {
            return false;
        }
        canteenBe.addCuisineXp(canteenLevel, cuisine.id(), totalCost);
        boolean dropped = deliverPurchase(player, new ItemStack(item), totalOutput, null);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP,
                SoundSource.PLAYERS, 0.45F, 1.15F);
        if (!dropped) {
            player.displayClientMessage(Component.translatable(
                    "message.piranport.canteen.ordered", totalOutput, item.getDescription(), totalCost), true);
        }
        return true;
    }

    public static @Nullable Item resolveCurrencyItem(NpcTradeOffer.CurrencyType currencyType) {
        if (currencyType == null) return null;
        return switch (currencyType) {
            case TROPHY -> ModItems.NAVAL_TROPHY.get();
            case REQUISITION_TICKET -> ModItems.REQUISITION_TICKET.get();
            case MERIT -> ModItems.MERIT_MEDAL.get();
        };
    }

    // 客户端按单价估算，服务端提交时重新汇总本批费用。空表表示商品无法交易。
    public static Map<Item, Integer> offerCosts(NpcTradeOffer offer, int batch) {
        Map<Item, Integer> costs = new LinkedHashMap<>();
        if (offer.costTrophy() > 0) {
            Item currency = resolveCurrencyItem(offer.currencyType());
            if (currency == null || !tryAddScaledCost(costs, currency, offer.costTrophy(), batch)) return Map.of();
        }
        for (var extra : offer.extraItemCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(extra.itemId()).orElse(Items.AIR);
            if (item == Items.AIR || !tryAddScaledCost(costs, item, extra.count(), batch)) return Map.of();
        }
        return costs;
    }

    private static boolean executeBuyOffer(
            ServerPlayer player, PlayerNpcLedgerData ledger, HarborFacilityType facilityType,
            ResourceLocation offerId, int requestedAmount, boolean cargoFirst) {
        if (facilityType != HarborFacilityType.SHOP) return false;
        ResourceLocation expectedProfile = NpcCatalog.ELLA_PROFILE_ID;
        NpcTradeOffer offer = NpcCatalog.trade(offerId).orElse(null);
        if (offer == null || !offer.npcProfile().equals(expectedProfile)) {
            return false;
        }
        if ("abyssal_relay_unlock".equals(offer.category()) && !ledger.abyssalCampaignRelayClaimed()) {
            player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.relay_locked"), true);
            return false;
        }
        int batch = NpcLedgerMath.clampPurchaseBatch(requestedAmount);
        int remaining = NpcLedgerMath.remainingOfferPurchases(
                offer,
                ledger.lifetimeCounts(),
                ledger.claimedExclusiveGroups(),
                ledger.dailyTradeCounts(),
                ledger.weeklyTradeCounts(),
                ledger.totalCommissionsCompleted());
        if (remaining < batch) {
            player.displayClientMessage(remaining > 0
                    ? Component.translatable("message.piranport.harbor_desk.limit_remaining", remaining)
                    : Component.translatable("message.piranport.harbor_desk.limit_reached"), true);
            return false;
        }

        Map<Item, Integer> aggregatedCosts = offerCosts(offer, batch);
        if (aggregatedCosts.isEmpty()) return false;
        for (var entry : aggregatedCosts.entrySet()) {
            if (!hasRequiredItem(player, entry.getKey(), entry.getValue())) return false;
        }

        if (offer.rewardCount() <= 0) return false;
        long totalRewardsLong = (long) offer.rewardCount() * batch;
        if (totalRewardsLong <= 0L || totalRewardsLong > Integer.MAX_VALUE) return false;
        int totalRewards = (int) totalRewardsLong;
        ItemStack rewardStack = buildOfferReward(offer);
        if (rewardStack.isEmpty()) {
            return false;
        }
        if (consumeAllOrRollback(player, aggregatedCosts, cargoFirst) == null) {
            return false;
        }
        ledger.recordPurchase(offer.id(), offer.limitType(), offer.exclusiveGroup(), batch);

        deliverPurchase(player, rewardStack, totalRewards, offer);
        return true;
    }

    // 仅用于点单和兑换。按实物余量依次交付，整笔只报一次掉落。
    private static boolean deliverPurchase(ServerPlayer player, ItemStack template, int total, @Nullable NpcTradeOffer offer) {
        int dropped = 0;
        boolean cargoChanged = false;
        int max = template.getMaxStackSize();
        for (int remaining = total; remaining > 0; ) {
            int count = Math.min(remaining, max);
            // 不可堆叠的核心和装备逐件生成，保留各自的身份和组件。
            ItemStack stack = max == 1 && offer != null && remaining < total
                    ? buildOfferReward(offer) : template.copy();
            stack.setCount(count);
            remaining -= count;
            InventoryUtil.insertIntoInventory(player.getInventory(), stack);
            if (stack.isEmpty()) continue;
            ItemStack rest = PlayerRiggingRules.insertIntoRegion(player, RiggingRegion.CARGO, stack, false);
            cargoChanged |= rest.getCount() != stack.getCount();
            if (!rest.isEmpty()) {
                var entity = player.drop(rest, false, false);
                if (entity != null) dropped += entity.getItem().getCount();
            }
        }
        if (cargoChanged) PlayerRiggingRules.notifyAfterRegionChange(player, RiggingRegion.CARGO);
        if (dropped > 0) {
            player.sendSystemMessage(Component.translatable("message.piranport.harbor.purchase_dropped",
                    dropped, template.getHoverName()));
        }
        return dropped > 0;
    }

    private static boolean hasRequiredItem(ServerPlayer player, Item item, int needed) {
        long missing = needed - countAvailable(player, stack -> stack.is(item));
        if (missing <= 0) return true;
        player.displayClientMessage(Component.translatable("message.piranport.harbor.purchase_shortage",
                missing, item.getDescription()), true);
        return false;
    }

    private static boolean executeUpgradeEngineeringNode(
            ServerPlayer player, PlayerNpcLedgerData ledger, ResourceLocation nodeId, boolean cargoFirst) {
        if (nodeId == null) return false;
        EngineeringNodeDefinition node = NpcCatalog.engineeringNode(nodeId).orElse(null);
        if (node == null) return false;
        var nodes = NpcCatalog.allEngineeringNodes();
        if (!EngineeringTechMath.canUpgrade(node, ledger.engineeringLevels(), nodes)) {
            player.displayClientMessage(Component.translatable("message.piranport.engineering_bureau.locked_or_maxed"), true);
            return false;
        }
        int currentLv = ledger.engineeringLevel(node.id());
        int cost = EngineeringTechMath.upgradeCost(node, currentLv);
        if (cost <= 0) return false;

        Item bpItem = ModItems.OUTFITTING_BLUEPRINT.get();
        long missing = cost - countAvailable(player, stack -> stack.is(bpItem));
        if (missing > 0) {
            player.displayClientMessage(Component.translatable("message.piranport.engineering_bureau.insufficient_blueprints", missing), true);
            return false;
        }
        if (!consumeAvailable(player, stack -> stack.is(bpItem), cost, cargoFirst)) {
            return false;
        }
        int nextLv = currentLv + 1;
        ledger.setEngineeringLevel(node.id(), nextLv);
        ModAdvancements.grant(player, ModAdvancements.ENGINEERING_FIRST);
        if (nodes.size() == EngineeringTechMath.BUILTIN_NODES.size()
                && nodes.stream().allMatch(n -> ledger.engineeringLevel(n.id()) >= n.maxLevel())) {
            ModAdvancements.grant(player, ModAdvancements.ENGINEERING_ALL_MAX);
        }
        EngineeringAttributeApplier.reapply(player);

        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 0.55F, 1.25F);
        player.displayClientMessage(Component.translatable("message.piranport.engineering_bureau.upgraded",
                Component.translatable(node.titleKey()), nextLv, node.maxLevel()), true);
        ModLog.debug(ModLog.Event.ENGINEERING_TECH, "player", player.getUUID(),
                "node", node.id(), "level", nextLv, "cost", cost);
        return true;
    }

    // 同一兑换模板供结算与客户端配方预览使用。每次返回独立物品栈。
    public static ItemStack buildOfferReward(NpcTradeOffer offer) {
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
            case SALVAGE_CRATE -> {
                var kind = com.lex0v0.piranport.domain.expedition.SalvageCrateKind.byId(offer.rewardTarget().getPath());
                yield com.lex0v0.piranport.content.item.harbor.SalvageCrateItem.create(
                        kind != null ? kind : com.lex0v0.piranport.domain.expedition.SalvageCrateKind.OCEAN,
                        offer.rewardCount());
            }
        };
    }

    private static boolean executeClaimCommission(
            ServerPlayer player, PlayerNpcLedgerData ledger, ResourceLocation commissionId, boolean cargoFirst) {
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
                if (countAvailable(player, s -> s.is(target)) < def.requiredCount()) {
                    player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_items"), true);
                    return false;
                }
                if (!consumeAvailable(player, s -> s.is(target), def.requiredCount(), cargoFirst)) {
                    return false;
                }
                if (def.returnEmptyContainer()) {
                    Item remainder = target.getCraftingRemainingItem();
                    if (remainder != null && remainder != Items.AIR) {
                        InventoryUtil.giveOrDropCount(player, new ItemStack(remainder), def.requiredCount());
                    }
                }
            }
            case DELIVER_ITEM_TAG -> {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, def.target());
                if (countAvailable(player, s -> s.is(tag)) < def.requiredCount()) {
                    player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_items"), true);
                    return false;
                }
                if (!consumeAvailable(player, s -> s.is(tag), def.requiredCount(), cargoFirst)) {
                    return false;
                }
            }
            case DELIVER_BLUEPRINT -> {
                // 0.3.7 防误吞：必须由玩家主手持有效蓝图确认交付，绝不自动扫描背包首格吞掉稀有合并蓝图。
                ItemStack mainHand = player.getMainHandItem();
                if (!BlueprintRules.isValid(mainHand) || mainHand.getCount() < def.requiredCount()) {
                    player.displayClientMessage(Component.translatable("message.piranport.commission.hold_blueprint_mainhand"), true);
                    return false;
                }
                mainHand.shrink(def.requiredCount());
                player.getInventory().setChanged();
            }
            case KILL_ENTITY_TAG, KILL_ENTITY_TYPE, KILL_ABYSSAL_TIER, KILL_ABYSSAL_SPEC,
                    KILL_HOSTILE_AIRCRAFT, CRAFT_SHIPYARD_OR_FACTORY -> {
                if (slot.progress() < def.requiredCount()) {
                    return false;
                }
            }
        }

        if (!ledger.markCommissionClaimed(commissionId, def.requiredCount())) {
            return false;
        }
        if (def.rewardTrophy() > 0) {
            InventoryUtil.giveOrDropCount(player, new ItemStack(ModItems.NAVAL_TROPHY.get()), def.rewardTrophy());
        }
        if (def.rewardTicket() > 0) {
            InventoryUtil.giveOrDropCount(player, new ItemStack(ModItems.REQUISITION_TICKET.get()), def.rewardTicket());
        }
        if (def.rewardTrophy() > 0 && def.rewardTicket() > 0) {
            player.displayClientMessage(
                    Component.translatable("message.piranport.commission.claimed_both",
                            def.rewardTicket(), def.rewardTrophy()), true);
        } else if (def.rewardTicket() > 0) {
            player.displayClientMessage(
                    Component.translatable("message.piranport.commission.claimed_ticket", def.rewardTicket()), true);
        } else {
            player.displayClientMessage(
                    Component.translatable("message.piranport.commission.claimed", def.rewardTrophy()), true);
        }
        return true;
    }

    // ---- 0.3.8 港区学院 · 胜利号单核战术研修、固定 XP 加速与实弹演习原子事务 ----

    private static boolean executeAcademyStartTraining(ServerPlayer player, ResourceLocation tacticId, boolean cargoFirst) {
        if (tacticId == null) return false;
        CoreTacticDefinition def = NpcCatalog.coreTactic(tacticId).orElse(null);
        if (def == null) return false;

        ItemStack core = CoreTacticRuntime.peekValidEquippedCore(player);
        if (core == null) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.no_equipped_core"), true);
            return false;
        }
        RiggingTacticsData tactics = RiggingCoreRules.tactics(core);
        if (tactics.hasLearned(def.id())) {
            return false;
        }
        if (tactics.activeTraining().map(tr -> tr.tacticId().equals(def.id())).orElse(false)) {
            return false;
        }

        ConsumedBatch consumedBatch = null;
        if (!player.isCreative()) {
            Map<Item, Integer> aggregated = new LinkedHashMap<>();
            for (var cost : def.enrollCosts()) {
                Item item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(Items.AIR);
                if (item == Items.AIR || !tryAddCost(aggregated, item, cost.count())) return false;
            }
            for (var entry : aggregated.entrySet()) {
                if (countAvailable(player, s -> s.is(entry.getKey())) < entry.getValue()) {
                    player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_items"), true);
                    return false;
                }
            }
            consumedBatch = consumeAllOrRollback(player, aggregated, cargoFirst);
            if (consumedBatch == null) {
                return false;
            }
        }

        boolean ok = CoreTacticRuntime.commitEquippedCoreTacticsChange(player, activeCore -> {
            RiggingTacticsData cur = RiggingCoreRules.tactics(activeCore);
            if (cur.hasLearned(def.id())) return false;
            RiggingCoreRules.setTactics(activeCore,
                    cur.withActiveTraining(new RiggingTacticsData.ActiveTraining(def.id(), 0)));
            return true;
        });
        if (!ok) {
            rollbackBatch(player, consumedBatch);
            return false;
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN,
                SoundSource.PLAYERS, 0.75F, 1.15F);
        player.displayClientMessage(Component.translatable("message.piranport.academy.training_started",
                Component.translatable(def.titleKey())), true);
        return true;
    }

    // amount == 1：固定 80 XP 辅导 +25%（+250）；amount == 2：按剩余进度线性固定 XP 一键结业（绑定显示课程防切换竞态）。
    private static boolean executeAcademyXpBoost(ServerPlayer player, ResourceLocation expectedTacticId, int mode) {
        ItemStack core = CoreTacticRuntime.peekValidEquippedCore(player);
        if (core == null) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.no_equipped_core"), true);
            return false;
        }
        RiggingTacticsData tactics = RiggingCoreRules.tactics(core);
        var activeOpt = tactics.activeTraining();
        if (activeOpt.isEmpty()) {
            return false;
        }
        var active = activeOpt.get();
        if (expectedTacticId != null && !PortNpcActionPayload.NONE_ID.equals(expectedTacticId)
                && !active.tacticId().equals(expectedTacticId)) {
            return false;
        }
        if (!NpcCatalog.isCoreTacticActiveInCatalog(active.tacticId())) {
            return false;
        }
        int xpCost;
        int gain;
        if (mode == 1) {
            xpCost = CoreTacticMath.XP_BOOST_COST;
            gain = CoreTacticMath.XP_BOOST_GAIN;
        } else if (mode == 2) {
            xpCost = CoreTacticMath.computeInstantGraduateXp(active.progress());
            gain = Math.max(1, CoreTacticMath.TRAINING_MAX - active.progress());
        } else {
            return false;
        }

        if (!player.isCreative()) {
            if (!hasRequiredXp(player, xpCost)) return false;
            deductFixedXp(player, xpCost);
        }
        var res = CoreTacticRuntime.advanceEquippedCoreFromAcademy(player, 0, gain);
        if (res.changed() && res.graduatedTacticId() == null) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS, 0.55F, 1.35F);
        }
        return res.changed();
    }

    private static boolean executeAcademyToggleEquip(ServerPlayer player, ResourceLocation tacticId) {
        if (tacticId == null) return false;
        ItemStack core = CoreTacticRuntime.peekValidEquippedCore(player);
        if (core == null) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.no_equipped_core"), true);
            return false;
        }
        RiggingTacticsData tactics = RiggingCoreRules.tactics(core);
        if (!tactics.hasLearned(tacticId)) {
            return false;
        }
        int slotLimit = CoreTacticMath.slotLimitForProficiency(RiggingCoreRules.getProficiency(core));
        if (!tactics.hasEquipped(tacticId)) {
            if (!NpcCatalog.isCoreTacticActiveInCatalog(tacticId)) {
                return false;
            }
            if (tactics.equippedTactics().size() >= slotLimit) {
                player.displayClientMessage(Component.translatable("message.piranport.academy.slots_full"), true);
                return false;
            }
        }
        boolean ok = CoreTacticRuntime.commitEquippedCoreTacticsChange(player, activeCore -> {
            RiggingTacticsData cur = RiggingCoreRules.tactics(activeCore);
            int limit = CoreTacticMath.slotLimitForProficiency(RiggingCoreRules.getProficiency(activeCore));
            RiggingTacticsData next = cur.withToggleEquip(tacticId, limit);
            if (next.equals(cur)) return false;
            RiggingCoreRules.setTactics(activeCore, next);
            return true;
        });
        if (ok) {
            if (CoreTacticMath.LAND_NAVIGATION.equals(tacticId) && !tactics.hasEquipped(tacticId)) {
                ModAdvancements.grant(player, ModAdvancements.LAND_NAVIGATION);
            }
            player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.50F, 1.25F);
        }
        return ok;
    }

    private static final Predicate<ItemStack> DRILL_AMMO = stack -> stack.getItem() instanceof AmmunitionItem;

    public static int drillCoreAmmoCount(ServerPlayer player) {
        if (!PlayerRiggingRules.canModifyRegion(player, RiggingRegion.AMMUNITION)) return 0;
        return Math.min(CoreTacticMath.DRILL_AMMO_COUNT,
                PlayerRiggingRules.countRegionMatching(player, RiggingRegion.AMMUNITION, DRILL_AMMO));
    }

    private static boolean executeAcademyDrill(ServerPlayer player, boolean cargoFirst) {
        ItemStack core = CoreTacticRuntime.peekValidEquippedCore(player);
        if (core == null) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.no_equipped_core"), true);
            return false;
        }
        int curProf = RiggingCoreRules.getProficiency(core);
        if (curProf >= CoreTacticMath.PROFICIENCY_MAX) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.proficiency_maxed"), true);
            return false;
        }

        if (!player.isCreative()) {
            if (!hasRequiredXp(player, CoreTacticMath.DRILL_XP_COST)) return false;
            int fuelAvail = RiggingCoreRules.fuel(core).getFluid().getAmount();
            if (fuelAvail < CoreTacticMath.DRILL_FUEL_MB) {
                player.displayClientMessage(Component.translatable("message.piranport.academy.insufficient_fuel",
                        CoreTacticMath.DRILL_FUEL_MB - fuelAvail), true);
                return false;
            }
            long playerAndCargoAmmo = countAvailable(player, DRILL_AMMO);
            long missing = CoreTacticMath.DRILL_AMMO_COUNT - playerAndCargoAmmo - drillCoreAmmoCount(player);
            if (missing > 0) {
                player.displayClientMessage(Component.translatable("message.piranport.academy.insufficient_ammo",
                        missing), true);
                return false;
            }

            // 全部预检通过，执行原子扣除（XP + 核心燃油 + 优先当前显示页，不足再跨页，最后兜底核心弹药库）。
            deductFixedXp(player, CoreTacticMath.DRILL_XP_COST);
            RiggingCoreRules.fuel(core).drain(CoreTacticMath.DRILL_FUEL_MB, IFluidHandler.FluidAction.EXECUTE);
            int fromPlayerAndCargo = (int) Math.min(playerAndCargoAmmo, CoreTacticMath.DRILL_AMMO_COUNT);
            if (fromPlayerAndCargo > 0) {
                consumeAvailable(player, DRILL_AMMO, fromPlayerAndCargo, cargoFirst);
            }
            int remainAmmo = CoreTacticMath.DRILL_AMMO_COUNT - fromPlayerAndCargo;
            if (remainAmmo > 0) {
                PlayerRiggingRules.consumeRegionMatching(player, RiggingRegion.AMMUNITION, DRILL_AMMO, remainAmmo, null, true);
            }
        }

        var res = CoreTacticRuntime.advanceEquippedCoreFromAcademy(
                player, CoreTacticMath.DRILL_PROFICIENCY_GAIN, CoreTacticMath.DRILL_TRAINING_GAIN);
        if (res.changed()) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS, 0.65F, 1.15F);
            if (res.graduatedTacticId() == null) {
                player.displayClientMessage(Component.translatable("message.piranport.academy.drill_complete",
                        res.proficiencyGained(), res.newProficiency()), true);
            }
        }
        return res.changed();
    }

    // ---- 0.6.5 四项「0 新物品」设施即时扣币服务 ----

    public static final int CANTEEN_POINTS_PER_TROPHY = 12;
    public static final int CANTEEN_TROPHY_MAX_BATCH = 5;
    public static final int ACADEMY_MERIT_BOOST_COST = 2;
    public static final int ACADEMY_MERIT_PROFICIENCY_GAIN = 15;
    public static final int ACADEMY_MERIT_TRAINING_GAIN = 250;

    private static boolean executeTrophyFullRefit(ServerPlayer player, boolean cargoFirst) {
        int refitCount = PlayerRiggingRules.countEquippedRefitTargets(player);
        if (refitCount <= 0) {
            player.displayClientMessage(Component.translatable("message.piranport.refit.none_needed"), true);
            return false;
        }
        int cost = PlayerRiggingRules.computeRefitTrophyCost(refitCount);
        Item trophy = ModItems.NAVAL_TROPHY.get();
        if (!player.isCreative()) {
            if (!hasRequiredItem(player, trophy, cost)) return false;
            if (!consumeAvailable(player, s -> s.is(trophy), cost, cargoFirst)) {
                return false;
            }
        }
        int done = PlayerRiggingRules.executeFullEquippedRefit(player);
        if (done <= 0) {
            if (!player.isCreative()) {
                InventoryUtil.giveOrDropCount(player, new ItemStack(trophy), cost);
            }
            return false;
        }
        player.level().playSound(null, player.blockPosition(),
                com.lex0v0.piranport.registry.ModSounds.REPAIR_COMPLETE.get(), SoundSource.PLAYERS, 0.70F, 1.12F);
        player.displayClientMessage(player.isCreative()
                ? Component.translatable("message.piranport.refit.done", done)
                : Component.translatable("message.piranport.refit.trophy_done", done, cost), true);
        return true;
    }

    private static boolean executeCanteenBuyPointsWithTrophy(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu,
            @Nullable AbstractPortNpcAnchorBlockEntity localAnchor, int requestedAmount, boolean cargoFirst) {
        HarborCanteenBlockEntity canteenBe = resolveTargetCanteen(sl, menu, localAnchor);
        if (canteenBe == null) {
            player.displayClientMessage(Component.translatable("message.piranport.canteen.remote_unloaded"), true);
            return false;
        }
        int batch = Math.clamp(requestedAmount, 1, CANTEEN_TROPHY_MAX_BATCH);
        Item trophy = ModItems.NAVAL_TROPHY.get();
        if (!player.isCreative()) {
            long avail = countAvailable(player, s -> s.is(trophy));
            if (avail < 1L) {
                player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_trophy"), true);
                return false;
            }
            batch = (int) Math.min(batch, avail);
            if (!consumeAvailable(player, s -> s.is(trophy), batch, cargoFirst)) {
                return false;
            }
        }
        int gained = batch * CANTEEN_POINTS_PER_TROPHY;
        ServerLevel canteenLevel = canteenBe.getLevel() instanceof ServerLevel cl ? cl : sl.getServer().overworld();
        canteenBe.addSupplyPoints(canteenLevel, gained);
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS, 0.45F, 1.30F);
        player.displayClientMessage(player.isCreative()
                ? Component.translatable("message.piranport.canteen.received_points", gained)
                : Component.translatable("message.piranport.canteen.bought_points_trophy", batch, gained), true);
        return true;
    }

    private static boolean executeAcademyMeritBoost(ServerPlayer player, boolean cargoFirst) {
        ItemStack core = CoreTacticRuntime.peekValidEquippedCore(player);
        if (core == null) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.no_equipped_core"), true);
            return false;
        }
        int curProf = RiggingCoreRules.getProficiency(core);
        boolean hasActiveTraining = RiggingCoreRules.tactics(core).activeTraining().isPresent();
        if (curProf >= CoreTacticMath.PROFICIENCY_MAX && !hasActiveTraining) {
            player.displayClientMessage(Component.translatable("message.piranport.academy.merit_boost_maxed"), true);
            return false;
        }
        Item merit = ModItems.MERIT_MEDAL.get();
        if (!player.isCreative()) {
            if (!hasRequiredItem(player, merit, ACADEMY_MERIT_BOOST_COST)) return false;
            if (!consumeAvailable(player, s -> s.is(merit), ACADEMY_MERIT_BOOST_COST, cargoFirst)) {
                return false;
            }
        }
        var res = CoreTacticRuntime.advanceEquippedCoreFromAcademy(
                player, ACADEMY_MERIT_PROFICIENCY_GAIN, ACADEMY_MERIT_TRAINING_GAIN);
        if (!res.changed()) {
            if (!player.isCreative()) {
                InventoryUtil.giveOrDropCount(player, new ItemStack(merit), ACADEMY_MERIT_BOOST_COST);
            }
            return false;
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 0.55F, 1.30F);
        if (res.graduatedTacticId() == null) {
            var feedback = Component.empty();
            if (res.proficiencyGained() > 0) feedback.append(Component.translatable("message.piranport.academy.merit_boost_done", res.newProficiency()));
            RiggingCoreRules.tactics(core).activeTraining().ifPresent(training -> {
                if (res.proficiencyGained() > 0) feedback.append(" · ");
                feedback.append(Component.translatable("message.piranport.academy.progress_done", Math.round(training.progress() / 10f)));
            });
            player.displayClientMessage(feedback, true);
        }
        return true;
    }

    private static boolean executeActivateFlagshipBlessing(ServerPlayer player, boolean cargoFirst) {
        int cost = com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect.MERIT_COST;
        Item merit = ModItems.MERIT_MEDAL.get();
        if (!player.isCreative()) {
            if (!hasRequiredItem(player, merit, cost)) return false;
            if (!consumeAvailable(player, s -> s.is(merit), cost, cargoFirst)) {
                return false;
            }
        }
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                com.lex0v0.piranport.registry.ModMobEffects.FLAGSHIP_BLESSING,
                com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect.DURATION_TICKS,
                0, false, true, true));
        player.level().playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.65F, 1.25F);
        player.displayClientMessage(player.isCreative()
                ? Component.translatable("message.piranport.flagship_blessing.applied")
                : Component.translatable("message.piranport.flagship_blessing.activated", cost), true);
        return true;
    }

    private static boolean executeToggleHarborChunkLoading(
            ServerPlayer player, ServerLevel sl, AbstractHarborFacilityMenu menu) {
        BlockPos admPos = menu.admiraltyPos() != null
                ? menu.admiraltyPos()
                : (menu.facilityType() == HarborFacilityType.ADMIRALTY ? menu.anchorPos() : null);
        if (admPos == null) return false;
        if (!menu.remoteMode() && sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        ServerLevel overworld = sl.getServer().overworld();
        var recOpt = HarborRegistrySavedData.findRecord(overworld, admPos);
        if (recOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return false;
        }
        var rec = recOpt.get();
        if (!HarborLogisticsEngine.canManageHarborStructure(rec, player)) {
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
            return false;
        }
        boolean targetEnabled = !rec.chunkLoadingEnabled();
        if (targetEnabled) {
            if (!Config.isAdmiraltyChunkLoadingEnabled()) {
                player.displayClientMessage(Component.translatable("message.piranport.harbor.chunkload_disabled_by_server"), true);
                return false;
            }
            if (rec.ownerUuid() == null) {
                player.displayClientMessage(Component.translatable("message.piranport.harbor.chunkload_requires_owner"), true);
                return false;
            }
        }
        var resultOpt = HarborRegistrySavedData.get(overworld)
                .setChunkLoadingEnabled(overworld, admPos, targetEnabled, player);
        if (resultOpt.isEmpty()) {
            return false;
        }
        var result = resultOpt.get();
        if (targetEnabled) {
            int chunks = com.lex0v0.piranport.content.harbor.HarborChunkLoadManager
                    .countCoveredChunks(admPos, result.record().activeRadius());
            if (!result.autoDisabled().isEmpty()) {
                player.displayClientMessage(Component.translatable(
                        "message.piranport.harbor.chunkload_enabled_switched", chunks, result.autoDisabled().size()), true);
            } else {
                player.displayClientMessage(Component.translatable(
                        "message.piranport.harbor.chunkload_enabled", chunks), true);
            }
        } else {
            player.displayClientMessage(Component.translatable("message.piranport.harbor.chunkload_disabled"), true);
        }
        return true;
    }

    private static boolean hasRequiredXp(ServerPlayer player, int cost) {
        int missing = cost - ExperienceMath.currentTotalXp(player.experienceLevel, player.experienceProgress);
        if (missing <= 0) return true;
        player.displayClientMessage(Component.translatable("message.piranport.academy.insufficient_xp", missing), true);
        return false;
    }

    public static void deductFixedXp(ServerPlayer player, int costPoints) {
        if (player == null || costPoints <= 0) return;
        var next = ExperienceMath.deductPoints(player.experienceLevel, player.experienceProgress, costPoints);
        player.setExperienceLevels(next.level());
        player.setExperiencePoints(next.pointsInLevel());
        player.totalExperience = ExperienceMath.currentTotalXp(next.level(), next.progress());
    }

    private record ConsumedBatch(List<ItemStack> fromCargo, List<ItemStack> fromInventory) {
        static ConsumedBatch empty() {
            return new ConsumedBatch(new ArrayList<>(), new ArrayList<>());
        }

        boolean isEmpty() {
            return fromCargo.isEmpty() && fromInventory.isEmpty();
        }
    }

    private static int countAccessibleCargo(ServerPlayer player, Predicate<ItemStack> predicate) {
        return PlayerRiggingRules.canModifyRegion(player, RiggingRegion.CARGO)
                ? PlayerRiggingRules.countRegionMatching(player, RiggingRegion.CARGO, predicate)
                : 0;
    }

    private static long countAvailable(ServerPlayer player, Predicate<ItemStack> predicate) {
        return (long) InventoryUtil.countMatching(player.getInventory(), predicate)
                + countAccessibleCargo(player, predicate);
    }

    private static int consumeInventoryMatching(
            Inventory inv, Predicate<ItemStack> predicate, int needed, List<ItemStack> extractedOut) {
        if (needed <= 0) return 0;
        int remaining = needed;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty() || !predicate.test(stack)) continue;
            int take = Math.min(remaining, stack.getCount());
            extractedOut.add(stack.copyWithCount(take));
            stack.shrink(take);
            remaining -= take;
        }
        int consumed = needed - remaining;
        if (consumed > 0) {
            inv.setChanged();
        }
        return consumed;
    }

    private static boolean consumeIntoBatch(
            ServerPlayer player, Predicate<ItemStack> predicate, int needed, boolean cargoFirst, ConsumedBatch batch) {
        if (needed < 0 || countAvailable(player, predicate) < needed) return false;
        if (needed == 0) return true;
        int remaining = needed;
        if (cargoFirst) {
            remaining -= PlayerRiggingRules.consumeRegionMatching(
                    player, RiggingRegion.CARGO, predicate, remaining, batch.fromCargo(), false);
            remaining -= consumeInventoryMatching(player.getInventory(), predicate, remaining, batch.fromInventory());
        } else {
            remaining -= consumeInventoryMatching(player.getInventory(), predicate, remaining, batch.fromInventory());
            remaining -= PlayerRiggingRules.consumeRegionMatching(
                    player, RiggingRegion.CARGO, predicate, remaining, batch.fromCargo(), false);
        }
        return remaining == 0;
    }

    private static boolean consumeAvailable(
            ServerPlayer player, Predicate<ItemStack> predicate, int needed, boolean cargoFirst) {
        ConsumedBatch batch = ConsumedBatch.empty();
        if (!consumeIntoBatch(player, predicate, needed, cargoFirst, batch)) {
            rollbackBatch(player, batch);
            return false;
        }
        if (!batch.fromCargo().isEmpty()) {
            PlayerRiggingRules.notifyAfterRegionChange(player, RiggingRegion.CARGO);
        }
        return true;
    }

    private static boolean tryAddScaledCost(Map<Item, Integer> costs, Item item, int unitCost, int batch) {
        if (unitCost <= 0 || batch <= 0) return false;
        long scaled = (long) unitCost * batch;
        if (scaled > Integer.MAX_VALUE) return false;
        return tryAddCost(costs, item, (int) scaled);
    }

    private static boolean tryAddCost(Map<Item, Integer> costs, Item item, int delta) {
        if (delta <= 0) return false;
        long sum = (long) costs.getOrDefault(item, 0) + delta;
        if (sum > Integer.MAX_VALUE) return false;
        costs.put(item, (int) sum);
        return true;
    }

    private static @Nullable ConsumedBatch consumeAllOrRollback(
            ServerPlayer player, Map<Item, Integer> costs, boolean cargoFirst) {
        ConsumedBatch batch = ConsumedBatch.empty();
        for (var entry : costs.entrySet()) {
            Item item = entry.getKey();
            if (!consumeIntoBatch(player, stack -> stack.is(item), entry.getValue(), cargoFirst, batch)) {
                rollbackBatch(player, batch);
                return null;
            }
        }
        if (!batch.fromCargo().isEmpty()) {
            PlayerRiggingRules.notifyAfterRegionChange(player, RiggingRegion.CARGO);
        }
        return batch;
    }

    private static void rollbackBatch(ServerPlayer player, @Nullable ConsumedBatch batch) {
        if (batch == null || batch.isEmpty()) return;
        boolean cargoTouched = !batch.fromCargo().isEmpty();
        for (ItemStack stack : batch.fromCargo()) {
            ItemStack leftover = PlayerRiggingRules.insertIntoRegion(player, RiggingRegion.CARGO, stack, false);
            if (!leftover.isEmpty()) {
                InventoryUtil.giveOrDrop(player, leftover);
            }
        }
        for (ItemStack stack : batch.fromInventory()) {
            InventoryUtil.giveOrDrop(player, stack);
        }
        if (cargoTouched) {
            PlayerRiggingRules.notifyAfterRegionChange(player, RiggingRegion.CARGO);
        }
    }
}
