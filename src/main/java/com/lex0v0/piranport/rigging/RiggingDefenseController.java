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

// 舰装自动近防与防空护卫控制器：MAWS 告警、MK-10 自动拦截、炮塔遮挡掩码与副炮自卫防空。
final class RiggingDefenseController {
    private RiggingDefenseController() {}

    record ReadySecondary(int slot, WeaponCombatSpec spec) {}
    record MawsTickResult(boolean dirty, boolean immediateSync) {}

    static MawsTickResult tickMawsAndMk10AutoGuard(ServerPlayer player, PlayerRiggingData data,
                                                           ShipDefinition ship, long now) {
        boolean dirty = false, immediateSync = false;
        ServerLevel level = player.serverLevel();
        if (data.activeAutoInterceptorUuid() != null) {
            Entity existing = level.getEntity(data.activeAutoInterceptorUuid());
            if (!(existing instanceof NavalMissileEntity m) || m.isTerminated()) {
                data.setActiveAutoInterceptorUuid(null);
                dirty = true;
            }
        }

        boolean mawsEnabled = Config.ENABLE_MAWS_WARNING.get();
        boolean autoGuardEnabled = data.isMissileAutoGuardEnabled();
        NavalMissileEntity bestMawsMissile = null;
        double bestMawsScore = Double.MAX_VALUE;
        record AutoInterceptCandidate(NavalMissileEntity missile, double predictedImpactTicks) {}
        List<AutoInterceptCandidate> autoCandidates = null;

        if ((mawsEnabled || autoGuardEnabled) && ActiveAirspaceIndex.hasMissiles(level)) {
            List<NavalMissileEntity> hostileMissiles = ActiveAirspaceIndex.collectMissiles(
                    level, player.getBoundingBox().inflate(MissileBallisticsMath.MAWS_DETECT_RANGE),
                    m -> m.isAntiShip() && m.canBeAutoInterceptedBy(player));
            AABB hitbox = player.getBoundingBox();
            Vec3 playerVel = player.getDeltaMovement();
            for (NavalMissileEntity missile : hostileMissiles) {
                var assessment = MissileBallisticsMath.assessThreat(
                        missile.position(), missile.getDeltaMovement(), missile.remainingTicks(),
                        player.getUUID().equals(missile.targetUuid()), hitbox, playerVel, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
                if (mawsEnabled && assessment.mawsAlert()) {
                    double score = missile.position().distanceToSqr(hitbox.getCenter());
                    if (score < bestMawsScore) {
                        bestMawsScore = score;
                        bestMawsMissile = missile;
                    }
                }
                if (autoGuardEnabled && assessment.autoInterceptQualified() && FcsLockResolver.hasAirTargetLineOfSight(player, missile)) {
                    if (autoCandidates == null) autoCandidates = new ArrayList<>(4);
                    autoCandidates.add(new AutoInterceptCandidate(missile, assessment.predictedImpactTicks()));
                }
            }
        }

        PlayerRiggingData.MawsThreatSnapshot prevMaws = data.mawsThreat();
        if (mawsEnabled && bestMawsMissile != null) {
            Vec3 mPos = bestMawsMissile.position();
            int distMeters = Math.max(0, (int) Math.round(player.getEyePosition().distanceTo(mPos)));
            data.setMawsThreat(new PlayerRiggingData.MawsThreatSnapshot(bestMawsMissile.getId(), mPos.x, mPos.y, mPos.z, distMeters));
            dirty = true;
            if (prevMaws == null || prevMaws.missileEntityId() != bestMawsMissile.getId()) immediateSync = true;
            if (data.tryConsumeMawsAlertCooldown(bestMawsMissile.getUUID(), now, PlayerRiggingCombatController.MAWS_ALERT_SOUND_COOLDOWN_TICKS)) {
                player.playNotifySound(ModSounds.MAWS_ALERT.get(), SoundSource.PLAYERS, 0.78F, 1.0F);
            }
        } else if (prevMaws != null) {
            data.setMawsThreat(null);
            dirty = true;
            immediateSync = true;
        }

        int nextThreatId = data.mk10ThreatEntityId();
        boolean trackMk10 = data.fireControlActive() && data.effectiveSnapshot(now).hasInstalledMk10()
                && isSelectedSlotAntiAirMissile(data);
        if (!trackMk10) {
            nextThreatId = -1;
        } else if ((now & 3L) == 0L || nextThreatId < 0) {
            Entity threat = FcsLockResolver.resolveMk10Target(player, data, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, true);
            nextThreatId = threat != null ? threat.getId() : -1;
        }
        if (nextThreatId != data.mk10ThreatEntityId()) {
            data.setMk10ThreatEntityId(nextThreatId);
            dirty = true;
        }

        if (autoGuardEnabled && data.transformed() && !player.isEyeInFluid(FluidTags.WATER)
                && autoCandidates != null && !autoCandidates.isEmpty()
                && now >= data.mk10AutoGuardCooldownEndTick() && data.activeAutoInterceptorUuid() == null) {
            if (autoCandidates.size() > 1) autoCandidates.sort(Comparator.comparingDouble(AutoInterceptCandidate::predictedImpactTicks));
            for (var candidate : autoCandidates) {
                if (tryFireMk10AutoIntercept(player, data, ship, now, candidate.missile())) {
                    dirty = true;
                    immediateSync = true;
                    break;
                }
            }
        }
        return new MawsTickResult(dirty, immediateSync);
    }

    static boolean tryFireMk10AutoIntercept(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                     long now, NavalMissileEntity incoming) {
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        var fitReport = data.effectiveSnapshot(now).fitReport();
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        boolean creative = player.isCreative();
        ServerLevel level = player.serverLevel();
        Vec3 targetCenter = incoming.position();

        int chosenSlot = -1;
        WeaponCombatSpec chosenSpec = null;
        MuzzleResolver.MissileLaunchPose chosenPose = null;
        for (int pass = 0; pass < 2 && chosenSlot < 0; pass++) {
            boolean allowUnfit = (pass == 1);
            for (int slot = 0; slot < slots; slot++) {
                WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(weaponInv, slot);
                if (spec == null || !spec.isAntiAirMissile() || fitReport.isWeaponUnfit(slot) != allowUnfit
                        || data.isSlotQueuedInSalvo(slot) || !PlayerRiggingCombatController.isSlotReady(data, slot, now)) continue;
                if (!creative && PlayerRiggingCombatController.countAmmo(core, AmmunitionType.ANTI_AIRCRAFT_MISSILE) < spec.ammoCostPerShot()) continue;
                MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(player, ship, slot, targetCenter, 1.0F);
                Vec3 origin = pose.launchOrigin(), dir = pose.launchDirection();
                if ((FcsLockResolver.isMissileMuzzleWet(level, pose) && !spec.isSubmarineCapableMissile())
                        || FcsLockResolver.isMissileClearanceBlocked(player, origin, dir)
                        || !NavalCombatDamage.hasClearBlockLine(level, player, origin, targetCenter)
                        || !MissileBallisticsMath.canMk10KinematicIntercept(origin, dir, targetCenter, incoming.getDeltaMovement(),
                                incoming.remainingTicks(), spec.effectiveRange(), spec.aaProximityRadius(),
                                player.getBoundingBox(), player.getDeltaMovement())) continue;
                chosenSlot = slot;
                chosenSpec = spec;
                chosenPose = pose;
                break;
            }
        }
        if (chosenSlot < 0 || chosenSpec == null || chosenPose == null) return false;

        boolean lightEquip = RiggingCoreRules.hasActiveTactic(core, CoreTacticMath.LIGHT_EQUIPMENT);
        Vec3 origin = chosenPose.launchOrigin();
        NavalMissileEntity interceptor = NavalMissileEntity.createAntiAir(
                level, player, origin, chosenPose.launchDirection(), chosenSpec,
                incoming.getUUID(), fitReport.weaponDispersionMultiplier(chosenSlot, lightEquip), true, false);
        if (!level.addFreshEntity(interceptor)) return false;

        PlayerRiggingCombatController.consumeAmmoWearAndStartReload(player, data, core, weaponInv, chosenSlot, chosenSpec,
                AmmunitionType.ANTI_AIRCRAFT_MISSILE, fitReport, now, creative);
        data.setMk10AutoGuardCooldownEndTick(now + Math.max(20, Config.MK10_AUTO_GUARD_COOLDOWN_TICKS.get()));
        data.setActiveAutoInterceptorUuid(interceptor.getUUID());
        level.sendParticles(ParticleTypes.CLOUD, origin.x, origin.y, origin.z, 5, 0.12, 0.12, 0.12, 0.03);
        level.playSound(null, origin.x, origin.y, origin.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.PLAYERS, 1.05F, 1.28F);
        PlayerRiggingNetworking.broadcastFireEffect(player, chosenSlot, chosenSpec.barrels(), origin, false);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", chosenSlot, "mk10_auto_intercept", incoming.getUUID());
        return true;
    }

    static boolean isSelectedSlotAntiAirMissile(PlayerRiggingData data) {
        WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(
                RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS), data.selectedWeaponSlot());
        return spec != null && spec.isAntiAirMissile();
    }

