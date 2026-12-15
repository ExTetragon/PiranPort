package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex;
import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingItemHandler;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 服务端权威火炮/深弹/鱼雷/导弹/副炮战斗与火控总控：选敌、视线与限位校验委托 FcsLockResolver。
public final class PlayerRiggingCombatController {
    public static final double FREE_AIM_CONVERGENCE_RANGE = 64.0;
    public static final double LOCK_ACQUIRE_CONE_DEG = 10.0;
    public static final int SECONDARY_SCAN_INTERVAL_TICKS = 15;
    public static final double SECONDARY_RANGE = 20.0;
    private static final int SALVO_STAGGER_TICKS = 1;
    private static final int TORPEDO_SALVO_STAGGER_TICKS = 2;
    private static final int MISSILE_SALVO_STAGGER_TICKS = 2;
    static final int MAWS_ALERT_SOUND_COOLDOWN_TICKS = 40;
    static final Random DISPERSION_RANDOM = new Random();

    private enum ShotOutcome {
        FIRED_FREE_AIM(0, null),
        FIRED_FCS_SURFACE(0, null),
        FIRED_FCS_UNDERWATER(0, null),
        NO_AMMO(9, "message.piranport.combat.no_ammo"),
        WET_MUZZLE(8, "message.piranport.combat.missile_submerged_blocked"),
        REQUIRES_LOCK(7, "message.piranport.combat.missile_requires_lock"),
        INVALID_SURFACE_TARGET(6, "message.piranport.combat.sy1_requires_surface_target"),
        NO_AIR_TARGET(5, "message.piranport.combat.no_air_target"),
        MISSILE_OUT_OF_RANGE(4, null),
        MISSILE_TARGET_OCCLUDED(3, "message.piranport.combat.missile_target_occluded"),
        MISSILE_CLEARANCE_BLOCKED(2, "message.piranport.combat.missile_clearance_blocked"),
        TORPEDO_ARC_LIMITED(2, "message.piranport.combat.torpedo_arc_limited"),
        GUN_OUT_OF_RANGE(2, "message.piranport.combat.gun_out_of_range"),
        TURRET_TRAVERSE_LIMITED(2, "message.piranport.combat.turret_traverse_limited"),
        TRAJECTORY_BLOCKED(1, "message.piranport.combat.trajectory_blocked"),
        BLOCKED(1, "message.piranport.combat.solution_blocked"),
        SKIPPED(0, null);

        final int failurePriority;
        final @Nullable String messageKey;

        ShotOutcome(int failurePriority, @Nullable String messageKey) {
            this.failurePriority = failurePriority;
            this.messageKey = messageKey;
        }

        boolean isFired() { return this == FIRED_FREE_AIM || this == FIRED_FCS_SURFACE || this == FIRED_FCS_UNDERWATER; }
        boolean usedFcs() { return this == FIRED_FCS_SURFACE || this == FIRED_FCS_UNDERWATER; }

        static @Nullable ShotOutcome pickMoreInformativeFailure(@Nullable ShotOutcome current, ShotOutcome candidate) {
            if (candidate == null || candidate.failurePriority <= 0) return current;
            return (current == null || candidate.failurePriority > current.failurePriority) ? candidate : current;
        }
    }


    private PlayerRiggingCombatController() {}

    public static LockSensorProfile sensorProfile(Player player) {
        return RiggingReloadService.sensorProfile(player);
    }

    public static LockSensorProfile applyEngineeringSensorBonuses(@Nullable Player player, LockSensorProfile base) {
        return RiggingReloadService.applyEngineeringSensorBonuses(player, base);
    }

    public static int computeEffectiveWeaponReloadTicks(@Nullable ServerPlayer player, WeaponCombatSpec spec, double fitMultiplier) {
        return RiggingReloadService.computeEffectiveWeaponReloadTicks(player, spec, fitMultiplier);
    }

    public static float computeEffectiveWeaponDispersionMultiplier(@Nullable ServerPlayer player, WeaponCombatSpec spec, float fitPenalty) {
        return RiggingReloadService.computeEffectiveWeaponDispersionMultiplier(player, spec, fitPenalty);
    }

    public static int computeEffectiveSecondaryReloadTicks(@Nullable ServerPlayer player, WeaponCombatSpec spec) {
        return RiggingReloadService.computeEffectiveSecondaryReloadTicks(player, spec);
    }

    static double unfitMultiplier(ItemStack core, RiggingFitEvaluator.FitReport fitReport, int slot,
                                  String techEffectKey, double lightFallback, double defaultUnfit) {
        return RiggingReloadService.unfitMultiplier(core, fitReport, slot, techEffectKey, lightFallback, defaultUnfit);
    }

    static void commitAndSync(ServerPlayer player, PlayerRiggingData data) {
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
    }

    static boolean commitAndNotify(ServerPlayer player, PlayerRiggingData data, Component message) {
        commitAndSync(player, data);
        player.displayClientMessage(message, true);
        return true;
    }

