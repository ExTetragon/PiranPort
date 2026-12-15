package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModMobEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

// 装备生存闭环服务端总控：负责抗冲击减伤与 AP 穿透联动、快修双轨、损管免死与抢修带及被动设备损耗。
public final class PlayerRiggingSurvivalController {
    private static final int MAIN_INVENTORY_SIZE = 36;

    private PlayerRiggingSurvivalController() {}

    // 护甲前结算：先判损管 10 tick 短保护，再应用三防损管爆炸减伤（全天候），最后算附加装甲与抗沉隔舱抗冲击层（同步吃 AP armorIgnore）。
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return;
        DamageSource source = event.getSource();
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean hasData = PlayerRiggingRules.hasData(player);
        PlayerRiggingData data = hasData ? player.getData(ModAttachments.PLAYER_RIGGING) : null;

        if (data != null
                && (data.damageControlShieldEndTick() > now || data.lethalGuardShieldEndTick() > now)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            return;
        }

        // 三防损管爆炸伤害减免（-5/-10/-15%）：常态与变身全天候生效，严禁改写易燃效果。
        if (source.is(DamageTypeTags.IS_EXPLOSION) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            double expDelta = EngineeringAttributeApplier.bonusesFor(player, null).effectValue("explosion_damage");
            if (expDelta < -1.0E-6) {
                float curAmt = event.getAmount();
                if (Float.isFinite(curAmt) && curAmt > 0.0F) {
                    event.setAmount(Math.max(0.0F, (float) (curAmt * (1.0 + expDelta))));
                }
            }
        }