    static byte computeSlotBlockedMask(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                               RiggingItemHandler weaponInv) {
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        LivingEntity lockedLiving = (data.lockState().hasLock() && data.lockState().lineOfSightValid()
                && player.serverLevel().getEntity(data.lockState().targetUuid()) instanceof LivingEntity le && le.isAlive())
                ? le : null;
        Vec3 targetCenter = lockedLiving != null ? lockedLiving.getBoundingBox().getCenter() : null;
        Vec3 targetVel = data.lockState().smoothedVelocity();
        int mask = 0;
        for (int slot = 0; slot < slots; slot++) {
            WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(weaponInv, slot);
            if (spec == null) continue;
            boolean blocked = false;
            if (spec.isMissile()) {
                var pose = MuzzleResolver.resolveMissileLaunchPose(player, ship, slot, targetCenter, 1.0F);
                blocked = (!spec.isSubmarineCapableMissile() && FcsLockResolver.isMissileMuzzleWet(player.serverLevel(), pose))
                        || FcsLockResolver.isMissileClearanceBlocked(player, pose.launchOrigin(), pose.launchDirection());
                if (!blocked && spec.isAntiShipMissile()) {
                    if (lockedLiving == null || lockedLiving.isUnderWater() || !NavalCombatDamage.isValidCombatAirTarget(
                            lockedLiving, player, lockedLiving.getUUID(), NavalCombatDamage.AirTargetContext.SY1_SURFACE_LOCK)) {
                        blocked = true;
                    } else {
                        double maxRange = Math.min(spec.effectiveRange(), PlayerRiggingCombatController.sensorProfile(player).effectiveRange(false));
                        blocked = maxRange <= 0.0 || player.getEyePosition().distanceToSqr(targetCenter) > maxRange * maxRange;
                    }
                }
            } else if (targetCenter != null && spec.isTorpedo()) {
                Vec3 toTarget = targetCenter.subtract(MuzzleResolver.resolve(player, ship, slot, 1.0F).worldPos());
                if (toTarget.lengthSqr() > 0.25) {
                    var check = FcsLockResolver.resolveTraversePose(player, ship, slot, toTarget.normalize());
                    blocked = check != null && !check.withinTraverseLimits();
                }
            } else if (targetCenter != null && spec.isMainGun()) {
                Vec3 muzzlePos = MuzzleResolver.resolve(player, ship, slot, 1.0F).worldPos();
                var solved = BallisticFcsSolver.solveLowArcLead(muzzlePos, targetCenter, targetVel, spec.muzzleSpeed(), spec.gravity());
                if (!solved.solvable()) {
                    blocked = true;
                } else {
                    var check = FcsLockResolver.resolveTraversePose(player, ship, slot, solved.launchDirection());
                    blocked = check != null && !check.withinTraverseLimits();
                }
            }
            if (blocked) mask |= (1 << slot);
        }
        return (byte) mask;
    }

