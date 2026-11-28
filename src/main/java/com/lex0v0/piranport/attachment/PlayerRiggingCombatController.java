package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.entity.projectile.DepthChargeEntity;
import com.lex0v0.piranport.entity.projectile.NavalCombatDamage;
import com.lex0v0.piranport.entity.projectile.NavalShellEntity;
import com.lex0v0.piranport.item.AmmunitionItem;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingItemHandler;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.lex0v0.piranport.logging.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 服务端权威火炮/深弹/副炮战斗与火控锁定总控：负责选槽、切弹、齐射错峰、轮射、扣弹、扣耐久与副炮自动近防。
public final class PlayerRiggingCombatController {
    public static final double FREE_AIM_CONVERGENCE_RANGE = 64.0;
    public static final double LOCK_ACQUIRE_CONE_DEG = 10.0;
    public static final int SECONDARY_SCAN_INTERVAL_TICKS = 15;
    public static final double SECONDARY_RANGE = 20.0;
    private static final int SALVO_STAGGER_TICKS = 1;
    private static final Random DISPERSION_RANDOM = new Random();

    private enum ShotOutcome {
        FIRED_FREE_AIM,
        FIRED_FCS_SURFACE,
        FIRED_FCS_UNDERWATER,
        NO_AMMO,
        BLOCKED,
        SKIPPED;

        boolean isFired() {
            return this == FIRED_FREE_AIM || this == FIRED_FCS_SURFACE || this == FIRED_FCS_UNDERWATER;
        }

        boolean usedFcs() {
            return this == FIRED_FCS_SURFACE || this == FIRED_FCS_UNDERWATER;
        }
    }

    private record ReadySecondary(int slot, WeaponCombatSpec spec) {}

    private PlayerRiggingCombatController() {}

    // 按当前有效雷达与声呐实时派生火控传感器档案；未变身或无有效核心时回退光学 48 格基准。
    public static LockSensorProfile sensorProfile(Player player) {
        if (!PlayerRiggingRules.hasData(player)) return LockSensorProfile.OPTICAL_DEFAULT;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return LockSensorProfile.OPTICAL_DEFAULT;
        long now = player instanceof ServerPlayer serverPlayer
                ? PlayerRiggingRules.overworldGameTime(serverPlayer)
                : player.level() != null ? player.level().getGameTime() : 0L;
        return data.effectiveSnapshot(now).sensorProfile();
    }

    // 射控态数字键 1–6 直选可用手动武器槽（若目标槽为空/损坏/非手动武器则拒绝切换）。
    public static boolean selectSlot(ServerPlayer player, int slot) {
        if (!canUseFireControl(player) || slot < 0 || slot >= PlayerRiggingData.WEAPON_WARMUP_SLOTS) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        if (operationalManualSpec(weaponInv, slot) == null) return false;
        if (data.selectedWeaponSlot() == slot) return false;
        data.setSelectedWeaponSlot(slot);
        data.setRippleNextSlot(slot);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        return true;
    }

    // 射控态滚轮切换可用武器槽（自动跳过空槽、损坏槽与鱼雷/导弹/飞机槽）。
    public static boolean stepSelectedSlot(ServerPlayer player, int step) {
        if (!canUseFireControl(player) || step == 0) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        List<Integer> activeSlots = collectActiveManualSlots(data.internalCore());
        if (activeSlots.isEmpty()) return false;
        int current = data.selectedWeaponSlot();
        int idx = activeSlots.indexOf(current);
        int nextIdx;
        if (idx < 0) {
            nextIdx = step > 0 ? 0 : activeSlots.size() - 1;
        } else {
            nextIdx = Math.floorMod(idx + (step > 0 ? 1 : -1), activeSlots.size());
        }
        int nextSlot = activeSlots.get(nextIdx);
        if (nextSlot == current) return false;
        data.setSelectedWeaponSlot(nextSlot);
        data.setRippleNextSlot(nextSlot);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        return true;
    }

