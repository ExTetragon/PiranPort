package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

// 玩家舰装栏集中规则：只读与失败校验不创建附件，装卸采用服务端单一事务守恒转移，绝不对外暴露底层处理器或核心引用。
public final class PlayerRiggingRules {
    public static final ResourceLocation HEALTH_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_health");
    public static final ResourceLocation ARMOR_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_armor");
    public static final ResourceLocation ARMOR_TOUGHNESS_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_armor_toughness");
    public static final ResourceLocation KNOCKBACK_RESISTANCE_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_knockback_resistance");
    public static final ResourceLocation SURFACE_STEP_HEIGHT_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_surface_step_height");
    public static final double SURFACE_STEP_HEIGHT_BONUS = 0.5;
    public static final double WATER_SURFACE_STEP_HEIGHT_BONUS = 0.8;
    private static volatile RiggingAccessPolicy accessPolicy = RiggingTransformPolicy.INSTANCE;

    public record EquippedRepairTarget(RiggingRegion region, int slotIndex) {}

    private PlayerRiggingRules() {}

    public static RiggingAccessPolicy policy() { return accessPolicy; }

    public static void setPolicy(RiggingAccessPolicy policy) {
        accessPolicy = Objects.requireNonNull(policy);
    }

    public static void resetPolicy() {
        accessPolicy = RiggingTransformPolicy.INSTANCE;
    }

    public static boolean isEligiblePlayer(Player player) {
        return player != null && !(player instanceof FakePlayer);
    }

    public static boolean hasData(Player player) {
        return isEligiblePlayer(player) && player.hasData(ModAttachments.PLAYER_RIGGING);
    }

    public static boolean hasValidEquippedCore(Player player) {
        return hasValidCorePlayer(player);
    }

    public static boolean isWeaponsFreeMode(Player player) {
        return hasData(player) && player.getData(ModAttachments.PLAYER_RIGGING).isWeaponsFreeMode();
    }

    public static boolean canInsertCore(ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() == 1
                && RiggingCoreRules.status(stack) == RiggingCoreRules.IdentityStatus.VALID;
    }

    public static PlayerRiggingSummary.SelfSummary selfSummary(Player player) {
        if (!hasData(player)) return PlayerRiggingSummary.SelfSummary.EMPTY;
        long now = player instanceof ServerPlayer serverPlayer ? overworldGameTime(serverPlayer)
                : player.level() != null ? player.level().getGameTime() : 0L;
        return PlayerRiggingSummary.SelfSummary.from(player.getData(ModAttachments.PLAYER_RIGGING), player.getInventory(), now);
    }

    public static long[] warmupEndTicks(Player player) {
        return hasData(player) ? player.getData(ModAttachments.PLAYER_RIGGING).copyWarmupArray()
                : new long[PlayerRiggingData.TOTAL_WARMUP_SLOTS];
    }

    public static PlayerRiggingSummary.AppearanceSnapshot appearance(Player player) {
        return hasData(player) ? PlayerRiggingSummary.AppearanceSnapshot.from(player.getData(ModAttachments.PLAYER_RIGGING))
                : PlayerRiggingSummary.AppearanceSnapshot.EMPTY;
    }

    public static ItemStack coreCopy(Player player) {
        return hasData(player) ? player.getData(ModAttachments.PLAYER_RIGGING).coreCopy() : ItemStack.EMPTY;
    }

    // 零拷贝只读查询玩家当前变身态核心的船型尺度，避免热路径（EngineeringAttributeApplier）每 tick 深拷贝整枚核心 ItemStack。
    public static @Nullable com.lex0v0.piranport.domain.ship.ShipSize activeTransformedShipSize(Player player) {
        if (!hasData(player)) return null;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return null;
        return RiggingCoreRules.definition(data.internalCore())
                .map(ShipDefinition::size)
                .orElse(null);
    }

    public static @Nullable com.lex0v0.piranport.domain.ship.ShipType activeTransformedShipType(Player player) {
        if (!hasData(player)) return null;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return null;
        return RiggingCoreRules.definition(data.internalCore())
                .map(ShipDefinition::type)
                .orElse(null);
    }

    // 变身态舰装纯护甲值（shipArmor + equipArmor，不含原版盔甲），供重型 AP 过穿判定消除“穿铁甲反降生存”悖论。
    public static double activeNavalArmor(Player player) {
        if (!hasData(player)) return Double.NaN;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return Double.NaN;
        long now = player instanceof ServerPlayer sp ? overworldGameTime(sp)
                : (player.level() != null ? player.level().getGameTime() : 0L);
        return Math.max(0.0, data.effectiveSnapshot(now).effectiveStats().armor());
    }

    // 瞬态核心世代号：仅在核心槽发生实际装换取或整体替换附件时递增，日常耗油与物品改动不递增。
    public static long coreGeneration(Player player) {
        return hasData(player) ? player.getData(ModAttachments.PLAYER_RIGGING).coreGeneration() : 0L;
    }

    // 只读查询指定区域的单格物品副本；仅在槽内核心合法且索引在当前船型容量内返回内容，不创建附件。
    public static ItemStack readRegionItem(Player player, RiggingRegion region, int slot) {
        if (region == null || slot < 0 || !hasValidCorePlayer(player)) return ItemStack.EMPTY;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack core = data.internalCore();
        if (slot >= RiggingCoreRules.capacity(core, region)) return ItemStack.EMPTY;
        var handler = RiggingCoreRules.inventory(core, region);
        return slot < handler.getSlots() ? handler.getStackInSlot(slot).copy() : ItemStack.EMPTY;
    }

