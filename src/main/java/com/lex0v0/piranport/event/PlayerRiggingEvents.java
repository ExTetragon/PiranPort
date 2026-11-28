package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.PlayerRiggingData;
import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.attachment.PlayerRiggingSurvivalController;
import com.lex0v0.piranport.attachment.RiggingTransformPolicy;
import com.lex0v0.piranport.attachment.RiggingTransformRules;
import com.lex0v0.piranport.attachment.SensorContactTracker;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.logging.ModLog;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.registry.ModMobEffects;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// 统一接管舰装数据的生死交接、末地返回、跨维度、重连、旁观切换、血量快照与追踪表，全入口过滤 FakePlayer。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class PlayerRiggingEvents {
    private PlayerRiggingEvents() {}

    // 致死拦截（HIGHEST 优先级，天然晚于原版手持不死图腾）：符合条件时消耗损管并取消死亡。
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        PlayerRiggingSurvivalController.onLivingDeath(event);
    }

    // 死亡最终生效时立刻注销探测者并清除关联目标告警（含停留在死亡界面的场景）。
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeathCommitted(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            SensorContactTracker.clearPlayerAndTargetRelations(player, false);
        }
    }

    // 死亡时一次性决定核心归属：保留或旁观则留在旧玩家上，掉落则原子清空并纳入 drops（早于墓碑模组）。
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerRiggingRules.isEligiblePlayer(player)) return;
        if (!PlayerRiggingRules.hasData(player)) return;
        if (player.isSpectator()) {
            PlayerRiggingRules.forceExitTransformed(player, "death_spectator", true);
            return;
        }
        boolean keepInventory = player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        if (keepInventory) {
            PlayerRiggingRules.forceExitTransformed(player, "death_keep_inventory", true);
            return;
        }
        ItemStack dropped = PlayerRiggingRules.forceExtractCoreForDeathDrop(player);
        PlayerRiggingNetworking.syncSelfImmediate(player);
        PlayerRiggingNetworking.syncAppearanceToTracking(player);
        if (dropped.isEmpty()) return;
        ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), dropped);
        item.setUnlimitedLifetime();
        item.setDefaultPickUpDelay();
        event.getDrops().add(item);
    }

    // 死亡重生不重读 KEEP_INVENTORY，只接收旧玩家仍保留的核心；已移交掉落的核心绝不补发。
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (!(event.getOriginal() instanceof ServerPlayer original) || !(event.getEntity() instanceof ServerPlayer next)) return;
        if (!PlayerRiggingRules.isEligiblePlayer(original) || !PlayerRiggingRules.isEligiblePlayer(next)) return;
        if (!PlayerRiggingRules.hasData(original)) return;

        long now = PlayerRiggingRules.overworldGameTime(next);
        var activeDummy = PlayerRiggingRules.activeTargetDummy(original);
        if (event.isWasDeath()) {
            ItemStack carried = PlayerRiggingRules.coreCopy(original);
            long nextCooldown = PlayerRiggingRules.policy().onDeathCooldown(next, PlayerRiggingRules.cooldownEndTick(original), now);
            PlayerRiggingRules.writeClonedData(next, carried, false,
                    PlayerRiggingRules.clampCooldown(nextCooldown, now, PlayerRiggingRules.policy().maxCooldownTicks()),
                    null, activeDummy);
            PlayerRiggingRules.applyTransientModifiers(next, false, 0.0, 0.0);
            ModLog.debug(ModLog.Event.PLAYER_RIGGING_LIFECYCLE, "player", next.getUUID(), "event", "clone_death", "keptCore", !carried.isEmpty());
            return;
        }
        ItemStack carried = PlayerRiggingRules.coreCopy(original);
        boolean wasTransformed = PlayerRiggingRules.isTransformed(original);
        long oldCooldown = PlayerRiggingRules.cooldownEndTick(original);
        long oldDcCooldown = PlayerRiggingRules.damageControlCooldownEndTick(original);
        long[] oldWarmups = PlayerRiggingRules.warmupEndTicks(original);
        float oldHealth = original.getHealth();
        PlayerRiggingRules.writeClonedData(next, carried, wasTransformed, oldCooldown, oldWarmups, activeDummy, oldDcCooldown);
        PlayerRiggingRules.copyNonDeathTransientCooldowns(original, next, now);
        PlayerRiggingRules.reconcilePlayerState(next, true, false, true, oldHealth);
        ModLog.debug(ModLog.Event.PLAYER_RIGGING_LIFECYCLE, "player", next.getUUID(), "event", "clone_end_return",
                "transformed", PlayerRiggingRules.isTransformed(next), "health", next.getHealth());
    }

    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            PlayerRiggingSurvivalController.onLivingDamagePost(event);
            PlayerRiggingRules.snapshotTransformedHealth(player);
        }
    }

    // 在原版 tickEffects 移除末刻效果前推进损管抢修带，确保 200 tick / 40 跳完整兑现。
    @SubscribeEvent
    public static void onPlayerTickPre(PlayerTickEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            PlayerRiggingSurvivalController.serverTickSurvival(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            if (PlayerRiggingRules.isTransformed(player)) {
                RiggingTransformRules.serverTickPlayer(player);
            } else {
                // 兜底外部直接移除整个 Attachment 后残留的瞬态属性修饰符与超重效果。
                var maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
                var armor = player.getAttribute(Attributes.ARMOR);
                var toughness = player.getAttribute(Attributes.ARMOR_TOUGHNESS);
                boolean hasOverweight = player.hasEffect(ModMobEffects.OVERWEIGHT);
                if ((maxHealth != null && maxHealth.hasModifier(PlayerRiggingRules.HEALTH_MODIFIER_ID))
                        || (armor != null && armor.hasModifier(PlayerRiggingRules.ARMOR_MODIFIER_ID))
                        || (toughness != null && toughness.hasModifier(PlayerRiggingRules.ARMOR_TOUGHNESS_MODIFIER_ID))
                        || hasOverweight) {
                    PlayerRiggingRules.applyTransientModifiers(player, false, 0.0, 0.0, 0.0);
                    RiggingTransformPolicy.syncOverweightEffect(player, RiggingFitEvaluator.OverweightLevel.NONE);
                    PlayerRiggingNetworking.syncSelfImmediate(player);
                    PlayerRiggingNetworking.syncAppearanceToTracking(player);
                }
            }
        }
    }

    // 登录读档路径允许用持久化血量快照恢复被原版先截断的变身血量。
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            PlayerRiggingRules.reconcilePlayerState(player, true, true, true, PlayerRiggingData.NO_SAVED_HEALTH);
        }
    }

    // 重生与普通跨维度不从旧血量快照回填，严格保留玩家当前真实血量；同时双向清除其作为探测者与被探测者的旧关系。
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            SensorContactTracker.clearPlayerAndTargetRelations(player, true);
            PlayerRiggingRules.reconcilePlayerState(player, true, true, false, PlayerRiggingData.NO_SAVED_HEALTH);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            SensorContactTracker.clearPlayerAndTargetRelations(player, true);
            PlayerRiggingRules.reconcilePlayerState(player, true, true, false, PlayerRiggingData.NO_SAVED_HEALTH);
        }
    }

    // 射控态服务端右键兜底拦截：方块交互、实体交互、主副手物品使用一律拒绝，防止客户端绕过。
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isFireControlActive(player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isFireControlActive(player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isFireControlActive(player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isFireControlActive(player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // 变身态舰娘禁止乘坐船只（含运输船），并在动作栏提示。
    @SubscribeEvent
    public static void onEntityMount(EntityMountEvent event) {
        if (!event.isMounting()) return;
        if (event.getEntityBeingMounted() instanceof Boat
                && event.getEntityMounting() instanceof ServerPlayer player
                && PlayerRiggingRules.isTransformed(player)) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("message.piranport.rigging.cannot_ride_boat"), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChangeGameMode(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            RiggingTransformRules.onGameModeChanged(player, event.getNewGameMode());
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            PlayerRiggingNetworking.addTracker(viewer, target);
            if (PlayerRiggingRules.hasData(target)) {
                PlayerRiggingNetworking.syncAppearanceToViewer(target, viewer);
            }
        }
    }

    @SubscribeEvent
    public static void onStopTracking(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            PlayerRiggingNetworking.removeTracker(viewer, target);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isEligiblePlayer(player)) {
            PlayerRiggingRules.snapshotTransformedHealth(player);
            SensorContactTracker.clearPlayer(player.getUUID(), player.getServer(), null);
            PlayerRiggingNetworking.clearServerPlayer(player.getUUID());
        }
    }
}
