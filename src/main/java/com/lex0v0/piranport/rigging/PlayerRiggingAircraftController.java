package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.Nullable;

// 舰载机放飞、在空改派、模式切换、V/Shift+V 召回与单切面幂等安全清算总控。
public final class PlayerRiggingAircraftController {
    private PlayerRiggingAircraftController() {}

    // 射控态飞机槽点击分发：未放飞则起飞锁槽，已在空则按机型规则执行在空实时改派。
    public static boolean handleAircraftSlotClick(ServerPlayer player, PlayerRiggingData data, int slot,
                                                  boolean freeAim, long now) {
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        if (slot < 0 || slot >= weaponInv.getSlots()) return false;
        ItemStack stack = weaponInv.getStackInSlot(slot);
        var defOpt = EquipmentRules.definition(stack);
        if (defOpt.isEmpty()) return false;
        var specOpt = AircraftCombatCatalog.find(defOpt.get().id());
        if (specOpt.isEmpty()) return false;
        AircraftCombatSpec spec = specOpt.get();

        // 已在空飞机槽（零新键位分流）：Alt+左键 100% 召回全部；左键在空攻击机且锁定了不同新敌舰时实时改派，否则单槽召回。
        if (data.hasActiveSortie(slot)) {
            if (!freeAim && spec.role().isAttackWave()) {
                UUID entId = data.activeSortieEntityUuid(slot);
                if (entId != null && player.serverLevel().getEntity(entId) instanceof NavalAircraftEntity plane
                        && !plane.isTerminated() && !plane.isReturningToBase()) {
                    Entity newTarget = findLockedAttackTargetSilent(player, data, spec);
                    if (newTarget != null && !newTarget.getUUID().equals(plane.targetUuid())
                            && plane.reassignAttackTarget(newTarget)) {
                        syncAircraftProgress(player, plane);
                        PlayerRiggingNetworking.syncSelfImmediate(player);
                        player.displayClientMessage(Component.translatable("message.piranport.aircraft.reassigned"), true);
                        return true;
                    }
                }
            }
            return recallAircraft(player, freeAim, slot);
        }

        // 未放飞状态：Alt+左键仅彩云允许望天空/岛礁定点放飞，其余三型飞机不走定点自由放飞。
        if (freeAim && spec.role() != AircraftRole.RECONNAISSANCE) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.free_aim_disabled"), true);
            return false;
        }