    static int resolveExpectedSlot(ServerPlayer player, PlayerRiggingData data, int expectedSlot) {
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return -1;
        }
        return selectedSlot;
    }

    static boolean isSlotReady(PlayerRiggingData data, int slot, long now) {
        return data.warmupEndTick(RiggingRegion.WEAPONS, slot) <= now && data.weaponReloadEndTick(slot) <= now;
    }

    public static boolean selectSlot(ServerPlayer player, int slot) {
        if (!canAdjustTacticalSettings(player, false) || slot < 0 || slot >= PlayerRiggingData.WEAPON_WARMUP_SLOTS) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        if (operationalManualSpec(weaponInv, slot) == null || data.selectedWeaponSlot() == slot) return false;
        data.setSelectedWeaponSlot(slot);
        commitAndSync(player, data);
        return true;
    }

    public static boolean stepSelectedSlot(ServerPlayer player, int step) {
        if (!canAdjustTacticalSettings(player, false) || step == 0) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        List<Integer> activeSlots = collectActiveManualSlots(data.internalCore());
        if (activeSlots.isEmpty()) return false;
        int current = data.selectedWeaponSlot();
        int idx = activeSlots.indexOf(current);
        int nextIdx = idx < 0 ? (step > 0 ? 0 : activeSlots.size() - 1)
                : Math.floorMod(idx + (step > 0 ? 1 : -1), activeSlots.size());
        int nextSlot = activeSlots.get(nextIdx);
        if (nextSlot == current) return false;
        data.setSelectedWeaponSlot(nextSlot);
        commitAndSync(player, data);
        return true;
    }

    public static boolean cycleShellType(ServerPlayer player) { return cycleShellType(player, -1); }

    public static boolean cycleShellType(ServerPlayer player, int expectedSlot) {
        return RiggingReloadService.cycleShellType(player, expectedSlot);
    }

    public static boolean toggleFireMode(ServerPlayer player) { return toggleFireMode(player, -1); }

    public static boolean toggleFireMode(ServerPlayer player, int expectedSlot) {
        return RiggingReloadService.toggleFireMode(player, expectedSlot);
    }

    public static boolean setShellType(ServerPlayer player, int expectedSlot, ShellType target) {
        return RiggingReloadService.setShellType(player, expectedSlot, target);
    }

    public static boolean setTorpedoType(ServerPlayer player, int expectedSlot, TorpedoType target) {
        return RiggingReloadService.setTorpedoType(player, expectedSlot, target);
    }

    public static boolean setFireMode(ServerPlayer player, int expectedSlot, FireMode target) {
        return RiggingReloadService.setFireMode(player, expectedSlot, target);
    }

    public static boolean setFighterTacticalMode(ServerPlayer player, int expectedSlot, AircraftTacticalMode target) {
        return RiggingReloadService.setFighterTacticalMode(player, expectedSlot, target);
    }

    public static boolean toggleMissileAutoGuard(ServerPlayer player) { return toggleMissileAutoGuard(player, true); }
    public static boolean toggleMissileAutoGuardFromMenu(ServerPlayer player) { return toggleMissileAutoGuard(player, false); }

    private static boolean toggleMissileAutoGuard(ServerPlayer player, boolean requireTransformed) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()
                || !PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if ((requireTransformed && !data.transformed()) || !data.hasCore() || !hasInstalledMk10(data.internalCore())) return false;
        boolean next = !data.isMissileAutoGuardEnabled();
        data.setMissileAutoGuardEnabled(next);
        return commitAndNotify(player, data, Component.translatable(
                next ? "message.piranport.combat.mk10_guard_on" : "message.piranport.combat.mk10_guard_off"));
    }

    public static boolean hasInstalledMk10(ItemStack core) {
        if (core == null || core.isEmpty()) return false;
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        for (int i = 0; i < slots; i++) {
            ItemStack stack = weaponInv.getStackInSlot(i);
            if (!stack.isEmpty() && weaponInv.isItemValid(i, stack)
                    && EquipmentRules.definition(stack).flatMap(d -> WeaponCombatCatalog.find(d.id()))
                    .map(WeaponCombatSpec::isAntiAirMissile).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    public static boolean toggleSentryAutoDefense(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return false;
        if (data.fireControlActive()) return toggleFireControlSecondary(player);
        boolean next = !data.sentryAutoDefense();
        data.setSentryAutoDefense(next);
        return commitAndNotify(player, data, Component.translatable(
                next ? "message.piranport.combat.sentry_on" : "message.piranport.combat.sentry_off"));
    }

    public static boolean toggleFireControlSecondary(ServerPlayer player) {
        if (!canAdjustTacticalSettings(player, true)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean nextPaused = !data.fireControlSecondaryPaused();
        data.setFireControlSecondaryPaused(nextPaused);
        return commitAndNotify(player, data, Component.translatable(
                nextPaused ? "message.piranport.combat.fc_secondary_off" : "message.piranport.combat.fc_secondary_on"));
    }

    public static boolean toggleWeaponsFreeMode(ServerPlayer player) {
        if (!PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean next = data.toggleWeaponsFreeMode();
        return commitAndNotify(player, data, Component.translatable(
                next ? "message.piranport.combat.weapons_free_on" : "message.piranport.combat.weapons_free_off"));
    }

    public static boolean cycleAutoQuickRepairMode(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var next = data.cycleAutoQuickRepairMode();
        boolean unsinkable = data.hasCore()
                && RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.UNSINKABLE_LEGEND);
        String msgKey = (next == com.lex0v0.piranport.domain.equipment.AutoQuickRepairMode.BALANCED && unsinkable)
                ? "message.piranport.survival.auto_qr_mode.balanced_unsinkable"
                : next.translationKey();
        return commitAndNotify(player, data, Component.translatable(msgKey));
    }

    public static boolean toggleLock(ServerPlayer player) {
        if (!canAdjustTacticalSettings(player, true)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        FcsLockResolver.LockCandidate bestCand = FcsLockResolver.findLockCandidateWithSource(player, sensorProfile(player));
        FireControlLockState lock = data.lockState();
        if (bestCand == null) {
            if (!lock.hasLock()) return false;
            lock.clear();
        } else if (lock.hasLock() && bestCand.entity().getUUID().equals(lock.targetUuid())) {
            lock.clear();
        } else {
            lock.lockTarget(bestCand.entity(), bestCand.source());
            player.level().playSound(null, player.blockPosition(), ModSounds.FCS_LOCK_READY.get(),
                    SoundSource.PLAYERS, 0.55F, 1.0F);
        }
        commitAndSync(player, data);
        SensorContactTracker.syncImmediateOnLockChange(player, data, PlayerRiggingRules.overworldGameTime(player));
        return true;
    }

    public static boolean requestFire(ServerPlayer player) { return requestFire(player, false, false, -1); }
    public static boolean requestFire(ServerPlayer player, boolean holdRepeat, boolean forceFreeAim) {
        return requestFire(player, holdRepeat, forceFreeAim, -1);
    }

    public static boolean requestFire(ServerPlayer player, boolean holdRepeat, boolean forceFreeAim, int expectedSlot) {
        if (!canAdjustTacticalSettings(player, true)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var shipOpt = RiggingCoreRules.definition(data.internalCore());
        if (shipOpt.isEmpty()) return false;
        ShipDefinition ship = shipOpt.get();
        long now = PlayerRiggingRules.overworldGameTime(player);

        int selectedSlot = resolveActiveSlot(data);
        if (selectedSlot < 0) return false;
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        if (RiggingReloadService.reconcileAwaitingAmmoReloads(player, data, weaponInv, now)) commitAndSync(player, data);
        WeaponCombatSpec spec = operationalManualSpec(weaponInv, selectedSlot);
        if (spec == null) return false;
        if (spec.isAircraft()) {
            return !holdRepeat && PlayerRiggingAircraftController.handleAircraftSlotClick(player, data, selectedSlot, forceFreeAim, now);
        }
        if (spec.isMissile()) {
            if (holdRepeat) return false;
            if (forceFreeAim) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.missile_requires_lock"), true);
                return false;
            }
        }
        List<Integer> channelSlots = collectChannelSlots(weaponInv, spec);
        if (channelSlots.isEmpty()) return false;

        Vec3 fallbackAim = (spec.isTorpedo() || spec.isMissile()) ? null : FcsLockResolver.resolveFreeAimPoint(player);
        ShellType shellType = data.selectedShellType();
        TorpedoType torpedoType = data.selectedTorpedoType();
        boolean allowFcs = !forceFreeAim && data.lockState().hasLock() && data.lockState().lineOfSightValid();

        if (spec.isAntiAirMissile()) {
            return fireSingle(player, data, ship, now, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
        }
        FireMode effectiveMode = spec.isAntiShipMissile() ? data.missileFireMode() : data.fireMode();
        return switch (effectiveMode) {
            case SINGLE -> fireSingle(player, data, ship, now, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
            case RIPPLE -> fireRipple(player, data, ship, now, channelSlots, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
            case SALVO -> fireSalvo(player, data, ship, now, spec.combatChannel(), channelSlots, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
        };
    }

    private static void recordFcsFireIfUsed(ServerPlayer player, PlayerRiggingData data, ShotOutcome outcome, long now) {
        if (outcome.usedFcs()) {
            PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
        }
    }

    private static boolean fireSingle(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                      int selectedSlot, ShellType shellType, TorpedoType torpedoType, @Nullable Vec3 fallbackAim,
                                      boolean allowFcs, boolean holdRepeat) {
        if (!isSlotReady(data, selectedSlot, now)) return false;
        ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, null, false);
        if (outcome.isFired()) {
            recordFcsFireIfUsed(player, data, outcome, now);
            commitAndSync(player, data);
            return true;
        }
        notifyFireFailure(player, holdRepeat, outcome);
        return false;
    }

    private static boolean fireSalvo(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                     CombatWeaponChannel channel, List<Integer> channelSlots,
                                     ShellType shellType, TorpedoType torpedoType, @Nullable Vec3 fallbackAim,
                                     boolean allowFcs, boolean holdRepeat) {
        boolean firedAny = false;
        ShotOutcome primaryFailure = null;
        int queueOffset = 0;
        int staggerTicks = channel == CombatWeaponChannel.TORPEDO ? TORPEDO_SALVO_STAGGER_TICKS
                : (channel == CombatWeaponChannel.ANTI_SHIP_MISSILE ? MISSILE_SALVO_STAGGER_TICKS : SALVO_STAGGER_TICKS);
        UUID lockedTargetUuid = allowFcs && data.lockState().hasLock() ? data.lockState().targetUuid() : null;
        boolean salvoSubmarineAmbush = channel == CombatWeaponChannel.TORPEDO
                && CoreTacticRuntime.isTorpedoAmbushTriggered(
                        player, data, ship, player.isEyeInFluid(FluidTags.WATER), allowFcs, torpedoType, now, false);

        for (int slot : channelSlots) {
            if (data.isSlotQueuedInSalvo(slot) || !isSlotReady(data, slot, now)) continue;
            if (queueOffset == 0) {
                ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, slot, shellType, torpedoType, fallbackAim, allowFcs, null, false);
                if (outcome.isFired()) {
                    firedAny = true;
                    queueOffset++;
                    recordFcsFireIfUsed(player, data, outcome, now);
                } else {
                    primaryFailure = ShotOutcome.pickMoreInformativeFailure(primaryFailure, outcome);
                }
            } else {
                data.enqueueSalvoShot(new PlayerRiggingData.QueuedSalvoShot(
                        now + (long) queueOffset++ * staggerTicks, slot, channel, shellType, torpedoType,
                        fallbackAim, allowFcs, lockedTargetUuid, salvoSubmarineAmbush));
                firedAny = true;
            }
        }
        if (firedAny) {
            commitAndSync(player, data);
            return true;
        }
        notifyFireFailure(player, holdRepeat, primaryFailure);
        return false;
    }

    private static boolean fireRipple(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                      List<Integer> channelSlots, int selectedSlot, ShellType shellType, TorpedoType torpedoType,
                                      @Nullable Vec3 fallbackAim, boolean allowFcs, boolean holdRepeat) {
        int size = channelSlots.size();
        int startIdx = Math.max(0, channelSlots.indexOf(selectedSlot));
        ShotOutcome primaryFailure = null;
        for (int offset = 0; offset < size; offset++) {
            int idx = (startIdx + offset) % size;
            int slot = channelSlots.get(idx);
            if (!isSlotReady(data, slot, now)) continue;
            ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, slot, shellType, torpedoType, fallbackAim, allowFcs, null, false);
            if (outcome.isFired()) {
                recordFcsFireIfUsed(player, data, outcome, now);
                data.setSelectedWeaponSlot(pickNextRippleSlot(data, channelSlots, idx, now));
                commitAndSync(player, data);
                return true;
            }
            primaryFailure = ShotOutcome.pickMoreInformativeFailure(primaryFailure, outcome);
        }
        notifyFireFailure(player, holdRepeat, primaryFailure);
        return false;
    }

    private static void notifyFireFailure(ServerPlayer player, boolean holdRepeat, @Nullable ShotOutcome failure) {
        if (holdRepeat || failure == null) return;
        if (failure == ShotOutcome.MISSILE_OUT_OF_RANGE) {
            LockSensorProfile sensor = sensorProfile(player);
            boolean hasRecon = !SensorContactTracker.findActiveReconPlanes(player).isEmpty();
            double maxRange = Math.min(128.0, hasRecon
                    ? Math.max(sensor.effectiveRange(false), AircraftBallisticsMath.RECON_RELAY_MAX_RANGE)
                    : sensor.effectiveRange(false));
            player.displayClientMessage(Component.translatable(
                    "message.piranport.combat.missile_out_of_range", (int) Math.round(maxRange)), true);
        } else if (failure.messageKey != null) {
            player.displayClientMessage(Component.translatable(failure.messageKey), true);
        }
    }

    private static int pickNextRippleSlot(PlayerRiggingData data, List<Integer> channelSlots, int firedIdx, long now) {
        int size = channelSlots.size();
        for (int step = 1; step <= size; step++) {
            int cand = channelSlots.get((firedIdx + step) % size);
            if (isSlotReady(data, cand, now)) return cand;
        }
        return channelSlots.get((firedIdx + 1) % size);
    }

    public static void serverTickCombat(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now) {
        boolean dirty = false, firedFromQueue = false, lockImmediateSync = false;
        RiggingItemHandler weaponInvTick = null;
        for (int i = 0; i < PlayerRiggingData.WEAPON_WARMUP_SLOTS; i++) {
            if (data.isWeaponAwaitingAmmoReload(i)) {
                weaponInvTick = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
                if (RiggingReloadService.reconcileAwaitingAmmoReloads(player, data, weaponInvTick, now)) {
                    dirty = true;
                    lockImmediateSync = true;
                }
                break;
            }
        }

        if (data.fireControlActive()) {
            boolean hadLock = data.lockState().hasLock();
            var prevStatus = data.lockState().status();
            if (data.lockState().tickServer(player, sensorProfile(player))) {
                dirty = true;
                if (hadLock != data.lockState().hasLock() || prevStatus != data.lockState().status()) lockImmediateSync = true;
            }
            if ((now % 10L) == 0L) {
                if (weaponInvTick == null) weaponInvTick = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
                byte nextMask = RiggingDefenseController.computeSlotBlockedMask(player, data, ship, weaponInvTick);
                if (nextMask != data.slotBlockedMask()) {
                    data.setSlotBlockedMask(nextMask);
                    dirty = true;
                }
            }
        } else {
            if (data.lockState().hasLock() && data.lockState().tickFireControlGrace(player)) {
                dirty = true;
                if (!data.lockState().hasLock()) lockImmediateSync = true;
            }
            if (data.slotBlockedMask() != 0) {
                data.setSlotBlockedMask((byte) 0);
                dirty = true;
            }
        }

        SensorContactTracker.tickPlayer(player, data, now);

        var queue = data.pendingSalvoShots();
        while (!queue.isEmpty() && queue.peekFirst().fireAtTick() <= now) {
            var shot = queue.removeFirst();
            if (!data.fireControlActive() || player.containerMenu != player.inventoryMenu) {
                queue.clear();
                break;
            }
            if (weaponInvTick == null) weaponInvTick = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
            WeaponCombatSpec spec = operationalManualSpec(weaponInvTick, shot.slotIndex());
            if (spec == null || spec.combatChannel() != shot.channel()) continue;
            ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, shot.slotIndex(),
                    shot.shellType(), shot.torpedoType(), shot.fallbackAimPoint(),
                    shot.allowFcsLock(), shot.channel().isMissile() ? shot.targetUuid() : null,
                    shot.inheritedSubmarineAmbush());
            if (outcome.isFired()) {
                firedFromQueue = true;
                dirty = true;
            }
        }

        RiggingDefenseController.MawsTickResult mawsResult = RiggingDefenseController.tickMawsAndMk10AutoGuard(player, data, ship, now);
        if (mawsResult.dirty()) {
            dirty = true;
            if (mawsResult.immediateSync()) firedFromQueue = true;
        }

        boolean autoDefenseActive = (data.fireControlActive() && !data.fireControlSecondaryPaused())
                || (!data.fireControlActive() && data.sentryAutoDefense());
        if (autoDefenseActive) {
            int counter = data.secondaryScanCounter() + 1;
            if (counter >= SECONDARY_SCAN_INTERVAL_TICKS) {
                data.setSecondaryScanCounter(0);
                if (RiggingDefenseController.tickSecondaryAutoDefense(player, data, now)) dirty = true;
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
                                                     long now, int slot, ShellType shellType, TorpedoType torpedoType,
                                                     @Nullable Vec3 fallbackAimPoint, boolean allowFcsLock,
                                                     @Nullable UUID requiredTargetUuid, boolean inheritedSubmarineAmbush) {
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = operationalManualSpec(weaponInv, slot);
        if (spec == null || !isSlotReady(data, slot, now)) return ShotOutcome.SKIPPED;

        AmmunitionType requiredAmmo = spec.requiredAmmo(shellType, torpedoType);
        boolean creative = player.isCreative();
        if (!creative && countAmmo(core, requiredAmmo) < spec.ammoCostPerShot()) return ShotOutcome.NO_AMMO;

        var fitReport = data.effectiveSnapshot(now).fitReport();
        float fitDisp = (float) RiggingReloadService.unfitMultiplier(core, fitReport, slot, "unfit_dispersion_mult",
                CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_DISPERSION_MULT, RiggingFitEvaluator.UNFIT_DISPERSION_MULTIPLIER);
        float dispersionPenalty = RiggingReloadService.computeEffectiveWeaponDispersionMultiplier(player, spec, fitDisp);

        if (spec.isAntiShipMissile()) {
            return executeAntiShipMissileShot(player, data, ship, now, slot, spec, requiredAmmo,
                    weaponInv, fitReport, dispersionPenalty, allowFcsLock, requiredTargetUuid, creative);
        }
        if (spec.isAntiAirMissile()) {
            return executeAntiAirMissileShot(player, data, ship, now, slot, spec, requiredAmmo,
                    weaponInv, fitReport, dispersionPenalty, allowFcsLock, creative);
        }

        MuzzleResolver.MuzzlePose basePose = MuzzleResolver.resolve(player, ship, slot, 1.0F);
        if (spec.isTorpedo()) {
            return executeTorpedoSlotShot(player, data, ship, now, slot, spec, torpedoType, requiredAmmo,
                    weaponInv, fitReport, basePose, dispersionPenalty, allowFcsLock, creative, inheritedSubmarineAmbush);
        }

        Vec3 muzzlePos = basePose.worldPos(), aimDirection = basePose.aimDirection();
        float sigmaDeg = spec.freeSigmaDeg() * dispersionPenalty;
        boolean usedFcsLock = false, fcsTargetUnderwater = false;
        Vec3 crossingTargetPos = fallbackAimPoint;
        @Nullable Vec3 convergeAimPoint = fallbackAimPoint;
        double depthChargeFuseY = Double.NaN;

        if (spec.isMainGun()) {
            FcsLockResolver.LockedLiving locked = FcsLockResolver.resolveLockedLiving(player, data, allowFcsLock, false);
            if (locked != null) {
                BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                        muzzlePos, locked.center(), data.lockState().smoothedVelocity(), spec.muzzleSpeed(), spec.gravity());
                if (!solved.solvable()) return ShotOutcome.GUN_OUT_OF_RANGE;
                MuzzleResolver.MuzzlePose checkPose = FcsLockResolver.resolveTraversePose(player, ship, slot, solved.launchDirection());
                if (checkPose != null) {
                    if (!checkPose.withinTraverseLimits()) return ShotOutcome.TURRET_TRAVERSE_LIMITED;
                    if (checkPose.worldPos().distanceToSqr(muzzlePos) > 1.0E-4) {
                        muzzlePos = checkPose.worldPos();
                        solved = BallisticFcsSolver.solveLowArcLead(
                                muzzlePos, locked.center(), data.lockState().smoothedVelocity(), spec.muzzleSpeed(), spec.gravity());
                        if (!solved.solvable()) return ShotOutcome.GUN_OUT_OF_RANGE;
                        checkPose = FcsLockResolver.resolveTraversePose(player, ship, slot, solved.launchDirection());
                        if (!checkPose.withinTraverseLimits()) return ShotOutcome.TURRET_TRAVERSE_LIMITED;
                    }
                    muzzlePos = checkPose.worldPos();
                }
                if (FcsLockResolver.isLowArcBlocked(player, muzzlePos, solved.aimPoint(), solved.launchDirection(),
                        spec.muzzleSpeed(), spec.gravity(), solved.flightTicks())) {
                    return ShotOutcome.TRAJECTORY_BLOCKED;
                }
                aimDirection = solved.launchDirection();
                sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), locked.sensor(), dispersionPenalty);
                usedFcsLock = true;
                fcsTargetUnderwater = locked.target().isUnderWater();
                crossingTargetPos = locked.center();
                convergeAimPoint = solved.aimPoint();
            } else if (fallbackAimPoint != null) {
                Vec3 toPoint = fallbackAimPoint.subtract(muzzlePos);
                if (toPoint.lengthSqr() > 0.25) {
                    Vec3 candidateDir = toPoint.normalize();
                    MuzzleResolver.MuzzlePose freePose = FcsLockResolver.resolveTraversePose(player, ship, slot, candidateDir);
                    if (freePose == null) {
                        aimDirection = candidateDir;
                    } else if (freePose.withinTraverseLimits()) {
                        muzzlePos = freePose.worldPos();
                        aimDirection = candidateDir;
                    }
                }
            }
        } else if (spec.isDepthCharge()) {
            FcsLockResolver.LockedLiving locked = FcsLockResolver.resolveLockedLiving(player, data, allowFcsLock, false);
            if (locked != null) {
                Vec3 targetVel = data.lockState().smoothedVelocity();
                Vec3 solvePoint = locked.center(), solveVel = targetVel;
                if (locked.target().isInWater() || locked.target().isUnderWater()) {
                    double surfaceY = NavalCombatDamage.findWaterSurfaceY(player.serverLevel(), locked.center(), false);
                    if (Double.isFinite(surfaceY) && surfaceY > locked.center().y + 0.25) {
                        double sinkTicks = Math.min(40.0, (surfaceY - locked.center().y) / DepthChargeEntity.UNDERWATER_SINK_SPEED);
                        solvePoint = new Vec3(locked.center().x + targetVel.x * sinkTicks, surfaceY, locked.center().z + targetVel.z * sinkTicks);
                        solveVel = new Vec3(targetVel.x, 0.0, targetVel.z);
                    }
                    depthChargeFuseY = locked.center().y;
                }
                BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                        muzzlePos, solvePoint, solveVel, spec.muzzleSpeed(), spec.gravity());
                if (solved.solvable()) {
                    aimDirection = solved.launchDirection();
                    sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), locked.sensor(), dispersionPenalty);
                    usedFcsLock = true;
                    fcsTargetUnderwater = locked.target().isUnderWater();
                }
            }
            if (!usedFcsLock) {
                Vec3 look = player.getLookAngle();
                aimDirection = new Vec3(look.x, Math.clamp(look.y + 0.18, -0.5, 0.85), look.z).normalize();
            }
        }

        ServerLevel level = player.serverLevel();
        if (spec.isDepthCharge()) {
            Vec3 finalDir = BallisticFcsSolver.applyAngularDispersion(aimDirection, sigmaDeg, DISPERSION_RANDOM);
            DepthChargeEntity charge = DepthChargeEntity.create(level, player, muzzlePos, finalDir, spec, depthChargeFuseY);
            if (!level.addFreshEntity(charge)) return ShotOutcome.SKIPPED;
        } else {
            // 0.5.2-A 方案 A：多联主炮真物理交汇齐射 + 双层紧散布 + 整座参考伤害护甲保底 + HE 仅中心/首弹破块。
            int barrels = Math.max(1, spec.barrels());
            boolean crossingBonus = spec.isMainGun() && CoreTacticRuntime.isCrossingTheTTriggered(player, data, crossingTargetPos);
            if (barrels == 1) {
                Vec3 finalDir = BallisticFcsSolver.applyAngularDispersion(aimDirection, sigmaDeg, DISPERSION_RANDOM);
                NavalShellEntity shell = NavalShellEntity.create(level, player, muzzlePos, finalDir, spec, shellType);
                if (crossingBonus) shell.applyCrossingTheTBonus();
                if (!level.addFreshEntity(shell)) return ShotOutcome.SKIPPED;
            } else {
                float turretSigma = sigmaDeg * NavalSalvoAndArmorMath.MULTI_BARREL_TURRET_SIGMA_MULT;
                Vec3 turretDir = BallisticFcsSolver.applyAngularDispersion(aimDirection, turretSigma, DISPERSION_RANDOM);
                Vec3 horizRight = new Vec3(-turretDir.z, 0.0, turretDir.x);
                Vec3 rightAxis = horizRight.lengthSqr() > 1.0E-6 ? horizRight.normalize() : new Vec3(1.0, 0.0, 0.0);
                double convDist = convergeAimPoint != null
                        ? Math.clamp(muzzlePos.distanceTo(convergeAimPoint), 6.0, 200.0)
                        : Math.max(16.0, spec.effectiveRange() * 0.65);
                Vec3 convPoint = muzzlePos.add(turretDir.scale(convDist));
                float perBarrelDmg = NavalSalvoAndArmorMath.perBarrelBaseDamage(spec.baseDamage(), barrels);
                float turretRefDmg = spec.baseDamage();
                int primaryTerrainIdx = NavalSalvoAndArmorMath.primaryTerrainShellIndex(barrels);
                List<NavalShellEntity> spawnedShells = new ArrayList<>(barrels);
                for (int i = 0; i < barrels; i++) {
                    double latOff = NavalSalvoAndArmorMath.barrelLateralOffset(i, barrels);
                    Vec3 candidateMuzzle = muzzlePos.add(rightAxis.scale(latOff));
                    Vec3 barrelMuzzle = (NavalCombatDamage.isChunkLoaded(level, candidateMuzzle.x, candidateMuzzle.z)
                            && NavalCombatDamage.hasClearBlockLine(level, player, muzzlePos, candidateMuzzle))
                            ? candidateMuzzle : muzzlePos;
                    Vec3 toConv = convPoint.subtract(barrelMuzzle);
                    Vec3 baseBarrelDir = toConv.lengthSqr() > 1.0E-6 ? toConv.normalize() : turretDir;
                    Vec3 barrelDir = BallisticFcsSolver.applyAngularDispersion(
                            baseBarrelDir, NavalSalvoAndArmorMath.MULTI_BARREL_INNER_SIGMA_DEG, DISPERSION_RANDOM);
                    boolean allowTerrain = (shellType != ShellType.HE) || (i == primaryTerrainIdx);
                    NavalShellEntity shell = NavalShellEntity.createSalvoBarrel(
                            level, player, barrelMuzzle, barrelDir, spec, shellType,
                            perBarrelDmg, turretRefDmg, allowTerrain);
                    if (crossingBonus) shell.applyCrossingTheTBonus();
                    if (!level.addFreshEntity(shell)) {
                        spawnedShells.forEach(Entity::discard);
                        return ShotOutcome.SKIPPED;
                    }
                    spawnedShells.add(shell);
                }
            }
        }

        consumeAmmoWearAndStartReload(player, data, core, weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);
        playFireSound(level, muzzlePos, spec, shellType);
        finishShotBroadcast(player, slot, spec, requiredAmmo, muzzlePos, spec.isDepthCharge(), creative);
        return firedOutcome(usedFcsLock, fcsTargetUnderwater);
    }

    private static ShotOutcome executeTorpedoSlotShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                      long now, int slot, WeaponCombatSpec spec, TorpedoType torpedoType,
                                                      AmmunitionType requiredAmmo, RiggingItemHandler weaponInv,
                                                      RiggingFitEvaluator.FitReport fitReport,
                                                      MuzzleResolver.MuzzlePose basePose, float dispersionPenalty,
                                                      boolean allowFcsLock, boolean creative, boolean inheritedSubmarineAmbush) {
        TorpedoType effectiveType = torpedoType == null ? TorpedoType.STRAIGHT : torpedoType;
        float sigmaDeg = spec.freeSigmaDeg() * dispersionPenalty;
        boolean launchedUnderwater = player.isEyeInFluid(FluidTags.WATER);
        boolean isSubmarine = ship.type() == ShipType.SUBMARINE;
        boolean allowUnlockedAcquire = effectiveType.isGuided()
                && (!"g7e_t10_submarine".equals(spec.equipmentId().getPath()) || isSubmarine);

        Vec3 muzzlePos = basePose.worldPos();
        Vec3 aimDir = basePose.aimDirection().lengthSqr() < 1.0E-7 ? new Vec3(0.0, 0.0, 1.0) : basePose.aimDirection().normalize();
        UUID explicitLockUuid = null;
        boolean usedFcsLock = false, fcsTargetUnderwater = false;

        FcsLockResolver.LockedLiving locked = FcsLockResolver.resolveLockedLiving(player, data, allowFcsLock, true);
        if (locked != null) {
            Vec3 toTarget = locked.center().subtract(muzzlePos);
            if (toTarget.lengthSqr() > 0.25) {
                Vec3 candDir = toTarget.normalize();
                MuzzleResolver.MuzzlePose checkPose = FcsLockResolver.resolveTraversePose(player, ship, slot, candDir);
                if (checkPose != null) {
                    if (!checkPose.withinTraverseLimits()) return ShotOutcome.TORPEDO_ARC_LIMITED;
                    muzzlePos = checkPose.worldPos();
                    aimDir = checkPose.aimDirection();
                } else {
                    aimDir = candDir;
                }
            }
            sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), locked.sensor(), dispersionPenalty);
            explicitLockUuid = locked.target().getUUID();
            usedFcsLock = true;
            fcsTargetUnderwater = locked.target().isUnderWater();
        }
        if (!launchedUnderwater && aimDir.y > 0.25) {
            aimDir = new Vec3(aimDir.x, 0.15, aimDir.z).normalize();
        }

        Vec3 centerDir = BallisticFcsSolver.applyAngularDispersion(aimDir, sigmaDeg, DISPERSION_RANDOM);
        ServerLevel level = player.serverLevel();
        boolean torpedoAmbush = CoreTacticRuntime.isTorpedoAmbushTriggered(
                player, data, ship, launchedUnderwater, usedFcsLock, effectiveType, now, inheritedSubmarineAmbush);
        float[] fanAngles = TorpedoBallisticsMath.fanYawOffsetsDeg(spec.barrels());
        List<NavalTorpedoEntity> spawned = new ArrayList<>(fanAngles.length);
        for (float angleDeg : fanAngles) {
            var rot = TorpedoBallisticsMath.rotateYaw(centerDir.x, centerDir.y, centerDir.z, angleDeg);
            NavalTorpedoEntity torpedo = NavalTorpedoEntity.create(level, player, muzzlePos,
                    new Vec3(rot.x(), rot.y(), rot.z()), spec, effectiveType,
                    explicitLockUuid, launchedUnderwater, allowUnlockedAcquire);
            if (torpedoAmbush) torpedo.applyAmbushBonus();
            if (!level.addFreshEntity(torpedo)) {
                spawned.forEach(Entity::discard);
                return ShotOutcome.SKIPPED;
            }
            spawned.add(torpedo);
        }

        ItemStack core = data.internalCore();
        consumeAmmoWearAndStartReload(player, data, core, weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);
        if (isSubmarine && launchedUnderwater) {
            long revealTicks = RiggingCoreRules.hasActiveTactic(core, CoreTacticMath.TORPEDO_AMBUSH)
                    ? Math.max(10L, Math.round(CoreTacticRuntime.tacticEffect(
                            CoreTacticMath.TORPEDO_AMBUSH, "sub_reveal_ticks", CoreTacticMath.TORPEDO_AMBUSH_SUB_REVEAL_TICKS)))
                    : UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS;
            data.setStealthBrokenEndTick(now + revealTicks);
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, muzzlePos.x, muzzlePos.y, muzzlePos.z, 18, 0.45, 0.35, 0.45, 0.08);
        }
        level.playSound(null, muzzlePos.x, muzzlePos.y, muzzlePos.z,
                ModSounds.TORPEDO_LAUNCH.get(),
                SoundSource.PLAYERS, 0.95F, launchedUnderwater ? 0.86F : 1.0F);
        finishShotBroadcast(player, slot, spec, requiredAmmo, muzzlePos, true, creative);
        return firedOutcome(usedFcsLock, fcsTargetUnderwater);
    }

    private static ShotOutcome executeAntiShipMissileShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                          long now, int slot, WeaponCombatSpec spec, AmmunitionType requiredAmmo,
                                                          RiggingItemHandler weaponInv, RiggingFitEvaluator.FitReport fitReport,
                                                          float dispersionPenalty, boolean allowFcsLock,
                                                          @Nullable UUID requiredTargetUuid, boolean creative) {
        if (!allowFcsLock || !data.lockState().hasLock() || !data.lockState().lineOfSightValid()) {
            return queuedOr(requiredTargetUuid, ShotOutcome.REQUIRES_LOCK);
        }
        ServerLevel level = player.serverLevel();
        Entity locked = level.getEntity(data.lockState().targetUuid());
        if (locked == null || !locked.isAlive() || locked.isSpectator() || locked.level().dimension() != level.dimension()) {
            return queuedOr(requiredTargetUuid, ShotOutcome.REQUIRES_LOCK);
        }
        if (requiredTargetUuid != null && !requiredTargetUuid.equals(locked.getUUID())) return ShotOutcome.SKIPPED;
        if (locked.isUnderWater() || !NavalCombatDamage.isValidCombatAirTarget(
                locked, player, locked.getUUID(), NavalCombatDamage.AirTargetContext.SY1_SURFACE_LOCK, data.isWeaponsFreeMode())) {
            return queuedOr(requiredTargetUuid, ShotOutcome.INVALID_SURFACE_TARGET);
        }
        Vec3 targetCenter = locked.getBoundingBox().getCenter();
        boolean relaySight = locked instanceof LivingEntity le && SensorContactTracker.isReconRelayTargetVisible(player, le);
        double sensorCap = relaySight
                ? Math.max(sensorProfile(player).effectiveRange(false), AircraftBallisticsMath.RECON_RELAY_MAX_RANGE)
                : sensorProfile(player).effectiveRange(false);
        double maxRange = Math.min(spec.effectiveRange(), sensorCap);
        if (maxRange <= 0.0 || player.getEyePosition().distanceToSqr(targetCenter) > maxRange * maxRange) {
            return queuedOr(requiredTargetUuid, ShotOutcome.MISSILE_OUT_OF_RANGE);
        }
        if (!relaySight && !FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), targetCenter, locked)) {
            return queuedOr(requiredTargetUuid, ShotOutcome.MISSILE_TARGET_OCCLUDED);
        }

        MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(player, ship, slot, targetCenter, 1.0F);
        Vec3 origin = pose.launchOrigin(), dir = pose.launchDirection();
        if (FcsLockResolver.isMissileMuzzleWet(level, pose) && !spec.isSubmarineCapableMissile()) {
            return queuedOr(requiredTargetUuid, ShotOutcome.WET_MUZZLE);
        }
        boolean startsUnderwater = spec.isSubmarineCapableMissile() && NavalCombatDamage.isWaterAt(level, origin);
        if (FcsLockResolver.isMissileClearanceBlocked(player, origin, dir)) {
            return queuedOr(requiredTargetUuid, ShotOutcome.MISSILE_CLEARANCE_BLOCKED);
        }

        NavalMissileEntity missile = NavalMissileEntity.createAntiShip(
                level, player, origin, dir, spec, locked.getUUID(), dispersionPenalty, startsUnderwater, false);
        if (!level.addFreshEntity(missile)) return ShotOutcome.SKIPPED;

        consumeAmmoWearAndStartReload(player, data, data.internalCore(), weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);
        if (startsUnderwater && ship.type() == ShipType.SUBMARINE && player.isEyeInFluid(FluidTags.WATER)) {
            data.setStealthBrokenEndTick(now + UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS);
        }
        level.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 5, 0.12, 0.12, 0.12, 0.04);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, origin.x, origin.y, origin.z, 4, 0.15, 0.15, 0.15, 0.02);
        level.playSound(null, origin.x, origin.y, origin.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.PLAYERS, 1.15F, 0.95F);
        finishShotBroadcast(player, slot, spec, requiredAmmo, origin, false, creative);
        return ShotOutcome.FIRED_FCS_SURFACE;
    }

    private static ShotOutcome executeAntiAirMissileShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                         long now, int slot, WeaponCombatSpec spec, AmmunitionType requiredAmmo,
                                                         RiggingItemHandler weaponInv, RiggingFitEvaluator.FitReport fitReport,
                                                         float dispersionPenalty, boolean allowFcsLock, boolean creative) {
        double engageRange = Math.min(MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, spec.effectiveRange());
        Entity target = FcsLockResolver.resolveMk10Target(player, data, engageRange, allowFcsLock);
        if (target == null) return ShotOutcome.NO_AIR_TARGET;

        ServerLevel level = player.serverLevel();
        MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(
                player, ship, slot, target.getBoundingBox().getCenter(), 1.0F);
        Vec3 origin = pose.launchOrigin(), dir = pose.launchDirection();
        if (FcsLockResolver.isMissileMuzzleWet(level, pose) && !spec.isSubmarineCapableMissile()) return ShotOutcome.WET_MUZZLE;
        if (FcsLockResolver.isMissileClearanceBlocked(player, origin, dir)) return ShotOutcome.MISSILE_CLEARANCE_BLOCKED;

        NavalMissileEntity interceptor = NavalMissileEntity.createAntiAir(
                level, player, origin, dir, spec, target.getUUID(), dispersionPenalty, false, false);
        if (!level.addFreshEntity(interceptor)) return ShotOutcome.SKIPPED;

        consumeAmmoWearAndStartReload(player, data, data.internalCore(), weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);
        level.sendParticles(ParticleTypes.CLOUD, origin.x, origin.y, origin.z, 5, 0.12, 0.12, 0.12, 0.03);
        level.playSound(null, origin.x, origin.y, origin.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.PLAYERS, 1.05F, 1.20F);
        finishShotBroadcast(player, slot, spec, requiredAmmo, origin, false, creative);
        boolean explicit = allowFcsLock && data.lockState().hasLock() && target.getUUID().equals(data.lockState().targetUuid());
        return explicit ? ShotOutcome.FIRED_FCS_SURFACE : ShotOutcome.FIRED_FREE_AIM;
    }

    private static ShotOutcome queuedOr(@Nullable UUID requiredTargetUuid, ShotOutcome manualFailure) {
        return requiredTargetUuid != null ? ShotOutcome.SKIPPED : manualFailure;
    }

    private static ShotOutcome firedOutcome(boolean usedFcs, boolean underwater) {
        return usedFcs ? (underwater ? ShotOutcome.FIRED_FCS_UNDERWATER : ShotOutcome.FIRED_FCS_SURFACE) : ShotOutcome.FIRED_FREE_AIM;
    }

    static void finishShotBroadcast(ServerPlayer player, int slot, WeaponCombatSpec spec,
                                            AmmunitionType ammo, Vec3 origin, boolean underwaterStyle, boolean creative) {
        PlayerRiggingNetworking.broadcastFireEffect(player, slot, spec.barrels(), origin, underwaterStyle);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", slot,
                "weapon", spec.equipmentId(), "ammo", ammo, "cost", creative ? 0 : spec.ammoCostPerShot());
    }

    static void consumeAmmoWearAndStartReload(@Nullable ServerPlayer player, PlayerRiggingData data, ItemStack core,
                                                      RiggingItemHandler weaponInv, int slot, WeaponCombatSpec spec,
                                                      AmmunitionType requiredAmmo, RiggingFitEvaluator.FitReport fitReport,
                                                      long now, boolean creative) {
        if (!creative) {
            if (!CoreTacticRuntime.consumeAmmoReadinessFreeShot(player, data, spec, DISPERSION_RANDOM.nextDouble())) {
                consumeAmmo(core, requiredAmmo, spec.ammoCostPerShot());
            }
            ItemStack updated = weaponInv.getStackInSlot(slot).copy();
            EquipmentRules.damage(updated, spec.durabilityCost());
            if (updated.isEmpty() || weaponInv.isItemValid(slot, updated)) weaponInv.setStackInSlot(slot, updated);
            if (updated.isEmpty() || EquipmentRules.broken(updated)) data.invalidateSnapshot();
        }
        if (!creative && countAmmo(core, requiredAmmo) < spec.ammoCostPerShot()) {
            data.setWeaponReload(slot, 0L, 0);
            data.setWeaponAwaitingAmmoReload(slot, true);
        } else {
            double fitReload = RiggingReloadService.unfitMultiplier(core, fitReport, slot, "unfit_reload_mult",
                    CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT, RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER);
            if (spec.isMainGun()) {
                fitReload *= CoreTacticRuntime.effectiveOverweight(player, fitReport.overweightLevel()).reloadMultiplier();
            }
            int effectiveReload = RiggingReloadService.computeEffectiveWeaponReloadTicks(player, spec, fitReload);
            data.setWeaponReload(slot, now + effectiveReload, effectiveReload);
            data.setWeaponAwaitingAmmoReload(slot, false);
        }
    }

    static void playFireSound(ServerLevel level, Vec3 pos, WeaponCombatSpec spec, @Nullable ShellType shellType) {
        SoundEvent sound;
        float volume, pitch;
        if (spec.isDepthCharge()) {
            sound = ModSounds.DEPTH_CHARGE_LAUNCH.get(); volume = 0.95F; pitch = 0.98F;
        } else if (spec.gravity() <= 1.0E-5F) {
            sound = ModSounds.COILGUN_FIRE.get(); volume = 0.95F; pitch = 1.0F;
        } else if (spec.barrels() >= 3 && spec.baseDamage() >= 28.0F) {
            sound = ModSounds.GUN_FIRE_HEAVY.get(); volume = 1.35F; pitch = 0.98F;
        } else if (shellType == ShellType.AA) {
            sound = ModSounds.AA_FIRE.get(); volume = 0.95F; pitch = 0.96F;
        } else if (spec.baseDamage() >= 15.0F) {
            sound = ModSounds.GUN_FIRE_MEDIUM.get(); volume = 1.08F; pitch = 1.0F;
        } else {
            sound = ModSounds.GUN_FIRE_LIGHT.get(); volume = 0.95F; pitch = 1.0F;
        }
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    static boolean canAdjustTacticalSettings(ServerPlayer player, boolean requireFireControl) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()
                || player.containerMenu != player.inventoryMenu || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        return data.transformed() && data.hasCore() && (!requireFireControl || data.fireControlActive());
    }

    static int resolveActiveSlot(PlayerRiggingData data) {
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        int selected = data.selectedWeaponSlot();
        if (operationalManualSpec(weaponInv, selected) != null) return selected;
        List<Integer> active = collectActiveManualSlots(data.internalCore());
        if (active.isEmpty()) return -1;
        data.setSelectedWeaponSlot(active.get(0));
        return active.get(0);
    }

    static List<Integer> collectActiveManualSlots(ItemStack core) {
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        List<Integer> list = new ArrayList<>(slots);
        for (int i = 0; i < slots; i++) {
            if (operationalManualSpec(weaponInv, i) != null) list.add(i);
        }
        return list;
    }

    static List<Integer> collectChannelSlots(RiggingItemHandler weaponInv, WeaponCombatSpec selectedSpec) {
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        List<Integer> list = new ArrayList<>(slots);
        CombatWeaponChannel targetChannel = selectedSpec.combatChannel();
        for (int i = 0; i < slots; i++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, i);
            if (spec != null && spec.combatChannel() == targetChannel) list.add(i);
        }
        return list;
    }

    static @Nullable WeaponCombatSpec operationalManualSpec(RiggingItemHandler inv, int slot) {
        if (slot < 0 || slot >= inv.getSlots()) return null;
        ItemStack stack = inv.getStackInSlot(slot);
        if (!inv.isItemValid(slot, stack) || !EquipmentRules.operational(stack)) return null;
        return EquipmentRules.definition(stack)
                .flatMap(def -> WeaponCombatCatalog.find(def.id()))
                .filter(spec -> spec.combatChannel().isActiveManualChannel())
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

    static int consumeAmmo(ItemStack core, AmmunitionType type, int amount) {
        if (amount <= 0) return 0;
        var ammoInv = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION);
        int remaining = amount;
        for (int i = 0; i < ammoInv.getSlots() && remaining > 0; i++) {
            ItemStack stack = ammoInv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof AmmunitionItem item && item.type() == type) {
                remaining -= ammoInv.extractItem(i, Math.min(remaining, stack.getCount()), false).getCount();
            }
        }
        return amount - remaining;
    }

    static @Nullable Item ammoItemFor(AmmunitionType type) {
        if (type == null) return null;
        return switch (type) {
            case HIGH_EXPLOSIVE_SHELL -> ModItems.HIGH_EXPLOSIVE_SHELL.get();
            case ARMOR_PIERCING_SHELL -> ModItems.ARMOR_PIERCING_SHELL.get();
            case ANTI_AIRCRAFT_SHELL -> ModItems.ANTI_AIRCRAFT_SHELL.get();
            case DEPTH_CHARGE -> ModItems.DEPTH_CHARGE.get();
            case STRAIGHT_RUNNING_TORPEDO -> ModItems.STRAIGHT_RUNNING_TORPEDO.get();
            case GUIDED_TORPEDO -> ModItems.GUIDED_TORPEDO.get();
            case ANTI_SHIP_MISSILE -> ModItems.ANTI_SHIP_MISSILE.get();
            case ANTI_AIRCRAFT_MISSILE -> ModItems.ANTI_AIRCRAFT_MISSILE.get();
        };
    }
}