    // 切换主炮弹种（HE -> AP -> AA）：立即重置所有有效主炮的装填进度，防临发白嫖切弹。
    public static boolean cycleShellType(ServerPlayer player) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = PlayerRiggingRules.overworldGameTime(player);
        ShellType next = data.selectedShellType().next();
        data.setSelectedShellType(next);
        data.pendingSalvoShots().clear();

        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        var activeFit = data.effectiveSnapshot(now).fitReport();
        var previewFit = RiggingStatsSnapshot.evaluatePreview(data.internalCore()).fitReport();
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        for (int i = 0; i < slots; i++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, i);
            if (spec != null && spec.isMainGun()) {
                long warmupEnd = data.warmupEndTick(RiggingRegion.WEAPONS, i);
                boolean warming = warmupEnd > now;
                // 预热中的主炮按预览配装评估倍率；若该槽存在未到期的维修排程，算出一组统一截止刻与时长同时写入战斗槽与维修记录。
                var fitReport = warming ? previewFit : activeFit;
                int computedReload = Math.max(1, (int) Math.round(spec.reloadTicks() * fitReport.weaponReloadMultiplier(i, true)));
                long reloadStart = Math.max(now, warmupEnd);
                long finalEnd = reloadStart + computedReload;
                int finalDur = computedReload;
                long repairEnd = data.repairReloadEndTick(RiggingRegion.WEAPONS, i);
                if (repairEnd > now) {
                    if (repairEnd > finalEnd) {
                        finalEnd = repairEnd;
                        finalDur = Math.max(finalDur, data.repairReloadDurationTicks(RiggingRegion.WEAPONS, i));
                    }
                    data.recordRepairSchedule(RiggingRegion.WEAPONS, i,
                            Math.max(warmupEnd, data.repairWarmupEndTick(RiggingRegion.WEAPONS, i)),
                            finalEnd, finalDur);
                } else if (warming && data.weaponReloadEndTick(i) > finalEnd) {
                    finalEnd = data.weaponReloadEndTick(i);
                    finalDur = Math.max(finalDur, data.weaponReloadDurationTicks(i));
                }
                data.setWeaponReload(i, finalEnd, finalDur);
            }
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.shell_switched",
                Component.translatable(next.translationKey())), true);
        return true;
    }

    public static boolean toggleFireMode(ServerPlayer player) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        FireMode next = data.fireMode().toggle();
        data.setFireMode(next);
        data.pendingSalvoShots().clear();
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.mode_switched",
                Component.translatable(next.translationKey())), true);
        return true;
    }

    public static boolean toggleSentryAutoDefense(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return false;
        // 射控态下按副炮开关独立切换射控自动近防（省 AA 弹），非射控变身态切换常规哨戒。
        if (data.fireControlActive()) {
            return toggleFireControlSecondary(player);
        }
        boolean next = !data.sentryAutoDefense();
        data.setSentryAutoDefense(next);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable(next
                ? "message.piranport.combat.sentry_on"
                : "message.piranport.combat.sentry_off"), true);
        return true;
    }

    public static boolean toggleFireControlSecondary(ServerPlayer player) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean nextPaused = !data.fireControlSecondaryPaused();
        data.setFireControlSecondaryPaused(nextPaused);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable(nextPaused
                ? "message.piranport.combat.fc_secondary_off"
                : "message.piranport.combat.fc_secondary_on"), true);
        return true;
    }

    // 射控态锁定/取消锁定：锥内仅收视线可见目标，优先离准星角距离最近；切新目标折半继承累积进度。
    public static boolean toggleLock(ServerPlayer player) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        LockSensorProfile sensor = sensorProfile(player);
        LivingEntity best = findLockCandidate(player, sensor);
        FireControlLockState lock = data.lockState();
        if (best == null) {
            if (lock.hasLock()) {
                lock.clear();
                player.setData(ModAttachments.PLAYER_RIGGING, data);
                PlayerRiggingNetworking.syncSelfImmediate(player);
                SensorContactTracker.syncImmediateOnLockChange(player, data, PlayerRiggingRules.overworldGameTime(player));
                return true;
            }
            return false;
        }
        if (lock.hasLock() && best.getUUID().equals(lock.targetUuid())) {
            lock.clear();
        } else {
            lock.lockTarget(best);
            player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS, 0.35F, 1.55F);
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        SensorContactTracker.syncImmediateOnLockChange(player, data, PlayerRiggingRules.overworldGameTime(player));
        return true;
    }

    // 服务端权威开火入口：按当前选中槽位通道（主炮/深弹）与齐射/轮射/单射模式校验并执行发射。
    public static boolean requestFire(ServerPlayer player) {
        return requestFire(player, false, false);
    }

    public static boolean requestFire(ServerPlayer player, boolean holdRepeat, boolean forceFreeAim) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var shipOpt = RiggingCoreRules.definition(data.internalCore());
        if (shipOpt.isEmpty()) return false;
        ShipDefinition ship = shipOpt.get();
        long now = PlayerRiggingRules.overworldGameTime(player);

        int selectedSlot = resolveActiveSlot(data);
        if (selectedSlot < 0) return false;
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        WeaponCombatSpec selectedSpec = operationalManualSpec(weaponInv, selectedSlot);
        if (selectedSpec == null) return false;

        boolean depthChannel = selectedSpec.isDepthCharge();
        List<Integer> channelSlots = collectChannelSlots(weaponInv, depthChannel);
        if (channelSlots.isEmpty()) return false;

        Vec3 fallbackAim = resolveFreeAimPoint(player);
        ShellType shellType = data.selectedShellType();
        boolean allowFcs = !forceFreeAim && !depthChannel && data.lockState().hasLock() && data.lockState().lineOfSightValid();

        if (data.fireMode() == FireMode.SINGLE) {
            return fireSingle(player, data, ship, now, selectedSlot, shellType, fallbackAim, allowFcs, holdRepeat);
        }
        if (data.fireMode() == FireMode.RIPPLE) {
            return fireRipple(player, data, ship, now, channelSlots, selectedSlot, shellType, fallbackAim, allowFcs, holdRepeat);
        }
        return fireSalvo(player, data, ship, now, channelSlots, shellType, fallbackAim, allowFcs, holdRepeat);
    }

    private static boolean fireSingle(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                      int selectedSlot, ShellType shellType, Vec3 fallbackAim,
                                      boolean allowFcs, boolean holdRepeat) {
        if (data.warmupEndTick(RiggingRegion.WEAPONS, selectedSlot) > now) return false;
        if (data.weaponReloadEndTick(selectedSlot) > now) return false;
        ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, selectedSlot, shellType, fallbackAim, allowFcs);
        if (outcome.isFired()) {
            if (outcome.usedFcs()) {
                PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
            }
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return true;
        }
        if (!holdRepeat) {
            if (outcome == ShotOutcome.NO_AMMO) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.no_ammo"), true);
            } else if (outcome == ShotOutcome.BLOCKED) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.solution_blocked"), true);
            }
        }
        return false;
    }

    private static boolean fireSalvo(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                     List<Integer> channelSlots, ShellType shellType, Vec3 fallbackAim,
                                     boolean allowFcs, boolean holdRepeat) {
        boolean firedAny = false;
        boolean sawNoAmmo = false;
        boolean sawBlocked = false;
        boolean fcsWearPaid = false;
        int queueOffset = 0;

        for (int slot : channelSlots) {
            if (data.isSlotQueuedInSalvo(slot)) continue;
            if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now) continue;
            if (data.weaponReloadEndTick(slot) > now) continue;
            if (queueOffset == 0) {
                ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, slot, shellType, fallbackAim, allowFcs);
                if (outcome.isFired()) {
                    firedAny = true;
                    queueOffset++;
                    if (outcome.usedFcs()) {
                        PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
                        fcsWearPaid = true;
                    }
                } else if (outcome == ShotOutcome.NO_AMMO) {
                    sawNoAmmo = true;
                } else if (outcome == ShotOutcome.BLOCKED) {
                    sawBlocked = true;
                }
            } else {
                data.pendingSalvoShots().addLast(new PlayerRiggingData.QueuedSalvoShot(
                        now + (long) queueOffset * SALVO_STAGGER_TICKS, slot, shellType, fallbackAim, allowFcs, allowFcs && !fcsWearPaid));
                queueOffset++;
                firedAny = true;
            }
        }

        if (firedAny) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return true;
        }
        if (!holdRepeat) {
            if (sawNoAmmo) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.no_ammo"), true);
            } else if (sawBlocked) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.solution_blocked"), true);
            }
        }
        return false;
    }

    // 轮射模式：优先从当前选中槽开火，击发后选中高亮框自动步进到同通道下一门炮，保证所见即所得。
    private static boolean fireRipple(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                      List<Integer> channelSlots, int selectedSlot, ShellType shellType,
                                      Vec3 fallbackAim, boolean allowFcs, boolean holdRepeat) {
        int size = channelSlots.size();
        int startIdx = channelSlots.indexOf(selectedSlot);
        if (startIdx < 0) startIdx = 0;
        boolean sawNoAmmo = false;
        boolean sawBlocked = false;
        for (int offset = 0; offset < size; offset++) {
            int idx = (startIdx + offset) % size;
            int slot = channelSlots.get(idx);
            if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now) continue;
            if (data.weaponReloadEndTick(slot) > now) continue;
            ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, slot, shellType, fallbackAim, allowFcs);
            if (outcome.isFired()) {
                if (outcome.usedFcs()) {
                    PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
                }
                int nextSlot = pickNextRippleSlot(data, channelSlots, idx, now);
                data.setSelectedWeaponSlot(nextSlot);
                data.setRippleNextSlot(nextSlot);
                player.setData(ModAttachments.PLAYER_RIGGING, data);
                PlayerRiggingNetworking.syncSelfImmediate(player);
                return true;
            } else if (outcome == ShotOutcome.NO_AMMO) {
                sawNoAmmo = true;
            } else if (outcome == ShotOutcome.BLOCKED) {
                sawBlocked = true;
            }
        }
        if (!holdRepeat) {
            if (sawNoAmmo) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.no_ammo"), true);
            } else if (sawBlocked) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.solution_blocked"), true);
            }
        }
        return false;
    }

    private static int pickNextRippleSlot(PlayerRiggingData data, List<Integer> channelSlots, int firedIdx, long now) {
        int size = channelSlots.size();
        for (int step = 1; step <= size; step++) {
            int cand = channelSlots.get((firedIdx + step) % size);
            if (data.warmupEndTick(RiggingRegion.WEAPONS, cand) <= now && data.weaponReloadEndTick(cand) <= now) {
                return cand;
            }
        }
        return channelSlots.get((firedIdx + 1) % size);
    }

    // 每 tick 由服务端调用：先推进火控锁定采样，再冲刷错峰齐射队列与执行副炮自动近防。
    public static void serverTickCombat(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now) {
        boolean dirty = false;
        boolean firedFromQueue = false;
        boolean lockImmediateSync = false;

        if (data.fireControlActive()) {
            boolean hadLock = data.lockState().hasLock();
            var prevStatus = data.lockState().status();
            if (data.lockState().tickServer(player, sensorProfile(player))) {
                dirty = true;
                boolean hasLockNow = data.lockState().hasLock();
                var nextStatus = data.lockState().status();
                // 锁定丢失或进出 OCCLUDED 立即同步本人摘要，消除 5 tick 节流窗口内已跟踪目标仍绘制墙后移动菱形的泄漏。
                if (hadLock != hasLockNow || prevStatus != nextStatus) {
                    lockImmediateSync = true;
                }
            }
            if ((now & 1L) == 0L) {
                byte nextMask = computeSlotBlockedMask(player, data, ship);
                if (nextMask != data.slotBlockedMask()) {
                    data.setSlotBlockedMask(nextMask);
                    dirty = true;
                }
            }
        } else {
            if (data.lockState().hasLock()) {
                data.lockState().clear();
                dirty = true;
                lockImmediateSync = true;
            }
            if (data.slotBlockedMask() != 0) {
                data.setSlotBlockedMask((byte) 0);
                dirty = true;
            }
        }

        // 统一推进被动扫描、BVR 边界快照与去重雷达/声呐时长损耗（空扫零耗、同刻不双倍计耗）。
        SensorContactTracker.tickPlayer(player, data, now);

        var queue = data.pendingSalvoShots();
        boolean paidSalvoWearThisTick = false;
        while (!queue.isEmpty() && queue.peekFirst().fireAtTick() <= now) {
            var shot = queue.removeFirst();
            if (!data.fireControlActive() || player.containerMenu != player.inventoryMenu) {
                queue.clear();
                break;
            }
            ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, shot.slotIndex(),
                    shot.shellType(), shot.fallbackAimPoint(), shot.allowFcsLock());
            if (outcome.isFired()) {
                if (shot.reportFcsWear() && !paidSalvoWearThisTick && outcome.usedFcs()) {
                    PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
                    paidSalvoWearThisTick = true;
                    // 清除同轮齐射剩余排队炮座的传感器扣损标记，保证整轮齐射至多扣 1 次。
                    int remaining = queue.size();
                    for (int k = 0; k < remaining; k++) {
                        var next = queue.removeFirst();
                        queue.addLast(new PlayerRiggingData.QueuedSalvoShot(
                                next.fireAtTick(), next.slotIndex(), next.shellType(),
                                next.fallbackAimPoint(), next.allowFcsLock(), false));
                    }
                }
                firedFromQueue = true;
                dirty = true;
            }
        }

        boolean autoDefenseActive = (data.fireControlActive() && !data.fireControlSecondaryPaused())
                || (!data.fireControlActive() && (data.sentryAutoDefense()
                || Config.ALLOW_SECONDARY_SENTRY_IN_NORMAL_FORM.get()));
        if (autoDefenseActive) {
            int counter = data.secondaryScanCounter() + 1;
            if (counter >= SECONDARY_SCAN_INTERVAL_TICKS) {
                data.setSecondaryScanCounter(0);
                if (tickSecondaryAutoDefense(player, data, now)) {
                    dirty = true;
                }
            } else {
                data.setSecondaryScanCounter(counter);
            }
        } else {
            data.setSecondaryScanCounter(0);
        }

        if (dirty) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            if (firedFromQueue || lockImmediateSync) {
                PlayerRiggingNetworking.syncSelfImmediate(player);
            } else {
                PlayerRiggingNetworking.syncSelfThrottled(player);
            }
        }
    }

    private static ShotOutcome executeSingleSlotShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                     long now, int slot, ShellType shellType,
                                                     @Nullable Vec3 fallbackAimPoint, boolean allowFcsLock) {
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = operationalManualSpec(weaponInv, slot);
        if (spec == null) return ShotOutcome.SKIPPED;
        if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now || data.weaponReloadEndTick(slot) > now) {
            return ShotOutcome.SKIPPED;
        }

        AmmunitionType requiredAmmo = spec.requiredAmmo(shellType);
        boolean creative = player.isCreative();
        if (!creative && countAmmo(core, requiredAmmo) < spec.ammoCostPerShot()) {
            return ShotOutcome.NO_AMMO;
        }

        var snapshot = data.effectiveSnapshot(now);
        var fitReport = snapshot.fitReport();
        float dispersionPenalty = fitReport.weaponDispersionMultiplier(slot);
        MuzzleResolver.MuzzlePose basePose = MuzzleResolver.resolve(player, ship, slot, 1.0F);
        Vec3 muzzlePos = basePose.worldPos();
        Vec3 aimDirection = basePose.aimDirection();
        float sigmaDeg = spec.freeSigmaDeg() * dispersionPenalty;

        boolean usedFcsLock = false;
        boolean fcsTargetUnderwater = false;
        if (spec.isMainGun() && allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
            Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
            LockSensorProfile sensor = snapshot.sensorProfile();
            if (locked instanceof LivingEntity living
                    && living.isAlive()
                    && !NavalCombatDamage.isFriendlyOrImmune(living, player)
                    && (!living.isUnderWater() || sensor.canTrackUnderwater())) {
                Vec3 targetCenter = living.getBoundingBox().getCenter();
                double maxRange = sensor.effectiveRange(living.isUnderWater());
                if (maxRange > 0.0 && player.getEyePosition().distanceToSqr(targetCenter) <= maxRange * maxRange
                        && FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), targetCenter, living)) {
                    BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                            muzzlePos, targetCenter, data.lockState().smoothedVelocity(),
                            spec.muzzleSpeed(), spec.gravity());
                    if (!solved.solvable()) {
                        return ShotOutcome.BLOCKED;
                    }
                    // 校验低伸解是否满足炮塔机械限位，并以旋转后的实际炮口重算一次保证出膛点与解算起点一致。
                    var slotOpt = com.lex0v0.piranport.domain.rigging.RiggingMountLayout.slotFor(ship, slot);
                    if (slotOpt.isPresent()) {
                        MuzzleResolver.MuzzlePose checkPose = MuzzleResolver.resolveFromValues(
                                player.position(), player.yBodyRot, player.isCrouching(), solved.launchDirection(), slotOpt.get());
                        if (!checkPose.withinTraverseLimits()) {
                            return ShotOutcome.BLOCKED;
                        }
                        if (checkPose.worldPos().distanceToSqr(muzzlePos) > 1.0E-4) {
                            muzzlePos = checkPose.worldPos();
                            solved = BallisticFcsSolver.solveLowArcLead(
                                    muzzlePos, targetCenter, data.lockState().smoothedVelocity(),
                                    spec.muzzleSpeed(), spec.gravity());
                            if (!solved.solvable()) {
                                return ShotOutcome.BLOCKED;
                            }
                            checkPose = MuzzleResolver.resolveFromValues(
                                    player.position(), player.yBodyRot, player.isCrouching(), solved.launchDirection(), slotOpt.get());
                            if (!checkPose.withinTraverseLimits()) {
                                return ShotOutcome.BLOCKED;
                            }
                        }
                        muzzlePos = checkPose.worldPos();
                    }
                    if (isLowArcBlocked(player, muzzlePos, solved.aimPoint(), solved.launchDirection(),
                            spec.muzzleSpeed(), spec.gravity(), solved.flightTicks())) {
                        return ShotOutcome.BLOCKED;
                    }
                    aimDirection = solved.launchDirection();
                    sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), sensor, dispersionPenalty);
                    usedFcsLock = true;
                    fcsTargetUnderwater = living.isUnderWater();
                }
            }
        }
        if (!usedFcsLock && spec.isMainGun() && fallbackAimPoint != null) {
            // 自由直瞄（或锁定刚被遮挡/出界回退）：仅在机械限位内向准星汇聚，越界则沿限位后基准前向发射。
            Vec3 toPoint = fallbackAimPoint.subtract(muzzlePos);
            if (toPoint.lengthSqr() > 0.25) {
                Vec3 candidateDir = toPoint.normalize();
                var slotOpt = com.lex0v0.piranport.domain.rigging.RiggingMountLayout.slotFor(ship, slot);
                if (slotOpt.isPresent()) {
                    MuzzleResolver.MuzzlePose freePose = MuzzleResolver.resolveFromValues(
                            player.position(), player.yBodyRot, player.isCrouching(), candidateDir, slotOpt.get());
                    if (freePose.withinTraverseLimits()) {
                        muzzlePos = freePose.worldPos();
                        aimDirection = candidateDir;
                    }
                } else {
                    aimDirection = candidateDir;
                }
            }
        } else if (spec.isDepthCharge()) {
            // 深弹接入声呐/火控锁定解算：锁定有效且可解时按提前量抛射，否则回退视角轻微上仰自由投射。
            if (allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
                Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
                LockSensorProfile sensor = snapshot.sensorProfile();
                if (locked instanceof LivingEntity living
                        && living.isAlive()
                        && !NavalCombatDamage.isFriendlyOrImmune(living, player)
                        && (!living.isUnderWater() || sensor.canTrackUnderwater())) {
                    Vec3 targetCenter = living.getBoundingBox().getCenter();
                    double maxRange = sensor.effectiveRange(living.isUnderWater());
                    if (maxRange > 0.0 && player.getEyePosition().distanceToSqr(targetCenter) <= maxRange * maxRange
                            && FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), targetCenter, living)) {
                        BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                                muzzlePos, targetCenter, data.lockState().smoothedVelocity(),
                                spec.muzzleSpeed(), spec.gravity());
                        if (solved.solvable()) {
                            aimDirection = solved.launchDirection();
                            sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), sensor, dispersionPenalty);
                            usedFcsLock = true;
                            fcsTargetUnderwater = living.isUnderWater();
                        }
                    }
                }
            }
            if (!usedFcsLock) {
                Vec3 look = player.getLookAngle();
                aimDirection = new Vec3(look.x, Math.clamp(look.y + 0.18, -0.5, 0.85), look.z).normalize();
            }
        }

        Vec3 finalDir = BallisticFcsSolver.applyAngularDispersion(aimDirection, sigmaDeg, DISPERSION_RANDOM);
        ServerLevel level = player.serverLevel();
        Entity projectile = spec.isDepthCharge()
                ? DepthChargeEntity.create(level, player, muzzlePos, finalDir, spec)
                : NavalShellEntity.create(level, player, muzzlePos, finalDir, spec, shellType);

        if (!level.addFreshEntity(projectile)) {
            return ShotOutcome.SKIPPED;
        }

        if (!creative) {
            consumeAmmo(core, requiredAmmo, spec.ammoCostPerShot());
            ItemStack updatedWeapon = weaponInv.getStackInSlot(slot).copy();
            EquipmentRules.damage(updatedWeapon, spec.durabilityCost());
            if (updatedWeapon.isEmpty() || weaponInv.isItemValid(slot, updatedWeapon)) {
                weaponInv.setStackInSlot(slot, updatedWeapon);
            }
            if (updatedWeapon.isEmpty() || EquipmentRules.broken(updatedWeapon)) {
                data.invalidateSnapshot();
            }
        }
        int effectiveReload = Math.max(1, (int) Math.round(spec.reloadTicks() * fitReport.weaponReloadMultiplier(slot, spec.isMainGun())));
        data.setWeaponReload(slot, now + effectiveReload, effectiveReload);

        playFireSound(level, muzzlePos, spec);
        PlayerRiggingNetworking.broadcastFireEffect(player, slot, spec.barrels(), muzzlePos, spec.isDepthCharge());
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", slot,
                "weapon", spec.equipmentId(), "ammo", requiredAmmo, "cost", creative ? 0 : spec.ammoCostPerShot());
        return usedFcsLock
                ? (fcsTargetUnderwater ? ShotOutcome.FIRED_FCS_UNDERWATER : ShotOutcome.FIRED_FCS_SURFACE)
                : ShotOutcome.FIRED_FREE_AIM;
    }

    // 预判锁定态下各主炮槽是否因射界超限或低伸遮挡无法击发，用于 HUD 提前标灰提示。
    private static byte computeSlotBlockedMask(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship) {
        if (!data.lockState().hasLock() || !data.lockState().lineOfSightValid()) return 0;
        Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
        if (!(locked instanceof LivingEntity living) || !living.isAlive()) return 0;
        Vec3 targetCenter = living.getBoundingBox().getCenter();
        Vec3 targetVel = data.lockState().smoothedVelocity();
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        int mask = 0;
        for (int slot = 0; slot < slots; slot++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, slot);
            if (spec == null || !spec.isMainGun()) continue;
            MuzzleResolver.MuzzlePose basePose = MuzzleResolver.resolve(player, ship, slot, 1.0F);
            Vec3 muzzlePos = basePose.worldPos();
            BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                    muzzlePos, targetCenter, targetVel, spec.muzzleSpeed(), spec.gravity());
            boolean blocked = !solved.solvable();
            if (!blocked) {
                var slotOpt = com.lex0v0.piranport.domain.rigging.RiggingMountLayout.slotFor(ship, slot);
                if (slotOpt.isPresent()) {
                    MuzzleResolver.MuzzlePose check = MuzzleResolver.resolveFromValues(
                            player.position(), player.yBodyRot, player.isCrouching(), solved.launchDirection(), slotOpt.get());
                    if (!check.withinTraverseLimits()) {
                        blocked = true;
                    } else {
                        muzzlePos = check.worldPos();
                    }
                }
            }
            if (!blocked && isLowArcBlocked(player, muzzlePos, solved.aimPoint(), solved.launchDirection(),
                    spec.muzzleSpeed(), spec.gravity(), solved.flightTicks())) {
                blocked = true;
            }
            if (blocked) {
                mask |= (1 << slot);
            }
        }
        return (byte) mask;
    }

    // 设备栏副炮自动近防：各门副炮按自身规格独立判弹并发击发，接入目标移动提前量与侧舷炮口火焰粒子，严格只耗防空弹 AA。
    private static boolean tickSecondaryAutoDefense(ServerPlayer player, PlayerRiggingData data, long now) {
        ItemStack core = data.internalCore();
        var equipInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        int eqSlots = Math.min(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS, equipInv.getSlots());
        List<ReadySecondary> readySecondaries = new ArrayList<>(eqSlots);
        for (int i = 0; i < eqSlots; i++) {
            if (data.warmupEndTick(RiggingRegion.EQUIPMENT, i) > now) continue;
            if (data.secondaryReloadEndTick(i) > now) continue;
            ItemStack stack = equipInv.getStackInSlot(i);
            if (!equipInv.isItemValid(i, stack) || !EquipmentRules.operational(stack)) continue;
            var specOpt = EquipmentRules.definition(stack).flatMap(def -> WeaponCombatCatalog.find(def.id()));
            if (specOpt.isPresent() && specOpt.get().isSecondary()) {
                readySecondaries.add(new ReadySecondary(i, specOpt.get()));
            }
        }
        if (readySecondaries.isEmpty()) return false;

        double secondaryRange = data.effectiveSnapshot(now).sensorProfile().secondaryRange();
        LivingEntity target = findSecondaryTarget(player, secondaryRange);
        if (target == null) return false;

        boolean creative = player.isCreative();
        ServerLevel level = player.serverLevel();
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 targetVel = target.getDeltaMovement();
        float bodyRad = player.yBodyRot * Mth.DEG_TO_RAD;
        double rightX = -Mth.cos(bodyRad);
        double rightZ = -Mth.sin(bodyRad);
        boolean firedAny = false;

        for (ReadySecondary ready : readySecondaries) {
            WeaponCombatSpec spec = ready.spec();
            if (!creative && countAmmo(core, AmmunitionType.ANTI_AIRCRAFT_SHELL) < spec.ammoCostPerShot()) {
                continue;
            }
            double sideSign = (ready.slot() & 1) == 0 ? 1.0 : -1.0;
            Vec3 eye = player.getEyePosition();
            Vec3 candidateOrigin = eye.add(rightX * 0.65 * sideSign, -0.35, rightZ * 0.65 * sideSign);
            // 贴墙时若侧舷出膛点落入方块内，自动回退至胸口中轴防止近防弹贴脸炸墙。
            HitResult sideClip = level.clip(new ClipContext(
                    eye, candidateOrigin, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 origin = sideClip.getType() == HitResult.Type.BLOCK ? eye.add(0.0, -0.25, 0.0) : candidateOrigin;
            BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                    origin, targetCenter, targetVel, spec.muzzleSpeed(), spec.gravity());
            Vec3 dir = solved.solvable() ? solved.launchDirection() : targetCenter.subtract(origin).normalize();
            Vec3 finalDir = BallisticFcsSolver.applyAngularDispersion(dir, spec.lockedSigmaDeg(), DISPERSION_RANDOM);

            NavalShellEntity shell = NavalShellEntity.create(level, player, origin, finalDir, spec, ShellType.AA);
            if (!level.addFreshEntity(shell)) continue;

            if (!creative) {
                consumeAmmo(core, AmmunitionType.ANTI_AIRCRAFT_SHELL, spec.ammoCostPerShot());
                ItemStack updated = equipInv.getStackInSlot(ready.slot()).copy();
                EquipmentRules.damage(updated, spec.durabilityCost());
                if (updated.isEmpty() || equipInv.isItemValid(ready.slot(), updated)) {
                    equipInv.setStackInSlot(ready.slot(), updated);
                }
            }
            data.setSecondaryReload(ready.slot(), now + spec.reloadTicks(), spec.reloadTicks());
            level.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 3, 0.08, 0.08, 0.08, 0.03);
            level.sendParticles(ParticleTypes.SMOKE, origin.x, origin.y, origin.z, 2, 0.08, 0.08, 0.08, 0.02);
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.6F, 1.5F);
            firedAny = true;
        }
        return firedAny;
    }

    private static @Nullable LivingEntity findSecondaryTarget(ServerPlayer player, double secondaryRange) {
        double range = Math.max(SECONDARY_RANGE, secondaryRange);
        Vec3 eye = player.getEyePosition();
        AABB box = player.getBoundingBox().inflate(range);
        List<LivingEntity> candidates = player.level().getEntitiesOfClass(LivingEntity.class, box, entity ->
                isValidSecondaryHostile(player, entity));
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity cand : candidates) {
            Vec3 center = cand.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (distSqr > range * range) continue;
            if (!FireControlLockState.hasClearLineOfSight(player, eye, center, cand)) continue;
            boolean aerial = cand.getType().is(ModDamageTypes.AERIAL_TARGETS);
            // 空中目标获得明显优先级加成。
            double score = aerial ? distSqr * 0.25 : distSqr;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        return best;
    }

    private static boolean isValidSecondaryHostile(ServerPlayer player, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()) return false;
        if (NavalCombatDamage.isProtectedFromSecondaryFire(entity, player)) return false;
        if (NavalCombatDamage.isFriendlyOrImmune(entity, player)) return false;
        if (entity instanceof Mob mob && NavalCombatDamage.isMobTargeting(mob, player)) return true;
        return entity instanceof Enemy;
    }

    private static @Nullable LivingEntity findLockCandidate(ServerPlayer player, LockSensorProfile sensor) {
        double maxRange = sensor.maxLockRange();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        AABB box = player.getBoundingBox().inflate(maxRange);
        List<LivingEntity> entities = player.level().getEntitiesOfClass(LivingEntity.class, box, e ->
                e.isAlive() && !NavalCombatDamage.isFriendlyOrImmune(e, player));
        LivingEntity best = null;
        double bestAngle = LOCK_ACQUIRE_CONE_DEG;
        double bestDistSqr = Double.MAX_VALUE;
        for (LivingEntity entity : entities) {
            boolean underwater = entity.isUnderWater();
            if (underwater && !sensor.canTrackUnderwater()) continue;
            double effectiveRange = sensor.effectiveRange(underwater);
            Vec3 center = entity.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (effectiveRange <= 0.0 || distSqr > effectiveRange * effectiveRange || distSqr < 0.25) continue;
            double angle = BallisticFcsSolver.angularDistanceDeg(look, center.subtract(eye));
            if (angle > LOCK_ACQUIRE_CONE_DEG) continue;
            if (!FireControlLockState.hasClearLineOfSight(player, eye, center, entity)) continue;
            if (angle < bestAngle - 0.15 || (Math.abs(angle - bestAngle) <= 0.15 && distSqr < bestDistSqr)) {
                bestAngle = angle;
                bestDistSqr = distSqr;
                best = entity;
            }
        }
        return best;
    }

    private static Vec3 resolveFreeAimPoint(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(FREE_AIM_CONVERGENCE_RANGE));
        HitResult blockHit = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 targetEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        AABB search = player.getBoundingBox().expandTowards(look.scale(FREE_AIM_CONVERGENCE_RANGE)).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                player.level(), player, eye, targetEnd, search,
                e -> e instanceof LivingEntity && !NavalCombatDamage.isFriendlyOrImmune(e, player));
        return entityHit != null ? entityHit.getLocation() : targetEnd;
    }

    // 分两段粗检低伸轨迹（炮口->中点、中点->目标质心）是否撞墙或洞穴天花板。
    private static boolean isLowArcBlocked(ServerPlayer player, Vec3 muzzle, Vec3 targetCenter, Vec3 dir,
                                           double speed, double gravity, double flightTicks) {
        int midTick = Math.max(1, (int) Math.round(flightTicks * 0.5));
        Vec3 midPoint = BallisticFcsSolver.simulateDiscretePosition(muzzle, dir, speed, gravity, midTick);
        HitResult firstHalf = player.level().clip(new ClipContext(
                muzzle, midPoint, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (firstHalf.getType() == HitResult.Type.BLOCK) return true;
        HitResult secondHalf = player.level().clip(new ClipContext(
                midPoint, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return secondHalf.getType() == HitResult.Type.BLOCK;
    }

    private static void playFireSound(ServerLevel level, Vec3 pos, WeaponCombatSpec spec) {
        SoundEvent sound;
        float volume;
        float pitch;
        if (spec.isDepthCharge()) {
            sound = SoundEvents.DISPENSER_LAUNCH;
            volume = 0.9F;
            pitch = 0.75F;
        } else if (spec.gravity() <= 1.0E-5F) {
            sound = SoundEvents.FIREWORK_ROCKET_BLAST;
            volume = 0.9F;
            pitch = 1.6F;
        } else if (spec.barrels() >= 3 && spec.baseDamage() >= 28.0F) {
            sound = SoundEvents.GENERIC_EXPLODE.value();
            volume = 1.35F;
            pitch = 0.72F;
        } else {
            sound = SoundEvents.GENERIC_EXPLODE.value();
            volume = 1.0F;
            pitch = 1.05F;
        }
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static boolean canUseFireControl(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (player.containerMenu != player.inventoryMenu) return false;
        if (!PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        return data.transformed() && data.fireControlActive() && data.hasCore();
    }

    private static int resolveActiveSlot(PlayerRiggingData data) {
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        int selected = data.selectedWeaponSlot();
        if (operationalManualSpec(weaponInv, selected) != null) return selected;
        List<Integer> active = collectActiveManualSlots(data.internalCore());
        if (active.isEmpty()) return -1;
        data.setSelectedWeaponSlot(active.get(0));
        return active.get(0);
    }

    private static List<Integer> collectActiveManualSlots(ItemStack core) {
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        List<Integer> list = new ArrayList<>(slots);
        for (int i = 0; i < slots; i++) {
            if (operationalManualSpec(weaponInv, i) != null) {
                list.add(i);
            }
        }
        return list;
    }

    private static List<Integer> collectChannelSlots(RiggingItemHandler weaponInv, boolean depthChannel) {
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        List<Integer> list = new ArrayList<>(slots);
        for (int i = 0; i < slots; i++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, i);
            if (spec != null && (depthChannel ? spec.isDepthCharge() : spec.isMainGun())) {
                list.add(i);
            }
        }
        return list;
    }

    private static @Nullable WeaponCombatSpec operationalManualSpec(RiggingItemHandler inv, int slot) {
        if (slot < 0 || slot >= inv.getSlots()) return null;
        ItemStack stack = inv.getStackInSlot(slot);
        if (!inv.isItemValid(slot, stack) || !EquipmentRules.operational(stack)) return null;
        return EquipmentRules.definition(stack)
                .flatMap(def -> WeaponCombatCatalog.find(def.id()))
                .filter(spec -> spec.isMainGun() || spec.isDepthCharge())
                .orElse(null);
    }

    public static int countAmmo(ItemStack core, AmmunitionType type) {
        var ammoInv = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION);
        int total = 0;
        for (int i = 0; i < ammoInv.getSlots(); i++) {
            ItemStack stack = ammoInv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof AmmunitionItem item && item.type() == type) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static int consumeAmmo(ItemStack core, AmmunitionType type, int amount) {
        if (amount <= 0) return 0;
        var ammoInv = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION);
        int remaining = amount;
        for (int i = 0; i < ammoInv.getSlots() && remaining > 0; i++) {
            ItemStack stack = ammoInv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof AmmunitionItem item && item.type() == type) {
                int take = Math.min(remaining, stack.getCount());
                ItemStack extracted = ammoInv.extractItem(i, take, false);
                remaining -= extracted.getCount();
            }
        }
        return amount - remaining;
    }
}
