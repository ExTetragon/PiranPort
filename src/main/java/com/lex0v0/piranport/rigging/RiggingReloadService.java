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

// 舰装火控装填、传感器加成与弹种/射模式切换服务（供 PlayerRiggingCombatController 委派）。
final class RiggingReloadService {
    private RiggingReloadService() {}

    // 按当前有效雷达、声呐与工程局科技实时派生火控传感器档案；未变身或无有效核心时回退光学 48 格基准。
    static LockSensorProfile sensorProfile(Player player) {
        if (!PlayerRiggingRules.hasData(player)) return LockSensorProfile.OPTICAL_DEFAULT;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return LockSensorProfile.OPTICAL_DEFAULT;
        long now = player instanceof ServerPlayer sp
                ? PlayerRiggingRules.overworldGameTime(sp)
                : player.level() != null ? player.level().getGameTime() : 0L;
        return applyEngineeringSensorBonuses(player, data.effectiveSnapshot(now).sensorProfile());
    }

    static LockSensorProfile applyEngineeringSensorBonuses(@Nullable Player player, LockSensorProfile base) {
        if (player == null || base == null) return base == null ? LockSensorProfile.OPTICAL_DEFAULT : base;
        var bonuses = EngineeringAttributeApplier.bonusesFor(player);
        double rangeMult = 1.0 + Math.max(0.0, bonuses.effectValue("sensor_range"));
        double convMult = 1.0 + Math.max(0.0, bonuses.effectValue("fire_control_convergence"));
        double envSurfaceMult = (player instanceof ServerPlayer sp)
                ? com.lex0v0.piranport.content.campaign.SeaEnvironmentModifier.playerSurfaceDetectionMultiplier(sp)
                : 1.0;
        if (rangeMult <= 1.000001 && convMult <= 1.000001 && envSurfaceMult >= 0.999999) return base;
        return new LockSensorProfile(
                base.maxLockRange() * rangeMult * envSurfaceMult,
                (float) (base.convergeSpeedMultiplier() * convMult),
                base.canTrackUnderwater(),
                base.maxUnderwaterLockRange() * rangeMult,
                base.secondaryRange() * rangeMult);
    }

    static boolean isHeavyMainGun(WeaponCombatSpec spec) {
        return spec != null && spec.isMainGun() && EquipmentDefinitions.find(spec.equipmentId())
                .flatMap(EquipmentDefinition::gunClass)
                .map(gc -> gc == GunClass.LARGE)
                .orElse(false);
    }

    // 开火、切弹、补弹和在装维修共享一次完整装填的倍率，预热与切弹比例由调用方处理。
    static int fullReloadTicks(@Nullable ServerPlayer player, ItemStack core, WeaponCombatSpec spec,
                               RiggingFitEvaluator.FitReport fit, int slot) {
        double mult = unfitReload(core, fit, slot);
        if (spec.isMainGun()) {
            mult *= CoreTacticRuntime.effectiveOverweight(player, fit.overweightLevel()).reloadMultiplier();
        }
        return computeEffectiveWeaponReloadTicks(player, spec, mult);
    }

    static int computeEffectiveWeaponReloadTicks(@Nullable ServerPlayer player, WeaponCombatSpec spec, double fitMultiplier) {
        double mult = fitMultiplier;
        if (player != null && spec != null) {
            var bonuses = EngineeringAttributeApplier.bonusesFor(player);
            if (spec.isTorpedo() || spec.isDepthCharge()) {
                mult *= 1.0 + bonuses.effectValue("asw_reload");
            } else if (isHeavyMainGun(spec)) {
                mult *= 1.0 + bonuses.effectValue("heavy_gun_reload");
            }
            mult *= CoreTacticMath.proficiencyReloadMultiplier(CoreTacticRuntime.activeProficiency(player));
            if (CoreTacticRuntime.isUnsinkableActive(player) && (spec.isMainGun() || spec.isTorpedo())) {
                mult *= Math.clamp(CoreTacticRuntime.tacticEffect(
                        CoreTacticMath.UNSINKABLE_LEGEND, "reload_mult", CoreTacticMath.UNSINKABLE_RELOAD_MULT), 0.25, 1.5);
            }
            var rationReload = player.getEffect(com.lex0v0.piranport.registry.ModMobEffects.RATION_RELOAD);
            if (rationReload != null) {
                mult *= com.lex0v0.piranport.content.effect.NavalRationMobEffect
                        .reloadMultiplier(rationReload.getAmplifier());
            }
        }
        return Math.max(1, (int) Math.round(spec.reloadTicks() * Math.max(0.25, mult)));
    }

