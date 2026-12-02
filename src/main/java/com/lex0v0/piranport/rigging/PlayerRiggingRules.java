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
import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

// 玩家舰装栏集中规则：只读与失败校验不创建附件，装卸采用服务端单一事务守恒转移，绝不对外暴露底层处理器或核心引用。
public final class PlayerRiggingRules {
    public static final ResourceLocation HEALTH_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_health");
    public static final ResourceLocation ARMOR_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_armor");
    public static final ResourceLocation ARMOR_TOUGHNESS_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_armor_toughness");
    public static final ResourceLocation SURFACE_STEP_HEIGHT_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_surface_step_height");
    public static final double SURFACE_STEP_HEIGHT_BONUS = 0.5;
    private static volatile RiggingAccessPolicy accessPolicy = RiggingTransformPolicy.INSTANCE;

    public record EquippedRepairTarget(RiggingRegion region, int slotIndex, ResourceLocation expectedModelId,
                                       int expectedDamage, ItemStack expectedSnapshot) {}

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

    // 计算除 DAMAGE 以外的完整组件签名（覆盖 Lore、自定义数据、附魔、命名、飞机燃油等全部组件），防旧报价修到替换件。
    public static int nonDamageComponentSignature(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        ItemStack normalized = stack.copyWithCount(1);
        normalized.set(net.minecraft.core.component.DataComponents.DAMAGE, 0);
        return ItemStack.hashItemAndComponents(normalized);
    }

    public static boolean sameItemExceptDamage(ItemStack a, ItemStack b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        ItemStack na = a.copyWithCount(1);
        ItemStack nb = b.copyWithCount(1);
        na.set(net.minecraft.core.component.DataComponents.DAMAGE, 0);
        nb.set(net.minecraft.core.component.DataComponents.DAMAGE, 0);
        return ItemStack.isSameItemSameComponents(na, nb);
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
            if (current.isEmpty() || current.getDamageValue() <= 0) return false;
            var defOpt = EquipmentRules.definition(current);
            if (defOpt.isEmpty() || !defOpt.get().id().equals(target.expectedModelId())) return false;
            if (current.getDamageValue() != target.expectedDamage()) return false;
            if (target.expectedSnapshot() == null || !ItemStack.matches(current, target.expectedSnapshot())) return false;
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
        // 在装件维修后清理旧齐射队列；变身态立即重触发预热与装弹，未变身态记录待启标记并在下次进变身时兑现。
        long now = overworldGameTime(player);
        long warmup = data.transformed() ? RiggingTransformRules.hotSwapWarmupTicks() : 0L;
        var previewFit = data.transformed() ? RiggingStatsSnapshot.evaluatePreview(core).fitReport() : null;
        for (StagedSlot item : staged) {
            if (item.region() == RiggingRegion.WEAPONS) {
                data.bumpWeaponSlotRevision(item.slotIndex());
                data.pendingSalvoShots().removeIf(shot -> shot.slotIndex() == item.slotIndex());
            }
            if (data.transformed()) {
                data.clearPendingRepair(item.region(), item.slotIndex());
                scheduleRepairedSlotTimers(data, item.region(), item.slotIndex(), item.repaired(), now, warmup, previewFit);
            } else {
                data.markPendingRepair(item.region(), item.slotIndex());
            }
        }
        refreshEffectiveState(player);
        return true;
    }

    private static void scheduleRepairedSlotTimers(PlayerRiggingData data, RiggingRegion region, int slot,
                                                   ItemStack stack, long now, long warmup,
                                                   @Nullable com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.FitReport fitReport) {
        long warmupEnd = warmup > 0L ? now + warmup : 0L;
        if (warmupEnd > 0L) {
            data.setWarmupEndTick(region, slot, warmupEnd);
        }
        var specOpt = EquipmentRules.definition(stack)
                .flatMap(def -> com.lex0v0.piranport.domain.combat.WeaponCombatCatalog.find(def.id()));
        if (specOpt.isEmpty()) {
            data.recordRepairSchedule(region, slot, warmupEnd, 0L, 0);
            return;
        }
        var spec = specOpt.get();
        if (region == RiggingRegion.WEAPONS && (spec.isMainGun() || spec.isDepthCharge() || spec.isTorpedo())) {
            double mult = fitReport != null ? fitReport.weaponReloadMultiplier(slot, spec.isMainGun()) : 1.0;
            int effectiveReload = Math.max(1, (int) Math.round(spec.reloadTicks() * mult));
            long reloadEnd = now + warmup + effectiveReload;
            data.setWeaponReload(slot, reloadEnd, effectiveReload);
            data.recordRepairSchedule(region, slot, warmupEnd, reloadEnd, effectiveReload);
        } else if (region == RiggingRegion.EQUIPMENT && spec.isSecondary()) {
            int reload = Math.max(1, spec.reloadTicks());
            long reloadEnd = now + warmup + reload;
            data.setSecondaryReload(slot, reloadEnd, reload);
            data.recordRepairSchedule(region, slot, warmupEnd, reloadEnd, reload);
        } else {
            data.recordRepairSchedule(region, slot, warmupEnd, 0L, 0);
        }
    }

