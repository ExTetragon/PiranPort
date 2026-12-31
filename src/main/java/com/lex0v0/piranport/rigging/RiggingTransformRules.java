package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.effect.FlammableMobEffect;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModMobEffects;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.EffectCures;

// 舰娘变身状态机、负面净化、核心外部失效兜底、三档耗油、油尽惩罚与舰载机自动补油总控规则。
public final class RiggingTransformRules {
    public static final int OUT_OF_FUEL_DURATION_TICKS = 200;
    public static final int AIRCRAFT_REFUEL_INTERVAL_TICKS = 20;
    public static final int AIRCRAFT_REFUEL_PER_BATCH_MB = 200;

    public enum ExitReason {
        VOLUNTARY,
        OUT_OF_FUEL,
        CORE_INVALIDATED,
        CREATIVE_NO_FUEL_EXIT,
        DEATH,
        SPECTATOR
    }

    private RiggingTransformRules() {}

    // 在空舰载机锁槽判定：物理物品永驻核心槽，放飞期间服务端查出击账本、客户端查轻量缓存掩码。
    public static boolean isSlotLockedByDeployedAircraft(Player player, RiggingRegion region, int localSlot) {
        if (player == null || region != RiggingRegion.WEAPONS
                || localSlot < 0 || localSlot >= PlayerRiggingData.WEAPON_WARMUP_SLOTS) {
            return false;
        }
        if (player.level().isClientSide) {
            return ClientRiggingCache.self().isAircraftSlotLocked(localSlot);
        }
        return PlayerRiggingRules.hasData(player)
                && player.getData(ModAttachments.PLAYER_RIGGING).hasActiveSortie(localSlot);
    }

    public static long cooldownDurationTicks() {
        return Math.max(0L, Config.TRANSFORM_COOLDOWN_SECONDS.get()) * 20L;
    }

    public static long hotSwapWarmupTicks() {
        return Math.max(0L, Config.HOT_SWAP_WARMUP_SECONDS.get()) * 20L;
    }

    public static int minTransformFuelMb() {
        return Math.max(0, Config.MIN_TRANSFORM_FUEL_MB.get());
    }

    // 舰载机自动补油的核心保底油量：按配置巡航秒数核算，且不低于入场变身门槛。
    public static int aircraftRefuelReserveMb(ShipSize size) {
        if (size == null) return minTransformFuelMb();
        int seconds = Math.max(0, Config.AIRCRAFT_REFUEL_RESERVE_SECONDS.get());
        return Math.max(CruiseGear.CRUISE.fuelPerSecond(size) * seconds, minTransformFuelMb());
    }

