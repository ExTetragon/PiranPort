package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.entity.projectile.NavalCombatDamage;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.lex0v0.piranport.logging.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModMobEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

// 装备生存闭环服务端总控：负责抗冲击减伤与 AP 穿透联动、快修双轨、损管免死与抢修带及被动设备损耗。
public final class PlayerRiggingSurvivalController {
    private static final int MAIN_INVENTORY_SIZE = 36;

    private PlayerRiggingSurvivalController() {}

    // 护甲前结算：先判损管 10 tick 短保护，再算附加装甲抗冲击层（同步吃 AP armorIgnore）并记录装甲受击损耗标记。
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return;
        if (!PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        DamageSource source = event.getSource();
        long now = PlayerRiggingRules.overworldGameTime(player);

        if (data.damageControlShieldEndTick() > now && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            return;
        }
        if (!data.transformed() || !data.hasCore()) return;
        if (source.is(DamageTypeTags.BYPASSES_ARMOR) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float incoming = event.getAmount();
        if (!Float.isFinite(incoming) || incoming <= 0.0F) return;

        RiggingStatsSnapshot snapshot = data.effectiveSnapshot(now);
        double armorPoints = snapshot.navalArmorPoints();
        if (armorPoints > 0.0) {
            float armorIgnore = NavalCombatDamage.activeArmorIgnore(player, source);
            float reduced = EquipmentSurvivalMath.applyNavalMitigation(incoming, armorPoints, armorIgnore);
            event.setAmount(reduced);
        }
    }

    // 受伤落地后：仅在实际扣血 > 0 时结算附加装甲损耗（盾牌全挡/吸收全吃零损耗）并尝试变身态自动快修。
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return;
        if (!PlayerRiggingRules.hasData(player)) return;
        if (event.getNewDamage() <= 0.0F) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        long now = PlayerRiggingRules.overworldGameTime(player);

        if (data.transformed() && data.hasCore() && !player.isCreative()
                && !event.getSource().is(DamageTypeTags.BYPASSES_ARMOR)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && event.getOriginalDamage() >= EquipmentSurvivalMath.NAVAL_MITIGATION_MIN_DAMAGE) {
            wearOperationalEquipmentCategory(player, data, EquipmentCategory.ARMOR, 1, now);
        }

        tryAutoQuickRepairAfterDamage(player, data, now);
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
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        float maxHp = Math.max(1.0F, player.getMaxHealth());
        float instantHp = Math.max(1.0F, maxHp * EquipmentSurvivalMath.DAMAGE_CONTROL_INSTANT_RATIO);
        player.setHealth(Math.min(maxHp, instantHp));
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20.0F);
        player.clearFire();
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
        if (data.transformed()) {
            data.setSavedHealth(player.getHealth());
        }
        player.setData(ModAttachments.PLAYER_RIGGING, data);
        PlayerRiggingNetworking.syncSelfImmediate(player);

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.85F, 1.15F);
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                    player.getX(), player.getY() + 1.0, player.getZ(), 24, 0.45, 0.65, 0.45, 0.12);
        }
        player.displayClientMessage(Component.translatable("message.piranport.survival.damage_control_triggered"), true);
        ModLog.debug(ModLog.Event.RIGGING_SURVIVAL, "player", player.getUUID(),
                "action", "damage_control", "source", sourceKind, "transformed", transformed);
        return true;
    }

    // 手动使用快修：仅在开启配置、非射控态、缺血且不在 2s 共享冷却时瞬时生效。
    public static boolean tryManualQuickRepair(ServerPlayer player, InteractionHand hand) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || player.isSpectator()) return false;
        if (!Config.ALLOW_MANUAL_QUICK_REPAIR.get()) return false;
        if (PlayerRiggingRules.isFireControlActive(player)) return false;
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(ModItems.QUICK_REPAIR.get())) return false;
        if (player.getHealth() >= player.getMaxHealth()) return false;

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

    // 变身态自动快修：受击后触发，10 tick 损管短保护期与共享冷却期内静默跳过。
    public static boolean tryAutoQuickRepairAfterDamage(ServerPlayer player, PlayerRiggingData data, long now) {
        if (!data.transformed() || !data.hasCore() || !player.isAlive() || player.isDeadOrDying() || player.isSpectator()) {
            return false;
        }
        if (data.damageControlShieldEndTick() > now || data.quickRepairCooldownEndTick() > now) return false;
        // 损管抢修带（10s 免费回血）生效期间静默跳过自动快修（含受击回调与每刻巡检双入口），避免白耗快修。
        if (player.hasEffect(ModMobEffects.DAMAGE_CONTROL_REGEN) || data.damageControlRegenPulsesRemaining() > 0) {
            return false;
        }
        if (!EquipmentSurvivalMath.shouldAutoQuickRepair(player.getHealth(), player.getMaxHealth())) return false;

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

    private static void applyQuickRepairEffect(ServerPlayer player, PlayerRiggingData data, long now) {
        player.heal(EquipmentSurvivalMath.QUICK_REPAIR_HEAL);
        player.getFoodData().eat(EquipmentSurvivalMath.QUICK_REPAIR_FOOD,
                EquipmentSurvivalMath.QUICK_REPAIR_SATURATION / (2.0F * EquipmentSurvivalMath.QUICK_REPAIR_FOOD));
        int cdTicks = Math.max(10, Config.QUICK_REPAIR_COOLDOWN_TICKS.get());
        data.setQuickRepairCooldownEndTick(now + cdTicks);
        if (data.transformed()) {
            data.setSavedHealth(player.getHealth());
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55F, 1.35F);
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
                if (data.transformed()) data.setSavedHealth(player.getHealth());
            }
            if (duration <= 1 || nextPulses <= 0 || budget <= 1.0E-4F || player.getHealth() >= player.getMaxHealth()) {
                data.clearDamageControlRegen();
                return false;
            }
        }
        return true;
    }

    // 每刻生存巡检：清理残留抢修预算，并在变身态生命仍低于快修阈值时按冷却自动连续触发快修（损管抢修带生效期间跳过，避免白耗快修）。
    public static void serverTickSurvival(ServerPlayer player) {
        if (!PlayerRiggingRules.isEligiblePlayer(player) || !player.isAlive() || !PlayerRiggingRules.hasData(player)) return;
        PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
        boolean hasRegenBand = player.hasEffect(ModMobEffects.DAMAGE_CONTROL_REGEN);
        if (!hasRegenBand
                && (data.damageControlRegenBudget() > 0.0F || data.damageControlRegenPulsesRemaining() > 0)) {
            data.clearDamageControlRegen();
        }
        if (!hasRegenBand && data.transformed() && data.hasCore()) {
            long now = PlayerRiggingRules.overworldGameTime(player);
            tryAutoQuickRepairAfterDamage(player, data, now);
        }
    }

    // 先进型动力系统水上位移损耗：巡航每 150 格扣 1、冲刺每 75 格扣 1，兼容未来旱地行舟钩子。
    public static void tickPropulsionWear(ServerPlayer player, PlayerRiggingData data, CruiseGear gear, double dispSqr, long now) {
        if (player.isCreative() || gear == CruiseGear.IDLE || dispSqr <= 1.0E-6) return;
        if (!hasOperationalEquipmentOfCategory(data, EquipmentCategory.PROPULSION_SYSTEM, now)) return;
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

    // 雷达/声呐索敌时长损耗：每累计 400 tick（20 秒）有效工作消耗 1 点耐久。
    public static void tickSensorTrackingWear(ServerPlayer player, PlayerRiggingData data, boolean targetUnderwater, long now) {
        tickSensorWearDeduplicated(player, data, true, targetUnderwater, now);
    }

    // 统一去重传感器耐久累进：雷达仅火控有效锁定时累进；声呐在有效水下被动接触或水下锁定时每 tick 至多 +1（空扫零耗）。
    public static void tickSensorWearDeduplicated(ServerPlayer player, PlayerRiggingData data,
                                                  boolean radarWorking, boolean sonarWorking, long now) {
        if (player.isCreative()) return;
        if (radarWorking && hasOperationalEquipmentOfCategory(data, EquipmentCategory.RADAR, now)) {
            int count = data.radarTrackingWearCounter() + 1;
            if (count >= EquipmentSurvivalMath.SENSOR_TRACKING_TICKS_PER_WEAR) {
                data.setRadarTrackingWearCounter(0);
                wearOperationalEquipmentCategory(player, data, EquipmentCategory.RADAR, 1, now);
            } else {
                data.setRadarTrackingWearCounter(count);
            }
        }
        if (sonarWorking && hasOperationalEquipmentOfCategory(data, EquipmentCategory.SONAR, now)) {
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
        int total = 0;
        if (core != null && !core.isEmpty() && RiggingCoreRules.status(core) == RiggingCoreRules.IdentityStatus.VALID) {
            var eq = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
            for (int i = 0; i < eq.getSlots(); i++) {
                ItemStack s = eq.getStackInSlot(i);
                if (s.is(item)) total += s.getCount();
            }
            if (includeCargoAndInv) {
                var cargo = RiggingCoreRules.inventory(core, RiggingRegion.CARGO);
                for (int i = 0; i < cargo.getSlots(); i++) {
                    ItemStack s = cargo.getStackInSlot(i);
                    if (s.is(item)) total += s.getCount();
                }
            }
        }
        if (includeCargoAndInv && inventory != null) {
            int limit = Math.min(MAIN_INVENTORY_SIZE, inventory.items.size());
            for (int i = 0; i < limit; i++) {
                ItemStack s = inventory.items.get(i);
                if (s.is(item)) total += s.getCount();
            }
        }
        return total;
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

    private static boolean hasOperationalEquipmentOfCategory(PlayerRiggingData data, EquipmentCategory category, long now) {
        ItemStack core = data.internalCore();
        if (core.isEmpty() || RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) return false;
        var eq = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        for (int i = 0; i < eq.getSlots(); i++) {
            if (data.warmupEndTick(RiggingRegion.EQUIPMENT, i) > now) continue;
            ItemStack stack = eq.getStackInSlot(i);
            if (eq.isItemValid(i, stack) && EquipmentRules.operational(stack)
                    && EquipmentRules.definition(stack).map(def -> def.category() == category).orElse(false)) {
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