    // 进入变身时：（1）兑现未变身期间维修在装件所挂起的预热与装弹；（2）恢复退变身前尚未到期的维修预热/装弹计时，防反复退变身跳过维修装填。
    static void applyPendingRepairTimersOnTransform(PlayerRiggingData data, long now) {
        ItemStack core = data.internalCore();
        if (core.isEmpty()) {
            data.clearAllPendingRepairs();
            data.clearAllRepairSchedules();
            return;
        }
        int weaponMask = data.pendingRepairWeaponMask();
        int equipMask = data.pendingRepairEquipmentMask();
        data.clearAllPendingRepairs();

        long warmup = RiggingTransformRules.hotSwapWarmupTicks();
        var fitReport = (weaponMask != 0 || equipMask != 0) ? RiggingStatsSnapshot.evaluatePreview(core).fitReport() : null;
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        for (int i = 0; i < Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots()); i++) {
            ItemStack stack = weaponInv.getStackInSlot(i);
            if ((weaponMask & (1 << i)) != 0) {
                if (!stack.isEmpty() && EquipmentRules.operational(stack)) {
                    scheduleRepairedSlotTimers(data, RiggingRegion.WEAPONS, i, stack, now, warmup, fitReport);
                } else {
                    data.clearRepairScheduleSlot(RiggingRegion.WEAPONS, i);
                }
                continue;
            }
            restoreIncompleteRepairSlot(data, RiggingRegion.WEAPONS, i, stack, now);
        }
        var equipInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        for (int i = 0; i < Math.min(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS, equipInv.getSlots()); i++) {
            ItemStack stack = equipInv.getStackInSlot(i);
            if ((equipMask & (1 << i)) != 0) {
                if (!stack.isEmpty() && EquipmentRules.operational(stack)) {
                    scheduleRepairedSlotTimers(data, RiggingRegion.EQUIPMENT, i, stack, now, warmup, fitReport);
                } else {
                    data.clearRepairScheduleSlot(RiggingRegion.EQUIPMENT, i);
                }
                continue;
            }
            restoreIncompleteRepairSlot(data, RiggingRegion.EQUIPMENT, i, stack, now);
        }
    }

    private static void restoreIncompleteRepairSlot(PlayerRiggingData data, RiggingRegion region, int slot, ItemStack stack, long now) {
        long wEnd = data.repairWarmupEndTick(region, slot);
        long rEnd = data.repairReloadEndTick(region, slot);
        if ((wEnd <= now && rEnd <= now) || stack.isEmpty() || !EquipmentRules.operational(stack)) {
            if (wEnd != 0L || rEnd != 0L) {
                data.clearRepairScheduleSlot(region, slot);
            }
            return;
        }
        if (wEnd > now && wEnd > data.warmupEndTick(region, slot)) {
            data.setWarmupEndTick(region, slot, wEnd);
        }
        if (rEnd > now) {
            int dur = data.repairReloadDurationTicks(region, slot);
            int safeDur = dur > 0 ? dur : (int) Math.max(1L, Math.min(Integer.MAX_VALUE, rEnd - now));
            if (region == RiggingRegion.WEAPONS && rEnd > data.weaponReloadEndTick(slot)) {
                data.setWeaponReload(slot, rEnd, safeDur);
            } else if (region == RiggingRegion.EQUIPMENT && rEnd > data.secondaryReloadEndTick(slot)) {
                data.setSecondaryReload(slot, rEnd, safeDur);
            }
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

    // 服务端单一事务：原子交换背包槽与舰装核心槽；发包与日志置于事务外，异常时无条件双端还原。
    public static boolean swapCoreWithInventorySlot(ServerPlayer player, int inventorySlot) {
        if (!isEligiblePlayer(player)) return false;
        var inventory = player.getInventory();
        if (inventorySlot < 0 || inventorySlot >= inventory.getContainerSize()) return false;
        ItemStack sourceSnapshot = inventory.getItem(inventorySlot).copy();
        boolean hadAttachment = hasData(player);
        PlayerRiggingData current = currentOrEmpty(player);
        if (sourceSnapshot.isEmpty() && !current.hasCore()) return true;
        if (!sourceSnapshot.isEmpty() && !canInsertCore(sourceSnapshot)) return false;
        if (!accessPolicy.canReplaceOrExtractCore(player, current)) return false;

        ItemStack prevCore = current.coreCopy();
        boolean prevTransformed = current.transformed();
        boolean prevFireControl = current.fireControlActive();
        long prevCooldown = current.cooldownEndTick();
        float prevSavedHealth = current.savedHealth();

        ItemStack takenSource = sourceSnapshot.isEmpty() ? ItemStack.EMPTY : inventory.removeItem(inventorySlot, 1);
        if (!sourceSnapshot.isEmpty() && !canInsertCore(takenSource)) {
            inventory.setItem(inventorySlot, sourceSnapshot);
            return false;
        }
        String action;
        try {
            PlayerRiggingData data = dataForWrite(player);
            ItemStack previous = data.internalCore();
            action = takenSource.isEmpty() ? "extract_to_slot" : previous.isEmpty() ? "equip_from_slot" : "swap_slot";
            data.setCore(takenSource);
            if (!data.hasCore()) {
                data.setTransformed(false);
                data.setFireControlActive(false);
                accessPolicy.syncTransientAttributes(player, data);
            }
            inventory.setItem(inventorySlot, previous);
            inventory.setChanged();
            player.setData(ModAttachments.PLAYER_RIGGING, data);
        } catch (RuntimeException error) {
            inventory.setItem(inventorySlot, sourceSnapshot);
            inventory.setChanged();
            rollbackAttachment(player, hadAttachment, prevCore, prevTransformed, prevFireControl, prevCooldown, prevSavedHealth);
            throw error;
        }
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_SLOT, "player", player.getUUID(), "action", action, "slot", inventorySlot);
        return true;
    }

    // 服务端单一事务：原子交换菜单光标携带物与舰装核心槽；发包与日志置于事务外，异常时无条件双端还原。
    public static boolean swapCoreWithCarried(ServerPlayer player, AbstractContainerMenu menu) {
        if (!isEligiblePlayer(player) || menu == null || player.containerMenu != menu) return false;
        ItemStack carriedSnapshot = menu.getCarried().copy();
        boolean hadAttachment = hasData(player);
        PlayerRiggingData current = currentOrEmpty(player);
        if (carriedSnapshot.isEmpty() && !current.hasCore()) return true;
        if (!carriedSnapshot.isEmpty() && !canInsertCore(carriedSnapshot)) return false;
        if (!accessPolicy.canReplaceOrExtractCore(player, current)) return false;

        ItemStack prevCore = current.coreCopy();
        boolean prevTransformed = current.transformed();
        boolean prevFireControl = current.fireControlActive();
        long prevCooldown = current.cooldownEndTick();
        float prevSavedHealth = current.savedHealth();

        ItemStack takenCarried = carriedSnapshot.isEmpty() ? ItemStack.EMPTY : carriedSnapshot.copyWithCount(1);
        menu.setCarried(ItemStack.EMPTY);
        String action;
        try {
            PlayerRiggingData data = dataForWrite(player);
            ItemStack previous = data.internalCore();
            action = takenCarried.isEmpty() ? "extract_to_carried" : previous.isEmpty() ? "equip_from_carried" : "swap_carried";
            data.setCore(takenCarried);
            if (!data.hasCore()) {
                data.setTransformed(false);
                data.setFireControlActive(false);
                accessPolicy.syncTransientAttributes(player, data);
            }
            menu.setCarried(previous);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
        } catch (RuntimeException error) {
            menu.setCarried(carriedSnapshot);
            rollbackAttachment(player, hadAttachment, prevCore, prevTransformed, prevFireControl, prevCooldown, prevSavedHealth);
            throw error;
        }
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
        boolean changed = data.transformed() || data.fireControlActive() || data.savedHealth() > 0.0F;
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
        data.clearPendingRepair(region, slot);
        data.clearRepairScheduleSlot(region, slot);
        if (region == RiggingRegion.WEAPONS) {
            data.bumpWeaponSlotRevision(slot);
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
            if (notifyClients) PlayerRiggingNetworking.syncSelfThrottled(player);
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
            if (notifyClients) PlayerRiggingNetworking.syncSelfThrottled(player);
        }
        return drained;
    }

    // 双端事务完全提交后的延迟通知入口，防止发包在第二端提交前中断造成半提交。
    public static void notifyAfterRegionChange(ServerPlayer player, RiggingRegion region) {
        if (!isEligiblePlayer(player) || player.level().isClientSide) return;
        if (region == RiggingRegion.WEAPONS && hasData(player)) {
            player.getData(ModAttachments.PLAYER_RIGGING).bumpAllWeaponSlotRevisions();
        }
        PlayerRiggingNetworking.syncSelfImmediate(player);
        if (region == RiggingRegion.WEAPONS) {
            PlayerRiggingNetworking.syncAppearanceToTracking(player);
        }
    }

    public static void notifyAfterFuelChange(ServerPlayer player) {
        if (!isEligiblePlayer(player) || player.level().isClientSide) return;
        PlayerRiggingNetworking.syncSelfThrottled(player);
    }

    // 受控抽油（按流体）：槽内异常核心与策略禁止抽油均在此硬性拦截。
    public static FluidStack drainFuel(ServerPlayer player, FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty() || action == null || !hasValidCore(player)) return FluidStack.EMPTY;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!accessPolicy.canDrainFuel(player, data)) return FluidStack.EMPTY;
        FluidStack drained = RiggingCoreRules.fuel(data.internalCore()).drain(resource.copy(), action);
        if (action.execute() && !drained.isEmpty()) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfThrottled(player);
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
        if (transformed && player.isAlive()) data.setSavedHealth(player.getHealth());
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

    // 变身期间同步更新内存血量快照（零发包、零主动写盘），仅用于登录读档时恢复被原版先截断的血量。
    public static void snapshotTransformedHealth(ServerPlayer player) {
        if (!hasData(player) || !player.isAlive()) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (data.transformed()) data.setSavedHealth(player.getHealth());
    }

    // 统一核验：仅在读档或末地克隆（restoreClampedHealth=true）时恢复被原版截断的血量，普通跨维度严格保留当前真实血量。
    public static void reconcilePlayerState(ServerPlayer player, boolean forceClearFireControl, boolean syncClients,
                                            boolean restoreClampedHealth, float preferredHealth) {
        if (!isEligiblePlayer(player)) return;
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
        float restoreCandidate = restoreClampedHealth ? (preferredHealth > 0.0F ? preferredHealth : data.savedHealth()) : PlayerRiggingData.NO_SAVED_HEALTH;
        if (data.transformed() && (!meetsHardTransformRequirements(player, data) || !accessPolicy.canRestoreTransformed(player, data))) {
            data.setTransformed(false);
            ModLog.debug(ModLog.Event.PLAYER_RIGGING_STATE, "player", player.getUUID(), "transformed", false, "reason", "reconcile_invalid");
        }
        if (data.transformed()) {
            data.setActiveCoreShipId(RiggingCoreRules.definition(data.internalCore()).map(ShipDefinition::id).orElse(null));
            // 保持变身重登或切维核验时，将持久化中尚未到期的维修预热与装填计时同步恢复到实际战斗槽。
            applyPendingRepairTimersOnTransform(data, now);
        }
        accessPolicy.syncTransientAttributes(player, data);
        if (restoreClampedHealth && data.transformed() && player.isAlive() && Float.isFinite(restoreCandidate) && restoreCandidate > player.getHealth()) {
            player.setHealth(Math.min(restoreCandidate, player.getMaxHealth()));
        }
        if (data.transformed() && player.isAlive()) data.setSavedHealth(player.getHealth());
        commit(player, data, syncClients, syncClients);
    }

    public static void reconcilePlayerState(ServerPlayer player, boolean forceClearFireControl, boolean syncClients) {
        reconcilePlayerState(player, forceClearFireControl, syncClients, false, PlayerRiggingData.NO_SAVED_HEALTH);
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
        dst.copyDamageControlRegenFrom(src);
        dst.setSavedTruncatedHealthBonus(src.savedTruncatedHealthBonus());
        dst.setLastCombatHurtTick(src.lastCombatHurtTick());
        if (dst.transformed()) {
            dst.copyTransformRegenFrom(src);
            dst.copyActiveReloadsFrom(src, now);
        }
        dst.setPendingRepairMasks(src.pendingRepairWeaponMask(), src.pendingRepairEquipmentMask());
        dst.copyActiveRepairSchedulesFrom(src, now);
        dst.setDiveTicksRemaining(src.diveTicksRemainingRaw());
        dst.setDiveLastUpdateTick(src.diveLastUpdateTick());
        dst.setSelectedTorpedoType(src.selectedTorpedoType());
        dst.setFloodingAppliedTick(src.floodingAppliedTick());
        if (src.stealthBrokenEndTick() > now) {
            dst.setStealthBrokenEndTick(src.stealthBrokenEndTick());
        }
        next.setData(ModAttachments.PLAYER_RIGGING, dst);
    }

    // 固定 ID 瞬态属性修饰符：先移除再按状态添加，保证重连幂等且卸载模组不残留原版属性。
    public static void applyTransientModifiers(ServerPlayer player, boolean active, double healthBonus, double armorBonus) {
        applyTransientModifiers(player, active, healthBonus, armorBonus, 0.0);
    }

    public static void applyTransientModifiers(ServerPlayer player, boolean active, double healthBonus,
                                               double armorBonus, double armorToughnessBonus) {
        if (!isEligiblePlayer(player)) return;
        updateTransientModifier(player.getAttribute(Attributes.MAX_HEALTH), HEALTH_MODIFIER_ID, active ? healthBonus : 0.0);
        updateTransientModifier(player.getAttribute(Attributes.ARMOR), ARMOR_MODIFIER_ID, active ? armorBonus : 0.0);
        updateTransientModifier(player.getAttribute(Attributes.ARMOR_TOUGHNESS), ARMOR_TOUGHNESS_MODIFIER_ID, active ? armorToughnessBonus : 0.0);
        if (!active) {
            updateSurfaceStepHeight(player, false);
        }
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    // 变身水面浮航动态跨阶修饰符（+0.5 合计 1.1 格，仅在状态边沿增删，避免每 tick 触发属性脏同步）。
    public static void updateSurfaceStepHeight(ServerPlayer player, boolean active) {
        if (!isEligiblePlayer(player)) return;
        AttributeInstance stepAttr = player.getAttribute(Attributes.STEP_HEIGHT);
        if (stepAttr == null) return;
        boolean has = stepAttr.hasModifier(SURFACE_STEP_HEIGHT_MODIFIER_ID);
        if (active && !has) {
            stepAttr.addTransientModifier(new AttributeModifier(
                    SURFACE_STEP_HEIGHT_MODIFIER_ID, SURFACE_STEP_HEIGHT_BONUS, AttributeModifier.Operation.ADD_VALUE));
        } else if (!active && has) {
            stepAttr.removeModifier(SURFACE_STEP_HEIGHT_MODIFIER_ID);
        }
    }

    private static void updateTransientModifier(AttributeInstance attribute, ResourceLocation id, double amount) {
        if (attribute == null) return;
        attribute.removeModifier(id);
        if (amount != 0.0 && Double.isFinite(amount)) {
            attribute.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void rollbackAttachment(ServerPlayer player, boolean hadAttachment, ItemStack prevCore,
                                           boolean prevTransformed, boolean prevFireControl, long prevCooldown,
                                           float prevSavedHealth) {
        if (!hadAttachment) {
            player.removeData(ModAttachments.PLAYER_RIGGING);
            return;
        }
        PlayerRiggingData restored = PlayerRiggingData.empty();
        restored.setCore(prevCore);
        restored.setTransformed(prevTransformed);
        restored.setFireControlActive(prevFireControl);
        restored.setCooldownEndTick(prevCooldown);
        restored.setSavedHealth(prevSavedHealth);
        player.setData(ModAttachments.PLAYER_RIGGING, restored);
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
