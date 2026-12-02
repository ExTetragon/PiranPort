package com.lex0v0.piranport.event;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.PlayerRiggingSurvivalController;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.content.effect.FlammableMobEffect;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModMobEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

// 变身运行期附加事件：易燃火伤加成、AP 容器穿甲、抗冲击减伤与短保护、射控禁方块交互、手动快修与数据包重载核心复核。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class RiggingTransformEvents {
    private RiggingTransformEvents() {}

    // 易燃状态放大火伤，随后绑定 AP 容器穿甲并交由生存总控执行损管短保护与附加装甲抗冲击减伤。
    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        var entity = event.getEntity();
        if (entity.level().isClientSide) return;
        if (event.getSource().is(DamageTypeTags.IS_FIRE) && entity.hasEffect(ModMobEffects.FLAMMABLE)) {
            event.setAmount(event.getAmount() * FlammableMobEffect.FIRE_DAMAGE_MULTIPLIER);
        }
        NavalCombatDamage.attachArmorPenetrationModifier(event);
        PlayerRiggingSurvivalController.onLivingIncomingDamage(event);
    }

    // 射控态禁止一切方块右键交互（含打开开发工厂等容器）。
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        boolean fireControl = player.level().isClientSide
                ? com.lex0v0.piranport.client.ClientRiggingCache.self().fireControlActive()
                : PlayerRiggingRules.isFireControlActive(player);
        if (fireControl) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    // 手持快修右键瞬时回血（受 allowManualQuickRepair 开关、非射控态与非满血校验控制）。
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getItemStack().is(ModItems.QUICK_REPAIR.get())) return;
        if (!Config.ALLOW_MANUAL_QUICK_REPAIR.get()) return;
        var player = event.getEntity();
        boolean fireControl = player.level().isClientSide
                ? com.lex0v0.piranport.client.ClientRiggingCache.self().fireControlActive()
                : PlayerRiggingRules.isFireControlActive(player);
        if (fireControl || player.getHealth() >= player.getMaxHealth()) return;
        if (player instanceof ServerPlayer serverPlayer) {
            if (PlayerRiggingSurvivalController.tryManualQuickRepair(serverPlayer, event.getHand())) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
        } else {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    // 打开任意服务端容器菜单时自动退出射控态，避免界面操作与战斗态并存。
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isFireControlActive(player)) {
            PlayerRiggingRules.setFireControlActive(player, false);
        }
    }

    // 数据包/标签重载后校验在线玩家核心完整性，并对已有舰装数据立即失效装备快照、重算属性并同步（失配旧件保留可取）。
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) {
            refreshPlayerAfterDatapackSync(event.getPlayer());
        } else {
            for (ServerPlayer player : event.getPlayerList().getPlayers()) {
                refreshPlayerAfterDatapackSync(player);
            }
        }
    }

    private static void refreshPlayerAfterDatapackSync(ServerPlayer player) {
        if (RiggingTransformRules.verifyCoreIntegrity(player) && PlayerRiggingRules.hasData(player)) {
            PlayerRiggingRules.refreshEffectiveState(player);
        }
    }
}