        if (data == null || !data.transformed() || !data.hasCore()) return;
        if (source.is(DamageTypeTags.BYPASSES_ARMOR) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float incoming = event.getAmount();
        if (!Float.isFinite(incoming) || incoming <= 0.0F) return;

        // 0.3.8 突击阵型：仅冲刺态期间承伤 -25%（站桩与巡航零收益，支持数据包覆写）。
        if (CoreTacticRuntime.isAssaultFormationActive(player, data)) {
            float sprintMult = (float) Math.clamp(CoreTacticRuntime.tacticEffect(
                    com.lex0v0.piranport.domain.rigging.CoreTacticMath.ASSAULT_FORMATION,
                    "sprint_damage_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.ASSAULT_FORMATION_DAMAGE_MULT), 0.1, 1.5);
            incoming *= sprintMult;
            event.setAmount(incoming);
        }

        RiggingStatsSnapshot snapshot = data.effectiveSnapshot(now);
        double armorPoints = snapshot.navalArmorPoints();
        var rationDc = player.getEffect(com.lex0v0.piranport.registry.ModMobEffects.RATION_DAMAGE_CONTROL);
        if (rationDc != null) {
            armorPoints += com.lex0v0.piranport.content.effect.NavalRationMobEffect
                    .damageControlArmorBonus(rationDc.getAmplifier());
        }
        ShipSize activeSize = RiggingCoreRules.definition(data.internalCore()).map(ShipDefinition::size).orElse(null);
        double antiShockBonus = EngineeringAttributeApplier.bonusesFor(player, activeSize)
                .effectValue("anti_shock");
        boolean unsinkable = CoreTacticRuntime.isUnsinkableActiveServer(player, data);
        double antiShockCap = unsinkable
                ? Math.clamp(CoreTacticRuntime.tacticEffect(
                        com.lex0v0.piranport.domain.rigging.CoreTacticMath.UNSINKABLE_LEGEND,
                        "anti_shock_cap", com.lex0v0.piranport.domain.rigging.CoreTacticMath.UNSINKABLE_ANTI_SHOCK_CAP), 0.50, 0.90)
                : com.lex0v0.piranport.domain.rigging.CoreTacticMath.DEFAULT_ANTI_SHOCK_CAP;
        if (armorPoints > 0.0 || antiShockBonus > 1.0E-6) {
            float armorIgnore = NavalCombatDamage.activeArmorIgnore(player, source);
            float reduced = EngineeringTechMath.applyNavalMitigationWithAntiShock(
                    incoming, armorPoints, armorIgnore, antiShockBonus, antiShockCap);
            event.setAmount(reduced);
        }
    }

    // 0.5.2-D：高血线（>= 70% MaxHP）一次性防一击瞬杀保底，先于自动损管（LivingDeathEvent）触发，钳制至保留 15% 残血 + 10t 短保护窗。
    public static boolean onLivingDamagePre(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return false;
        if (player.isCreative() || player.isSpectator() || !PlayerRiggingRules.hasData(player)) return false;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return false;

        var res = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.evaluateHighHpLethalProtection(
                player.getHealth(), player.getMaxHealth(), event.getNewDamage(), true, false);
        if (!res.triggered()) return false;

        long now = PlayerRiggingRules.overworldGameTime(player);
        event.setNewDamage(res.clampedDamage());
        data.setLethalGuardShieldEndTick(now + com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.LETHAL_GUARD_SHIELD_TICKS);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                com.lex0v0.piranport.registry.ModSounds.DAMAGE_CONTROL_TRIGGER.get(), SoundSource.PLAYERS, 0.85F, 1.15F);
        if (player.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(), 14, 0.4, 0.5, 0.4, 0.16);
            sl.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.35, 0.45, 0.35, 0.04);
        }
        player.displayClientMessage(Component.translatable("message.piranport.survival.lethal_guard_triggered"), true);
        ModLog.debug(ModLog.Event.RIGGING_SURVIVAL, "player", player.getUUID(),
                "action", "high_hp_lethal_guard", "survivingHp", res.survivingHealth());
        return true;
    }

    // 受伤落地后：仅在实际扣血 > 0 时记录战斗受击刻、打断变身整备恢复并结算附加装甲损耗（盾牌全挡/吸收全吃零损耗）。
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return;
        if (!PlayerRiggingRules.hasData(player)) return;
        if (event.getNewDamage() <= 0.0F) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = PlayerRiggingRules.overworldGameTime(player);
        data.setLastCombatHurtTick(now);
        if (data.isTransformRegenActive()) {
            data.clearTransformRegen();
        }

        if (data.transformed() && data.hasCore() && !player.isCreative()
                && !event.getSource().is(DamageTypeTags.BYPASSES_ARMOR)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && event.getOriginalDamage() >= EquipmentSurvivalMath.NAVAL_MITIGATION_MIN_DAMAGE) {
            wearOperationalEquipmentCategory(player, data, EquipmentCategory.ARMOR, 1, now);
        }
        // 0.3.8 大角度规避：受非友方真实敌方伤害触发 3s 爆发移速 + 清/免进水 + 下次快修多回 30% 缺失生命（15s 内置冷却）。
        var attacker = event.getSource().getEntity();
        if (attacker != null && attacker != player && CoreTacticRuntime.isRealCombatTarget(attacker)
                && com.lex0v0.piranport.content.entity.combat.NavalFactionPolicy.dispositionOf(attacker, player)
                        != com.lex0v0.piranport.domain.npc.FactionDisposition.FRIENDLY) {
            CoreTacticRuntime.tryTriggerHighAngleEvasion(player, data, now, true);
        }
    }

    // 致死拦截（HIGHEST 优先级，天然晚于原版手持图腾）：排除虚空与 /kill，严格遵循双开关连锁与 60s 冷却。
    public static boolean onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return false;
        if (player.isCreative() || player.isSpectator()) return false;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;

        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean hasData = PlayerRiggingRules.hasData(player);
        PlayerRiggingData existing = hasData ? player.getData(ModAttachments.PLAYER_RIGGING) : null;
        if (existing != null && existing.damageControlCooldownEndTick() > now) return false;

        boolean transformed = existing != null && existing.transformed() && existing.hasCore();
        String sourceKind;
        if (transformed) {
            sourceKind = consumeConsumable(player, existing, ModItems.DAMAGE_CONTROL.get(),
                    true, Config.ALLOW_DAMAGE_CONTROL_FROM_PLAYER_INVENTORY.get());
        } else {
            // 非变身态必须两开关同时开启，且仅消耗玩家原版背包（禁止消耗核心设备栏与舰船仓库）。
            if (!Config.ALLOW_DAMAGE_CONTROL_WHEN_UNTRANSFORMED.get()
                    || !Config.ALLOW_DAMAGE_CONTROL_FROM_PLAYER_INVENTORY.get()) {
                return false;
            }
            sourceKind = consumeFromPlayerInventory(player, ModItems.DAMAGE_CONTROL.get()) ? "inventory" : null;
        }
        if (sourceKind == null) return false;

        event.setCanceled(true);
        NavalCombatDamage.markDamageControlTriggered(player, event.getSource());
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        float maxHp = Math.max(1.0F, player.getMaxHealth());
        float instantHp = Math.max(1.0F, maxHp * EquipmentSurvivalMath.DAMAGE_CONTROL_INSTANT_RATIO);
        player.setHealth(Math.min(maxHp, instantHp));
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20.0F);
        player.clearFire();
        player.removeEffect(ModMobEffects.FLOODING);
        data.setFloodingAppliedTick(0L);
        RiggingTransformRules.cleanseMilkCurableHarmfulEffects(player);
        player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,
                EquipmentSurvivalMath.DAMAGE_CONTROL_FIRE_RESIST_TICKS, 0, false, true, true));

        float regenBudget = maxHp * EquipmentSurvivalMath.DAMAGE_CONTROL_REGEN_RATIO;
        int pulses = Math.max(1, EquipmentSurvivalMath.DAMAGE_CONTROL_REGEN_DURATION_TICKS
                / EquipmentSurvivalMath.DAMAGE_CONTROL_REGEN_INTERVAL_TICKS);
        data.startDamageControlRegen(regenBudget, regenBudget / pulses, pulses);
        player.addEffect(new MobEffectInstance(ModMobEffects.DAMAGE_CONTROL_REGEN,
                EquipmentSurvivalMath.DAMAGE_CONTROL_REGEN_DURATION_TICKS, 0, false, true, true));

        data.setDamageControlShieldEndTick(now + EquipmentSurvivalMath.DAMAGE_CONTROL_SHIELD_TICKS);
        data.setDamageControlCooldownEndTick(now + EquipmentSurvivalMath.DAMAGE_CONTROL_COOLDOWN_TICKS);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                com.lex0v0.piranport.registry.ModSounds.DAMAGE_CONTROL_TRIGGER.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                    player.getX(), player.getY() + 1.0, player.getZ(), 24, 0.45, 0.65, 0.45, 0.12);
        }
        player.displayClientMessage(Component.translatable("message.piranport.survival.damage_control_triggered"), true);
        ModLog.debug(ModLog.Event.RIGGING_SURVIVAL, "player", player.getUUID(),
                "action", "damage_control", "source", sourceKind, "transformed", transformed);
        return true;
    }

    // 手动使用快修：仅在开启配置、非射控态、缺血或正在着火且不在 2s 共享冷却时瞬时生效。
    public static boolean tryManualQuickRepair(ServerPlayer player, InteractionHand hand) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (!Config.ALLOW_MANUAL_QUICK_REPAIR.get()) return false;
        if (PlayerRiggingRules.isFireControlActive(player)) return false;
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(ModItems.QUICK_REPAIR.get())) return false;
        if (player.getHealth() >= player.getMaxHealth() && !player.isOnFire()) return false;

        long now = PlayerRiggingRules.overworldGameTime(player);
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (data.quickRepairCooldownEndTick() > now) return false;

        applyQuickRepairEffect(player, data, now);
        if (!player.isCreative()) {
            held.shrink(1);
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        ModLog.debug(ModLog.Event.RIGGING_SURVIVAL, "player", player.getUUID(), "action", "quick_repair_manual");
        return true;
    }

    // 变身态自动快修（纯血量阈值轮询，不绑定受击事件）：只要当前血量未达使用阈值上限且不在损管保护/抢修带/冷却期内即自动使用。
    public static boolean tryAutoQuickRepair(ServerPlayer player, PlayerRiggingData data, long now) {
        if (!data.transformed() || !data.hasCore() || !player.isAlive() || player.isDeadOrDying() || player.isSpectator()) {
            return false;
        }
        if (data.damageControlShieldEndTick() > now || data.quickRepairCooldownEndTick() > now) return false;
        // 损管抢修带（10s 免费回血）或变身整备恢复（10s 截断血量存返）生效期间静默跳过自动快修，避免白耗快修。
        if (player.hasEffect(ModMobEffects.DAMAGE_CONTROL_REGEN)
                || data.damageControlRegenPulsesRemaining() > 0
                || data.isTransformRegenActive()) {
            return false;
        }
        boolean unsinkableEquipped = RiggingCoreRules.hasActiveTactic(
                data.internalCore(), com.lex0v0.piranport.domain.rigging.CoreTacticMath.UNSINKABLE_LEGEND);
        if (!EquipmentSurvivalMath.shouldAutoQuickRepair(
                player.getHealth(), player.getMaxHealth(), data.autoQuickRepairMode(), unsinkableEquipped)) {
            return false;
        }

        String sourceKind = consumeConsumable(player, data, ModItems.QUICK_REPAIR.get(),
                true, Config.ALLOW_AUTO_QUICK_REPAIR_FROM_INVENTORY_AND_CARGO.get());
        if (sourceKind == null) return false;

        applyQuickRepairEffect(player, data, now);
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        ModLog.debug(ModLog.Event.RIGGING_SURVIVAL, "player", player.getUUID(),
                "action", "quick_repair_auto", "source", sourceKind);
        return true;
    }

    public static int effectiveQuickRepairCooldownTicks(@Nullable ServerPlayer player) {
        int base = Math.max(10, Config.QUICK_REPAIR_COOLDOWN_TICKS.get());
        if (player == null) return base;
        double delta = EngineeringAttributeApplier.bonusesFor(player).effectValue("quick_repair_cooldown");
        return Math.max(10, (int) Math.round(base * (1.0 + delta)));
    }

    public static int maxSubmarineDiveTicks(@Nullable ServerPlayer player) {
        int baseSec = Config.SUBMARINE_MAX_DIVE_SECONDS.get();
        int bonusSec = 0;
        if (player != null && PlayerRiggingRules.hasData(player)) {
            PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
            boolean hasSmallSubCore = data.hasCore() && RiggingCoreRules.definition(data.internalCore())
                    .map(def -> def.size() == ShipSize.SMALL && def.type() == ShipType.SUBMARINE).orElse(false);
            if (hasSmallSubCore) {
                bonusSec = (int) Math.round(EngineeringAttributeApplier.bonusesFor(player, ShipSize.SMALL)
                        .effectValue("submerged_seconds"));
            }
        }
        return Math.max(20, (baseSec + Math.max(0, bonusSec)) * 20);
    }

    private static void applyQuickRepairEffect(ServerPlayer player, PlayerRiggingData data, long now) {
        player.heal(EquipmentSurvivalMath.quickRepairHeal(player.getMaxHealth()));
        CoreTacticRuntime.consumeHighAngleQuickRepairBonus(player, data);
        player.getFoodData().eat(EquipmentSurvivalMath.QUICK_REPAIR_FOOD,
                EquipmentSurvivalMath.QUICK_REPAIR_SATURATION / (2.0F * EquipmentSurvivalMath.QUICK_REPAIR_FOOD));
        if (player.isOnFire()) {
            player.clearFire();
        }
        if (player.hasEffect(ModMobEffects.FLOODING)) {
            int cfgDurationTicks = Math.max(40, Config.FLOODING_DURATION_SECONDS.get() * 20);
            boolean allowImmediate = Config.ALLOW_QUICK_REPAIR_IMMEDIATE_FLOODING_CLEAR.get();
            if (UnderwaterStealthPolicy.canQuickRepairClearFlooding(now, data.floodingAppliedTick(),
                    cfgDurationTicks, allowImmediate)) {
                player.removeEffect(ModMobEffects.FLOODING);
                data.setFloodingAppliedTick(0L);
            }
        }
        int cdTicks = effectiveQuickRepairCooldownTicks(player);
        data.setQuickRepairCooldownEndTick(now + cdTicks);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                com.lex0v0.piranport.registry.ModSounds.REPAIR_COMPLETE.get(), SoundSource.PLAYERS, 0.65F, 1.15F);
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.35, 0.4, 0.35, 0.02);
        }
    }

    // 与 MobEffectInstance 自身时钟同步推进抢修带：无论死于玩家 tick 内（火/溺水）或 tick 外，均精确触发 40 跳（duration 196..1），满血或末跳返回 false 即刻移除效果。
    public static boolean tickDamageControlRegenFromEffect(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        MobEffectInstance inst = player.getEffect(ModMobEffects.DAMAGE_CONTROL_REGEN);
        float budget = data.damageControlRegenBudget();
        int pulsesLeft = data.damageControlRegenPulsesRemaining();
        if (inst == null || budget <= 1.0E-4F || pulsesLeft <= 0 || player.getHealth() >= player.getMaxHealth()) {
            data.clearDamageControlRegen();
            return false;
        }
        int duration = inst.getDuration();
        if (duration <= 0) {
            data.clearDamageControlRegen();
            return false;
        }
        // duration 从 200 递减至 1：在 (duration - 1) % 5 == 0（即 196, 191, ..., 6, 1）精准触发第 1..40 跳。
        if ((duration - 1) % EquipmentSurvivalMath.DAMAGE_CONTROL_REGEN_INTERVAL_TICKS == 0) {
            int nextPulses = pulsesLeft - 1;
            data.setDamageControlRegenPulsesRemaining(nextPulses);
            float missing = player.getMaxHealth() - player.getHealth();
            float wanted = (duration <= 1 || nextPulses <= 0) ? budget : Math.min(data.damageControlRegenPerPulse(), budget);
            float step = Math.min(wanted, missing);
            if (step > 0.0F) {
                player.heal(step);
                budget -= step;
                data.setDamageControlRegenBudget(budget);
            }
            if (duration <= 1 || nextPulses <= 0 || budget <= 1.0E-4F || player.getHealth() >= player.getMaxHealth()) {
                data.clearDamageControlRegen();
                return false;
            }
        }
        return true;
    }

    // 登记玩家本轮进水首次生效时刻（刷新时长时不覆盖，用于快修 6s 清除门槛校验）。
    public static void recordFloodingApplied(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player)) return;
        long now = PlayerRiggingRules.overworldGameTime(player);
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (data.floodingAppliedTick() <= 0L) {
            data.setFloodingAppliedTick(now);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
        }
        if (CoreTacticRuntime.isHighAngleEvasionActive(player)) {
            player.removeEffect(ModMobEffects.FLOODING);
            data.setFloodingAppliedTick(0L);
        } else {
            CoreTacticRuntime.tryTriggerHighAngleEvasion(player, data, now, true);
        }
    }

    // 每刻生存巡检：清理残留抢修预算、推进进水加速消退（退变身 2x / 上岸 3x）、推进潜艇独立潜航值与低血自动快修。
    public static void serverTickSurvival(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive()) return;
        long now = PlayerRiggingRules.overworldGameTime(player);
        boolean hasData = PlayerRiggingRules.hasData(player);
        PlayerRiggingData data = hasData ? player.getData(ModAttachments.PLAYER_RIGGING) : null;

        // 进水加速消退（无论是否拥有核心数据均生效）：正常水中 1x、退变身 2x、上岸 3x（同时取 3x）。
        MobEffectInstance flooding = player.getEffect(ModMobEffects.FLOODING);
        if (flooding != null) {
            if (data != null && data.floodingAppliedTick() <= 0L) {
                data.setFloodingAppliedTick(now);
            }
            boolean transformed = data != null && data.transformed();
            int extraDecay = UnderwaterStealthPolicy.extraFloodingDecayPerTick(transformed, player.isInWater());
            if (transformed) {
                double floodBonus = EngineeringAttributeApplier.bonusesFor(player).effectValue("flooding_decay");
                if (floodBonus > 1.0E-6) {
                    extraDecay += (int) (Math.floor((now + 1L) * floodBonus) - Math.floor(now * floodBonus));
                }
            }
            if (extraDecay > 0) {
                int remaining = flooding.getDuration() - extraDecay;
                if (remaining <= 1) {
                    player.removeEffect(ModMobEffects.FLOODING);
                    if (data != null) data.setFloodingAppliedTick(0L);
                } else {
                    player.forceAddEffect(new MobEffectInstance(
                            ModMobEffects.FLOODING, remaining, flooding.getAmplifier(),
                            flooding.isAmbient(), flooding.isVisible(), flooding.showIcon()), null);
                }
            }
        } else if (data != null && data.floodingAppliedTick() > 0L) {
            data.setFloodingAppliedTick(0L);
        }

        if (data == null) return;

        // 0.3.8 维护大角度规避瞬态爆发移速修饰符与 3s 进水免疫。
        CoreTacticRuntime.tickHighAngleEvasion(player, data, now);

        // 潜艇独立潜航值持久化推进（防切态/重登白嫖回满）：眼部没水 -1/t（潜艇变身态），眼部露水 +4/t 四倍回充。
        tickSubmarineDiveBudget(player, data, now);

        boolean hasRegenBand = player.hasEffect(ModMobEffects.DAMAGE_CONTROL_REGEN);
        if (!hasRegenBand
                && (data.damageControlRegenBudget() > 0.0F || data.damageControlRegenPulsesRemaining() > 0)) {
            data.clearDamageControlRegen();
        }
        tickTransformRegen(player, data);
        if (!hasRegenBand && data.transformed() && data.hasCore()) {
            tryAutoQuickRepair(player, data, now);
        }
    }

    // 变身 10s 整备恢复脉冲推进：每 5 tick 回复一跳，满血或预算/跳数耗尽自动结束（受击打断由 onLivingDamagePost 触发）。
    private static void tickTransformRegen(ServerPlayer player, PlayerRiggingData data) {
        if (!data.isTransformRegenActive()) {
            if (data.transformRegenBudget() > 0.0F || data.transformRegenPulsesRemaining() > 0) {
                data.clearTransformRegen();
            }
            return;
        }
        if (player.getHealth() >= player.getMaxHealth()) {
            data.clearTransformRegen();
            return;
        }
        int counter = data.transformRegenTickCounter() + 1;
        if (counter < EquipmentSurvivalMath.TRANSFORM_REGEN_INTERVAL_TICKS) {
            data.setTransformRegenTickCounter(counter);
            return;
        }
        data.setTransformRegenTickCounter(0);
        int nextPulses = data.transformRegenPulsesRemaining() - 1;
        data.setTransformRegenPulsesRemaining(nextPulses);
        float budget = data.transformRegenBudget();
        float missing = player.getMaxHealth() - player.getHealth();
        float wanted = nextPulses <= 0 ? budget : Math.min(data.transformRegenPerPulse(), budget);
        float step = Math.min(wanted, missing);
        if (step > 0.0F) {
            player.heal(step);
            budget -= step;
            data.setTransformRegenBudget(budget);
        }
        if (nextPulses <= 0 || budget <= 1.0E-4F || player.getHealth() >= player.getMaxHealth()) {
            data.clearTransformRegen();
        }
    }

    private static void tickSubmarineDiveBudget(ServerPlayer player, PlayerRiggingData data, long now) {
        if (!data.hasCore()) return;
        int maxDiveTicks = maxSubmarineDiveTicks(player);
        boolean isSubTransformed = data.transformed() && data.hasCore()
                && RiggingCoreRules.definition(data.internalCore())
                .map(def -> def.type() == ShipType.SUBMARINE).orElse(false);
        int raw = data.diveTicksRemainingRaw();
        if (raw == PlayerRiggingData.UNINITIALIZED_DIVE_TICKS && !isSubTransformed) {
            return;
        }
        int current = data.resolvedDiveTicksRemaining(maxDiveTicks);
        boolean eyeInWater = player.isEyeInFluid(FluidTags.WATER);
        int next;
        double rechargeBonus = isSubTransformed
                ? EngineeringAttributeApplier.bonusesFor(player, ShipSize.SMALL).effectValue("submerged_recharge")
                : 0.0;
        double rechargeRate = UnderwaterStealthPolicy.SURFACE_RECHARGE_PER_TICK * (1.0 + Math.max(0.0, rechargeBonus));
        int surfaceRechargeThisTick = Math.max(UnderwaterStealthPolicy.SURFACE_RECHARGE_PER_TICK,
                (int) (Math.floor((now + 1L) * rechargeRate) - Math.floor(now * rechargeRate)));
        if (isSubTransformed) {
            if (player.isCreative()) {
                next = maxDiveTicks;
            } else if (eyeInWater) {
                next = Math.max(0, current - 1);
            } else {
                next = Math.min(maxDiveTicks, current + surfaceRechargeThisTick);
            }
            if (next > 0) {
                // 潜航预算内不额外消耗原版氧气（配合 LivingBreatheEvent 阻止本 tick 原版扣氧）。
                player.setAirSupply(player.getMaxAirSupply());
            } else if (eyeInWater && !player.isCreative()) {
                // 潜航值归零兜底施加缓速正浮力上浮，同时保留水平侧移脱困。
                var vel = player.getDeltaMovement();
                player.setDeltaMovement(vel.x, Math.clamp(vel.y * 0.55 + 0.09, -0.04, 0.14), vel.z);
            }
        } else {
            // 非潜艇变身态：仅眼部露水时自然按 4x 回充（水中绝不白嫖刷满）。
            next = eyeInWater ? current : Math.min(maxDiveTicks, current + UnderwaterStealthPolicy.SURFACE_RECHARGE_PER_TICK);
        }

        boolean changed = next != raw || (next < maxDiveTicks && data.diveLastUpdateTick() != now);
        if (changed) {
            int prevSec = current / 20;
            int nextSec = next / 20;
            boolean exhaustedFlip = (current == 0) != (next == 0);
            data.setDiveState(next, now);
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            if (isSubTransformed && (exhaustedFlip || prevSec != nextSec || next == maxDiveTicks)) {
                PlayerRiggingNetworking.syncFuelHeartbeatThrottled(player);
            }
        }
    }

    // 判断玩家当前是否处于潜艇变身态且仍持有 >0 的独立潜航预算（供 LivingBreatheEvent 阻止原版扣氧）。
    public static boolean hasActiveSubmarineDiveBudget(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) {
            return false;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        if (!data.transformed() || !data.hasCore()) return false;
        boolean isSub = RiggingCoreRules.definition(data.internalCore())
                .map(d -> d.type() == ShipType.SUBMARINE).orElse(false);
        if (!isSub) return false;
        if (player.isCreative()) return true;
        int maxDive = maxSubmarineDiveTicks(player);
        return data.resolvedDiveTicksRemaining(maxDive) > 0;
    }

    // 服务端潜艇姿态锁同步：水下潜航时锁定站立姿态（防切 0.6 高游泳），退出时释放。
    public static void syncSubmarinePoseLock(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive()) return;
        if (!PlayerRiggingRules.hasData(player)) {
            releaseSubmarinePoseLock(player);
            return;
        }
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean isSub = data.transformed() && data.hasCore()
                && RiggingCoreRules.definition(data.internalCore()).map(d -> d.type() == ShipType.SUBMARINE).orElse(false);
        int diveRem = isSub ? data.resolvedDiveTicksRemaining(maxSubmarineDiveTicks(player)) : 0;
        syncSubmarinePoseLock(player, isSub ? ShipType.SUBMARINE : null, diveRem);
    }

    public static void releaseSubmarinePoseLock(ServerPlayer player) {
        if (player != null && player.getForcedPose() == Pose.STANDING) {
            player.setForcedPose(null);
        }
    }

    public static void syncSubmarinePoseLock(net.minecraft.world.entity.player.Player player,
                                             @Nullable ShipType shipType, int diveTicksRemaining) {
        if (ShipSurfaceNavigation.shouldLockSubmarinePose(player, shipType, diveTicksRemaining)) {
            player.setSwimming(false);
            if (player.getForcedPose() == null) {
                player.setForcedPose(Pose.STANDING);
            }
        } else if (player.getForcedPose() == Pose.STANDING) {
            player.setForcedPose(null);
        }
    }

    // 先进型动力系统水上位移损耗：巡航每 150 格扣 1、冲刺每 75 格扣 1，兼容未来旱地行舟钩子。
    public static void tickPropulsionWear(ServerPlayer player, PlayerRiggingData data, CruiseGear gear, double dispSqr, long now) {
        if (player.isCreative() || gear == CruiseGear.IDLE || dispSqr <= 1.0E-6) return;
        if (data.effectiveSnapshot(now).activePropulsionCount() <= 0) return;
        double dist = Math.sqrt(dispSqr);
        // 过滤瞬移或异常拉回单 tick 跳变。
        if (!Double.isFinite(dist) || dist <= 0.0 || dist > 4.0) return;
        double perWear = gear == CruiseGear.SPRINT
                ? EquipmentSurvivalMath.PROPULSION_SPRINT_BLOCKS_PER_WEAR
                : EquipmentSurvivalMath.PROPULSION_CRUISE_BLOCKS_PER_WEAR;
        double acc = data.propulsionWearAccumulator() + dist / perWear;
        int steps = (int) Math.floor(acc + 1.0E-9);
        data.setPropulsionWearAccumulator(Math.max(0.0, acc - steps));
        if (steps > 0) {
            wearOperationalEquipmentCategory(player, data, EquipmentCategory.PROPULSION_SYSTEM, steps, now);
        }
    }

    // 统一去重传感器耐久累进：雷达仅火控有效锁定时累进；声呐在有效水下被动接触或水下锁定时每 tick 至多 +1（空扫零耗）。
    public static void tickSensorWearDeduplicated(ServerPlayer player, PlayerRiggingData data,
                                                  boolean radarWorking, boolean sonarWorking, long now) {
        if (player.isCreative() || (!radarWorking && !sonarWorking)) return;
        RiggingStatsSnapshot snap = data.effectiveSnapshot(now);
        if (radarWorking && snap.activeRadarCount() > 0) {
            int count = data.radarTrackingWearCounter() + 1;
            if (count >= EquipmentSurvivalMath.SENSOR_TRACKING_TICKS_PER_WEAR) {
                data.setRadarTrackingWearCounter(0);
                wearOperationalEquipmentCategory(player, data, EquipmentCategory.RADAR, 1, now);
            } else {
                data.setRadarTrackingWearCounter(count);
            }
        }
        if (sonarWorking && snap.activeSonarCount() > 0) {
            int count = data.sonarTrackingWearCounter() + 1;
            if (count >= EquipmentSurvivalMath.SENSOR_TRACKING_TICKS_PER_WEAR) {
                data.setSonarTrackingWearCounter(0);
                wearOperationalEquipmentCategory(player, data, EquipmentCategory.SONAR, 1, now);
            } else {
                data.setSonarTrackingWearCounter(count);
            }
        }
    }

    // 火控锁定下触发一次主炮开火指令（整轮齐射计 1 次）：给所有有效雷达扣 1；水下目标同时给有效声呐扣 1。
    public static void onFcsLockedFire(ServerPlayer player, PlayerRiggingData data, boolean targetUnderwater, long now) {
        if (player.isCreative()) return;
        wearOperationalEquipmentCategory(player, data, EquipmentCategory.RADAR, 1, now);
        if (targetUnderwater) {
            wearOperationalEquipmentCategory(player, data, EquipmentCategory.SONAR, 1, now);
        }
    }

    public static int countAvailableConsumable(ItemStack core, Inventory inventory, Item item, boolean includeCargoAndInv) {
        return (int) (countAvailableConsumablesPacked(core, inventory, item, includeCargoAndInv, null, false) >>> 32);
    }

    // 单次遍历同时统计快修与损管可用数量（高 32 位为 itemA，低 32 位为 itemB，零堆分配）。
    public static long countAvailableConsumablesPacked(ItemStack core, @Nullable Inventory inventory,
                                                       Item itemA, boolean includeA,
                                                       @Nullable Item itemB, boolean includeB) {
        int countA = 0;
        int countB = 0;
        if (core != null && !core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID) {
            var eq = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
            int eqSlots = eq.getSlots();
            for (int i = 0; i < eqSlots; i++) {
                ItemStack s = eq.getStackInSlot(i);
                if (s.isEmpty()) continue;
                if (s.is(itemA)) countA += s.getCount();
                else if (itemB != null && s.is(itemB)) countB += s.getCount();
            }
            if (includeA || includeB) {
                var cargo = RiggingCoreRules.inventory(core, RiggingRegion.CARGO);
                int cargoSlots = cargo.getSlots();
                for (int i = 0; i < cargoSlots; i++) {
                    ItemStack s = cargo.getStackInSlot(i);
                    if (s.isEmpty()) continue;
                    if (includeA && s.is(itemA)) countA += s.getCount();
                    else if (includeB && itemB != null && s.is(itemB)) countB += s.getCount();
                }
            }
        }
        if ((includeA || includeB) && inventory != null) {
            int limit = Math.min(MAIN_INVENTORY_SIZE, inventory.items.size());
            for (int i = 0; i < limit; i++) {
                ItemStack s = inventory.items.get(i);
                if (s.isEmpty()) continue;
                if (includeA && s.is(itemA)) countA += s.getCount();
                else if (includeB && itemB != null && s.is(itemB)) countB += s.getCount();
            }
        }
        return (((long) countA) << 32) | (countB & 0xFFFFFFFFL);
    }

    private static String consumeConsumable(ServerPlayer player, PlayerRiggingData data, Item target,
                                            boolean scanCoreEquipment, boolean scanCargoAndInventory) {
        ItemStack core = data.internalCore();
        boolean validCore = !core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID;
        if (scanCoreEquipment && validCore && consumeFromCoreRegion(core, RiggingRegion.EQUIPMENT, target)) {
            return "equipment";
        }
        if (scanCargoAndInventory) {
            if (validCore && consumeFromCoreRegion(core, RiggingRegion.CARGO, target)) {
                return "cargo";
            }
            if (consumeFromPlayerInventory(player, target)) {
                return "inventory";
            }
        }
        return null;
    }

    private static boolean consumeFromCoreRegion(ItemStack core, RiggingRegion region, Item target) {
        var inv = RiggingCoreRules.inventory(core, region);
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.is(target)) {
                ItemStack extracted = inv.extractItem(i, 1, false);
                if (!extracted.isEmpty()) return true;
            }
        }
        return false;
    }

    // 仅扫描主背包与快捷栏 36 格直接槽位，严禁触碰副手与潜影盒/收纳袋内部。
    private static boolean consumeFromPlayerInventory(ServerPlayer player, Item target) {
        Inventory inv = player.getInventory();
        int limit = Math.min(MAIN_INVENTORY_SIZE, inv.items.size());
        for (int i = 0; i < limit; i++) {
            ItemStack stack = inv.items.get(i);
            if (!stack.isEmpty() && stack.is(target)) {
                stack.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    private static void wearOperationalEquipmentCategory(ServerPlayer player, PlayerRiggingData data,
                                                         EquipmentCategory category, int amount, long now) {
        if (amount <= 0 || !data.hasCore()) return;
        ItemStack core = data.internalCore();
        if (RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) return;
        var eq = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        boolean changed = false;
        boolean stateChanged = false;
        for (int i = 0; i < eq.getSlots(); i++) {
            if (data.warmupEndTick(RiggingRegion.EQUIPMENT, i) > now) continue;
            ItemStack stack = eq.getStackInSlot(i);
            if (!eq.isItemValid(i, stack) || !EquipmentRules.operational(stack)) continue;
            if (EquipmentRules.definition(stack).map(def -> def.category() == category).orElse(false)) {
                ItemStack copy = stack.copy();
                EquipmentRules.damage(copy, amount);
                if (!copy.isEmpty() && !eq.isItemValid(i, copy)) continue;
                eq.setStackInSlot(i, copy);
                changed = true;
                if (copy.isEmpty() || EquipmentRules.broken(copy)) {
                    stateChanged = true;
                }
            }
        }
        if (changed) {
            if (stateChanged) {
                data.invalidateSnapshot();
                PlayerRiggingRules.policy().syncTransientAttributes(player, data);
            }
            player.setData(ModAttachments.PLAYER_RIGGING, data);
            if (stateChanged) {
                PlayerRiggingNetworking.syncSelfImmediate(player);
            }
        }
    }
}