    static float computeEffectiveWeaponDispersionMultiplier(@Nullable ServerPlayer player, WeaponCombatSpec spec, float fitPenalty) {
        double mult = fitPenalty;
        if (player != null && spec != null) {
            var bonuses = EngineeringAttributeApplier.bonusesFor(player);
            if (spec.isTorpedo() || spec.isDepthCharge()) {
                mult *= 1.0 + bonuses.effectValue("asw_dispersion");
            } else if (isHeavyMainGun(spec)) {
                mult *= 1.0 + bonuses.effectValue("heavy_gun_dispersion");
            }
            if (spec.isMainGun() && PlayerRiggingRules.hasData(player)) {
                PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
                boolean sprinting = data.transformed() && data.cruiseGear() == CruiseGear.SPRINT;
                boolean exempt = CoreTacticRuntime.isAssaultFormationActive(player, data)
                        && CoreTacticRuntime.tacticEffect(CoreTacticMath.ASSAULT_FORMATION, "exempt_sprint_dispersion", 1.0) > 0.5;
                mult *= CoreTacticMath.sprintMainGunDispersionMultiplier(sprinting, exempt);
            }
        }
        return (float) Math.max(0.25, mult);
    }

    static int computeEffectiveSecondaryReloadTicks(@Nullable ServerPlayer player, WeaponCombatSpec spec) {
        double mult = 1.0;
        if (player != null && spec != null) {
            mult += EngineeringAttributeApplier.bonusesFor(player).effectValue("secondary_reload");
            mult *= CoreTacticMath.proficiencyReloadMultiplier(CoreTacticRuntime.activeProficiency(player));
            if (PlayerRiggingRules.hasData(player)
                    && CoreTacticRuntime.isAaBarrageActive(player, player.getData(ModAttachments.PLAYER_RIGGING))) {
                mult *= Math.clamp(CoreTacticRuntime.tacticEffect(
                        CoreTacticMath.AA_BARRAGE, "secondary_reload_mult", CoreTacticMath.AA_BARRAGE_SECONDARY_RELOAD_MULT),
                        0.25, 1.5);
            }
            var rationReload = player.getEffect(com.lex0v0.piranport.registry.ModMobEffects.RATION_RELOAD);
            if (rationReload != null) {
                mult *= com.lex0v0.piranport.content.effect.NavalRationMobEffect
                        .reloadMultiplier(rationReload.getAmplifier());
            }
        }
        return Math.max(1, (int) Math.round(spec.reloadTicks() * Math.max(0.25, mult)));
    }

    static double unfitReload(ItemStack core, RiggingFitEvaluator.FitReport fit, int slot) {
        return unfitMultiplier(core, fit, slot, "unfit_reload_mult",
                CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT, RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER);
    }

    static float unfitDispersion(ItemStack core, RiggingFitEvaluator.FitReport fit, int slot) {
        return (float) unfitMultiplier(core, fit, slot, "unfit_dispersion_mult",
                CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_DISPERSION_MULT, RiggingFitEvaluator.UNFIT_DISPERSION_MULTIPLIER);
    }

    private static double unfitMultiplier(ItemStack core, RiggingFitEvaluator.FitReport fitReport, int slot,
                                          String tacticKey, double tacticFallback, double defaultUnfit) {
        if (!fitReport.isWeaponUnfit(slot)) return 1.0;
        if (!RiggingCoreRules.hasActiveTactic(core, CoreTacticMath.LIGHT_EQUIPMENT)) return defaultUnfit;
        return Math.clamp(CoreTacticRuntime.tacticEffect(CoreTacticMath.LIGHT_EQUIPMENT, tacticKey, tacticFallback), 1.0, 2.5);
    }


    static boolean cycleShellType(ServerPlayer player, int expectedSlot) {
        if (!PlayerRiggingCombatController.canAdjustTacticalSettings(player, true)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = PlayerRiggingCombatController.resolveExpectedSlot(player, data, expectedSlot);
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(weaponInv, selectedSlot);
        if (spec == null || spec.isDepthCharge() || spec.isAntiShipMissile()) return false;
        if (spec.isAircraft()) return PlayerRiggingAircraftController.cycleFighterTacticalMode(player, data, selectedSlot);
        if (spec.isAntiAirMissile()) return PlayerRiggingCombatController.toggleMissileAutoGuard(player);

        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean creative = player.getAbilities().instabuild;
        if (spec.isTorpedo()) {
            TorpedoType cur = data.selectedTorpedoType();
            TorpedoType next = creative ? cur.toggle() : findNextUsableTorpedoType(core, cur, spec.ammoCostPerShot());
            if (next == null) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
                return false;
            }
            return applyTorpedoTypeSwitch(player, data, weaponInv, now, creative, next);
        }
        ShellType cur = data.selectedShellType();
        ShellType next = creative ? cur.next() : findNextUsableShellType(core, cur, spec.ammoCostPerShot());
        if (next == null) {
            player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
            return false;
        }
        return applyShellTypeSwitch(player, data, weaponInv, now, creative, next);
    }