    static boolean tickSecondaryAutoDefense(ServerPlayer player, PlayerRiggingData data, long now) {
        ItemStack core = data.internalCore();
        var equipInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        int eqSlots = Math.min(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS, equipInv.getSlots());
        List<ReadySecondary> readySecondaries = new ArrayList<>(eqSlots);
        for (int i = 0; i < eqSlots; i++) {
            if (data.warmupEndTick(RiggingRegion.EQUIPMENT, i) > now || data.secondaryReloadEndTick(i) > now) continue;
            ItemStack stack = equipInv.getStackInSlot(i);
            if (!equipInv.isItemValid(i, stack) || !EquipmentRules.operational(stack)) continue;
            int slot = i;
            EquipmentRules.definition(stack).flatMap(def -> WeaponCombatCatalog.find(def.id()))
                    .filter(WeaponCombatSpec::isSecondary)
                    .ifPresent(s -> readySecondaries.add(new ReadySecondary(slot, s)));
        }
        if (readySecondaries.isEmpty()) return false;

        double secRange = PlayerRiggingCombatController.sensorProfile(player).secondaryRange();
        boolean anyAntiMissile = false;
        boolean anyNonAntiMissile = false;
        for (ReadySecondary ready : readySecondaries) {
            if (ready.spec().canInterceptMissiles()) anyAntiMissile = true;
            else anyNonAntiMissile = true;
        }
        FcsLockResolver.SecondaryTargetHit antiMissileHit = anyAntiMissile
                ? FcsLockResolver.findSecondaryTarget(player, secRange, true) : null;
        FcsLockResolver.SecondaryTargetHit nonMissileHit = null;
        if (anyNonAntiMissile) {
            nonMissileHit = (antiMissileHit != null && !(antiMissileHit.target() instanceof NavalMissileEntity))
                    ? antiMissileHit
                    : FcsLockResolver.findSecondaryTarget(player, secRange, false);
        }
        if (antiMissileHit == null && nonMissileHit == null) return false;
        boolean creative = player.isCreative();
        ServerLevel level = player.serverLevel();
        float bodyRad = player.yBodyRot * Mth.DEG_TO_RAD;
        double rightX = -Mth.cos(bodyRad), rightZ = -Mth.sin(bodyRad);
        boolean firedAny = false;

        for (ReadySecondary ready : readySecondaries) {
            WeaponCombatSpec spec = ready.spec();
            FcsLockResolver.SecondaryTargetHit targetHit = spec.canInterceptMissiles() ? antiMissileHit : nonMissileHit;
            if (targetHit == null) continue;
            if (!creative && PlayerRiggingCombatController.countAmmo(core, AmmunitionType.ANTI_AIRCRAFT_SHELL) < spec.ammoCostPerShot()) continue;
            Vec3 targetCenter = targetHit.aimPoint(), targetVel = targetHit.target().getDeltaMovement();
            double sideSign = (ready.slot() & 1) == 0 ? 1.0 : -1.0;
            Vec3 eye = player.getEyePosition();
            Vec3 candidateOrigin = eye.add(rightX * 0.65 * sideSign, -0.35, rightZ * 0.65 * sideSign);
            HitResult sideClip = level.clip(new ClipContext(eye, candidateOrigin, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 origin = sideClip.getType() == HitResult.Type.BLOCK ? eye.add(0.0, -0.25, 0.0) : candidateOrigin;
            var solved = BallisticFcsSolver.solveLowArcLead(origin, targetCenter, targetVel, spec.muzzleSpeed(), spec.gravity());
            Vec3 dir = solved.solvable() ? solved.launchDirection() : targetCenter.subtract(origin).normalize();
            NavalShellEntity shell = NavalShellEntity.create(level, player, origin,
                    BallisticFcsSolver.applyAngularDispersion(dir, spec.lockedSigmaDeg(), PlayerRiggingCombatController.DISPERSION_RANDOM), spec, ShellType.AA);
            if (!level.addFreshEntity(shell)) continue;
            if (!creative) {
                PlayerRiggingCombatController.consumeAmmo(core, AmmunitionType.ANTI_AIRCRAFT_SHELL, spec.ammoCostPerShot());
                ItemStack updated = equipInv.getStackInSlot(ready.slot()).copy();
                EquipmentRules.damage(updated, spec.durabilityCost());
                if (updated.isEmpty() || equipInv.isItemValid(ready.slot(), updated)) equipInv.setStackInSlot(ready.slot(), updated);
            }
            int effectiveSecReload = PlayerRiggingCombatController.computeEffectiveSecondaryReloadTicks(player, spec);
            data.setSecondaryReload(ready.slot(), now + effectiveSecReload, effectiveSecReload);
            level.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 3, 0.08, 0.08, 0.08, 0.03);
            level.sendParticles(ParticleTypes.SMOKE, origin.x, origin.y, origin.z, 2, 0.08, 0.08, 0.08, 0.02);
            level.playSound(null, origin.x, origin.y, origin.z, ModSounds.AA_FIRE.get(), SoundSource.PLAYERS, 0.72F, 1.05F);
            firedAny = true;
        }
        return firedAny;
    }

}