        if (!EquipmentRules.operational(stack)) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.damaged"), true);
            return false;
        }
        if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.warming_up"), true);
            return false;
        }
        if (data.weaponReloadEndTick(slot) > now) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.rearming"), true);
            return false;
        }

        boolean creative = player.isCreative();
        int planeFuel = creative ? Math.max(AircraftCombatSpec.FUEL_CAPACITY_MB, EquipmentRules.fuelCapacity(stack))
                : EquipmentRules.fuel(stack).getFluid().getAmount();
        if (!creative && planeFuel < AircraftCombatSpec.MIN_LAUNCH_FUEL_MB) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.insufficient_fuel",
                    planeFuel, AircraftCombatSpec.MIN_LAUNCH_FUEL_MB), true);
            return false;
        }

        AircraftTacticalMode mode = spec.role() == AircraftRole.FIGHTER
                ? data.aircraftTacticalMode(slot) : AircraftTacticalMode.CAP;

        Entity lockedTarget = null;
        Vec3 reconStation = null;
        if (spec.role() == AircraftRole.FIGHTER && mode == AircraftTacticalMode.STRAFE) {
            lockedTarget = resolveValidStrafeTarget(player, data);
            if (lockedTarget == null) return false;
        } else if (spec.role().isAttackWave()) {
            lockedTarget = resolveValidAttackTarget(player, data, spec);
            if (lockedTarget == null) return false;
        } else if (spec.role() == AircraftRole.RECONNAISSANCE) {
            if (freeAim) {
                reconStation = computeReconSkyStation(player);
            } else {
                lockedTarget = resolveValidOptionalReconTarget(player, data);
            }
        }

        int loadedAmmo = 0;
        if (spec.requiresAmmo()) {
            if (creative) {
                loadedAmmo = spec.maxSortieAmmo();
            } else {
                int avail = PlayerRiggingCombatController.countAmmo(core, spec.ammoType());
                if (avail < spec.minSortieAmmo()) {
                    player.displayClientMessage(Component.translatable("message.piranport.combat.no_ammo"), true);
                    return false;
                }
                loadedAmmo = Math.min(avail, spec.maxSortieAmmo());
                PlayerRiggingCombatController.consumeAmmo(core, spec.ammoType(), loadedAmmo);
            }
        }

        var fitReport = data.effectiveSnapshot(now).fitReport();
        boolean unfit = fitReport.isWeaponUnfit(slot);
        float dispMult = fitReport.weaponDispersionMultiplier(slot);
        ServerLevel level = player.serverLevel();
        var takeoffPose = MuzzleResolver.resolveAircraftTakeoff(
                player, RiggingCoreRules.definition(core).orElse(null), slot, 1.0F);
        NavalAircraftEntity plane = NavalAircraftEntity.createPlayerAircraft(
                level, player, slot, spec, mode, loadedAmmo, planeFuel, unfit, dispMult, lockedTarget, reconStation, takeoffPose);
        if (!level.addFreshEntity(plane)) {
            // 实体生成失败时退回已预扣弹药。
            if (!creative && loadedAmmo > 0 && spec.ammoType() != null) {
                refundAmmoToPlayer(player, data, spec.ammoType(), loadedAmmo);
            }
            return false;
        }

        var record = new PlayerRiggingData.ActiveSortieRecord(
                slot, spec.equipmentId(), mode, Optional.ofNullable(spec.ammoType()),
                loadedAmmo, spec.maxBattleHp(), spec.maxBattleHp(), 0L, planeFuel, creative);
        data.putActiveSortie(record, plane.getUUID(), plane.flightState());
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                com.lex0v0.piranport.registry.ModSounds.AIRCRAFT_LAUNCH.get(), SoundSource.PLAYERS, 0.85F, 1.0F);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(),
                "action", "aircraft_launch", "slot", slot, "aircraft", spec.equipmentId(),
                "mode", mode, "ammo", loadedAmmo, "fuel", planeFuel);
        return true;
    }

    public static boolean cycleFighterTacticalMode(ServerPlayer player, PlayerRiggingData data, int slot) {
        AircraftTacticalMode next = data.aircraftTacticalMode(slot).next();
        return setFighterTacticalMode(player, data, slot, next);
    }

    // Tab 战术轮盘一步直设鬼怪战术模式：若在空选 STRAFE 且已有有效扫射锁定，立即执行俯冲扫射；选 CAP/ESCORT 则立即切态。
    public static boolean setFighterTacticalMode(ServerPlayer player, PlayerRiggingData data, int slot,
                                                 AircraftTacticalMode targetMode) {
        if (targetMode == null) return false;
        var weapons = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        if (slot < 0 || slot >= weapons.getSlots()) return false;
        ItemStack stack = weapons.getStackInSlot(slot);
        var specOpt = EquipmentRules.definition(stack).flatMap(def -> AircraftCombatCatalog.find(def.id()));
        if (specOpt.isEmpty() || specOpt.get().role() != AircraftRole.FIGHTER) {
            return false;
        }
        data.setAircraftTacticalMode(slot, targetMode);
        UUID entId = data.activeSortieEntityUuid(slot);
        if (entId != null && player.serverLevel().getEntity(entId) instanceof NavalAircraftEntity plane
                && !plane.isTerminated() && !plane.isReturningToBase()) {
            if (targetMode == AircraftTacticalMode.STRAFE) {
                Entity strafeTarget = resolveValidStrafeTarget(player, data);
                if (strafeTarget != null) {
                    plane.reassignFighterOrder(AircraftTacticalMode.STRAFE, strafeTarget);
                }
            } else {
                plane.reassignFighterOrder(targetMode, null);
            }
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.aircraft.mode_switched",
                Component.translatable(targetMode.translationKey())), true);
        return true;
    }

    // V / Shift+V 召回（在任意变身态且无 GUI 打开时生效；非在空槽位静音幂等无副作用）。
    public static boolean recallAircraft(ServerPlayer player, boolean recallAll, int expectedSlot) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()
                || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore() || !data.hasAnyActiveSortie()) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        boolean recalledAny = false;
        if (recallAll) {
            for (int slot = 0; slot < PlayerRiggingData.WEAPON_WARMUP_SLOTS; slot++) {
                recalledAny |= triggerSlotRtb(player, data, level, slot);
            }
        } else {
            int slot = expectedSlot >= 0 && expectedSlot < PlayerRiggingData.WEAPON_WARMUP_SLOTS
                    ? expectedSlot : data.selectedWeaponSlot();
            recalledAny = triggerSlotRtb(player, data, level, slot);
        }
        if (recalledAny) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            player.displayClientMessage(Component.translatable(recallAll
                    ? "message.piranport.aircraft.recall_all"
                    : "message.piranport.aircraft.recall_single"), true);
        }
        return recalledAny;
    }

    private static boolean triggerSlotRtb(ServerPlayer player, PlayerRiggingData data, ServerLevel level, int slot) {
        if (!data.hasActiveSortie(slot)) return false;
        UUID entId = data.activeSortieEntityUuid(slot);
        if (entId != null && level.getEntity(entId) instanceof NavalAircraftEntity plane && !plane.isTerminated()) {
            if (plane.isReturningToBase()) return false;
            plane.commandRtb();
            syncAircraftProgress(player, plane);
            return true;
        }
        // 记录在但实体失联：按安全清算立即回收解锁。
        settleSortie(player, data, slot, PlayerRiggingRules.overworldGameTime(player), false, true);
        return true;
    }

    // 每 tick 在空巡检：监测残留无实体账本并自动安全清算，避免卡槽死锁。
    public static void serverTickPlayerAircraft(ServerPlayer player, PlayerRiggingData data, long now) {
        if (!data.hasAnyActiveSortie()) return;
        ServerLevel level = player.serverLevel();
        for (int slot : List.copyOf(data.activeSortiesView().keySet())) {
            UUID entId = data.activeSortieEntityUuid(slot);
            Entity ent = entId != null ? level.getEntity(entId) : null;
            if (!(ent instanceof NavalAircraftEntity plane) || plane.isTerminated()) {
                settleSortie(player, data, slot, now, false, true);
            }
        }
    }

    public static void syncAircraftProgress(ServerPlayer player, NavalAircraftEntity plane) {
        if (!PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.hasActiveSortie(plane.sourceSlot())) return;
        data.updateActiveSortieProgress(
                plane.sourceSlot(),
                plane.remainingAmmo(),
                plane.battleHp(),
                plane.lastDamagedTick(),
                plane.fuelMb(),
                plane.flightState(),
                plane.tacticalMode());
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfThrottled(player);
    }

    public static void onAircraftEntityTerminated(ServerPlayer player, NavalAircraftEntity plane,
                                                  NavalAircraftEntity.TerminationCause cause) {
        if (!PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int slot = plane.sourceSlot();
        if (!data.hasActiveSortie(slot)) return;
        // 先同步终态账本（包含最新余弹、剩余血量与余油）。
        data.updateActiveSortieProgress(slot, plane.remainingAmmo(), plane.battleHp(),
                plane.lastDamagedTick(), plane.fuelMb(), AircraftFlightState.IDLE, plane.tacticalMode());
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean shotDown = cause == NavalAircraftEntity.TerminationCause.SHOT_DOWN
                || cause == NavalAircraftEntity.TerminationCause.OUT_OF_FUEL;
        boolean boundary = cause == NavalAircraftEntity.TerminationCause.RECALLED_BOUNDARY
                || cause == NavalAircraftEntity.TerminationCause.OWNER_INVALID;
        settleSortie(player, data, slot, now, shotDown, boundary);
        if (cause == NavalAircraftEntity.TerminationCause.SHOT_DOWN) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.shot_down"), true);
        } else if (cause == NavalAircraftEntity.TerminationCause.OUT_OF_FUEL) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.out_of_fuel_lost"), true);
        }
    }

    // 统一边界幂等清算入口：退变身 / 跨维 / 登出 / 真死亡核心掉落前 / 登录发现孤儿账本均走此唯一切面。
    public static void settleAllSortiesOnBoundary(ServerPlayer player, String reason) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.hasAnyActiveSortie()) return;
        long now = PlayerRiggingRules.overworldGameTime(player);
        ServerLevel level = player.serverLevel();
        for (int slot : List.copyOf(data.activeSortiesView().keySet())) {
            UUID entId = data.activeSortieEntityUuid(slot);
            if (entId != null && level.getEntity(entId) instanceof NavalAircraftEntity plane && !plane.isTerminated()) {
                data.updateActiveSortieProgress(slot, plane.remainingAmmo(), plane.battleHp(),
                        plane.lastDamagedTick(), plane.fuelMb(), AircraftFlightState.IDLE, plane.tacticalMode());
                plane.discard();
            }
            settleSortie(player, data, slot, now, false, true);
        }
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_LIFECYCLE, "player", player.getUUID(),
                "action", "settle_all_aircraft_sorties", "reason", reason);
    }

    // 单一切面幂等安全清算：写回油量、扣耐久、退弹（弹药库→舰仓→脚下）、设整备冷却并解锁。
    public static void settleSortie(ServerPlayer player, PlayerRiggingData data, int slot,
                                    long now, boolean forceShotDownPenalty, boolean isBoundaryDisconnect) {
        PlayerRiggingData.ActiveSortieRecord rec = data.removeActiveSortie(slot);
        if (rec == null) return;

        boolean combatDisconnectPenalty = isBoundaryDisconnect
                && rec.lastDamagedTick() > 0L
                && now - rec.lastDamagedTick() <= AircraftBallisticsMath.COMBAT_DISCONNECT_PENALTY_TICKS;
        boolean applyShotDown = forceShotDownPenalty || combatDisconnectPenalty;

        boolean creativeFree = rec.creativeFree();
        ItemStack core = data.internalCore();
        if (!core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID) {
            var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
            if (slot >= 0 && slot < weaponInv.getSlots()) {
                ItemStack planeStack = weaponInv.getStackInSlot(slot).copy();
                if (!planeStack.isEmpty() && EquipmentRules.isAircraft(planeStack)) {
                    if (!creativeFree) {
                        // 同步飞机油箱当前余油（油尽迫降置 0）。
                        int finalFuel = forceShotDownPenalty && rec.remainingFuelMb() <= 0 ? 0 : rec.remainingFuelMb();
                        syncPlaneStackFuel(planeStack, finalFuel);
                        int maxDamage = planeStack.getMaxDamage();
                        int loss = applyShotDown
                                ? AircraftBallisticsMath.computeShotDownDurabilityLoss(maxDamage)
                                : AircraftBallisticsMath.computeRtbDurabilityLoss(rec.remainingBattleHp(), rec.maxBattleHp(), maxDamage);
                        EquipmentRules.damage(planeStack, loss);
                        if (planeStack.isEmpty() || weaponInv.isItemValid(slot, planeStack)) {
                            weaponInv.setStackInSlot(slot, planeStack);
                        }
                    }
                    // 返航整备冷却（100t；不适配软惩罚 135t，轻装上阵减半 118t；航空压制护航/中继 -30%）。
                    if (data.transformed()) {
                        var fit = data.effectiveSnapshot(now).fitReport();
                        var airSpecOpt = AircraftCombatCatalog.find(rec.equipmentId());
                        int baseTurnaround = airSpecOpt
                                .map(AircraftCombatSpec::turnAroundCooldownTicks)
                                .orElse(AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS);
                        boolean lightEquip = RiggingCoreRules.hasActiveTactic(
                                core, com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT);
                        int cd = fit.isWeaponUnfit(slot)
                                ? (int) Math.round(baseTurnaround * (lightEquip
                                        ? Math.clamp(CoreTacticRuntime.tacticEffect(
                                                com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT,
                                                "unfit_reload_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT), 1.0, 2.5)
                                        : com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER))
                                : baseTurnaround;
                        double readyBonus = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier
                                .bonusesFor(player).effectValue("aircraft_ready_cooldown");
                        double tacticMult = 1.0;
                        if (airSpecOpt.isPresent()) {
                            var role = airSpecOpt.get().role();
                            if ((role == com.lex0v0.piranport.domain.combat.AircraftRole.BOMBER
                                    || role == com.lex0v0.piranport.domain.combat.AircraftRole.TORPEDO_BOMBER)
                                    && CoreTacticRuntime.hasAirSupremacySupport(player, data)) {
                                tacticMult = Math.clamp(CoreTacticRuntime.tacticEffect(
                                        com.lex0v0.piranport.domain.rigging.CoreTacticMath.AIR_SUPREMACY,
                                        "turnaround_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.AIR_SUPREMACY_TURNAROUND_MULT), 0.25, 1.5);
                            }
                        }
                        var rationReload = player.getEffect(com.lex0v0.piranport.registry.ModMobEffects.RATION_RELOAD);
                        double rationMult = rationReload != null
                                ? com.lex0v0.piranport.content.effect.NavalRationMobEffect
                                        .reloadMultiplier(rationReload.getAmplifier())
                                : 1.0;
                        cd = Math.max(10, (int) Math.round(cd * (1.0 + readyBonus) * tacticMult * rationMult));
                        data.setWeaponReload(slot, now + cd, cd);
                    }
                }
            }
        }

        // 未被击落且未触发战斗 10s 内异常离场惩罚时，按起飞实付来源退弹（创造免费起飞绝不写入真实库存）。
        if (!creativeFree && !applyShotDown && rec.remainingAmmoCount() > 0 && rec.ammoType().isPresent()) {
            refundAmmoToPlayer(player, data, rec.ammoType().get(), rec.remainingAmmoCount());
        }

        data.invalidateSnapshot();
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
    }

    private static void syncPlaneStackFuel(ItemStack planeStack, int targetFuelMb) {
        var tank = EquipmentRules.fuel(planeStack);
        int current = tank.getFluid().getAmount();
        int desired = Math.clamp(targetFuelMb, 0, Math.max(0, EquipmentRules.fuelCapacity(planeStack)));
        if (current > desired) {
            tank.drain(current - desired, FluidAction.EXECUTE);
        } else if (desired > current) {
            tank.fill(new FluidStack(ModFluids.FUEL_OIL.get(), desired - current), FluidAction.EXECUTE);
        }
    }

    // 三级安全退弹：核心弹药库 → 核心舰仓 → 玩家脚下掉落（永不丢弹）。
    public static void refundAmmoToPlayer(ServerPlayer player, PlayerRiggingData data, AmmunitionType ammoType, int count) {
        if (ammoType == null || count <= 0) return;
        Item ammoItem = PlayerRiggingCombatController.ammoItemFor(ammoType);
        if (ammoItem == null) return;
        int remaining = count;
        ItemStack core = data.internalCore();
        if (!core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID) {
            remaining = insertIntoRegion(core, RiggingRegion.AMMUNITION, ammoItem, remaining);
            if (remaining > 0) {
                remaining = insertIntoRegion(core, RiggingRegion.CARGO, ammoItem, remaining);
            }
        }
        while (remaining > 0) {
            int dropCount = Math.min(remaining, ammoItem.getDefaultMaxStackSize());
            ItemStack dropStack = new ItemStack(ammoItem, dropCount);
            ItemEntity entity = new ItemEntity(player.level(), player.getX(), player.getY() + 0.25, player.getZ(), dropStack);
            entity.setNoPickUpDelay();
            player.level().addFreshEntity(entity);
            remaining -= dropCount;
        }
    }

    private static int insertIntoRegion(ItemStack core, RiggingRegion region, Item item, int amount) {
        var inv = RiggingCoreRules.inventory(core, region);
        int left = amount;
        for (int i = 0; i < inv.getSlots() && left > 0; i++) {
            ItemStack toInsert = new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize()));
            ItemStack remainder = inv.insertItem(i, toInsert, false);
            left -= (toInsert.getCount() - remainder.getCount());
        }
        return left;
    }

    private static @Nullable Entity resolveValidStrafeTarget(ServerPlayer player, PlayerRiggingData data) {
        if (!data.lockState().hasLock() || !data.lockState().lineOfSightValid()) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.strafe_requires_lock"), true);
            return null;
        }
        Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
        if (!(locked instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.strafe_requires_lock"), true);
            return null;
        }
        if (living.isUnderWater()) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.target_underwater"), true);
            return null;
        }
        if (player.position().distanceTo(living.position()) > AircraftBallisticsMath.STRAFE_MAX_LOCK_RANGE) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.strafe_out_of_range",
                    Math.round(AircraftBallisticsMath.STRAFE_MAX_LOCK_RANGE)), true);
            return null;
        }
        boolean hasLos = FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), living.getBoundingBox().getCenter(), living)
                || SensorContactTracker.hasActiveReconRelayFor(player, living.getUUID());
        if (!hasLos) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.target_occluded"), true);
            return null;
        }
        return living;
    }

    private static @Nullable Entity findLockedAttackTargetSilent(ServerPlayer player, PlayerRiggingData data,
                                                                 AircraftCombatSpec spec) {
        if (!data.lockState().hasLock() || !data.lockState().lineOfSightValid()) return null;
        Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
        if (!(locked instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()
                || NavalCombatDamage.isFriendlyOrImmune(living, player)) {
            return null;
        }
        if (living.isUnderWater() && spec.aswDamageMultiplier() <= 1.001F) return null;
        double maxRange = Math.max(AircraftBallisticsMath.RECON_RELAY_MAX_RANGE, spec.maxOperatingRadius());
        return player.position().distanceTo(living.position()) <= maxRange ? living : null;
    }

    private static @Nullable Entity resolveValidAttackTarget(ServerPlayer player, PlayerRiggingData data,
                                                             AircraftCombatSpec spec) {
        if (!data.lockState().hasLock() || !data.lockState().lineOfSightValid()) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.attack_requires_lock"), true);
            return null;
        }
        Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
        if (!(locked instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()
                || NavalCombatDamage.isFriendlyOrImmune(living, player)) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.attack_requires_lock"), true);
            return null;
        }
        if (living.isUnderWater() && spec.aswDamageMultiplier() <= 1.001F) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.target_underwater"), true);
            return null;
        }
        double maxRange = Math.max(AircraftBallisticsMath.RECON_RELAY_MAX_RANGE, spec.maxOperatingRadius());
        if (player.position().distanceTo(living.position()) > maxRange) {
            player.displayClientMessage(Component.translatable("message.piranport.aircraft.out_of_range",
                    Math.round(maxRange)), true);
            return null;
        }
        return living;
    }

    private static @Nullable Entity resolveValidOptionalReconTarget(ServerPlayer player, PlayerRiggingData data) {
        if (!data.lockState().hasLock()) return null;
        Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
        if (locked instanceof LivingEntity living && living.isAlive()
                && player.position().distanceTo(living.position()) <= AircraftBallisticsMath.RECON_RELAY_MAX_RANGE) {
            return living;
        }
        return null;
    }

    // 彩云 Shift+左键定点哨位：命中 <= 128 格方块取其上 +24 格；瞄准纯天空固定前出 72 格（水面 +24 格）。
    private static Vec3 computeReconSkyStation(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 maxEnd = eye.add(look.scale(AircraftBallisticsMath.RECON_RELAY_MAX_RANGE));
        if (NavalCombatDamage.isSegmentLoaded(level, eye, maxEnd)) {
            HitResult hit = level.clip(new ClipContext(eye, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit instanceof net.minecraft.world.phys.BlockHitResult bhr
                    && hit.getType() == HitResult.Type.BLOCK
                    && !level.getBlockState(bhr.getBlockPos()).is(net.minecraft.world.level.block.Blocks.BARRIER)) {
                Vec3 loc = hit.getLocation();
                return new Vec3(loc.x, loc.y + AircraftBallisticsMath.RECON_ALTITUDE_ABOVE_WATER, loc.z);
            }
        }
        Vec3 flatLook = new Vec3(look.x, 0.0, look.z);
        if (flatLook.lengthSqr() < 1.0E-4) {
            flatLook = new Vec3(0.0, 0.0, 1.0);
        } else {
            flatLook = flatLook.normalize();
        }
        return new Vec3(
                player.getX() + flatLook.x * AircraftBallisticsMath.RECON_DEFAULT_SKY_STATION_RANGE,
                player.getY() + AircraftBallisticsMath.RECON_ALTITUDE_ABOVE_WATER,
                player.getZ() + flatLook.z * AircraftBallisticsMath.RECON_DEFAULT_SKY_STATION_RANGE);
    }
}
