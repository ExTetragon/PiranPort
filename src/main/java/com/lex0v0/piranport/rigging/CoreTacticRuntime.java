package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingProficiency;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModMobEffects;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 单核 0–200 熟练度与 10 门机制错位核心战术的统一运行时总控（严格经由 NavalFactionPolicy 守 R9，绝不污染核心组件存储瞬态）。
public final class CoreTacticRuntime {
    public static final ResourceLocation HIGH_ANGLE_SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "tactic_high_angle_evasion_speed");

    // T 字有利 HE 破甲易伤瞬态表（entityUuid -> overworld expiryTick，刷新不叠层，停服清空）。
    private static final Map<UUID, Long> ARMOR_BREAK_EXPIRY = new ConcurrentHashMap<>();

    private CoreTacticRuntime() {}

    public static double tacticEffect(ResourceLocation tacticId, String key, double fallback) {
        return com.lex0v0.piranport.domain.npc.NpcCatalog.coreTactic(tacticId)
                .map(def -> def.effectOrDefault(key, fallback))
                .orElse(fallback);
    }

    public static double unfitReloadMultiplier(boolean lightEquipment) {
        return lightEquipment ? Math.clamp(tacticEffect(CoreTacticMath.LIGHT_EQUIPMENT, "unfit_reload_mult",
                CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_RELOAD_MULT), 1.0, 2.5) : RiggingFitEvaluator.UNFIT_RELOAD_MULTIPLIER;
    }

    public static double unfitDispersionMultiplier(boolean lightEquipment) {
        return lightEquipment ? Math.clamp(tacticEffect(CoreTacticMath.LIGHT_EQUIPMENT, "unfit_dispersion_mult",
                CoreTacticMath.LIGHT_EQUIPMENT_UNFIT_DISPERSION_MULT), 1.0, 2.5) : RiggingFitEvaluator.UNFIT_DISPERSION_MULTIPLIER;
    }

    public static void clearAll() {
        ARMOR_BREAK_EXPIRY.clear();
    }

    public static boolean hasActiveTactic(@Nullable Player player, ResourceLocation tacticId) {
        if (player == null || tacticId == null) return false;
        if (player.level().isClientSide) {
            var self = ClientRiggingCache.self();
            return self.transformed() && self.hasEquippedTactic(tacticId);
        }
        if (!(player instanceof ServerPlayer sp) || !PlayerRiggingRules.hasData(sp)) return false;
        PlayerRiggingData data = sp.getData(ModAttachments.PLAYER_RIGGING);
        return data.transformed() && data.hasCore() && RiggingCoreRules.hasActiveTactic(data.internalCore(), tacticId);
    }

    public static int activeProficiency(@Nullable Player player) {
        if (player == null) return 0;
        if (player.level().isClientSide) {
            return ClientRiggingCache.self().proficiency();
        }
        if (!(player instanceof ServerPlayer sp) || !PlayerRiggingRules.hasData(sp)) return 0;
        PlayerRiggingData data = sp.getData(ModAttachments.PLAYER_RIGGING);
        return data.hasCore() ? RiggingCoreRules.getProficiency(data.internalCore()) : 0;
    }

    // 1. 旱地行舟：双端同源判定。
    public static boolean canNavigateOnLand(@Nullable Player player) {
        if (player == null) return false;
        if (player.level().isClientSide) {
            var self = ClientRiggingCache.self();
            return self.transformed() && self.landNavigationEnabled()
                    && self.hasEquippedTactic(CoreTacticMath.LAND_NAVIGATION);
        }
        if (!(player instanceof ServerPlayer sp) || !PlayerRiggingRules.hasData(sp)) return false;
        PlayerRiggingData data = sp.getData(ModAttachments.PLAYER_RIGGING);
        return data.transformed() && data.hasCore() && data.isLandNavigationEnabled()
                && RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.LAND_NAVIGATION);
    }

    public static boolean toggleLandNavigation(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.LAND_NAVIGATION)) {
            player.displayClientMessage(Component.translatable("message.piranport.tactic.need_land_navigation"), true);
            return false;
        }
        boolean next = !data.isLandNavigationEnabled();
        data.setLandNavigationEnabled(next);
        if (next) ModAdvancements.grant(player, ModAdvancements.LAND_NAVIGATION);
        if (!next && !player.isInWater()) {
            PlayerRiggingRules.updateSurfaceStepHeight(player, false);
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        player.displayClientMessage(Component.translatable(next
                ? "message.piranport.tactic.land_navigation_on"
                : "message.piranport.tactic.land_navigation_off"), true);
        return true;
    }

    // 2. 突击阵型：仅在冲刺档位生效（站桩或巡航零收益）。
    public static boolean isAssaultFormationActive(@Nullable ServerPlayer player, @Nullable PlayerRiggingData data) {
        return player != null && data != null && data.transformed() && data.hasCore()
                && data.cruiseGear() == CruiseGear.SPRINT
                && RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.ASSAULT_FORMATION);
    }

    // 3. T 字有利：目标距离 >= 36 格或侧弦横移齐射触发。
    public static boolean isCrossingTheTTriggered(ServerPlayer player, PlayerRiggingData data, @Nullable Vec3 targetPos) {
        if (player == null || data == null || !data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.CROSSING_THE_T)) return false;
        double dist = targetPos != null ? player.getEyePosition().distanceTo(targetPos) : 0.0;
        Vec3 look = player.getLookAngle();
        double horizLen = Math.hypot(look.x, look.z);
        double lateral = 0.0;
        if (horizLen > 1.0E-4) {
            double rx = -look.z / horizLen;
            double rz = look.x / horizLen;
            double dispLat = Math.abs(data.lastHorizDx() * rx + data.lastHorizDz() * rz);
            Vec3 dm = player.getDeltaMovement();
            double velLat = Math.abs(dm.x * rx + dm.z * rz);
            lateral = Math.max(dispLat, velLat);
        }
        double minRange = Math.max(0.0, tacticEffect(CoreTacticMath.CROSSING_THE_T, "min_range", CoreTacticMath.CROSSING_THE_T_MIN_RANGE));
        if (Double.isFinite(dist) && dist >= minRange) {
            return true;
        }
        return Double.isFinite(lateral) && Math.abs(lateral) >= CoreTacticMath.CROSSING_THE_T_MIN_STRAFE_SPEED;
    }

    public static boolean isRealCombatTarget(@Nullable Entity target) {
        if (!(target instanceof LivingEntity living)) return false;
        if (living instanceof NavalTargetDummyEntity || living instanceof AerialTargetDummyEntity) return false;
        return !NavalFactionPolicy.isFriendlyOrNonCombatantNpc(living);
    }

    public static void applyCrossingTheTVulnerability(@Nullable LivingEntity target, long now) {
        if (!isRealCombatTarget(target) || now <= 0L) return;
        if (ARMOR_BREAK_EXPIRY.size() > 128) {
            ARMOR_BREAK_EXPIRY.entrySet().removeIf(e -> e.getValue() <= now);
        }
        ARMOR_BREAK_EXPIRY.put(target.getUUID(), now + CoreTacticMath.CROSSING_THE_T_VULN_TICKS);
    }

    public static float armorBreakVulnerabilityMultiplier(@Nullable LivingEntity target, long now) {
        if (target == null || ARMOR_BREAK_EXPIRY.isEmpty()) return 1.0F;
        Long expiry = ARMOR_BREAK_EXPIRY.get(target.getUUID());
        if (expiry == null) return 1.0F;
        if (expiry > now) {
            return (float) Math.max(1.0, tacticEffect(CoreTacticMath.CROSSING_THE_T, "he_vuln_mult", CoreTacticMath.CROSSING_THE_T_VULN_DAMAGE_MULT));
        }
        ARMOR_BREAK_EXPIRY.remove(target.getUUID(), expiry);
        return 1.0F;
    }

    // 4. 大角度规避：受真实敌方伤害或被挂进水触发（15s CD），给 3s +28% 爆发移速、清/免进水，下一次快修多回 30% 缺失生命。
    public static boolean isHighAngleEvasionActive(@Nullable Player player) {
        if (player == null) return false;
        if (player.level().isClientSide) {
            return ClientRiggingCache.self().highAngleEvasionActive();
        }
        if (!(player instanceof ServerPlayer sp) || !PlayerRiggingRules.hasData(sp)) return false;
        PlayerRiggingData data = sp.getData(ModAttachments.PLAYER_RIGGING);
        return data.transformed() && data.highAngleEvasionBuffEndTick() > PlayerRiggingRules.overworldGameTime(sp);
    }

    public static boolean tryTriggerHighAngleEvasion(ServerPlayer player, PlayerRiggingData data, long now, boolean realEnemyCause) {
        if (!realEnemyCause || player == null || data == null || !data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.HIGH_ANGLE_EVASION)) return false;
        if (now < data.highAngleEvasionCooldownEndTick()) return false;

        int cdTicks = Math.max(20, (int) Math.round(tacticEffect(CoreTacticMath.HIGH_ANGLE_EVASION, "cooldown_ticks", CoreTacticMath.HIGH_ANGLE_EVASION_COOLDOWN_TICKS)));
        int durTicks = Math.max(1, (int) Math.round(tacticEffect(CoreTacticMath.HIGH_ANGLE_EVASION, "duration_ticks", CoreTacticMath.HIGH_ANGLE_EVASION_DURATION_TICKS)));
        data.setHighAngleEvasionCooldownEndTick(now + cdTicks);
        data.setHighAngleEvasionBuffEndTick(now + durTicks);
        data.setHighAngleEvasionQuickRepairReady(true);
        if (player.hasEffect(ModMobEffects.FLOODING)) {
            player.removeEffect(ModMobEffects.FLOODING);
            data.setFloodingAppliedTick(0L);
        }
        syncHighAngleSpeedModifier(player, true);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BREEZE_SLIDE, SoundSource.PLAYERS, 0.55F, 1.35F);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        return true;
    }

    public static void tickHighAngleEvasion(ServerPlayer player, PlayerRiggingData data, long now) {
        boolean active = data != null && data.transformed() && data.highAngleEvasionBuffEndTick() > now;
        syncHighAngleSpeedModifier(player, active);
        if (active && player.hasEffect(ModMobEffects.FLOODING)) {
            player.removeEffect(ModMobEffects.FLOODING);
            data.setFloodingAppliedTick(0L);
        }
    }

    public static void syncHighAngleSpeedModifier(ServerPlayer player, boolean active) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        boolean has = attr.hasModifier(HIGH_ANGLE_SPEED_MODIFIER_ID);
        if (active && !has) {
            double mult = Math.max(1.0, tacticEffect(CoreTacticMath.HIGH_ANGLE_EVASION, "speed_mult", CoreTacticMath.HIGH_ANGLE_EVASION_SPEED_MULT));
            attr.addTransientModifier(new AttributeModifier(
                    HIGH_ANGLE_SPEED_MODIFIER_ID,
                    mult - 1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else if (!active && has) {
            attr.removeModifier(HIGH_ANGLE_SPEED_MODIFIER_ID);
        }
    }

    public static float consumeHighAngleQuickRepairBonus(ServerPlayer player, PlayerRiggingData data) {
        if (player == null || data == null || !data.isHighAngleEvasionQuickRepairReady()) return 0.0F;
        data.setHighAngleEvasionQuickRepairReady(false);
        if (!data.transformed() || !data.hasCore()
                || !RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.HIGH_ANGLE_EVASION)) {
            return 0.0F;
        }
        float missing = Math.max(0.0F, player.getMaxHealth() - player.getHealth());
        float ratio = (float) Math.clamp(tacticEffect(CoreTacticMath.HIGH_ANGLE_EVASION, "quick_repair_missing_ratio",
                CoreTacticMath.HIGH_ANGLE_EVASION_QUICK_REPAIR_MISSING_RATIO), 0.0, 1.0);
        float bonus = missing * ratio;
        if (bonus > 0.0F) {
            player.heal(bonus);
        }
        return bonus;
    }

    // 5. 鱼雷伏击：潜艇破隐首轮齐射（含该轮全部错峰发射器），或水面舰无火控锁定手瞄直航扇面雷触发。
    public static boolean isTorpedoAmbushTriggered(
            ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
            boolean launchedUnderwater, boolean usedFcsLock, TorpedoType torpedoType, long now) {
        return isTorpedoAmbushTriggered(player, data, ship, launchedUnderwater, usedFcsLock, torpedoType, now, false);
    }

    public static boolean isTorpedoAmbushTriggered(
            ServerPlayer player, PlayerRiggingData data, ShipDefinition ship,
            boolean launchedUnderwater, boolean usedFcsLock, TorpedoType torpedoType, long now,
            boolean inheritedSubmarineAmbush) {
        if (player == null || data == null || ship == null || !data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.TORPEDO_AMBUSH)) return false;
        if (ship.type() == ShipType.SUBMARINE) {
            return launchedUnderwater && (inheritedSubmarineAmbush || now >= data.stealthBrokenEndTick());
        }
        return !usedFcsLock && torpedoType == TorpedoType.STRAIGHT;
    }

    // 6. 航空压制：存在己方在空且未返航的 CAP 战斗机，或处于中继有效距离内的己方在空彩云侦察机时赋能攻击机。
    public static boolean hasAirSupremacySupport(ServerPlayer player, PlayerRiggingData data) {
        if (player == null || data == null || !data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.AIR_SUPREMACY)) return false;
        if (!SensorContactTracker.findActiveReconPlanes(player).isEmpty()) {
            return true;
        }
        for (var entry : data.activeSortiesView().entrySet()) {
            int slot = entry.getKey();
            var rec = entry.getValue();
            if (rec == null) continue;
            var flightState = data.aircraftFlightState(slot);
            if (flightState == com.lex0v0.piranport.domain.combat.AircraftFlightState.RTB
                    || flightState == com.lex0v0.piranport.domain.combat.AircraftFlightState.IDLE) {
                continue;
            }
            var specOpt = AircraftCombatCatalog.find(rec.equipmentId());
            if (specOpt.isEmpty()) continue;
            AircraftRole role = specOpt.get().role();
            if (role == AircraftRole.FIGHTER && rec.tacticalMode() == AircraftTacticalMode.CAP) {
                return true;
            }
        }
        return false;
    }

    // 7. 对空弹幕：仅在真实 MAWS 来袭导弹告警或 64 格内存在敌方在空舰载机时触发（演习空靶与普通预览锁定不激活）。
    public static boolean isAaBarrageActive(ServerPlayer player, PlayerRiggingData data) {
        if (player == null || data == null || !data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.AA_BARRAGE)) return false;
        if (data.mawsThreat() != null) return true;
        if (!com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex.hasAircraft(player.level())) {
            return false;
        }
        AABB box = player.getBoundingBox().inflate(CoreTacticMath.AA_BARRAGE_AIRCRAFT_ALERT_RANGE);
        return com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex.anyAircraft(
                player.level(), box, p -> !p.isTerminated() && p.isHostileTo(player));
    }

    public static boolean onAaBarrageInterceptOrShootdown(ServerPlayer player) {
        if (player == null || !PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.AA_BARRAGE)) return false;
        long now = PlayerRiggingRules.overworldGameTime(player);
        double refundRatio = Math.clamp(tacticEffect(CoreTacticMath.AA_BARRAGE, "mk10_refund_ratio",
                CoreTacticMath.AA_BARRAGE_MK10_REFUND_RATIO), 0.0, 1.0);
        boolean changed = false;

        long autoEnd = data.mk10AutoGuardCooldownEndTick();
        if (autoEnd > now) {
            long nextAuto = CoreTacticMath.refundRemainingCooldownTicks(now, autoEnd, refundRatio);
            if (nextAuto != autoEnd) {
                data.setMk10AutoGuardCooldownEndTick(nextAuto);
                changed = true;
            }
        }
        var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
        int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
        for (int slot = 0; slot < slots; slot++) {
            long end = data.weaponReloadEndTick(slot);
            if (end <= now) continue;
            ItemStack st = weaponInv.getStackInSlot(slot);
            var specOpt = com.lex0v0.piranport.content.item.equipment.EquipmentRules.definition(st)
                    .flatMap(d -> WeaponCombatCatalog.find(d.id()));
            if (specOpt.isPresent() && specOpt.get().isAntiAirMissile()) {
                long next = CoreTacticMath.refundRemainingCooldownTicks(now, end, refundRatio);
                if (next != end) {
                    data.setWeaponReload(slot, next, data.weaponReloadDurationTicks(slot));
                    changed = true;
                }
            }
        }
        if (changed) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
        }
        return changed;
    }

    // 8. 弹药整备 & 实战击杀成长统一入口：严格排除演习海/空标靶与友好 NPC。
    public static void onRealEnemyKill(ServerPlayer player, LivingEntity victim) {
        if (player == null || victim == null || !PlayerRiggingRules.hasData(player)) return;
        if (!isRealCombatTarget(victim)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return;

        long now = PlayerRiggingRules.overworldGameTime(player);
        ResourceLocation victimTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        CoreTacticMath.KillProgression reward;
        if (victim instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity abyssal) {
            var spec = abyssal.activeSpec();
            reward = CoreTacticMath.killRewardsForAbyssal(spec.identity().killRewardTier(), spec.tier());
        } else {
            reward = CoreTacticMath.killRewardsForEntity(victimTypeId, victim instanceof Enemy);
        }
        boolean dirty = false;
        if (reward.isNonZero()) {
            var res = RiggingCoreRules.advanceProficiencyAndTraining(
                    data.internalCore(), reward.proficiencyMilli(), reward.trainingGain(), true);
            if (res.changed()) {
                dirty = true;
                handleProgressionFeedback(player, data, res);
            }
        }

        // 弹药整备：击杀真实敌对目标触发（6s 内置冷却）→ 返还主炮/鱼雷 35% 剩余装填，并置下一次射击 25% 免耗弹标记。
        if (reward.isNonZero() && RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.AMMO_READINESS)
                && now >= data.ammoReadinessCooldownEndTick()) {
            int cdTicks = Math.max(20, (int) Math.round(tacticEffect(CoreTacticMath.AMMO_READINESS, "cooldown_ticks",
                    CoreTacticMath.AMMO_READINESS_COOLDOWN_TICKS)));
            double refundRatio = Math.clamp(tacticEffect(CoreTacticMath.AMMO_READINESS, "reload_refund_ratio",
                    CoreTacticMath.AMMO_READINESS_RELOAD_REFUND_RATIO), 0.0, 1.0);
            data.setAmmoReadinessCooldownEndTick(now + cdTicks);
            data.setAmmoReadinessFreeShotPending(true);
            var weaponInv = RiggingCoreRules.inventory(data.internalCore(), RiggingRegion.WEAPONS);
            int slots = Math.min(PlayerRiggingData.WEAPON_WARMUP_SLOTS, weaponInv.getSlots());
            for (int slot = 0; slot < slots; slot++) {
                long end = data.weaponReloadEndTick(slot);
                if (end <= now) continue;
                ItemStack st = weaponInv.getStackInSlot(slot);
                var specOpt = com.lex0v0.piranport.content.item.equipment.EquipmentRules.definition(st)
                        .flatMap(d -> WeaponCombatCatalog.find(d.id()));
                if (specOpt.isPresent() && (specOpt.get().isMainGun() || specOpt.get().isTorpedo())) {
                    long next = CoreTacticMath.refundRemainingCooldownTicks(now, end, refundRatio);
                    data.setWeaponReload(slot, next, data.weaponReloadDurationTicks(slot));
                }
            }
            dirty = true;
        }
        if (dirty) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
        }
    }

    public static boolean consumeAmmoReadinessFreeShot(
            @Nullable ServerPlayer player, PlayerRiggingData data, WeaponCombatSpec spec, double roll01) {
        if (player == null || data == null || spec == null) return false;
        if (!spec.isMainGun() && !spec.isTorpedo()) return false;
        if (!data.isAmmoReadinessFreeShotPending()) return false;
        data.setAmmoReadinessFreeShotPending(false);
        if (!data.transformed() || !data.hasCore()
                || !RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.AMMO_READINESS)) {
            return false;
        }
        double chance = Math.clamp(tacticEffect(CoreTacticMath.AMMO_READINESS, "free_shot_chance",
                CoreTacticMath.AMMO_READINESS_FREE_SHOT_CHANCE), 0.0, 1.0);
        return roll01 < chance;
    }

    // 9. 不沉传奇：生命值 < 35% 或损管 10s 抢修带期间生效。
    public static boolean isUnsinkableActive(@Nullable Player player) {
        if (player == null) return false;
        if (player.level().isClientSide) {
            return ClientRiggingCache.self().unsinkableActive();
        }
        if (!(player instanceof ServerPlayer sp) || !PlayerRiggingRules.hasData(sp)) return false;
        PlayerRiggingData data = sp.getData(ModAttachments.PLAYER_RIGGING);
        return isUnsinkableActiveServer(sp, data);
    }

    public static boolean isUnsinkableActiveServer(ServerPlayer player, PlayerRiggingData data) {
        if (player == null || data == null || !data.transformed() || !data.hasCore()) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.UNSINKABLE_LEGEND)) return false;
        boolean dcActive = player.hasEffect(ModMobEffects.DAMAGE_CONTROL_REGEN)
                || data.damageControlRegenPulsesRemaining() > 0;
        if (dcActive) return true;
        float hpThreshold = (float) Math.clamp(tacticEffect(CoreTacticMath.UNSINKABLE_LEGEND, "hp_threshold",
                CoreTacticMath.UNSINKABLE_HP_RATIO_THRESHOLD), 0.05, 0.95);
        float maxHp = player.getMaxHealth();
        return Float.isFinite(maxHp) && maxHp > 0.0F && player.getHealth() < maxHp * hpThreshold;
    }

    // 10. 轻装上阵 + 不沉传奇动态超重档位计算。
    public static RiggingFitEvaluator.OverweightLevel effectiveOverweight(
            @Nullable Player player, RiggingFitEvaluator.OverweightLevel baseFromSnapshot) {
        boolean lightEquip = hasActiveTactic(player, CoreTacticMath.LIGHT_EQUIPMENT);
        boolean unsinkable = isUnsinkableActive(player);
        return CoreTacticMath.adjustedOverweight(baseFromSnapshot, lightEquip, unsinkable);
    }

    public static boolean isLightEquipmentOutOfCombatCruise(
            ServerPlayer player, PlayerRiggingData data, CruiseGear gear, long now) {
        if (player == null || data == null || gear != CruiseGear.CRUISE) return false;
        if (!RiggingCoreRules.hasActiveTactic(data.internalCore(), CoreTacticMath.LIGHT_EQUIPMENT)) return false;
        return !RiggingTransformRules.isInCombatForRefuel(data, now)
                && !data.hasAnyActiveSortie()
                && !data.lockState().hasLock();
    }

    // 有效航行里程推进熟练度与研修进度（每 200 格 -> +1.0 熟 / +35 研修，原地挂机或未变身零收益）。
    public static boolean tickSailingProgression(
            ServerPlayer player, PlayerRiggingData data, CruiseGear gear, double dispSqr, boolean navigableOrSubmerged) {
        if (player == null || data == null || !data.transformed() || !data.hasCore()) return false;
        if (!navigableOrSubmerged || gear == CruiseGear.IDLE || !Double.isFinite(dispSqr) || dispSqr <= 1.0E-4) {
            return false;
        }
        double step = Math.min(2.5, Math.sqrt(dispSqr));
        double acc = data.sailingDistanceAccumulator() + step;
        if (acc < CoreTacticMath.SAILING_STEP_BLOCKS) {
            data.setSailingDistanceAccumulator(acc);
            return false;
        }
        boolean anyChanged = false;
        while (acc >= CoreTacticMath.SAILING_STEP_BLOCKS) {
            acc -= CoreTacticMath.SAILING_STEP_BLOCKS;
            var res = RiggingCoreRules.advanceProficiencyAndTraining(
                    data.internalCore(),
                    CoreTacticMath.SAILING_PROFICIENCY_MILLI,
                    CoreTacticMath.SAILING_TRAINING_GAIN,
                    true);
            if (res.changed()) {
                anyChanged = true;
                handleProgressionFeedback(player, data, res);
            }
        }
        data.setSailingDistanceAccumulator(acc);
        return anyChanged;
    }

    public static void handleProgressionFeedback(
            ServerPlayer player, PlayerRiggingData data, RiggingCoreRules.ProgressionResult res) {
        if (res.proficiencyGained() > 0 && res.newProficiency() == RiggingProficiency.MAX) {
            ModAdvancements.grant(player, ModAdvancements.ACE_CORE);
        }
        ResourceLocation graduated = res.graduatedTacticId();
        if (graduated != null) {
            data.invalidateSnapshot();
            ModAdvancements.grant(player, ModAdvancements.ACADEMY_GRADUATE);
            if (PiranPort.MODID.equals(graduated.getNamespace())) {
                ModAdvancements.award(player, ModAdvancements.ACADEMY_MASTER, graduated.getPath());
            }
            if (CoreTacticMath.LAND_NAVIGATION.equals(graduated)) {
                ModAdvancements.grant(player, ModAdvancements.LAND_NAVIGATION);
            }
            String tacticKey = "tactic.piranport." + graduated.getPath();
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    com.lex0v0.piranport.registry.ModSounds.TACTICAL_MASTERY.get(), SoundSource.PLAYERS, 0.75F, 1.10F);
            player.displayClientMessage(Component.translatable(
                    "message.piranport.academy.tactic_graduated",
                    Component.translatable(tacticKey)), true);
        }
    }

    // 学院事务写回入口（供 NpcTransactionService 在同一服务端线程安全修改玩家已穿戴核心并同步状态）。
    public static @Nullable ItemStack peekValidEquippedCore(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) return null;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.hasCore()) return null;
        ItemStack core = data.internalCore();
        return RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID ? core : null;
    }

    public static boolean commitEquippedCoreTacticsChange(
            ServerPlayer player, java.util.function.Function<ItemStack, Boolean> mutator) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.hasCore()) return false;
        ItemStack core = data.internalCore();
        if (RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) return false;
        if (!Boolean.TRUE.equals(mutator.apply(core))) return false;
        data.invalidateSnapshot();
        // 卸下战术立即清零其待发挂起增益与瞬态移速修饰符（完整保留冷却时间，防止换槽偷吃增益）。
        if (!RiggingCoreRules.hasActiveTactic(core, CoreTacticMath.AMMO_READINESS)) {
            data.setAmmoReadinessFreeShotPending(false);
        }
        if (!RiggingCoreRules.hasActiveTactic(core, CoreTacticMath.HIGH_ANGLE_EVASION)) {
            data.setHighAngleEvasionQuickRepairReady(false);
            data.setHighAngleEvasionBuffEndTick(0L);
            syncHighAngleSpeedModifier(player, false);
        }
        if (data.transformed()) {
            PlayerRiggingRules.policy().syncTransientAttributes(player, data);
            if (!canNavigateOnLand(player) && !player.isInWater()) {
                PlayerRiggingRules.updateSurfaceStepHeight(player, false);
            }
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        return true;
    }

    public static RiggingCoreRules.ProgressionResult advanceEquippedCoreFromAcademy(
            ServerPlayer player, int profWholePoints, int trainingGain) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) {
            return RiggingCoreRules.ProgressionResult.NONE;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.hasCore()) return RiggingCoreRules.ProgressionResult.NONE;
        ItemStack core = data.internalCore();
        if (RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) {
            return RiggingCoreRules.ProgressionResult.NONE;
        }
        var res = RiggingCoreRules.advanceProficiencyAndTraining(
                core, Math.max(0, profWholePoints) * CoreTacticMath.PROFICIENCY_MILLI_UNIT, trainingGain, false);
        if (res.changed()) {
            handleProgressionFeedback(player, data, res);
            data.invalidateSnapshot();
            if (data.transformed()) {
                PlayerRiggingRules.policy().syncTransientAttributes(player, data);
            }
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
        }
        return res;
    }
}
