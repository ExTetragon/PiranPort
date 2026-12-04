package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.ObservationSource;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingItemHandler;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.util.ModLog;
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
    private static final double SECONDARY_MAX_UNDERWATER_DEPTH = 4.0;
    private static final int SALVO_STAGGER_TICKS = 1;
    private static final int TORPEDO_SALVO_STAGGER_TICKS = 2;
    private static final int MISSILE_SALVO_STAGGER_TICKS = 2;
    private static final int MAWS_ALERT_SOUND_COOLDOWN_TICKS = 40;
    private static final Random DISPERSION_RANDOM = new Random();

    private enum ShotOutcome {
        FIRED_FREE_AIM(0),
        FIRED_FCS_SURFACE(0),
        FIRED_FCS_UNDERWATER(0),
        NO_AMMO(9),
        WET_MUZZLE(8),
        REQUIRES_LOCK(7),
        INVALID_SURFACE_TARGET(6),
        NO_AIR_TARGET(5),
        MISSILE_OUT_OF_RANGE(4),
        MISSILE_TARGET_OCCLUDED(3),
        MISSILE_CLEARANCE_BLOCKED(2),
        TORPEDO_ARC_LIMITED(2),
        GUN_OUT_OF_RANGE(2),
        TURRET_TRAVERSE_LIMITED(2),
        TRAJECTORY_BLOCKED(1),
        BLOCKED(1),
        SKIPPED(0);

        private final int failurePriority;

        ShotOutcome(int failurePriority) {
            this.failurePriority = failurePriority;
        }

        boolean isFired() {
            return this == FIRED_FREE_AIM || this == FIRED_FCS_SURFACE || this == FIRED_FCS_UNDERWATER;
        }

        boolean usedFcs() {
            return this == FIRED_FCS_SURFACE || this == FIRED_FCS_UNDERWATER;
        }

        static @Nullable ShotOutcome pickMoreInformativeFailure(@Nullable ShotOutcome current, ShotOutcome candidate) {
            if (candidate == null || candidate.failurePriority <= 0) return current;
            if (current == null || candidate.failurePriority > current.failurePriority) return candidate;
            return current;
        }
    }

    private record ReadySecondary(int slot, WeaponCombatSpec spec) {}

    private PlayerRiggingCombatController() {}

    // 按当前有效雷达、声呐与工程局科技实时派生火控传感器档案；未变身或无有效核心时回退光学 48 格基准。
    public static LockSensorProfile sensorProfile(Player player) {
        if (!PlayerRiggingRules.hasData(player)) return LockSensorProfile.OPTICAL_DEFAULT;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return LockSensorProfile.OPTICAL_DEFAULT;
        long now = player instanceof ServerPlayer serverPlayer
                ? PlayerRiggingRules.overworldGameTime(serverPlayer)
                : player.level() != null ? player.level().getGameTime() : 0L;
        return applyEngineeringSensorBonuses(player, data.effectiveSnapshot(now).sensorProfile());
    }

    public static LockSensorProfile applyEngineeringSensorBonuses(@Nullable Player player, LockSensorProfile base) {
        if (player == null || base == null) return base == null ? LockSensorProfile.OPTICAL_DEFAULT : base;
        var bonuses = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.bonusesFor(player);
        double rangeMult = 1.0 + Math.max(0.0, bonuses.effectValue("sensor_range"));
        double convMult = 1.0 + Math.max(0.0, bonuses.effectValue("fire_control_convergence"));
        if (rangeMult <= 1.000001 && convMult <= 1.000001) return base;
        return new LockSensorProfile(
                base.maxLockRange() * rangeMult,
                (float) (base.convergeSpeedMultiplier() * convMult),
                base.canTrackUnderwater(),
                base.maxUnderwaterLockRange() * rangeMult,
                base.secondaryRange() * rangeMult);
    }

    private static boolean isHeavyMainGun(WeaponCombatSpec spec) {
        if (spec == null || !spec.isMainGun()) return false;
        return com.lex0v0.piranport.domain.equipment.EquipmentDefinitions.find(spec.equipmentId())
                .flatMap(EquipmentDefinition::gunClass)
                .map(gc -> gc == com.lex0v0.piranport.domain.equipment.GunClass.LARGE)
                .orElse(false);
    }

    public static int computeEffectiveWeaponReloadTicks(@Nullable ServerPlayer player, WeaponCombatSpec spec, double fitMultiplier) {
        double mult = fitMultiplier;
        if (player != null && spec != null) {
            var bonuses = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.bonusesFor(player);
            if (spec.isTorpedo() || spec.isDepthCharge()) {
                mult *= (1.0 + bonuses.effectValue("asw_reload"));
            } else if (isHeavyMainGun(spec)) {
                mult *= (1.0 + bonuses.effectValue("heavy_gun_reload"));
            }
            // 0.3.8 熟练度 100/200 通用装填减免（0.95× / 0.90×）与不沉传奇（<35% 血或损管期主炮/鱼雷 0.80×，支持数据包覆写）。
            mult *= com.lex0v0.piranport.domain.rigging.CoreTacticMath.proficiencyReloadMultiplier(
                    CoreTacticRuntime.activeProficiency(player));
            if (CoreTacticRuntime.isUnsinkableActive(player) && (spec.isMainGun() || spec.isTorpedo())) {
                mult *= Math.clamp(CoreTacticRuntime.tacticEffect(
                        com.lex0v0.piranport.domain.rigging.CoreTacticMath.UNSINKABLE_LEGEND,
                        "reload_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.UNSINKABLE_RELOAD_MULT), 0.25, 1.5);
            }
        }
        return Math.max(1, (int) Math.round(spec.reloadTicks() * Math.max(0.25, mult)));
    }

    public static float computeEffectiveWeaponDispersionMultiplier(@Nullable ServerPlayer player, WeaponCombatSpec spec, float fitPenalty) {
        double mult = fitPenalty;
        if (player != null && spec != null) {
            var bonuses = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.bonusesFor(player);
            if (spec.isTorpedo() || spec.isDepthCharge()) {
                mult *= (1.0 + bonuses.effectValue("asw_dispersion"));
            } else if (isHeavyMainGun(spec)) {
                mult *= (1.0 + bonuses.effectValue("heavy_gun_dispersion"));
            }
            if (spec.isMainGun() && PlayerRiggingRules.hasData(player)) {
                PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
                boolean sprinting = data.transformed() && data.cruiseGear() == CruiseGear.SPRINT;
                boolean exempt = CoreTacticRuntime.isAssaultFormationActive(player, data)
                        && CoreTacticRuntime.tacticEffect(
                                com.lex0v0.piranport.domain.rigging.CoreTacticMath.ASSAULT_FORMATION,
                                "exempt_sprint_dispersion", 1.0) > 0.5;
                mult *= com.lex0v0.piranport.domain.rigging.CoreTacticMath.sprintMainGunDispersionMultiplier(sprinting, exempt);
            }
        }
        return (float) Math.max(0.25, mult);
    }

    public static int computeEffectiveSecondaryReloadTicks(@Nullable ServerPlayer player, WeaponCombatSpec spec) {
        double mult = 1.0;
        if (player != null && spec != null) {
            mult += com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.bonusesFor(player).effectValue("secondary_reload");
            mult *= com.lex0v0.piranport.domain.rigging.CoreTacticMath.proficiencyReloadMultiplier(
                    CoreTacticRuntime.activeProficiency(player));
            if (PlayerRiggingRules.hasData(player)
                    && CoreTacticRuntime.isAaBarrageActive(player, player.getData(ModAttachments.PLAYER_RIGGING))) {
                mult *= Math.clamp(CoreTacticRuntime.tacticEffect(
                        com.lex0v0.piranport.domain.rigging.CoreTacticMath.AA_BARRAGE,
                        "secondary_reload_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.AA_BARRAGE_SECONDARY_RELOAD_MULT),
                        0.25, 1.5);
            }
        }
        return Math.max(1, (int) Math.round(spec.reloadTicks() * Math.max(0.25, mult)));
    }

    // 变身态（含射控态与 Tab 战术轮盘开启时）数字键 1–6 直选可用手动武器槽。
    public static boolean selectSlot(ServerPlayer player, int slot) {
        if (!canAdjustTacticalSettings(player) || slot < 0 || slot >= PlayerRiggingData.WEAPON_WARMUP_SLOTS) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        if (operationalManualSpec(weaponInv, slot) == null) return false;
        if (data.selectedWeaponSlot() == slot) return false;
        data.setSelectedWeaponSlot(slot);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        return true;
    }

    // 变身态滚轮切换可用武器槽（自动跳过空槽与损坏槽）。
    public static boolean stepSelectedSlot(ServerPlayer player, int step) {
        if (!canAdjustTacticalSettings(player) || step == 0) return false;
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
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        return true;
    }

    // 按当前选中通道切换弹种/警戒：主炮槽切 HE/AP/AA 并仅清主炮队列与装填；鱼雷槽切直航/制导并仅清鱼雷队列与装填；MK-10 切玩家级自动反导警戒；SY-1 与深弹无备选弹种不响应。
    public static boolean cycleShellType(ServerPlayer player) {
        return cycleShellType(player, -1);
    }

    public static boolean cycleShellType(ServerPlayer player, int expectedSlot) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean creative = player.getAbilities().instabuild;
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        WeaponCombatSpec selectedSpec = selectedSlot >= 0 ? operationalManualSpec(weaponInv, selectedSlot) : null;
        if (selectedSpec == null || selectedSpec.isDepthCharge() || selectedSpec.isAntiShipMissile()) {
            return false;
        }
        if (selectedSpec.isAircraft()) {
            return PlayerRiggingAircraftController.cycleFighterTacticalMode(player, data, selectedSlot);
        }
        if (selectedSpec.isAntiAirMissile()) {
            return toggleMissileAutoGuard(player);
        }

        if (selectedSpec.isTorpedo()) {
            TorpedoType current = data.selectedTorpedoType();
            TorpedoType next = creative ? current.toggle()
                    : findNextUsableTorpedoType(core, current, selectedSpec.ammoCostPerShot());
            if (next == null) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
                return false;
            }
            data.setSelectedTorpedoType(next);
            data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.TORPEDO);
            resetChannelReloads(player, data, weaponInv, now, false, true, creative);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            player.displayClientMessage(Component.translatable("message.piranport.combat.torpedo_switched",
                    Component.translatable(next.translationKey())), true);
            return true;
        }

        ShellType current = data.selectedShellType();
        ShellType next = creative ? current.next()
                : findNextUsableShellType(core, current, selectedSpec.ammoCostPerShot());
        if (next == null) {
            player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
            return false;
        }
        data.setSelectedShellType(next);
        data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.MAIN_GUN);
        resetChannelReloads(player, data, weaponInv, now, true, false, creative);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.shell_switched",
                Component.translatable(next.translationKey())), true);
        return true;
    }

    private static @Nullable ShellType findNextUsableShellType(ItemStack core, ShellType current, int minCost) {
        int required = Math.max(1, minCost);
        ShellType cand = current.next();
        for (int tries = 0; tries < ShellType.values().length - 1; tries++) {
            if (cand != current && countAmmo(core, cand.ammunitionType()) >= required) {
                return cand;
            }
            cand = cand.next();
        }
        return null;
    }

    private static @Nullable TorpedoType findNextUsableTorpedoType(ItemStack core, TorpedoType current, int minCost) {
        int required = Math.max(1, minCost);
        TorpedoType cand = current.toggle();
        return cand != current && countAmmo(core, cand.ammunitionType()) >= required ? cand : null;
    }

    private static AmmunitionType requiredAmmoFor(WeaponCombatSpec spec, PlayerRiggingData data) {
        return spec.requiredAmmo(data.selectedShellType(), data.selectedTorpedoType());
    }

    private static void resetChannelReloads(@Nullable ServerPlayer player, PlayerRiggingData data,
                                            RiggingItemHandler weaponInv, long now,
                                            boolean resetMainGuns, boolean resetTorpedoes, boolean creative) {
        var activeFit = data.effectiveSnapshot(now).fitReport();
        var previewFit = RiggingStatsSnapshot.evaluatePreview(data.internalCore()).fitReport();
        ItemStack core = data.internalCore();
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        for (int i = 0; i < slots; i++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, i);
            if (spec == null) continue;
            boolean match = (resetMainGuns && spec.isMainGun()) || (resetTorpedoes && spec.isTorpedo());
            if (!match) continue;
            long warmupEnd = data.warmupEndTick(RiggingRegion.WEAPONS, i);
            boolean warming = warmupEnd > now;
            var fitReport = warming ? previewFit : activeFit;
            int computedReload = computeEffectiveWeaponReloadTicks(player, spec, fitReport.weaponReloadMultiplier(i, spec.isMainGun()));
            long reloadStart = Math.max(now, warmupEnd);
            long finalEnd = reloadStart + computedReload;
            int finalDur = computedReload;
            if (!creative && countAmmo(core, requiredAmmoFor(spec, data)) < spec.ammoCostPerShot()) {
                data.setWeaponReload(i, 0L, 0);
                data.setWeaponAwaitingAmmoReload(i, true);
                continue;
            }
            if (data.weaponReloadEndTick(i) > finalEnd) {
                finalEnd = data.weaponReloadEndTick(i);
                finalDur = Math.max(finalDur, data.weaponReloadDurationTicks(i));
            }
            data.setWeaponAwaitingAmmoReload(i, false);
            data.setWeaponReload(i, finalEnd, finalDur);
        }
    }

    // 生存模式补弹后重启待装填槽位的真实装填计时：缺弹时不走进度条，补齐后立刻开始真实装填（杜绝零装填白嫖）。
    private static boolean reconcileAwaitingAmmoReloads(ServerPlayer player, PlayerRiggingData data,
                                                        RiggingItemHandler weaponInv, long now) {
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        boolean creative = player.getAbilities().instabuild;
        boolean changed = false;
        var fitReport = data.effectiveSnapshot(now).fitReport();
        ItemStack core = data.internalCore();
        for (int i = 0; i < slots; i++) {
            if (!data.isWeaponAwaitingAmmoReload(i)) continue;
            if (creative) {
                data.setWeaponAwaitingAmmoReload(i, false);
                changed = true;
                continue;
            }
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, i);
            if (spec == null) {
                data.setWeaponAwaitingAmmoReload(i, false);
                changed = true;
                continue;
            }
            if (countAmmo(core, requiredAmmoFor(spec, data)) >= spec.ammoCostPerShot()) {
                long warmupEnd = data.warmupEndTick(RiggingRegion.WEAPONS, i);
                int effectiveReload = computeEffectiveWeaponReloadTicks(player, spec, fitReport.weaponReloadMultiplier(i, spec.isMainGun()));
                long reloadStart = Math.max(now, warmupEnd);
                data.setWeaponReload(i, reloadStart + effectiveReload, effectiveReload);
                data.setWeaponAwaitingAmmoReload(i, false);
                changed = true;
            }
        }
        return changed;
    }

    public static boolean toggleFireMode(ServerPlayer player) {
        return toggleFireMode(player, -1);
    }

    public static boolean toggleFireMode(ServerPlayer player, int expectedSlot) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        WeaponCombatSpec selectedSpec = selectedSlot >= 0 ? operationalManualSpec(weaponInv, selectedSlot) : null;
        if (selectedSpec == null || selectedSpec.isAntiAirMissile() || selectedSpec.isAircraft()) {
            return false;
        }
        if (selectedSpec.isAntiShipMissile()) {
            FireMode next = data.missileFireMode().toggle();
            data.setMissileFireMode(next);
            data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.ANTI_SHIP_MISSILE);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            player.displayClientMessage(Component.translatable("message.piranport.combat.missile_mode_switched",
                    Component.translatable(next.translationKey())), true);
            return true;
        }
        FireMode next = data.fireMode().toggle();
        data.setFireMode(next);
        data.pendingSalvoShots().removeIf(shot -> !shot.channel().isMissile());
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.mode_switched",
                Component.translatable(next.translationKey())), true);
        return true;
    }

    // Tab 战术轮盘一步直设指定炮弹弹种（变身态即可预选，若目标弹种与当前一致则静默无重置装填）。
    public static boolean setShellType(ServerPlayer player, int expectedSlot, ShellType target) {
        if (!canAdjustTacticalSettings(player) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean creative = player.getAbilities().instabuild;
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        WeaponCombatSpec selectedSpec = selectedSlot >= 0 ? operationalManualSpec(weaponInv, selectedSlot) : null;
        if (selectedSpec == null || !selectedSpec.isMainGun()) return false;
        if (data.selectedShellType() == target) return false;
        if (!creative && countAmmo(core, target.ammunitionType()) < Math.max(1, selectedSpec.ammoCostPerShot())) {
            player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
            return false;
        }
        data.setSelectedShellType(target);
        data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.MAIN_GUN);
        resetChannelReloads(player, data, weaponInv, now, true, false, creative);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.shell_switched",
                Component.translatable(target.translationKey())), true);
        return true;
    }

    // Tab 战术轮盘一步直设指定鱼雷雷种。
    public static boolean setTorpedoType(ServerPlayer player, int expectedSlot, TorpedoType target) {
        if (!canAdjustTacticalSettings(player) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean creative = player.getAbilities().instabuild;
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        WeaponCombatSpec selectedSpec = selectedSlot >= 0 ? operationalManualSpec(weaponInv, selectedSlot) : null;
        if (selectedSpec == null || !selectedSpec.isTorpedo()) return false;
        if (data.selectedTorpedoType() == target) return false;
        if (!creative && countAmmo(core, target.ammunitionType()) < Math.max(1, selectedSpec.ammoCostPerShot())) {
            player.displayClientMessage(Component.translatable("message.piranport.combat.no_alternate_ammo"), true);
            return false;
        }
        data.setSelectedTorpedoType(target);
        data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.TORPEDO);
        resetChannelReloads(player, data, weaponInv, now, false, true, creative);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.torpedo_switched",
                Component.translatable(target.translationKey())), true);
        return true;
    }

    // Tab 战术轮盘一步直设发射模式（齐射 / 轮射 / 单射，区分反舰导弹与传统火炮/深弹/鱼雷）。
    public static boolean setFireMode(ServerPlayer player, int expectedSlot, FireMode target) {
        if (!canAdjustTacticalSettings(player) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        WeaponCombatSpec selectedSpec = selectedSlot >= 0 ? operationalManualSpec(weaponInv, selectedSlot) : null;
        if (selectedSpec == null || selectedSpec.isAntiAirMissile() || selectedSpec.isAircraft()) return false;
        if (selectedSpec.isAntiShipMissile()) {
            if (data.missileFireMode() == target) return false;
            data.setMissileFireMode(target);
            data.pendingSalvoShots().removeIf(shot -> shot.channel() == CombatWeaponChannel.ANTI_SHIP_MISSILE);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            player.displayClientMessage(Component.translatable("message.piranport.combat.missile_mode_switched",
                    Component.translatable(target.translationKey())), true);
            return true;
        }
        if (data.fireMode() == target) return false;
        data.setFireMode(target);
        data.pendingSalvoShots().removeIf(shot -> !shot.channel().isMissile());
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable("message.piranport.combat.mode_switched",
                Component.translatable(target.translationKey())), true);
        return true;
    }

    // Tab 战术轮盘一步直设鬼怪战斗机战术模式（CAP / ESCORT / STRAFE）。
    public static boolean setFighterTacticalMode(ServerPlayer player, int expectedSlot,
                                                 com.lex0v0.piranport.domain.combat.AircraftTacticalMode target) {
        if (!canAdjustTacticalSettings(player) || target == null) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        int selectedSlot = resolveActiveSlot(data);
        if (expectedSlot >= 0 && expectedSlot != selectedSlot) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return false;
        }
        return PlayerRiggingAircraftController.setFighterTacticalMode(player, data, selectedSlot, target);
    }

    // 切换玩家级 MK-10 自动反导警戒偏好（与副炮哨戒开关相互独立不联动，仅在核心装配 mk10_launcher 时允许）。
    public static boolean toggleMissileAutoGuard(ServerPlayer player) {
        return toggleMissileAutoGuard(player, true);
    }

    public static boolean toggleMissileAutoGuardFromMenu(ServerPlayer player) {
        return toggleMissileAutoGuard(player, false);
    }

    private static boolean toggleMissileAutoGuard(ServerPlayer player, boolean requireTransformed) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()
                || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if ((requireTransformed && !data.transformed()) || !data.hasCore()) return false;
        if (!hasInstalledMk10(data.internalCore())) return false;
        boolean next = !data.isMissileAutoGuardEnabled();
        data.setMissileAutoGuardEnabled(next);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable(next
                ? "message.piranport.combat.mk10_guard_on"
                : "message.piranport.combat.mk10_guard_off"), true);
        return true;
    }

    public static boolean hasInstalledMk10(ItemStack core) {
        if (core == null || core.isEmpty()) return false;
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        for (int i = 0; i < slots; i++) {
            ItemStack stack = weaponInv.getStackInSlot(i);
            if (stack.isEmpty() || !weaponInv.isItemValid(i, stack)) continue;
            if (EquipmentRules.definition(stack)
                    .flatMap(def -> WeaponCombatCatalog.find(def.id()))
                    .map(WeaponCombatSpec::isAntiAirMissile)
                    .orElse(false)) {
                return true;
            }
        }
        return false;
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

    // Tab 战术轮盘切换个人交战保险（IFF_SAFE 默认防友伤 ↔ WEAPONS_FREE 解除保险自由锁定与打击）。
    public static boolean toggleWeaponsFreeMode(ServerPlayer player) {
        if (!PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean next = data.toggleWeaponsFreeMode();
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable(next
                ? "message.piranport.combat.weapons_free_on"
                : "message.piranport.combat.weapons_free_off"), true);
        return true;
    }

    // 射控态锁定/取消锁定：锥内仅收视线可见目标，优先离准星角距离最近；切新目标折半继承累积进度。
    public static boolean toggleLock(ServerPlayer player) {
        if (!canUseFireControl(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        LockSensorProfile sensor = sensorProfile(player);
        LockCandidate bestCand = findLockCandidateWithSource(player, sensor);
        FireControlLockState lock = data.lockState();
        if (bestCand == null) {
            if (lock.hasLock()) {
                lock.clear();
                player.setData(ModAttachments.PLAYER_RIGGING, data);
                PlayerRiggingNetworking.syncSelfImmediate(player);
                SensorContactTracker.syncImmediateOnLockChange(player, data, PlayerRiggingRules.overworldGameTime(player));
                return true;
            }
            return false;
        }
        LivingEntity best = bestCand.entity();
        if (lock.hasLock() && best.getUUID().equals(lock.targetUuid())) {
            lock.clear();
        } else {
            lock.lockTarget(best, bestCand.source());
            player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS, 0.35F, 1.55F);
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        SensorContactTracker.syncImmediateOnLockChange(player, data, PlayerRiggingRules.overworldGameTime(player));
        return true;
    }

    // 服务端权威开火入口：按当前选中槽位用途（主炮/深弹/鱼雷/反舰导弹/防空导弹）校验槽位快照、弹药与模式后执行发射。
    public static boolean requestFire(ServerPlayer player) {
        return requestFire(player, false, false, -1);
    }

    public static boolean requestFire(ServerPlayer player, boolean holdRepeat, boolean forceFreeAim) {
        return requestFire(player, holdRepeat, forceFreeAim, -1);
    }

    public static boolean requestFire(ServerPlayer player, boolean holdRepeat, boolean forceFreeAim, int expectedSlot) {
        if (!canUseFireControl(player)) return false;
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
        if (reconcileAwaitingAmmoReloads(player, data, weaponInv, now)) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
        }
        WeaponCombatSpec selectedSpec = operationalManualSpec(weaponInv, selectedSlot);
        if (selectedSpec == null) return false;
        if (selectedSpec.isAircraft()) {
            // 双端封死飞机槽连发，单点走舰载机放飞/在空改派总控。
            if (holdRepeat) return false;
            return PlayerRiggingAircraftController.handleAircraftSlotClick(player, data, selectedSlot, forceFreeAim, now);
        }
        if (selectedSpec.isMissile()) {
            if (holdRepeat) return false;
            if (forceFreeAim) {
                player.displayClientMessage(Component.translatable("message.piranport.combat.missile_requires_lock"), true);
                return false;
            }
        }

        List<Integer> channelSlots = collectChannelSlots(weaponInv, selectedSpec);
        if (channelSlots.isEmpty()) return false;

        // 鱼雷与导弹通道不使用 64 格枪炮直瞄点，跳过射线以避免无谓的区块读取。
        Vec3 fallbackAim = (selectedSpec.isTorpedo() || selectedSpec.isMissile()) ? null : resolveFreeAimPoint(player);
        ShellType shellType = data.selectedShellType();
        TorpedoType torpedoType = data.selectedTorpedoType();
        boolean allowFcs = !forceFreeAim && data.lockState().hasLock() && data.lockState().lineOfSightValid();

        if (selectedSpec.isAntiAirMissile()) {
            return fireSingle(player, data, ship, now, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
        }
        FireMode effectiveMode = selectedSpec.isAntiShipMissile() ? data.missileFireMode() : data.fireMode();
        if (effectiveMode == FireMode.SINGLE) {
            return fireSingle(player, data, ship, now, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
        }
        if (effectiveMode == FireMode.RIPPLE) {
            return fireRipple(player, data, ship, now, channelSlots, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
        }
        return fireSalvo(player, data, ship, now, selectedSpec.combatChannel(), channelSlots, shellType, torpedoType, fallbackAim, allowFcs, holdRepeat);
    }

    private static boolean fireSingle(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                      int selectedSlot, ShellType shellType, TorpedoType torpedoType, Vec3 fallbackAim,
                                      boolean allowFcs, boolean holdRepeat) {
        if (data.warmupEndTick(RiggingRegion.WEAPONS, selectedSlot) > now) return false;
        if (data.weaponReloadEndTick(selectedSlot) > now) return false;
        ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, selectedSlot, shellType, torpedoType, fallbackAim, allowFcs, null);
        if (outcome.isFired()) {
            if (outcome.usedFcs()) {
                PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
            }
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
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
        int staggerTicks = channel == CombatWeaponChannel.TORPEDO
                ? TORPEDO_SALVO_STAGGER_TICKS
                : (channel == CombatWeaponChannel.ANTI_SHIP_MISSILE ? MISSILE_SALVO_STAGGER_TICKS : SALVO_STAGGER_TICKS);
        java.util.UUID lockedTargetUuid = allowFcs && data.lockState().hasLock() ? data.lockState().targetUuid() : null;
        boolean salvoSubmarineAmbush = channel == CombatWeaponChannel.TORPEDO
                && CoreTacticRuntime.isTorpedoAmbushTriggered(
                        player, data, ship, player.isEyeInFluid(FluidTags.WATER), allowFcs, torpedoType, now, false);

        for (int slot : channelSlots) {
            if (data.isSlotQueuedInSalvo(slot)) continue;
            if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now) continue;
            if (data.weaponReloadEndTick(slot) > now) continue;
            if (queueOffset == 0) {
                ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, slot, shellType, torpedoType, fallbackAim, allowFcs, null, false);
                if (outcome.isFired()) {
                    firedAny = true;
                    queueOffset++;
                    if (outcome.usedFcs()) {
                        PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
                    }
                } else {
                    primaryFailure = ShotOutcome.pickMoreInformativeFailure(primaryFailure, outcome);
                }
            } else {
                data.enqueueSalvoShot(new PlayerRiggingData.QueuedSalvoShot(
                        now + (long) queueOffset * staggerTicks, slot, channel, shellType, torpedoType,
                        fallbackAim, allowFcs, lockedTargetUuid, salvoSubmarineAmbush));
                queueOffset++;
                firedAny = true;
            }
        }

        if (firedAny) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
            return true;
        }
        notifyFireFailure(player, holdRepeat, primaryFailure);
        return false;
    }

    // 轮射模式：优先从当前选中槽开火，击发后选中高亮框自动步进到同通道下一门武器，保证所见即所得。
    private static boolean fireRipple(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship, long now,
                                      List<Integer> channelSlots, int selectedSlot, ShellType shellType, TorpedoType torpedoType,
                                      Vec3 fallbackAim, boolean allowFcs, boolean holdRepeat) {
        int size = channelSlots.size();
        int startIdx = channelSlots.indexOf(selectedSlot);
        if (startIdx < 0) startIdx = 0;
        ShotOutcome primaryFailure = null;
        for (int offset = 0; offset < size; offset++) {
            int idx = (startIdx + offset) % size;
            int slot = channelSlots.get(idx);
            if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now) continue;
            if (data.weaponReloadEndTick(slot) > now) continue;
            ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, slot, shellType, torpedoType, fallbackAim, allowFcs, null);
            if (outcome.isFired()) {
                if (outcome.usedFcs()) {
                    PlayerRiggingSurvivalController.onFcsLockedFire(player, data, outcome == ShotOutcome.FIRED_FCS_UNDERWATER, now);
                }
                int nextSlot = pickNextRippleSlot(data, channelSlots, idx, now);
                data.setSelectedWeaponSlot(nextSlot);
                player.setData(ModAttachments.PLAYER_RIGGING, data);
                PlayerRiggingNetworking.syncSelfImmediate(player);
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
            player.displayClientMessage(Component.translatable("message.piranport.combat.missile_out_of_range",
                    (int) Math.round(maxRange)), true);
            return;
        }
        String key = switch (failure) {
            case NO_AMMO -> "message.piranport.combat.no_ammo";
            case WET_MUZZLE -> "message.piranport.combat.missile_submerged_blocked";
            case REQUIRES_LOCK -> "message.piranport.combat.missile_requires_lock";
            case INVALID_SURFACE_TARGET -> "message.piranport.combat.sy1_requires_surface_target";
            case NO_AIR_TARGET -> "message.piranport.combat.no_air_target";
            case MISSILE_TARGET_OCCLUDED -> "message.piranport.combat.missile_target_occluded";
            case MISSILE_CLEARANCE_BLOCKED -> "message.piranport.combat.missile_clearance_blocked";
            case TORPEDO_ARC_LIMITED -> "message.piranport.combat.torpedo_arc_limited";
            case GUN_OUT_OF_RANGE -> "message.piranport.combat.gun_out_of_range";
            case TURRET_TRAVERSE_LIMITED -> "message.piranport.combat.turret_traverse_limited";
            case TRAJECTORY_BLOCKED -> "message.piranport.combat.trajectory_blocked";
            case BLOCKED -> "message.piranport.combat.solution_blocked";
            case MISSILE_OUT_OF_RANGE, FIRED_FREE_AIM, FIRED_FCS_SURFACE, FIRED_FCS_UNDERWATER, SKIPPED -> null;
        };
        if (key != null) {
            player.displayClientMessage(Component.translatable(key), true);
        }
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

        RiggingItemHandler weaponInvTick = null;
        boolean anyAwaitingAmmo = false;
        for (int i = 0; i < PlayerRiggingData.WEAPON_WARMUP_SLOTS; i++) {
            if (data.isWeaponAwaitingAmmoReload(i)) {
                anyAwaitingAmmo = true;
                break;
            }
        }
        if (anyAwaitingAmmo) {
            weaponInvTick = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
            if (reconcileAwaitingAmmoReloads(player, data, weaponInvTick, now)) {
                dirty = true;
                lockImmediateSync = true;
            }
        }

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
            if ((now % 10L) == 0L) {
                if (weaponInvTick == null) {
                    weaponInvTick = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
                }
                byte nextMask = computeSlotBlockedMask(player, data, ship, weaponInvTick);
                if (nextMask != data.slotBlockedMask()) {
                    data.setSlotBlockedMask(nextMask);
                    dirty = true;
                }
            }
        } else {
            if (data.lockState().hasLock()) {
                if (data.lockState().tickFireControlGrace(player)) {
                    dirty = true;
                    if (!data.lockState().hasLock()) {
                        lockImmediateSync = true;
                    }
                }
            }
            if (data.slotBlockedMask() != 0) {
                data.setSlotBlockedMask((byte) 0);
                dirty = true;
            }
        }

        // 统一推进被动扫描、BVR 边界快照与去重雷达/声呐时长损耗（空扫零耗、同刻不双倍计耗）。
        SensorContactTracker.tickPlayer(player, data, now);

        var queue = data.pendingSalvoShots();
        while (!queue.isEmpty() && queue.peekFirst().fireAtTick() <= now) {
            var shot = queue.removeFirst();
            if (!data.fireControlActive() || player.containerMenu != player.inventoryMenu) {
                queue.clear();
                break;
            }
            if (weaponInvTick == null) {
                weaponInvTick = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
            }
            WeaponCombatSpec spec = operationalManualSpec(weaponInvTick, shot.slotIndex());
            if (spec == null || spec.combatChannel() != shot.channel()) {
                continue;
            }
            ShotOutcome outcome = executeSingleSlotShot(player, data, ship, now, shot.slotIndex(),
                    shot.shellType(), shot.torpedoType(), shot.fallbackAimPoint(),
                    shot.allowFcsLock(), shot.channel().isMissile() ? shot.targetUuid() : null,
                    shot.inheritedSubmarineAmbush());
            if (outcome.isFired()) {
                firedFromQueue = true;
                dirty = true;
            }
        }

        MawsTickResult mawsResult = tickMawsAndMk10AutoGuard(player, data, ship, now);
        if (mawsResult.dirty()) {
            dirty = true;
            if (mawsResult.immediateSync()) {
                firedFromQueue = true;
            }
        }

        boolean autoDefenseActive = (data.fireControlActive() && !data.fireControlSecondaryPaused())
                || (!data.fireControlActive() && data.sentryAutoDefense());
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
                                                     long now, int slot, ShellType shellType, TorpedoType torpedoType,
                                                     @Nullable Vec3 fallbackAimPoint, boolean allowFcsLock,
                                                     @Nullable java.util.UUID requiredTargetUuid) {
        return executeSingleSlotShot(player, data, ship, now, slot, shellType, torpedoType,
                fallbackAimPoint, allowFcsLock, requiredTargetUuid, false);
    }

    private static ShotOutcome executeSingleSlotShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                     long now, int slot, ShellType shellType, TorpedoType torpedoType,
                                                     @Nullable Vec3 fallbackAimPoint, boolean allowFcsLock,
                                                     @Nullable java.util.UUID requiredTargetUuid,
                                                     boolean inheritedSubmarineAmbush) {
        ItemStack core = data.internalCore();
        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = operationalManualSpec(weaponInv, slot);
        if (spec == null) return ShotOutcome.SKIPPED;
        if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now || data.weaponReloadEndTick(slot) > now) {
            return ShotOutcome.SKIPPED;
        }

        AmmunitionType requiredAmmo = spec.requiredAmmo(shellType, torpedoType);
        boolean creative = player.isCreative();
        if (!creative && countAmmo(core, requiredAmmo) < spec.ammoCostPerShot()) {
            return ShotOutcome.NO_AMMO;
        }

        var snapshot = data.effectiveSnapshot(now);
        var fitReport = snapshot.fitReport();
        boolean lightEquip = RiggingCoreRules.hasActiveTactic(
                core, com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT);
        float fitDisp = fitReport.isWeaponUnfit(slot)
                ? (lightEquip
                        ? (float) Math.clamp(CoreTacticRuntime.tacticEffect(
                                com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT,
                                "unfit_dispersion_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_DISPERSION_MULT), 1.0, 2.5)
                        : RiggingFitEvaluator.UNFIT_DISPERSION_MULTIPLIER)
                : 1.0F;
        float dispersionPenalty = computeEffectiveWeaponDispersionMultiplier(player, spec, fitDisp);

        if (spec.isAntiShipMissile()) {
            return executeAntiShipMissileShot(player, data, ship, now, slot, spec, requiredAmmo,
                    weaponInv, snapshot, fitReport, dispersionPenalty, allowFcsLock, requiredTargetUuid, creative);
        }
        if (spec.isAntiAirMissile()) {
            return executeAntiAirMissileShot(player, data, ship, now, slot, spec, requiredAmmo,
                    weaponInv, snapshot, fitReport, dispersionPenalty, allowFcsLock, creative);
        }

        MuzzleResolver.MuzzlePose basePose = MuzzleResolver.resolve(player, ship, slot, 1.0F);
        Vec3 muzzlePos = basePose.worldPos();
        Vec3 aimDirection = basePose.aimDirection();
        float sigmaDeg = spec.freeSigmaDeg() * dispersionPenalty;

        if (spec.isTorpedo()) {
            return executeTorpedoSlotShot(player, data, ship, now, slot, spec, torpedoType, requiredAmmo,
                    weaponInv, snapshot, fitReport, basePose, dispersionPenalty, allowFcsLock, creative, inheritedSubmarineAmbush);
        }

        boolean usedFcsLock = false;
        boolean fcsTargetUnderwater = false;
        Vec3 crossingTargetPos = fallbackAimPoint;
        if (spec.isMainGun() && allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
            Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
            LockSensorProfile sensor = sensorProfile(player);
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
                        return ShotOutcome.GUN_OUT_OF_RANGE;
                    }
                    // 校验低伸解是否满足炮塔机械限位，并以旋转后的实际炮口重算一次保证出膛点与解算起点一致。
                    var slotOpt = com.lex0v0.piranport.domain.rigging.RiggingMountLayout.slotFor(ship, slot);
                    if (slotOpt.isPresent()) {
                        MuzzleResolver.MuzzlePose checkPose = MuzzleResolver.resolveFromValues(
                                player.position(), player.yBodyRot, player.isCrouching(), solved.launchDirection(), slotOpt.get());
                        if (!checkPose.withinTraverseLimits()) {
                            return ShotOutcome.TURRET_TRAVERSE_LIMITED;
                        }
                        if (checkPose.worldPos().distanceToSqr(muzzlePos) > 1.0E-4) {
                            muzzlePos = checkPose.worldPos();
                            solved = BallisticFcsSolver.solveLowArcLead(
                                    muzzlePos, targetCenter, data.lockState().smoothedVelocity(),
                                    spec.muzzleSpeed(), spec.gravity());
                            if (!solved.solvable()) {
                                return ShotOutcome.GUN_OUT_OF_RANGE;
                            }
                            checkPose = MuzzleResolver.resolveFromValues(
                                    player.position(), player.yBodyRot, player.isCrouching(), solved.launchDirection(), slotOpt.get());
                            if (!checkPose.withinTraverseLimits()) {
                                return ShotOutcome.TURRET_TRAVERSE_LIMITED;
                            }
                        }
                        muzzlePos = checkPose.worldPos();
                    }
                    if (isLowArcBlocked(player, muzzlePos, solved.aimPoint(), solved.launchDirection(),
                            spec.muzzleSpeed(), spec.gravity(), solved.flightTicks())) {
                        return ShotOutcome.TRAJECTORY_BLOCKED;
                    }
                    aimDirection = solved.launchDirection();
                    sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), sensor, dispersionPenalty);
                    usedFcsLock = true;
                    fcsTargetUnderwater = living.isUnderWater();
                    crossingTargetPos = targetCenter;
                }
            }
        }
        double depthChargeFuseY = Double.NaN;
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
            // 深弹接入声呐/火控锁定解算：锁定水下目标时按入水点+下沉提前量抛射并写入目标定深引信，否则回退视角轻微上仰自由投射。
            if (allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
                Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
                LockSensorProfile sensor = sensorProfile(player);
                if (locked instanceof LivingEntity living
                        && living.isAlive()
                        && !NavalCombatDamage.isFriendlyOrImmune(living, player)
                        && (!living.isUnderWater() || sensor.canTrackUnderwater())) {
                    Vec3 targetCenter = living.getBoundingBox().getCenter();
                    double maxRange = sensor.effectiveRange(living.isUnderWater());
                    if (maxRange > 0.0 && player.getEyePosition().distanceToSqr(targetCenter) <= maxRange * maxRange
                            && FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), targetCenter, living)) {
                        Vec3 targetVel = data.lockState().smoothedVelocity();
                        Vec3 solvePoint = targetCenter;
                        Vec3 solveVel = targetVel;
                        if (living.isInWater() || living.isUnderWater()) {
                            double surfaceY = findWaterSurfaceAbove(player.serverLevel(), targetCenter);
                            if (Double.isFinite(surfaceY) && surfaceY > targetCenter.y + 0.25) {
                                double sinkTicks = Math.min(40.0, (surfaceY - targetCenter.y) / DepthChargeEntity.UNDERWATER_SINK_SPEED);
                                solvePoint = new Vec3(targetCenter.x + targetVel.x * sinkTicks, surfaceY, targetCenter.z + targetVel.z * sinkTicks);
                                solveVel = new Vec3(targetVel.x, 0.0, targetVel.z);
                            }
                            depthChargeFuseY = targetCenter.y;
                        }
                        BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcLead(
                                muzzlePos, solvePoint, solveVel,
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
        Entity projectile;
        if (spec.isDepthCharge()) {
            projectile = DepthChargeEntity.create(level, player, muzzlePos, finalDir, spec, depthChargeFuseY);
        } else {
            NavalShellEntity shell = NavalShellEntity.create(level, player, muzzlePos, finalDir, spec, shellType);
            if (spec.isMainGun() && CoreTacticRuntime.isCrossingTheTTriggered(player, data, crossingTargetPos)) {
                shell.applyCrossingTheTBonus();
            }
            projectile = shell;
        }

        if (!level.addFreshEntity(projectile)) {
            return ShotOutcome.SKIPPED;
        }

        consumeAmmoWearAndStartReload(player, data, core, weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);

        playFireSound(level, muzzlePos, spec);
        PlayerRiggingNetworking.broadcastFireEffect(player, slot, spec.barrels(), muzzlePos, spec.isDepthCharge());
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", slot,
                "weapon", spec.equipmentId(), "ammo", requiredAmmo, "cost", creative ? 0 : spec.ammoCostPerShot());
        return usedFcsLock
                ? (fcsTargetUnderwater ? ShotOutcome.FIRED_FCS_UNDERWATER : ShotOutcome.FIRED_FCS_SURFACE)
                : ShotOutcome.FIRED_FREE_AIM;
    }

    // 鱼雷发射执行：落实炮座机械限位与整座单次散布（保证六联固定 -1.5°/0°/+1.5° 极窄扇且中雷压中线）；水面舰发 G7e 制导无锁直航；潜艇水下发雷破隐 4s。
    private static ShotOutcome executeTorpedoSlotShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                      long now, int slot, WeaponCombatSpec spec, TorpedoType torpedoType,
                                                      AmmunitionType requiredAmmo, RiggingItemHandler weaponInv,
                                                      RiggingStatsSnapshot snapshot,
                                                      RiggingFitEvaluator.FitReport fitReport,
                                                      MuzzleResolver.MuzzlePose basePose, float dispersionPenalty,
                                                      boolean allowFcsLock, boolean creative,
                                                      boolean inheritedSubmarineAmbush) {
        TorpedoType effectiveType = torpedoType == null ? TorpedoType.STRAIGHT : torpedoType;
        float sigmaDeg = spec.freeSigmaDeg() * dispersionPenalty;
        boolean launchedUnderwater = player.isEyeInFluid(FluidTags.WATER);
        boolean isSubmarine = ship.type() == ShipType.SUBMARINE;
        boolean isG7e = "g7e_t10_submarine".equals(spec.equipmentId().getPath());
        boolean allowUnlockedAcquire = effectiveType.isGuided() && (!isG7e || isSubmarine);

        Vec3 muzzlePos = basePose.worldPos();
        Vec3 aimDir = basePose.aimDirection();
        if (aimDir.lengthSqr() < 1.0E-7) aimDir = new Vec3(0.0, 0.0, 1.0);
        aimDir = aimDir.normalize();

        java.util.UUID explicitLockUuid = null;
        boolean usedFcsLock = false;
        boolean fcsTargetUnderwater = false;
        var slotOpt = com.lex0v0.piranport.domain.rigging.RiggingMountLayout.slotFor(ship, slot);
        if (allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
            Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
            LockSensorProfile sensor = sensorProfile(player);
            if (locked instanceof LivingEntity living
                    && living.isAlive()
                    && !NavalCombatDamage.isFriendlyOrImmune(living, player)
                    && (!living.isUnderWater() || sensor.canDetectSubmergedStealth())) {
                Vec3 targetCenter = living.getBoundingBox().getCenter();
                double maxRange = sensor.effectiveRange(living.isUnderWater());
                if (maxRange > 0.0 && player.getEyePosition().distanceToSqr(targetCenter) <= maxRange * maxRange
                        && FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), targetCenter, living)) {
                    Vec3 toTarget = targetCenter.subtract(muzzlePos);
                    if (toTarget.lengthSqr() > 0.25) {
                        Vec3 candDir = toTarget.normalize();
                        if (slotOpt.isPresent()) {
                            MuzzleResolver.MuzzlePose checkPose = MuzzleResolver.resolveFromValues(
                                    player.position(), player.yBodyRot, player.isCrouching(), candDir, slotOpt.get());
                            if (!checkPose.withinTraverseLimits()) {
                                return ShotOutcome.TORPEDO_ARC_LIMITED;
                            }
                            muzzlePos = checkPose.worldPos();
                            aimDir = checkPose.aimDirection();
                        } else {
                            aimDir = candDir;
                        }
                    }
                    sigmaDeg = spec.effectiveSigmaDeg(data.lockState().accumulatedLockTicks(), sensor,
                            dispersionPenalty);
                    explicitLockUuid = living.getUUID();
                    usedFcsLock = true;
                    fcsTargetUnderwater = living.isUnderWater();
                }
            }
        }

        // 水面发射直航鱼雷若视线明显仰起，保持平缓斜抛入水角，确保空抛入水顺手。
        if (!launchedUnderwater && aimDir.y > 0.25) {
            aimDir = new Vec3(aimDir.x, 0.15, aimDir.z).normalize();
        }

        // 对整座发射器中心方向仅采样一次散布，再围绕该中心生成严格固定相对角（-1.5°/0°/+1.5°），保证中雷始终压中线、外雷不失真。
        Vec3 centerDir = BallisticFcsSolver.applyAngularDispersion(aimDir, sigmaDeg, DISPERSION_RANDOM);
        ServerLevel level = player.serverLevel();
        boolean torpedoAmbush = CoreTacticRuntime.isTorpedoAmbushTriggered(
                player, data, ship, launchedUnderwater, usedFcsLock, effectiveType, now, inheritedSubmarineAmbush);
        float[] fanAngles = TorpedoBallisticsMath.fanYawOffsetsDeg(spec.barrels());
        List<NavalTorpedoEntity> spawned = new ArrayList<>(fanAngles.length);
        for (float angleDeg : fanAngles) {
            var rotated = TorpedoBallisticsMath.rotateYaw(centerDir.x, centerDir.y, centerDir.z, angleDeg);
            Vec3 finalDir = new Vec3(rotated.x(), rotated.y(), rotated.z());
            NavalTorpedoEntity torpedo = NavalTorpedoEntity.create(
                    level, player, muzzlePos, finalDir, spec, effectiveType,
                    explicitLockUuid, launchedUnderwater, allowUnlockedAcquire);
            if (torpedoAmbush) {
                torpedo.applyAmbushBonus();
            }
            if (!level.addFreshEntity(torpedo)) {
                for (NavalTorpedoEntity prev : spawned) {
                    prev.discard();
                }
                return ShotOutcome.SKIPPED;
            }
            spawned.add(torpedo);
        }

        ItemStack core = data.internalCore();
        consumeAmmoWearAndStartReload(player, data, core, weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);

        if (isSubmarine && launchedUnderwater) {
            long revealTicks = RiggingCoreRules.hasActiveTactic(
                    core, com.lex0v0.piranport.domain.rigging.CoreTacticMath.TORPEDO_AMBUSH)
                    ? Math.max(10L, Math.round(CoreTacticRuntime.tacticEffect(
                            com.lex0v0.piranport.domain.rigging.CoreTacticMath.TORPEDO_AMBUSH,
                            "sub_reveal_ticks", com.lex0v0.piranport.domain.rigging.CoreTacticMath.TORPEDO_AMBUSH_SUB_REVEAL_TICKS)))
                    : UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS;
            data.setStealthBrokenEndTick(now + revealTicks);
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, muzzlePos.x, muzzlePos.y, muzzlePos.z,
                    18, 0.45, 0.35, 0.45, 0.08);
        }

        level.playSound(null, muzzlePos.x, muzzlePos.y, muzzlePos.z,
                launchedUnderwater ? SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE : SoundEvents.DISPENSER_LAUNCH,
                SoundSource.PLAYERS, 0.95F, 0.85F);
        PlayerRiggingNetworking.broadcastFireEffect(player, slot, spec.barrels(), muzzlePos, true);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", slot,
                "weapon", spec.equipmentId(), "ammo", requiredAmmo, "cost", creative ? 0 : spec.ammoCostPerShot());
        return usedFcsLock
                ? (fcsTargetUnderwater ? ShotOutcome.FIRED_FCS_UNDERWATER : ShotOutcome.FIRED_FCS_SURFACE)
                : ShotOutcome.FIRED_FREE_AIM;
    }

    private record MawsTickResult(boolean dirty, boolean immediateSync) {}

    private static void consumeAmmoWearAndStartReload(@Nullable ServerPlayer player, PlayerRiggingData data, ItemStack core,
                                                      RiggingItemHandler weaponInv, int slot, WeaponCombatSpec spec,
                                                      AmmunitionType requiredAmmo, RiggingFitEvaluator.FitReport fitReport,
                                                      long now, boolean creative) {
        if (!creative) {
            boolean freeShot = CoreTacticRuntime.consumeAmmoReadinessFreeShot(
                    player, data, spec, DISPERSION_RANDOM.nextDouble());
            if (!freeShot) {
                consumeAmmo(core, requiredAmmo, spec.ammoCostPerShot());
            }
            ItemStack updatedWeapon = weaponInv.getStackInSlot(slot).copy();
            EquipmentRules.damage(updatedWeapon, spec.durabilityCost());
            if (updatedWeapon.isEmpty() || weaponInv.isItemValid(slot, updatedWeapon)) {
                weaponInv.setStackInSlot(slot, updatedWeapon);
            }
            if (updatedWeapon.isEmpty() || EquipmentRules.broken(updatedWeapon)) {
                data.invalidateSnapshot();
            }
        }
        if (!creative && countAmmo(core, requiredAmmo) < spec.ammoCostPerShot()) {
            data.setWeaponReload(slot, 0L, 0);
            data.setWeaponAwaitingAmmoReload(slot, true);
        } else {
            boolean lightEquip = RiggingCoreRules.hasActiveTactic(
                    core, com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT);
            double fitReload = fitReport.isWeaponUnfit(slot)
                    ? (lightEquip
                            ? Math.clamp(CoreTacticRuntime.tacticEffect(
                                    com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT,
                                    "unfit_reload_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT), 1.0, 2.5)
                            : RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER)
                    : 1.0;
            if (spec.isMainGun()) {
                fitReload *= CoreTacticRuntime.effectiveOverweight(player, fitReport.overweightLevel()).reloadMultiplier();
            }
            int effectiveReload = computeEffectiveWeaponReloadTicks(player, spec, fitReload);
            data.setWeaponReload(slot, now + effectiveReload, effectiveReload);
            data.setWeaponAwaitingAmmoReload(slot, false);
        }
    }

    // SY-1 反舰导弹手动发射：严格绑定水面锁定与净空/干湿校验，禁止无锁盲射，命中绝不连带破隐。
    private static ShotOutcome executeAntiShipMissileShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                          long now, int slot, WeaponCombatSpec spec, AmmunitionType requiredAmmo,
                                                          RiggingItemHandler weaponInv, RiggingStatsSnapshot snapshot,
                                                          RiggingFitEvaluator.FitReport fitReport, float dispersionPenalty,
                                                          boolean allowFcsLock, @Nullable java.util.UUID requiredTargetUuid,
                                                          boolean creative) {
        if (!allowFcsLock || !data.lockState().hasLock() || !data.lockState().lineOfSightValid()) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.REQUIRES_LOCK;
        }
        ServerLevel level = player.serverLevel();
        Entity locked = level.getEntity(data.lockState().targetUuid());
        if (locked == null || !locked.isAlive() || locked.isSpectator()
                || locked.level().dimension() != level.dimension()) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.REQUIRES_LOCK;
        }
        if (requiredTargetUuid != null && !requiredTargetUuid.equals(locked.getUUID())) {
            return ShotOutcome.SKIPPED;
        }
        if (locked.isUnderWater() || !NavalCombatDamage.isValidCombatAirTarget(
                locked, player, locked.getUUID(), NavalCombatDamage.AirTargetContext.SY1_SURFACE_LOCK, data.isWeaponsFreeMode())) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.INVALID_SURFACE_TARGET;
        }
        Vec3 targetCenter = locked.getBoundingBox().getCenter();
        boolean relaySight = locked instanceof LivingEntity livingLocked
                && SensorContactTracker.isReconRelayTargetVisible(player, livingLocked);
        double sensorCap = relaySight
                ? Math.max(sensorProfile(player).effectiveRange(false), AircraftBallisticsMath.RECON_RELAY_MAX_RANGE)
                : sensorProfile(player).effectiveRange(false);
        double maxRange = Math.min(spec.effectiveRange(), sensorCap);
        if (maxRange <= 0.0 || player.getEyePosition().distanceToSqr(targetCenter) > maxRange * maxRange) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.MISSILE_OUT_OF_RANGE;
        }
        if (!relaySight && !FireControlLockState.hasClearLineOfSight(player, player.getEyePosition(), targetCenter, locked)) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.MISSILE_TARGET_OCCLUDED;
        }

        MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(player, ship, slot, targetCenter, 1.0F);
        Vec3 origin = pose.launchOrigin();
        Vec3 dir = pose.launchDirection();
        boolean wet = isMissileMuzzleWet(level, pose);
        if (wet && !spec.isSubmarineCapableMissile()) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.WET_MUZZLE;
        }
        boolean startsUnderwater = spec.isSubmarineCapableMissile() && NavalCombatDamage.isWaterAt(level, origin);
        if (isMissileClearanceBlocked(player, origin, dir)) {
            return requiredTargetUuid != null ? ShotOutcome.SKIPPED : ShotOutcome.MISSILE_CLEARANCE_BLOCKED;
        }

        NavalMissileEntity missile = NavalMissileEntity.createAntiShip(
                level, player, origin, dir, spec, locked.getUUID(), dispersionPenalty, startsUnderwater, false);
        if (!level.addFreshEntity(missile)) {
            return ShotOutcome.SKIPPED;
        }

        consumeAmmoWearAndStartReload(player, data, data.internalCore(), weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);
        if (startsUnderwater && ship.type() == ShipType.SUBMARINE && player.isEyeInFluid(FluidTags.WATER)) {
            data.setStealthBrokenEndTick(now + UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS);
        }

        level.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 5, 0.12, 0.12, 0.12, 0.04);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, origin.x, origin.y, origin.z, 4, 0.15, 0.15, 0.15, 0.02);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.2F, 0.85F);
        PlayerRiggingNetworking.broadcastFireEffect(player, slot, spec.barrels(), origin, false);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", slot,
                "weapon", spec.equipmentId(), "ammo", requiredAmmo, "cost", creative ? 0 : spec.ammoCostPerShot());
        return ShotOutcome.FIRED_FCS_SURFACE;
    }

    // MK-10 防空/反导导弹手动发射：优先命中显式空锁，否则自动挑 72 格内最高威胁来袭导弹或空中敌对实体，绝不污染既有水面锁。
    private static ShotOutcome executeAntiAirMissileShot(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                                         long now, int slot, WeaponCombatSpec spec, AmmunitionType requiredAmmo,
                                                         RiggingItemHandler weaponInv, RiggingStatsSnapshot snapshot,
                                                         RiggingFitEvaluator.FitReport fitReport, float dispersionPenalty,
                                                         boolean allowFcsLock, boolean creative) {
        double engageRange = Math.min(MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, spec.effectiveRange());
        Entity target = resolveMk10Target(player, data, engageRange, allowFcsLock);
        if (target == null) {
            return ShotOutcome.NO_AIR_TARGET;
        }

        ServerLevel level = player.serverLevel();
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(player, ship, slot, targetCenter, 1.0F);
        Vec3 origin = pose.launchOrigin();
        Vec3 dir = pose.launchDirection();
        if (isMissileMuzzleWet(level, pose) && !spec.isSubmarineCapableMissile()) {
            return ShotOutcome.WET_MUZZLE;
        }
        if (isMissileClearanceBlocked(player, origin, dir)) {
            return ShotOutcome.MISSILE_CLEARANCE_BLOCKED;
        }

        NavalMissileEntity interceptor = NavalMissileEntity.createAntiAir(
                level, player, origin, dir, spec, target.getUUID(), dispersionPenalty, false, false);
        if (!level.addFreshEntity(interceptor)) {
            return ShotOutcome.SKIPPED;
        }

        consumeAmmoWearAndStartReload(player, data, data.internalCore(), weaponInv, slot, spec, requiredAmmo, fitReport, now, creative);
        level.sendParticles(ParticleTypes.CLOUD, origin.x, origin.y, origin.z, 5, 0.12, 0.12, 0.12, 0.03);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.05F, 1.35F);
        PlayerRiggingNetworking.broadcastFireEffect(player, slot, spec.barrels(), origin, false);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", slot,
                "weapon", spec.equipmentId(), "ammo", requiredAmmo, "cost", creative ? 0 : spec.ammoCostPerShot());

        boolean usedExplicitLock = allowFcsLock && data.lockState().hasLock() && target.getUUID().equals(data.lockState().targetUuid());
        return usedExplicitLock ? ShotOutcome.FIRED_FCS_SURFACE : ShotOutcome.FIRED_FREE_AIM;
    }

    private static @Nullable Entity resolveMk10Target(ServerPlayer player, PlayerRiggingData data,
                                                      double maxRange, boolean allowFcsLock) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        if (allowFcsLock && data.lockState().hasLock() && data.lockState().lineOfSightValid()) {
            Entity locked = level.getEntity(data.lockState().targetUuid());
            if (locked != null && locked.level().dimension() == level.dimension()
                    && eye.distanceToSqr(locked.getBoundingBox().getCenter()) <= maxRange * maxRange
                    && NavalCombatDamage.isValidCombatAirTarget(locked, player, locked.getUUID(), NavalCombatDamage.AirTargetContext.MK10_MANUAL, data.isWeaponsFreeMode())
                    && hasAirTargetLineOfSight(player, locked)) {
                return locked;
            }
        }

        AABB search = player.getBoundingBox().inflate(maxRange);
        List<Entity> candidates = level.getEntities(player, search, e ->
                NavalCombatDamage.isValidCombatAirTarget(e, player, null, NavalCombatDamage.AirTargetContext.MK10_MANUAL));
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        Vec3 look = player.getLookAngle();
        for (Entity cand : candidates) {
            Vec3 center = cand.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (distSqr > maxRange * maxRange) continue;
            if (!hasAirTargetLineOfSight(player, cand)) continue;
            double score;
            if (cand instanceof NavalMissileEntity missile) {
                var assessment = MissileBallisticsMath.assessThreat(
                        missile.position(), missile.getDeltaMovement(), missile.remainingTicks(),
                        player.getUUID().equals(missile.targetUuid()),
                        player.getBoundingBox(), player.getDeltaMovement(), maxRange);
                score = assessment.autoInterceptQualified()
                        ? -1_000_000.0 + assessment.predictedImpactTicks()
                        : -100_000.0 + distSqr;
            } else {
                double angleDeg = BallisticFcsSolver.angularDistanceDeg(look, center.subtract(eye));
                score = distSqr * (1.0 + angleDeg / 180.0);
            }
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        return best;
    }

    private static boolean hasAirTargetLineOfSight(ServerPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 center = target.getBoundingBox().getCenter();
        if (target instanceof LivingEntity living) {
            return FireControlLockState.hasClearLineOfSight(player, eye, center, living);
        }
        if (!NavalCombatDamage.isSegmentLoaded(player.serverLevel(), eye, center)) {
            return false;
        }
        HitResult clip = player.level().clip(new ClipContext(
                eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return clip.getType() == HitResult.Type.MISS;
    }

    private static boolean isMissileMuzzleWet(ServerLevel level, MuzzleResolver.MissileLaunchPose pose) {
        Vec3 origin = pose.launchOrigin();
        Vec3 step = origin.add(pose.launchDirection().scale(MissileBallisticsMath.MUZZLE_WET_CHECK_STEP));
        return NavalCombatDamage.isWaterAt(level, origin) || NavalCombatDamage.isWaterAt(level, step);
    }

    private static boolean isMissileClearanceBlocked(ServerPlayer player, Vec3 origin, Vec3 dir) {
        ServerLevel level = player.serverLevel();
        Vec3 end = origin.add(dir.scale(MissileBallisticsMath.LAUNCH_CLEARANCE_LENGTH));
        if (!NavalCombatDamage.isSegmentLoaded(level, origin, end)) {
            return true;
        }
        double radius = MissileBallisticsMath.LAUNCH_CLEARANCE_RADIUS;
        AABB broadphase = new AABB(origin, end).inflate(radius);
        for (var shape : level.getBlockCollisions(player, broadphase)) {
            for (AABB box : shape.toAabbs()) {
                if (MissileBallisticsMath.segmentToAabbDistance(origin, end, box) <= radius) {
                    return true;
                }
            }
        }
        return false;
    }

    // 推进来袭导弹 MAWS 告警、高威胁空域圈选提示以及 MK-10 玩家级严限自动反导。
    private static MawsTickResult tickMawsAndMk10AutoGuard(ServerPlayer player, PlayerRiggingData data,
                                                            ShipDefinition ship, long now) {
        boolean dirty = false;
        boolean immediateSync = false;
        ServerLevel level = player.serverLevel();

        if (data.activeAutoInterceptorUuid() != null) {
            Entity existingInterceptor = level.getEntity(data.activeAutoInterceptorUuid());
            if (!(existingInterceptor instanceof NavalMissileEntity m) || m.isTerminated()) {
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

        if (mawsEnabled || autoGuardEnabled) {
            List<NavalMissileEntity> hostileMissiles = level.getEntitiesOfClass(
                    NavalMissileEntity.class,
                    player.getBoundingBox().inflate(MissileBallisticsMath.MAWS_DETECT_RANGE),
                    m -> m.isAntiShip() && m.canBeAutoInterceptedBy(player));

            AABB hitbox = player.getBoundingBox();
            Vec3 playerVel = player.getDeltaMovement();
            for (NavalMissileEntity missile : hostileMissiles) {
                boolean targetedAtSelf = player.getUUID().equals(missile.targetUuid());
                var assessment = MissileBallisticsMath.assessThreat(
                        missile.position(), missile.getDeltaMovement(), missile.remainingTicks(),
                        targetedAtSelf, hitbox, playerVel, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
                if (mawsEnabled && assessment.mawsAlert()) {
                    double mawsScore = missile.position().distanceToSqr(hitbox.getCenter());
                    if (mawsScore < bestMawsScore) {
                        bestMawsScore = mawsScore;
                        bestMawsMissile = missile;
                    }
                }
                if (autoGuardEnabled && assessment.autoInterceptQualified() && hasAirTargetLineOfSight(player, missile)) {
                    if (autoCandidates == null) autoCandidates = new ArrayList<>(4);
                    autoCandidates.add(new AutoInterceptCandidate(missile, assessment.predictedImpactTicks()));
                }
            }
        }

        PlayerRiggingData.MawsThreatSnapshot prevMaws = data.mawsThreat();
        if (mawsEnabled && bestMawsMissile != null) {
            Vec3 mPos = bestMawsMissile.position();
            int distMeters = Math.max(0, (int) Math.round(player.getEyePosition().distanceTo(mPos)));
            data.setMawsThreat(new PlayerRiggingData.MawsThreatSnapshot(
                    bestMawsMissile.getId(), mPos.x, mPos.y, mPos.z, distMeters));
            dirty = true;
            if (prevMaws == null || prevMaws.missileEntityId() != bestMawsMissile.getId()) {
                immediateSync = true;
            }
            if (data.tryConsumeMawsAlertCooldown(bestMawsMissile.getUUID(), now, MAWS_ALERT_SOUND_COOLDOWN_TICKS)) {
                player.playNotifySound(SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.8F, 1.85F);
            }
        } else if (prevMaws != null) {
            data.setMawsThreat(null);
            dirty = true;
            immediateSync = true;
        }

        // 仅在射控激活且核心装有 MK-10 并选中防空导弹槽时按 4 tick 节流扫描高威胁空域圈选提示，非射控/其他槽位零扫描开销。
        int nextThreatEntityId = data.mk10ThreatEntityId();
        boolean trackMk10Preview = data.fireControlActive()
                && data.effectiveSnapshot(now).hasInstalledMk10()
                && isSelectedSlotAntiAirMissile(data);
        if (!trackMk10Preview) {
            nextThreatEntityId = -1;
        } else if ((now & 3L) == 0L || nextThreatEntityId < 0) {
            Entity threat = resolveMk10Target(player, data, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, true);
            nextThreatEntityId = threat != null ? threat.getId() : -1;
        }
        if (nextThreatEntityId != data.mk10ThreatEntityId()) {
            data.setMk10ThreatEntityId(nextThreatEntityId);
            dirty = true;
        }

        boolean canAutoIntercept = data.isMissileAutoGuardEnabled()
                && data.transformed()
                && !player.isEyeInFluid(FluidTags.WATER)
                && autoCandidates != null
                && !autoCandidates.isEmpty()
                && now >= data.mk10AutoGuardCooldownEndTick()
                && data.activeAutoInterceptorUuid() == null;
        if (canAutoIntercept) {
            if (autoCandidates.size() > 1) {
                autoCandidates.sort(java.util.Comparator.comparingDouble(AutoInterceptCandidate::predictedImpactTicks));
            }
            // 按撞击紧迫度顺序逐一尝试实际拥有可用/可达 MK-10 发射架的候选，防止最早却不可达的死弹挡死后续可拦来袭弹。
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

    private static boolean tryFireMk10AutoIntercept(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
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
                WeaponCombatSpec spec = operationalManualSpec(weaponInv, slot);
                if (spec == null || !spec.isAntiAirMissile()) continue;
                if (fitReport.isWeaponUnfit(slot) != allowUnfit) continue;
                if (data.isSlotQueuedInSalvo(slot)) continue;
                if (data.warmupEndTick(RiggingRegion.WEAPONS, slot) > now) continue;
                if (data.weaponReloadEndTick(slot) > now) continue;
                if (!creative && countAmmo(core, AmmunitionType.ANTI_AIRCRAFT_MISSILE) < spec.ammoCostPerShot()) {
                    continue;
                }
                MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(player, ship, slot, targetCenter, 1.0F);
                Vec3 origin = pose.launchOrigin();
                Vec3 dir = pose.launchDirection();
                if (isMissileMuzzleWet(level, pose) && !spec.isSubmarineCapableMissile()) continue;
                if (isMissileClearanceBlocked(player, origin, dir)) continue;
                if (!NavalCombatDamage.hasClearBlockLine(level, player, origin, targetCenter)) continue;
                if (!MissileBallisticsMath.canMk10KinematicIntercept(
                        origin, dir, targetCenter, incoming.getDeltaMovement(),
                        incoming.remainingTicks(), spec.effectiveRange(), spec.aaProximityRadius(),
                        player.getBoundingBox(), player.getDeltaMovement())) {
                    continue;
                }
                chosenSlot = slot;
                chosenSpec = spec;
                chosenPose = pose;
                break;
            }
        }
        if (chosenSlot < 0 || chosenSpec == null || chosenPose == null) {
            return false;
        }

        boolean lightEquip = RiggingCoreRules.hasActiveTactic(
                core, com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT);
        NavalMissileEntity interceptor = NavalMissileEntity.createAntiAir(
                level, player, chosenPose.launchOrigin(), chosenPose.launchDirection(), chosenSpec,
                incoming.getUUID(), fitReport.weaponDispersionMultiplier(chosenSlot, lightEquip), true, false);
        if (!level.addFreshEntity(interceptor)) {
            return false;
        }

        consumeAmmoWearAndStartReload(player, data, core, weaponInv, chosenSlot, chosenSpec,
                AmmunitionType.ANTI_AIRCRAFT_MISSILE, fitReport, now, creative);
        int cooldown = Math.max(20, Config.MK10_AUTO_GUARD_COOLDOWN_TICKS.get());
        data.setMk10AutoGuardCooldownEndTick(now + cooldown);
        data.setActiveAutoInterceptorUuid(interceptor.getUUID());
        level.sendParticles(ParticleTypes.CLOUD, chosenPose.launchOrigin().x, chosenPose.launchOrigin().y,
                chosenPose.launchOrigin().z, 5, 0.12, 0.12, 0.12, 0.03);
        level.playSound(null, chosenPose.launchOrigin().x, chosenPose.launchOrigin().y, chosenPose.launchOrigin().z,
                SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.05F, 1.45F);
        PlayerRiggingNetworking.broadcastFireEffect(player, chosenSlot, chosenSpec.barrels(), chosenPose.launchOrigin(), false);
        ModLog.debug(ModLog.Event.RIGGING_COMBAT, "player", player.getUUID(), "slot", chosenSlot,
                "mk10_auto_intercept", incoming.getUUID());
        return true;
    }

    private static boolean isSelectedSlotAntiAirMissile(PlayerRiggingData data) {
        var inv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        WeaponCombatSpec spec = operationalManualSpec(inv, data.selectedWeaponSlot());
        return spec != null && spec.isAntiAirMissile();
    }

    // 预判锁定态下各主炮/鱼雷槽是否因数量超限、射界超限或低伸遮挡无法击发，用于 HUD 提前标灰提示。
    private static byte computeSlotBlockedMask(ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
                                               RiggingItemHandler weaponInv) {
        long now = PlayerRiggingRules.overworldGameTime(player);
        var snapshot = data.effectiveSnapshot(now);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        boolean hasValidLock = data.lockState().hasLock() && data.lockState().lineOfSightValid();
        LivingEntity lockedLiving = null;
        if (hasValidLock) {
            Entity locked = player.serverLevel().getEntity(data.lockState().targetUuid());
            if (locked instanceof LivingEntity living && living.isAlive()) {
                lockedLiving = living;
            }
        }
        Vec3 targetCenter = lockedLiving != null ? lockedLiving.getBoundingBox().getCenter() : null;
        Vec3 targetVel = data.lockState().smoothedVelocity();
        int mask = 0;
        for (int slot = 0; slot < slots; slot++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, slot);
            if (spec == null) continue;
            if (spec.isMissile()) {
                MuzzleResolver.MissileLaunchPose pose = MuzzleResolver.resolveMissileLaunchPose(
                        player, ship, slot, targetCenter, 1.0F);
                boolean blocked = (!spec.isSubmarineCapableMissile() && isMissileMuzzleWet(player.serverLevel(), pose))
                        || isMissileClearanceBlocked(player, pose.launchOrigin(), pose.launchDirection());
                if (!blocked && spec.isAntiShipMissile()) {
                    if (lockedLiving == null || lockedLiving.isUnderWater()
                            || !NavalCombatDamage.isValidCombatAirTarget(
                            lockedLiving, player, lockedLiving.getUUID(), NavalCombatDamage.AirTargetContext.SY1_SURFACE_LOCK)) {
                        blocked = true;
                    } else {
                        double maxRange = Math.min(spec.effectiveRange(), sensorProfile(player).effectiveRange(false));
                        if (maxRange <= 0.0 || player.getEyePosition().distanceToSqr(targetCenter) > maxRange * maxRange) {
                            blocked = true;
                        }
                    }
                }
                if (blocked) {
                    mask |= (1 << slot);
                }
                continue;
            }
            if (targetCenter == null) continue;
            if (spec.isTorpedo()) {
                var slotOpt = com.lex0v0.piranport.domain.rigging.RiggingMountLayout.slotFor(ship, slot);
                if (slotOpt.isPresent()) {
                    MuzzleResolver.MuzzlePose basePose = MuzzleResolver.resolve(player, ship, slot, 1.0F);
                    Vec3 toTarget = targetCenter.subtract(basePose.worldPos());
                    if (toTarget.lengthSqr() > 0.25) {
                        MuzzleResolver.MuzzlePose check = MuzzleResolver.resolveFromValues(
                                player.position(), player.yBodyRot, player.isCrouching(), toTarget.normalize(), slotOpt.get());
                        if (!check.withinTraverseLimits()) {
                            mask |= (1 << slot);
                        }
                    }
                }
                continue;
            }
            if (!spec.isMainGun()) continue;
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
                    }
                }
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

        double secondaryRange = sensorProfile(player).secondaryRange();
        SecondaryTargetHit targetHit = findSecondaryTarget(player, secondaryRange);
        if (targetHit == null) return false;
        Entity target = targetHit.target();

        boolean creative = player.isCreative();
        ServerLevel level = player.serverLevel();
        Vec3 targetCenter = targetHit.aimPoint();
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
            int effectiveSecReload = computeEffectiveSecondaryReloadTicks(player, spec);
            data.setSecondaryReload(ready.slot(), now + effectiveSecReload, effectiveSecReload);
            level.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 3, 0.08, 0.08, 0.08, 0.03);
            level.sendParticles(ParticleTypes.SMOKE, origin.x, origin.y, origin.z, 2, 0.08, 0.08, 0.08, 0.02);
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.6F, 1.5F);
            firedAny = true;
        }
        return firedAny;
    }

    private record SecondaryTargetHit(Entity target, Vec3 aimPoint) {}

    private static @Nullable SecondaryTargetHit findSecondaryTarget(ServerPlayer player, double secondaryRange) {
        double range = Math.max(SECONDARY_RANGE, secondaryRange);
        Vec3 eye = player.getEyePosition();
        AABB box = player.getBoundingBox().inflate(range);
        List<Entity> candidates = player.level().getEntities(player, box, entity -> {
            if (entity instanceof NavalAircraftEntity plane) {
                return !plane.isTerminated() && plane.isHostileTo(player);
            }
            return entity instanceof LivingEntity living && isValidSecondaryHostile(player, living);
        });
        Entity best = null;
        Vec3 bestAim = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity cand : candidates) {
            Vec3 center = cand.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (distSqr > range * range) continue;
            Vec3 aimPoint = findSecondaryAimPoint(player, eye, cand);
            if (aimPoint == null) continue;
            boolean aerial = cand instanceof NavalAircraftEntity || cand.getType().is(ModDamageTypes.AERIAL_TARGETS);
            // 空中目标与低空敌机获得明显优先级加成。
            double score = aerial ? distSqr * 0.25 : distSqr;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
                bestAim = aimPoint;
            }
        }
        return best != null ? new SecondaryTargetHit(best, bestAim) : null;
    }

    // 副炮自动近防三点纯方块视线采样（质心/眼部/上身）：不因腰部半砖围栏或途中游鱼/其他生物阻挡而漏打敌怪。
    private static @Nullable Vec3 findSecondaryAimPoint(ServerPlayer player, Vec3 eye, Entity cand) {
        AABB box = cand.getBoundingBox();
        Vec3 center = box.getCenter();
        ServerLevel level = player.serverLevel();
        if (!SensorContactTracker.isSegmentChunksLoaded(level, eye, center)) {
            return null;
        }
        if (NavalCombatDamage.hasClearBlockLine(level, player, eye, center)) {
            return center;
        }
        Vec3 head = cand.getEyePosition();
        if (NavalCombatDamage.hasClearBlockLine(level, player, eye, head)) {
            return head;
        }
        Vec3 upper = new Vec3(center.x, box.minY + (box.maxY - box.minY) * 0.72, center.z);
        if (NavalCombatDamage.hasClearBlockLine(level, player, eye, upper)) {
            return upper;
        }
        return null;
    }

    private static boolean isValidSecondaryHostile(ServerPlayer player, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isSpectator()) return false;
        // 严格尊重水下潜艇隐匿规则；浅水（<=4 格水深）或主动锁敌玩家的溺尸/守卫者等敌对水生怪允许副炮近防还击。
        if (entity instanceof com.lex0v0.piranport.content.entity.abyssal.AbyssalSubmarineEntity sub
                && sub.isSubmergedStealthed()) {
            return false;
        }
        if (entity.isEyeInFluid(FluidTags.WATER)) {
            boolean activelyTargeting = entity instanceof Mob mob && NavalCombatDamage.isMobTargeting(mob, player);
            if (!activelyTargeting && !isWithinShallowWater(entity, SECONDARY_MAX_UNDERWATER_DEPTH)) {
                return false;
            }
        }
        if (NavalCombatDamage.isFriendlyOrImmune(entity, player)) return false;
        return com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy.canAutoTarget(entity, player);
    }

    private static boolean isWithinShallowWater(LivingEntity entity, double maxDepth) {
        int bx = Mth.floor(entity.getX());
        int bz = Mth.floor(entity.getZ());
        int startY = Mth.floor(entity.getEyeY());
        int maxSteps = Math.max(1, (int) Math.ceil(maxDepth));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= maxSteps; dy++) {
            cursor.set(bx, startY + dy, bz);
            if (!entity.level().getFluidState(cursor).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private record LockCandidate(LivingEntity entity, ObservationSource source) {}

    private static @Nullable LockCandidate findLockCandidateWithSource(ServerPlayer player, LockSensorProfile sensor) {
        boolean weaponsFree = PlayerRiggingRules.isWeaponsFreeMode(player);
        boolean hasRecon = !SensorContactTracker.findActiveReconPlanes(player).isEmpty();
        double maxRange = Math.max(sensor.maxLockRange(), sensor.maxUnderwaterLockRange());
        if (hasRecon) {
            maxRange = Math.max(maxRange, AircraftBallisticsMath.RECON_RELAY_MAX_RANGE);
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        AABB box = player.getBoundingBox().inflate(maxRange);
        List<LivingEntity> entities = player.level().getEntitiesOfClass(LivingEntity.class, box, e ->
                com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy.canManualLock(e, player, weaponsFree));
        LivingEntity best = null;
        ObservationSource bestSource = ObservationSource.SELF;
        double bestAngle = LOCK_ACQUIRE_CONE_DEG;
        double bestDistSqr = Double.MAX_VALUE;
        for (LivingEntity entity : entities) {
            boolean underwater = entity.isUnderWater();
            Vec3 center = entity.getBoundingBox().getCenter();
            double distSqr = eye.distanceToSqr(center);
            if (distSqr < 0.25) continue;
            double angle = BallisticFcsSolver.angularDistanceDeg(look, center.subtract(eye));
            if (angle > LOCK_ACQUIRE_CONE_DEG) continue;

            ObservationSource candidateSource = null;
            if (underwater) {
                if (FireControlLockState.isTargetWithinSelfSensorRange(entity, true, sensor, distSqr, false, 0, 0)
                        && FireControlLockState.hasClearLineOfSight(player, eye, center, entity)) {
                    candidateSource = ObservationSource.SELF;
                }
            } else {
                if (FireControlLockState.isTargetWithinSelfSensorRange(entity, false, sensor, distSqr, false, 0, 0)
                        && FireControlLockState.hasClearLineOfSight(player, eye, center, entity)) {
                    candidateSource = ObservationSource.SELF;
                } else if (hasRecon
                        && distSqr <= AircraftBallisticsMath.RECON_RELAY_MAX_RANGE * AircraftBallisticsMath.RECON_RELAY_MAX_RANGE
                        && SensorContactTracker.isReconRelayTargetVisible(player, entity)) {
                    candidateSource = ObservationSource.RECON_RELAY;
                }
            }
            if (candidateSource == null) continue;
            if (angle < bestAngle - 0.15 || (Math.abs(angle - bestAngle) <= 0.15 && distSqr < bestDistSqr)) {
                bestAngle = angle;
                bestDistSqr = distSqr;
                best = entity;
                bestSource = candidateSource;
            }
        }
        return best == null ? null : new LockCandidate(best, bestSource);
    }

    private static Vec3 resolveFreeAimPoint(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 rawEnd = eye.add(look.scale(FREE_AIM_CONVERGENCE_RANGE));
        var chunkSource = player.serverLevel().getChunkSource();
        double loadedFrac = ZoomBallisticsMath.maxLoadedSegmentFraction(
                eye.x, eye.z, rawEnd.x, rawEnd.z, (cx, cz) -> chunkSource.getChunkNow(cx, cz) != null);
        if (loadedFrac <= 1.0E-4) return eye;
        double safeFrac = Math.max(0.0, loadedFrac - 0.01);
        if (safeFrac <= 1.0E-4) return eye;
        Vec3 end = eye.lerp(rawEnd, safeFrac);
        HitResult blockHit = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 targetEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        AABB search = new AABB(eye, targetEnd).inflate(1.0);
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

    private static boolean canAdjustTacticalSettings(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (player.containerMenu != player.inventoryMenu) return false;
        if (!PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        return data.transformed() && data.hasCore();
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

    private static List<Integer> collectChannelSlots(RiggingItemHandler weaponInv, WeaponCombatSpec selectedSpec) {
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        List<Integer> list = new ArrayList<>(slots);
        CombatWeaponChannel targetChannel = selectedSpec.combatChannel();
        for (int i = 0; i < slots; i++) {
            WeaponCombatSpec spec = operationalManualSpec(weaponInv, i);
            if (spec != null && spec.combatChannel() == targetChannel) {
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
                int take = Math.min(remaining, stack.getCount());
                ItemStack extracted = ammoInv.extractItem(i, take, false);
                remaining -= extracted.getCount();
            }
        }
        return amount - remaining;
    }

    static @Nullable net.minecraft.world.item.Item ammoItemFor(AmmunitionType type) {
        if (type == null) return null;
        return switch (type) {
            case HIGH_EXPLOSIVE_SHELL -> com.lex0v0.piranport.registry.ModItems.HIGH_EXPLOSIVE_SHELL.get();
            case ARMOR_PIERCING_SHELL -> com.lex0v0.piranport.registry.ModItems.ARMOR_PIERCING_SHELL.get();
            case ANTI_AIRCRAFT_SHELL -> com.lex0v0.piranport.registry.ModItems.ANTI_AIRCRAFT_SHELL.get();
            case DEPTH_CHARGE -> com.lex0v0.piranport.registry.ModItems.DEPTH_CHARGE.get();
            case STRAIGHT_RUNNING_TORPEDO -> com.lex0v0.piranport.registry.ModItems.STRAIGHT_RUNNING_TORPEDO.get();
            case GUIDED_TORPEDO -> com.lex0v0.piranport.registry.ModItems.GUIDED_TORPEDO.get();
            case ANTI_SHIP_MISSILE -> com.lex0v0.piranport.registry.ModItems.ANTI_SHIP_MISSILE.get();
            case ANTI_AIRCRAFT_MISSILE -> com.lex0v0.piranport.registry.ModItems.ANTI_AIRCRAFT_MISSILE.get();
        };
    }

    // 向上扫描水下目标头顶连续水柱寻找开阔水面高度（仅查已加载区块），供声呐锁定深水炸弹按入水点+沉降提前量解算。
    private static double findWaterSurfaceAbove(ServerLevel level, Vec3 point) {
        int bx = net.minecraft.util.Mth.floor(point.x);
        int by = net.minecraft.util.Mth.floor(point.y);
        int bz = net.minecraft.util.Mth.floor(point.z);
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return Double.NaN;
        int topWaterY = Integer.MIN_VALUE;
        for (int dy = 0; dy <= 16; dy++) {
            BlockPos check = new BlockPos(bx, by + dy, bz);
            var fluid = level.getFluidState(check);
            if (fluid.is(FluidTags.WATER)) {
                topWaterY = by + dy;
                if (!level.getFluidState(check.above()).is(FluidTags.WATER)) {
                    return check.getY() + fluid.getHeight(level, check);
                }
            } else if (topWaterY != Integer.MIN_VALUE) {
                BlockPos top = new BlockPos(bx, topWaterY, bz);
                return top.getY() + level.getFluidState(top).getHeight(level, top);
            }
        }
        return Double.NaN;
    }
}