    // 客户端实际疾跑键边沿同步：供服务端水面三档判定与耗油对齐，不依赖易被水表清零的原版 isSprinting。
    public static void setSurfaceSprinting(ServerPlayer player, boolean sprinting) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return;
        data.setSurfaceSprinting(sprinting);
    }

    // 同步客户端潜艇六向潜航输入位掩码（仅在变化沿发送），驱动服务端潜航三档耗油与动力损耗。
    public static void setSubmarineInputMask(ServerPlayer player, byte mask) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return;
        data.setSubmarineInputMask(mask);
    }

    // 判定玩家当前是否处于有效潜艇水下隐匿态（潜深 >= 2 格且未处于发雷 4s 破隐窗口内）。
    public static boolean isSubmarineStealthed(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return false;
        boolean isSub = RiggingCoreRules.definition(data.internalCore())
                .map(def -> def.type() == ShipType.SUBMARINE).orElse(false);
        if (!isSub) return false;
        double depth = ShipSurfaceNavigation.measureEyeDepthBelowWaterSurface(player.level(), player);
        long now = PlayerRiggingRules.overworldGameTime(player);
        return UnderwaterStealthPolicy.isStealthActive(true, true, depth, now, data.stealthBrokenEndTick());
    }

    // 显式目标意图变身请求：同态重复请求静默忽略，防连按翻转。
    public static boolean requestTransform(ServerPlayer player, boolean wantTransformed) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        boolean currentlyTransformed = PlayerRiggingRules.isTransformed(player);
        if (wantTransformed == currentlyTransformed) return false;
        return wantTransformed ? enterTransformed(player) : exitTransformed(player, ExitReason.VOLUNTARY);
    }

    // 显式目标意图射控切换：仅变身态且未打开任何容器菜单时允许切入；切入瞬间中止原版持续使用（严禁 releaseUsingItem 误射弓箭）。
    public static boolean requestFireControl(ServerPlayer player, boolean wantActive) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (!PlayerRiggingRules.isTransformed(player)) return false;
        if (wantActive && player.containerMenu != player.inventoryMenu) return false;
        if (PlayerRiggingRules.isFireControlActive(player) == wantActive) return false;
        boolean changed = PlayerRiggingRules.setFireControlActive(player, wantActive);
        if (changed && wantActive && player.isUsingItem()) {
            player.stopUsingItem();
        }
        return changed;
    }

    // 快捷一键「变身 + 进入射控态」（默认 R 键在未变身时触发）：满足变身门槛则一步到位，否则按正常变身失败路径提示。
    public static boolean requestTransformAndFireControl(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (player.containerMenu != player.inventoryMenu) return false;
        if (!PlayerRiggingRules.isTransformed(player)) {
            if (!enterTransformed(player)) {
                return false;
            }
        }
        return requestFireControl(player, true);
    }

    public static boolean enterTransformed(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (!PlayerRiggingRules.hasData(player)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (data.transformed()) return false;
        if (!data.hasCore() || RiggingCoreRules.status(data.internalCore()) != RiggingCoreRules.IdentityStatus.VALID) {
            return false;
        }
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean creative = player.isCreative();
        if (!creative && data.cooldownEndTick() > now) {
            return false;
        }
        int fuel = RiggingCoreRules.fuel(data.internalCore()).getFluid().getAmount();
        if (!creative && fuel < minTransformFuelMb()) {
            player.displayClientMessage(Component.translatable("message.piranport.rigging.insufficient_fuel",
                    fuel, minTransformFuelMb()), true);
            return false;
        }

        data.setTransformed(true);
        data.clearWarmups();
        if (!creative) {
            long cd = cooldownDurationTicks();
            data.setCooldownEndTick(cd > 0L ? now + cd : 0L);
        }
        // 舰娘本身即舰船：在船上进入变身时立即脱离船只并提示。
        if (player.getVehicle() instanceof Boat) {
            player.stopRiding();
            player.displayClientMessage(Component.translatable("message.piranport.rigging.cannot_ride_boat"), true);
        }
        // 进入变身抬高属性上限，并按「截断血量存返」预算启动 10s 整备恢复（期间禁用自动快修，受击立即打断）。
        float oldMaxHealth = player.getMaxHealth();
        PlayerRiggingRules.policy().syncTransientAttributes(player, data);
        float newMaxHealth = player.getMaxHealth();
        float regenBudget = EquipmentSurvivalMath.computeTransformRegenBudget(
                newMaxHealth - oldMaxHealth, data.savedTruncatedHealthBonus());
        if (regenBudget > 1.0E-4F && player.getHealth() < newMaxHealth) {
            int pulses = Math.max(1, EquipmentSurvivalMath.TRANSFORM_REGEN_DURATION_TICKS
                    / EquipmentSurvivalMath.TRANSFORM_REGEN_INTERVAL_TICKS);
            data.startTransformRegen(regenBudget, regenBudget / pulses, pulses);
        } else {
            data.clearTransformRegen();
        }
        cleanseMilkCurableHarmfulEffects(player);

        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        player.level().playSound(null, player.blockPosition(), com.lex0v0.piranport.registry.ModSounds.RIGGING_EQUIP.get(),
                SoundSource.PLAYERS, 0.8F, 1.05F);
        ModAdvancements.grant(player, ModAdvancements.FIRST_TRANSFORM);
        ModLog.debug(ModLog.Event.RIGGING_TRANSFORM, "player", player.getUUID(), "action", "enter",
                "ship", data.activeCoreShipId(), "fuel", fuel, "creative", creative);
        return true;
    }

    // 所有退出变身路径统一收尾：清状态、撤瞬态属性、显式截血、按退出原因结算冷却与惩罚。
    public static boolean exitTransformed(ServerPlayer player, ExitReason reason) {
        if (!PlayerRiggingRules.isEligiblePlayer(player)) return false;
        if (!PlayerRiggingRules.hasData(player)) {
            PlayerRiggingRules.applyTransientModifiers(player, false, 0.0, 0.0);
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return false;
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean creative = player.isCreative();

        if (reason == ExitReason.VOLUNTARY && !creative && data.cooldownEndTick() > now) {
            return false;
        }

        // 退变身前先幂等安全清算所有在空舰载机，保证耐久、余油与退弹准确写回核心。
        PlayerRiggingAircraftController.settleAllSortiesOnBoundary(player, "exit_" + reason.name());
        data = player.getData(ModAttachments.PLAYER_RIGGING);

        float oldHealth = player.getHealth();
        float oldMaxHealth = player.getMaxHealth();
        data.setTransformed(false);
        data.setFireControlActive(false);
        PlayerRiggingRules.applyTransientModifiers(player, false, 0.0, 0.0, 0.0);
        float baseMaxHealth = player.getMaxHealth();
        if (reason == ExitReason.DEATH) {
            data.setSavedTruncatedHealthBonus(PlayerRiggingData.UNSET_TRUNCATED_BONUS);
        } else if (oldHealth >= oldMaxHealth - 1.0E-3F) {
            data.setSavedTruncatedHealthBonus(PlayerRiggingData.UNSET_TRUNCATED_BONUS);
        } else {
            data.setSavedTruncatedHealthBonus(Math.max(0.0F, oldHealth - baseMaxHealth));
        }
        RiggingTransformPolicy.syncOverweightEffect(player, com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.OverweightLevel.NONE);

        if (reason == ExitReason.VOLUNTARY) {
            if (!creative) {
                long cd = cooldownDurationTicks();
                data.setCooldownEndTick(cd > 0L ? now + cd : 0L);
            }
            player.level().playSound(null, player.blockPosition(), com.lex0v0.piranport.registry.ModSounds.RIGGING_EQUIP.get(),
                    SoundSource.PLAYERS, 0.7F, 0.82F);
        } else if (reason == ExitReason.OUT_OF_FUEL) {
            long cd = cooldownDurationTicks();
            data.setCooldownEndTick(cd > 0L ? now + cd : 0L);
            player.addEffect(new MobEffectInstance(ModMobEffects.OUT_OF_FUEL, OUT_OF_FUEL_DURATION_TICKS, 0, false, true, true));
            player.displayClientMessage(Component.translatable("message.piranport.rigging.out_of_fuel"), true);
            player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS, 0.7F, 0.85F);
        } else if (reason == ExitReason.CORE_INVALIDATED) {
            ModLog.warn(ModLog.Event.RIGGING_TRANSFORM, "player", player.getUUID(), "action", "core_invalidated_exit");
            player.displayClientMessage(Component.translatable("message.piranport.rigging.core_invalidated"), true);
        } else if (reason == ExitReason.CREATIVE_NO_FUEL_EXIT) {
            player.displayClientMessage(Component.translatable("message.piranport.rigging.creative_no_fuel_exit"), true);
        }

        boolean sync = reason != ExitReason.DEATH;
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingSurvivalController.releaseSubmarinePoseLock(player);
        SensorContactTracker.clearPlayer(player);
        if (sync) {
            PlayerRiggingNetworking.syncSelfImmediate(player);
            PlayerRiggingNetworking.syncAppearanceToTracking(player);
        }
        ModLog.debug(ModLog.Event.RIGGING_TRANSFORM, "player", player.getUUID(), "action", "exit", "reason", reason);
        return true;
    }

    // 仅清除同时满足 HARMFUL 且可被牛奶净化的效果，保留正面、三种 NEUTRAL 兆头及本模组专用效果。
    public static int cleanseMilkCurableHarmfulEffects(ServerPlayer player) {
        int removed = 0;
        for (MobEffectInstance instance : List.copyOf(player.getActiveEffects())) {
            if (instance.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
                    && instance.getCures().contains(EffectCures.MILK)) {
                if (player.removeEffect(instance.getEffect())) {
                    removed++;
                }
            }
        }
        return removed;
    }

    // 战斗态补油易燃判定：射控开启或最近 10s（200t）内有实际扣血受击时视为战斗态。
    public static boolean isInCombatForRefuel(PlayerRiggingData data, long now) {
        if (data == null) return false;
        if (data.fireControlActive()) return true;
        long hurtTick = data.lastCombatHurtTick();
        return hurtTick > 0L && now >= hurtTick && (now - hurtTick) < EquipmentSurvivalMath.COMBAT_HURT_WINDOW_TICKS;
    }

    // 变身态手动补油易燃统一入口：仅在战斗态（开射控或最近 10s 受过伤）施加 15s 易燃，基地脱战补油不挂易燃。
    public static boolean applyFlammableIfInCombat(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return false;
        long now = PlayerRiggingRules.overworldGameTime(player);
        if (!isInCombatForRefuel(data, now)) return false;
        applyFlammable(player);
        return true;
    }

    // 变身态手动成功灌油后施加易燃减益：仅刷新持续时长至 max(existing, 300)，不叠倍率。
    public static void applyFlammable(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive()) return;
        MobEffectInstance existing = player.getEffect(ModMobEffects.FLAMMABLE);
        int baseDefault = com.lex0v0.piranport.content.campaign.SeaEnvironmentModifier.adjustFlammableDuration(
                player.level(), FlammableMobEffect.DEFAULT_DURATION_TICKS);
        int duration = existing != null
                ? Math.max(existing.getDuration(), baseDefault)
                : baseDefault;
        player.addEffect(new MobEffectInstance(ModMobEffects.FLAMMABLE, duration, 0, false, true, true));
    }

    // 核心完整性巡检：兜底外部修改 Attachment、清空核心、换船或数据包删舰定义，返回已解析的 ShipDefinition 消除调用方二次查询。
    public static boolean verifyCoreIntegrity(ServerPlayer player) {
        if (!PlayerRiggingRules.hasData(player)) return true;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return true;
        return verifyAndResolveActiveShip(player, data) != null;
    }

    private static @org.jetbrains.annotations.Nullable com.lex0v0.piranport.domain.ship.ShipDefinition verifyAndResolveActiveShip(
            ServerPlayer player, PlayerRiggingData data) {
        var defOpt = data.hasCore()
                ? RiggingCoreRules.definition(data.internalCore())
                : java.util.Optional.<com.lex0v0.piranport.domain.ship.ShipDefinition>empty();
        if (defOpt.isEmpty()) {
            exitTransformed(player, ExitReason.CORE_INVALIDATED);
            return null;
        }
        var ship = defOpt.get();
        ResourceLocation currentShip = ship.id();
        ResourceLocation expectedShip = data.activeCoreShipId();
        if (expectedShip != null && !Objects.equals(expectedShip, currentShip)) {
            exitTransformed(player, ExitReason.CORE_INVALIDATED);
            return null;
        }
        if (expectedShip == null) {
            data.setActiveCoreShipId(currentShip);
        }
        return ship;
    }

    // 服务端每 tick 运行循环：核心兜底 → 预热到期刷新 → 档位判定 → 三档余数耗油 → 20 tick 飞机批补油 → 血量快照。
    public static void serverTickPlayer(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return;

        if (player.isSpectator()) {
            exitTransformed(player, ExitReason.SPECTATOR);
            return;
        }
        var ship = verifyAndResolveActiveShip(player, data);
        if (ship == null) return;

        long now = PlayerRiggingRules.overworldGameTime(player);

        // 对比当前生效属性、韧性与超重档位（含不沉传奇轻度超重豁免），避免菜单提前读取摘要吞掉预热到期或损坏更新信号。
        RiggingStatsSnapshot snapshot = data.effectiveSnapshot(now);
        var effectiveStats = snapshot.effectiveStats();
        var overweight = CoreTacticRuntime.effectiveOverweight(player, snapshot.fitReport().overweightLevel());
        if (!Objects.equals(effectiveStats, data.appliedAttributeStats())
                || Double.compare(snapshot.armorToughnessBonus(), data.appliedToughnessBonus()) != 0
                || overweight != data.appliedOverweightLevel()) {
            PlayerRiggingRules.policy().syncTransientAttributes(player, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
        }

        // 计算三档航行状态（水面浮航 + 陆地旱地行舟 + 潜艇水下六向潜航统一接入耗油、动力耐久与熟练度里程）。
        double dispSqr = data.recordHorizontalDisplacementSqr(player.getX(), player.getZ());
        int subMask = data.submarineInputMask() & 0xFF;
        boolean subWantDive = (subMask & ShipSurfaceNavigation.SUB_INPUT_DIVE) != 0;
        boolean subSubmerged = ShipSurfaceNavigation.isSubmarineSubmergedNavigable(player, ship.type(), subWantDive);
        boolean navigable = ShipSurfaceNavigation.isSurfaceNavigable(player, ship.type(), subWantDive, data.fireControlActive());
        boolean airborneGrace = false;
        if (subSubmerged || player.onGround() || player.isSpectator() || player.isPassenger()
                || player.getAbilities().flying || player.isFallFlying() || player.isEyeInFluid(FluidTags.WATER)) {
            data.setSurfaceAirborneGraceTicks(0);
        } else if (navigable) {
            data.setSurfaceAirborneGraceTicks(player.isInWater() ? ShipSurfaceNavigation.SURFACE_AIRBORNE_GRACE_TICKS : 0);
        } else if (data.surfaceAirborneGraceTicks() > 0) {
            data.setSurfaceAirborneGraceTicks(data.surfaceAirborneGraceTicks() - 1);
            airborneGrace = true;
        }
        double stepBonus = ShipSurfaceNavigation.resolveSurfaceStepHeightBonus(player, navigable, subSubmerged, airborneGrace);
        PlayerRiggingRules.updateSurfaceStepHeight(player, stepBonus);
        CruiseGear nextGear;
        if (subSubmerged) {
            int maxDive = PlayerRiggingSurvivalController.maxSubmarineDiveTicks(player);
            int diveRem = data.resolvedDiveTicksRemaining(maxDive);
            nextGear = ShipSurfaceNavigation.determineSubmarineGear(player, subMask, diveRem, dispSqr);
        } else if (!navigable && !airborneGrace) {
            data.setSurfaceSprinting(false);
            nextGear = CruiseGear.IDLE;
        } else {
            nextGear = ShipSurfaceNavigation.determineNavigableServerGear(player, dispSqr, data.surfaceSprinting());
        }
        boolean gearChanged = data.cruiseGear() != nextGear;
        if (gearChanged) {
            data.setCruiseGear(nextGear);
        }

        // 先进型动力系统位移损耗（巡航/冲刺 1:2 距离倍率）与 0.3.8 有效航行熟练度/研修推进（每 200 格，原地零推进）。
        PlayerRiggingSurvivalController.tickPropulsionWear(player, data, nextGear, dispSqr, now);
        boolean sailedProg = CoreTacticRuntime.tickSailingProgression(player, data, nextGear, dispSqr, navigable || subSubmerged);

        // 非创造模式按分数余数累加扣油（含超重倍率 + 工程局/熟练度/轻装上阵脱战巡航总地板 0.60×）；陆地脱战静止（含旱地行舟驻停）待机耗油为 0。
        boolean drainedFuel = false;
        if (!player.isCreative()) {
            boolean landIdleZeroDrain = !player.isInWater() && !subSubmerged && !airborneGrace
                    && nextGear == CruiseGear.IDLE
                    && !data.fireControlActive()
                    && !data.hasAnyActiveSortie()
                    && !data.lockState().hasLock();
            double engFuelMult = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier
                    .bonusesFor(player, ship.size()).fuelMultiplier();
            int prof = RiggingCoreRules.getProficiency(data.internalCore());
            boolean lightCruise = CoreTacticRuntime.isLightEquipmentOutOfCombatCruise(player, data, nextGear, now);
            double lightFuelMult = lightCruise
                    ? Math.clamp(CoreTacticRuntime.tacticEffect(
                            com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT,
                            "cruise_fuel_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT_OUT_OF_COMBAT_FUEL_MULT), 0.5, 1.2)
                    : 1.0;
            double buffFuelMult = 1.0;
            if (player.hasEffect(ModMobEffects.FLAGSHIP_BLESSING)) {
                buffFuelMult *= com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect.FUEL_MULTIPLIER;
            }
            var econEffect = player.getEffect(ModMobEffects.RATION_ECONOMY);
            if (econEffect != null) {
                buffFuelMult *= com.lex0v0.piranport.content.effect.NavalRationMobEffect.economyFuelMultiplier(econEffect.getAmplifier());
            }
            double combinedFuelMult = Math.max(com.lex0v0.piranport.domain.rigging.CoreTacticMath.FUEL_FLOOR_MULTIPLIER,
                    engFuelMult * com.lex0v0.piranport.domain.rigging.CoreTacticMath.proficiencyFuelMultiplier(prof)
                            * lightFuelMult * snapshot.fuelConsumptionMultiplier() * buffFuelMult);
            int ratePerSecond = landIdleZeroDrain ? 0
                    : (int) Math.round(nextGear.fuelPerSecond(ship.size()) * overweight.fuelMultiplier() * combinedFuelMult);
            int acc = data.fuelSubRemainder() + ratePerSecond;
            int toDrain = acc / 20;
            data.setFuelSubRemainder(acc % 20);
            if (toDrain > 0) {
                int actual = PlayerRiggingRules.drainFuelInternal(player, toDrain);
                drainedFuel = actual > 0;
            }
            int remaining = RiggingCoreRules.fuel(data.internalCore()).getFluid().getAmount();
            if (remaining <= 0) {
                exitTransformed(player, ExitReason.OUT_OF_FUEL);
                return;
            }
        }

        // 每 20 tick 批处理为武器栏中已就绪舰载机自动补油。
        int counter = data.aircraftRefuelTickCounter() + 1;
        boolean refueledAircraft = false;
        if (counter >= AIRCRAFT_REFUEL_INTERVAL_TICKS) {
            data.setAircraftRefuelTickCounter(0);
            refueledAircraft = PlayerRiggingRules.refuelAircraftBatch(player, ship, now) > 0;
        } else {
            data.setAircraftRefuelTickCounter(counter);
        }

        if (gearChanged || drainedFuel || refueledAircraft || sailedProg) {
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            if (gearChanged || sailedProg) {
                PlayerRiggingNetworking.syncSelfImmediate(player);
                if (gearChanged) {
                    PlayerRiggingNetworking.syncAppearanceToTracking(player);
                }
            } else if (refueledAircraft) {
                PlayerRiggingNetworking.syncSelfThrottled(player);
            } else {
                PlayerRiggingNetworking.syncFuelHeartbeatThrottled(player);
            }
        }
        PlayerRiggingAircraftController.serverTickPlayerAircraft(player, data, now);
        PlayerRiggingCombatController.serverTickCombat(player, data, ship, now);
    }

    // 为处于变身态的舰娘补充独立潜航值（单位 tick，封顶当前配置上限），返回实际补充量。
    public static int restoreDiveTicks(ServerPlayer player, int deltaTicks) {
        if (deltaTicks <= 0 || !PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) {
            return 0;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) {
            return 0;
        }
        int maxTicks = PlayerRiggingSurvivalController.maxSubmarineDiveTicks(player);
        int before = data.resolvedDiveTicksRemaining(maxTicks);
        int after = Math.min(maxTicks, before + deltaTicks);
        int added = Math.max(0, after - before);
        if (added > 0) {
            data.setDiveTicksRemaining(after);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            PlayerRiggingNetworking.syncSelfImmediate(player);
        }
        return added;
    }

    // 切换游戏模式处理：切旁观立即退变身；跨创造边界时按起飞支付规则结清在空架次；创造空油变身态切回生存/冒险立即强退。
    public static void onGameModeChanged(ServerPlayer player, GameType newMode) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed()) return;
        if (newMode == GameType.SPECTATOR) {
            exitTransformed(player, ExitReason.SPECTATOR);
            return;
        }
        boolean wasCreative = player.isCreative();
        boolean nextCreative = newMode == GameType.CREATIVE;
        if (wasCreative != nextCreative && data.hasAnyActiveSortie()) {
            PlayerRiggingAircraftController.settleAllSortiesOnBoundary(player, "game_mode_changed");
        }
        if (!nextCreative) {
            int fuel = data.hasCore() ? RiggingCoreRules.fuel(data.internalCore()).getFluid().getAmount() : 0;
            if (fuel <= 0) {
                exitTransformed(player, ExitReason.CREATIVE_NO_FUEL_EXIT);
            }
        }
    }
}