    static boolean toggleFireMode(ServerPlayer player, int expectedSlot) {
        if (!PlayerRiggingCombatController.canAdjustTacticalSettings(player, true)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = PlayerRiggingCombatController.resolveExpectedSlot(player, data, expectedSlot);
        WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS), selectedSlot);
        if (spec == null || spec.isAntiAirMissile() || spec.isAircraft()) return false;
        FireMode next = spec.isAntiShipMissile() ? data.missileFireMode().toggle() : data.fireMode().toggle();
        return applyFireModeSwitch(player, data, spec, next);
    }

    static boolean setShellType(ServerPlayer player, int expectedSlot, ShellType target) {
        if (!PlayerRiggingCombatController.canAdjustTacticalSettings(player, false) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = PlayerRiggingCombatController.resolveExpectedSlot(player, data, expectedSlot);
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(weaponInv, selectedSlot);
        if (spec == null || !spec.isMainGun() || data.selectedShellType() == target) return false;
        boolean creative = player.getAbilities().instabuild;
        if (!creative && PlayerRiggingCombatController.countAmmo(core, target.ammunitionType()) < Math.max(1, spec.ammoCostPerShot())) {
            player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
            return false;
        }
        return applyShellTypeSwitch(player, data, weaponInv, PlayerRiggingRules.overworldGameTime(player), creative, target);
    }

    static boolean setTorpedoType(ServerPlayer player, int expectedSlot, TorpedoType target) {
        if (!PlayerRiggingCombatController.canAdjustTacticalSettings(player, false) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = PlayerRiggingCombatController.resolveExpectedSlot(player, data, expectedSlot);
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(weaponInv, selectedSlot);
        if (spec == null || !spec.isTorpedo() || data.selectedTorpedoType() == target) return false;
        boolean creative = player.getAbilities().instabuild;
        if (!creative && PlayerRiggingCombatController.countAmmo(core, target.ammunitionType()) < Math.max(1, spec.ammoCostPerShot())) {
            player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
            return false;
        }
        return applyTorpedoTypeSwitch(player, data, weaponInv, PlayerRiggingRules.overworldGameTime(player), creative, target);
    }

    static boolean setFireMode(ServerPlayer player, int expectedSlot, FireMode target) {
        if (!PlayerRiggingCombatController.canAdjustTacticalSettings(player, false) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = PlayerRiggingCombatController.resolveExpectedSlot(player, data, expectedSlot);
        WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS), selectedSlot);
        if (spec == null || spec.isAntiAirMissile() || spec.isAircraft()) return false;
        return applyFireModeSwitch(player, data, spec, target);
    }

    static boolean setFighterTacticalMode(ServerPlayer player, int expectedSlot, AircraftTacticalMode target) {
        if (!PlayerRiggingCombatController.canAdjustTacticalSettings(player, false) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = PlayerRiggingCombatController.resolveExpectedSlot(player, data, expectedSlot);
        return selectedSlot >= 0 && PlayerRiggingAircraftController.setFighterTacticalMode(player, data, selectedSlot, target);
    }


    static boolean applyShellTypeSwitch(ServerPlayer player, PlayerRiggingData data,
                                                RiggingItemHandler weaponInv, long now, boolean creative, ShellType next) {
        data.setSelectedShellType(next);
        data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.MAIN_GUN);
        resetChannelReloads(player, data, weaponInv, now, true, false, creative);
        return PlayerRiggingCombatController.commitAndNotify(player, data, Component.translatable(
                "message.piranport.combat.shell_switched", Component.translatable(next.translationKey())));
    }

    static boolean applyTorpedoTypeSwitch(ServerPlayer player, PlayerRiggingData data,
                                                  RiggingItemHandler weaponInv, long now, boolean creative, TorpedoType next) {
        data.setSelectedTorpedoType(next);
        data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.TORPEDO);
        resetChannelReloads(player, data, weaponInv, now, false, true, creative);
        return PlayerRiggingCombatController.commitAndNotify(player, data, Component.translatable(
                "message.piranport.combat.torpedo_switched", Component.translatable(next.translationKey())));
    }

    static boolean applyFireModeSwitch(ServerPlayer player, PlayerRiggingData data,
                                               WeaponCombatSpec spec, FireMode target) {
        if (spec.isAntiShipMissile()) {
            if (data.missileFireMode() == target) return false;
            data.setMissileFireMode(target);
            data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.ANTI_SHIP_MISSILE);
            return PlayerRiggingCombatController.commitAndNotify(player, data, Component.translatable(
                    "message.piranport.combat.missile_mode_switched", Component.translatable(target.translationKey())));
        }
        if (data.fireMode() == target) return false;
        data.setFireMode(target);
        data.pendingSalvoShots().removeIf(shot -> !shot.channel().isMissile());
        return PlayerRiggingCombatController.commitAndNotify(player, data, Component.translatable(
                "message.piranport.combat.mode_switched", Component.translatable(target.translationKey())));
    }

    static @Nullable ShellType findNextUsableShellType(ItemStack core, ShellType current, int minCost) {
        int required = Math.max(1, minCost);
        ShellType cand = current.next();
        for (int tries = 0; tries < ShellType.values().length - 1; tries++, cand = cand.next()) {
            if (cand != current && PlayerRiggingCombatController.countAmmo(core, cand.ammunitionType()) >= required) return cand;
        }
        return null;
    }

    static @Nullable TorpedoType findNextUsableTorpedoType(ItemStack core, TorpedoType current, int minCost) {
        TorpedoType cand = current.toggle();
        return cand != current && PlayerRiggingCombatController.countAmmo(core, cand.ammunitionType()) >= Math.max(1, minCost) ? cand : null;
    }

    static AmmunitionType requiredAmmoFor(WeaponCombatSpec spec, PlayerRiggingData data) {
        return spec.requiredAmmo(data.selectedShellType(), data.selectedTorpedoType());
    }

    static void resetChannelReloads(@Nullable ServerPlayer player, PlayerRiggingData data,
                                            RiggingItemHandler weaponInv, long now,
                                            boolean resetMainGuns, boolean resetTorpedoes, boolean creative) {
        var activeFit = data.effectiveSnapshot(now).fitReport();
        var previewFit = RiggingStatsSnapshot.evaluatePreview(data.internalCore()).fitReport();
        ItemStack core = data.internalCore();
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        for (int i = 0; i < slots; i++) {
            WeaponCombatSpec spec = PlayerRiggingCombatController.operationalManualSpec(weaponInv, i);
            if (spec == null || !((resetMainGuns && spec.isMainGun()) || (resetTorpedoes && spec.isTorpedo()))) continue;
            long warmupEnd = data.warmupEndTick(RiggingRegion.WEAPONS, i);
            var fitReport = warmupEnd > now ? previewFit : activeFit;
            int computedReload = fullReloadTicks(player, core, spec, fitReport, i);
            if (!creative && PlayerRiggingCombatController.countAmmo(core, requiredAmmoFor(spec, data)) < spec.ammoCostPerShot()) {
                data.setWeaponReload(i, 0L, 0);
                data.setWeaponAwaitingAmmoReload(i, true);
                continue;
            }
            // 0.5.2-B：切弹改为 40% 基准装填快速退膛换弹；原本更长剩余冷却保留不加速；空膛待补弹（awaitingAmmoReload）保持 100%。
            var plan = NavalSalvoAndArmorMath.computeAmmoSwitchReload(
                    now, warmupEnd,
                    data.weaponReloadEndTick(i), data.weaponReloadDurationTicks(i),
                    computedReload, data.isWeaponAwaitingAmmoReload(i));
            data.setWeaponAwaitingAmmoReload(i, false);
            data.setWeaponReload(i, plan.endTick(), plan.durationTicks());
        }
    }

    // 生存模式补弹后重启待装填槽位的真实装填计时，杜绝零装填白嫖。
    static boolean reconcileAwaitingAmmoReloads(ServerPlayer player, PlayerRiggingData data,
                                                        RiggingItemHandler weaponInv, long now) {
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        boolean creative = player.getAbilities().instabuild;
        boolean changed = false;
        var fitReport = data.effectiveSnapshot(now).fitReport();
        ItemStack core = data.internalCore();
        for (int i = 0; i < slots; i++) {
            if (!data.isWeaponAwaitingAmmoReload(i)) continue;
            WeaponCombatSpec spec = creative ? null : PlayerRiggingCombatController.operationalManualSpec(weaponInv, i);
            if (creative || spec == null) {
                data.setWeaponAwaitingAmmoReload(i, false);
                changed = true;
            } else if (PlayerRiggingCombatController.countAmmo(core, requiredAmmoFor(spec, data)) >= spec.ammoCostPerShot()) {
                long warmupEnd = data.warmupEndTick(RiggingRegion.WEAPONS, i);
                int effectiveReload = fullReloadTicks(player, core, spec, fitReport, i);
                data.setWeaponReload(i, Math.max(now, warmupEnd) + effectiveReload, effectiveReload);
                data.setWeaponAwaitingAmmoReload(i, false);
                changed = true;
            }
        }
        return changed;
    }

}
