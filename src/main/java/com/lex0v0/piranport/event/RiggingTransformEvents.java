package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.attachment.RiggingTransformRules;
import com.lex0v0.piranport.effect.FlammableMobEffect;
import com.lex0v0.piranport.registry.ModMobEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

// 变身运行期附加事件：易燃火伤加成（护甲前）、打开容器自动退射控与数据包重载核心完整性复核。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class RiggingTransformEvents {
    private RiggingTransformEvents() {}

    // 易燃状态在护甲减免前将火焰类伤害放大 50%，不绕过火焰抗性（火焰抗性在 hurt 早期免伤）。
    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        var entity = event.getEntity();
        if (entity.level().isClientSide) return;
        if (!event.getSource().is(DamageTypeTags.IS_FIRE)) return;
        if (entity.hasEffect(ModMobEffects.FLAMMABLE)) {
            event.setAmount(event.getAmount() * FlammableMobEffect.FIRE_DAMAGE_MULTIPLIER);
        }
    }

    // 打开任意服务端容器菜单时自动退出射控态，避免界面操作与战斗态并存。
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && PlayerRiggingRules.isFireControlActive(player)) {
            PlayerRiggingRules.setFireControlActive(player, false);
        }
    }

    // 数据包重载后校验所有在线玩家核心完整性，定义缺失时自动兜底退出变身。
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) {
            RiggingTransformRules.verifyCoreIntegrity(event.getPlayer());
        } else {
            for (ServerPlayer player : event.getPlayerList().getPlayers()) {
                RiggingTransformRules.verifyCoreIntegrity(player);
            }
        }
    }
}