    // 零拷贝聚合玩家当前有效且可修改舰舱内的物品 ID 计数（供港区 GUI 快照同步与客户端显示，不创建附件）。
    public static Map<ResourceLocation, Integer> snapshotCargoItemCounts(Player player) {
        if (!canModifyRegion(player, RiggingRegion.CARGO)) return Map.of();
        ItemStack core = player.getData(ModAttachments.PLAYER_RIGGING).internalCore();
        int cap = RiggingCoreRules.capacity(core, RiggingRegion.CARGO);
        if (cap <= 0) return Map.of();
        var handler = RiggingCoreRules.inventory(core, RiggingRegion.CARGO);
        int limit = Math.min(cap, handler.getSlots());
        Map<ResourceLocation, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < limit; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty() || stack.is(Items.AIR)) continue;
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            long next = (long) counts.getOrDefault(itemId, 0) + stack.getCount();
            counts.put(itemId, (int) Math.min(Integer.MAX_VALUE, next));
        }
        return counts.isEmpty() ? Map.of() : Map.copyOf(counts);
    }

    // 统计玩家有效核心指定区域内匹配条件的物品总数（饱和至 Integer.MAX_VALUE，不创建附件）。
    public static int countRegionMatching(Player player, RiggingRegion region, Predicate<ItemStack> predicate) {
        if (region == null || predicate == null || !hasValidCorePlayer(player)) return 0;
        ItemStack core = player.getData(ModAttachments.PLAYER_RIGGING).internalCore();
        int cap = RiggingCoreRules.capacity(core, region);
        if (cap <= 0) return 0;
        var handler = RiggingCoreRules.inventory(core, region);
        int limit = Math.min(cap, handler.getSlots());
        long total = 0L;
        for (int i = 0; i < limit; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (!stack.isEmpty() && predicate.test(stack)) {
                total += stack.getCount();
                if (total >= Integer.MAX_VALUE) return Integer.MAX_VALUE;
            }
        }
        return (int) total;
    }

    // 从玩家有效核心指定区域按槽序受控扣减至多 needed 件匹配物品，返回实际扣减数并可选回传抽出的原栈副本供事务回滚。
    public static int consumeRegionMatching(
            ServerPlayer player, RiggingRegion region, Predicate<ItemStack> predicate,
            int needed, @Nullable List<ItemStack> extractedOut, boolean notifyClients) {
        if (needed <= 0 || region == null || predicate == null || !canAccessValidCoreRegion(player, region)) return 0;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack core = data.internalCore();
        int cap = RiggingCoreRules.capacity(core, region);
        if (cap <= 0) return 0;
        var handler = RiggingCoreRules.inventory(core, region);
        int limit = Math.min(cap, handler.getSlots());
        int remaining = needed;
        for (int slot = 0; slot < limit && remaining > 0; slot++) {
            if (RiggingTransformRules.isSlotLockedByDeployedAircraft(player, region, slot)) continue;
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty() || !predicate.test(stack)) continue;
            ItemStack extracted = handler.extractItem(slot, Math.min(remaining, stack.getCount()), false);
            if (!extracted.isEmpty()) {
                remaining -= extracted.getCount();
                if (extractedOut != null) extractedOut.add(extracted);
                if (handler.getStackInSlot(slot).isEmpty()) {
                    onRegionSlotMutated(player, data, region, slot, false);
                }
            }
        }
        int consumed = needed - remaining;
        if (consumed > 0) {
            commit(player, data, notifyClients, notifyClients && region == RiggingRegion.WEAPONS);
        }
        return consumed;
    }

    // 向指定区域先合并同类非空槽、再填入空槽（供事务回滚归还舰舱），返回未容纳的剩余栈。
    public static ItemStack insertIntoRegion(ServerPlayer player, RiggingRegion region, ItemStack stack, boolean notifyClients) {
        if (stack == null || stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack remaining = stack.copy();
        if (!canAccessValidCoreRegion(player, region)) return remaining;
        int cap = RiggingCoreRules.capacity(player.getData(ModAttachments.PLAYER_RIGGING).internalCore(), region);
        for (int pass = 0; pass < 2 && !remaining.isEmpty(); pass++) {
            for (int slot = 0; slot < cap && !remaining.isEmpty(); slot++) {
                boolean empty = readRegionItem(player, region, slot).isEmpty();
                if ((pass == 0 && empty) || (pass == 1 && !empty)) continue;
                remaining = insertRegionItem(player, region, slot, remaining, false, false);
            }
        }
        if (notifyClients && remaining.getCount() != stack.getCount()) {
            notifyAfterRegionChange(player, region);
        }
        return remaining;
    }

    public static boolean canReplaceOrExtractCore(Player player) {
        return isEligiblePlayer(player) && accessPolicy.canReplaceOrExtractCore(player, currentOrEmpty(player));
    }

    public static boolean canModifyRegion(Player player, RiggingRegion region) {
        if (region == null || !hasValidCorePlayer(player)) return false;
        return accessPolicy.canModifyRegion(player, player.getData(ModAttachments.PLAYER_RIGGING), region);
    }

    public static boolean canDrainFuel(Player player) {
        if (!hasValidCorePlayer(player)) return false;
        return accessPolicy.canDrainFuel(player, player.getData(ModAttachments.PLAYER_RIGGING));
    }

    public static byte regionWritableMask(Player player) {
        int mask = 0;
        if (canModifyRegion(player, RiggingRegion.WEAPONS)) mask |= 1 << RiggingRegion.WEAPONS.ordinal();
        if (canModifyRegion(player, RiggingRegion.EQUIPMENT)) mask |= 1 << RiggingRegion.EQUIPMENT.ordinal();
        if (canModifyRegion(player, RiggingRegion.AMMUNITION)) mask |= 1 << RiggingRegion.AMMUNITION.ordinal();
        if (canModifyRegion(player, RiggingRegion.CARGO)) mask |= 1 << RiggingRegion.CARGO.ordinal();
        return (byte) mask;
    }

    public static boolean isTransformed(Player player) {
        return hasData(player) && player.getData(ModAttachments.PLAYER_RIGGING).transformed();
    }

    public static boolean isFireControlActive(Player player) {
        return hasData(player) && player.getData(ModAttachments.PLAYER_RIGGING).fireControlActive();
    }

    public static long cooldownEndTick(Player player) {
        return hasData(player) ? player.getData(ModAttachments.PLAYER_RIGGING).cooldownEndTick() : 0L;
    }

    public static long damageControlCooldownEndTick(Player player) {
        return hasData(player) ? player.getData(ModAttachments.PLAYER_RIGGING).damageControlCooldownEndTick() : 0L;
    }

    // 0.6.5 战利品一键无料满修满油计价：max(1, ceil(待整备件数 / 2))（0 件返回 0）。
    public static int computeRefitTrophyCost(int refitItemCount) {
        if (refitItemCount <= 0) return 0;
        return Math.max(1, (refitItemCount + 1) / 2);
    }

    public static boolean needsEquipmentRefit(ItemStack stack) {
        if (stack == null || stack.isEmpty() || EquipmentRules.definition(stack).isEmpty()) return false;
        if (stack.getMaxDamage() > 0 && stack.getDamageValue() > 0) return true;
        if (EquipmentRules.isAircraft(stack)) {
            int cap = EquipmentRules.fuelCapacity(stack);
            if (cap > 0 && EquipmentRules.fuel(stack).getFluid().getAmount() < cap) {
                return true;
            }
        }
        return false;
    }

    public static void refitEquipmentStackInPlace(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        if (stack.getMaxDamage() > 0 && stack.getDamageValue() > 0) {
            stack.set(net.minecraft.core.component.DataComponents.DAMAGE, 0);
        }
        if (EquipmentRules.isAircraft(stack)) {
            int cap = EquipmentRules.fuelCapacity(stack);
            int cur = EquipmentRules.fuel(stack).getFluid().getAmount();
            if (cap > cur) {
                EquipmentRules.fuel(stack).fill(new FluidStack(ModFluids.FUEL_OIL.get(), cap - cur), FluidAction.EXECUTE);
            }
        }
    }

    public static int countEquippedRefitTargets(Player player) {
        if (!hasValidCorePlayer(player)) return 0;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack core = data.internalCore();
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return 0;
        var shipSize = shipOpt.get().size();
        int count = 0;
        var wInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int wCap = Math.min(shipSize.weapons(), wInv.getSlots());
        for (int i = 0; i < wCap; i++) {
            if (RiggingTransformRules.isSlotLockedByDeployedAircraft(player, RiggingRegion.WEAPONS, i)) continue;
            if (needsEquipmentRefit(wInv.getStackInSlot(i))) count++;
        }
        var eInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        int eCap = Math.min(shipSize.equipment(), eInv.getSlots());
        for (int i = 0; i < eCap; i++) {
            if (needsEquipmentRefit(eInv.getStackInSlot(i))) count++;
        }
        return count;
    }

    // 服务端原地满修满油当前穿戴核心全部未锁定受损/缺油件（零耗油钢铝，返回实际整备件数）。
    public static int executeFullEquippedRefit(ServerPlayer player) {
        if (!hasValidCore(player)) return 0;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack core = data.internalCore();
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return 0;
        var shipSize = shipOpt.get().size();
        if (!canAccessValidCoreRegion(player, RiggingRegion.WEAPONS)
                || !canAccessValidCoreRegion(player, RiggingRegion.EQUIPMENT)) {
            return 0;
        }
        record StagedRefit(RiggingRegion region, int slotIndex, ItemStack stack, boolean wasDamaged) {}
        java.util.List<StagedRefit> staged = new java.util.ArrayList<>();
        var wInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int wCap = Math.min(shipSize.weapons(), wInv.getSlots());
        for (int i = 0; i < wCap; i++) {
            if (RiggingTransformRules.isSlotLockedByDeployedAircraft(player, RiggingRegion.WEAPONS, i)) continue;
            ItemStack cur = wInv.getStackInSlot(i);
            if (!needsEquipmentRefit(cur)) continue;
            boolean wasDmg = cur.getDamageValue() > 0;
            ItemStack copy = cur.copy();
            refitEquipmentStackInPlace(copy);
            if (!wInv.isItemValid(i, copy)) return 0;
            staged.add(new StagedRefit(RiggingRegion.WEAPONS, i, copy, wasDmg));
        }
        var eInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        int eCap = Math.min(shipSize.equipment(), eInv.getSlots());
        for (int i = 0; i < eCap; i++) {
            ItemStack cur = eInv.getStackInSlot(i);
            if (!needsEquipmentRefit(cur)) continue;
            boolean wasDmg = cur.getDamageValue() > 0;
            ItemStack copy = cur.copy();
            refitEquipmentStackInPlace(copy);
            if (!eInv.isItemValid(i, copy)) return 0;
            staged.add(new StagedRefit(RiggingRegion.EQUIPMENT, i, copy, wasDmg));
        }
        if (staged.isEmpty()) return 0;
        for (StagedRefit item : staged) {
            RiggingCoreRules.inventory(core, item.region()).setStackInSlot(item.slotIndex(), item.stack());
        }
        long now = overworldGameTime(player);
        long warmup = data.transformed() ? RiggingTransformRules.hotSwapWarmupTicks() : 0L;
        var previewFit = data.transformed() ? RiggingStatsSnapshot.evaluatePreview(core).fitReport() : null;
        for (StagedRefit item : staged) {
            if (item.wasDamaged()) {
                if (item.region() == RiggingRegion.WEAPONS) {
                    data.pendingSalvoShots().removeIf(shot -> shot.slotIndex() == item.slotIndex());
                }
                if (data.transformed()) {
                    scheduleRepairedSlotTimers(data, item.region(), item.slotIndex(), item.stack(), now, warmup, previewFit);
                }
            }
        }
        refreshEffectiveState(player);
        return staged.size();
    }

    // 服务端受控原地直修身上核心装备：预检与写入严格执行同一套准入校验（含 isItemValid/槽位上限），全部暂存通过后再提交，不覆盖同刻耗弹耗油且不触发 4s 预热。
    public static boolean repairEquippedCoreSlots(ServerPlayer player, long expectedCoreGeneration,
                                                  java.util.List<EquippedRepairTarget> targets, boolean simulate) {
        if (targets == null || targets.isEmpty()) return true;
        if (!hasValidCore(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (data.coreGeneration() != expectedCoreGeneration) return false;
        ItemStack core = data.internalCore();
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return false;
        var shipSize = shipOpt.get().size();

        record StagedSlot(RiggingRegion region, int slotIndex, ItemStack repaired) {}
        java.util.List<StagedSlot> staged = new java.util.ArrayList<>(targets.size());
        for (EquippedRepairTarget target : targets) {
            if (target == null || (target.region() != RiggingRegion.WEAPONS && target.region() != RiggingRegion.EQUIPMENT)) {
                return false;
            }
            if (!canAccessValidCoreRegion(player, target.region())) return false;
            if (RiggingTransformRules.isSlotLockedByDeployedAircraft(player, target.region(), target.slotIndex())) {
                return false;
            }
            int cap = target.region().capacity(shipSize);
            if (target.slotIndex() < 0 || target.slotIndex() >= cap) return false;
            var inv = RiggingCoreRules.inventory(core, target.region());
            ItemStack current = inv.getStackInSlot(target.slotIndex());
            if (current.isEmpty() || current.getDamageValue() <= 0 || EquipmentRules.definition(current).isEmpty()) return false;
            ItemStack repaired = current.copy();
            repaired.set(net.minecraft.core.component.DataComponents.DAMAGE, 0);
            if (!inv.isItemValid(target.slotIndex(), repaired) || repaired.getCount() > inv.getSlotLimit(target.slotIndex())) {
                return false;
            }
            staged.add(new StagedSlot(target.region(), target.slotIndex(), repaired));
        }
        if (simulate) return true;

        for (StagedSlot item : staged) {
            var inv = RiggingCoreRules.inventory(core, item.region());
            try {
                inv.setStackInSlot(item.slotIndex(), item.repaired());
            } catch (IllegalArgumentException rejected) {
                return false;
            }
        }
        // 在装件维修后清理旧齐射队列；变身态直接写入既有预热与装弹冷却。
        long now = overworldGameTime(player);
        long warmup = data.transformed() ? RiggingTransformRules.hotSwapWarmupTicks() : 0L;
        var previewFit = data.transformed() ? RiggingStatsSnapshot.evaluatePreview(core).fitReport() : null;
        for (StagedSlot item : staged) {
            if (item.region() == RiggingRegion.WEAPONS) {
                data.pendingSalvoShots().removeIf(shot -> shot.slotIndex() == item.slotIndex());
            }
            if (data.transformed()) {
                scheduleRepairedSlotTimers(data, item.region(), item.slotIndex(), item.repaired(), now, warmup, previewFit);
            }
        }
        refreshEffectiveState(player);
        return true;
    }

    private static void scheduleRepairedSlotTimers(PlayerRiggingData data, RiggingRegion region, int slot,
                                                   ItemStack stack, long now, long warmup,
                                                   @Nullable com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.FitReport fitReport) {
        if (warmup > 0L) {
            data.setWarmupEndTick(region, slot, now + warmup);
        }
        var specOpt = EquipmentRules.definition(stack)
                .flatMap(def -> com.lex0v0.piranport.domain.combat.WeaponCombatCatalog.find(def.id()));
        if (specOpt.isEmpty()) return;
        var spec = specOpt.get();
        if (region == RiggingRegion.WEAPONS && (spec.isMainGun() || spec.isDepthCharge() || spec.isTorpedo())) {
            double mult = fitReport != null ? fitReport.weaponReloadMultiplier(slot, spec.isMainGun()) : 1.0;
            int effectiveReload = Math.max(1, (int) Math.round(spec.reloadTicks() * mult));
            data.setWeaponReload(slot, now + warmup + effectiveReload, effectiveReload);
        } else if (region == RiggingRegion.EQUIPMENT && spec.isSecondary()) {
            int reload = Math.max(1, spec.reloadTicks());
            data.setSecondaryReload(slot, now + warmup + reload, reload);
        }
    }

    public static void refreshEffectiveState(ServerPlayer player) {
        if (!isEligiblePlayer(player) || !hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        data.invalidateSnapshot();
        accessPolicy.syncTransientAttributes(player, data);
        commit(player, data, true, false);
    }

    // 冷却截止刻按主世界 gameTime 做双端钳位，防回档或跨档产生负值与超长冷却。
    public static long clampCooldown(long endTick, long now, long maxCooldownTicks) {
        if (endTick <= now) return 0L;
        if (maxCooldownTicks > 0L) return Math.min(endTick, now + maxCooldownTicks);
        return endTick;
    }

    // 服务端单一事务：原子交换背包槽与舰装核心槽。
    public static boolean swapCoreWithInventorySlot(ServerPlayer player, int inventorySlot) {
        if (!isEligiblePlayer(player)) return false;
        var inventory = player.getInventory();
        if (inventorySlot < 0 || inventorySlot >= inventory.getContainerSize()) return false;
        ItemStack source = inventory.getItem(inventorySlot);
        PlayerRiggingData current = currentOrEmpty(player);
        if (source.isEmpty() && !current.hasCore()) return true;
        if (!source.isEmpty() && !canInsertCore(source)) return false;
        if (!accessPolicy.canReplaceOrExtractCore(player, current)) return false;

        ItemStack takenSource = source.isEmpty() ? ItemStack.EMPTY : inventory.removeItem(inventorySlot, 1);
        PlayerRiggingData data = dataForWrite(player);
        ItemStack previous = data.internalCore();
        String action = takenSource.isEmpty() ? "extract_to_slot" : previous.isEmpty() ? "equip_from_slot" : "swap_slot";
        data.setCore(takenSource);
        if (!data.hasCore()) {
            data.setTransformed(false);
            data.setFireControlActive(false);
            accessPolicy.syncTransientAttributes(player, data);
        }
        inventory.setItem(inventorySlot, previous);
        inventory.setChanged();
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_SLOT, "player", player.getUUID(), "action", action, "slot", inventorySlot);
        return true;
    }

    // 服务端单一事务：原子交换菜单光标携带物与舰装核心槽。
    public static boolean swapCoreWithCarried(ServerPlayer player, AbstractContainerMenu menu) {
        if (!isEligiblePlayer(player) || menu == null || player.containerMenu != menu) return false;
        ItemStack carried = menu.getCarried();
        PlayerRiggingData current = currentOrEmpty(player);
        if (carried.isEmpty() && !current.hasCore()) return true;
        if (!carried.isEmpty() && !canInsertCore(carried)) return false;
        if (!accessPolicy.canReplaceOrExtractCore(player, current)) return false;

        ItemStack takenCarried = carried.isEmpty() ? ItemStack.EMPTY : carried.copyWithCount(1);
        PlayerRiggingData data = dataForWrite(player);
        ItemStack previous = data.internalCore();
        String action = takenCarried.isEmpty() ? "extract_to_carried" : previous.isEmpty() ? "equip_from_carried" : "swap_carried";
        data.setCore(takenCarried);
        if (!data.hasCore()) {
            data.setTransformed(false);
            data.setFireControlActive(false);
            accessPolicy.syncTransientAttributes(player, data);
        }
        menu.setCarried(previous);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_SLOT, "player", player.getUUID(), "action", action);
        return true;
    }

    // 服务端单一事务：将核心原子取出并放入玩家背包空位，背包满则拒绝并保持附件不变。
    public static boolean extractCoreToInventory(ServerPlayer player) {
        if (!isEligiblePlayer(player) || !hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.hasCore() || !accessPolicy.canReplaceOrExtractCore(player, data)) return false;
        int emptySlot = player.getInventory().getFreeSlot();
        if (emptySlot < 0) return false;
        return swapCoreWithInventorySlot(player, emptySlot);
    }

    // 死亡掉落专用原子取出：先清空槽位、退变身并卸载瞬态属性，再交出原核心，杜绝双份复制。
    public static ItemStack forceExtractCoreForDeathDrop(ServerPlayer player) {
        if (!hasData(player)) return ItemStack.EMPTY;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack previous = data.internalCore();
        data.setCore(ItemStack.EMPTY);
        data.setTransformed(false);
        data.setFireControlActive(false);
        applyTransientModifiers(player, false, 0.0, 0.0);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_LIFECYCLE, "player", player.getUUID(), "event", "death_drop_extract", "dropped", !previous.isEmpty());
        return previous;
    }

    // 仅退变身并清除瞬态属性，保留核心（供死亡保留物品、旁观死亡与切旁观模式使用）。
    public static void forceExitTransformed(ServerPlayer player, String reason, boolean syncClients) {
        if (!hasData(player)) {
            applyTransientModifiers(player, false, 0.0, 0.0);
            return;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean changed = data.transformed() || data.fireControlActive();
        data.setTransformed(false);
        data.setFireControlActive(false);
        applyTransientModifiers(player, false, 0.0, 0.0);
        if (changed) {
            commit(player, data, syncClients, syncClients);
            ModLog.debug(ModLog.Event.PLAYER_RIGGING_STATE, "player", player.getUUID(), "transformed", false, "reason", reason);
        }
    }

    // 受控区域插入：仅允许槽内 VALID 核心，复用 2.1.1 RiggingSlotRules 嵌套与标签规则，绝不外泄底层处理器。
    public static ItemStack insertRegionItem(ServerPlayer player, RiggingRegion region, int slot, ItemStack stack, boolean simulate) {
        return insertRegionItem(player, region, slot, stack, simulate, true);
    }

    public static ItemStack insertRegionItem(ServerPlayer player, RiggingRegion region, int slot, ItemStack stack, boolean simulate, boolean notifyClients) {
        if (stack == null || stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack copy = stack.copy();
        if (!canAccessValidCoreRegion(player, region) || RiggingTransformRules.isSlotLockedByDeployedAircraft(player, region, slot)) return copy;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var handler = RiggingCoreRules.inventory(data.internalCore(), region);
        if (slot < 0 || slot >= handler.getSlots()) return copy;
        ItemStack remainder = handler.insertItem(slot, copy, simulate);
        if (!simulate && remainder.getCount() != stack.getCount()) {
            onRegionSlotMutated(player, data, region, slot, true);
            commit(player, data, notifyClients, notifyClients && region == RiggingRegion.WEAPONS);
        }
        return remainder;
    }

    // 受控区域抽取：槽内异常核心硬性拒绝内部拆取，须先整枚取出核心后再按裸物品规则恢复。
    public static ItemStack extractRegionItem(ServerPlayer player, RiggingRegion region, int slot, int amount, boolean simulate) {
        return extractRegionItem(player, region, slot, amount, simulate, true);
    }

    public static ItemStack extractRegionItem(ServerPlayer player, RiggingRegion region, int slot, int amount, boolean simulate, boolean notifyClients) {
        if (amount <= 0 || !canAccessValidCoreRegion(player, region)
                || RiggingTransformRules.isSlotLockedByDeployedAircraft(player, region, slot)) return ItemStack.EMPTY;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var handler = RiggingCoreRules.inventory(data.internalCore(), region);
        if (slot < 0 || slot >= handler.getSlots()) return ItemStack.EMPTY;
        ItemStack extracted = handler.extractItem(slot, amount, simulate);
        if (!simulate && !extracted.isEmpty()) {
            if (handler.getStackInSlot(slot).isEmpty()) {
                onRegionSlotMutated(player, data, region, slot, false);
            }
            commit(player, data, notifyClients, notifyClients && region == RiggingRegion.WEAPONS);
        }
        return extracted;
    }

    // 受控区域设置：校验 VALID 核心、区域策略、有效槽位与标签数量限制，失败无副作用。
    public static boolean setRegionItem(ServerPlayer player, RiggingRegion region, int slot, ItemStack stack) {
        return setRegionItem(player, region, slot, stack, true);
    }

    public static boolean setRegionItem(ServerPlayer player, RiggingRegion region, int slot, ItemStack stack, boolean notifyClients) {
        if (!canAccessValidCoreRegion(player, region) || RiggingTransformRules.isSlotLockedByDeployedAircraft(player, region, slot)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var handler = RiggingCoreRules.inventory(data.internalCore(), region);
        if (slot < 0 || slot >= handler.getSlots()) return false;
        ItemStack copy = stack == null ? ItemStack.EMPTY : stack.copy();
        if (!copy.isEmpty() && !handler.isItemValid(slot, copy)) return false;
        try {
            handler.setStackInSlot(slot, copy);
        } catch (IllegalArgumentException rejected) {
            return false;
        }
        onRegionSlotMutated(player, data, region, slot, !copy.isEmpty());
        commit(player, data, notifyClients, notifyClients && region == RiggingRegion.WEAPONS);
        return true;
    }

    // 变身期间对武器/设备槽实际写入新件时启动 4s 预热，清空则取消预热；同步清除旧槽残留装填冷却避免新件继承旧 CD。
    private static void onRegionSlotMutated(ServerPlayer player, PlayerRiggingData data, RiggingRegion region, int slot, boolean placedNewItem) {
        if (region != RiggingRegion.WEAPONS && region != RiggingRegion.EQUIPMENT) return;
        if (region == RiggingRegion.WEAPONS) {
            data.resetAircraftTacticalMode(slot);
            data.pendingSalvoShots().removeIf(shot -> shot.slotIndex() == slot);
            data.setWeaponReloadEndTick(slot, 0L);
        } else {
            data.setSecondaryReloadEndTick(slot, 0L);
        }
        if (!data.transformed()) {
            data.invalidateSnapshot();
            return;
        }
        long warmup = placedNewItem ? RiggingTransformRules.hotSwapWarmupTicks() : 0L;
        if (placedNewItem && warmup > 0L) {
            data.setWarmupEndTick(region, slot, overworldGameTime(player) + warmup);
        } else {
            data.setWarmupEndTick(region, slot, 0L);
        }
        accessPolicy.syncTransientAttributes(player, data);
    }

    // 系统内部扣油通道（用于持续耗油），不受玩家手动抽油策略拦截。
    static int drainFuelInternal(ServerPlayer player, int maxDrain) {
        if (maxDrain <= 0 || !hasValidCore(player)) return 0;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        FluidStack drained = RiggingCoreRules.fuel(data.internalCore()).drain(maxDrain, FluidAction.EXECUTE);
        return drained.getAmount();
    }

    // 变身态每 20 tick 批量为武器栏中已就绪且未满油的舰载机自动补油，遵循核心安全保底线且不触发预热重计。
    static int refuelAircraftBatch(ServerPlayer player, ShipDefinition ship, long now) {
        if (!hasValidCore(player) || ship == null) return 0;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack core = data.internalCore();
        boolean creative = player.isCreative();
        var coreFuel = RiggingCoreRules.fuel(core);
        int reserve = RiggingTransformRules.aircraftRefuelReserveMb(ship.size());
        int available = creative ? Integer.MAX_VALUE : Math.max(0, coreFuel.getFluid().getAmount() - reserve);
        if (available <= 0) return 0;

        var weapons = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int slotCount = Math.min(weapons.getSlots(), ship.size().weapons());
        int totalTransferred = 0;
        for (int slot = 0; slot < slotCount && available > 0; slot++) {
            if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now
                    || RiggingTransformRules.isSlotLockedByDeployedAircraft(player, RiggingRegion.WEAPONS, slot)) {
                continue;
            }
            ItemStack plane = weapons.getStackInSlot(slot);
            if (!EquipmentRules.isAircraft(plane) || EquipmentRules.fuelCapacity(plane) <= 0) continue;
            FluidStack coreFluid = coreFuel.getFluid();
            if (!creative && coreFluid.isEmpty()) break;
            int want = Math.min(RiggingTransformRules.AIRCRAFT_REFUEL_PER_BATCH_MB, available);
            FluidStack probe = coreFluid.isEmpty()
                    ? new FluidStack(ModFluids.FUEL_OIL.get(), want)
                    : coreFluid.copyWithAmount(want);
            int canReceive = EquipmentRules.fuel(plane).fill(probe, FluidAction.SIMULATE);
            if (canReceive <= 0) continue;

            FluidStack transfer;
            if (!creative) {
                FluidStack drained = coreFuel.drain(canReceive, FluidAction.EXECUTE);
                if (drained.getAmount() != canReceive) {
                    if (!drained.isEmpty()) coreFuel.fill(drained, FluidAction.EXECUTE);
                    continue;
                }
                available -= canReceive;
                transfer = drained;
            } else {
                transfer = probe.copyWithAmount(canReceive);
            }
            int filled = EquipmentRules.fuel(plane).fill(transfer.copy(), FluidAction.EXECUTE);
            if (filled != canReceive && !creative) {
                int refund = canReceive - filled;
                if (refund > 0) coreFuel.fill(transfer.copyWithAmount(refund), FluidAction.EXECUTE);
            }
            if (filled > 0) {
                weapons.setStackInSlot(slot, plane);
                totalTransferred += filled;
            }
        }
        return totalTransferred;
    }

    // 受控注油：仅允许槽内 VALID 核心接收本模组燃油，执行变更走节流摘要同步。
    public static int fillFuel(ServerPlayer player, FluidStack resource, FluidAction action) {
        return fillFuel(player, resource, action, true);
    }

    public static int fillFuel(ServerPlayer player, FluidStack resource, FluidAction action, boolean notifyClients) {
        if (resource == null || resource.isEmpty() || action == null || !hasValidCore(player)) return 0;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int filled = RiggingCoreRules.fuel(data.internalCore()).fill(resource.copy(), action);
        if (action.execute() && filled > 0) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            if (notifyClients) PlayerRiggingNetworking.syncFuelHeartbeatThrottled(player);
        }
        return filled;
    }

    // 受控抽油（按量）：槽内异常核心与策略禁止抽油均在此硬性拦截。
    public static FluidStack drainFuel(ServerPlayer player, int maxDrain, FluidAction action) {
        return drainFuel(player, maxDrain, action, true);
    }

    public static FluidStack drainFuel(ServerPlayer player, int maxDrain, FluidAction action, boolean notifyClients) {
        if (maxDrain <= 0 || action == null || !hasValidCore(player)) return FluidStack.EMPTY;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!accessPolicy.canDrainFuel(player, data)) return FluidStack.EMPTY;
        FluidStack drained = RiggingCoreRules.fuel(data.internalCore()).drain(maxDrain, action);
        if (action.execute() && !drained.isEmpty()) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            if (notifyClients) PlayerRiggingNetworking.syncFuelHeartbeatThrottled(player);
        }
        return drained;
    }

    public static void notifyAfterRegionChange(ServerPlayer player, RiggingRegion region) {
        if (!isEligiblePlayer(player) || player.level().isClientSide) return;
        PlayerRiggingNetworking.syncSelfImmediate(player);
        if (region == RiggingRegion.WEAPONS || region == RiggingRegion.EQUIPMENT) {
            PlayerRiggingNetworking.syncAppearanceToTracking(player);
        }
    }

    public static void notifyAfterFuelChange(ServerPlayer player) {
        if (!isEligiblePlayer(player) || player.level().isClientSide) return;
        PlayerRiggingNetworking.syncFuelHeartbeatThrottled(player);
    }

    // 零拷贝构建轻量燃料/潜航心跳载荷（供 PlayerRiggingNetworking 节流通道复用，避免暴露 package-private internalCore）。
    public static com.lex0v0.piranport.network.payload.RiggingFuelHeartbeatPayload fuelHeartbeat(ServerPlayer player, long now) {
        int maxDive = PlayerRiggingSurvivalController.maxSubmarineDiveTicks(player);
        if (player == null || !hasData(player)) {
            return new com.lex0v0.piranport.network.payload.RiggingFuelHeartbeatPayload(0, 0, maxDive, maxDive, now);
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        ItemStack core = data.internalCore();
        int fuelAmount = core.isEmpty() ? 0 : RiggingCoreRules.fuel(core).getFluid().getAmount();
        int fuelCapacity = core.isEmpty() ? 0 : RiggingCoreRules.fuelCapacity(core);
        int diveRemaining = data.resolvedDiveTicksRemaining(maxDive);
        return new com.lex0v0.piranport.network.payload.RiggingFuelHeartbeatPayload(
                fuelAmount, fuelCapacity, diveRemaining, maxDive, now);
    }

    // 受控抽油（按流体）：槽内异常核心与策略禁止抽油均在此硬性拦截。
    public static FluidStack drainFuel(ServerPlayer player, FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty() || action == null || !hasValidCore(player)) return FluidStack.EMPTY;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!accessPolicy.canDrainFuel(player, data)) return FluidStack.EMPTY;
        FluidStack drained = RiggingCoreRules.fuel(data.internalCore()).drain(resource.copy(), action);
        if (action.execute() && !drained.isEmpty()) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncFuelHeartbeatThrottled(player);
        }
        return drained;
    }

    // 变身激活硬门槛：必须为合法核心且非旁观者，策略只能追加收紧不能放宽基础合法性。
    public static boolean setTransformed(ServerPlayer player, boolean transformed) {
        if (!isEligiblePlayer(player)) return false;
        PlayerRiggingData current = currentOrEmpty(player);
        if (!transformed && !hasData(player)) return true;
        if (transformed && (!meetsHardTransformRequirements(player, current) || !accessPolicy.canRestoreTransformed(player, current))) {
            return false;
        }
        if (current.transformed() == transformed) return true;
        PlayerRiggingData data = dataForWrite(player);
        data.setTransformed(transformed);
        accessPolicy.syncTransientAttributes(player, data);
        commit(player, data, true, true);
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_STATE, "player", player.getUUID(), "transformed", transformed);
        return true;
    }

    public static boolean setFireControlActive(ServerPlayer player, boolean active) {
        if (!isEligiblePlayer(player) || !hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (active && !data.transformed()) return false;
        if (data.fireControlActive() == active) return true;
        data.setFireControlActive(active);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        return true;
    }

    public static void setCooldownEndTick(ServerPlayer player, long endTick) {
        if (!isEligiblePlayer(player)) return;
        long now = overworldGameTime(player);
        long clamped = clampCooldown(endTick, now, accessPolicy.maxCooldownTicks());
        if (!hasData(player) && clamped == 0L) return;
        PlayerRiggingData data = dataForWrite(player);
        data.setCooldownEndTick(clamped);
        commit(player, data, true, false);
    }

    // 统一生命周期核验入口：同时重放工程局科技常驻属性与舰装属性，避免登录/重生/跨维双入口重复刷新。
    public static void reconcilePlayerState(ServerPlayer player, boolean forceClearFireControl, boolean syncClients) {
        if (!isEligiblePlayer(player)) return;
        com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.reapply(player);
        if (!hasData(player)) {
            applyTransientModifiers(player, false, 0.0, 0.0);
            if (syncClients) PlayerRiggingNetworking.syncSelfImmediate(player);
            return;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = overworldGameTime(player);
        data.setCooldownEndTick(clampCooldown(data.cooldownEndTick(), now, accessPolicy.maxCooldownTicks()));
        data.setDamageControlCooldownEndTick(clampCooldown(
                data.damageControlCooldownEndTick(), now,
                com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath.DAMAGE_CONTROL_COOLDOWN_TICKS));
        data.clampWarmups(now, RiggingTransformRules.hotSwapWarmupTicks());
        if (forceClearFireControl) {
            data.setFireControlActive(false);
            data.setSurfaceSprinting(false);
            data.setSubmarineInputMask((byte) 0);
            data.resetHorizontalBaseline();
        }
        if (data.transformed() && (!meetsHardTransformRequirements(player, data) || !accessPolicy.canRestoreTransformed(player, data))) {
            data.setTransformed(false);
            ModLog.debug(ModLog.Event.PLAYER_RIGGING_STATE, "player", player.getUUID(), "transformed", false, "reason", "reconcile_invalid");
        }
        if (data.transformed()) {
            data.setActiveCoreShipId(RiggingCoreRules.definition(data.internalCore()).map(ShipDefinition::id).orElse(null));
        }
        accessPolicy.syncTransientAttributes(player, data);
        commit(player, data, syncClients, syncClients);
    }

    // 仅供生命周期复制（Clone）与测试场景使用：显式指定核心、变身态、冷却、预热与活跃演习标靶配额。
    public static void writeClonedData(ServerPlayer target, ItemStack core, boolean transformed, long cooldownEndTick) {
        writeClonedData(target, core, transformed, cooldownEndTick, null, 0L);
    }

    public static void writeClonedData(ServerPlayer target, ItemStack core, boolean transformed, long cooldownEndTick, long[] warmups) {
        writeClonedData(target, core, transformed, cooldownEndTick, warmups, 0L);
    }

    public static void writeClonedData(ServerPlayer target, ItemStack core, boolean transformed, long cooldownEndTick,
                                       @Nullable long[] warmups, long damageControlCooldownEndTick) {
        if (!isEligiblePlayer(target)) return;
        PlayerRiggingData data = PlayerRiggingData.empty();
        data.setCore(core == null || core.isEmpty() ? ItemStack.EMPTY : core.copy());
        data.setTransformed(transformed);
        data.setCooldownEndTick(cooldownEndTick);
        data.setDamageControlCooldownEndTick(damageControlCooldownEndTick);
        if (transformed && warmups != null) data.copyWarmupsFrom(warmups);
        data.setFireControlActive(false);
        target.setData(ModAttachments.PLAYER_RIGGING, data);
    }

    // 末地结算等非死亡克隆：继承仍有效的快修冷却、损管抢修带/短保护、武器/副炮装填与未完成维修计时（齐射与锁定随切维清理）。
    public static void copyNonDeathTransientCooldowns(ServerPlayer original, ServerPlayer next, long now) {
        if (!isEligiblePlayer(original) || !isEligiblePlayer(next) || !hasData(original) || !hasData(next)) return;
        PlayerRiggingData src = original.getData(ModAttachments.PLAYER_RIGGING);
        PlayerRiggingData dst = next.getData(ModAttachments.PLAYER_RIGGING);
        if (src.quickRepairCooldownEndTick() > now) {
            dst.setQuickRepairCooldownEndTick(src.quickRepairCooldownEndTick());
        }
        if (src.damageControlShieldEndTick() > now) {
            dst.setDamageControlShieldEndTick(src.damageControlShieldEndTick());
        }
        if (src.lethalGuardShieldEndTick() > now) {
            dst.setLethalGuardShieldEndTick(src.lethalGuardShieldEndTick());
        }
        dst.copyDamageControlRegenFrom(src);
        dst.setLastCombatHurtTick(src.lastCombatHurtTick());
        if (dst.transformed()) {
            dst.copyTransformRegenFrom(src);
            dst.copyActiveReloadsFrom(src, now);
        }
        // CL18：diveTicksRemaining / diveLastUpdateTick / savedTruncatedHealthBonus 已随 RiggingCore DataComponent 自动继承。
        dst.setSelectedTorpedoType(src.selectedTorpedoType());
        dst.setFloodingAppliedTick(src.floodingAppliedTick());
        if (src.stealthBrokenEndTick() > now) {
            dst.setStealthBrokenEndTick(src.stealthBrokenEndTick());
        }
        next.setData(ModAttachments.PLAYER_RIGGING, dst);
    }

    // 死亡与跨维克隆均保留个人持久化战术偏好（自动快修档位、旱地行舟、武器自由开关）。
    public static void copyPersistentPreferences(ServerPlayer original, ServerPlayer next) {
        if (!isEligiblePlayer(original) || !isEligiblePlayer(next) || !hasData(original) || !hasData(next)) return;
        PlayerRiggingData src = original.getData(ModAttachments.PLAYER_RIGGING);
        PlayerRiggingData dst = next.getData(ModAttachments.PLAYER_RIGGING);
        dst.setAutoQuickRepairMode(src.autoQuickRepairMode());
        dst.setLandNavigationEnabled(src.isLandNavigationEnabled());
        dst.setWeaponsFreeMode(src.isWeaponsFreeMode());
        next.setData(ModAttachments.PLAYER_RIGGING, dst);
    }

    // 固定 ID 瞬态属性修饰符：先移除再按状态添加，保证重连幂等且卸载模组不残留原版属性。
    public static void applyTransientModifiers(ServerPlayer player, boolean active, double healthBonus, double armorBonus) {
        applyTransientModifiers(player, active, healthBonus, armorBonus, 0.0, 0.0);
    }

    public static void applyTransientModifiers(ServerPlayer player, boolean active, double healthBonus,
                                               double armorBonus, double armorToughnessBonus) {
        applyTransientModifiers(player, active, healthBonus, armorBonus, armorToughnessBonus, 0.0);
    }

    public static void applyTransientModifiers(ServerPlayer player, boolean active, double healthBonus,
                                               double armorBonus, double armorToughnessBonus,
                                               double knockbackResistanceBonus) {
        if (!isEligiblePlayer(player)) return;
        // 变身生命上限使用永久修饰符并在退变身/死亡时显式移除，确保原版读档加载 Health 时上限已就位、不再需要每 tick 血量快照。
        updatePermanentModifier(player.getAttribute(Attributes.MAX_HEALTH), HEALTH_MODIFIER_ID, active ? healthBonus : 0.0);
        updateTransientModifier(player.getAttribute(Attributes.ARMOR), ARMOR_MODIFIER_ID, active ? armorBonus : 0.0);
        updateTransientModifier(player.getAttribute(Attributes.ARMOR_TOUGHNESS), ARMOR_TOUGHNESS_MODIFIER_ID, active ? armorToughnessBonus : 0.0);
        updateTransientModifier(player.getAttribute(Attributes.KNOCKBACK_RESISTANCE), KNOCKBACK_RESISTANCE_MODIFIER_ID,
                active ? Math.clamp(knockbackResistanceBonus, 0.0, 1.0) : 0.0);
        if (!active) {
            com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.clearTransformedHealth(player);
            updateSurfaceStepHeight(player, false);
            CoreTacticRuntime.syncHighAngleSpeedModifier(player, false);
        }
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    // 变身浮航动态跨阶修饰符：陆地/踩实心底 +0.5（合计 1.1），水面悬浮态 +0.8（合计 1.4 补偿液面凹陷与吃水），仅在数值变化边沿增删避免每 tick 属性脏同步。
    public static void updateSurfaceStepHeight(ServerPlayer player, boolean active) {
        updateSurfaceStepHeight(player, active ? SURFACE_STEP_HEIGHT_BONUS : 0.0);
    }

    public static void updateSurfaceStepHeight(ServerPlayer player, double bonus) {
        if (!isEligiblePlayer(player)) return;
        AttributeInstance stepAttr = player.getAttribute(Attributes.STEP_HEIGHT);
        if (stepAttr == null) return;
        AttributeModifier existing = stepAttr.getModifier(SURFACE_STEP_HEIGHT_MODIFIER_ID);
        if (!Double.isFinite(bonus) || bonus <= 0.0) {
            if (existing != null) {
                stepAttr.removeModifier(SURFACE_STEP_HEIGHT_MODIFIER_ID);
            }
            return;
        }
        if (existing != null && Math.abs(existing.amount() - bonus) <= 1.0E-6) {
            return;
        }
        if (existing != null) {
            stepAttr.removeModifier(SURFACE_STEP_HEIGHT_MODIFIER_ID);
        }
        stepAttr.addTransientModifier(new AttributeModifier(
                SURFACE_STEP_HEIGHT_MODIFIER_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void updatePermanentModifier(AttributeInstance attribute, ResourceLocation id, double amount) {
        if (attribute == null) return;
        attribute.removeModifier(id);
        if (amount != 0.0 && Double.isFinite(amount)) {
            attribute.addPermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void updateTransientModifier(AttributeInstance attribute, ResourceLocation id, double amount) {
        if (attribute == null) return;
        attribute.removeModifier(id);
        if (amount != 0.0 && Double.isFinite(amount)) {
            attribute.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static boolean meetsHardTransformRequirements(Player player, PlayerRiggingData data) {
        return isEligiblePlayer(player) && !player.isSpectator()
                && data.hasCore()
                && RiggingCoreRules.status(data.internalCore()) == RiggingCoreRules.IdentityStatus.VALID;
    }

    public static long overworldGameTime(ServerPlayer player) {
        return player.server != null ? player.server.overworld().getGameTime() : player.level().getGameTime();
    }

    public static boolean isExplicitlyLocking(ServerPlayer player, UUID targetUuid) {
        if (player == null || targetUuid == null || !hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        return data.fireControlActive() && data.lockState().hasLock()
                && targetUuid.equals(data.lockState().targetUuid());
    }

    private static boolean hasValidCore(ServerPlayer player) {
        return hasValidCorePlayer(player);
    }

    private static boolean hasValidCorePlayer(Player player) {
        if (!isEligiblePlayer(player) || !hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        return data.hasCore() && RiggingCoreRules.status(data.internalCore()) == RiggingCoreRules.IdentityStatus.VALID;
    }

    private static boolean canAccessValidCoreRegion(ServerPlayer player, RiggingRegion region) {
        if (region == null || !hasValidCore(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        return accessPolicy.canModifyRegion(player, data, region);
    }

    private static PlayerRiggingData currentOrEmpty(Player player) {
        return hasData(player) ? player.getData(ModAttachments.PLAYER_RIGGING) : PlayerRiggingData.empty();
    }

    private static PlayerRiggingData dataForWrite(ServerPlayer player) {
        return player.getData(ModAttachments.PLAYER_RIGGING);
    }

    private static void commit(ServerPlayer player, PlayerRiggingData data, boolean syncSelf, boolean syncTracking) {
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        if (syncSelf) PlayerRiggingNetworking.syncSelfImmediate(player);
        if (syncTracking) PlayerRiggingNetworking.syncAppearanceToTracking(player);
    }
}
